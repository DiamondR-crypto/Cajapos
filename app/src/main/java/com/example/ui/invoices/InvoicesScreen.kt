package com.example.ui.invoices

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.campoFondo
import com.example.data.local.DeliveryNote
import com.example.data.local.Quote
import com.example.data.local.Sale
import com.example.ui.PosViewModel
import com.example.ui.components.DateFilterUtils
import com.example.ui.components.DateRangeFilterBar
import com.example.ui.components.DebtsAndRemindersDialog
import com.example.ui.components.DeliveryNoteDialog
import com.example.ui.components.KeyboardAwareAlertDialog
import com.example.ui.components.PdfExportActionDialog
import com.example.ui.components.QuoteTicketDialog
import com.example.ui.components.ResponsiveActionRow
import com.example.ui.components.TicketDialog
import com.example.ui.pos.HeldSaleItemCard
import com.example.utils.PdfExportManager
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalLayoutApi::class)

@Composable
fun InvoicesScreen(
    viewModel: PosViewModel,
    busquedaInicial: String? = null,
    abrirImprenta: Boolean = false,
    abrirReporte: Boolean = false,
    onFiltroAplicado: () -> Unit = {},
    onReporteAbierto: () -> Unit = {}
) {
    val context = LocalContext.current
    // Se incluyen las anuladas para poder verlas marcadas en la lista; los totales usan solo las activas.
    val sales by viewModel.allSalesIncludingVoided.collectAsStateWithLifecycle()
    val allSaleItems by viewModel.allSaleItems.collectAsStateWithLifecycle()
    val allExpenses by viewModel.allExpenses.collectAsStateWithLifecycle()
    val allCasheaSettlements by viewModel.allCasheaSettlements.collectAsStateWithLifecycle()
    val allProducts by viewModel.allProducts.collectAsStateWithLifecycle()
    val allCustomers by viewModel.allCustomers.collectAsStateWithLifecycle()
    val allSuppliers by viewModel.allSuppliers.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val bcvRate by viewModel.bcvRate.collectAsStateWithLifecycle()
    val deliveryNotes by viewModel.allDeliveryNotes.collectAsStateWithLifecycle()
    val heldSales by viewModel.allHeldSales.collectAsStateWithLifecycle()
    val quotes by viewModel.allQuotes.collectAsStateWithLifecycle()
    val creditSales by viewModel.allCreditSales.collectAsStateWithLifecycle()
    val purchaseInvoices by viewModel.allPurchaseInvoices.collectAsStateWithLifecycle()
    val isImprentaEnabled = viewModel.prefs.isImprentaDigitalEnabled
    val pendingFiscalCount = remember(sales) { sales.count { it.fiscalStatus == "PENDIENTE" || it.fiscalStatus == "FALLIDA" } }
    val isSyncingFiscalInvoices by viewModel.isSyncingFiscalInvoices.collectAsStateWithLifecycle()

    var dateFilter by remember { mutableStateOf(DateFilterUtils.allTime()) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0: Facturas, 1: Notas de Entrega, 2: En Espera, 3: Presupuestos
    var selectedSale by remember { mutableStateOf<Sale?>(null) }
    var saleForQuickPdf by remember { mutableStateOf<Sale?>(null) }
    // Nota de credito (02) o de debito (03) sobre una factura ya emitida.
    var notaParaEmitir by remember { mutableStateOf<Pair<Sale, String>?>(null) }
    // Retencion de IVA o de ISLR que aplico el cliente sobre una factura emitida.
    var retencionParaSale by remember { mutableStateOf<Sale?>(null) }
    var saleToVoid by remember { mutableStateOf<Sale?>(null) }
    var showPeriodReportPdfDialog by remember { mutableStateOf(false) }
    var selectedDeliveryNote by remember { mutableStateOf<DeliveryNote?>(null) }
    var selectedQuote by remember { mutableStateOf<Quote?>(null) }
    var noteToCancel by remember { mutableStateOf<DeliveryNote?>(null) }
    var showDebtsDialog by remember { mutableStateOf(false) }
    var debtsInitialTab by remember { mutableIntStateOf(0) }

    val filteredSales = remember(sales, dateFilter) {
        sales.filter { dateFilter.matches(it.timestamp) && !it.anulada }
    }

    // Lista de facturas del periodo, incluyendo las anuladas (marcadas, sin sumar).
    val listedSales = remember(sales, dateFilter) {
        sales.filter { dateFilter.matches(it.timestamp) }
    }
    val filteredDeliveryNotes = remember(deliveryNotes, dateFilter) {
        deliveryNotes.filter { dateFilter.matches(it.timestamp) }
    }
    val filteredQuotes = remember(quotes, dateFilter) {
        quotes.filter { dateFilter.matches(it.timestamp) }
    }

    // Buscador: por nombre de cliente o por numero de factura. Se aplica a lo que muestra la
    // pestaña de facturas y a la de pendientes de imprenta.
    var busquedaFacturas by remember { mutableStateOf("") }

    // Si Oli pidio el reporte de ventas del periodo, se abre su dialogo.
    LaunchedEffect(abrirReporte) {
        if (abrirReporte) {
            showPeriodReportPdfDialog = true
            onReporteAbierto()
        }
    }

    // Si Oli pidio buscar algo o abrir la pestaña de imprenta, se aplica al entrar.
    LaunchedEffect(busquedaInicial, abrirImprenta) {
        if (busquedaInicial != null || abrirImprenta) {
            if (busquedaInicial != null) busquedaFacturas = busquedaInicial
            if (abrirImprenta) selectedTab = 4
            onFiltroAplicado()
        }
    }
    fun coincideBusqueda(sale: com.example.data.local.Sale): Boolean {
        val q = busquedaFacturas.trim()
        if (q.isBlank()) return true
        val numero = sale.fiscalDocNumber.ifBlank { sale.id.toString() }
        return sale.customerName.contains(q, ignoreCase = true) ||
            numero.contains(q, ignoreCase = true) ||
            sale.id.toString() == q
    }

    // Pendientes de imprenta: todo lo que todavia no salio, o sea lo que espera emision y lo que
    // fallo. Una fallida esta mas pendiente que una pendiente, asi que van juntas pero marcadas.
    val pendientesImprenta = remember(listedSales) {
        listedSales.filter { it.fiscalStatus == "PENDIENTE" || it.fiscalStatus == "FALLIDA" }
    }
    val pendientesCount = pendientesImprenta.count { it.fiscalStatus == "PENDIENTE" }
    val fallidasCount = pendientesImprenta.count { it.fiscalStatus == "FALLIDA" }
    val ventasDelTab = (if (selectedTab == 4) pendientesImprenta else listedSales)
        .filter { coincideBusqueda(it) }

    val dayStart = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val dayEnd = dayStart + 24 * 60 * 60 * 1000L - 1L

    val pendingCustomerCredits = creditSales.filter { !it.isCreditPaid }
    val dueTodayCreditCount = pendingCustomerCredits.count { it.creditDueDate in dayStart..dayEnd }
    val overdueCreditCount = pendingCustomerCredits.count { it.creditDueDate in 1 until dayStart }

    val pendingSupplierInvoices = purchaseInvoices.filter { !it.isPaid }
    val dueTodayInvoiceCount = pendingSupplierInvoices.count { it.dueDate in dayStart..dayEnd }
    val overdueInvoiceCount = pendingSupplierInvoices.count { it.dueDate in 1 until dayStart }

    val dateTimeSdf = remember { SimpleDateFormat("dd/MM/yy HH:mm", Locale.getDefault()) }
    val dateOnlySdf = remember { SimpleDateFormat("dd/MM/yy", Locale.getDefault()) }

    Scaffold(containerColor = Color.Transparent) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Compact Reminders Banner
            if (dueTodayCreditCount > 0 || overdueCreditCount > 0 || dueTodayInvoiceCount > 0 || overdueInvoiceCount > 0) {
                Surface(
                    color = Color(0xFFFEF2F2),
                    border = BorderStroke(1.dp, Color(0xFFFCA5A5)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            debtsInitialTab = if (dueTodayCreditCount > 0 || overdueCreditCount > 0) 0 else 1
                            showDebtsDialog = true
                        }
                ) {
                    ResponsiveActionRow(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        // En telefono el boton va al lado del texto: apilado dejaba un hueco vacio
                        // y la tarjeta ocupaba media pantalla.
                        breakpoint = 200.dp,
                        verticalSpacing = 2.dp,
                        content = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = Color(0xFFDC2626), modifier = Modifier.size(16.dp))
                                val remindersList = mutableListOf<String>()
                                if (dueTodayCreditCount > 0) remindersList.add("$dueTodayCreditCount cobro(s) hoy")
                                if (overdueCreditCount > 0) remindersList.add("$overdueCreditCount cobro(s) atrasados")
                                if (dueTodayInvoiceCount > 0) remindersList.add("$dueTodayInvoiceCount prov. hoy")
                                if (overdueInvoiceCount > 0) remindersList.add("$overdueInvoiceCount prov. vencidos")
                                Text(
                                    text = remindersList.joinToString(" • "),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFF991B1B),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        action = {
                            TextButton(
                                onClick = {
                                    debtsInitialTab = if (dueTodayCreditCount > 0 || overdueCreditCount > 0) 0 else 1
                                    showDebtsDialog = true
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.minimumInteractiveComponentSize()
                            ) {
                                Text("Ver Deudas", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFFDC2626))
                            }
                        }
                    )
                }
            }

            // Pending Fiscal Invoices Queue Banner (Offline wait)
            if (isImprentaEnabled && pendingFiscalCount > 0) {
                Surface(
                    color = Color(0xFFFEF3C7),
                    border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { viewModel.syncPendingFiscalInvoices(context, includeFailed = true) }
                ) {
                    ResponsiveActionRow(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        // Igual que la de cobros: el boton al lado del texto en telefono.
                        breakpoint = 260.dp,
                        verticalSpacing = 2.dp,
                        content = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Filled.CloudOff, contentDescription = null, tint = Color(0xFFD97706), modifier = Modifier.size(18.dp))
                                Column {
                                    Text(
                                        "$pendingFiscalCount factura(s) en espera (Imprenta Digital)",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF92400E)
                                    )
                                    Text(
                                        "Generadas sin internet. Pulsa para reintentar el envío ahora.",
                                        fontSize = 10.5.sp,
                                        color = Color(0xFFB45309)
                                    )
                                }
                            }
                        },
                        action = {
                            Button(
                                onClick = { viewModel.syncPendingFiscalInvoices(context, includeFailed = true) },
                                enabled = !isSyncingFiscalInvoices,
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD97706)),
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                if (isSyncingFiscalInvoices) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = Color.White)
                                } else {
                                    Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Enviar Ahora", fontSize = 11.sp)
                                }
                            }
                        }
                    )
                }
            }

            // Buscador por cliente o numero de factura.
            OutlinedTextField(
                value = busquedaFacturas,
                onValueChange = { busquedaFacturas = it },
                singleLine = true,
                placeholder = { Text("Buscar por cliente o número de factura...", fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (busquedaFacturas.isNotEmpty()) {
                        IconButton(onClick = { busquedaFacturas = "" }) {
                            Icon(Icons.Filled.Clear, contentDescription = "Limpiar búsqueda")
                        }
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.campoFondo,
                    unfocusedContainerColor = MaterialTheme.campoFondo
                ),
                modifier = Modifier.fillMaxWidth().testTag("invoices_search")
            )
            

            // Compact Date / Range Filter Bar
            DateRangeFilterBar(
                state = dateFilter,
                onStateChange = { dateFilter = it },
                showAllOption = true,
                showYesterdayOption = true
            )

            // Compact Navigation Tabs + Filtered Period Total Strip
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
            ) {
                Column {
                    ScrollableTabRow(
                        selectedTabIndex = selectedTab,
                        containerColor = Color.Transparent,
                        contentColor = MaterialTheme.colorScheme.primary,
                        edgePadding = 6.dp,
                        indicator = { tabPositions ->
                            if (selectedTab < tabPositions.size) {
                                TabRowDefaults.SecondaryIndicator(
                                    Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        },
                        divider = {}
                    ) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            modifier = Modifier.testTag("invoices_tab_sales"),
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Filled.Receipt, contentDescription = null, modifier = Modifier.size(13.dp))
                                    Text("Facturas ${filteredSales.size}", fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Normal, fontSize = 12.sp)
                                }
                            }
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            modifier = Modifier.testTag("invoices_tab_notes"),
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Filled.LocalShipping, contentDescription = null, modifier = Modifier.size(13.dp))
                                    Text("Notas ${filteredDeliveryNotes.size}", fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Normal, fontSize = 12.sp)
                                }
                            }
                        )
                        Tab(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Filled.PauseCircle, contentDescription = null, modifier = Modifier.size(13.dp))
                                    Text("Espera ${heldSales.size}", fontWeight = if (selectedTab == 2) FontWeight.Bold else FontWeight.Normal, fontSize = 12.sp)
                                }
                            }
                        )
                        Tab(
                            selected = selectedTab == 3,
                            onClick = { selectedTab = 3 },
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Filled.RequestQuote, contentDescription = null, modifier = Modifier.size(13.dp))
                                    Text("Presup. ${filteredQuotes.size}", fontWeight = if (selectedTab == 3) FontWeight.Bold else FontWeight.Normal, fontSize = 12.sp)
                                }
                            }
                        )
                        Tab(
                            selected = false,
                            onClick = {
                                debtsInitialTab = 0
                                showDebtsDialog = true
                            },
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null, tint = Color(0xFFD97706), modifier = Modifier.size(13.dp))
                                    Text("Deudas ${pendingCustomerCredits.size}", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color(0xFFD97706))
                                }
                            }
                        )
                        Tab(
                            selected = selectedTab == 4,
                            onClick = { selectedTab = 4 },
                            modifier = Modifier.testTag("invoices_tab_imprenta"),
                            text = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(13.dp))
                                    Text(
                                        "Imprenta $pendientesCount/$fallidasCount",
                                        fontWeight = if (selectedTab == 4) FontWeight.Bold else FontWeight.Normal,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        )
                    }

                    // Slim summary line for the current filtered tab
                    if (selectedTab == 0 || selectedTab == 1 || selectedTab == 3) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f))
                        val (countLabel, totalUsd, totalBs) = when (selectedTab) {
                            0 -> Triple(
                                "${filteredSales.size} factura(s)",
                                filteredSales.sumOf { it.totalUsd },
                                filteredSales.sumOf { it.totalBs }
                            )
                            1 -> Triple(
                                "${filteredDeliveryNotes.size} nota(s)",
                                filteredDeliveryNotes.filter { it.status != "ANULADO" }.sumOf { it.totalEstimatedUsd },
                                filteredDeliveryNotes.filter { it.status != "ANULADO" }.sumOf { it.totalEstimatedBs }
                            )
                            else -> Triple(
                                "${filteredQuotes.size} presupuesto(s)",
                                filteredQuotes.sumOf { it.totalUsd },
                                filteredQuotes.sumOf { it.totalBs }
                            )
                        }
                        ResponsiveActionRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 5.dp),
                            breakpoint = 310.dp,
                            stackedActionAlignment = Alignment.Start,
                            content = {
                                Column {
                                    Text(
                                        text = countLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "Total: \$${String.format(Locale.US, "%.2f", totalUsd)} USD (Bs. ${String.format(Locale.US, "%.2f", totalBs)})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            },
                            action = {
                                if (selectedTab == 0 && filteredSales.isNotEmpty()) {
                                    FilledTonalButton(
                                        onClick = { showPeriodReportPdfDialog = true },
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .height(34.dp)
                                            .minimumInteractiveComponentSize()
                                            .testTag("invoices_export_report_pdf_button")
                                    ) {
                                        Icon(
                                            Icons.Filled.PictureAsPdf,
                                            contentDescription = "Exportar reporte de ventas PDF",
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text("Reporte PDF", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        )
                    }
                }
            }

            when (selectedTab) {
                0, 4 -> {
                    if (ventasDelTab.isEmpty()) {
                        EmptyPeriodBox(
                            Icons.Filled.ReceiptLong,
                            if (selectedTab == 4) "No hay facturas pendientes de imprenta."
                            else "No hay facturas para el período seleccionado."
                        )
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 320.dp),
                            contentPadding = PaddingValues(bottom = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(ventasDelTab, key = { it.id }) { sale ->
                                val paidBs = sale.paymentMobileBs + sale.paymentCardBs
                                val paidUsd = sale.paymentCashUsd
                                val paidCashea = sale.paymentCasheaUsd
                                val hasBs = paidBs > 0.001
                                val hasCashUsd = paidUsd > 0.001
                                val hasCashea = paidCashea > 0.001
                                val hasCredit = sale.paymentCreditUsd > 0.001
                                val methodsCount = listOf(hasBs, hasCashUsd, hasCashea, hasCredit).count { it }
                                val isPaidCasheaOnly = hasCashea && methodsCount == 1
                                val isPaidInBs = (hasBs && methodsCount == 1) || methodsCount == 0
                                val isPaidInUsd = hasCashUsd && methodsCount == 1
                                val rate = if (sale.rateBcv > 0.001) sale.rateBcv else 1.0

                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { selectedSale = sale },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)),
                                    color = MaterialTheme.colorScheme.surface
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        // En la pestaña de imprenta, la que fallo se marca y muestra el motivo del
                                        // ultimo intento: eso es lo que hay que mirar antes de reintentar.
                                        if (selectedTab == 4) {
                                            val esFallida = sale.fiscalStatus == "FALLIDA"
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (esFallida) Color(0xFFE11D48).copy(alpha = 0.12f)
                                                        else Color(0xFFF59E0B).copy(alpha = 0.15f),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                                                    Text(
                                                        if (esFallida) "FALLÓ AL SUBIR" else "PENDIENTE DE SUBIR",
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = if (esFallida) Color(0xFFBE123C) else Color(0xFFB45309)
                                                    )
                                                    if (esFallida && sale.fiscalErrorMessage.isNotBlank()) {
                                                        Text(sale.fiscalErrorMessage, fontSize = 10.sp, color = Color(0xFFBE123C))
                                                    }
                                                }
                                            }
                                        }

                                        ResponsiveActionRow(
                                            breakpoint = 290.dp,
                                            content = {
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Text(
                                                        "#${sale.id}",
                                                        fontWeight = FontWeight.Bold,
                                                        style = MaterialTheme.typography.titleSmall
                                                    )
                                                    if (sale.anulada) {
                                                        Surface(
                                                            shape = RoundedCornerShape(4.dp),
                                                            color = Color(0xFFDC2626).copy(alpha = 0.15f)
                                                        ) {
                                                            Text(
                                                                "ANULADA",
                                                                fontSize = 10.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = Color(0xFFB91C1C),
                                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                            )
                                                        }
                                                    }
                                                    Surface(
                                                        shape = RoundedCornerShape(4.dp),
                                                        color = when {
                                                            isPaidCasheaOnly -> Color(0xFFFACC15).copy(alpha = 0.28f)
                                                            isPaidInBs -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                                            isPaidInUsd -> Color(0xFF10B981).copy(alpha = 0.15f)
                                                            else -> Color(0xFFF59E0B).copy(alpha = 0.15f)
                                                        }
                                                    ) {
                                                        Text(
                                                            text = when {
                                                                isPaidCasheaOnly -> "Cashea"
                                                                isPaidInBs -> "Bs"
                                                                isPaidInUsd -> if (sale.igtfUsd > 0.001) "USD+IGTF" else "USD"
                                                                else -> "Mixto"
                                                            },
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = when {
                                                                isPaidCasheaOnly -> Color(0xFF854D0E)
                                                                isPaidInBs -> MaterialTheme.colorScheme.onPrimaryContainer
                                                                isPaidInUsd -> Color(0xFF047857)
                                                                else -> Color(0xFFB45309)
                                                            },
                                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                        )
                                                    }
                                                    if (isImprentaEnabled) {
                                                        Surface(
                                                            shape = RoundedCornerShape(4.dp),
                                                            color = when (sale.fiscalStatus) {
                                                                "EMITIDA" -> Color(0xFF059669).copy(alpha = 0.15f)
                                                                "FALLIDA" -> Color(0xFFDC2626).copy(alpha = 0.15f)
                                                                "PENDIENTE" -> Color(0xFFF59E0B).copy(alpha = 0.18f)
                                                                else -> MaterialTheme.colorScheme.surfaceVariant
                                                            }
                                                        ) {
                                                            Row(
                                                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                            ) {
                                                                val fiscalTint = when (sale.fiscalStatus) {
                                                                    "EMITIDA" -> Color(0xFF047857)
                                                                    "FALLIDA" -> Color(0xFFB91C1C)
                                                                    else -> Color(0xFFB45309)
                                                                }
                                                                val fiscalLabel = when (sale.fiscalStatus) {
                                                                    "EMITIDA" -> "Fiscal OK"
                                                                    "FALLIDA" -> "Sin confirmar"
                                                                    else -> "En espera"
                                                                }
                                                                Icon(
                                                                    when (sale.fiscalStatus) {
                                                                        "EMITIDA" -> Icons.Filled.CheckCircle
                                                                        "FALLIDA" -> Icons.Filled.ErrorOutline
                                                                        else -> Icons.Filled.CloudOff
                                                                    },
                                                                    contentDescription = null,
                                                                    tint = fiscalTint,
                                                                    modifier = Modifier.size(10.dp)
                                                                )
                                                                Text(
                                                                    text = fiscalLabel,
                                                                    fontSize = 9.5.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = fiscalTint
                                                                )
                                                            }
                                                        }
                                                    }
                                                    Text(
                                                        text = dateTimeSdf.format(Date(sale.timestamp)),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1
                                                    )
                                                }
                                            },
                                            action = {
                                                Column(horizontalAlignment = Alignment.End) {
                                                    Text(
                                                        text = if (isPaidInBs) {
                                                            "Bs. ${String.format(Locale.US, "%.2f", sale.totalBs)}"
                                                        } else {
                                                            "\$${String.format(Locale.US, "%.2f", sale.totalUsd)}"
                                                        },
                                                        fontWeight = FontWeight.Bold,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                    if (!isPaidInBs && !isPaidInUsd) {
                                                        Text(
                                                            text = "Bs. ${String.format(Locale.US, "%.2f", sale.totalBs)}",
                                                            fontSize = 10.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                        )

                                        Text(
                                            text = nombreConDocumento(sale.customerName, sale.customerDocument),
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )

                                        if (sale.customerEmail.isNotBlank()) {
                                            Text(
                                                text = "✉️ ${sale.customerEmail}",
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        if (isImprentaEnabled && sale.fiscalDocNumber.isNotBlank()) {
                                            Text(
                                                text = "Doc. Fiscal: ${sale.fiscalDocNumber}",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFF047857)
                                            )
                                        }
                                        if (isImprentaEnabled && (sale.fiscalStatus == "PENDIENTE" || sale.fiscalStatus == "FALLIDA")) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                TextButton(
                                                    onClick = { viewModel.syncPendingFiscalInvoices(context, includeFailed = true) },
                                                    enabled = !isSyncingFiscalInvoices,
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                    modifier = Modifier.testTag("retry_fiscal_button_${sale.id}")
                                                ) {
                                                    Text("Reintentar", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                                if (sale.fiscalStatus == "FALLIDA") {
                                                    TextButton(
                                                        onClick = { viewModel.confirmarFiscal(sale.id, context) },
                                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                                        modifier = Modifier.testTag("confirm_fiscal_button_${sale.id}")
                                                    ) {
                                                        Text("Consultar estado", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFB91C1C))
                                                    }
                                                }
                                            }
                                        }

                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            if (isPaidInBs) {
                                                Text(
                                                    "Base: Bs. ${String.format(Locale.US, "%.2f", sale.baseTaxableUsd * rate)}",
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    "IVA: Bs. ${String.format(Locale.US, "%.2f", sale.ivaUsd * rate)}",
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            } else {
                                                Text(
                                                    "Base: \$${String.format(Locale.US, "%.2f", sale.baseTaxableUsd)}",
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    "IVA: \$${String.format(Locale.US, "%.2f", sale.ivaUsd)}",
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                if (sale.igtfUsd > 0.001) {
                                                    Text(
                                                        "IGTF: \$${String.format(Locale.US, "%.2f", sale.igtfUsd)}",
                                                        fontSize = 10.sp,
                                                        color = Color(0xFFB45309),
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                            }
                                            if (sale.discountUsd > 0.001) {
                                                Text(
                                                    "Desc: -\$${String.format(Locale.US, "%.2f", sale.discountUsd)}",
                                                    fontSize = 10.sp,
                                                    color = Color(0xFFE11D48),
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End
                                        ) {
                                            TextButton(
                                                onClick = { saleForQuickPdf = sale },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                modifier = Modifier
                                                    .height(32.dp)
                                                    .minimumInteractiveComponentSize()
                                                    .testTag("invoice_card_pdf_${sale.id}")
                                            ) {
                                                Icon(
                                                    Icons.Filled.PictureAsPdf,
                                                    contentDescription = "Exportar Factura #${sale.id} a PDF",
                                                    tint = Color(0xFFDC2626),
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text("PDF", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFFDC2626))
                                            }
                                            TextButton(
                                                onClick = { selectedSale = sale },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                modifier = Modifier
                                                    .height(32.dp)
                                                    .minimumInteractiveComponentSize()
                                            ) {
                                                Text("Ver Ticket", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                            if (!sale.anulada && sale.fiscalControlNumber.isNotBlank()) {
                                                TextButton(
                                                    onClick = {
                                                        notaParaEmitir = sale to com.example.data.repository.TIPO_NOTA_CREDITO
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                    modifier = Modifier
                                                        .height(32.dp)
                                                        .minimumInteractiveComponentSize()
                                                        .testTag("invoice_card_nota_credito_${sale.id}")
                                                ) {
                                                    Text(
                                                        if (sale.notaCreditoNumero.isBlank()) "N. Crédito" else "NC ${sale.notaCreditoNumero}",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = Color(0xFF166534)
                                                    )
                                                }
                                                TextButton(
                                                    onClick = {
                                                        notaParaEmitir = sale to com.example.data.repository.TIPO_NOTA_DEBITO
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                    modifier = Modifier
                                                        .height(32.dp)
                                                        .minimumInteractiveComponentSize()
                                                        .testTag("invoice_card_nota_debito_${sale.id}")
                                                ) {
                                                    Text(
                                                        if (sale.notaDebitoNumero.isBlank()) "N. Débito" else "ND ${sale.notaDebitoNumero}",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = Color(0xFF92400E)
                                                    )
                                                }
                                            }
                                            if (!sale.anulada && sale.fiscalControlNumber.isNotBlank()) {
                                                TextButton(
                                                    onClick = { retencionParaSale = sale },
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                    modifier = Modifier
                                                        .height(32.dp)
                                                        .minimumInteractiveComponentSize()
                                                        .testTag("invoice_card_retencion_${sale.id}")
                                                ) {
                                                    Text(
                                                        if (sale.retencionIvaComprobante.isNotBlank() || sale.retencionIslrComprobante.isNotBlank())
                                                            "Retención ✓" else "Retención",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = Color(0xFF1D4ED8)
                                                    )
                                                }
                                            }
                                            if (!sale.anulada) {
                                                TextButton(
                                                    onClick = { saleToVoid = sale },
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                    modifier = Modifier
                                                        .height(32.dp)
                                                        .minimumInteractiveComponentSize()
                                                ) {
                                                    Icon(
                                                        Icons.Filled.Block,
                                                        contentDescription = "Anular factura #${sale.id}",
                                                        tint = MaterialTheme.colorScheme.error,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Anular", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.error)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    if (filteredDeliveryNotes.isEmpty()) {
                        EmptyPeriodBox(Icons.Filled.LocalShipping, "No hay notas de entrega en este período.")
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 320.dp),
                            contentPadding = PaddingValues(bottom = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(filteredDeliveryNotes, key = { it.id }) { note ->
                                val isCancelled = note.status == "ANULADO"
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { selectedDeliveryNote = note },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)),
                                    color = MaterialTheme.colorScheme.surface
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        ResponsiveActionRow(
                                            breakpoint = 290.dp,
                                            content = {
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Text(note.noteNumber, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, color = Color(0xFF0284C7))
                                                    Surface(
                                                        shape = RoundedCornerShape(4.dp),
                                                        color = when (note.status) {
                                                            "ENTREGADO" -> Color(0xFF059669).copy(alpha = 0.15f)
                                                            "FACTURADO" -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                                            else -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                                                        }
                                                    ) {
                                                        Text(
                                                            text = note.status,
                                                            fontSize = 9.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = when (note.status) {
                                                                "ENTREGADO" -> Color(0xFF059669)
                                                                "FACTURADO" -> MaterialTheme.colorScheme.primary
                                                                else -> MaterialTheme.colorScheme.error
                                                            },
                                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                        )
                                                    }
                                                }
                                            },
                                            action = {
                                                Column(horizontalAlignment = Alignment.End) {
                                                    Text("\$${String.format(Locale.US, "%.2f", note.totalEstimatedUsd)} USD", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                                    Text("Bs. ${String.format(Locale.US, "%.2f", note.totalEstimatedBs)}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        )

                                        Text(nombreConDocumento(note.customerName, note.customerDocument), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)

                                        ResponsiveActionRow(
                                            breakpoint = 290.dp,
                                            content = {
                                                Text(dateTimeSdf.format(Date(note.timestamp)), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            },
                                            action = {
                                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    TextButton(
                                                        onClick = { selectedDeliveryNote = note },
                                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                        modifier = Modifier.height(30.dp)
                                                    ) {
                                                        Text("Ver", fontSize = 11.sp)
                                                    }
                                                    if (!isCancelled) {
                                                        TextButton(
                                                            onClick = { noteToCancel = note },
                                                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                            modifier = Modifier.height(30.dp)
                                                        ) {
                                                            Text("Anular", fontSize = 11.sp)
                                                        }
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    if (heldSales.isEmpty()) {
                        EmptyPeriodBox(Icons.Filled.PauseCircle, "No hay facturas en espera.")
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(heldSales, key = { it.id }) { heldSale ->
                                HeldSaleItemCard(
                                    heldSale = heldSale,
                                    viewModel = viewModel,
                                    onRestoreClick = {
                                        viewModel.restoreHeldCart(heldSale.id) {}
                                    },
                                    onDeleteClick = {
                                        viewModel.deleteHeldSale(heldSale.id)
                                    }
                                )
                            }
                        }
                    }
                }

                3 -> {
                    if (filteredQuotes.isEmpty()) {
                        EmptyPeriodBox(Icons.Filled.RequestQuote, "No hay presupuestos en este período.")
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 320.dp),
                            contentPadding = PaddingValues(bottom = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(filteredQuotes, key = { it.id }) { quote ->
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { selectedQuote = quote },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)),
                                    color = MaterialTheme.colorScheme.surface
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        ResponsiveActionRow(
                                            breakpoint = 290.dp,
                                            content = {
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Text(quote.quoteNumber, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, color = Color(0xFF4F46E5))
                                                    Surface(
                                                        shape = RoundedCornerShape(4.dp),
                                                        color = when (quote.status) {
                                                            "ACEPTADO" -> Color(0xFF059669).copy(alpha = 0.15f)
                                                            "FACTURADO" -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                                            "ANULADO" -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                                                            else -> Color(0xFF0284C7).copy(alpha = 0.15f)
                                                        }
                                                    ) {
                                                        Text(
                                                            text = quote.status,
                                                            fontSize = 9.5.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = when (quote.status) {
                                                                "ACEPTADO" -> Color(0xFF059669)
                                                                "FACTURADO" -> MaterialTheme.colorScheme.primary
                                                                "ANULADO" -> MaterialTheme.colorScheme.error
                                                                else -> Color(0xFF0284C7)
                                                            },
                                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                        )
                                                    }
                                                }
                                            },
                                            action = {
                                                Column(horizontalAlignment = Alignment.End) {
                                                    Text("\$${String.format(Locale.US, "%.2f", quote.totalUsd)} USD", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                                    Text("Bs. ${String.format(Locale.US, "%.2f", quote.totalBs)}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        )
                                        Text(nombreConDocumento(quote.customerName, quote.customerDocument), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        ResponsiveActionRow(
                                            breakpoint = 290.dp,
                                            content = {
                                                Text(
                                                    "Emitido: ${dateTimeSdf.format(Date(quote.timestamp))} • Válido: ${dateOnlySdf.format(Date(quote.validUntil))}",
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            },
                                            action = {
                                                TextButton(
                                                    onClick = { selectedQuote = quote },
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                    modifier = Modifier.height(28.dp)
                                                ) {
                                                    Text("Ticket", fontSize = 11.sp)
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    selectedSale?.let { sale ->
        val items by viewModel.getItemsForSale(sale.id).collectAsStateWithLifecycle(initialValue = emptyList())
        TicketDialog(
            saleInicial = sale,
            items = items,
            viewModel = viewModel,
            onDismiss = { selectedSale = null }
        )
    }

    selectedDeliveryNote?.let { note ->
        val items by viewModel.getItemsForDeliveryNote(note.id).collectAsStateWithLifecycle(initialValue = emptyList())
        DeliveryNoteDialog(
            note = note,
            items = items,
            viewModel = viewModel,
            onDismiss = { selectedDeliveryNote = null }
        )
    }

    selectedQuote?.let { quote ->
        val items by viewModel.getItemsForQuote(quote.id).collectAsStateWithLifecycle(initialValue = emptyList())
        QuoteTicketDialog(
            quote = quote,
            items = items,
            viewModel = viewModel,
            onDismiss = { selectedQuote = null }
        )
    }

    saleToVoid?.let { sale ->
        var motivo by remember(sale.id) { mutableStateOf("") }
        var devolverStock by remember(sale.id) { mutableStateOf(true) }
        val yaEmitidaFiscal = sale.fiscalStatus == "EMITIDA"
        KeyboardAwareAlertDialog(
            onDismissRequest = { saleToVoid = null },
            icon = { Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("¿Anular la factura #${sale.id}?", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "La venta no se borra: queda marcada como ANULADA con su motivo y deja de contar en caja, resumen y créditos.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "Cliente: ${sale.customerName} • Total: \$${String.format(Locale.US, "%.2f", sale.totalUsd)}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedTextField(
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.campoFondo,
                            unfocusedContainerColor = MaterialTheme.campoFondo
                        ),
                                                value = motivo,
                        onValueChange = { motivo = it },
                        label = { Text("Motivo de la anulación") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = devolverStock, onCheckedChange = { devolverStock = it })
                        Text(
                            "Devolver los productos al inventario",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                    if (sale.stockDeducido.isBlank()) {
                        Text(
                            "Esta venta es anterior al control de anulación, así que no se sabe exactamente cuánto descontó. Si vino de una nota de entrega, el inventario ya se descontó al crear la nota: en ese caso desmarca la casilla.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFB45309)
                        )
                    }
                    if (yaEmitidaFiscal) {
                        Text(
                            "Esta factura ya fue emitida en la imprenta fiscal: al anular, primero se emite la nota de crédito y después se anula el documento. Si la nota falla, no se anula nada.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val m = motivo.ifBlank { "Sin motivo indicado" }
                        if (sale.fiscalControlNumber.isNotBlank()) {
                            // Emitida en la imprenta: primero la nota de credito y despues la anulacion.
                            viewModel.anularFacturaFiscal(sale.id, m, devolverStock) { _, msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            }
                        } else {
                            viewModel.voidSale(sale, m, devolverStock) { msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            }
                        }
                        saleToVoid = null
                    },
                    enabled = motivo.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Anular venta") }
            },
            dismissButton = {
                TextButton(onClick = { saleToVoid = null }) { Text("Cancelar") }
            }
        )
    }

    noteToCancel?.let { note ->
        KeyboardAwareAlertDialog(
            onDismissRequest = { noteToCancel = null },
            icon = { Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("¿Anular Nota de Entrega?", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = { noteToCancel = null }) {
                        Icon(Icons.Filled.Close, contentDescription = "Cerrar")
                    }
                }
            },
            text = {
                Text("Al anular la nota ${note.noteNumber}, los productos entregados se reintegrarán al stock del inventario automáticamente.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.cancelDeliveryNote(note.id)
                        noteToCancel = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Sí, Anular y Devolver Stock")
                }
            },
            dismissButton = {
                TextButton(onClick = { noteToCancel = null }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showDebtsDialog) {
        DebtsAndRemindersDialog(
            viewModel = viewModel,
            initialTab = debtsInitialTab,
            onDismiss = { showDebtsDialog = false }
        )
    }

    retencionParaSale?.let { sale ->
        RetencionFiscalDialog(
            sale = sale,
            onDismiss = { retencionParaSale = null },
            onIva = { numero, fecha, base, iva, retenido, cb ->
                viewModel.registrarRetencionIva(sale.id, numero, fecha, base, iva, retenido) { ok, msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    if (ok) { retencionParaSale = null; cb() }
                }
            },
            onIslr = { numero, fecha, retenido, rif, porcentaje, operacion, cb ->
                viewModel.registrarRetencionIslr(sale.id, numero, fecha, retenido, rif, porcentaje, operacion) { ok, msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    if (ok) { retencionParaSale = null; cb() }
                }
            }
        )
    }

    notaParaEmitir?.let { (sale, tipo) ->
        val esCredito = tipo == com.example.data.repository.TIPO_NOTA_CREDITO
        var motivo by remember(sale.id, tipo) { mutableStateOf("") }
        KeyboardAwareAlertDialog(
            onDismissRequest = { notaParaEmitir = null },
            title = {
                Text(
                    if (esCredito) "Nota de crédito de la factura #${sale.id}"
                    else "Nota de débito de la factura #${sale.id}",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Se emite contra el documento ${sale.fiscalDocNumber} " +
                            "(control ${sale.fiscalControlNumber}). El motivo es obligatorio.",
                        fontSize = 12.sp
                    )
                    OutlinedTextField(
                        value = motivo,
                        onValueChange = { motivo = it.take(255) },
                        label = { Text("Motivo") },
                        placeholder = { Text(if (esCredito) "Devolución de mercancía" else "Intereses por mora") },
                        singleLine = false,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val m = motivo.trim()
                        if (m.isBlank()) {
                            Toast.makeText(context, "Escribí el motivo de la nota.", Toast.LENGTH_LONG).show()
                        } else {
                            viewModel.emitirNotaFiscal(sale.id, tipo, m) { ok, msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            }
                            notaParaEmitir = null
                        }
                    }
                ) { Text(if (esCredito) "Emitir nota de crédito" else "Emitir nota de débito") }
            },
            dismissButton = {
                TextButton(onClick = { notaParaEmitir = null }) { Text("Cancelar") }
            }
        )
    }

    saleForQuickPdf?.let { sale ->
        val matchedCustomer = remember(sale, allCustomers) {
            allCustomers.find {
                (it.documentId.isNotBlank() && it.documentId.equals(sale.customerDocument, ignoreCase = true)) ||
                    (it.name.isNotBlank() && it.name.equals(sale.customerName, ignoreCase = true))
            }
        }
        val items = remember(sale.id, allSaleItems) {
            allSaleItems.filter { it.saleId == sale.id }
        }
        PdfExportActionDialog(
            title = "Factura #${sale.id} en PDF",
            subtitle = "Comprobante de ${sale.customerName.ifBlank { "Consumidor Final" }} • Total: \$${String.format(Locale.US, "%.2f", sale.totalUsd)} USD",
            suggestedFileName = "Factura_${sale.id}.pdf",
            generatePdf = {
                PdfExportManager.generateSaleInvoicePdf(
                    context = context,
                    prefs = viewModel.prefs,
                    sale = sale,
                    items = items,
                    customerPhone = matchedCustomer?.phone ?: "",
                    customerAddress = matchedCustomer?.address ?: ""
                )
            },
            onDismiss = { saleForQuickPdf = null }
        )
    }

    if (showPeriodReportPdfDialog) {
        val periodSaleIds = remember(filteredSales) { filteredSales.map { it.id }.toSet() }
        val periodItems = remember(allSaleItems, periodSaleIds) {
            allSaleItems.filter { periodSaleIds.contains(it.saleId) }
        }
        val periodExpenses = remember(allExpenses, dateFilter) {
            allExpenses.filter { dateFilter.matches(it.timestamp) }
        }
        val periodCashea = remember(allCasheaSettlements, dateFilter) {
            allCasheaSettlements.filter { dateFilter.matches(it.settlementDate) }
        }
        val periodPurchases = remember(purchaseInvoices, dateFilter) {
            purchaseInvoices.filter { dateFilter.matches(it.timestamp) }
        }
        val effectiveRate = if (bcvRate > 0.001) bcvRate else 1.0
        val safePeriod = dateFilter.label.replace(Regex("[^A-Za-z0-9_-]"), "_").take(28)

        PdfExportActionDialog(
            title = "Reporte de Ventas PDF",
            subtitle = "Período: ${dateFilter.label} • ${filteredSales.size} facturas • Total: \$${String.format(Locale.US, "%.2f", filteredSales.sumOf { it.totalUsd })} USD",
            suggestedFileName = "Reporte_Ventas_$safePeriod.pdf",
            generatePdf = {
                PdfExportManager.generateSalesReportPdf(
                    context = context,
                    prefs = viewModel.prefs,
                    periodLabel = dateFilter.label,
                    generatedBy = currentUser?.username ?: "Operador",
                    effectiveRate = effectiveRate,
                    sales = filteredSales,
                    saleItems = periodItems,
                    expenses = periodExpenses,
                    casheaSettlements = periodCashea,
                    purchaseInvoices = periodPurchases,
                    suppliers = allSuppliers,
                    products = allProducts,
                    includeAccountingSections = true
                )
            },
            onDismiss = { showPeriodReportPdfDialog = false }
        )
    }
}

@Composable
private fun EmptyPeriodBox(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    message: String
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(44.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f))
            Spacer(Modifier.height(8.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Retencion de IVA o de ISLR que el cliente aplico sobre una factura ya emitida.
 * Son dos endpoints distintos de la imprenta: AplicarRetencion y AplicarRetencionISLR.
 */
@Composable
private fun RetencionFiscalDialog(
    sale: Sale,
    onDismiss: () -> Unit,
    onIva: (numero: String, fecha: String, base: Double, iva: Double, retenido: Double, onOk: () -> Unit) -> Unit,
    onIslr: (numero: String, fecha: String, retenido: Double, rif: String, porcentaje: Double, operacion: String, onOk: () -> Unit) -> Unit
) {
    var esIva by remember { mutableStateOf(true) }
    var numero by remember { mutableStateOf("") }
    var fecha by remember { mutableStateOf("") }
    var base by remember { mutableStateOf("") }
    var totalIva by remember { mutableStateOf("") }
    var retenido by remember { mutableStateOf("") }
    var rifAgente by remember { mutableStateOf("") }
    var porcentaje by remember { mutableStateOf("") }
    var operacion by remember { mutableStateOf("") }

    KeyboardAwareAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Retención de la factura #${sale.id}", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Documento ${sale.fiscalDocNumber} (control ${sale.fiscalControlNumber}). " +
                        "Se registra la retención que aplicó el cliente, no se emite un documento nuevo.",
                    fontSize = 12.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = esIva, onClick = { esIva = true }, label = { Text("IVA") })
                    FilterChip(selected = !esIva, onClick = { esIva = false }, label = { Text("ISLR") })
                }
                OutlinedTextField(
                    value = numero,
                    onValueChange = { numero = it.take(50) },
                    label = { Text("Número del comprobante") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = fecha,
                    onValueChange = { fecha = it.take(10) },
                    label = { Text("Fecha del comprobante (dd/MM/aaaa)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (esIva) {
                    OutlinedTextField(
                        value = base,
                        onValueChange = { base = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Base imponible (Bs)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = totalIva,
                        onValueChange = { totalIva = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Total IVA (Bs)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    OutlinedTextField(
                        value = rifAgente,
                        onValueChange = { rifAgente = it.take(20) },
                        label = { Text("RIF del agente de retención") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = porcentaje,
                        onValueChange = { porcentaje = it.filter { c -> c.isDigit() || c == '.' } },
                        label = { Text("Porcentaje retenido") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = operacion,
                        onValueChange = { operacion = it.take(20) },
                        label = { Text("Código de operación") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = retenido,
                    onValueChange = { retenido = it.filter { c -> c.isDigit() || c == '.' } },
                    label = { Text("Monto retenido (Bs)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val montoRetenido = retenido.toDoubleOrNull() ?: 0.0
                if (esIva) {
                    onIva(numero, fecha, base.toDoubleOrNull() ?: 0.0, totalIva.toDoubleOrNull() ?: 0.0, montoRetenido) {}
                } else {
                    onIslr(numero, fecha, montoRetenido, rifAgente, porcentaje.toDoubleOrNull() ?: 0.0, operacion) {}
                }
            }) { Text(if (esIva) "Registrar IVA" else "Registrar ISLR") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

/**
 * El nombre del cliente con su documento, sin parentesis vacios.
 *
 * Hay ventas viejas guardadas sin nombre: antes se mostraban como "()", que parece un error de la
 * app. Ahora dicen "Consumidor Final" y el documento solo aparece si existe.
 */
private fun nombreConDocumento(nombre: String, documento: String): String {
    val nombreLimpio = nombre.trim().ifBlank { "Consumidor Final" }
    val documentoLimpio = documento.trim()
    return if (documentoLimpio.isBlank()) nombreLimpio else "$nombreLimpio ($documentoLimpio)"
}
