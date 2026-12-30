package com.example

import com.example.data.repository.conNumeroDocumento
import com.example.data.repository.siguienteNumeroDocumento
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Cuando la imprenta ya tiene un numero de documento, la app pasa al siguiente y reintenta.
 * El numero siguiente tiene que conservar el prefijo y los ceros a la izquierda, y el payload
 * tiene que cambiar solo ese campo.
 */
class NumeroDocumentoFiscalTest {

    @Test
    fun `el numero siguiente conserva los ceros a la izquierda`() {
        assertEquals("00000013", siguienteNumeroDocumento("00000012"))
        assertEquals("0010", siguienteNumeroDocumento("0009"))
        assertEquals("10", siguienteNumeroDocumento("9"))
    }

    @Test
    fun `el numero siguiente conserva el prefijo`() {
        assertEquals("F-0008", siguienteNumeroDocumento("F-0007"))
        assertEquals("2026-000101", siguienteNumeroDocumento("2026-000100"))
    }

    @Test
    fun `sin digitos al final el numero queda igual`() {
        assertEquals("SIN-NUMERO", siguienteNumeroDocumento("SIN-NUMERO"))
        assertEquals("", siguienteNumeroDocumento(""))
    }

    @Test
    fun `el payload cambia solo el numero de documento`() {
        val payload = mapOf(
            "Encabezado" to mapOf(
                "IdentificacionDocumento" to mapOf(
                    "NumeroDocumento" to "00000012",
                    "Serie" to ""
                ),
                "Comprador" to mapOf("RazonSocial" to "Cliente")
            ),
            "DetallesItems" to listOf(mapOf("Descripcion" to "Producto"))
        )

        val cambiado = conNumeroDocumento(payload, "00000013") as Map<*, *>
        val encabezado = cambiado["Encabezado"] as Map<*, *>
        val identificacion = encabezado["IdentificacionDocumento"] as Map<*, *>
        val comprador = encabezado["Comprador"] as Map<*, *>

        assertEquals("00000013", identificacion["NumeroDocumento"])
        assertEquals("", identificacion["Serie"])
        assertEquals("Cliente", comprador["RazonSocial"])
        assertEquals(1, (cambiado["DetallesItems"] as List<*>).size)
    }
}
