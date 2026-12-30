package com.example

import com.example.data.local.Sale
import com.example.data.remote.SupabasePosMappers.toLocalSale
import com.example.data.remote.SupabasePosMappers.toSupaSale
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * La venta cobra por siete metodos distintos y todos tienen que viajar a Supabase y volver.
 * Si uno se queda afuera, la caja de otra sucursal no ve con que pago el cliente.
 */
class SieteMetodosPagoTest {

    private fun venta() = Sale(
        customerName = "Cliente",
        customerDocument = "V-12345678",
        timestamp = 1767225600000L,
        rateBcv = 948.46,
        totalUsd = 100.0,
        totalBs = 94846.0,
        paymentCashUsd = 1.0,
        paymentMobileBs = 2.0,
        paymentCardBs = 3.0,
        paymentBiopagoBs = 4.0,
        paymentCashBs = 5.0,
        paymentDivisasElectronicasUsd = 6.0,
        paymentCreditUsd = 7.0,
        paymentCasheaUsd = 8.0
    )

    @Test
    fun `los siete metodos de pago viajan a Supabase`() {
        val fila = venta().toSupaSale(ownerEmail = "Dueno@Ejemplo.com", ownerUid = "uid-1", deviceId = "dev-1")
        assertEquals(1.0, fila.paymentCashUsd, 0.0)
        assertEquals(2.0, fila.paymentMobileBs, 0.0)
        assertEquals(3.0, fila.paymentCardBs, 0.0)
        assertEquals(4.0, fila.paymentBiopagoBs, 0.0)
        assertEquals(5.0, fila.paymentCashBs, 0.0)
        assertEquals(6.0, fila.paymentDivisasElectronicasUsd, 0.0)
        assertEquals(7.0, fila.paymentCreditUsd, 0.0)
        assertEquals(8.0, fila.paymentCasheaUsd, 0.0)
    }

    @Test
    fun `los siete metodos de pago vuelven igual desde Supabase`() {
        val fila = venta().toSupaSale(ownerEmail = "dueno@ejemplo.com", ownerUid = "uid-1", deviceId = "dev-1")
        val local = fila.toLocalSale()
        assertEquals(1.0, local.paymentCashUsd, 0.0)
        assertEquals(2.0, local.paymentMobileBs, 0.0)
        assertEquals(3.0, local.paymentCardBs, 0.0)
        assertEquals(4.0, local.paymentBiopagoBs, 0.0)
        assertEquals(5.0, local.paymentCashBs, 0.0)
        assertEquals(6.0, local.paymentDivisasElectronicasUsd, 0.0)
        assertEquals(7.0, local.paymentCreditUsd, 0.0)
        assertEquals(8.0, local.paymentCasheaUsd, 0.0)
    }
}
