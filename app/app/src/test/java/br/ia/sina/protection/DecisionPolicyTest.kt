package br.ia.sina.protection

import br.ia.sina.protection.DecisionPolicy.Acao
import br.ia.sina.protection.DecisionPolicy.Ia
import org.junit.Assert.assertEquals
import org.junit.Test

class DecisionPolicyTest {
    private val forte = ScamRules.Acerto("R-CONTA-SEGURA", ScamRules.Forca.FORTE, "FALSE_BANK", "x")
    private val fraca = ScamRules.Acerto("F-LINK", ScamRules.Forca.FRACA, "PHISHING_LINK", "x")

    private fun acao(regras: List<ScamRules.Acerto>, ia: Ia, fica: Boolean = true) = DecisionPolicy.decidir(regras, ia, 0.5, fica).acao

    @Test
    fun tabelaAprovada() {
        assertEquals(Acao.ALERTA_E_NUVEM, acao(listOf(forte), Ia.GOLPE))
        assertEquals(Acao.ALERTA_E_NUVEM, acao(listOf(forte, fraca), Ia.GOLPE))
        assertEquals(Acao.NUVEM, acao(listOf(forte), Ia.SEGURO))
        assertEquals(Acao.NUVEM, acao(listOf(forte), Ia.INCERTO))
        assertEquals(Acao.NUVEM, acao(emptyList(), Ia.GOLPE))
        assertEquals(Acao.NUVEM, acao(emptyList(), Ia.INCERTO))
        assertEquals(Acao.NUVEM, acao(listOf(fraca), Ia.SEGURO))
        assertEquals(Acao.NUVEM, acao(listOf(fraca), Ia.GOLPE))
        assertEquals(Acao.FICA, acao(emptyList(), Ia.SEGURO))
    }

    @Test
    fun comInterruptorDesligadoNadaFicaNoCelular() {
        assertEquals(Acao.NUVEM, acao(emptyList(), Ia.SEGURO, fica = false))
        assertEquals(Acao.ALERTA_E_NUVEM, acao(listOf(forte), Ia.GOLPE, fica = false))
    }

    @Test
    fun faixasDaIa() {
        assertEquals(Ia.SEGURO, DecisionPolicy.faixa(0.01, 0.03, 0.9))
        assertEquals(Ia.INCERTO, DecisionPolicy.faixa(0.5, 0.03, 0.9))
        assertEquals(Ia.GOLPE, DecisionPolicy.faixa(0.95, 0.03, 0.9))
        assertEquals("sem limiar de alerta a IA nunca diz golpe", Ia.INCERTO, DecisionPolicy.faixa(0.99, 0.03, null))
        assertEquals("erro no filtro = incerto", Ia.INCERTO, DecisionPolicy.faixa(null, 0.03, 0.9))
        assertEquals(Ia.INCERTO, DecisionPolicy.faixa(Double.NaN, 0.03, 0.9))
    }
}
