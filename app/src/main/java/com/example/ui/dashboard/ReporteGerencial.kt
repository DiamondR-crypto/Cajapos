package com.example.ui.dashboard

import com.example.data.local.CasheaSettlement
import com.example.data.local.Product
import com.example.data.local.PurchaseInvoice
import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.ui.cashea.CasheaSummaryMetrics
import com.example.ui.cashea.calculateCasheaMetrics
import com.example.ui.components.DateFilterUtils
import com.example.ui.components.DateRangeFilterState
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Los numeros del reporte gerencial, calculados en un solo lugar.
 *
 * Antes vivian dentro de la pantalla del Dashboard, asi que el unico que podia generar el reporte
 * era la persona tocando el boton. Ahora los calcula esta funcion pura (misma cuenta, mismos
 * redondeos) y la usan los dos: la pantalla para mostrar y Oli para generar el PDF cuando se lo
 * piden por voz o por chat. No hay una segunda copia de la cuenta.
 */
data class DatosReporteGerencial(
    val periodSales: List<Sale>,
    val periodSaleItems: List<SaleItem>,
    val periodPurchaseInvoices: List<PurchaseInvoice>,
    val periodIgtfUsd: Double,
    val grossRevenueUsd: Double,
    val grossRevenueBs: Double,
    val periodCasheaCommissionsUsd: Double,
    val netRevenueUsd: Double,
    val netRevenueBs: Double,
    val totalCogsUsd: Double,
    val grossProfitUsd: Double,
    val grossProfitMarginPct: Double,
    val purchaseInvoicesCount: Int,
    val totalPurchasesSpentUsd: Double,
    val merchandiseInflowUnits: Double,
    val totalAvailableStockUnits: Double,
    val unitProductsCount: Int,
    val valuedProductsCount: Int,
    val netInvestedCapitalUsd: Double,
    val totalRetailInventoryValueUsd: Double,
    val netInvestedCapitalBs: Double,
    val totalRetailInventoryValueBs: Double,
    val projectedInventoryGainUsd: Double,
    val projectedInventoryMarginPct: Double,
    val recipeComboCount: Int,
    val topSellingProducts: List<DashboardProductRank>,
    val topFrequentCustomers: List<DashboardCustomerRank>,
    val paymentBreakdownUsd: Map<String, Double>,
    val chartDayBuckets: List<Pair<Float, String>>,
    /** Los mismos objetos que usa la pantalla para las tarjetas de Cashea e inventario. */
    val cashea: CasheaSummaryMetrics,
    val inventario: InventoryValuationSummary
)

object ReporteGerencial {

