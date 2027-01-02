package com.example.ui.orders

import android.widget.Toast
import com.example.ui.components.KeyboardAwareAlertDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.campoFondo
import com.example.data.local.*
import com.example.ui.PosViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class OrderFilter(val label: String) {
    ALL("Todas"),
    PENDIENTE("Pendientes"),
    EN_REVISION("En revisión"),
    ENTREGADO("Entregadas"),
    POR_COBRAR("Por cobrar"),
    CANCELADO("Canceladas")
}

@Composable
fun OrdersScreen(
    viewModel: PosViewModel,
    onNavigateToPos: () -> Unit = {}
) {
    val context = LocalContext.current
    val orders by viewModel.allOrders.collectAsStateWithLifecycle()
    val allOrderItems by viewModel.allOrderItems.collectAsStateWithLifecycle()
    val products by viewModel.allProducts.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val ordersLabel by viewModel.ordersLabel.collectAsStateWithLifecycle()
    val ordersRoles by viewModel.ordersRoles.collectAsStateWithLifecycle()

    // Role ORDERS: app-level UI restriction (amounts stay hidden, no charge/cancel sale/POS access).
    // Note: Firestore docs carry amounts because the POS register needs them.
    val userRole = currentUser?.role?.trim()?.uppercase().orEmpty()
    val isOrdersOnlyRole = userRole == "ORDERS"
    val canCharge = !isOrdersOnlyRole && (
        userRole == "ADMIN" || userRole == "ADMINISTRADOR" ||
            ordersRoles.split(",").map { it.trim().uppercase() }.contains(userRole)
    )

    if (isOrdersOnlyRole) {
        // Never allow ORDERS role to navigate back to POS/Home
        BackHandler(enabled = true) { /* stays in Orders */ }
    }

    val itemsByOrderCloudId = remember(allOrderItems) {
        allOrderItems.groupBy { it.orderCloudId }
    }
    val itemsByOrderLocalId = remember(allOrderItems) {
        allOrderItems.groupBy { it.orderLocalId }
    }

    // Pedidos que entraron por la tienda publica: se bajan al abrir la pantalla y quedan
    // como PENDIENTE con origen CATALOGO. Si el panel de la tienda ya los cobro o anulo,
    // se refleja el estado. Nunca se pisa un pedido hecho en la caja.
    // Si no se pueden bajar, se avisa aqui: antes se quedaba en silencio con la lista vacia.
    var catalogoAviso by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        val prefs = PreferencesManager(context)
        if (!prefs.ordersEnabled) return@LaunchedEffect
        val catalogoRepo = com.example.data.repository.CatalogoRepository(context, prefs)
        // El cliente del catalogo tiene su propia sesion: hay que cargarla antes de consultar.
        catalogoRepo.supabase.cargarSesionGuardada()
        if (catalogoRepo.supabase.usuarioId() == null) {
            catalogoAviso = "Inicia sesion con Google para ver los pedidos de la tienda."
            return@LaunchedEffect
        }
        var negocioId = prefs.catalogoNegocioId
        if (negocioId.isBlank()) {
            // Igual que PosViewModel: se resuelve aqui y se guarda, en vez de mandar al duenio
            // a abrir el modulo Catalogo para que recien despues aparezcan los pedidos.
            catalogoRepo.buscarNegocioDelDueno()
                .onSuccess { negocio -> negocioId = negocio?.id.orEmpty() }
                .onFailure { err ->
                    catalogoAviso = "No se pudo encontrar tu tienda en el catalogo: " +
                        (err.localizedMessage ?: "error de conexion")
                }
        }
        if (negocioId.isBlank()) {
            if (catalogoAviso == null) catalogoAviso = "No encontramos tu tienda en el catalogo."
            return@LaunchedEffect
        }
        catalogoRepo.listarPedidos(negocioId)
            .onSuccess { pedidos ->
                catalogoAviso = null
                if (pedidos.isNotEmpty()) viewModel.importarPedidosCatalogo(pedidos)
            }
            .onFailure { err ->
                catalogoAviso = "No se pudieron cargar los pedidos de la tienda: " +
                    (err.localizedMessage ?: "error de conexion")
            }
    }

    var selectedFilter by remember { mutableStateOf(OrderFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedOrderForDetail by remember { mutableStateOf<Order?>(null) }
    var orderPendingCancel by remember { mutableStateOf<Order?>(null) }
    var cancelReason by remember { mutableStateOf("") }
    var showCreateManualDialog by remember { mutableStateOf(false) }

    val filteredOrders = remember(orders, selectedFilter, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        orders.filter { ord ->
            val matchesFilter = when (selectedFilter) {
                OrderFilter.ALL -> true
                OrderFilter.PENDIENTE -> ord.status == OrderStatus.PENDIENTE
                OrderFilter.EN_REVISION -> ord.status == OrderStatus.EN_REVISION
                OrderFilter.ENTREGADO -> ord.status == OrderStatus.ENTREGADO
                OrderFilter.POR_COBRAR -> ord.paymentStatus == OrderPaymentStatus.POR_COBRAR && ord.status != OrderStatus.CANCELADO
                OrderFilter.CANCELADO -> ord.status == OrderStatus.CANCELADO
            }
            val matchesQuery = q.isBlank() ||
                ord.orderNumber.toString().contains(q) ||
                "#${ord.orderNumber}".contains(q) ||
                ord.customerName.lowercase(Locale.ROOT).contains(q) ||
                ord.tableLabel.lowercase(Locale.ROOT).contains(q)
            matchesFilter && matchesQuery
        }
    }

    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val dateTimeFormat = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()) }

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            // El vendedor (rol de solo pedidos) tambien crea pedidos: lo que no puede es cobrar.
            if (canCharge || isOrdersOnlyRole) {
                ExtendedFloatingActionButton(
                    onClick = { showCreateManualDialog = true },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("Nuevo pedido") },
                    modifier = Modifier.testTag("orders_new_button")
                )
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            catalogoAviso?.let { aviso ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("orders_catalog_warning")
                ) {
                    Text(
                        text = aviso,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            // Search + summary
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Buscar por # o cliente...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotBlank()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Filled.Clear, contentDescription = "Limpiar búsqueda")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("orders_search_input")
                )
            }

            // Status filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OrderFilter.entries.forEach { filter ->
                    val count = when (filter) {
                        OrderFilter.ALL -> orders.size
                        OrderFilter.PENDIENTE -> orders.count { it.status == OrderStatus.PENDIENTE }
                        OrderFilter.EN_REVISION -> orders.count { it.status == OrderStatus.EN_REVISION }
                        OrderFilter.ENTREGADO -> orders.count { it.status == OrderStatus.ENTREGADO }
                        OrderFilter.POR_COBRAR -> orders.count { it.paymentStatus == OrderPaymentStatus.POR_COBRAR && it.status != OrderStatus.CANCELADO }
                        OrderFilter.CANCELADO -> orders.count { it.status == OrderStatus.CANCELADO }
                    }
                    FilterChip(
colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.campoFondo,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                                                selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = { Text("${filter.label} ($count)", fontSize = 12.sp) },
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("orders_filter_${filter.name.lowercase(Locale.ROOT)}")
                    )
                }
            }

            if (filteredOrders.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Assignment,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(56.dp)
                        )
                        Text(
                            text = if (orders.isEmpty()) "No hay pedidos en $ordersLabel aún"
                            else "Ningún pedido coincide con el filtro",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 88.dp)
                ) {
                    items(filteredOrders, key = { it.cloudId.ifBlank { "local_${it.id}" } }) { order ->
                        val items = itemsByOrderCloudId[order.cloudId]
                            ?.takeIf { it.isNotEmpty() }
                            ?: itemsByOrderLocalId[order.id].orEmpty()
                        val shortages = remember(items, products, order.paymentStatus) {
                            if (order.paymentStatus == OrderPaymentStatus.POR_COBRAR) {
                                viewModel.computeOrderStockShortages(items, products)
                            } else emptyMap()
                        }
                        OrderCard(
                            order = order,
                            timeLabel = timeFormat.format(Date(order.createdAtMs.coerceAtLeast(1L))),
                            hideAmounts = isOrdersOnlyRole,
                            canCharge = canCharge,
                            shortages = shortages,
                            onClick = { selectedOrderForDetail = order },
                            onAdvanceStatus = { target ->
                                viewModel.updateOrderStatus(order, target) { _, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
                            onCharge = {
                                viewModel.loadOrderIntoCart(
                                    order = order,
                                    onReady = {
                                        if (shortages.isNotEmpty()) {
                                            Toast.makeText(
                                                context,
                                                "Aviso: stock insuficiente en ${shortages.keys.joinToString()}",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        }
                                        onNavigateToPos()
                                    },
                                    onError = { msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    // Detail dialog
    selectedOrderForDetail?.let { detailOrder ->
        val freshOrder = orders.find { it.cloudId == detailOrder.cloudId && detailOrder.cloudId.isNotBlank() }
            ?: orders.find { it.id == detailOrder.id }
            ?: detailOrder
        val items = itemsByOrderCloudId[freshOrder.cloudId]
            ?.takeIf { it.isNotEmpty() }
            ?: itemsByOrderLocalId[freshOrder.id].orEmpty()
        val shortages = remember(items, products, freshOrder.paymentStatus) {
            if (freshOrder.paymentStatus == OrderPaymentStatus.POR_COBRAR) {
                viewModel.computeOrderStockShortages(items, products)
            } else emptyMap()
        }

        AlertDialog(
            onDismissRequest = { selectedOrderForDetail = null },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Pedido #${freshOrder.orderNumber}",
                        fontWeight = FontWeight.Bold
                    )
                    StatusPill(freshOrder.status)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = buildString {
                            append(freshOrder.customerName.ifBlank { "Cliente General" })
                            if (freshOrder.tableLabel.isNotBlank()) append(" • ${freshOrder.tableLabel}")
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (freshOrder.paymentStatus == OrderPaymentStatus.POR_COBRAR) {
                            AssistChip(
                                onClick = {},
                                label = { Text("Por cobrar", fontSize = 11.sp) }
                            )
                        } else {
                            AssistChip(
                                onClick = {},
                                label = { Text("Cobrado", fontSize = 11.sp) }
                            )
                        }
                        if (!isOrdersOnlyRole && freshOrder.totalUsd > 0.0) {
                            AssistChip(
                                onClick = {},
                                label = { Text("$${String.format(Locale.US, "%.2f", freshOrder.totalUsd)}", fontSize = 11.sp) }
                            )
                        }
                    }

                    if (shortages.isNotEmpty() && !isOrdersOnlyRole) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Stock insuficiente: " + shortages.entries.joinToString { (name, missing) ->
                                    "$name (faltan ${formatQty(missing)})"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }

                    HorizontalDivider()
                    Text("Líneas (${items.size}):", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    items.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${formatQty(item.quantity)}× ${item.productName}",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            if (!isOrdersOnlyRole) {
                                Text(
                                    text = "$${String.format(Locale.US, "%.2f", item.priceUsd * item.quantity)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    if (freshOrder.notes.isNotBlank()) {
                        HorizontalDivider()
                        Text("Notas: ${freshOrder.notes}", style = MaterialTheme.typography.bodySmall)
                    }

                    HorizontalDivider()
                    Text("Historial:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Creado: ${dateTimeFormat.format(Date(freshOrder.createdAtMs.coerceAtLeast(1L)))} por ${freshOrder.createdByUsername.ifBlank { "Sistema" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (freshOrder.statusChangedAtMs > 0L) {
                        Text(
                            "Último cambio (${OrderStatus.displayLabelEs(freshOrder.status)}): ${dateTimeFormat.format(Date(freshOrder.statusChangedAtMs))} por ${freshOrder.statusChangedBy.ifBlank { "Sistema" }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (freshOrder.deliveredAtMs > 0L) {
                        Text(
                            "Entregado: ${dateTimeFormat.format(Date(freshOrder.deliveredAtMs))}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (freshOrder.cancelledAtMs > 0L) {
                        Text(
                            "Cancelado: ${dateTimeFormat.format(Date(freshOrder.cancelledAtMs))} por ${freshOrder.cancelledBy.ifBlank { "Sistema" }} (${freshOrder.cancelReason.ifBlank { "Sin motivo" }})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    // Action buttons inside detail dialog
                    if (freshOrder.status == OrderStatus.PENDIENTE) {
                        Button(
                            onClick = {
                                viewModel.updateOrderStatus(freshOrder, OrderStatus.EN_REVISION) { _, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                        ) { Text("Iniciar preparación") }
                    }
                    if (freshOrder.status == OrderStatus.EN_REVISION) {
                        Button(
                            onClick = {
                                viewModel.updateOrderStatus(freshOrder, OrderStatus.ENTREGADO) { _, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                        ) { Text("Marcar entregado") }
                    }
                    if (canCharge && freshOrder.paymentStatus == OrderPaymentStatus.POR_COBRAR && freshOrder.status != OrderStatus.CANCELADO) {
                        FilledTonalButton(
                            onClick = {
                                selectedOrderForDetail = null
                                viewModel.loadOrderIntoCart(
                                    order = freshOrder,
                                    onReady = { onNavigateToPos() },
                                    onError = { msg -> Toast.makeText(context, msg, Toast.LENGTH_LONG).show() }
                                )
                            },
                            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                        ) { Text("Cobrar") }
                    }
                    if (freshOrder.paymentStatus == OrderPaymentStatus.POR_COBRAR &&
                        (freshOrder.status == OrderStatus.PENDIENTE || freshOrder.status == OrderStatus.EN_REVISION)
                    ) {
                        OutlinedButton(
                            onClick = {
                                selectedOrderForDetail = null
                                cancelReason = ""
                                orderPendingCancel = freshOrder
                            },
                            modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) { Text("Cancelar pedido") }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedOrderForDetail = null }) {
                    Text("Cerrar")
                }
            }
        )
    }

    // Cancel confirmation dialog
    orderPendingCancel?.let { ord ->
        KeyboardAwareAlertDialog(
            onDismissRequest = { orderPendingCancel = null },
            title = { Text("Cancelar pedido #${ord.orderNumber}", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Esta acción no modifica el stock porque el pedido está por cobrar.")
                    OutlinedTextField(
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.campoFondo,
                            unfocusedContainerColor = MaterialTheme.campoFondo
                        ),
                                                value = cancelReason,
                        onValueChange = { cancelReason = it.take(300) },
                        label = { Text("Motivo de cancelación") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val reasonText = cancelReason.trim().ifBlank { "Cancelado desde $ordersLabel" }
                        viewModel.updateOrderStatus(ord, OrderStatus.CANCELADO, reasonText) { _, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                        orderPendingCancel = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Confirmar cancelación") }
            },
            dismissButton = {
                TextButton(onClick = { orderPendingCancel = null }) { Text("Volver") }
            }
        )
    }

    if (showCreateManualDialog) {
        CreateManualOrderDialog(
            products = products,
            onDismiss = { showCreateManualDialog = false },
            onCreate = { customerName, customerDoc, tableLabel, notes, lines ->
                viewModel.createManualOrder(
                    customerName = customerName,
                    customerDocument = customerDoc,
                    tableLabel = tableLabel,
                    notes = notes,
                    lines = lines,
                    onDone = { ord ->
                        showCreateManualDialog = false
                        Toast.makeText(context, "Pedido #${ord.orderNumber} creado (Por cobrar).", Toast.LENGTH_SHORT).show()
                    },
                    onError = { msg ->
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                )
            }
        )
    }
}

@Composable
private fun OrderCard(
    order: Order,
    timeLabel: String,
    hideAmounts: Boolean,
    canCharge: Boolean,
    shortages: Map<String, Double>,
    onClick: () -> Unit,
    onAdvanceStatus: (String) -> Unit,
    onCharge: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("order_card_${order.orderNumber}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "#${order.orderNumber} • ${order.customerName.ifBlank { "Cliente General" }}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            if (order.tableLabel.isNotBlank()) append("${order.tableLabel} • ")
                            append("$timeLabel • ${order.linesCount} línea(s)")
                            if (!hideAmounts && order.totalUsd > 0.0) {
                                append(" • $${String.format(Locale.US, "%.2f", order.totalUsd)}")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusPill(order.status)
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (order.paymentStatus == OrderPaymentStatus.POR_COBRAR) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(
                            text = "Por cobrar",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                if (shortages.isNotEmpty() && !hideAmounts) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = "Falta stock (${shortages.size})",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            if (order.status == OrderStatus.PENDIENTE || order.status == OrderStatus.EN_REVISION ||
                (canCharge && order.paymentStatus == OrderPaymentStatus.POR_COBRAR && order.status != OrderStatus.CANCELADO)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (order.status == OrderStatus.PENDIENTE) {
                        FilledTonalButton(
                            onClick = { onAdvanceStatus(OrderStatus.EN_REVISION) },
                            modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
                        ) { Text("Iniciar preparación", fontSize = 12.sp, maxLines = 1) }
                    } else if (order.status == OrderStatus.EN_REVISION) {
                        Button(
                            onClick = { onAdvanceStatus(OrderStatus.ENTREGADO) },
                            modifier = Modifier.weight(1f).minimumInteractiveComponentSize()
                        ) { Text("Marcar entregado", fontSize = 12.sp, maxLines = 1) }
                    }
                    if (canCharge && order.paymentStatus == OrderPaymentStatus.POR_COBRAR && order.status != OrderStatus.CANCELADO) {
                        OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.campoFondo
                            ),
                                                        onClick = onCharge,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) { Text("Cobrar", fontSize = 12.sp) }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPill(status: String) {
    val (bg, fg) = when (status.uppercase()) {
        OrderStatus.PENDIENTE -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        OrderStatus.EN_REVISION -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        OrderStatus.ENTREGADO -> Color(0xFFD1FAE5) to Color(0xFF065F46)
        OrderStatus.CANCELADO -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(shape = RoundedCornerShape(999.dp), color = bg) {
        Text(
            text = OrderStatus.displayLabelEs(status),
            color = fg,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun CreateManualOrderDialog(
    products: List<Product>,
    onDismiss: () -> Unit,
    onCreate: (String, String, String, String, List<Pair<Product, Double>>) -> Unit
) {
    var customerName by remember { mutableStateOf("") }
    var customerDoc by remember { mutableStateOf("") }
    var tableLabel by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    val selectedLines = remember { mutableStateMapOf<Int, Pair<Product, Double>>() }

    val matchingProducts = remember(products, query) {
        val q = query.trim().lowercase(Locale.ROOT)
        products.filter {
            q.isBlank() || it.name.lowercase(Locale.ROOT).contains(q) || it.code.lowercase(Locale.ROOT).contains(q)
        }.take(20)
    }

    KeyboardAwareAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nuevo pedido (Por cobrar)", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = customerName,
                    onValueChange = { customerName = it },
                    label = { Text("Cliente") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = tableLabel,
                    onValueChange = { tableLabel = it },
                    label = { Text("Mesa o ubicación (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = notes,
                    onValueChange = { notes = it.take(500) },
                    label = { Text("Notas (opcional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = query,
                    onValueChange = { query = it },
                    label = { Text("Buscar producto") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    modifier = Modifier.fillMaxWidth()
                )
                matchingProducts.take(6).forEach { prod ->
                    val currentQty = selectedLines[prod.id]?.second ?: 0.0
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(prod.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "$${String.format(Locale.US, "%.2f", prod.priceUsd)} • Stock: ${formatQty(prod.stock)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (currentQty > 0.0) {
                                IconButton(
                                    onClick = {
                                        val next = currentQty - 1.0
                                        if (next <= 0.0) selectedLines.remove(prod.id) else selectedLines[prod.id] = prod to next
                                    }
                                ) { Icon(Icons.Filled.Remove, contentDescription = "Quitar uno") }
                                Text(formatQty(currentQty), fontWeight = FontWeight.Bold)
                            }
                            IconButton(
                                onClick = { selectedLines[prod.id] = prod to (currentQty + 1.0) }
                            ) { Icon(Icons.Filled.Add, contentDescription = "Agregar uno") }
                        }
                    }
                }
                if (selectedLines.isNotEmpty()) {
                    HorizontalDivider()
                    val total = selectedLines.values.sumOf { (p, q) -> p.priceUsd * q }
                    Text(
                        "Seleccionados: ${selectedLines.size} línea(s) • Total ref: $${String.format(Locale.US, "%.2f", total)}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onCreate(customerName, customerDoc, tableLabel, notes, selectedLines.values.toList())
                },
                enabled = selectedLines.isNotEmpty()
            ) { Text("Crear pedido") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

private fun formatQty(q: Double): String {
    return if (kotlin.math.abs(q - q.toLong()) < 0.001) {
        q.toLong().toString()
    } else {
        String.format(Locale.US, "%.2f", q).trimEnd('0').trimEnd('.')
    }
}
