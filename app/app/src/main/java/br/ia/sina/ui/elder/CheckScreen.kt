package br.ia.sina.ui.elder

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import br.ia.sina.data.Verdict
import br.ia.sina.data.verdictTitle
import br.ia.sina.protection.MessageCheck
import br.ia.sina.ui.components.DarkButton
import br.ia.sina.ui.components.DarkPage
import br.ia.sina.ui.components.HeroText
import br.ia.sina.ui.components.HeroTitle
import br.ia.sina.ui.components.LineIcons
import br.ia.sina.ui.components.OutlineDarkButton
import br.ia.sina.ui.components.Pill
import br.ia.sina.ui.components.PlainButton
import br.ia.sina.ui.components.PushDown
import br.ia.sina.ui.components.Sheet
import br.ia.sina.ui.components.SheetSection
import br.ia.sina.ui.components.SinaText
import br.ia.sina.ui.components.TopBar
import br.ia.sina.ui.components.VerdictIcon
import br.ia.sina.ui.signup.FieldShape
import br.ia.sina.ui.signup.sinaFieldColors
import br.ia.sina.ui.theme.SinaColors
import kotlinx.coroutines.launch

/** O que chegou pelo menu Compartilhar de outro app. */
sealed interface SharedInput {
    data class Texto(val texto: String) : SharedInput
    data class Imagem(val uri: Uri) : SharedInput
}

private sealed interface CheckState {
    data object Escrevendo : CheckState
    data class Trabalhando(val etapa: String) : CheckState
    data class Pronto(val r: MessageCheck.Resultado) : CheckState
}

@Composable
fun CheckScreen(onDone: () -> Unit, compartilhado: SharedInput? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var texto by remember { mutableStateOf((compartilhado as? SharedInput.Texto)?.texto.orEmpty()) }
    var erro by remember { mutableStateOf<String?>(null) }
    var state by remember { mutableStateOf<CheckState>(CheckState.Escrevendo) }

    fun conferir(bruto: String) {
        if (bruto.isBlank()) {
            erro = "Cole ou escreva a mensagem que você quer conferir."
            return
        }
        erro = null
        state = CheckState.Trabalhando("Conferindo a mensagem…")
        scope.launch { state = CheckState.Pronto(MessageCheck.conferir(context, bruto)) }
    }

    fun lerPrint(uri: Uri) {
        erro = null
        state = CheckState.Trabalhando("Lendo o print…")
        scope.launch {
            val lido = runCatching { MessageCheck.lerImagem(context, uri) }.getOrNull()
            if (lido.isNullOrBlank()) {
                state = CheckState.Escrevendo
                erro = "Não consegui ler texto nesse print. Tente outro print ou cole a mensagem."
            } else {
                conferir(lido)
            }
        }
    }

    val escolherFoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(::lerPrint) }

    LaunchedEffect(compartilhado) {
        when (compartilhado) {
            is SharedInput.Imagem -> lerPrint(compartilhado.uri)
            is SharedInput.Texto -> conferir(compartilhado.texto)
            null -> Unit
        }
    }

    when (val s = state) {
        is CheckState.Pronto -> Resultado(s.r, onDone, onAgain = { texto = ""; state = CheckState.Escrevendo })
        is CheckState.Trabalhando -> DarkPage {
            TopBar("Conferir mensagem", onDone)
            HeroTitle(
                s.etapa,
                size = 32,
                line = 38,
                modifier = Modifier.padding(24.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        CheckState.Escrevendo -> DarkPage {
            TopBar("Conferir mensagem", onDone)
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HeroTitle("Recebeu algo estranho?", size = 34, line = 40)
                HeroText("Escolha um print da conversa ou cole o texto. O Sina diz se parece golpe.")
            }
            Sheet(PaddingValues(start = 24.dp, end = 24.dp, top = 28.dp), gap = 16.dp) {
                DarkButton("Escolher um print", onClick = {
                    escolherFoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }, modifier = Modifier.fillMaxWidth())
                Text("O print é lido aqui no celular e não é guardado.", style = SinaText.body(14, 20), color = SinaColors.TextSecondary)
                SheetSection("Ou cole a mensagem")
                OutlinedTextField(
                    value = texto,
                    onValueChange = { texto = it.take(5_000); erro = null },
                    label = { Text("Mensagem") },
                    minLines = 4,
                    textStyle = SinaText.body(16, 24),
                    shape = FieldShape,
                    colors = sinaFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                erro?.let {
                    Text(it, style = SinaText.body(15, 22), color = SinaColors.ScamStrong, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                PushDown()
                OutlineDarkButton("Conferir", onClick = { conferir(texto) })
            }
        }
    }
}

/** Mesmo visual do aviso (AlertScreen), com os casos "sem sinais de golpe" e "não deu para conferir". */
@Composable
private fun Resultado(r: MessageCheck.Resultado, onDone: () -> Unit, onAgain: () -> Unit) {
    val titulo = when (r.verdict) {
        null -> "Não deu para conferir agora"
        Verdict.SAFE -> "Não parece golpe."
        else -> verdictTitle(r.verdict)
    }
    val mensagem = if (r.verdict == null || r.verdict == Verdict.SAFE) r.mensagem else r.mensagem.removePrefix(titulo).trim()
    DarkPage {
        TopBar("Resultado", onDone, close = true)
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 36.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            VerdictIcon(r.verdict ?: Verdict.SUSPICIOUS, size = 72.dp, iconSize = 40.dp, stroke = 2.2f)
            HeroTitle(titulo, size = 36, line = 44)
            HeroText(mensagem, large = true)
        }
        Sheet(PaddingValues(start = 24.dp, end = 24.dp, top = 28.dp), gap = 16.dp) {
            if (r.familiaAvisada) Pill("Sua família foi avisada", SinaColors.SafeContainer, SinaColors.OnSafeContainer, icon = LineIcons.Check)
            if (r.semInternet && r.verdict != null) {
                Text("Resultado feito só no celular, sem internet.", style = SinaText.body(14, 20), color = SinaColors.TextSecondary)
            }
            SheetSection("Texto conferido, sem dados pessoais")
            Text(
                r.textoEnviado,
                style = SinaText.body(15, 22),
                color = SinaColors.TextPrimary,
                modifier = Modifier.fillMaxWidth().background(SinaColors.CardSelected, RoundedCornerShape(16.dp)).padding(16.dp),
            )
            PushDown()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DarkButton("Entendi", onClick = onDone, modifier = Modifier.fillMaxWidth())
                PlainButton("Conferir outra mensagem", onClick = onAgain, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