    /** La cuenta completa del periodo. [tasa] es la BCV efectiva (1.0 si no hay tasa cargada). */
    fun calcular(
        allSales: List<Sale>,
        allSaleItems: List<SaleItem>,
        allProducts: List<Product>,
        allPurchaseInvoices: List<PurchaseInvoice>,
        allCasheaSettlements: List<CasheaSettlement>,
        filtro: DateRangeFilterState,
        tasa: Double
    ): DatosReporteGerencial {
        val periodSales = allSales.filter { filtro.matches(it.timestamp) }
        val periodSaleIds = periodSales.map { it.id }.toSet()
        val periodSaleItems = allSaleItems.filter { periodSaleIds.contains(it.saleId) }
        val periodPurchaseInvoices = allPurchaseInvoices.filter { filtro.matches(it.timestamp) }

        val casheaMetrics = calculateCasheaMetrics(allSales, allCasheaSettlements, filtro)
        val periodCasheaCommissionsUsd = casheaMetrics.periodCommissionUnrealizedUsd

        // El IGTF (3%) se cobra pero no es ingreso del negocio: se muestra aparte y no suma.
        val periodIgtfUsd = periodSales.sumOf { it.igtfUsd }
        val grossRevenueUsd = periodSales.sumOf { it.totalUsd - it.igtfUsd }
        val grossRevenueBs = periodSales.sumOf { sale ->
            sale.totalBs.let { bs -> if (bs > 0.001) bs else sale.totalUsd * tasa }
        }
        val netRevenueUsd = grossRevenueUsd - periodCasheaCommissionsUsd
        val netRevenueBs = netRevenueUsd * tasa

        val productMap = allProducts.associateBy { it.id }
        val totalCogsUsd = periodSaleItems.sumOf { item ->
            (productMap[item.productId]?.costPriceUsd ?: 0.0) * item.quantity
        }
        val grossProfitUsd = netRevenueUsd - totalCogsUsd
        val grossProfitMarginPct = if (netRevenueUsd > 0.001) (grossProfitUsd / netRevenueUsd) * 100.0 else 0.0

        val purchaseInvoicesCount = periodPurchaseInvoices.size
        val totalPurchasesSpentUsd = periodPurchaseInvoices.sumOf { it.totalAmount }
        val merchandiseInflowUnits = periodPurchaseInvoices.sumOf { inv ->
            if (inv.description.contains("unid", ignoreCase = true)) 10.0 else 1.0
        }

        val inventario = calculateInventoryValuation(allProducts)
        val netInvestedCapitalBs = inventario.netInvestedCapitalUsd * tasa
        val totalRetailInventoryValueBs = inventario.totalRetailValueUsd * tasa
        val projectedInventoryGainUsd = inventario.totalRetailValueUsd - inventario.netInvestedCapitalUsd
        val projectedInventoryMarginPct = if (inventario.totalRetailValueUsd > 0.001) {
            (projectedInventoryGainUsd / inventario.totalRetailValueUsd) * 100.0
        } else 0.0

        val recipeComboCount = allProducts.count { it.isCombo || it.isRecipe }

        return DatosReporteGerencial(
            periodSales = periodSales,
            periodSaleItems = periodSaleItems,
            periodPurchaseInvoices = periodPurchaseInvoices,
            periodIgtfUsd = periodIgtfUsd,
            grossRevenueUsd = grossRevenueUsd,
            grossRevenueBs = grossRevenueBs,
            periodCasheaCommissionsUsd = periodCasheaCommissionsUsd,
            netRevenueUsd = netRevenueUsd,
            netRevenueBs = netRevenueBs,
            totalCogsUsd = totalCogsUsd,
            grossProfitUsd = grossProfitUsd,
            grossProfitMarginPct = grossProfitMarginPct,
            purchaseInvoicesCount = purchaseInvoicesCount,
            totalPurchasesSpentUsd = totalPurchasesSpentUsd,
            merchandiseInflowUnits = merchandiseInflowUnits,
            totalAvailableStockUnits = inventario.totalStockUnits,
            unitProductsCount = inventario.unitProductsCount,
            valuedProductsCount = inventario.valuedProductsCount,
            netInvestedCapitalUsd = inventario.netInvestedCapitalUsd,
            totalRetailInventoryValueUsd = inventario.totalRetailValueUsd,
            netInvestedCapitalBs = netInvestedCapitalBs,
            totalRetailInventoryValueBs = totalRetailInventoryValueBs,
            projectedInventoryGainUsd = projectedInventoryGainUsd,
            projectedInventoryMarginPct = projectedInventoryMarginPct,
            recipeComboCount = recipeComboCount,
            topSellingProducts = topProductos(periodSaleItems),
            topFrequentCustomers = topClientes(periodSales),
            paymentBreakdownUsd = mediosDePago(periodSales, tasa),
            chartDayBuckets = ventasPorDia(periodSales, filtro),
            cashea = casheaMetrics,
            inventario = inventario
        )
    }

