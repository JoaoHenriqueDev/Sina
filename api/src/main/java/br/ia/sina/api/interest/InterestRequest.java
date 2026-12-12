package br.ia.sina.api.interest;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Pedido do formulário "Quero testar" do site. {@code website} é um campo escondido: só robô preenche. */
public record InterestRequest(
        @NotBlank @Size(max = 80) String name,
        @NotBlank @Email @Size(max = 254) String email,
        @NotNull Profile profile,
        @Size(max = 1000) String message,
        @AssertTrue Boolean consent,
        @Size(max = 200) String website) {

    public enum Profile {
        SELF("Quer proteger o próprio celular"),
        FAMILY("Quer proteger um familiar"),
        INSTITUTION("Banco, cooperativa ou fintech (piloto)");

        final String label;

        Profile(String label) {
            this.label = label;
        }
    }
}
