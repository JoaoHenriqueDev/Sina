package br.ia.sina.api.alert.service;

import br.ia.sina.api.alert.dto.AlertDtos.AlertItem;
import br.ia.sina.api.alert.dto.AlertDtos.AlertPage;
import br.ia.sina.api.alert.dto.AlertDtos.ManualAlertResponse;
import br.ia.sina.api.alert.model.Alert;
import br.ia.sina.api.alert.repository.AlertRepository;
import br.ia.sina.api.common.ApiException;
import br.ia.sina.api.common.ErrorCode;
import br.ia.sina.api.common.WindowLimiter;
import br.ia.sina.api.analysis.model.Source;
import br.ia.sina.api.analysis.model.Verdict;
import br.ia.sina.api.notification.GuardianNotifier;
import br.ia.sina.api.notification.ScamNotification;
import br.ia.sina.api.device.model.Device;
import br.ia.sina.api.pairing.model.Pairing;
import br.ia.sina.api.pairing.repository.PairingRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class AlertService {

    public static final String PAID_SCAM_TYPE = "PIX_JA_FEITO";
    /** Aviso manual: poucos por hora bastam para quem caiu num golpe e evitam encher a família de alertas. */
    public static final int MAX_MANUAL_PER_HOUR = 3;

    private record Manual(UUID alertId, Optional<Runnable> send) {
    }

    private final AlertRepository alertRepository;
    private final PairingRepository pairingRepository;
    private final GuardianNotifier notifier;
    private final TransactionTemplate tx;
    private final WindowLimiter manualLimiter = new WindowLimiter(MAX_MANUAL_PER_HOUR, Duration.ofHours(1), Clock.systemUTC());

    public AlertService(AlertRepository alertRepository, PairingRepository pairingRepository, GuardianNotifier notifier,
                        TransactionTemplate tx) {
        this.alertRepository = alertRepository;
        this.pairingRepository = pairingRepository;
        this.notifier = notifier;
        this.tx = tx;
    }

    public ManualAlertResponse reportPaid(Device device) {
        if (!manualLimiter.tryAcquire(device.getId().toString())) {
            throw new ApiException(ErrorCode.RATE_LIMITED, "Sua família já foi avisada. Tente de novo mais tarde.");
        }
        String name = device.getDisplayName() == null || device.getDisplayName().isBlank()
                ? "A pessoa protegida" : device.getDisplayName().strip();
        // Grava o alerta e as entregas na transação; o envio só sai depois do commit, como na análise.
        Manual m = tx.execute(status -> {
            Alert alert = alertRepository.save(new Alert(device.getId(), Source.MANUAL, Verdict.SCAM, PAID_SCAM_TYPE, 1.0,
                    name + " avisou que fez um Pix e acha que foi golpe", null, null));
            return new Manual(alert.getId(), notifier.prepareScam(new ScamNotification(alert.getId(), alert.getProtectedId(),
                    alert.getSource(), alert.getScamType(), alert.getConfidence(), alert.getFamilySummary(), null,
                    alert.getCreatedAt())));
        });
        m.send().ifPresent(Runnable::run);
        return new ManualAlertResponse(m.alertId(), m.send().isPresent());
    }

    @Scheduled(fixedDelayString = "PT10M", initialDelayString = "PT10M")
    public void evictExpired() {
        manualLimiter.evictExpired();
    }

    @Transactional(readOnly = true)
    public AlertPage list(Device guardian, UUID protectedId, int limit, String cursor) {
        AlertCursor after = cursor == null || cursor.isBlank() ? null : AlertCursor.decode(cursor);
        Set<UUID> protectedIds = pairingRepository.findByGuardianIdOrderByCreatedAt(guardian.getId()).stream()
                .map(Pairing::getProtectedId)
                .collect(Collectors.toSet());
        if (protectedId != null) {
            if (!protectedIds.contains(protectedId)) {
                throw new ApiException(ErrorCode.PAIRING_NOT_FOUND, "Pareamento não encontrado");
            }
            protectedIds = Set.of(protectedId);
        }
        if (protectedIds.isEmpty()) {
            return new AlertPage(List.of(), null);
        }
        List<Alert> rows = after == null
                ? alertRepository.findFirstPage(protectedIds, limit + 1)
                : alertRepository.findPageAfter(protectedIds, after.createdAt(), after.id(), limit + 1);
        boolean hasMore = rows.size() > limit;
        List<Alert> page = hasMore ? rows.subList(0, limit) : rows;
        String nextCursor = hasMore ? AlertCursor.of(page.getLast()).encode() : null;
        return new AlertPage(page.stream().map(AlertItem::of).toList(), nextCursor);
    }
}
