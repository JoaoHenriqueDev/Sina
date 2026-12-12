package br.ia.sina.protection

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import br.ia.sina.container
import br.ia.sina.data.LocalAlert
import br.ia.sina.data.MessageSource
import br.ia.sina.data.Verdict
import br.ia.sina.filter.LocalFilter
import br.ia.sina.filter.LocalFilter.Modo
import br.ia.sina.protection.DecisionPolicy.Acao
import br.ia.sina.protection.DecisionPolicy.Ia
import java.util.UUID

/**
 * Regras do celular + filtro com IA (assets/filter-model.json, gerado em ~/sina-filter), decididos pela [DecisionPolicy].
 * O interruptor (ATIVO/DESLIGADO) só controla a linha "fica no celular". Regras e alerta imediato funcionam sempre.
 * Qualquer erro = nuvem. Nada deixa de ser analisado por falha.
 */
object SmartFilter {
    private const val PREFS = "sina_filtro"

    // Desligado de fábrica: o filtro ainda deixa passar golpe de tipo novo (5 de 800 no teste v5, 10/12/2026).
    private val MODO_PADRAO = Modo.DESLIGADO

    @Volatile
    private var filter: LocalFilter? = null

    fun get(context: Context): LocalFilter = filter ?: synchronized(this) {
        filter ?: LocalFilter(context.assets.open("filter-model.json").bufferedReader().use { it.readText() }).also { filter = it }
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun modo(context: Context): Modo =
        runCatching { Modo.valueOf(prefs(context).getString("modo", null) ?: MODO_PADRAO.name) }.getOrDefault(MODO_PADRAO)

    fun setModo(context: Context, modo: Modo) = prefs(context).edit().putString("modo", modo.name).apply()

    fun decidir(context: Context, texto: String, sinais: Collection<LocalSignal>): DecisionPolicy.Decisao = runCatching {
        val regras = ScamRules.avaliar(texto, sinais)
        val f = runCatching { get(context) }.getOrNull()
        val risco = f?.let { runCatching { it.risco(texto) }.getOrNull() }
        val ia = if (f == null) Ia.INCERTO else DecisionPolicy.faixa(risco, f.limiar, f.limiarAlerta)
        DecisionPolicy.decidir(regras, ia, risco, modo(context) == Modo.ATIVO)
    }.getOrElse { DecisionPolicy.Decisao(Acao.NUVEM, Ia.INCERTO, null, emptyList()) }

    fun decidir(context: Context, batch: MessageBatch): DecisionPolicy.Decisao =
        decidir(context, batch.text, batch.signals).also { registrar(context, it.acao == Acao.FICA) }

    /** Para a tela de teste: anonimiza como o app faz e decide. */
    fun classificar(context: Context, texto: String): DecisionPolicy.Decisao {
        val a = Anonymizer.anonymize(texto)
        return decidir(context, a.text, a.signals)
    }

    /** Alerta gerado no próprio celular (regra forte). A nuvem depois só pode aumentar a gravidade. */
    suspend fun alertaLocal(context: Context, source: MessageSource, receivedAt: Long, verdict: Verdict, fortes: List<ScamRules.Acerto>): LocalAlert {
        val motivo = fortes.firstOrNull()?.motivo?.let { "$it. " }.orEmpty()
        val alert = LocalAlert(
            id = UUID.randomUUID().toString(),
            verdict = verdict,
            scamType = fortes.firstOrNull()?.tipo,
            source = source,
            receivedAtMillis = receivedAt,
            elderlyMessage = motivo + "Não faça Pix, não passe códigos nem senhas. Ligue para alguém de confiança no número de sempre.",
            guardianNotified = false,
        )
        context.container.alerts.add(alert)
        AlertNotifier.show(context, alert)
        return alert
    }

    fun online(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }.getOrDefault(false)

    data class Estatisticas(val retidos: Int, val total: Int)

    fun estatisticas(context: Context) = prefs(context).let { Estatisticas(it.getInt("retidos", 0), it.getInt("total", 0)) }

    @Synchronized
    private fun registrar(context: Context, reter: Boolean) {
        val p = prefs(context)
        p.edit().putInt("total", p.getInt("total", 0) + 1).putInt("retidos", p.getInt("retidos", 0) + if (reter) 1 else 0).apply()
    }
}
