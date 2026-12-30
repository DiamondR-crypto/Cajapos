package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import com.example.utils.ThermalPrinterManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Ida y vuelta del ticket por el codificador de la impresora: se dibuja un ticket, se pasa a
 * los bytes que viajan por Bluetooth y se vuelve a dibujar. Si el alto, el ancho o el orden de
 * bits estuvieran mal, la imagen reconstruida sale aplastada, corrida o espejada, y se ve en las
 * capturas que guarda esta prueba.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImpresoraMxw01ImagenTest {

    private fun dibujarTicket(alto: Int = 300): Bitmap {
        val bitmap = Bitmap.createBitmap(384, alto, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint().apply {
            color = Color.BLACK
            textSize = 15f
            typeface = Typeface.MONOSPACE
            isAntiAlias = false
        }
        var y = 24f
        canvas.drawText("DISTRIBUIDORA GADUCA, C.A.", 12f, y, paint)
        y += 22f
        canvas.drawText("RIF: J-29693692-7", 12f, y, paint)
        y += 22f
        canvas.drawLine(12f, y, 372f, y, paint)
        y += 22f
        canvas.drawText("10 x MAYONESA DONA TITA 12X460", 12f, y, paint)
        y += 22f
        canvas.drawText("TOTAL Bs. 242.430,80", 12f, y, paint)
        y += 22f
        canvas.drawText("TASA BCV 949,22", 12f, y, paint)
        return bitmap
    }

    /** Deshace el empaquetado: bit menos significativo = pixel de la izquierda. */
    private fun decodificar(datos: ByteArray, alto: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(384, alto, Bitmap.Config.ARGB_8888)
        for (y in 0 until alto) {
            for (x in 0 until 384) {
                val byte = datos[y * 48 + (x / 8)].toInt() and 0xFF
                val negro = (byte shr (x % 8)) and 1 == 1
                bitmap.setPixel(x, y, if (negro) Color.BLACK else Color.WHITE)
            }
        }
        return bitmap
    }

    private fun guardar(bitmap: Bitmap, nombre: String) {
        val carpeta = File("build/reports/tests/testDebugUnitTest/capturas")
        carpeta.mkdirs()
        FileOutputStream(File(carpeta, nombre)).use { salida ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, salida)
        }
    }

    @Test
    fun `el ticket sobrevive la ida y vuelta sin aplastarse`() {
        val original = dibujarTicket(300)
        val datos = ThermalPrinterManager.encodeImageMxw01(original)

        assertEquals(300 * 48, datos.size)

        val reconstruido = decodificar(datos, 300)
        guardar(original, "ticket-original-384x300.png")
        guardar(reconstruido, "ticket-reconstruido-384x300.png")

        // Cada fila con texto tiene que seguir teniendo pixeles negros en la misma fila.
        val filasConTinta = (0 until 300).count { y ->
            (0 until 384).any { x -> reconstruido.getPixel(x, y) == Color.BLACK }
        }
        assertTrue("el texto tiene que ocupar varias filas, no una sola", filasConTinta >= 20)
    }

    @Test
    fun `una imagen corta se rellena sin correr el contenido`() {
        val original = dibujarTicket(30)
        val datos = ThermalPrinterManager.encodeImageMxw01(original)
        assertEquals(4320, datos.size)

        val reconstruido = decodificar(datos, 30)
        guardar(reconstruido, "ticket-corto-reconstruido-384x30.png")

        val primeraFila = (0 until 384).count { x -> reconstruido.getPixel(x, 0) == Color.BLACK }
        val ultimaFila = (0 until 384).count { x -> reconstruido.getPixel(x, 29) == Color.BLACK }
        assertEquals("la primera fila del ticket no puede correrse", 0, primeraFila)
        assertEquals("la ultima fila del ticket no puede correrse", 0, ultimaFila)
    }

    @Test
    fun `una imagen de 80 mm se achica al ancho de la impresora`() {
        val ancha = Bitmap.createBitmap(576, 200, Bitmap.Config.ARGB_8888)
        ancha.eraseColor(Color.WHITE)
        val datos = ThermalPrinterManager.encodeImageMxw01(ancha)
        // 576 -> 384 es 2/3 del alto: 200 * 2/3 = 133 lineas.
        assertEquals(133 * 48, datos.size)
    }
}
