package com.example

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.utils.ThermalPrinterManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * La trama que se manda a la mini impresora BLE (familia Fun Print / MXW01).
 * El avance final iba con los bytes al revés y la impresora no avanzaba el papel.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ImpresoraFunPrintTest {

    private val gestor = ThermalPrinterManager(ApplicationProvider.getApplicationContext())

    private fun ticketDePrueba(): ByteArray {
        val bitmap = Bitmap.createBitmap(384, 4, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        return gestor.convertBitmapToFunPrintPayload(bitmap)
    }

    @Test
    fun `empieza con el comando de velocidad`() {
        val payload = ticketDePrueba()
        assertEquals(0x51.toByte(), payload[0])
        assertEquals(0x78.toByte(), payload[1])
        assertEquals(0xBD.toByte(), payload[2])
    }

    @Test
    fun `el avance final lleva el cero adelante y la cantidad de lineas atras`() {
        val payload = ticketDePrueba()
        val ultima = payload.size - 10
        assertEquals(0x51.toByte(), payload[ultima])
        assertEquals(0x78.toByte(), payload[ultima + 1])
        assertEquals(0xA1.toByte(), payload[ultima + 2])
        assertEquals(0x00.toByte(), payload[ultima + 3])
        assertEquals(0x02.toByte(), payload[ultima + 4]) // dos bytes de carga
        assertEquals(0x00.toByte(), payload[ultima + 5])
        assertEquals(0x00.toByte(), payload[ultima + 6])
        assertEquals(0x50.toByte(), payload[ultima + 7]) // 80 lineas de avance
        assertEquals(
            ThermalPrinterManager.calculateCrc8(byteArrayOf(0x00, 0x50)),
            payload[ultima + 8]
        )
        assertEquals(0xFF.toByte(), payload[ultima + 9])
    }

    @Test
    fun `cada linea de la imagen viaja en su propia trama de 48 bytes`() {
        val payload = ticketDePrueba()
        // La trama de velocidad ocupa 9 bytes (6 de cabecera + 1 de dato + crc + 0xFF),
        // asi que la primera linea empieza en 9 y su comando 0xA2 queda en 11.
        assertEquals(0x51.toByte(), payload[9])
        assertEquals(0x78.toByte(), payload[10])
        assertEquals(0xA2.toByte(), payload[11])
        assertEquals(0x30.toByte(), payload[12]) // 48 bytes de datos en la trama
    }
}
