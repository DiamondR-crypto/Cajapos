package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.example.ui.arranque.PantallaDeCarga
import com.example.ui.theme.MyApplicationTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** Capturas de lo propio del kiosco, para revisarlo mirando los pixeles antes de entregarlo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasKioscoTest {

    private fun capturar(nombre: String, oscuro: Boolean, contenido: @Composable () -> Unit) {
        val actividad = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val vista = ComposeView(actividad).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent { MyApplicationTheme(darkTheme = oscuro) { contenido() } }
        }
        actividad.setContentView(vista)
        shadowOf(Looper.getMainLooper()).idle()

        val decor = actividad.window.decorView
        val metricas = actividad.resources.displayMetrics
        val ancho = if (decor.width > 0) decor.width else metricas.widthPixels
        val alto = if (decor.height > 0) decor.height else metricas.heightPixels
        if (decor.width <= 0 || decor.height <= 0) {
            decor.measure(
                View.MeasureSpec.makeMeasureSpec(ancho, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(alto, View.MeasureSpec.EXACTLY)
            )
            decor.layout(0, 0, ancho, alto)
        }
        shadowOf(Looper.getMainLooper()).idle()

        val mapa = Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888)
        decor.draw(Canvas(mapa))
        val carpeta = File("build/reports/tests/testDebugUnitTest/capturas")
        carpeta.mkdirs()
        FileOutputStream(File(carpeta, nombre)).use { salida ->
            mapa.compress(Bitmap.CompressFormat.PNG, 100, salida)
        }
    }

    @Test
    fun `captura la pantalla de carga en los dos temas`() {
        for (oscuro in listOf(false, true)) {
            val tema = if (oscuro) "oscuro" else "claro"
            capturar("kiosco-carga-$tema.png", oscuro) { PantallaDeCarga(sinAnimaciones = true) }
        }
    }
}
