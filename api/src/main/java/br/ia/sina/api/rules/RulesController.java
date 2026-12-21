package br.ia.sina.api.rules;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

/**
 * Regras e marcas extras que o app e a demo baixam e SOMAM às que já vêm neles (nunca removem nem afrouxam).
 * Para publicar uma regra nova: edite resources/rules/extras.json e faça o deploy da API.
 */
@RestController
public class RulesController {

    private static final Resource EXTRAS = new ClassPathResource("rules/extras.json");

    @GetMapping("/v1/rules")
    ResponseEntity<Resource> rules() {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)))
                .body(EXTRAS);
    }
}
