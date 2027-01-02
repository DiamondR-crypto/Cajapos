package com.example

import com.example.data.local.Product
import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.ui.components.DateFilterUtils
import com.example.ui.dashboard.ReporteGerencial
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * La cuenta del reporte gerencial, con numeros a mano.
 *
 * Es la misma cuenta que muestra el Dashboard y la que Oli usa para el PDF: si alguien cambia una
 * formula, esta prueba lo tiene que ver.
 */
class ReporteGerencialTest {

    private val hoy = DateFilterUtils.startOfDay(System.currentTimeMillis())
    private val filtro = DateFilterUtils.allTime()

    private fun venta(
        id: Int,
        totalUsd: Double,
        igtf: Double = 0.0,
        cashea: Double = 0.0,
        efectivo: Double = 0.0,
        cliente: String = "Consumidor Final",
        documento: String = ""
    ) = Sale(
        id = id,
        customerName = cliente,
        customerDocument = documento,
        timestamp = hoy + 3_600_000L * id,
        rateBcv = 50.0,
        totalUsd = totalUsd,
        totalBs = totalUsd * 50.0,
        paymentCashUsd = efectivo,
        paymentMobileBs = 0.0,
        paymentCardBs = 0.0,
        paymentCasheaUsd = cashea,
        igtfUsd = igtf
    )

    @Test
    fun `los numeros del periodo salen como se esperan`() {
        val productos = listOf(
            Product(id = 1, code = "A", name = "Harina Pan", priceUsd = 2.0, costPriceUsd = 1.0, stock = 10.0, category = "Víveres"),
            Product(id = 2, code = "B", name = "Aceite", priceUsd = 5.0, costPriceUsd = 3.0, stock = 4.0, category = "Víveres")
        )
        val ventas = listOf(
            venta(1, totalUsd = 100.0, igtf = 3.0, efectivo = 100.0, cliente = "María", documento = "V-1"),
            venta(2, totalUsd = 50.0, cashea = 50.0, cliente = "Carlos", documento = "V-2")
        )
        val items = listOf(
            SaleItem(id = 1, saleId = 1, productId = 1, productName = "Harina Pan", quantity = 10.0, priceUsd = 2.0),
            SaleItem(id = 2, saleId = 2, productId = 2, productName = "Aceite", quantity = 2.0, priceUsd = 5.0)
        )

        val datos = ReporteGerencial.calcular(
            allSales = ventas,
            allSaleItems = items,
            allProducts = productos,
            allPurchaseInvoices = emptyList(),
            allCasheaSettlements = emptyList(),
            filtro = filtro,
            tasa = 50.0
        )

        // El IGTF no es ingreso: 150 cobrados menos 3 de IGTF.
        assertEquals(147.0, datos.grossRevenueUsd, 0.001)
        // Sin liquidaciones de Cashea no hay comision que restar.
        assertEquals(147.0, datos.netRevenueUsd, 0.001)
        // Costo: 10 x 1.0 + 2 x 3.0 = 16.
        assertEquals(16.0, datos.totalCogsUsd, 0.001)
        assertEquals(131.0, datos.grossProfitUsd, 0.001)
        assertEquals(131.0 / 147.0 * 100.0, datos.grossProfitMarginPct, 0.001)
        assertEquals(2, datos.periodSales.size)
        // Stock disponible de los dos productos fisicos.
        assertEquals(14.0, datos.totalAvailableStockUnits, 0.001)
        // Capital invertido: 10 x 1.0 + 4 x 3.0 = 22.
        assertEquals(22.0, datos.netInvestedCapitalUsd, 0.001)
        // El ranking de productos lo encabeza el que mas unidades vendio.
        assertEquals("Harina Pan", datos.topSellingProducts.first().productName)
        assertEquals(10.0, datos.topSellingProducts.first().quantitySold, 0.001)
        // Los dos clientes con nombre, ordenados por cantidad de compras.
        assertEquals(2, datos.topFrequentCustomers.size)
        assertEquals(100.0, datos.paymentBreakdownUsd["Efectivo USD"] ?: 0.0, 0.001)
        assertEquals(50.0, datos.paymentBreakdownUsd["Cashea"] ?: 0.0, 0.001)
        assertTrue(datos.chartDayBuckets.isNotEmpty())
    }

    @Test
    fun `un periodo sin ventas no rompe la cuenta`() {
        val datos = ReporteGerencial.calcular(
            allSales = emptyList(),
            allSaleItems = emptyList(),
            allProducts = emptyList(),
            allPurchaseInvoices = emptyList(),
            allCasheaSettlements = emptyList(),
            filtro = filtro,
            tasa = 1.0
        )
        assertEquals(0.0, datos.netRevenueUsd, 0.001)
        assertEquals(0.0, datos.grossProfitMarginPct, 0.001)
        assertTrue(datos.topSellingProducts.isEmpty())
        assertEquals(listOf(0f to "Sin datos"), datos.chartDayBuckets)
    }
}
