package br.ia.sina.ui.elder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.unit.dp
import br.ia.sina.container
import br.ia.sina.data.api.toApiError
import br.ia.sina.ui.components.DarkButton
import br.ia.sina.ui.components.DarkPage
import br.ia.sina.ui.components.Divider
import br.ia.sina.ui.components.HeroText
import br.ia.sina.ui.components.HeroTitle
import br.ia.sina.ui.components.LineIcons
import br.ia.sina.ui.components.Pill
import br.ia.sina.ui.components.Sheet
import br.ia.sina.ui.components.SheetSection
import br.ia.sina.ui.components.SinaText
import br.ia.sina.ui.components.TopBar
import br.ia.sina.ui.components.WhiteCard
import br.ia.sina.ui.theme.SinaColors
import kotlinx.coroutines.launch

/**
 * Passos depois de um Pix para golpista, conforme o Banco Central (contestação pelo MED) e a Polícia Civil de SP.
 * Não promete devolução: o banco analisa e só devolve se houver saldo na conta de quem recebeu.
 */
val PAID_STEPS = listOf(
    "Ligue agora para o seu banco" to
        "Use o número que está no app do banco ou atrás do cartão, nunca um número da conversa. Diga que fez um Pix por golpe e peça a contestação. No app do banco também pode haver a opção de contestar o Pix. Quanto antes, melhor.",
    "Guarde o comprovante" to "Tire um print do comprovante do Pix e guarde.",
    "Não apague a conversa" to "A conversa com o golpista é prova. Não apague e não bloqueie antes de tirar prints.",
    "Registre um boletim de ocorrência" to
        "Pode ser pela internet, na delegacia online do seu estado. Em São Paulo: Delegacia Digital da Polícia Civil.",
    "Troque suas senhas" to "Se você passou alguma senha ou código, troque a senha do banco e do e-mail.",
)

private sealed interface Notify {
    data object Idle : Notify
    data object Sending : Notify
    data class Sent(val notified: Boolean) : Notify
    data class Failed(val message: String) : Notify
}

@Composable
fun PaidScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var notify by remember { mutableStateOf<Notify>(Notify.Idle) }

    DarkPage {
        TopBar("Fiz um Pix", onBack)
        Column(
            Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HeroTitle("Calma. Faça isto agora.", size = 34, line = 40)
            HeroText("O banco analisa o seu pedido. A devolução não é garantida, mas pedir rápido aumenta a chance.", large = true)
        }
        Sheet(PaddingValues(start = 16.dp, end = 16.dp, top = 28.dp), gap = 16.dp) {
            SheetSection("Passo a passo", Modifier.padding(horizontal = 8.dp))
            WhiteCard {
                PAID_STEPS.forEachIndexed { i, (title, text) ->
                    if (i > 0) Divider()
                    Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("${i + 1}.", style = SinaText.medium(18), color = SinaColors.ScamStrong)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(title, style = SinaText.medium(17), color = SinaColors.TextPrimary)
                            Text(text, style = SinaText.body(15, 22), color = SinaColors.TextSecondary)
                        }
                    }
                }
            }
            when (val n = notify) {
                is Notify.Sent -> if (n.notified) {
                    Pill(
                        "Sua família foi avisada", SinaColors.SafeContainer, SinaColors.OnSafeContainer, icon = LineIcons.Check,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                } else {
                    Text(
                        "Nenhum familiar está ligado ao Sina, então ninguém foi avisado. Ligue para alguém de confiança.",
                        style = SinaText.body(15, 22),
                        color = SinaColors.TextPrimary,
                        modifier = Modifier.padding(horizontal = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
                is Notify.Failed -> Text(
                    n.message,
                    style = SinaText.body(15, 22),
                    color = SinaColors.ScamStrong,
                    modifier = Modifier.padding(horizontal = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
                else -> Unit
            }
            DarkButton(
                if (notify == Notify.Sending) "Avisando…" else "Avisar minha família",
                onClick = {
                    notify = Notify.Sending
                    scope.launch {
                        notify = try {
                            context.container.devices.ensureRegistered()
                            Notify.Sent(context.container.api.reportPaid().guardianNotified)
                        } catch (e: Exception) {
                            Notify.Failed(
                                if (e.toApiError()?.httpStatus == 429) "Sua família já foi avisada há pouco."
                                else "Não foi possível avisar agora. Confira a internet e tente de novo, ou ligue para seu familiar.",
                            )
                        }
                    }
                },
                enabled = notify == Notify.Idle || notify is Notify.Failed,
                modifier = Modifier.fillMaxWidth(),
                icon = LineIcons.Phone,
            )
        }
    }
}

/** Botão vermelho "caí no golpe", na tela inicial e no aviso. */
@Composable
fun PaidButton(onClick: () -> Unit) {
    DarkButton("Fiz um Pix e acho que foi golpe", onClick = onClick, modifier = Modifier.fillMaxWidth(), container = SinaColors.ScamStrong)
}
