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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.Product
import com.example.ui.CartItem
import com.example.ui.pos.GarantiaRenglonContenido
import com.example.utils.Garantia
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
 * Capturas del control de garantia que aparece en cada renglon del carrito, al ancho de un telefono
 * y al de la tablet. Sirven para revisar en pixeles que la casilla, los atajos y la fecha de
 * vencimiento entren sin desbordar y sin tapar el carrito.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CapturasGarantiaTest {

    private fun producto(nombre: String) = Product(
        code = "P-1",
        name = nombre,
        category = "Accesorios",
        priceUsd = 12.0,
        stock = 10.0
    )

    private fun renglon(nombre: String, valor: Int, unidad: String) = CartItem(
        product = producto(nombre),
        quantity = 1.0,
        garantiaValor = valor,
        garantiaUnidad = unidad
    )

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
    private fun renglones() {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFFDCE3EA))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Carrito con garantía activada en Ajustes", fontSize = 13.sp, color = Color(0xFF334155))
            for (item in listOf(
                renglon("soporte para laptop", 0, ""),
                renglon("cargador 65W", 3, Garantia.UNIDAD_MESES),
                renglon("mouse inalámbrico", 7, Garantia.UNIDAD_DIAS)
            )) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(item.product.name, fontSize = 13.sp, color = Color(0xFF111827))
                            Text("$12.00", fontSize = 13.sp, color = Color(0xFF1D4ED8))
                        }
                        GarantiaRenglonContenido(item = item, onCambiar = { _, _ -> })
                    }
                }
            }
        }
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-xhdpi")
    fun `garantia en el renglon del carrito en telefono`() {
        capturar("garantia-carrito-telefono-411x891.png") { renglones() }
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-mdpi")
    fun `garantia en el renglon del carrito en tablet`() {
        capturar("garantia-carrito-tablet-1280x800.png") { renglones() }
    }
}
