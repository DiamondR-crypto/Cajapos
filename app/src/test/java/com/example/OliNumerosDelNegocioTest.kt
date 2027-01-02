package com.example

import com.example.data.local.Sale
import com.example.data.repository.GeminiRepository
import com.example.ui.assistant.ConversationalAssistantEngine
import com.example.ui.assistant.ProcessResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/**
 * Oli no puede inventar numeros del negocio.
 *
 * El caso que lo disparo: la pantalla de Facturas mostraba 16 facturas en diciembre por 234,46 USD y
 * Oli contesto "en diciembre no se emitieron facturas, el total fue cero". No era un criterio
 * distinto: era un cero inventado.
 */
class OliNumerosDelNegocioTest {

    private fun motor(): ConversationalAssistantEngine =
        ConversationalAssistantEngine(GeminiRepository())

    private fun venta(id: Int, totalUsd: Double, cuando: Calendar): Sale = Sale(
        id = id,
        customerName = "Cliente $id",
        customerDocument = "V-1000000$id",
        timestamp = cuando.timeInMillis,
        rateBcv = 50.0,
        totalUsd = totalUsd,
        totalBs = totalUsd * 50.0,
        paymentCashUsd = totalUsd,
        paymentMobileBs = 0.0,
        paymentCardBs = 0.0
    )

    private fun diciembrePasado(): Calendar {
        val hoy = Calendar.getInstance()
        val mesActual = hoy.get(Calendar.MONTH)
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, if (mesActual >= Calendar.DECEMBER) hoy.get(Calendar.YEAR) else hoy.get(Calendar.YEAR) - 1)
            set(Calendar.MONTH, Calendar.DECEMBER)
            set(Calendar.DAY_OF_MONTH, 15)
            set(Calendar.HOUR_OF_DAY, 12)
        }
    }

    @Test
    fun `una pregunta por mes por nombre contesta con las facturas de ese mes`() = runBlocking {
        val ventas = listOf(
            venta(1, 100.0, diciembrePasado()),
            venta(2, 134.46, diciembrePasado())
        )
        val resultado = motor().processMessage(
            rawText = "¿Cuánto vendí en diciembre?",
            currentPendingAction = null,
            products = emptyList(),
            suppliers = emptyList(),
            sales = ventas,
            bcvRate = 50.0,
            todaySalesTotalUsd = 0.0,
            todaySalesTotalBs = 0.0,
            todaySalesCount = 0
        )
        assertTrue("deberia contestar localmente: $resultado", resultado is ProcessResult.DirectReply)
        val texto = (resultado as ProcessResult.DirectReply).text
        assertTrue("tiene que decir diciembre: $texto", texto.contains("Diciembre", ignoreCase = true))
        assertTrue("tiene que dar las dos facturas: $texto", texto.contains("2 factura"))
        assertTrue("tiene que dar el total en dolares: $texto", texto.contains("234.46"))
    }

    @Test
    fun `si el periodo no se entiende no contesta cero`() = runBlocking {
        val resultado = motor().processMessage(
            rawText = "Dame el resumen de facturas del trimestre pasado",
            currentPendingAction = null,
            products = emptyList(),
            suppliers = emptyList(),
            sales = listOf(venta(1, 100.0, diciembrePasado())),
            bcvRate = 50.0,
            todaySalesTotalUsd = 0.0,
            todaySalesTotalBs = 0.0,
            todaySalesCount = 0
        )
        assertTrue(resultado is ProcessResult.DirectReply)
        val texto = (resultado as ProcessResult.DirectReply).text
        assertTrue("tiene que decir que no puede ver ese periodo: $texto", texto.contains("No puedo ver ese período"))
        assertTrue("no puede decir cero facturas: $texto", !texto.contains("0 factura"))
    }

    @Test
    fun `un mes sin movimientos dice que no hay movimientos, no cero inventado`() = runBlocking {
        val resultado = motor().processMessage(
            rawText = "Resumen de facturas de diciembre",
            currentPendingAction = null,
            products = emptyList(),
            suppliers = emptyList(),
            sales = emptyList(),
            bcvRate = 50.0,
            todaySalesTotalUsd = 0.0,
            todaySalesTotalBs = 0.0,
            todaySalesCount = 0
        )
        val texto = (resultado as ProcessResult.DirectReply).text
        assertTrue("tiene que decir que no hay facturas en ese período: $texto", texto.contains("No se encontraron facturas"))
        assertTrue(texto.contains("Diciembre", ignoreCase = true))
    }

    @Test
    fun `una venta sin nombre se muestra como consumidor final y sin parentesis vacios`() = runBlocking {
        val sinNombre = venta(24, 20.0, Calendar.getInstance()).copy(customerName = "", customerDocument = "")
        val resultado = motor().processMessage(
            rawText = "Detalle de la última factura",
            currentPendingAction = null,
            products = emptyList(),
            suppliers = emptyList(),
            sales = listOf(sinNombre),
            bcvRate = 50.0,
            todaySalesTotalUsd = 20.0,
            todaySalesTotalBs = 1000.0,
            todaySalesCount = 1
        )
        val texto = (resultado as ProcessResult.DirectReply).text
        assertTrue("tiene que decir Consumidor Final: $texto", texto.contains("Consumidor Final"))
        assertTrue("no puede quedar con parentesis vacios: $texto", !texto.contains("()"))
    }
}
