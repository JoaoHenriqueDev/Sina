package br.ia.sina.api.interest;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Fica fora de /v1: o site chama sem token de dispositivo. */
@RestController
public class InterestController {

    private final InterestService service;

    public InterestController(InterestService service) {
        this.service = service;
    }

    @PostMapping("/interesse")
    @ResponseStatus(HttpStatus.ACCEPTED)
    Map<String, Boolean> submit(@Valid @RequestBody InterestRequest request, HttpServletRequest http) {
        service.submit(request, http.getRemoteAddr());
        return Map.of("ok", true);
    }
}
