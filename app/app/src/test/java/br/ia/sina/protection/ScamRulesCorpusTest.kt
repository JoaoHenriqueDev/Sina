package br.ia.sina.protection

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Regra forte = zero disparo em mensagem normal. Corpus (já anonimizado) gerado em ~/sina-filter:
 *   SINA_CORPUS=~/sina-filter/corpus_regras.jsonl ./gradlew testDebugUnitTest
 * Sem a variável o teste é pulado (o corpus é sintético e não fica no repositório).
 */
class ScamRulesCorpusTest {

    @Test
    fun regrasFortesNaoDisparamEmMensagemNormal() {
        val path = System.getenv("SINA_CORPUS")
        assumeTrue("SINA_CORPUS não definido", path != null && File(path).exists())
        val linhas = File(path!!).readLines().filter { it.isNotBlank() }.map { l -> Json.parseToJsonElement(l).jsonObject.mapValues { it.value.jsonPrimitive.content } }
        val falsos = mutableMapOf<String, MutableList<String>>()
        val cobertura = mutableMapOf<String, Int>()
        var riscoComForte = 0
        var risco = 0
        for (o in linhas) {
            val fortes = ScamRules.avaliar(o.getValue("texto")).filter { it.forca == ScamRules.Forca.FORTE }
            if (o.getValue("rotulo") == "normal") {
                fortes.forEach { falsos.getOrPut(it.id) { mutableListOf() } += o.getValue("fonte") + " :: " + o.getValue("texto") }
            } else {
                risco++
                if (fortes.isNotEmpty()) riscoComForte++
                fortes.forEach { cobertura.merge(it.id, 1, Int::plus) }
            }
        }
        println("Golpes com regra forte: $riscoComForte de $risco (${"%.1f".format(100.0 * riscoComForte / risco)}%)")
        cobertura.toSortedMap().forEach { (id, n) -> println("  $id: $n golpes") }
        falsos.forEach { (id, l) -> println("FALSO POSITIVO $id (${l.size}):\n  " + l.take(5).joinToString("\n  ")) }
        assertTrue("Regras fortes dispararam em mensagens normais: ${falsos.mapValues { it.value.size }}", falsos.isEmpty())
    }
}
