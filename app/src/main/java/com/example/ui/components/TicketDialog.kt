package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.widget.Toast
import com.example.ui.theme.campoFondo
import com.example.data.local.Order
import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.ui.PosViewModel
import com.example.utils.ReglasFiscales
import kotlinx.coroutines.launch
import com.example.utils.PdfExportManager
import java.util.Locale

@Composable
fun TicketDialog(
    saleInicial: Sale,
    items: List<SaleItem>,
    viewModel: PosViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current

    // La venta que se muestra puede cambiar: si la emision fiscal trae el numero,
    // el ticket se rearma con el control ya puesto.
    var venta by remember(saleInicial.id) { mutableStateOf(saleInicial) }

    // Only generate bitmap if items are loaded
    if (items.isEmpty()) return

    val bitmap = remember(venta, items) {
        TicketUtils.generateTicketBitmap(context, viewModel.prefs, venta, items)
    }

    val currentPrinterConnectionType by viewModel.printerConnectionType.collectAsStateWithLifecycle()
    val currentPrinterPaperWidth by viewModel.printerPaperWidth.collectAsStateWithLifecycle()
    val printerMac by viewModel.printerMacAddress.collectAsStateWithLifecycle()
    val printerName by viewModel.printerName.collectAsStateWithLifecycle()
    val allCustomers by viewModel.allCustomers.collectAsStateWithLifecycle()
    val ordersEnabled by viewModel.ordersEnabled.collectAsStateWithLifecycle()
    val ordersLabel by viewModel.ordersLabel.collectAsStateWithLifecycle()

    val matchedCustomer = remember(venta, allCustomers) {
        allCustomers.find {
            (it.documentId.isNotBlank() && it.documentId.equals(venta.customerDocument, ignoreCase = true)) ||
            (it.name.isNotBlank() && it.name.equals(venta.customerName, ignoreCase = true))
        }
    }
    val customerPhone = matchedCustomer?.phone
    val customerAddress = matchedCustomer?.address ?: ""

    val scope = rememberCoroutineScope()
    val imprentaActiva = viewModel.prefs.isImprentaDigitalEnabled
    var emitiendoFiscal by remember { mutableStateOf(false) }
    var avisoFiscal by remember { mutableStateOf<String?>(null) }
    var motivoSinFiscal by remember { mutableStateOf<String?>(null) }
    var accionPendiente by remember { mutableStateOf<(() -> Unit)?>(null) }

    // Con la imprenta digital activa no se comparte el ticket sin intentar la
    // emision: se consulta el estado y se emite si falta. Si no se puede, se
    // ofrece compartir igual, marcado como sin numero fiscal.
    fun asegurarYCompartir(accion: () -> Unit) {
        if (!ReglasFiscales.hayQueAsegurarAntesDeCompartir(imprentaActiva, venta.fiscalStatus, venta.fiscalControlNumber)) {
            accion()
            return
        }
        scope.launch {
            emitiendoFiscal = true
            val resultado = viewModel.asegurarEmisionFiscal(venta.id)
            emitiendoFiscal = false
            venta = resultado.sale ?: venta
            if (resultado.emitida) {
                avisoFiscal = if (!resultado.sale?.fiscalControlNumber.isNullOrBlank())
                    "Factura fiscal emitida: ${resultado.sale?.fiscalDocNumber} - control ${resultado.sale?.fiscalControlNumber}"
                else "Factura fiscal emitida: ${resultado.sale?.fiscalDocNumber}"
                accion()
            } else {
                motivoSinFiscal = resultado.motivo
                accionPendiente = accion
            }
        }
    }

    fun compartirImagen() {
        asegurarYCompartir {
            val squareBitmap = TicketUtils.generateWhatsAppSquareTicketBitmap(
                context, viewModel.prefs, venta, items,
                customerPhone = customerPhone ?: "",
                customerAddress = customerAddress
            )
            val file = TicketUtils.saveBitmapToFile(context, squareBitmap, venta.id)
            if (file != null) {
                TicketUtils.shareFile(context, file, "image/png")
            }
        }
    }

    fun compartirWhatsApp() {
        asegurarYCompartir {
            val squareBitmap = TicketUtils.generateWhatsAppSquareTicketBitmap(
                context, viewModel.prefs, venta, items,
                customerPhone = customerPhone ?: "",
                customerAddress = customerAddress
            )
            val file = TicketUtils.saveBitmapToFile(context, squareBitmap, venta.id)
            if (file != null) {
                TicketUtils.shareWhatsAppFile(
                    context = context,
                    file = file,
                    phone = customerPhone,
                    captionText = "Ticket de Venta N° #${venta.id} - ${viewModel.prefs.storeName}"
                )
            }
        }
    }

    // Al abrir el ticket se intenta asegurar la factura fiscal, asi el numero
    // aparece sin tener que tocar nada.
    LaunchedEffect(venta.id) {
        if (imprentaActiva &&
            venta.fiscalStatus != "NO_APLICA" &&
            !ReglasFiscales.yaEmitida(venta.fiscalStatus, venta.fiscalControlNumber)
        ) {
            emitiendoFiscal = true
            val resultado = viewModel.asegurarEmisionFiscal(venta.id)
            emitiendoFiscal = false
            venta = resultado.sale ?: venta
            avisoFiscal = if (resultado.emitida)
                "Factura fiscal emitida: ${resultado.sale?.fiscalDocNumber} - control ${resultado.sale?.fiscalControlNumber}"
            else
                ReglasFiscales.leyendaSinNumeroFiscal(resultado.motivo)
        }
    }

    val isPrinterConfigured = viewModel.isPrinterConfigured()
    var isPrinting by remember { mutableStateOf(false) }
    var printStatusText by remember { mutableStateOf<String?>(null) }
    var showScanDialog by remember { mutableStateOf(false) }
    var showPdfExportDialog by remember { mutableStateOf(false) }
    var isPreviewMinimized by remember { mutableStateOf(false) }
    var isGeneratingOrder by remember { mutableStateOf(false) }
    var createdOrderNumber by remember { mutableStateOf<Int?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            val maxDialogHeight = maxHeight
            val isCompactVertical = maxDialogHeight < 520.dp
            val previewMaxHeight = if (isCompactVertical) {
                (maxDialogHeight * 0.34f).coerceAtLeast(110.dp)
            } else {
                (maxDialogHeight * 0.46f).coerceIn(180.dp, 380.dp)
            }

            Surface(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxDialogHeight)
                    .wrapContentHeight(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.background,
                tonalElevation = 6.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Toolbar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                            Text(
                                "Factura #${venta.id}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isPrinterConfigured) {
                                val connLabel = when (currentPrinterConnectionType) {
                                    "USB" -> "USB OTG"
                                    "BLUETOOTH_CLASSIC" -> "BT Clásico"
                                    else -> "BLE"
                                }
                                Text(
                                    "Impresora ($connLabel • $currentPrinterPaperWidth): $printerName",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF059669),
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { isPreviewMinimized = !isPreviewMinimized },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("ticket_toggle_preview_button"),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = if (isPreviewMinimized) Icons.Filled.Visibility else Icons.Filled.VisibilityOff,
                                    contentDescription = if (isPreviewMinimized) "Mostrar vista previa" else "Minimizar vista previa",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (isPreviewMinimized) "Ver" else "Minimizar",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                            }

                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("close_ticket_button")
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Cerrar")
                            }
                        }
                    }

                    HorizontalDivider()

                    if (emitiendoFiscal || avisoFiscal != null) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = if (emitiendoFiscal) MaterialTheme.colorScheme.secondaryContainer else Color(0xFFFEF3C7)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (emitiendoFiscal) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Emitiendo factura fiscal...", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                } else {
                                    Icon(Icons.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color(0xFFB45309))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = avisoFiscal ?: "",
                                        fontSize = 11.5.sp,
                                        color = Color(0xFF92400E),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }

                    // Compact summary bar shown when preview is minimized
                    AnimatedVisibility(visible = isPreviewMinimized) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = venta.customerName.ifBlank { "Consumidor Final" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val formattedUsd = String.format(Locale.US, "%.2f", venta.totalUsd)
                                    val formattedBs = String.format(Locale.US, "%.2f", venta.totalBs)
                                    Text(
                                        text = "${items.size} art. • Total: \$$formattedUsd USD (Bs. $formattedBs)",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                TextButton(
                                    onClick = { isPreviewMinimized = false },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text("Expandir", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    // Adaptive & Scrollable Ticket Preview
                    AnimatedVisibility(visible = !isPreviewMinimized) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 120.dp, max = previewMaxHeight)
                                .background(Color(0xFFE2E8F0))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Image(
                                    bitmap = bitmap.asImageBitmap(),
                                    contentDescription = "Ticket",
                                    contentScale = ContentScale.FillWidth,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            Surface(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(8.dp),
                                shape = RoundedCornerShape(8.dp),
                                color = Color(0xFF0F172A).copy(alpha = 0.72f)
                            ) {
                                Text(
                                    text = "Desliza para ver completo",
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    HorizontalDivider()

                    // Actions Column (scrollable fallback only on ultra-short landscape screens)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (isCompactVertical) Modifier.verticalScroll(rememberScrollState()) else Modifier
                            )
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                    // Thermal Print Button (USB / BT Classic / BLE)
                    if (isPrinterConfigured) {
                        Button(
                            onClick = {
                                isPrinting = true
                                printStatusText = "Conectando con $printerName..."
                                viewModel.printSaleTicket(
                                    context = context,
                                    sale = venta,
                                    items = items,
                                    onStatus = { printStatusText = it },
                                    onResult = { success, msg ->
                                        isPrinting = false
                                        printStatusText = msg
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                )
                            },
                            enabled = !isPrinting,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669))
                        ) {
                            if (isPrinting) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text(printStatusText ?: "Imprimiendo...", fontSize = 14.sp)
                            } else {
                                Icon(Icons.Filled.Print, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Imprimir Factura ($printerName)", fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        OutlinedButton(
                            onClick = { showScanDialog = true },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFD97706))
                        ) {
                            Icon(Icons.Filled.Print, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Vincular Impresora Térmica (BT / USB)", fontWeight = FontWeight.SemiBold)
                        }
                    }

                    if (printStatusText != null && isPrinterConfigured) {
                        Text(
                            text = printStatusText ?: "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        )
                    }

                    if (ordersEnabled) {
                        FilledTonalButton(
                            onClick = {
                                if (!isGeneratingOrder) {
                                    isGeneratingOrder = true
                                    viewModel.generateOrderFromSale(
                                        sale = venta,
                                        items = items,
                                        onDone = { order ->
                                            isGeneratingOrder = false
                                            createdOrderNumber = order.orderNumber
                                        },
                                        onError = { msg ->
                                            isGeneratingOrder = false
                                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                        }
                                    )
                                }
                            },
                            enabled = !isGeneratingOrder,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("generate_order_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Assignment, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (isGeneratingOrder) "Generando..." else "Generar pedido ($ordersLabel)",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Secondary actions: PDF, Image, WhatsApp
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val wideActions = maxWidth >= 340.dp
                        if (wideActions) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = MaterialTheme.campoFondo
                                    ),
                                                                        onClick = { showPdfExportDialog = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("sale_pdf_button"),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                                ) {
                                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("PDF", fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }

                                OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = MaterialTheme.campoFondo
                                    ),
                                                                        onClick = { compartirImagen() },
                                    modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                                ) {
                                    Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Imagen", fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }

                                Button(
                                    onClick = { compartirWhatsApp() },
                                    modifier = Modifier.weight(1.2f).minimumInteractiveComponentSize(),
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                                ) {
                                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("WhatsApp", fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        } else {
                            ResponsiveFlowGroup(
                                horizontalSpacing = 8.dp,
                                verticalSpacing = 8.dp,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = MaterialTheme.campoFondo
                                    ),
                                                                        onClick = { showPdfExportDialog = true },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("sale_pdf_button"),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("PDF", fontSize = 12.5.sp)
                                }

                                OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = MaterialTheme.campoFondo
                                    ),
                                                                        onClick = { compartirImagen() },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Imagen", fontSize = 12.5.sp)
                                }

                                Button(
                                    onClick = { compartirWhatsApp() },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("WhatsApp", fontSize = 12.5.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    motivoSinFiscal?.let { motivo ->
        AlertDialog(
            onDismissRequest = { motivoSinFiscal = null; accionPendiente = null },
            icon = { Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = Color(0xFFB91C1C)) },
            title = { Text("No se pudo emitir la factura fiscal", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("La imprenta respondio: $motivo", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Podes reintentar, o compartir el ticket igual. Si lo compartis, el cliente lo va a ver marcado como SIN numero fiscal.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        val accion = accionPendiente
                        motivoSinFiscal = null
                        accionPendiente = null
                        if (accion != null) asegurarYCompartir(accion)
                    }) { Text("Reintentar") }
                    TextButton(onClick = {
                        val accion = accionPendiente
                        motivoSinFiscal = null
                        accionPendiente = null
                        avisoFiscal = ReglasFiscales.leyendaSinNumeroFiscal(motivo)
                        accion?.invoke()
                    }) { Text("Compartir sin numero", fontWeight = FontWeight.SemiBold) }
                    TextButton(onClick = { motivoSinFiscal = null; accionPendiente = null }) { Text("Cancelar") }
                }
            }
        )
    }

    if (showScanDialog) {
        PrinterScanDialog(
            viewModel = viewModel,
            onDismiss = { showScanDialog = false }
        )
    }

    if (showPdfExportDialog) {
        PdfExportActionDialog(
            title = "Factura #${venta.id} en PDF",
            subtitle = "Comprobante de ${venta.customerName.ifBlank { "Consumidor Final" }} • Total: \$${String.format(java.util.Locale.US, "%.2f", venta.totalUsd)} USD",
            suggestedFileName = "Factura_${venta.id}.pdf",
            generatePdf = {
                PdfExportManager.generateSaleInvoicePdf(
                    context = context,
                    prefs = viewModel.prefs,
                    sale = venta,
                    items = items,
                    customerPhone = customerPhone ?: "",
                    customerAddress = customerAddress
                )
            },
            onDismiss = { showPdfExportDialog = false }
        )
    }

    createdOrderNumber?.let { ordNum ->
        AlertDialog(
            onDismissRequest = { createdOrderNumber = null },
            title = { Text("Pedido #$ordNum creado", fontWeight = FontWeight.Bold) },
            text = { Text("El pedido #$ordNum fue enviado a $ordersLabel correctamente.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        createdOrderNumber = null
                        onDismiss()
                        viewModel.requestNavigateToRoute("orders")
                    },
                    modifier = Modifier.testTag("view_generated_order_button")
                ) {
                    Text("Ver pedido")
                }
            },
            dismissButton = {
                TextButton(onClick = { createdOrderNumber = null }) {
                    Text("Cerrar")
                }
            }
        )
    }
}
}
