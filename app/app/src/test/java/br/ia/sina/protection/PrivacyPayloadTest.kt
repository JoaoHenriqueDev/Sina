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

    /**
     * Texto lido de um print (OCR): quebras de linha, horário, números com espaços no lugar de traço e valores sem espaço.
     * Sem notificação não há nome de remetente, então o nome que aparece no topo do print não é removido
     * (o consentimento e o README dizem isso); o resto precisa sair.
     */
    @Test
    fun textoDePrintNaoLevaDadoPessoal() {
        val sensiveisOcr = listOf(
            "123.456.789-09", "98765-4321", "98765 4321", "11987654321", "maria.souza@gmail.com", "4111 1111 1111 1111",
            "482913", "/login", "token=abc123", "1.250,00", "R$1.250",
        )
        val prints = listOf(
            "+55 11 98765-4321\nhoje\nOi mãe, troquei de número\n14:32\nMe faz um Pix de R$1.250,00?\n14:33 ✓✓",
            "Central Bradesco\nInforme seu CPF 123.456.789-09 e o código 482913\nhttps://bradesco-seguranca.com/login?token=abc123",
            "(11) 98765 4321\nmanda o comprovante pra maria.souza@gmail.com\ncartão 4111 1111 1111 1111\n09:15",
            "11 98765 4321 · WhatsApp\nPIX DE 1.250,00 URGENTE",
        )
        for (p in prints) {
            val enviado = Anonymizer.anonymize(p).text
            for (s in sensiveisOcr) assertFalse("\"$s\" vazou em: $enviado", enviado.contains(s, ignoreCase = true))
        }
        assert(Anonymizer.anonymize(prints[1]).text.contains("[LINK:bradesco-seguranca.com]"))
    }

    @Test
    fun textoDePrintGrandeECortadoNoLimiteDaApi() {
        val enviado = Anonymizer.anonymize("Golpe do Pix. ".repeat(500)).text
        assert(enviado.length <= 1000) { enviado.length }
    }
}