    private fun topProductos(items: List<SaleItem>): List<DashboardProductRank> =
        items.groupBy { it.productName }
            .map { (name, delProducto) ->
                DashboardProductRank(
                    productName = name,
                    quantitySold = delProducto.sumOf { it.quantity },
                    totalRevenueUsd = delProducto.sumOf { it.priceUsd * it.quantity }
                )
            }
            .sortedByDescending { it.quantitySold }
            .take(8)

    private fun topClientes(ventas: List<Sale>): List<DashboardCustomerRank> =
        ventas.filter { it.customerName.isNotBlank() && !it.customerName.contains("Consumidor", ignoreCase = true) }
            .groupBy { if (it.customerDocument.isNotBlank()) it.customerDocument else it.customerName }
            .map { (_, delCliente) ->
                val muestra = delCliente.first()
                DashboardCustomerRank(
                    customerName = muestra.customerName,
                    document = muestra.customerDocument,
                    transactionCount = delCliente.size,
                    totalSpentUsd = delCliente.sumOf { it.totalUsd }
                )
            }
            .sortedByDescending { it.transactionCount }
            .take(6)

    private fun mediosDePago(ventas: List<Sale>, tasa: Double): Map<String, Double> {
        val efectivoUsd = ventas.sumOf { it.paymentCashUsd }
        val movilBs = ventas.sumOf { it.paymentMobileBs }
        val puntoBs = ventas.sumOf { it.paymentCardBs }
        val casheaUsd = ventas.sumOf { it.paymentCasheaUsd }
        val efectivoBs = ventas.sumOf { it.paymentCashBs }
        val biopagoBs = ventas.sumOf { it.paymentBiopagoBs }
        val divisasUsd = ventas.sumOf { it.paymentDivisasElectronicasUsd }
        val creditoUsd = ventas.sumOf { it.paymentCreditUsd }
        return mapOf(
            "Efectivo USD" to efectivoUsd,
            "Pago Móvil" to (movilBs / tasa),
            "Punto de Venta" to (puntoBs / tasa),
            "Cashea" to casheaUsd,
            "Efectivo Bs" to efectivoBs / tasa,
            "Biopago" to biopagoBs / tasa,
            "Divisas Electrónicas" to divisasUsd,
            "Ventas a Crédito" to creditoUsd
        )
    }

    private fun ventasPorDia(ventas: List<Sale>, filtro: DateRangeFilterState): List<Pair<Float, String>> {
        val formato = SimpleDateFormat("dd/MM", Locale.getDefault())
        val desde = filtro.startTimestamp
        val hasta = filtro.endTimestamp
        if (desde != null && hasta != null) {
            val primerDia = DateFilterUtils.startOfDay(desde)
            val ultimoDia = DateFilterUtils.startOfDay(hasta)
            val dias = (((ultimoDia - primerDia) / (24L * 60 * 60 * 1000L)).toInt() + 1).coerceIn(1, 62)
            val acumulado = FloatArray(dias)
            val etiquetas = Array(dias) { "" }
            val cal = Calendar.getInstance().apply { timeInMillis = primerDia }
            for (i in 0 until dias) {
                etiquetas[i] = formato.format(cal.time)
                cal.add(Calendar.DAY_OF_MONTH, 1)
            }
            for (venta in ventas) {
                val diaVenta = DateFilterUtils.startOfDay(venta.timestamp)
                val idx = ((diaVenta - primerDia) / (24L * 60 * 60 * 1000L)).toInt()
                if (idx in 0 until dias) {
                    acumulado[idx] += venta.totalUsd.toFloat()
                }
            }
            return acumulado.toList().zip(etiquetas.toList())
        }
        val agrupado = ventas.groupBy { DateFilterUtils.startOfDay(it.timestamp) }
            .toSortedMap()
            .entries
            .toList()
            .takeLast(31)
        if (agrupado.isEmpty()) return listOf(0f to "Sin datos")
        return agrupado.map { (dia, ventasDelDia) ->
            ventasDelDia.sumOf { it.totalUsd }.toFloat() to formato.format(Date(dia))
        }
    }
}
