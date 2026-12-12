package br.ia.sina.filter

import org.json.JSONObject
import java.text.Normalizer
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Filtro inteligente no celular do Sina.
 *
 * Recebe o texto do lote JÁ ANONIMIZADO (o mesmo que o MessageBatcher enviaria) e os sinais locais
 * do Anonymizer, e decide: FICA (claramente normal, nada sai do celular) ou ENVIAR (vai para a IA na nuvem).
 * Não dispara avisos. Na dúvida, ENVIAR.
 *
 * Kotlin puro: só a stdlib e org.json (que já vem embutido no Android).
 * Reproduz exatamente src/features.py e src/infer.py; o ParityTest garante isso.
 */
class LocalFilter(modelJson: String) {

    enum class Modo { DESLIGADO, SOMBRA, ATIVO }
    enum class Rota { FICA, ENVIAR }
    data class Decisao(val rota: Rota, val risco: Double, val regra: String?)

    val versao: String
    val limiar: Double
    /** Nota a partir da qual a IA diz "golpe" (alerta imediato junto com regra forte). Ausente = nunca. */
    val limiarAlerta: Double?
    val modoPadrao: Modo
    private val index: HashMap<String, Int>
    private val idf: DoubleArray
    private val coef: DoubleArray
    private val intercept: Double
    private val sinaisRegra: List<String>
    private val trechos: List<String>

    init {
        val m = JSONObject(modelJson)
        versao = m.getString("versao")
        limiar = m.getDouble("limiar")
        limiarAlerta = m.optDouble("limiar_alerta").takeUnless { it.isNaN() }
        modoPadrao = Modo.valueOf(m.optString("modo_padrao", "SOMBRA"))
        val vocab = m.getJSONArray("vocab")
        index = HashMap(vocab.length() * 2)
        for (i in 0 until vocab.length()) index[vocab.getString(i)] = i
        idf = m.getJSONArray("idf").let { a -> DoubleArray(a.length()) { a.getDouble(it) } }
        coef = m.getJSONArray("coef").let { a -> DoubleArray(a.length()) { a.getDouble(it) } }
        intercept = m.getDouble("intercept")
        val regras = m.getJSONObject("regras")
        sinaisRegra = regras.getJSONArray("sinais").let { a -> List(a.length()) { a.getString(it) } }
        trechos = regras.getJSONArray("trechos").let { a -> List(a.length()) { a.getString(it) } }
    }

    /** [sinais]: nomes de LocalSignal do lote (ex.: "PIX_REQUEST"). */
    fun classify(texto: String, sinais: Collection<String> = emptyList()): Decisao {
        val regra = regra(texto, sinais)
        val p = risco(texto)
        return Decisao(if (regra != null || p >= limiar) Rota.ENVIAR else Rota.FICA, p, regra)
    }

    /** Só no modo ATIVO uma mensagem deixa de ir para a nuvem. Em SOMBRA, o app registra a decisão e envia tudo. */
    fun reter(decisao: Decisao, modo: Modo): Boolean = modo == Modo.ATIVO && decisao.rota == Rota.FICA

    fun regra(texto: String, sinais: Collection<String>): String? {
        for (s in sinais) if (s in sinaisRegra) return "sinal:$s"
        val n = normalize(texto)
        for (t in trechos) if (n.contains(t)) return "trecho:$t"
        return null
    }

    fun risco(texto: String): Double {
        val counts = LinkedHashMap<Int, Int>() // ordem de primeira aparição, igual ao Python
        for (f in features(texto)) {
            val i = index[f] ?: continue
            counts[i] = (counts[i] ?: 0) + 1
        }
        val idx = IntArray(counts.size)
        val vals = DoubleArray(counts.size)
        var k = 0
        for ((i, c) in counts) {
            idx[k] = i
            vals[k] = (1.0 + ln(c.toDouble())) * idf[i]
            k++
        }
        var sq = 0.0
        for (v in vals) sq += v * v
        val norm = sqrt(sq)
        var z = intercept
        if (norm > 0) for (j in idx.indices) z += coef[idx[j]] * (vals[j] / norm)
        return sigmoid(z)
    }

    companion object {
        /** Mesmo conjunto de str.isspace() do Python. */
        private val SPACES: Set<Int> = (listOf(9, 10, 11, 12, 13, 28, 29, 30, 31, 32, 0x85, 0xA0, 0x1680) +
            (0x2000..0x200A) + listOf(0x2028, 0x2029, 0x202F, 0x205F, 0x3000)).toHashSet()

        fun normalize(text: String): String {
            val nfd = Normalizer.normalize(text, Normalizer.Form.NFD)
            val semMarcas = StringBuilder(nfd.length)
            nfd.codePoints().forEach { cp ->
                if (Character.getType(cp) != Character.NON_SPACING_MARK.toInt()) semMarcas.appendCodePoint(cp)
            }
            val out = StringBuilder(semMarcas.length)
            semMarcas.toString().lowercase().codePoints().forEach { cp ->
                when {
                    cp in 48..57 -> out.append('0')
                    cp in SPACES -> out.append(' ')
                    else -> out.appendCodePoint(cp)
                }
            }
            return out.split(' ').filter { it.isNotEmpty() }.joinToString(" ")
        }

        fun features(text: String): List<String> {
            val norm = normalize(text)
            val words = if (norm.isEmpty()) emptyList() else norm.split(' ')
            val out = ArrayList<String>(words.size * 20)
            for (w in words) out.add("w:$w")
            for (i in 0 until words.size - 1) out.add("w:" + words[i] + " " + words[i + 1])
            for (w in words) {
                val cps = " $w ".codePoints().toArray() // por código Unicode, nunca UTF-16
                for (n in 2..5) for (i in 0..cps.size - n) out.add("c:" + String(cps, i, n))
            }
            return out
        }

        fun sigmoid(z: Double): Double = if (z >= 0) 1.0 / (1.0 + exp(-z)) else exp(z).let { it / (1.0 + it) }
    }
}
