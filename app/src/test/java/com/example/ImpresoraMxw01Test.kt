package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.utils.ThermalPrinterManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Protocolo MXW01, tomado de jeremy46231/MXW01-catprinter (PROTOCOL.md y catprinter/cmds.py):
 * tramas con preambulo 0x22 0x21, largo en little endian, CRC solo sobre la carga y 0xFF al
 * final; imagen de 384 px con el bit menos significativo a la izquierda y relleno a 4320 bytes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ImpresoraMxw01Test {

    private fun hojaBlanca(ancho: Int = 384, alto: Int = 1): Bitmap {
        val bitmap = Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        return bitmap
    }

    @Test
    fun `los datos se rellenan hasta 4320 bytes`() {
        val datos = ThermalPrinterManager.encodeImageMxw01(hojaBlanca(alto = 4))
        assertEquals(4320, datos.size)
        assertEquals(0, datos.count { it != 0.toByte() })
    }

    @Test
    fun `una imagen mas alta que el minimo no lleva relleno`() {
        val datos = ThermalPrinterManager.encodeImageMxw01(hojaBlanca(alto = 120))
        assertEquals(120 * 48, datos.size)
    }

    @Test
    fun `el bit menos significativo es el pixel de la izquierda`() {
        val bitmap = hojaBlanca(alto = 1)
        bitmap.setPixel(0, 0, Color.BLACK)
        bitmap.setPixel(7, 0, Color.BLACK)

        val datos = ThermalPrinterManager.encodeImageMxw01(bitmap)

        // 0b1000_0001: el pixel 0 es el bit 0 y el pixel 7 el bit 7.
        assertEquals(0x81.toByte(), datos[0])
        assertEquals(0.toByte(), datos[1])
    }

    @Test
    fun `la trama de estado lleva el preambulo el largo y el crc`() {
        val trama = ThermalPrinterManager.buildMxw01Command(0xA1, byteArrayOf(0x00))

        assertEquals(0x22.toByte(), trama[0])
        assertEquals(0x21.toByte(), trama[1])
        assertEquals(0xA1.toByte(), trama[2])
        assertEquals(0x00.toByte(), trama[3])
        assertEquals(0x01.toByte(), trama[4]) // largo little endian
        assertEquals(0x00.toByte(), trama[5])
        assertEquals(0x00.toByte(), trama[6]) // carga
        assertEquals(ThermalPrinterManager.calculateCrc8(byteArrayOf(0x00)), trama[7])
        assertEquals(0xFF.toByte(), trama[8])
        assertEquals(9, trama.size)
    }

    @Test
    fun `el pedido de impresion lleva las lineas el 0x30 y el modo`() {
        val lineas = 0x0123 // 291 lineas
        val carga = byteArrayOf(
            (lineas and 0xFF).toByte(),
            ((lineas shr 8) and 0xFF).toByte(),
            0x30,
            0x00
        )
        val trama = ThermalPrinterManager.buildMxw01Command(0xA9, carga)

        assertEquals(0xA9.toByte(), trama[2])
        assertEquals(0x04.toByte(), trama[4])
        assertEquals(0x23.toByte(), trama[6])
        assertEquals(0x01.toByte(), trama[7])
        assertEquals(0x30.toByte(), trama[8])
        assertEquals(0x00.toByte(), trama[9])
        assertEquals(ThermalPrinterManager.calculateCrc8(carga), trama[10])
        assertEquals(0xFF.toByte(), trama[11])
    }

    @Test
    fun `el comando de intensidad es el A2 con 0x5D`() {
        val trama = ThermalPrinterManager.buildMxw01Command(0xA2, byteArrayOf(0x5D))
        assertEquals(0xA2.toByte(), trama[2])
        assertEquals(0x5D.toByte(), trama[6])
    }
}
