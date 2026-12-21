package br.ia.sina.api.rules;

import br.ia.sina.api.analysis.model.ScamType;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RulesControllerTest {

    @Autowired
    MockMvc mvc;

    @Test
    void exigeTokenEDevolveOArquivo() throws Exception {
        mvc.perform(get("/v1/rules")).andExpect(status().isUnauthorized());

        String body = mvc.perform(post("/v1/devices").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"PROTECTED\",\"displayName\":\"Maria\",\"email\":\"maria@exemplo.com\",\"phone\":\"(11) 98765-4321\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String token = JsonPath.read(body, "$.deviceToken");

        mvc.perform(get("/v1/rules").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.regras").isArray())
                .andExpect(jsonPath("$.marcas").isArray())
                .andExpect(jsonPath("$.marcasLongas").isArray());
    }

    /** O app e a demo pulam em silêncio o que vier errado; este teste impede que um erro chegue ao deploy. */
    @Test
    void oArquivoTemRegrasValidas() throws Exception {
        String json = new ClassPathResource("rules/extras.json").getContentAsString(StandardCharsets.UTF_8);
        List<Map<String, Object>> regras = JsonPath.read(json, "$.regras");
        Set<String> ids = new HashSet<>();
        for (Map<String, Object> r : regras) {
            String id = (String) r.get("id");
            assertThat(id).as("id").matches("(R|F)-[A-Z0-9-]+");
            assertThat(ids.add(id)).as("id repetido: " + id).isTrue();
            assertThat(r.get("forca")).as(id).isIn("FORTE", "FRACA");
            assertThat(r.get("modo")).as(id).isIn("padrao", "semNegacao", "todos");
            assertThat(ScamType.valueOf((String) r.get("tipo"))).as(id).isNotEqualTo(ScamType.NONE);
            assertThat((String) r.get("motivo")).as(id).isNotBlank();
            @SuppressWarnings("unchecked") List<String> padroes = (List<String>) r.get("padroes");
            assertThat(padroes).as(id).isNotEmpty();
            if (!"todos".equals(r.get("modo"))) assertThat(padroes).as(id + ": um padrão só").hasSize(1);
            for (String p : padroes) {
                assertThat(p.length()).as(id).isLessThanOrEqualTo(1000);
                Pattern.compile(p);
            }
        }
        for (String chave : List.of("$.marcas", "$.marcasLongas")) {
            List<String> marcas = JsonPath.read(json, chave);
            assertThat(marcas).allMatch(m -> m.matches("[a-z0-9]{3,30}"), chave);
        }
    }
}
