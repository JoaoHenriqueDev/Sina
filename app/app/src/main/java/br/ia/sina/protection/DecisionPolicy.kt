package br.ia.sina.protection

/**
 * Política de decisão no celular (aprovada em 10/12/2026):
 *  regra forte + IA "golpe"            -> alerta na hora e nuvem
 *  regra forte + IA seguro/incerto     -> nuvem (sem resposta da nuvem: alerta de reserva SUSPICIOUS)
 *  regra fraca ou IA golpe/incerto     -> nuvem
 *  nenhuma regra + IA seguro           -> fica no celular, só com o filtro inteligente ligado
 */
object DecisionPolicy {
    enum class Ia { SEGURO, INCERTO, GOLPE }
    enum class Acao { ALERTA_E_NUVEM, NUVEM, FICA }

    data class Decisao(val acao: Acao, val ia: Ia, val risco: Double?, val regras: List<ScamRules.Acerto>) {
        val fortes: List<ScamRules.Acerto> get() = regras.filter { it.forca == ScamRules.Forca.FORTE }
    }

    /** Sem limiarAlerta a IA nunca diz "golpe". Nota ausente (erro no filtro) = incerto. */
    fun faixa(risco: Double?, limiar: Double, limiarAlerta: Double?): Ia = when {
        risco == null || risco.isNaN() -> Ia.INCERTO
        limiarAlerta != null && risco >= limiarAlerta -> Ia.GOLPE
        risco < limiar -> Ia.SEGURO
        else -> Ia.INCERTO
    }

    fun decidir(regras: List<ScamRules.Acerto>, ia: Ia, risco: Double?, ficaLigado: Boolean): Decisao {
        val forte = regras.any { it.forca == ScamRules.Forca.FORTE }
        val acao = when {
            forte && ia == Ia.GOLPE -> Acao.ALERTA_E_NUVEM
            regras.isEmpty() && ia == Ia.SEGURO && ficaLigado -> Acao.FICA
            else -> Acao.NUVEM
        }
        return Decisao(acao, ia, risco, regras)
    }
}
