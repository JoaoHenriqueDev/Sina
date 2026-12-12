package br.ia.sina.api.analysis;

import br.ia.sina.api.alert.model.Alert;
import br.ia.sina.api.alert.repository.AlertRepository;
import br.ia.sina.api.analysis.dto.AnalysisDtos.AnalyzeRequest;
import br.ia.sina.api.analysis.dto.AnalysisDtos.AnalyzeResponse;
import br.ia.sina.api.analysis.model.AnalysisCache;
import br.ia.sina.api.analysis.model.Engine;
import br.ia.sina.api.analysis.model.LocalSignal;
import br.ia.sina.api.analysis.model.ScamType;
import br.ia.sina.api.analysis.model.Source;
import br.ia.sina.api.analysis.model.Verdict;
import br.ia.sina.api.analysis.openai.LlmVerdict;
import br.ia.sina.api.analysis.openai.OpenAiClient;
import br.ia.sina.api.analysis.openai.OpenAiException;
import br.ia.sina.api.analysis.repository.AnalysisCacheRepository;
import br.ia.sina.api.analysis.service.AnalysisRateLimiter;
import br.ia.sina.api.analysis.service.AnalysisService;
import br.ia.sina.api.config.SinaProperties;
import br.ia.sina.api.device.model.Device;
import br.ia.sina.api.device.service.TokenService;
import br.ia.sina.api.notification.GuardianNotifier;
import br.ia.sina.api.notification.ScamNotification;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AnalysisServiceTest {

    private static final String TEXT = "Oi mãe, troquei de número. Faz um Pix pra mim?";

    private final OpenAiClient openAi = mock(OpenAiClient.class);
    private final AnalysisCacheRepository cacheRepository = mock(AnalysisCacheRepository.class);
    private final AlertRepository alertRepository = mock(AlertRepository.class);
    private final GuardianNotifier notifier = mock(GuardianNotifier.class);
    private final ObjectMapper mapper = JsonMapper.builder().build();
    private final AnalysisService service = new AnalysisService(openAi, cacheRepository, alertRepository, notifier,
            new TokenService(new SinaProperties("p".repeat(32))), new AnalysisRateLimiter(5000), mapper,
            new TransactionTemplate(mock(PlatformTransactionManager.class)));

    private final Device device = new Device();
    private final AtomicInteger sends = new AtomicInteger();

    @BeforeEach
    void setUp() {
        device.setId(UUID.randomUUID());
        when(cacheRepository.findById(anyString())).thenReturn(Optional.empty());
        when(alertRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(notifier.prepareScam(any())).thenReturn(Optional.of(sends::incrementAndGet));
    }

    @Test
    void golpeComConfiancaAltaGravaAlertaNotificaECacheia() {
        llmReturns(Verdict.SCAM, ScamType.FALSE_RELATIVE, 0.93);

        AnalyzeResponse response = service.analyze(device, request(List.of(LocalSignal.PIX_REQUEST)));

        assertThat(response.engine()).isEqualTo(Engine.LLM);
        assertThat(response.verdict()).isEqualTo(Verdict.SCAM);
        assertThat(response.scamType()).isEqualTo("FALSE_RELATIVE");
        assertThat(response.guardianNotified()).isTrue();
        assertThat(sends).hasValue(1);
        verify(alertRepository).lockAnalysis(anyLong());
        ArgumentCaptor<Alert> alert = ArgumentCaptor.forClass(Alert.class);
        verify(alertRepository).save(alert.capture());
        assertThat(alert.getValue().getProtectedId()).isEqualTo(device.getId());
        assertThat(alert.getValue().getFamilySummary()).doesNotContain(TEXT);
        ArgumentCaptor<AnalysisCache> cache = ArgumentCaptor.forClass(AnalysisCache.class);
        verify(cacheRepository).save(cache.capture());
        assertThat(cache.getValue().getTextHash()).hasSize(64);
        assertThat(cache.getValue().getResponseJson()).doesNotContain(TEXT);
        ArgumentCaptor<ScamNotification> notification = ArgumentCaptor.forClass(ScamNotification.class);
        verify(notifier).prepareScam(notification.capture());
        assertThat(notification.getValue().messageExcerpt()).isEqualTo(TEXT);
        assertThat(notification.getValue().scamType()).isEqualTo("FALSE_RELATIVE");
        assertThat(notification.getValue().source()).isEqualTo(Source.WHATSAPP);
    }

    @Test
    void semFamiliarComCanalNaoContaComoNotificado() {
        llmReturns(Verdict.SCAM, ScamType.FALSE_RELATIVE, 0.93);
        when(notifier.prepareScam(any())).thenReturn(Optional.empty());

        AnalyzeResponse response = service.analyze(device, request(List.of()));

        assertThat(response.guardianNotified()).isFalse();
        assertThat(sends).hasValue(0);
        verify(alertRepository).save(any());
    }

    @Test
    void trechoLongoEnviadoAoFamiliarEhCortado() {
        llmReturns(Verdict.SCAM, ScamType.FALSE_BANK, 0.95);

        service.analyze(device, new AnalyzeRequest(Source.SMS, "a".repeat(1000), List.of(), Instant.now()));

        ArgumentCaptor<ScamNotification> notification = ArgumentCaptor.forClass(ScamNotification.class);
        verify(notifier).prepareScam(notification.capture());
        assertThat(notification.getValue().messageExcerpt()).hasSize(ScamNotification.EXCERPT_MAX).endsWith("…");
    }

    @Test
    void golpeComConfiancaBaixaNaoNotifica() {
        llmReturns(Verdict.SCAM, ScamType.FALSE_RELATIVE, 0.7);

        AnalyzeResponse response = service.analyze(device, request(List.of()));

        assertThat(response.guardianNotified()).isFalse();
        verify(alertRepository).save(any());
        verify(notifier, never()).prepareScam(any());
    }

    @Test
    void seguroNaoGravaAlerta() {
        llmReturns(Verdict.SAFE, ScamType.NONE, 0.95);

        AnalyzeResponse response = service.analyze(device, request(List.of()));

        assertThat(response.scamType()).isNull();
        assertThat(response.alertId()).isNull();
        verify(alertRepository, never()).save(any());
        verify(alertRepository, never()).lockAnalysis(anyLong());
    }

    @Test
    void cacheValidoNaoChamaOLlm() {
        String json = mapper.writeValueAsString(new LlmVerdict(Verdict.SCAM, ScamType.FALSE_RELATIVE, 0.9, "Golpe", "Falso parente"));
        when(cacheRepository.findById(anyString())).thenReturn(Optional.of(new AnalysisCache("h", Verdict.SCAM, json)));

        AnalyzeResponse response = service.analyze(device, request(List.of()));

        assertThat(response.engine()).isEqualTo(Engine.CACHE);
        verify(openAi, never()).classify(any(), anyString(), anyList(), any());
    }

    @Test
    void mesmoTextoComEspacosECaixaDiferentesGeraMesmoHash() {
        llmReturns(Verdict.SAFE, ScamType.NONE, 0.9);
        service.analyze(device, request(List.of()));
        service.analyze(device, new AnalyzeRequest(Source.WHATSAPP, "  " + TEXT.toUpperCase() + "\n", List.of(), Instant.now()));

        ArgumentCaptor<String> hashes = ArgumentCaptor.forClass(String.class);
        verify(cacheRepository, times(2)).findById(hashes.capture());
        assertThat(hashes.getAllValues().get(0)).isEqualTo(hashes.getAllValues().get(1));
    }

    @Test
    void falhaDoLlmUsaRegrasSemCacheNemNotificacao() {
        when(openAi.classify(any(), anyString(), anyList(), any())).thenThrow(new OpenAiException("timeout"));

        AnalyzeResponse response = service.analyze(device, request(List.of(LocalSignal.URGENCY, LocalSignal.CODE_REQUEST)));

        assertThat(response.engine()).isEqualTo(Engine.RULES);
        assertThat(response.verdict()).isEqualTo(Verdict.SUSPICIOUS);
        assertThat(response.scamType()).isEqualTo("VERIFICATION_CODE");
        verify(alertRepository).save(any());
        verify(cacheRepository, never()).save(any());
        verify(notifier, never()).prepareScam(any());
    }

    @Test
    void falhaDoLlmSemSinaisNuncaDizQueEhSeguroENaoGravaAlerta() {
        when(openAi.classify(any(), anyString(), anyList(), any())).thenThrow(new OpenAiException("timeout"));

        AnalyzeResponse response = service.analyze(device, request(null));

        assertThat(response.engine()).isEqualTo(Engine.RULES);
        assertThat(response.verdict()).isEqualTo(Verdict.SUSPICIOUS);
        assertThat(response.confidence()).isLessThan(0.5);
        assertThat(response.scamType()).isNull();
        assertThat(response.alertId()).isNull();
        assertThat(response.guardianNotified()).isFalse();
        verify(alertRepository, never()).save(any());
        verify(notifier, never()).prepareScam(any());
    }

    @Test
    void mesmaMensagemJaNotificadaReaproveitaOAlertaSemNotificar() {
        llmReturns(Verdict.SCAM, ScamType.FALSE_RELATIVE, 0.93);
        Alert existing = duplicateOf(Verdict.SCAM, 0.93);
        when(notifier.alreadyNotified(existing.getId())).thenReturn(true);

        AnalyzeResponse response = service.analyze(device, request(List.of()));

        assertThat(response.guardianNotified()).isFalse();
        assertThat(response.alertId()).isEqualTo(existing.getId());
        verify(alertRepository, never()).save(any());
        verify(notifier, never()).prepareScam(any());
    }

    @Test
    void mesmaMensagemNuncaNotificadaReaproveitaOAlertaENotifica() {
        llmReturns(Verdict.SCAM, ScamType.FALSE_RELATIVE, 0.93);
        Alert existing = duplicateOf(Verdict.SCAM, 0.93);
        when(notifier.alreadyNotified(existing.getId())).thenReturn(false);

        AnalyzeResponse response = service.analyze(device, request(List.of()));

        assertThat(response.guardianNotified()).isTrue();
        assertThat(response.alertId()).isEqualTo(existing.getId());
        assertThat(sends).hasValue(1);
        verify(alertRepository, never()).save(any());
        verify(notifier).prepareScam(any());
    }

    @Test
    void mesmaMensagemSuspeitaNaoConsultaEntregas() {
        llmReturns(Verdict.SUSPICIOUS, ScamType.OTHER, 0.6);
        duplicateOf(Verdict.SUSPICIOUS, 0.6);

        AnalyzeResponse response = service.analyze(device, request(List.of()));

        assertThat(response.guardianNotified()).isFalse();
        verify(alertRepository, never()).save(any());
        verify(notifier, never()).alreadyNotified(any());
        verify(notifier, never()).prepareScam(any());
    }

    @Test
    void vereditoQuePioraGeraNovoAlertaENotifica() {
        llmReturns(Verdict.SCAM, ScamType.FALSE_RELATIVE, 0.93);
        duplicateOf(Verdict.SUSPICIOUS, 0.6);

        AnalyzeResponse response = service.analyze(device, request(List.of()));

        assertThat(response.guardianNotified()).isTrue();
        verify(alertRepository).save(any());
        verify(notifier).prepareScam(any());
    }

    private Alert duplicateOf(Verdict verdict, double confidence) {
        Alert existing = new Alert(device.getId(), Source.WHATSAPP, verdict, "FALSE_RELATIVE", confidence, "Resumo", "h", null);
        when(alertRepository.findFirstByProtectedIdAndTextHashAndCreatedAtAfterOrderByCreatedAtDesc(any(), anyString(), any()))
                .thenReturn(Optional.of(existing));
        return existing;
    }

    private AnalyzeRequest withLocal(Verdict local) {
        return new AnalyzeRequest(Source.WHATSAPP, TEXT, List.of(), Instant.now(), 1, null, local, List.of("R-NUMERO-NOVO-DINHEIRO"));
    }

    @Test
    void llmDizSeguroMasCelularJaAlertouGolpeMantemGolpeENotifica() {
        llmReturns(Verdict.SAFE, ScamType.NONE, 0.97);

        AnalyzeResponse response = service.analyze(device, withLocal(Verdict.SCAM));

        assertThat(response.verdict()).isEqualTo(Verdict.SCAM);
        assertThat(response.confidence()).isGreaterThanOrEqualTo(AnalysisService.NOTIFY_THRESHOLD);
        assertThat(response.guardianNotified()).isTrue();
        ArgumentCaptor<Alert> alert = ArgumentCaptor.forClass(Alert.class);
        verify(alertRepository).save(alert.capture());
        assertThat(alert.getValue().getFamilySummary()).contains("R-NUMERO-NOVO-DINHEIRO").doesNotContain(TEXT);
    }

    @Test
    void llmSoPodeAumentarOAlertaDoCelular() {
        llmReturns(Verdict.SCAM, ScamType.FALSE_RELATIVE, 0.95);
        assertThat(service.analyze(device, withLocal(Verdict.SUSPICIOUS)).verdict()).isEqualTo(Verdict.SCAM);
    }

    @Test
    void falhaDoLlmSemSinaisMasComAlertaDoCelularGravaAlerta() {
        when(openAi.classify(any(), anyString(), anyList(), any())).thenThrow(new RuntimeException("fora do ar"));

        AnalyzeResponse response = service.analyze(device, withLocal(Verdict.SUSPICIOUS));

        assertThat(response.verdict()).isEqualTo(Verdict.SUSPICIOUS);
        verify(alertRepository).save(any());
    }

    @Test
    void semAlertaDoCelularONuvemDecide() {
        llmReturns(Verdict.SAFE, ScamType.NONE, 0.9);
        assertThat(service.analyze(device, request(List.of())).verdict()).isEqualTo(Verdict.SAFE);
    }

    private void llmReturns(Verdict verdict, ScamType type, double confidence) {
        when(openAi.classify(any(), anyString(), anyList(), any()))
                .thenReturn(new LlmVerdict(verdict, type, confidence, "Mensagem ao idoso", "Resumo ao familiar"));
    }

    private AnalyzeRequest request(List<LocalSignal> signals) {
        return new AnalyzeRequest(Source.WHATSAPP, TEXT, signals, Instant.now());
    }

    @Test
    void contextoERemetenteMudamAChaveDoCacheEVaoAoLlm() {
        llmReturns(Verdict.SAFE, ScamType.NONE, 0.9);
        service.analyze(device, request(List.of()));
        service.analyze(device, new AnalyzeRequest(Source.WHATSAPP, TEXT, List.of(), Instant.now(), 2, "meu celular caiu"));
        service.analyze(device, request(List.of(LocalSignal.UNKNOWN_SENDER)));

        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        verify(cacheRepository, times(3)).findById(keys.capture());
        assertThat(keys.getAllValues()).doesNotHaveDuplicates();
        verify(openAi).classify(any(), anyString(), anyList(), org.mockito.ArgumentMatchers.eq("meu celular caiu"));
    }

    @Test
    void cacheNaoECompartilhadoEntreDispositivosNemEntreSinaisOuOrigem() {
        llmReturns(Verdict.SAFE, ScamType.NONE, 0.9);
        Device outro = new Device();
        outro.setId(UUID.randomUUID());
        service.analyze(device, request(List.of(LocalSignal.UNKNOWN_SENDER)));
        service.analyze(outro, request(List.of(LocalSignal.UNKNOWN_SENDER)));
        service.analyze(device, request(List.of(LocalSignal.UNKNOWN_SENDER, LocalSignal.PIX_REQUEST)));
        service.analyze(device, new AnalyzeRequest(Source.SMS, TEXT, List.of(LocalSignal.UNKNOWN_SENDER), Instant.now()));
        service.analyze(device, request(List.of(LocalSignal.PIX_REQUEST, LocalSignal.UNKNOWN_SENDER, LocalSignal.PIX_REQUEST)));

        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        verify(cacheRepository, times(5)).findById(keys.capture());
        assertThat(keys.getAllValues().subList(0, 4)).doesNotHaveDuplicates();
        assertThat(keys.getAllValues().get(4)).isEqualTo(keys.getAllValues().get(2));
    }

    @Test
    void tetoGlobalDoLlmCaiParaRegrasLocais() {
        AnalysisService limitado = new AnalysisService(openAi, cacheRepository, alertRepository, notifier,
                new TokenService(new SinaProperties("p".repeat(32))), new AnalysisRateLimiter(1), mapper, new TransactionTemplate(mock(PlatformTransactionManager.class)));
        llmReturns(Verdict.SAFE, ScamType.NONE, 0.9);
        assertThat(limitado.analyze(device, request(List.of())).engine()).isEqualTo(Engine.LLM);
        AnalyzeResponse segunda = limitado.analyze(device, new AnalyzeRequest(Source.SMS, "outro texto", List.of(LocalSignal.PIX_REQUEST), Instant.now()));
        assertThat(segunda.engine()).isEqualTo(Engine.RULES);
        verify(openAi, times(1)).classify(any(), anyString(), anyList(), any());
    }

    @Test
    void falhaDoLlmSoComSinalDeRemetenteNaoGravaAlerta() {
        when(openAi.classify(any(), anyString(), anyList(), any())).thenThrow(new OpenAiException("timeout"));

        AnalyzeResponse response = service.analyze(device, request(List.of(LocalSignal.UNKNOWN_SENDER)));

        assertThat(response.engine()).isEqualTo(Engine.RULES);
        assertThat(response.alertId()).isNull();
        verify(alertRepository, never()).save(any());
    }
}
