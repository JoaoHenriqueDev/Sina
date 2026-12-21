package br.ia.sina.protection

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import br.ia.sina.container
import br.ia.sina.data.LocalAlert
import br.ia.sina.data.MessageSource
import br.ia.sina.data.Verdict
import br.ia.sina.data.api.AnalyzeRequest
import br.ia.sina.data.api.HeartbeatRequest
import br.ia.sina.data.api.toApiError
import java.io.IOException
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit

class AnalysisWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val source = inputData.getString(KEY_SOURCE)?.let { runCatching { MessageSource.valueOf(it) }.getOrNull() }
            ?: return Result.failure()
        val text = inputData.getString(KEY_TEXT) ?: return Result.failure()
        val signals = inputData.getStringArray(KEY_SIGNALS)?.toList().orEmpty()
        val receivedAt = inputData.getLong(KEY_RECEIVED_AT, System.currentTimeMillis())
        val messageCount = inputData.getInt(KEY_COUNT, 1).coerceIn(1, 50)
        val context = inputData.getString(KEY_CONTEXT)
        val rules = inputData.getStringArray(KEY_RULES)?.toList().orEmpty()
        val localId = inputData.getString(KEY_LOCAL_ALERT_ID)
        val localVerdict = inputData.getString(KEY_LOCAL_VERDICT)?.let { runCatching { Verdict.valueOf(it) }.getOrNull() }
        if (System.currentTimeMillis() - receivedAt > MAX_AGE_MS) return reserva(source, receivedAt, localId)

        val c = applicationContext.container
        if (c.prefs.current().let { it.deviceToken == null && it.profile == null }) return Result.success()
        return try {
            c.devices.ensureRegistered()
            val response = c.api.analyze(
                AnalyzeRequest(source.name, text, signals, Instant.ofEpochMilli(receivedAt).toString(), messageCount, context,
                    localVerdict?.name, rules.ifEmpty { null }),
            )
            runCatching { c.api.heartbeat(HeartbeatRequest(ListenerStatus.isEnabled(applicationContext))) }
            val cloud = runCatching { Verdict.valueOf(response.verdict) }.getOrDefault(Verdict.SAFE)
            val local = localId?.let { c.alerts.get(it) }
            // A nuvem só aumenta o alerta: o mais grave entre o alerta do celular e a resposta da nuvem.
            if (local != null && grau(cloud) <= grau(local.verdict)) {
                c.alerts.add(local.copy(guardianNotified = local.guardianNotified || response.guardianNotified))
            } else if (cloud != Verdict.SAFE) {
                val alert = LocalAlert(
                    id = local?.id ?: UUID.randomUUID().toString(),
                    verdict = cloud,
                    scamType = response.scamType,
                    source = source,
                    receivedAtMillis = receivedAt,
                    elderlyMessage = response.elderlyMessage,
                    guardianNotified = response.guardianNotified,
                )
                c.alerts.add(alert)
                AlertNotifier.show(applicationContext, alert)
            }
            Result.success()
        } catch (e: IOException) {
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else reserva(source, receivedAt, localId)
        } catch (e: Exception) {
            val api = e.toApiError() ?: throw e
            if ((api.httpStatus == 429 || api.httpStatus >= 500) && runAttemptCount < MAX_ATTEMPTS) Result.retry()
            else reserva(source, receivedAt, localId)
        }
    }

    /** A nuvem não respondeu: se houve regra forte e ainda não há alerta local, mostra o alerta de reserva. */
    private suspend fun reserva(source: MessageSource, receivedAt: Long, localId: String?): Result {
        val fortes = inputData.getStringArray(KEY_STRONG)?.toList().orEmpty()
        if (localId == null && fortes.isNotEmpty()) {
            val acertos = fortes.mapNotNull { id -> ScamRules.todas().firstOrNull { it.id == id } }
                .map { ScamRules.Acerto(it.id, it.forca, it.tipo, it.motivo) }
            SmartFilter.alertaLocal(applicationContext, source, receivedAt, Verdict.SUSPICIOUS, acertos)
        }
        return Result.success()
    }

    companion object {
        private const val KEY_SOURCE = "source"
        private const val KEY_TEXT = "text"
        private const val KEY_SIGNALS = "signals"
        private const val KEY_RECEIVED_AT = "received_at"
        private const val KEY_COUNT = "message_count"
        private const val KEY_CONTEXT = "context"
        private const val KEY_RULES = "rules"
        private const val KEY_STRONG = "strong_rules"
        private const val KEY_LOCAL_ALERT_ID = "local_alert_id"
        private const val KEY_LOCAL_VERDICT = "local_verdict"
        private const val MAX_ATTEMPTS = 5
        private const val MAX_AGE_MS = 30 * 60 * 1000L

        private fun grau(v: Verdict) = when (v) { Verdict.SAFE -> 0; Verdict.SUSPICIOUS -> 1; Verdict.SCAM -> 2 }

        fun enqueue(context: Context, batch: MessageBatch, decisao: DecisionPolicy.Decisao? = null, local: LocalAlert? = null) {
            val request = OneTimeWorkRequestBuilder<AnalysisWorker>()
                .setInputData(
                    workDataOf(
                        KEY_SOURCE to batch.source.name,
                        KEY_TEXT to batch.text,
                        KEY_SIGNALS to batch.signals.map { it.name }.toTypedArray(),
                        KEY_RECEIVED_AT to batch.firstReceivedAt,
                        KEY_COUNT to batch.messageCount,
                        KEY_CONTEXT to batch.context,
                        KEY_RULES to decisao?.regras.orEmpty().map { it.id }.toTypedArray(),
                        KEY_STRONG to decisao?.fortes.orEmpty().map { it.id }.toTypedArray(),
                        KEY_LOCAL_ALERT_ID to local?.id,
                        KEY_LOCAL_VERDICT to local?.verdict?.name,
                    ),
                )
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueue(request)
        }
    }
}
