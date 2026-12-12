package br.ia.sina.protection

import org.junit.Assert.assertFalse
import org.junit.Test

/** O texto que sai do celular (AnalyzeRequest.text/context) nunca leva dado pessoal nem o endereço completo do link. */
class PrivacyPayloadTest {

    private val remetente = "Maria Aparecida Souza"
    private val sensiveis = listOf(
        "123.456.789-09", "(11) 98765-4321", "11987654321", "+55 11 98765-4321", "maria.souza@gmail.com",
        "4111 1111 1111 1111", "482913", "Maria", "Aparecida", "Souza", "/login", "token=abc123", "?id=", "R$ 1.250,00",
    )
    private val mensagens = listOf(
        "Oi Maria, meu CPF é 123.456.789-09 e meu celular (11) 98765-4321",
        "Aparecida, liga no 11987654321 ou +55 11 98765-4321",
        "Manda pro email maria.souza@gmail.com o comprovante de R$ 1.250,00",
        "Cartão 4111 1111 1111 1111, código 482913",
        "Souza, acesse https://bradesco-seguranca.com/login?id=9&token=abc123 agora",
        "Maria Aparecida Souza, sua encomenda: http://bit.ly/x9Kq2?token=abc123",
    )

    @Test
    fun textoEnviadoNaoTemDadoPessoalNemCaminhoDoLink() {
        for (m in mensagens) {
            val enviado = Anonymizer.anonymize(m, remetente).text
            for (s in sensiveis) assertFalse("\"$s\" vazou em: $enviado", enviado.contains(s, ignoreCase = true))
        }
    }

    @Test
    fun dominioDoLinkFicaParaAsRegrasMasSemCaminho() {
        val enviado = Anonymizer.anonymize("acesse https://bradesco-seguranca.com/login?id=9", remetente).text
        assertFalse(enviado.contains("login"))
        assert(enviado.contains("[LINK:bradesco-seguranca.com]")) { enviado }
    }
}
