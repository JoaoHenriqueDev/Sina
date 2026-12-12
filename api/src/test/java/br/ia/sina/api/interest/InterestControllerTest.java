package br.ia.sina.api.interest;

import br.ia.sina.api.notification.email.EmailContent;
import br.ia.sina.api.notification.email.EmailSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"sina.interest-inbox=equipe@teste.com.br", "sina.limits.interest-per-ip=3"})
@AutoConfigureMockMvc
class InterestControllerTest {

    private static final String VALID = """
            {"name":"Ana","email":"ana@teste.com.br","profile":"INSTITUTION",
             "message":"Somos uma cooperativa <b>x</b>","consent":true,"website":""}""";

    @Autowired
    MockMvc mvc;

    @MockitoBean
    EmailSender email;

    @BeforeEach
    void setUp() {
        when(email.enabled()).thenReturn(true);
    }

    @Test
    void pedidoValidoVaiPorEmailParaAEquipeComRespostaParaAPessoa() throws Exception {
        mvc.perform(post("/interesse").with(r -> ip(r, "10.0.0.1")).contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isAccepted()).andExpect(jsonPath("$.ok").value(true));

        ArgumentCaptor<EmailContent> mail = ArgumentCaptor.forClass(EmailContent.class);
        verify(email).send(anyString(), eq("equipe@teste.com.br"), mail.capture(), eq("ana@teste.com.br"));
        assertThat(mail.getValue().subject()).contains("piloto").doesNotContain("Ana");
        assertThat(mail.getValue().html()).contains("&lt;b&gt;x&lt;/b&gt;").doesNotContain("<b>x</b>");
    }

    @Test
    void campoEscondidoPreenchidoNaoMandaEmail() throws Exception {
        mvc.perform(post("/interesse").with(r -> ip(r, "10.0.0.2")).contentType(MediaType.APPLICATION_JSON)
                        .content(VALID.replace("\"website\":\"\"", "\"website\":\"http://spam\"")))
                .andExpect(status().isAccepted());
        verify(email, never()).send(anyString(), anyString(), any(), anyString());
    }

    @Test
    void semConsentimentoOuEmailInvalidoDa400() throws Exception {
        for (String json : new String[]{
                VALID.replace("\"consent\":true", "\"consent\":false"),
                VALID.replace("ana@teste.com.br", "ana"),
                VALID.replace("INSTITUTION", "OUTRO")}) {
            mvc.perform(post("/interesse").with(r -> ip(r, "10.0.0.3")).contentType(MediaType.APPLICATION_JSON).content(json))
                    .andExpect(status().isBadRequest());
        }
        verify(email, never()).send(anyString(), anyString(), any(), anyString());
    }

    @Test
    void limitaEnviosPorIp() throws Exception {
        for (int i = 0; i < 3; i++) {
            mvc.perform(post("/interesse").with(r -> ip(r, "10.0.0.4")).contentType(MediaType.APPLICATION_JSON).content(VALID))
                    .andExpect(status().isAccepted());
        }
        mvc.perform(post("/interesse").with(r -> ip(r, "10.0.0.4")).contentType(MediaType.APPLICATION_JSON).content(VALID))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void corsLiberaOSite() throws Exception {
        mvc.perform(options("/interesse").header("Origin", "https://joaohenriquedev.github.io")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "Content-Type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "https://joaohenriquedev.github.io"));
    }

    private static org.springframework.mock.web.MockHttpServletRequest ip(
            org.springframework.mock.web.MockHttpServletRequest r, String addr) {
        r.setRemoteAddr(addr);
        return r;
    }
}
