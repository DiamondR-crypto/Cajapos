package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Capturas de la geometria del cobro y del panel del asistente en tablet y telefono.
 *
 * Dibujan la superficie del dialogo y del panel con los mismos modificadores que usa
 * la pantalla, para comprobar en pixeles que el ancho maximo se respeta y que el panel
 * queda pegado a la derecha. El tamano de cada captura sale del calificador de pantalla.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasLayoutTest {

    private fun capturar(nombre: String, contenido: @Composable () -> Unit) {
        val actividad = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        val vista = ComposeView(actividad).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setContent { MaterialTheme { contenido() } }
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

    @Composable
    private fun contenidoCobro() {
        Box(
            modifier = Modifier.fillMaxSize().background(Color(0xFFDCE3EA)),
            contentAlignment = Alignment.Center
        ) {
            // Mismos modificadores que KeyboardAwareDialog(maxWidth = 560.dp)
            Surface(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .heightIn(max = 620.dp),
                shape = RoundedCornerShape(20.dp),
                color = Color.White
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Cobro de Factura", fontSize = 18.sp, color = Color(0xFF1F2937))
                    Text("Total a Pagar: 48.00 USD  (Bs. 44568.00)", fontSize = 14.sp, color = Color(0xFF374151))
                    repeat(5) { i ->
                        Surface(
                            modifier = Modifier.fillMaxWidth().height(54.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFFF1F5F9)
                        ) {
                            Box(Modifier.padding(12.dp), contentAlignment = Alignment.CenterStart) {
                                Text("Campo de pago ${i + 1}", fontSize = 12.sp, color = Color(0xFF64748B))
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun contenidoAsistente() {
        BoxWithConstraints(modifier = Modifier.fillMaxSize().background(Color(0xFFDCE3EA))) {
            // Mismos calculos que AsistenteDialogAdaptativo en tablet
            val anchoPanel = minOf(620.dp, this.maxWidth * 0.42f).coerceAtLeast(320.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp)
                    .width(anchoPanel)
                    .fillMaxHeight(0.92f)
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xFF0F172A)
                ) {
                    Column(Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(22.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(44.dp)
                                    .height(4.dp)
                                    .background(Color.White.copy(alpha = 0.3f), RoundedCornerShape(2.dp))
                            )
                        }
                        Text(
                            "Asistente IA",
                            color = Color.White,
                            fontSize = 16.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                        Text(
                            "Panel flotante a la derecha, movible desde la barra de arriba.",
                            color = Color(0xFF94A3B8),
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun contenidoAsistenteTelefono() {
        Box(Modifier.fillMaxSize().background(Color(0xFFDCE3EA)), contentAlignment = Alignment.Center) {
            // En telefono el asistente sigue siendo el dialogo de siempre, casi pantalla completa.
            Surface(
                modifier = Modifier.widthIn(max = 620.dp).fillMaxWidth().fillMaxHeight(0.92f),
                shape = RoundedCornerShape(24.dp),
                color = Color(0xFF0F172A)
            ) {
                Text(
                    "Asistente IA a pantalla completa",
                    color = Color.White,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun cobroEnTablet() = capturar("cobro-tablet-1280x800.png") { contenidoCobro() }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun cobroEnTelefono() = capturar("cobro-telefono-411x891.png") { contenidoCobro() }

    @Test
    @Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun asistenteEnTablet() = capturar("asistente-tablet-1280x800.png") { contenidoAsistente() }

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h891dp-port-xxhdpi")
    fun asistenteEnTelefono() = capturar("asistente-telefono-411x891.png") { contenidoAsistenteTelefono() }
}
