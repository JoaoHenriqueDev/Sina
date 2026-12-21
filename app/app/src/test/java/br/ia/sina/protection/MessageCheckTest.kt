package br.ia.sina.protection

import br.ia.sina.data.Verdict
import br.ia.sina.protection.DecisionPolicy.Acao
import br.ia.sina.protection.DecisionPolicy.Ia
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Sem resposta da API, a conferência mostra só o que as regras do celular viram. */
class MessageCheckTest {
    private val forte = ScamRules.Acerto("R-CONTA-SEGURA", ScamRules.Forca.FORTE, "FALSE_BANK", "Pede para mover dinheiro para uma conta segura")
    private val fraca = ScamRules.Acerto("F-LINK", ScamRules.Forca.FRACA, "PHISHING_LINK", "Tem link")

    private fun local(acao: Acao, vararg regras: ScamRules.Acerto) =
        MessageCheck.local(DecisionPolicy.Decisao(acao, Ia.INCERTO, null, regras.toList()), "texto")

    @Test
    fun regraForteComIaGolpeEGolpe() {
        val r = local(Acao.ALERTA_E_NUVEM, forte)
        assertEquals(Verdict.SCAM, r.verdict)
        assertEquals("FALSE_BANK", r.scamType)
        assertTrue(r.semInternet)
        assertTrue(r.mensagem.startsWith("Pede para mover dinheiro"))
    }

    @Test
    fun regraForteSozinhaESuspeita() {
        assertEquals(Verdict.SUSPICIOUS, local(Acao.NUVEM, forte).verdict)
    }

    @Test
    fun semRegraForteNaoDaParaConferir() {
        val r = local(Acao.NUVEM, fraca)
        assertNull(r.verdict)
        assertTrue(r.mensagem.contains("não pague"))
        assertNull(local(Acao.NUVEM).verdict)
    }
}
