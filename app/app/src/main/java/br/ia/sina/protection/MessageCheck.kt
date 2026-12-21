package br.ia.sina.protection

import android.content.Context
import android.net.Uri
import br.ia.sina.container
import br.ia.sina.data.LocalAlert
import br.ia.sina.data.MessageSource
import br.ia.sina.data.Verdict
import br.ia.sina.data.api.AnalyzeRequest
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.time.Instant
import java.util.UUID

/**
 * "Conferir uma mensagem": texto colado ou compartilhado, ou print lido no aparelho.
 * Mesmo caminho das notificações: anonimiza, passa pelas regras e pelo filtro do celular e pergunta à API.
 * A pessoa está esperando, então a API é chamada na hora com tempo limite; sem resposta, vale só o que o celular viu.
 */
object MessageCheck {
    private const val TIMEOUT_MS = 20_000L

    /** Limite do texto bruto antes da anonimização, só para não rodar as regex num texto enorme. */
    private const val MAX_RAW = 20_000

    /** verdict null: sem internet e sem nenhum sinal claro no celular, ou seja, não deu para conferir. */
    data class Resultado(
        val verdict: Verdict?,
        val scamType: String?,
        val mensagem: String,
        val familiaAvisada: Boolean,
        val semInternet: Boolean,
        val textoEnviado: String,
    )

    /** Lê o texto do print no próprio aparelho. A imagem não é salva nem enviada. */
    suspend fun lerImagem(context: Context, uri: Uri): String {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return try {
            recognizer.process(InputImage.fromFilePath(context, uri)).await().text
        } finally {
            recognizer.close()
        }
    }

    suspend fun conferir(context: Context, bruto: String, agora: Long = System.currentTimeMillis()): Resultado {
        val a = Anonymizer.anonymize(bruto.take(MAX_RAW)) // já corta em Anonymizer.MAX_LENGTH (1.000), o limite da API
        val d = SmartFilter.decidir(context, a.text, a.signals)
        val local = local(d, a.text)
        val c = context.container
        val resultado = try {
            withTimeout(TIMEOUT_MS) {
                c.devices.ensureRegistered()
                val r = c.api.analyze(
                    AnalyzeRequest(
                        MessageSource.SHARED.name, a.text, a.signals.map { it.name }, Instant.ofEpochMilli(agora).toString(),
                        localVerdict = local.verdict?.takeIf { d.acao == DecisionPolicy.Acao.ALERTA_E_NUVEM }?.name,
                        localRules = d.fortes.map { it.id }.ifEmpty { null },
                    ),
                )
                val nuvem = runCatching { Verdict.valueOf(r.verdict) }.getOrDefault(Verdict.SAFE)
                // A nuvem só aumenta o alerta do celular.
                if (local.verdict != null && grau(local.verdict) > grau(nuvem)) local.copy(familiaAvisada = r.guardianNotified)
                else Resultado(nuvem, r.scamType, r.elderlyMessage ?: mensagemPadrao(nuvem), r.guardianNotified, false, a.text)
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) throw e
            local
        }
        if (resultado.verdict != null && resultado.verdict != Verdict.SAFE) {
            c.alerts.add(
                LocalAlert(UUID.randomUUID().toString(), resultado.verdict, resultado.scamType, MessageSource.SHARED, agora,
                    resultado.mensagem, resultado.familiaAvisada),
            )
        }
        return resultado
    }

    /** O que o celular sozinho consegue dizer: vale quando a API não responde. */
    internal fun local(d: DecisionPolicy.Decisao, textoEnviado: String): Resultado {
        val motivo = d.fortes.firstOrNull()?.motivo?.let { "$it. " }.orEmpty()
        val verdict = when {
            d.acao == DecisionPolicy.Acao.ALERTA_E_NUVEM -> Verdict.SCAM
            d.fortes.isNotEmpty() -> Verdict.SUSPICIOUS
            else -> null
        }
        val mensagem = if (verdict == null) {
            "Não deu para conferir pela internet agora. O celular não achou sinal claro de golpe, mas na dúvida não pague nada e confirme com alguém de confiança."
        } else {
            motivo + "Não faça Pix, não passe códigos nem senhas. Ligue para alguém de confiança no número de sempre."
        }
        return Resultado(verdict, d.fortes.firstOrNull()?.tipo, mensagem, false, true, textoEnviado)
    }

    private fun mensagemPadrao(v: Verdict) = when (v) {
        Verdict.SAFE -> "Não encontramos sinais de golpe nesta mensagem. Mesmo assim, nunca passe senhas ou códigos."
        else -> "Não faça Pix, não passe códigos nem senhas. Ligue para alguém de confiança no número de sempre."
    }

    private fun grau(v: Verdict) = when (v) {
        Verdict.SAFE -> 0
        Verdict.SUSPICIOUS -> 1
        Verdict.SCAM -> 2
    }
}
