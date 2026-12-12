package br.ia.sina.api.interest;

import br.ia.sina.api.common.ApiException;
import br.ia.sina.api.common.ErrorCode;
import br.ia.sina.api.common.WindowLimiter;
import br.ia.sina.api.notification.email.EmailContent;
import br.ia.sina.api.notification.email.EmailSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

/** Manda por e-mail, para a equipe, quem pediu para testar o Sina. Nada é salvo no banco. */
@Service
public class InterestService {

    private static final Logger log = LoggerFactory.getLogger(InterestService.class);
    private static final Duration WINDOW = Duration.ofHours(1);

    private final EmailSender email;
    private final String inbox;
    private final WindowLimiter perIp;
    private final WindowLimiter global;

    public InterestService(EmailSender email,
                           @Value("${sina.interest-inbox:}") String inbox,
                           @Value("${sina.limits.interest-per-ip:5}") int perIp,
                           @Value("${sina.limits.interest-global:60}") int global) {
        this.email = email;
        this.inbox = inbox;
        this.perIp = new WindowLimiter(perIp, WINDOW, Clock.systemUTC());
        this.global = new WindowLimiter(global, WINDOW, Clock.systemUTC());
    }

    public void submit(InterestRequest request, String clientIp) {
        if (!perIp.tryAcquire(clientIp) | !global.tryAcquire("all")) {
            throw new ApiException(ErrorCode.RATE_LIMITED, "Muitos envios, tente novamente mais tarde");
        }
        if (request.website() != null && !request.website().isBlank()) {
            return; // robô: responde como sucesso para ele não tentar de novo
        }
        if (inbox.isBlank() || !email.enabled()) {
            throw new ApiException(ErrorCode.INTEREST_UNAVAILABLE, "Formulário indisponível no momento");
        }
        try {
            email.send(UUID.randomUUID().toString(), inbox, content(request), request.email().strip());
        } catch (RuntimeException e) {
            log.error("Falha ao enviar o e-mail do formulário de interesse", e);
            throw new ApiException(ErrorCode.INTEREST_UNAVAILABLE, "Não foi possível enviar agora, tente mais tarde");
        }
    }

    static EmailContent content(InterestRequest r) {
        String message = r.message() == null || r.message().isBlank() ? "(sem mensagem)" : r.message().strip();
        String text = """
                Nova pessoa interessada em testar o Sina.

                Nome: %s
                E-mail: %s
                Perfil: %s
                Mensagem: %s

                Responda este e-mail para falar direto com a pessoa.
                """.formatted(r.name().strip(), r.email().strip(), r.profile().label, message);
        String html = """
                <p>Nova pessoa interessada em testar o Sina.</p>
                <p><b>Nome:</b> %s<br><b>E-mail:</b> %s<br><b>Perfil:</b> %s</p>
                <p><b>Mensagem:</b><br>%s</p>
                <p>Responda este e-mail para falar direto com a pessoa.</p>
                """.formatted(esc(r.name().strip()), esc(r.email().strip()), esc(r.profile().label),
                esc(message).replace("\n", "<br>"));
        // Assunto fixo: o texto do formulário não controla a primeira linha do e-mail.
        return new EmailContent("Sina: novo pedido para testar (" + r.profile().label + ")", html, text);
    }

    private static String esc(String value) {
        return HtmlUtils.htmlEscape(value, "UTF-8");
    }

    @Scheduled(fixedDelayString = "PT10M", initialDelayString = "PT10M")
    public void evictExpired() {
        perIp.evictExpired();
        global.evictExpired();
    }
}
