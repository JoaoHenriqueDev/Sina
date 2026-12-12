package br.ia.sina.protection

import br.ia.sina.protection.DomainCheck.Resultado.DESCONHECIDO
import br.ia.sina.protection.DomainCheck.Resultado.IMITACAO
import br.ia.sina.protection.DomainCheck.Resultado.OFICIAL
import org.junit.Assert.assertEquals
import org.junit.Test

class DomainCheckTest {

    @Test
    fun dominioRegistravel() {
        assertEquals("bradesco.com.br", DomainCheck.registravel("banco.bradesco.com.br"))
        assertEquals("fazenda.gov.br", DomainCheck.registravel("www.receita.fazenda.gov.br"))
        assertEquals("golpe.github.io", DomainCheck.registravel("golpe.github.io"))
        assertEquals("atualiza.xyz", DomainCheck.registravel("bradesco.com.br.atualiza.xyz"))
        assertEquals("x.sites.google.com", DomainCheck.registravel("x.sites.google.com"))
    }

    @Test
    fun oficiais() {
        for (h in listOf("banco.bradesco.com.br", "www.caixa.gov.br", "servicos.receita.fazenda.gov.br", "gov.br", "nubank.com.br", "rastreamento.correios.com.br")) {
            assertEquals(h, OFICIAL, DomainCheck.avaliar(h))
        }
    }

    @Test
    fun imitacoes() {
        for (h in listOf(
            "bradesco-seguranca.com", "bradesco.com.br.atualiza.xyz", "c0rreios.com", "correios-taxa.net", "caixa-seguro.com",
            "gov-br.online", "itau-br.net", "nubank.app.br", "bradescco.com", "santandre.com", "xn--itu-xla.com", "nubank.vercel.app",
        )) {
            assertEquals(h, IMITACAO, DomainCheck.avaliar(h))
        }
    }

    @Test
    fun hospedagemCompartilhadaNuncaEhOficial() {
        assertEquals(DESCONHECIDO, DomainCheck.avaliar("minhaloja.github.io"))
        assertEquals(DESCONHECIDO, DomainCheck.avaliar("promo.wixsite.com"))
    }

    @Test
    fun palavrasComunsNaoSaoImitacao() {
        for (h in listOf("caixadeferramentas.com.br", "receitasdavovo.com.br", "correio-do-povo.com.br", "claroquesim.com.br", "loja-exemplo.com.br")) {
            assertEquals(h, DESCONHECIDO, DomainCheck.avaliar(h))
        }
    }

    @Test
    fun hostsDoTextoAnonimizado() {
        assertEquals(listOf("bit.ly", "gov.br"), DomainCheck.hosts("veja [LINK:bit.ly] e [LINK:gov.br]"))
    }
}
