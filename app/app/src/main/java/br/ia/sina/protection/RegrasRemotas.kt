package br.ia.sina.protection

import android.content.Context
import br.ia.sina.data.api.SinaApi
import br.ia.sina.data.api.SinaJson
import kotlinx.serialization.Serializable
import java.io.File

/**
 * Regras e marcas extras publicadas na API (GET /v1/rules), para atualizar a detecção sem uma versão nova do app.
 * Só somam: uma regra com o ID de uma regra do app é ignorada, e não há como declarar um site oficial.
 * Sem internet, ou com um arquivo inválido, o app continua com o que já tem.
 */
object RegrasRemotas {
    @Serializable
    data class Arquivo(
        val regras: List<RegraJson> = emptyList(),
        val marcas: List<String> = emptyList(),
        val marcasLongas: List<String> = emptyList(),
    )

    @Serializable
    data class RegraJson(val id: String, val forca: String, val tipo: String, val motivo: String, val modo: String, val padroes: List<String>)

    private const val ARQUIVO = "regras-extras.json"
    private const val INTERVALO_MS = 6 * 60 * 60 * 1000L
    private val ID = Regex("(R|F)-[A-Z0-9-]+")
    private val MARCA = Regex("[a-z0-9]{3,30}")

    /** Instala as extras do JSON. Devolve false se o JSON não pôde ser lido; aí nada muda. */
    fun aplicar(json: String): Boolean {
        val a = runCatching { SinaJson.decodeFromString<Arquivo>(json) }.getOrNull() ?: return false
        val doApp = ScamRules.REGRAS.map { it.id }.toSet()
        ScamRules.extras = a.regras.take(200).filter { it.id !in doApp }.distinctBy { it.id }.mapNotNull(::regra)
        DomainCheck.marcasExtras = a.marcas.filter { MARCA.matches(it) }.toSet()
        DomainCheck.marcasLongasExtras = a.marcasLongas.filter { MARCA.matches(it) }.toSet()
        return true
    }

    /** Uma regra inválida (padrão que não compila, modo desconhecido...) é pulada sem derrubar as outras. */
    private fun regra(r: RegraJson): ScamRules.Regra? = runCatching {
        require(ID.matches(r.id) && r.padroes.isNotEmpty() && r.padroes.all { it.length <= 1000 })
        val dispara = when (r.modo) {
            "padrao" -> ScamRules.re(r.padroes.single())
            "semNegacao" -> ScamRules.semNegacao(r.padroes.single())
            "todos" -> ScamRules.todos(*r.padroes.toTypedArray())
            else -> error("modo desconhecido: ${r.modo}")
        }
        ScamRules.Regra(r.id, ScamRules.Forca.valueOf(r.forca), r.tipo, r.motivo, dispara)
    }.getOrNull()

    /** Na abertura do app: usa a última versão baixada. */
    fun carregar(context: Context) {
        val f = File(context.filesDir, ARQUIVO)
        if (f.exists()) aplicar(f.readText())
    }

    /** Baixa no máximo a cada 6 horas. Um erro de rede sobe para quem chamou. */
    suspend fun atualizar(context: Context, api: SinaApi) {
        val f = File(context.filesDir, ARQUIVO)
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < INTERVALO_MS) return
        val json = api.rules().string()
        if (aplicar(json)) f.writeText(json)
    }
}
