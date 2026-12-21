package br.ia.sina

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.ia.sina.protection.Anonymizer
import br.ia.sina.protection.MessageCheck
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** O print é lido no aparelho (ML Kit, sem rede) e o texto passa pelo mesmo anonimizador das notificações. */
@RunWith(AndroidJUnit4::class)
class OcrTest {
    @Test
    fun leOTextoDoPrintEAnonimiza() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bmp = Bitmap.createBitmap(1080, 600, Bitmap.Config.ARGB_8888)
        val paint = Paint().apply { color = Color.BLACK; textSize = 56f; isAntiAlias = true }
        Canvas(bmp).apply {
            drawColor(Color.WHITE)
            drawText("Oi mae, troquei de numero", 40f, 150f, paint)
            drawText("Faz um Pix de R$ 1.850,00 hoje?", 40f, 260f, paint)
            drawText("Meu CPF 123.456.789-09", 40f, 370f, paint)
        }
        val file = File(context.cacheDir, "print-teste.png")
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        try {
            val lido = MessageCheck.lerImagem(context, Uri.fromFile(file))
            assertTrue(lido, lido.contains("troquei de numero", ignoreCase = true))
            val enviado = Anonymizer.anonymize(lido).text
            assertFalse(enviado, enviado.contains("123.456.789-09"))
            assertFalse(enviado, enviado.contains("1.850"))
        } finally {
            file.delete()
        }
    }
}
