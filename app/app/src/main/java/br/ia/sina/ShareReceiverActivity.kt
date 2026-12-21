package br.ia.sina

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import br.ia.sina.data.Role
import br.ia.sina.ui.components.DarkButton
import br.ia.sina.ui.components.DarkPage
import br.ia.sina.ui.components.HeroTitle
import br.ia.sina.ui.components.PushDown
import br.ia.sina.ui.components.Sheet
import br.ia.sina.ui.components.SinaText
import br.ia.sina.ui.components.TopBar
import br.ia.sina.ui.elder.CheckScreen
import br.ia.sina.ui.elder.SharedInput
import br.ia.sina.ui.theme.SinaColors
import br.ia.sina.ui.theme.SinaTheme
import androidx.compose.foundation.layout.padding

/**
 * Recebe texto ou print pelo menu Compartilhar de outros apps. Fica separada da MainActivity para não abrir
 * rotas internas por fora: daqui só se chega à conferência da mensagem.
 */
class ShareReceiverActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val input = lerIntent(intent)
        setContent {
            SinaTheme {
                val pronto by produceState<Boolean?>(null) {
                    val s = container.prefs.current()
                    value = s.role == Role.PROTECTED && s.consentAccepted
                }
                when {
                    pronto == null -> DarkPage {}
                    pronto == true && input != null -> CheckScreen(onDone = ::finish, compartilhado = input)
                    else -> DarkPage {
                        TopBar("Sina", ::finish, close = true)
                        HeroTitle(
                            if (pronto == true) "Não deu para ler o que foi compartilhado." else "Ative a proteção do Sina primeiro.",
                            size = 32, line = 38, modifier = Modifier.padding(24.dp),
                        )
                        Sheet(PaddingValues(start = 24.dp, end = 24.dp, top = 28.dp), gap = 16.dp) {
                            Text(
                                if (pronto == true) "Compartilhe um texto ou um print da conversa."
                                else "Abra o Sina neste celular e escolha \"Quero ser protegido\" para conferir mensagens.",
                                style = SinaText.body(16, 24),
                                color = SinaColors.TextSecondary,
                            )
                            PushDown()
                            DarkButton("Fechar", onClick = ::finish, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
    }

    private fun lerIntent(intent: Intent): SharedInput? {
        if (intent.action != Intent.ACTION_SEND) return null
        val type = intent.type.orEmpty()
        return when {
            type.startsWith("image/") -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let { SharedInput.Imagem(it) }
            type == "text/plain" -> intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let { SharedInput.Texto(it) }
            else -> null
        }
    }
}
