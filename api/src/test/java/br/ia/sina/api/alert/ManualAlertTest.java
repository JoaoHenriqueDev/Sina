package br.ia.sina.api.alert;

import br.ia.sina.api.alert.service.AlertService;
import br.ia.sina.api.analysis.model.Source;
import br.ia.sina.api.notification.GuardianNotifier;
import br.ia.sina.api.notification.ScamNotification;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ManualAlertTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    GuardianNotifier notifier;

    @Test
    void gravaOAlertaEAvisaAFamiliaSemPassarPelaIa() throws Exception {
        Runnable send = mock(Runnable.class);
        when(notifier.prepareScam(any())).thenReturn(Optional.of(send));
        Device idoso = register("PROTECTED", "Dona Maria");
        Device familiar = register("GUARDIAN", "Ana");
        pair(idoso, familiar);

        String body = mvc.perform(post("/v1/alerts/manual").header("Authorization", "Bearer " + idoso.token()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.guardianNotified").value(true))
                .andReturn().getResponse().getContentAsString();
        String alertId = JsonPath.read(body, "$.alertId");

        ArgumentCaptor<ScamNotification> sent = ArgumentCaptor.forClass(ScamNotification.class);
        verify(notifier).prepareScam(sent.capture());
        verify(send).run();
        assertThat(sent.getValue().alertId()).isEqualTo(UUID.fromString(alertId));
        assertThat(sent.getValue().source()).isEqualTo(Source.MANUAL);
        assertThat(sent.getValue().scamType()).isEqualTo(AlertService.PAID_SCAM_TYPE);
        assertThat(sent.getValue().familySummary()).isEqualTo("Dona Maria avisou que fez um Pix e acha que foi golpe");
        assertThat(sent.getValue().messageExcerpt()).isNull();

        mvc.perform(get("/v1/alerts").header("Authorization", "Bearer " + familiar.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(alertId))
                .andExpect(jsonPath("$.items[0].source").value("MANUAL"))
                .andExpect(jsonPath("$.items[0].verdict").value("SCAM"))
                .andExpect(jsonPath("$.items[0].scamType").value("PIX_JA_FEITO"));
    }

    @Test
    void semFamiliarLigadoGravaMasNaoAvisa() throws Exception {
        when(notifier.prepareScam(any())).thenReturn(Optional.empty());
        Device idoso = register("PROTECTED", "Dona Maria");

        mvc.perform(post("/v1/alerts/manual").header("Authorization", "Bearer " + idoso.token()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.alertId").isNotEmpty())
                .andExpect(jsonPath("$.guardianNotified").value(false));
    }

    @Test
    void limitaOsAvisosPorHora() throws Exception {
        when(notifier.prepareScam(any())).thenReturn(Optional.empty());
        Device idoso = register("PROTECTED", "Dona Maria");
        for (int i = 0; i < AlertService.MAX_MANUAL_PER_HOUR; i++) {
            mvc.perform(post("/v1/alerts/manual").header("Authorization", "Bearer " + idoso.token())).andExpect(status().isCreated());
        }
        mvc.perform(post("/v1/alerts/manual").header("Authorization", "Bearer " + idoso.token()))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value("RATE_LIMITED"));
    }

    @Test
    void soAPessoaProtegidaAvisa() throws Exception {
        Device familiar = register("GUARDIAN", "Ana");
        mvc.perform(post("/v1/alerts/manual")).andExpect(status().isUnauthorized());
        mvc.perform(post("/v1/alerts/manual").header("Authorization", "Bearer " + familiar.token()))
                .andExpect(status().isForbidden());
        verify(notifier, never()).prepareScam(any());
    }

    @Test
    void analiseNaoAceitaAFonteManual() throws Exception {
        Device idoso = register("PROTECTED", "Dona Maria");
        mvc.perform(post("/v1/analyze").header("Authorization", "Bearer " + idoso.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"source\":\"MANUAL\",\"text\":\"oi\",\"localSignals\":[],\"receivedAt\":\"2026-12-21T10:00:00Z\"}"))
                .andExpect(status().isBadRequest());
    }

    private record Device(UUID id, String token) {
    }

    private Device register(String role, String name) throws Exception {
        String body = mvc.perform(post("/v1/devices").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"" + role + "\",\"displayName\":\"" + name + "\",\"email\":\"pessoa@teste.com.br\",\"phone\":\"11987654321\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return new Device(UUID.fromString(JsonPath.read(body, "$.deviceId")), JsonPath.read(body, "$.deviceToken"));
    }

    private void pair(Device idoso, Device familiar) throws Exception {
        String body = mvc.perform(post("/v1/pairing-codes").header("Authorization", "Bearer " + idoso.token()))
                .andReturn().getResponse().getContentAsString();
        String code = JsonPath.read(body, "$.code");
        mvc.perform(post("/v1/pairings").header("Authorization", "Bearer " + familiar.token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"" + code + "\"}"))
                .andExpect(status().is2xxSuccessful());
    }
}
