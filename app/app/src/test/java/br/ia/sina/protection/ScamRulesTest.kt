package br.ia.sina.protection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScamRulesTest {

    private fun ids(texto: String): Set<String> {
        val a = Anonymizer.anonymize(texto)
        return ScamRules.avaliar(a.text, a.signals).map { it.id }.toSet()
    }

    private fun fortes(texto: String): Set<String> {
        val a = Anonymizer.anonymize(texto)
        return ScamRules.avaliar(a.text, a.signals).filter { it.forca == ScamRules.Forca.FORTE }.map { it.id }.toSet()
    }

    /** Para cada regra forte: uma mensagem que DEVE disparar e uma parecida, legítima, que NÃO deve. */
    private val casos = listOf(
        Triple("R-CONTA-SEGURA", "Aqui é do Itaú, detectamos fraude. Transfira seu saldo para a conta segura temporária agora.",
            "Itaú: nunca pedimos para transferir dinheiro para conta segura. Desconfie."),
        Triple("R-CARTAO-RETIRADA", "Seu cartão foi clonado. Um motoboy vai buscar o cartão antigo na sua casa hoje.",
            "Seu cartão novo será entregue pelos Correios em até 7 dias úteis."),
        Triple("R-SENHA", "Central Bradesco: para cancelar a compra, informe sua senha do cartão por aqui.",
            "Bradesco: nunca informe sua senha a ninguém, nem a funcionários do banco."),
        Triple("R-REPASSAR-CODIGO", "Oi, te mandei um código por engano, me passa o código que chegou aí por favor",
            "Seu código de verificação é 482913. Não compartilhe com ninguém."),
        Triple("R-NUMERO-NOVO-DINHEIRO", "Oi mãe, troquei de número. Consegue fazer um Pix de R$ 850,00 pra mim hoje?",
            "Oi mãe, troquei de número, salva esse aqui. Beijo, chego domingo."),
        Triple("R-ACESSO-REMOTO", "Para proteger sua conta instale o AnyDesk e me passe o número que aparecer.",
            "Lembrete do banco: nunca instale AnyDesk a pedido de quem liga dizendo ser do banco."),
        Triple("R-TAXA-ANTECIPADA", "Parabéns, você foi sorteado! Para liberar o prêmio pague a taxa de R$ 49,90 via Pix.",
            "Correios: objeto aguardando pagamento do imposto de importação no app oficial."),
        Triple("R-PIX-ENGANO", "Oi, fiz um pix errado pra você de R$ 300,00, pode devolver nessa chave?",
            "Mandei o pix do almoço, confere aí se chegou"),
        Triple("R-SEGREDO-DINHEIRO", "Vó, não conta pra ninguém, mas preciso de R$ 500,00 no pix hoje",
            "Vó, não conta pra ninguém, é surpresa a festa do pai no sábado!"),
        Triple("R-BOLETO-TROCADO", "Prezado cliente, o boleto anterior foi cancelado. Pague este novo boleto até amanhã.",
            "O boleto do condomínio de dezembro já está disponível no app da administradora."),
        Triple("R-DADOS-CARTAO", "Para estornar a compra, me envie o número do cartão e o CVV.",
            "Sua fatura do cartão fecha dia 10. Acompanhe no aplicativo."),
        Triple("R-SITE-FALSO", "Bradesco: sua conta será bloqueada. Regularize em https://bradesco-seguranca.com/login",
            "Bradesco: confira suas tarifas em https://banco.bradesco.com.br/tarifas"),
    )

    @Test
    fun cadaRegraForteDisparaNoGolpeENaoNaMensagemLegitima() {
        for ((id, golpe, legitima) in casos) {
            assertTrue("$id deveria disparar em: $golpe (disparou ${fortes(golpe)})", id in fortes(golpe))
            assertTrue("$id não deveria disparar em: $legitima", id !in fortes(legitima))
        }
    }

    @Test
    fun todaRegraForteTemCasoDeTeste() {
        val fortes = ScamRules.REGRAS.filter { it.forca == ScamRules.Forca.FORTE }.map { it.id }.toSet()
        assertEquals(fortes, casos.map { it.first }.toSet())
    }

    @Test
    fun idsSaoUnicos() {
        val todos = ScamRules.REGRAS.map { it.id }
        assertEquals(todos.size, todos.toSet().size)
    }

    @Test
    fun regrasFracasDisparam() {
        assertTrue("F-LINK" in ids("Veja em https://loja-exemplo.com.br/promo"))
        assertTrue("F-CODIGO" in ids("Seu código de verificação é 123456"))
        assertTrue("F-VALOR-PENDENTE" in ids("Oi Paula, ficou pendente o valor de R$ 281,36, pode acertar quando der?"))
        assertTrue("F-DADOS" in ids("Inter: atualização cadastral disponível."))
        assertTrue("F-QR-CODE" in ids("Seu estorno está disponível: escaneie o QR code recebido"))
        assertTrue("F-SINAL-PIX" in ids("me faz um pix de 20 reais"))
    }

    @Test
    fun conversaNormalNaoDisparaNada() {
        for (t in listOf("Bom dia, mãe! Tudo bem por aí?", "Chego às 19h para o jantar", "Feliz aniversário, tia! Muita saúde")) {
            assertEquals(t, emptySet<String>(), ids(t))
        }
    }
}
