package com.example

import com.example.utils.ProductCodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * El SKU y el codigo de barras son dos cosas distintas: el SKU es la referencia interna (P-00001)
 * y el codigo de barras es lo que viene impreso en el producto. Estas pruebas fijan esa regla.
 */
class CodigoBarrasTest {

    @Test
    fun `el primer producto sin codigo arranca la serie interna`() {
        assertEquals("P-00001", ProductCodes.nextInternalCode(emptyList()))
    }

    @Test
    fun `la serie sigue al numero mas alto que ya existe`() {
        val codigos = listOf("P-00007", "HAR-001", "", "P-00003")
        assertEquals("P-00008", ProductCodes.nextInternalCode(codigos))
    }

    @Test
    fun `los codigos que no son de la serie no mueven el contador`() {
        val codigos = listOf("7591234567890", "ABC", "REF-9")
        assertEquals("P-00001", ProductCodes.nextInternalCode(codigos))
    }

    @Test
    fun `un codigo de barras se compara sin espacios ni mayusculas`() {
        assertTrue(ProductCodes.sameCode("759 1234 567890", "7591234567890"))
        assertTrue(ProductCodes.sameCode("abc123", " ABC123 "))
        assertFalse(ProductCodes.sameCode("", ""))
        assertFalse(ProductCodes.sameCode("P-00001", "7591234567890"))
    }

    @Test
    fun `el codigo leido se guarda limpio`() {
        assertEquals("7591234567890", ProductCodes.clean(" 759 1234 567890 "))
    }
}
