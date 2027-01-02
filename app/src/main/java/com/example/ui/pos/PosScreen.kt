package com.example.ui.pos

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import com.example.data.local.Customer
import com.example.data.local.Product
import com.example.ui.CartItem
import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.ui.PosViewModel
import com.example.data.local.DeliveryNote
import com.example.data.local.DeliveryNoteItem
import com.example.data.local.HeldSale
import com.example.ui.components.PagoMovilDialog
import com.example.ui.components.DeliveryNoteDialog
import com.example.ui.components.KeyboardAwareAlertDialog
import com.example.ui.components.KeyboardAwareDialog
import com.example.ui.components.LicenseDialog
import com.example.ui.SEARCH_MODE_LIVE
import com.example.ui.components.ResponsiveActionRow
import com.example.ui.components.TicketDialog
import com.example.utils.Garantia
import com.example.ui.components.bringIntoViewOnFocus
import com.example.ui.theme.campoBorde
import com.example.ui.theme.campoFondo

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PosScreen(
    viewModel: PosViewModel,
    isSidebarVisible: Boolean = false,
    onToggleMenu: (() -> Unit)? = null,
    onNavigateHome: (() -> Unit)? = null
) {
    val bcvRate by viewModel.bcvRate.collectAsStateWithLifecycle()
    val cart by viewModel.cart.collectAsStateWithLifecycle()
    val products by viewModel.allProducts.collectAsStateWithLifecycle()
    val customers by viewModel.allCustomers.collectAsStateWithLifecycle()
    val sales by viewModel.allSales.collectAsStateWithLifecycle()
    val heldSales by viewModel.allHeldSales.collectAsStateWithLifecycle()
    val voiceStatus by viewModel.voiceStatus.collectAsStateWithLifecycle()
    val posPrefillCustomer by viewModel.posPrefillCustomer.collectAsStateWithLifecycle()

    val isLicensed by viewModel.isLicensed.collectAsStateWithLifecycle()
    val isUnlimitedInvoices by viewModel.isUnlimitedDailyInvoices.collectAsStateWithLifecycle()
    val customDailyInvoiceLimit by viewModel.customDailyInvoiceLimit.collectAsStateWithLifecycle()
    val isRequirePinToRemoveProduct by viewModel.isRequirePinToRemoveProduct.collectAsStateWithLifecycle()
    var showAdminPinDialog by remember { mutableStateOf(false) }
    var pendingRemovalAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val deliveryNotes by viewModel.allDeliveryNotes.collectAsStateWithLifecycle()
    val quotes by viewModel.allQuotes.collectAsStateWithLifecycle()
    val todaySalesCount = remember(sales, deliveryNotes, quotes) { viewModel.getTodayMovementsCount() }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var showCheckout by remember { mutableStateOf(false) }
    var showLicenseDialog by remember { mutableStateOf(false) }
    var showLimitInvoiceDialog by remember { mutableStateOf(false) }
    var showAddCustomerDialog by remember { mutableStateOf(false) }
    var showEditRateDialog by remember { mutableStateOf(false) }
    var showHoldCartDialog by remember { mutableStateOf(false) }
    var showHeldSalesListDialog by remember { mutableStateOf(false) }
    var showCreateDeliveryNoteDialog by remember { mutableStateOf(false) }
    var processedSale by remember { mutableStateOf<Pair<Sale, List<SaleItem>>?>(null) }
    var completedDeliveryNote by remember { mutableStateOf<Pair<DeliveryNote, List<DeliveryNoteItem>>?>(null) }
    var customerName by remember { mutableStateOf("") }
    var customerDoc by remember { mutableStateOf("") }
    var customerEmail by remember { mutableStateOf("") }
    var isCustomerDropdownExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var isDropdownExpanded by remember { mutableStateOf(false) }
    var editingCartItem by remember { mutableStateOf<CartItem?>(null) }
    var selectedCategory by remember { mutableStateOf("Todas") }

    val availableCategories = remember(products) {
        val cats = products
            .map { it.category.trim().ifBlank { "General" } }
            .distinct()
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
        listOf("Todas") + cats
    }

    LaunchedEffect(availableCategories) {
        if (selectedCategory !in availableCategories) {
            selectedCategory = "Todas"
        }
    }

    LaunchedEffect(posPrefillCustomer) {
        posPrefillCustomer?.let { (name, doc) ->
            customerName = name
            customerDoc = doc
            viewModel.consumePosPrefillCustomer()
        }
    }

    val pendingOrderCustomer by viewModel.pendingOrderCustomer.collectAsStateWithLifecycle()
    LaunchedEffect(pendingOrderCustomer) {
        if (pendingOrderCustomer != null) {
            val pair = viewModel.consumePendingOrderCustomer()
            if (pair != null) {
                customerName = pair.first
                customerDoc = pair.second
            }
        }
    }

    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    val searchMode by viewModel.searchMode.collectAsStateWithLifecycle()
    var appliedQuery by remember { mutableStateOf("") }

    // Modo de busqueda elegido en Ajustes: mientras escribes (con pausa corta),
    // al terminar de escribir (lupa o enter) o solo con la lupa.
    LaunchedEffect(searchQuery, searchMode) {
        when (searchMode) {
            SEARCH_MODE_LIVE -> {
                delay(300)
                appliedQuery = searchQuery
                if (searchQuery.isNotBlank()) isDropdownExpanded = true
            }
            else -> if (searchQuery.isBlank()) appliedQuery = ""
        }
    }

    val filteredProducts = remember(products, appliedQuery, selectedCategory) {
        val query = appliedQuery.trim()
        products.filter { product ->
            val productCategory = product.category.trim().ifBlank { "General" }
            val matchesCategory = selectedCategory == "Todas" || productCategory.equals(selectedCategory, ignoreCase = true)
            val matchesSearch = query.isBlank() ||
                product.name.contains(query, ignoreCase = true) ||
                com.example.utils.ProductCodes.normalize(product.code).contains(com.example.utils.ProductCodes.normalize(query))
            matchesCategory && matchesSearch
        }
    }

    val filteredCustomers = customers.filter {
        it.documentId.contains(customerDoc, ignoreCase = true) ||
        it.name.contains(customerDoc, ignoreCase = true)
    }

    Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        val configuration = LocalConfiguration.current
        val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

        if (isLandscape) {
            Row(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Left Column: Catalog, Customer, Search, Rate
                Card(
                    modifier = Modifier
                        .weight(1.15f)
                        .fillMaxHeight(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(10.dp)
                    ) {
                        BcvRateAndLicenseBar(
                            bcvRate = bcvRate,
                            heldSalesCount = heldSales.size,
                            isSidebarVisible = isSidebarVisible,
                            onToggleMenu = onToggleMenu,
                            onNavigateHome = onNavigateHome,
                            onHeldSalesClick = { showHeldSalesListDialog = true },
                            onEditRateClick = { showEditRateDialog = true },
                            onRefreshRateClick = { viewModel.refreshRate() }
                        )

                        if (voiceStatus.isNotEmpty()) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                            ) {
                                Text(
                                    voiceStatus,
                                    modifier = Modifier.padding(8.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        CustomerSelectorCard(
                            customerDoc = customerDoc,
                            customerName = customerName,
                            onCustomerSelected = { name, doc ->
                                customerName = name
                                customerDoc = doc
                                customerEmail = filteredCustomers.find { it.documentId == doc }?.email.orEmpty()
                            },
                            filteredCustomers = filteredCustomers,
                            isCustomerDropdownExpanded = isCustomerDropdownExpanded,
                            onExpandedChange = { isCustomerDropdownExpanded = it },
                            onAddNewCustomer = { showAddCustomerDialog = true }
                        )

                        CompactPosSearchField(
                            value = searchQuery,
                            onValueChange = {
                                searchQuery = it
                                if (it.isBlank()) appliedQuery = ""
                            },
                            onSearch = {
                                appliedQuery = searchQuery.trim()
                                isDropdownExpanded = appliedQuery.isNotBlank()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                                .testTag("pos_search_input")
                        )

                        CategoryFilterChipsRow(
                            categories = availableCategories,
                            selectedCategory = selectedCategory,
                            onCategorySelected = { selectedCategory = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Catálogo (${filteredProducts.size}):",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                "Toca para añadir",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (filteredProducts.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "No hay productos coincidentes",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Adaptive(minSize = 130.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                contentPadding = PaddingValues(vertical = 2.dp)
                            ) {
                                items(filteredProducts) { product ->
                                    ProductQuickGridItem(
                                        product = product,
                                        bcvRate = bcvRate,
                                        onAddToCart = { viewModel.addToCart(product) }
                                    )
                                }
                            }
                        }
                    }
                }

                // Right Column: Cart items & Checkout
                Card(
                    modifier = Modifier
                        .weight(0.85f)
                        .fillMaxHeight(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Filled.ShoppingCart, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Text(
                                    "Ticket (${cart.sumOf { it.quantity }}):",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            if (cart.isNotEmpty()) {
                                TextButton(
                                    onClick = {
                                        val action = { viewModel.clearCart() }
                                        if (isRequirePinToRemoveProduct) {
                                            pendingRemovalAction = action
                                            showAdminPinDialog = true
                                        } else {
                                            action()
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) {
                                    Text("Vaciar", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                                }
                            }
                        }

                        if (cart.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        Icons.Filled.ShoppingCart,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                        modifier = Modifier.size(38.dp)
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text("Ticket vacío", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("Toca un producto para facturar", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(cart) { item ->
                                    CartItemRow(
                                        item = item,
                                        bcvRate = bcvRate,
                                        viewModel = viewModel,
                                        onEditClick = { editingCartItem = item },
                                        isRequirePinRemoval = isRequirePinToRemoveProduct,
                                        onRequirePin = { action ->
                                            pendingRemovalAction = action
                                            showAdminPinDialog = true
                                        }
                                    )
                                }
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 6.dp),
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)
                        )

                        TotalsAndCheckoutSection(
                            cart = cart,
                            bcvRate = bcvRate,
                            canProcessInvoices = viewModel.canProcessMoreInvoicesToday(),
                            onLimitReached = { showLimitInvoiceDialog = true },
                            onCheckoutClick = { showCheckout = true },
                            onHoldCartClick = { showHoldCartDialog = true },
                            onDeliveryNoteClick = { showCreateDeliveryNoteDialog = true }
                        )
                    }
                }
            }
        } else {
            Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            // Compact BCV Exchange Rate Header with Navigation Menu Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 12.dp, top = 2.dp, bottom = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (onToggleMenu != null) {
                        IconButton(
                            onClick = onToggleMenu,
                            modifier = Modifier
                                .size(40.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("pos_menu_button")
                        ) {
                            Icon(
                                if (isSidebarVisible) Icons.Filled.MenuOpen else Icons.Filled.Menu,
                                contentDescription = "Alternar menú principal",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (onNavigateHome != null) {
                        IconButton(
                            onClick = onNavigateHome,
                            modifier = Modifier
                                .size(40.dp)
                                .minimumInteractiveComponentSize()
                                .testTag("pos_home_button")
                        ) {
                            Icon(
                                Icons.Filled.Home,
                                contentDescription = "Ir a módulos principales",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier
                            .clickable { showEditRateDialog = true }
                            .padding(horizontal = 4.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            Icons.Filled.CurrencyExchange,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            // Sin tasa no se muestra "Bs. 0,00" ni "1,00": se dice que no hay tasa.
                            if (bcvRate > 0.0) "Tasa BCV: Bs. ${String.format("%.2f", bcvRate)}"
                            else "Tasa BCV: sin tasa",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (bcvRate > 0.0) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.error
                        )
                        Icon(
                            Icons.Filled.Edit,
                            contentDescription = "Editar tasa",
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (heldSales.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                            modifier = Modifier.clickable { showHeldSalesListDialog = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    Icons.Filled.PauseCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "En Espera (${heldSales.size})",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = { viewModel.refreshRate() },
                        modifier = Modifier
                            .size(36.dp)
                            .minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            Icons.Filled.Refresh,
                            contentDescription = "Actualizar Tasa",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (voiceStatus.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp)
                ) {
                    Text(
                        voiceStatus,
                        modifier = Modifier.padding(8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // El selector de cliente se oculta mientras el teclado está abierto
            // para dejar ver la búsqueda y los productos.
            if (!imeVisible) {
                CustomerSelectorCard(
                    customerDoc = customerDoc,
                    customerName = customerName,
                    onCustomerSelected = { name, doc ->
                        customerName = name
                        customerDoc = doc
                        customerEmail = filteredCustomers.find { it.documentId == doc }?.email.orEmpty()
                    },
                    filteredCustomers = filteredCustomers,
                    isCustomerDropdownExpanded = isCustomerDropdownExpanded,
                    onExpandedChange = { isCustomerDropdownExpanded = it },
                    onAddNewCustomer = { showAddCustomerDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp)
                )
            }

            // Barra de búsqueda con lupa + menú de categorías al lado
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ExposedDropdownMenuBox(
                    expanded = isDropdownExpanded,
                    onExpandedChange = { isDropdownExpanded = !isDropdownExpanded },
                    modifier = Modifier.weight(1f)
                ) {
                    CompactPosSearchField(
                        value = searchQuery,
                        onValueChange = {
                            searchQuery = it
                            if (it.isBlank()) appliedQuery = ""
                        },
                        onSearch = {
                            appliedQuery = searchQuery.trim()
                            isDropdownExpanded = appliedQuery.isNotBlank()
                        },
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryEditable)
                            .fillMaxWidth()
                            .testTag("pos_portrait_search_input")
                    )
                    if ((appliedQuery.isNotBlank() || selectedCategory != "Todas") && filteredProducts.isNotEmpty()) {
                        ExposedDropdownMenu(
                            expanded = isDropdownExpanded,
                            onDismissRequest = { isDropdownExpanded = false }
                        ) {
                            filteredProducts.take(MAX_POS_SEARCH_RESULTS).forEach { product ->
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Text(product.name, fontWeight = FontWeight.Bold)
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Text(
                                                        if (product.isRecipe) "Código: ${product.code} • Receta (Ilimitado)" else "Código: ${product.code} • Stock: ${product.stock}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    Surface(
                                                        shape = RoundedCornerShape(4.dp),
                                                        color = if (product.isTaxExempt) Color(0xFF10B981).copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant
                                                    ) {
                                                        Text(
                                                            text = if (product.isTaxExempt) "Exento" else "IVA 16%",
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = if (product.isTaxExempt) Color(0xFF047857) else MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Text("\$${String.format("%.2f", product.priceUsd)}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        }
                                    },
                                    onClick = {
                                        viewModel.addToCart(product)
                                        searchQuery = ""
                                        appliedQuery = ""
                                        isDropdownExpanded = false
                                    }
                                )
                            }
                            if (filteredProducts.size > MAX_POS_SEARCH_RESULTS) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            "Mostrando $MAX_POS_SEARCH_RESULTS de ${filteredProducts.size}. Afina la búsqueda.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    onClick = {},
                                    enabled = false
                                )
                            }
                        }
                    }
                }
                PosCategoryMenuButton(
                    selected = selectedCategory,
                    categories = availableCategories,
                    onSelect = {
                        selectedCategory = it
                        // Una busqueda vieja no debe vaciar la lista al cambiar de categoria.
                        searchQuery = ""
                        appliedQuery = ""
                        isDropdownExpanded = false
                    },
                    modifier = Modifier.testTag("pos_category_menu_button")
                )
            }


            // Tira de productos (Portrait): se muestra siempre, con o sin categoria elegida,
            // para que elegir una categoria no deje la pantalla vacia.
            if (!imeVisible) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (selectedCategory != "Todas") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Categoría: $selectedCategory (${filteredProducts.size})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            TextButton(
                                onClick = { selectedCategory = "Todas" },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.defaultMinSize(minHeight = 36.dp)
                            ) {
                                Text("Ver todas", fontSize = 12.sp)
                            }
                        }
                    }
                    if (filteredProducts.isEmpty()) {
                        Text(
                            "No hay productos coincidentes.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(vertical = 2.dp)
                        ) {
                            items(filteredProducts) { product ->
                                Box(modifier = Modifier.width(156.dp)) {
                                    ProductQuickGridItem(
                                        product = product,
                                        bcvRate = bcvRate,
                                        onAddToCart = { viewModel.addToCart(product) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Cart Items Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Productos en Carrito (${cart.sumOf { it.quantity }}):",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleSmall
                )
                if (cart.isNotEmpty()) {
                    TextButton(
                        onClick = {
                            val action = { viewModel.clearCart() }
                            if (isRequirePinToRemoveProduct) {
                                pendingRemovalAction = action
                                showAdminPinDialog = true
                            } else {
                                action()
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                    ) {
                        Text("Vaciar", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }
                }
            }

            // Cart Items List
            if (cart.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Filled.ShoppingCart,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "El carrito está vacío",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "Selecciona o busca productos arriba para facturar",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(cart) { item ->
                        CartItemRow(
                            item = item,
                            bcvRate = bcvRate,
                            viewModel = viewModel,
                            onEditClick = { editingCartItem = item },
                            isRequirePinRemoval = isRequirePinToRemoveProduct,
                            onRequirePin = { action ->
                                pendingRemovalAction = action
                                showAdminPinDialog = true
                            }
                        )
                    }
                }
            }

            // Balanced, sleek bottom billing bar (No oversized dollar amounts)
            if (cart.isNotEmpty()) {
                val taxableItems = cart.filter { !it.product.isTaxExempt }
                val exemptItems = cart.filter { it.product.isTaxExempt }

                val taxableTotalUsd = taxableItems.sumOf { it.effectivePrice * it.quantity }
                val baseTaxableUsd = taxableTotalUsd / 1.16
                val ivaUsd = taxableTotalUsd - baseTaxableUsd
                val baseExemptUsd = exemptItems.sumOf { it.effectivePrice * it.quantity }

                val totalUsd = taxableTotalUsd + baseExemptUsd
                val totalBs = totalUsd * bcvRate

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    shape = RoundedCornerShape(16.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                ) {
                    Column(modifier = Modifier.padding(if (imeVisible) 8.dp else 14.dp)) {
                        // Con el teclado abierto se oculta el desglose para que el botón
                        // de cobro quede siempre a la vista.
                        if (!imeVisible) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "Base Gravable: \$${String.format("%.2f", baseTaxableUsd)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (baseExemptUsd > 0.001) {
                                    Text(
                                        "Exento: \$${String.format("%.2f", baseExemptUsd)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFF047857),
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Text(
                                    "IVA (16%): \$${String.format("%.2f", ivaUsd)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    if (bcvRate > 0.0) "Tasa: Bs. ${String.format("%.2f", bcvRate)}"
                                    else "Tasa: sin tasa",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (bcvRate > 0.0) MaterialTheme.colorScheme.onSurfaceVariant
                                    else MaterialTheme.colorScheme.error
                                )
                            }

                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 8.dp),
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)
                            )
                        }

                        // Clean, balanced Total (Comfortable 16.sp font, elegant layout)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Total a Facturar:",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "\$${String.format("%.2f", totalUsd)} USD",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 17.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    if (bcvRate > 0.0) "• Bs. ${String.format("%.2f", totalBs)}"
                                    else "• sin tasa",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    color = if (bcvRate > 0.0) MaterialTheme.colorScheme.onSurfaceVariant
                                    else MaterialTheme.colorScheme.error
                                )
                            }
                        }

                        Button(
                            onClick = {
                                // La tasa se consulta al momento de cobrar, no se usa la de la mañana.
                                viewModel.refrescarTasaEnVivo()
                                if (!viewModel.canProcessMoreInvoicesToday()) {
                                    showLimitInvoiceDialog = true
                                } else {
                                    showCheckout = true
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp)
                                .height(46.dp)
                        ) {
                            Icon(Icons.Filled.Payment, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Cobrar / Facturar", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = MaterialTheme.campoFondo
                                ),
                                                                onClick = { showHoldCartDialog = true },
                                enabled = cart.isNotEmpty(),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Icon(Icons.Filled.PauseCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("En Espera", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }

                            OutlinedButton(
                                onClick = { showCreateDeliveryNoteDialog = true },
                                enabled = cart.isNotEmpty(),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF0284C7)),
                                border = BorderStroke(1.dp, Color(0xFF0284C7).copy(alpha = if (cart.isNotEmpty()) 0.6f else 0.2f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp),
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                            ) {
                                Icon(Icons.Filled.LocalShipping, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Nota Entrega", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

    if (showHoldCartDialog) {
        HoldCartDialog(
            cart = cart,
            customerName = customerName,
            customerDocument = customerDoc,
            onDismiss = { showHoldCartDialog = false },
            onConfirm = { note ->
                viewModel.holdCurrentCart(
                    note = note,
                    customerName = customerName,
                    customerDocument = customerDoc,
                    onSuccess = {
                        showHoldCartDialog = false
                        Toast.makeText(context, "Factura guardada en espera", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        )
    }

    if (showHeldSalesListDialog) {
        HeldSalesListDialog(
            viewModel = viewModel,
            onDismiss = { showHeldSalesListDialog = false },
            onRestore = { heldSale ->
                viewModel.restoreHeldCart(heldSale.id) {
                    customerName = heldSale.customerName
                    customerDoc = heldSale.customerDocument
                    Toast.makeText(context, "Factura cargada al carrito", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    if (showCreateDeliveryNoteDialog) {
        CreateDeliveryNoteDialog(
            cart = cart,
            bcvRate = bcvRate,
            customerName = customerName,
            customerDocument = customerDoc,
            onDismiss = { showCreateDeliveryNoteDialog = false },
            onConfirm = { cName, cDoc, recip, reason, displayCurrency ->
                viewModel.processDeliveryNote(
                    customerName = cName,
                    customerDocument = cDoc,
                    recipientName = recip,
                    reasonOrObservation = reason,
                    displayCurrency = displayCurrency,
                    onSuccess = { createdNote ->
                        showCreateDeliveryNoteDialog = false
                        coroutineScope.launch {
                            val noteItems = viewModel.getItemsForDeliveryNote(createdNote.id).firstOrNull() ?: emptyList()
                            completedDeliveryNote = Pair(createdNote, noteItems)
                        }
                        Toast.makeText(context, "Nota de entrega ${createdNote.noteNumber} emitida con éxito", Toast.LENGTH_SHORT).show()
                    },
                    onLimitReached = { msg ->
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                )
            }
        )
    }

    if (showLimitInvoiceDialog) {
        KeyboardAwareAlertDialog(
            onDismissRequest = { showLimitInvoiceDialog = false },
            icon = { Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Límite Diario de Facturación", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = { showLimitInvoiceDialog = false }) {
                        Icon(Icons.Filled.Close, contentDescription = "Cerrar")
                    }
                }
            },
            text = {
                Text(
                    if (!isLicensed) {
                        "La versión sin licencia permite un máximo de 5 movimientos al día (Has registrado $todaySalesCount movimientos hoy).\n\nPara movimientos ilimitados o límites ampliados, el administrador debe registrar una clave de licencia."
                    } else {
                        "Has alcanzado el límite diario de $customDailyInvoiceLimit movimientos (facturas, notas y presupuestos) configurado para esta licencia. Puedes ampliar el límite en la gestión de licencia."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showLimitInvoiceDialog = false
                        showLicenseDialog = true
                    }
                ) {
                    Icon(Icons.Filled.VpnKey, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (!isLicensed) "Registrar Clave" else "Gestionar Licencia")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLimitInvoiceDialog = false }) {
                    Text("Cerrar")
                }
            }
        )
    }

    if (showLicenseDialog) {
        LicenseDialog(
            viewModel = viewModel,
            onDismiss = { showLicenseDialog = false }
        )
    }

    // Cashier Dialog: Add New Customer On-the-Fly
    if (showAddCustomerDialog) {
        QuickAddCustomerDialog(
            initialDoc = if (customerDoc != "V-00000000") customerDoc else "",
            defaultAppEmail = viewModel.getEffectiveAccountEmail(),
            onDismiss = { showAddCustomerDialog = false },
            onConfirm = { name, doc, address, phone, email ->
                viewModel.addCustomer(name, doc, address, phone, email)
                customerName = name
                customerDoc = doc
                customerEmail = email
                showAddCustomerDialog = false
                Toast.makeText(context, "Cliente $name registrado y asignado", Toast.LENGTH_SHORT).show()
            }
        )
    }

    // Manual BCV Rate Dialog
    if (showEditRateDialog) {
        EditRateDialog(
            currentRate = bcvRate,
            onDismiss = { showEditRateDialog = false },
            onConfirm = { newRate ->
                viewModel.setBcvRate(newRate)
                showEditRateDialog = false
                Toast.makeText(context, "Tasa BCV actualizada a Bs. $newRate", Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (editingCartItem != null) {
        val targetItem = editingCartItem!!
        EditCartItemDialog(
            item = targetItem,
            onDismiss = { editingCartItem = null },
            onConfirm = { quantity, price ->
                if (quantity <= 0.0) {
                    val action = { viewModel.removeCartItemCompletely(targetItem) }
                    if (isRequirePinToRemoveProduct) {
                        pendingRemovalAction = action
                        showAdminPinDialog = true
                    } else {
                        action()
                    }
                } else {
                    viewModel.updateCartItem(targetItem, quantity, price)
                }
                editingCartItem = null
            },
            onDelete = {
                val action = { viewModel.removeCartItemCompletely(targetItem) }
                if (isRequirePinToRemoveProduct) {
                    pendingRemovalAction = action
                    showAdminPinDialog = true
                } else {
                    action()
                }
                editingCartItem = null
            }
        )
    }

    if (showAdminPinDialog) {
        AdminPinVerificationDialog(
            onDismiss = {
                showAdminPinDialog = false
                pendingRemovalAction = null
            },
            onPinVerified = {
                val action = pendingRemovalAction
                showAdminPinDialog = false
                pendingRemovalAction = null
                action?.invoke()
                Toast.makeText(context, "Eliminación autorizada con éxito", Toast.LENGTH_SHORT).show()
            },
            viewModel = viewModel
        )
    }

    if (showCheckout) {
        CheckoutDialog(
            viewModel = viewModel,
            customerName = customerName,
            customerDoc = customerDoc,
            customerEmail = customerEmail,
            onDismiss = { showCheckout = false },
            onSaleComplete = { sale, items ->
                processedSale = Pair(sale, items)
                showCheckout = false
                customerName = ""
                customerDoc = ""
                customerEmail = ""
                // Si hay impresora fiscal activada, la factura se emite y solo queda EMITIDA cuando
                // la impresora confirma con su numero de control.
                viewModel.printFiscalInvoice(context, sale, items)
            }
        )
    }

    processedSale?.let { (sale, items) ->
        TicketDialog(
            saleInicial = sale,
            items = items,
            viewModel = viewModel,
            onDismiss = { processedSale = null }
        )
    }

    completedDeliveryNote?.let { (note, items) ->
        DeliveryNoteDialog(
            note = note,
            items = items,
            viewModel = viewModel,
            onDismiss = { completedDeliveryNote = null }
        )
    }
}

@Composable
fun EditRateDialog(
    currentRate: Double,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    var rateStr by remember { mutableStateOf(String.format("%.2f", currentRate).replace(",", ".")) }

    KeyboardAwareAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Ajustar Tasa Oficial BCV", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Cerrar")
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Introduce la tasa de cambio en Bolívares por Dólar:", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = rateStr,
                    onValueChange = { rateStr = it },
                    label = { Text("Tasa (Bs / USD)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                    shape = RoundedCornerShape(10.dp)
                )
            }
        },
        confirmButton = {
            Button(onClick = {
                val clean = rateStr.trim().replace(",", ".").toDoubleOrNull()
                if (clean != null && clean > 0) {
                    onConfirm(clean)
                }
            }) {
                Text("Guardar Tasa")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuickAddCustomerDialog(
    initialDoc: String,
    defaultAppEmail: String = "",
    onDismiss: () -> Unit,
    onConfirm: (name: String, documentId: String, address: String, phone: String, email: String) -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var docPrefix by remember { mutableStateOf("V-") }
    var docNumber by remember {
        val clean = initialDoc.removePrefix("V-").removePrefix("J-").removePrefix("E-").removePrefix("G-")
        mutableStateOf(clean)
    }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }

    KeyboardAwareDialog(
        onDismissRequest = onDismiss,
        maxWidth = 520.dp,
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 8.dp
    ) {
            Column(
                modifier = Modifier
                    .padding(18.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.PersonAdd, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Registrar Nuevo Cliente", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Cerrar")
                    }
                }

                Text(
                    "Agrega el cliente para emitir su factura:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Cédula / RIF with Prefix
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    var expandedPrefix by remember { mutableStateOf(false) }
                    Box(modifier = Modifier.width(90.dp)) {
                        OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.campoFondo
                            ),
                                                        onClick = { expandedPrefix = true },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().height(56.dp)
                        ) {
                            Text(docPrefix, fontWeight = FontWeight.Bold)
                        }
                        DropdownMenu(expanded = expandedPrefix, onDismissRequest = { expandedPrefix = false }) {
                            listOf("V-", "J-", "E-", "G-").forEach { p ->
                                DropdownMenuItem(
                                    text = { Text(p, fontWeight = FontWeight.Bold) },
                                    onClick = {
                                        docPrefix = p
                                        expandedPrefix = false
                                    }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.campoFondo,
                            unfocusedContainerColor = MaterialTheme.campoFondo
                        ),
                                                value = docNumber,
                        onValueChange = { docNumber = it },
                        label = { Text("Cédula / RIF *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).bringIntoViewOnFocus()
                    )
                }

                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre o Razón Social *") },
                    leadingIcon = { Icon(Icons.Filled.Badge, contentDescription = null) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus()
                )

                // Email field with N/A button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.campoFondo,
                            unfocusedContainerColor = MaterialTheme.campoFondo
                        ),
                                                value = email,
                        onValueChange = { email = it },
                        label = { Text("Correo (Factura Digital)") },
                        placeholder = { Text("cliente@ejemplo.com") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        leadingIcon = { Icon(Icons.Filled.Email, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).bringIntoViewOnFocus()
                    )

                    OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.campoFondo
                        ),
                                                onClick = {
                            val accEmail = defaultAppEmail.ifBlank { "facturacion@cajapos.com" }
                            email = accEmail
                            Toast.makeText(context, "Asignado correo de la cuenta: $accEmail", Toast.LENGTH_SHORT).show()
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier.height(56.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("N/A", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text("Cuenta", fontSize = 9.sp)
                        }
                    }
                }

                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Teléfono de Contacto") },
                    leadingIcon = { Icon(Icons.Filled.Phone, contentDescription = null) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus()
                )

                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = address,
                    onValueChange = { address = it },
                    label = { Text("Dirección (Opcional)") },
                    leadingIcon = { Icon(Icons.Filled.Home, contentDescription = null) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus()
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Cancelar")
                    }
                    Button(
                        onClick = {
                            val fullDoc = "$docPrefix${docNumber.trim()}"
                            if (name.isNotBlank() && docNumber.isNotBlank()) {
                                onConfirm(name.trim(), fullDoc, address.trim(), phone.trim(), email.trim())
                            }
                        },
                        enabled = name.isNotBlank() && docNumber.isNotBlank(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Guardar y Asignar")
                    }
                }
            }
    }
}

// Utility to cleanly parse user currency inputs (supporting commas, dots, and empty strings)
private fun parseUserAmount(input: String): Double {
    val sanitized = input.trim().replace(" ", "").replace(",", ".")
    return sanitized.toDoubleOrNull() ?: 0.0
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CheckoutDialog(
    viewModel: PosViewModel,
    customerName: String,
    customerDoc: String,
    customerEmail: String = "",
    onDismiss: () -> Unit,
    onSaleComplete: (Sale, List<SaleItem>) -> Unit
) {
    var cashUsdInput by remember { mutableStateOf("") }
    var mobileBsInput by remember { mutableStateOf("") }
    var cardBsInput by remember { mutableStateOf("") }
    var biopagoBsInput by remember { mutableStateOf("") }
    var efectivoBsInput by remember { mutableStateOf("") }
    var divisasElectronicasInput by remember { mutableStateOf("") }
    var casheaUsdInput by remember { mutableStateOf("") }
    var creditUsdInput by remember { mutableStateOf("") }
    var creditDueDateDays by remember { mutableStateOf(15) }
    var creditNotesInput by remember { mutableStateOf("") }
    var discountUsdInput by remember { mutableStateOf("") }
    var showPagoMovilDialog by remember { mutableStateOf(false) }
    var pagoMovilEstado by remember { mutableStateOf("") }
    var pagoMovilReferencia by remember { mutableStateOf("") }
    var pagoMovilMensaje by remember { mutableStateOf("") }

    val bcvRate by viewModel.bcvRate.collectAsStateWithLifecycle()
    val cart by viewModel.cart.collectAsStateWithLifecycle()
    val isLicensed by viewModel.isLicensed.collectAsStateWithLifecycle()
    val isUnlimitedInvoices by viewModel.isUnlimitedDailyInvoices.collectAsStateWithLifecycle()
    val customDailyInvoiceLimit by viewModel.customDailyInvoiceLimit.collectAsStateWithLifecycle()
    val canProcessSale = viewModel.canProcessMoreInvoicesToday()
    val maxAllowedInvoices = viewModel.getMaxDailyInvoicesAllowed()
    val todaySalesCount = viewModel.getTodayMovementsCount()
    var showLicenseDialogInCheckout by remember { mutableStateOf(false) }

    var isSavingSale by remember { mutableStateOf(false) }
    var saleErrorMessage by remember { mutableStateOf<String?>(null) }
    val effectiveRate = if (bcvRate > 0.001) bcvRate else 1.0

    val taxableItems = cart.filter { !it.product.isTaxExempt }
    val exemptItems = cart.filter { it.product.isTaxExempt }

    val taxableGrossUsd = taxableItems.sumOf { it.effectivePrice * it.quantity }
    val exemptGrossUsd = exemptItems.sumOf { it.effectivePrice * it.quantity }

    val subtotalTaxableBase = taxableGrossUsd / 1.16
    val subtotalExemptBase = exemptGrossUsd
    val subtotalBeforeTax = subtotalTaxableBase + subtotalExemptBase

    val enteredDiscountUsd = parseUserAmount(discountUsdInput)
    val effectiveDiscountUsd = minOf(maxOf(0.0, enteredDiscountUsd), subtotalBeforeTax)

    val ratioTaxable = if (subtotalBeforeTax > 0.0001) subtotalTaxableBase / subtotalBeforeTax else 1.0
    val ratioExempt = if (subtotalBeforeTax > 0.0001) subtotalExemptBase / subtotalBeforeTax else 0.0

    val discountTaxable = effectiveDiscountUsd * ratioTaxable
    val discountExempt = effectiveDiscountUsd * ratioExempt

    val baseTaxableUsd = maxOf(0.0, subtotalTaxableBase - discountTaxable)
    val baseExemptUsd = maxOf(0.0, subtotalExemptBase - discountExempt)

    val ivaUsd = baseTaxableUsd * 0.16
    val productsTotalUsd = baseTaxableUsd + baseExemptUsd + ivaUsd
    val productsTotalBs = productsTotalUsd * effectiveRate

    // Reactive payments
    // Un metodo apagado no cobra nada, aunque haya quedado un monto escrito de antes.
    val metodosPago by viewModel.metodosPago.collectAsStateWithLifecycle()
    val paidCashUsd = if (metodosPago.divisas) parseUserAmount(cashUsdInput) else 0.0
    val paidMobileBs = if (metodosPago.pagoMovil) parseUserAmount(mobileBsInput) else 0.0
    val paidCardBs = if (metodosPago.punto) parseUserAmount(cardBsInput) else 0.0
    val paidBiopagoBs = if (metodosPago.biopago) parseUserAmount(biopagoBsInput) else 0.0
    val paidEfectivoBs = if (metodosPago.efectivoBs) parseUserAmount(efectivoBsInput) else 0.0
    val paidDivisasElectronicasUsd =
        if (metodosPago.divisasElectronicas) parseUserAmount(divisasElectronicasInput) else 0.0
    val paidCasheaUsd = if (metodosPago.cashea) parseUserAmount(casheaUsdInput) else 0.0
    val paidCreditUsd = if (metodosPago.credito) parseUserAmount(creditUsdInput) else 0.0

    // Converted to USD
    val paidMobileUsd = paidMobileBs / effectiveRate
    val paidCardUsd = paidCardBs / effectiveRate
    val paidBiopagoUsd = paidBiopagoBs / effectiveRate
    val paidEfectivoBsUsd = paidEfectivoBs / effectiveRate

    // 3% IGTF applies exclusively on payments made in foreign currency (divisas en efectivo)
    val igtfUsd = if (paidCashUsd > 0.001) paidCashUsd * 0.03 else 0.0
    val igtfBs = igtfUsd * effectiveRate

    val totalDueUsd = productsTotalUsd + igtfUsd
    val totalDueBs = (productsTotalUsd * effectiveRate) + igtfBs

    val totalPaidUsd = paidCashUsd + paidMobileUsd + paidCardUsd + paidBiopagoUsd +
        paidEfectivoBsUsd + paidDivisasElectronicasUsd + paidCasheaUsd + paidCreditUsd

    // Difference
    val remainingUsd = totalDueUsd - totalPaidUsd
    val remainingBs = remainingUsd * effectiveRate

    // Se calculan aca arriba: los usa la barra fija de abajo, que va fuera del scroll.
    val isPaidComplete = remainingUsd <= 0.009
    val isOverpaid = remainingUsd < -0.009

    KeyboardAwareDialog(
        onDismissRequest = onDismiss,
        maxWidth = 560.dp,
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 6.dp
    ) {
            Column(
                modifier = Modifier.padding(horizontal = 18.dp).padding(top = 18.dp)
            ) {
                // El cuerpo scrollea: con los siete metodos de pago el contenido no entra en una
                // pantalla, y antes se cortaba en el ultimo campo.
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Cobro de Factura", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = "Cerrar", modifier = Modifier.size(18.dp))
                    }
                }

                // Balanced, compact invoice summary card (Clean typography, no oversized USD text)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ResponsiveActionRow(
                            breakpoint = 310.dp,
                            verticalSpacing = 2.dp,
                            stackedActionAlignment = Alignment.Start,
                            content = { Text("Total a Pagar:", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold) },
                            action = {
                                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        "\$${String.format("%.2f", totalDueUsd)} USD",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        "(Bs. ${String.format("%.2f", totalDueBs)})",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        )

                        ResponsiveActionRow(
                            breakpoint = 310.dp,
                            verticalSpacing = 2.dp,
                            stackedActionAlignment = Alignment.Start,
                            content = {
                                Text(
                                    "Base: \$${String.format("%.2f", baseTaxableUsd)}" +
                                        (if (baseExemptUsd > 0.001) " • Exento: \$${String.format("%.2f", baseExemptUsd)}" else "") +
                                        " • IVA (16%): \$${String.format("%.2f", ivaUsd)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            action = {
                                Text(
                                    "Tasa: Bs. ${String.format("%.2f", effectiveRate)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        )

                        if (effectiveDiscountUsd > 0.001) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color(0xFFE11D48).copy(alpha = 0.12f),
                                modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Descuento Aplicado (pre-IVA):",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        color = Color(0xFFBE123C)
                                    )
                                    Text(
                                        "-\$${String.format("%.2f", effectiveDiscountUsd)} USD (-Bs. ${String.format("%.2f", effectiveDiscountUsd * effectiveRate)})",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        color = Color(0xFFBE123C)
                                    )
                                }
                            }
                        }

                        if (igtfUsd > 0.001) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color(0xFFF59E0B).copy(alpha = 0.15f),
                                modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "IGTF (3% Divisas):",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        color = Color(0xFFB45309)
                                    )
                                    Text(
                                        "+\$${String.format("%.2f", igtfUsd)} USD (+Bs. ${String.format("%.2f", igtfBs)})",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        color = Color(0xFFB45309)
                                    )
                                }
                            }
                        }

                        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))

                        Text(
                            "Cliente: $customerName ($customerDoc)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }

                // Descuento en Factura (se descuenta del subtotal antes de sumarle el IVA)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, if (effectiveDiscountUsd > 0.0) Color(0xFFE11D48).copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Filled.Discount, contentDescription = null, tint = Color(0xFFE11D48), modifier = Modifier.size(16.dp))
                                Text("Descuento en Factura (Pre-IVA)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            }
                            if (effectiveDiscountUsd > 0.0) {
                                Text(
                                    "-\$${String.format("%.2f", effectiveDiscountUsd)} USD",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFFE11D48),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        OutlinedTextField(
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.campoFondo,
                                unfocusedContainerColor = MaterialTheme.campoFondo
                            ),
                                                        value = discountUsdInput,
                            onValueChange = { discountUsdInput = it },
                            placeholder = { Text("0.00 (Monto en USD)") },
                            prefix = { Text("\$ ", fontWeight = FontWeight.Bold, color = Color(0xFFE11D48)) },
                            trailingIcon = {
                                if (discountUsdInput.isNotBlank()) {
                                    IconButton(onClick = { discountUsdInput = "" }, modifier = Modifier.size(24.dp)) {
                                        Icon(Icons.Filled.Clear, contentDescription = "Quitar descuento", modifier = Modifier.size(16.dp))
                                    }
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus()
                        )
                        Text(
                            "Se descuenta del subtotal antes de aplicar el 16% de IVA.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 10.5.sp
                        )
                    }
                }

                Text("Métodos de Pago:", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)

                // 1. Pago Móvil (Bs) with live subtraction and USD equivalent
                if (metodosPago.pagoMovil) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Pago Móvil (Bs)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            if (remainingUsd > 0.009) {
                                TextButton(
                                    onClick = {
                                        val neededBs = (remainingUsd * effectiveRate).coerceAtLeast(0.0)
                                        mobileBsInput = String.format("%.2f", neededBs).replace(",", ".")
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.height(24.dp)
                                ) {
                                    Text("Pagar Restante en Bs", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        OutlinedTextField(
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.campoFondo,
                                unfocusedContainerColor = MaterialTheme.campoFondo
                            ),
                                                        value = mobileBsInput,
                            onValueChange = { mobileBsInput = it },
                            placeholder = { Text("0.00") },
                            prefix = { Text("Bs. ", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) },
                            trailingIcon = {
                                if (paidMobileBs > 0) {
                                    Text(
                                        "≈ \$${String.format("%.2f", paidMobileUsd)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(end = 10.dp)
                                    )
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus()
                        )
                    }
                }

                // 2. Efectivo USD ($) with live subtraction and 3% IGTF explanation
                if (metodosPago.divisas) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Efectivo Divisas ($ USD)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = Color(0xFFF59E0B).copy(alpha = 0.18f)
                                ) {
                                    Text(
                                        "+3% IGTF",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFB45309),
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            if (remainingUsd > 0.009) {
                                TextButton(
                                    onClick = {
                                        val unpaidProductUsd = (productsTotalUsd - (paidMobileUsd + paidCardUsd + paidCasheaUsd + paidCreditUsd)).coerceAtLeast(0.0)
                                        val neededCashUsd = unpaidProductUsd * 1.03
                                        cashUsdInput = String.format("%.2f", neededCashUsd).replace(",", ".")
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.height(24.dp)
                                ) {
                                    Text("Pagar Restante en \$", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        OutlinedTextField(
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.campoFondo,
                                unfocusedContainerColor = MaterialTheme.campoFondo
                            ),
                                                        value = cashUsdInput,
                            onValueChange = { cashUsdInput = it },
                            placeholder = { Text("0.00") },
                            prefix = { Text("\$ ", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus()
                        )
                    }
                }

                // 2.5. Efectivo Bs: billetes en bolivares, distinto del efectivo en divisas
                if (metodosPago.efectivoBs) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Efectivo Bs", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            if (remainingUsd > 0.009) {
                                TextButton(
                                    onClick = {
                                        val neededBs = (remainingUsd * effectiveRate).coerceAtLeast(0.0)
                                        efectivoBsInput = String.format("%.2f", neededBs).replace(",", ".")
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.height(24.dp)
                                ) {
                                    Text("Pagar Restante", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        OutlinedTextField(
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.campoFondo,
                                unfocusedContainerColor = MaterialTheme.campoFondo
                            ),
                            value = efectivoBsInput,
                            onValueChange = { efectivoBsInput = it },
                            label = { Text("Monto en Bolívares") },
                            placeholder = { Text("0.00") },
                            trailingIcon = {
                                if (paidEfectivoBsUsd > 0.001) {
                                    Text(
                                        "\$${String.format("%.2f", paidEfectivoBsUsd)}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(end = 8.dp)
                                    )
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus()
                        )
                    }
                }

                // 3. Punto de Venta / Tarjeta (Bs) with live subtraction
                if (metodosPago.punto) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Punto de Venta / Tarjeta (Bs)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            if (remainingUsd > 0.009) {
                                TextButton(
                                    onClick = {
                                        val neededBs = (remainingUsd * effectiveRate).coerceAtLeast(0.0)
                                        cardBsInput = String.format("%.2f", neededBs).replace(",", ".")
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.height(24.dp)
                                ) {
                                    Text("Pagar Restante en Bs", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        OutlinedTextField(
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.campoFondo,
                                unfocusedContainerColor = MaterialTheme.campoFondo
                            ),
                                                        value = cardBsInput,
                            onValueChange = { cardBsInput = it },
                            placeholder = { Text("0.00") },
                            prefix = { Text("Bs. ", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) },
                            trailingIcon = {
                                if (paidCardBs > 0) {
                                    Text(
                                        "≈ \$${String.format("%.2f", paidCardUsd)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(end = 10.dp)
                                    )
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus()
                        )
                    }
                }

                // 3.4. Biopago (Bs): debito con huella por el punto, va aparte del punto comun
                if (metodosPago.biopago) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Biopago (Bs)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            if (remainingUsd > 0.009) {
                                TextButton(
                                    onClick = {
                                        val neededBs = (remainingUsd * effectiveRate).coerceAtLeast(0.0)
                                        biopagoBsInput = String.format("%.2f", neededBs).replace(",", ".")
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.height(24.dp)
                                ) {
                                    Text("Pagar Restante", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        OutlinedTextField(
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.campoFondo,
                                unfocusedContainerColor = MaterialTheme.campoFondo
                            ),
                            value = biopagoBsInput,
                            onValueChange = { biopagoBsInput = it },
                            label = { Text("Monto en Bolívares") },
                            placeholder = { Text("0.00") },
                            leadingIcon = { Icon(Icons.Filled.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            trailingIcon = {
                                if (paidBiopagoUsd > 0.001) {
                                    Text(
                                        "\$${String.format("%.2f", paidBiopagoUsd)}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(end = 8.dp)
                                    )
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus()
                        )
                    }
                }

                // 3.45. Divisas electronicas ($ USD): transferencia o zinli, no efectivo
                if (metodosPago.divisasElectronicas) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Divisas Electrónicas (\$ USD)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            if (remainingUsd > 0.009) {
                                TextButton(
                                    onClick = {
                                        divisasElectronicasInput = String.format(java.util.Locale.US, "%.2f", remainingUsd)
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.height(24.dp)
                                ) {
                                    Text("Pagar Restante", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        OutlinedTextField(
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.campoFondo,
                                unfocusedContainerColor = MaterialTheme.campoFondo
                            ),
                            value = divisasElectronicasInput,
                            onValueChange = { divisasElectronicasInput = it },
                            label = { Text("Monto en Dólares") },
                            placeholder = { Text("0.00") },
                            trailingIcon = {
                                if (paidDivisasElectronicasUsd > 0.001) {
                                    Text(
                                        "Bs. ${String.format("%.2f", paidDivisasElectronicasUsd * effectiveRate)}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(end = 8.dp)
                                    )
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus()
                        )
                    }
                }

                // 3.5. Cashea ($ USD) with live subtraction and Bs equivalent
                if (metodosPago.cashea) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFFFACC15)
                                ) {
                                    Text(
                                        "Cashea",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color(0xFF111827),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Text("Cashea (\$ USD)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            }
                            if (remainingUsd > 0.009) {
                                TextButton(
                                    onClick = {
                                        val neededCashea = remainingUsd.coerceAtLeast(0.0)
                                        casheaUsdInput = String.format(java.util.Locale.US, "%.2f", neededCashea)
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("checkout_cashea_fill_button")
                                ) {
                                    Text("Pagar Restante con Cashea", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        OutlinedTextField(
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.campoFondo,
                                unfocusedContainerColor = MaterialTheme.campoFondo
                            ),
                                                        value = casheaUsdInput,
                            onValueChange = { casheaUsdInput = it },
                            placeholder = { Text("0.00") },
                            prefix = { Text("\$ ", fontWeight = FontWeight.Bold, color = Color(0xFFCA8A04)) },
                            trailingIcon = {
                                if (paidCasheaUsd > 0) {
                                    Text(
                                        "≈ Bs. ${String.format("%.2f", paidCasheaUsd * effectiveRate)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFCA8A04),
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(end = 10.dp)
                                    )
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .bringIntoViewOnFocus()
                                .testTag("checkout_cashea_input")
                        )
                    }
                }

                // 4. Crédito Otorgado ($ USD - Cuentas por Cobrar)
                if (metodosPago.credito) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null, tint = Color(0xFFD97706), modifier = Modifier.size(16.dp))
                                Text("Crédito / Cuenta por Cobrar (\$ USD)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = Color(0xFFB45309))
                            }
                            if (remainingUsd > 0.009) {
                                TextButton(
                                    onClick = {
                                        creditUsdInput = String.format(java.util.Locale.US, "%.2f", remainingUsd)
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.height(24.dp)
                                ) {
                                    Text("Asignar Restante a Crédito", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFFD97706))
                                }
                            }
                        }

                        OutlinedTextField(
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.campoFondo,
                                unfocusedContainerColor = MaterialTheme.campoFondo
                            ),
                                                        value = creditUsdInput,
                            onValueChange = { creditUsdInput = it },
                            placeholder = { Text("0.00") },
                            prefix = { Text("$ ", fontWeight = FontWeight.Bold, color = Color(0xFFD97706)) },
                            trailingIcon = {
                                if (paidCreditUsd > 0) {
                                    Text(
                                        "≈ Bs. ${String.format("%.2f", paidCreditUsd * effectiveRate)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFD97706),
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(end = 10.dp)
                                    )
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus()
                        )

                        // Credit due date and details if credit is granted
                        if (paidCreditUsd > 0.001) {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF3C7).copy(alpha = 0.6f)),
                                border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        "Plazo para pago del crédito:",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF92400E)
                                    )
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        listOf(7, 15, 30, 45).forEach { days ->
                                            FilterChip(
colors = FilterChipDefaults.filterChipColors(
                                                    containerColor = MaterialTheme.campoFondo,
                                                    labelColor = MaterialTheme.colorScheme.onSurface,
                                                    iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                                ),
                                                                                                selected = creditDueDateDays == days,
                                                onClick = { creditDueDateDays = days },
                                                label = { Text("$days Días", fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                                            )
                                        }
                                    }
                                    OutlinedTextField(
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = MaterialTheme.campoFondo,
                                            unfocusedContainerColor = MaterialTheme.campoFondo
                                        ),
                                                                                value = creditNotesInput,
                                        onValueChange = { creditNotesInput = it },
                                        label = { Text("Notas o condiciones del crédito", fontSize = 11.sp) },
                                        placeholder = { Text("Ej: Pago acordado quincena...", fontSize = 11.sp) },
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus()
                                    )
                                    Text(
                                        "ℹ️ La deuda de $${String.format(java.util.Locale.US, "%.2f", paidCreditUsd)} USD quedará registrada a nombre de '${customerName.ifBlank { "Consumidor Final" }}' para su cobranza posterior.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF78350F)
                                    )
                                }
                            }
                        }
                    }
                }

                // Live Dynamic Remaining / Change Indicator

                Surface(
                    color = when {
                        isOverpaid -> Color(0xFF3B82F6).copy(alpha = 0.15f)
                        isPaidComplete -> Color(0xFF10B981).copy(alpha = 0.15f)
                        else -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
                    },
                    border = BorderStroke(
                        1.dp,
                        when {
                            isOverpaid -> Color(0xFF3B82F6).copy(alpha = 0.4f)
                            isPaidComplete -> Color(0xFF10B981).copy(alpha = 0.4f)
                            else -> MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
                        }
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = when {
                                    isOverpaid -> "Cambio / Vuelto a entregar:"
                                    isPaidComplete -> "Pago completado con éxito"
                                    else -> "Restante por cobrar:"
                                },
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium,
                                color = when {
                                    isOverpaid -> Color(0xFF2563EB)
                                    isPaidComplete -> Color(0xFF059669)
                                    else -> MaterialTheme.colorScheme.error
                                }
                            )
                            if (isPaidComplete && !isOverpaid) {
                                Text("Total cubierto correctamente", style = MaterialTheme.typography.labelSmall, color = Color(0xFF059669))
                            }
                        }

                        val balanceText = when {
                            isOverpaid -> "\$" + String.format("%.2f", -remainingUsd) + " USD (Bs. " + String.format("%.2f", -remainingBs) + ")"
                            isPaidComplete -> "✓ Listo"
                            else -> "\$" + String.format("%.2f", remainingUsd) + " USD (Bs. " + String.format("%.2f", remainingBs) + ")"
                        }
                        Text(
                            text = balanceText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = when {
                                isOverpaid -> Color(0xFF2563EB)
                                isPaidComplete -> Color(0xFF059669)
                                else -> MaterialTheme.colorScheme.error
                            }
                        )
                    }
                }

                if (remainingUsd > 0.009) {
                    Text(
                        text = "Falta cobrar \$${String.format(java.util.Locale.US, "%.2f", remainingUsd)}. Registra el saldo como crédito para poder facturar.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (!canProcessSale) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                Text(
                                    "Límite Diario Alcanzado ($todaySalesCount / $maxAllowedInvoices)",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            Text(
                                if (!isLicensed) {
                                    "La versión sin licencia permite un máximo de 5 facturas al día. El administrador debe registrar una clave de licencia para continuar facturando."
                                } else {
                                    "Has alcanzado el límite de $maxAllowedInvoices facturas al día configurado para esta licencia."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            TextButton(
                                onClick = { showLicenseDialogInCheckout = true },
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Text(
                                    if (!isLicensed) "🔑 Registrar Clave de Licencia" else "⚙️ Configurar Licencia",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }

                saleErrorMessage?.let { errMsg ->
                    Text(
                        text = errMsg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }

                // Verificacion opcional del pago movil: no bloquea la venta, solo avisa.
                if (viewModel.prefs.isPagoMovilVerificacionEnabled && paidMobileBs > 0.001) {
                    val pagoMovilListo = viewModel.pagoMovilRepository.faltaConfiguracion() == null
                    val colorPago = when (pagoMovilEstado) {
                        "APROBADO" -> Color(0xFF047857)
                        "NO_ENCONTRADO" -> Color(0xFFB91C1C)
                        "ERROR", "SIN_CONEXION" -> Color(0xFFB45309)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colorPago.copy(alpha = 0.10f),
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (pagoMovilEstado == "APROBADO") Icons.Filled.CheckCircle else Icons.Filled.CloudOff,
                                contentDescription = null,
                                tint = colorPago,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    when (pagoMovilEstado) {
                                        "APROBADO" -> "Pago movil confirmado (ref. $pagoMovilReferencia)"
                                        "NO_ENCONTRADO" -> "El banco no encontro ese pago movil"
                                        "SIN_CONEXION" -> "No se pudo verificar el pago movil"
                                        "ERROR" -> "El banco rechazo la consulta del pago movil"
                                        else -> if (pagoMovilListo) "Pago movil sin verificar" else "Pago movil: falta configurar la API en Ajustes"
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colorPago
                                )
                                if (pagoMovilMensaje.isNotBlank() && pagoMovilEstado != "APROBADO") {
                                    Text(
                                        pagoMovilMensaje,
                                        fontSize = 10.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (pagoMovilListo) {
                                TextButton(
                                    onClick = { showPagoMovilDialog = true },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.testTag("pago_movil_button")
                                ) {
                                    Text(
                                        if (pagoMovilEstado == "APROBADO") "Ver" else "Confirmar pago movil",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }

                }

                // Actions: barra fija abajo, siempre visible y por encima de la barra del
                // sistema. No va dentro del scroll.
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .navigationBarsPadding()
                        .padding(top = 8.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Cancelar")
                    }
                    Button(
                        onClick = {
                            if (!isSavingSale) {
                                isSavingSale = true
                                saleErrorMessage = null
                                val creditDueTimestamp = if (paidCreditUsd > 0.001) {
                                    System.currentTimeMillis() + (creditDueDateDays.toLong() * 24L * 60L * 60L * 1000L)
                                } else {
                                    0L
                                }
                                viewModel.processSale(
                                    customerName = customerName,
                                    customerDocument = customerDoc,
                                    paymentCashUsd = paidCashUsd,
                                    paymentMobileBs = paidMobileBs,
                                    paymentCardBs = paidCardBs,
                                    paymentBiopagoBs = paidBiopagoBs,
                                    paymentCashBs = paidEfectivoBs,
                                    paymentDivisasElectronicasUsd = paidDivisasElectronicasUsd,
                                    paymentCreditUsd = paidCreditUsd,
                                    paymentCasheaUsd = paidCasheaUsd,
                                    creditDueDate = creditDueTimestamp,
                                    creditNotes = creditNotesInput.trim(),
                                    discountUsd = effectiveDiscountUsd,
                                    customerEmail = customerEmail,
                                    onError = { msg ->
                                        isSavingSale = false
                                        saleErrorMessage = msg
                                    },
                                    onSuccess = { sale ->
                                        if (pagoMovilEstado.isNotBlank()) {
                                            viewModel.registrarPagoMovilVerificado(
                                                sale.id,
                                                pagoMovilEstado,
                                                pagoMovilReferencia,
                                                pagoMovilMensaje
                                            )
                                        }
                                        val items = cart.map {
                                            val garantiaValor = if (viewModel.ofrecerGarantia.value) it.garantiaValor else 0
                                            SaleItem(
                                                id = 0,
                                                saleId = sale.id,
                                                productId = it.product.id,
                                                productName = it.product.name,
                                                quantity = it.quantity,
                                                priceUsd = it.effectivePrice,
                                                isTaxExempt = it.product.isTaxExempt,
                                                garantiaValor = garantiaValor,
                                                garantiaUnidad = if (garantiaValor > 0) it.garantiaUnidad else "",
                                                garantiaVencimiento = Garantia.vencimientoDesde(
                                                    sale.timestamp, garantiaValor, it.garantiaUnidad
                                                )
                                            )
                                        }
                                        onSaleComplete(sale, items)
                                    }
                                )
                            }
                        },
                        enabled = canProcessSale && isPaidComplete && !isSavingSale,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text(if (isSavingSale) "Guardando..." else "Confirmar Venta")
                    }
                }
            }
    }

    if (showPagoMovilDialog) {
        PagoMovilDialog(
            viewModel = viewModel,
            importeBs = paidMobileBs,
            onDismiss = { showPagoMovilDialog = false },
            onVerificado = { resultado, consulta ->
                pagoMovilEstado = resultado.estado.name
                pagoMovilReferencia = consulta.referencia
                pagoMovilMensaje = resultado.mensaje
                showPagoMovilDialog = false
            }
        )
    }

    if (showLicenseDialogInCheckout) {
        LicenseDialog(
            viewModel = viewModel,
            onDismiss = { showLicenseDialogInCheckout = false }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditCartItemDialog(
    item: CartItem,
    onDismiss: () -> Unit,
    onConfirm: (quantity: Double, price: Double?) -> Unit,
    onDelete: () -> Unit = {}
) {
    var quantityStr by remember { mutableStateOf(if (item.product.allowDecimalQuantity) item.quantity.toString() else item.quantity.toInt().toString()) }
    var priceStr by remember { mutableStateOf(item.effectivePrice.toString()) }
    var selectedWholesale by remember {
        mutableStateOf(
            item.product.wholesalePriceUsd > 0.0 &&
                abs(item.effectivePrice - item.product.wholesalePriceUsd) < 0.001
        )
    }

    KeyboardAwareAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Editar Item") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(item.product.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = quantityStr,
                    onValueChange = { quantityStr = it },
                    label = { Text("Cantidad") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                    supportingText = {
                        if (!item.product.allowDecimalQuantity) {
                            Text("Solo cantidades enteras permitidas")
                        }
                    }
                )

                if (item.product.wholesalePriceUsd > 0.0) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Tarifa Aplicada",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
colors = FilterChipDefaults.filterChipColors(
                                    containerColor = MaterialTheme.campoFondo,
                                    labelColor = MaterialTheme.colorScheme.onSurface,
                                    iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                                                selected = !selectedWholesale,
                                onClick = {
                                    selectedWholesale = false
                                    priceStr = String.format("%.2f", item.product.priceUsd).replace(",", ".")
                                },
                                label = {
                                    Text(
                                        "Normal (\$${String.format("%.2f", item.product.priceUsd)})",
                                        fontSize = 12.sp
                                    )
                                },
                                modifier = Modifier.testTag("pos_normal_price_chip")
                            )
                            FilterChip(
colors = FilterChipDefaults.filterChipColors(
                                    containerColor = MaterialTheme.campoFondo,
                                    labelColor = MaterialTheme.colorScheme.onSurface,
                                    iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                                                selected = selectedWholesale,
                                onClick = {
                                    selectedWholesale = true
                                    priceStr = String.format("%.2f", item.product.wholesalePriceUsd).replace(",", ".")
                                },
                                label = {
                                    Text(
                                        "Mayor (\$${String.format("%.2f", item.product.wholesalePriceUsd)})",
                                        fontSize = 12.sp
                                    )
                                },
                                modifier = Modifier.testTag("pos_wholesale_price_chip")
                            )
                        }
                    }
                }
                
                if (item.product.isPriceModifiable) {
                    OutlinedTextField(
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.campoFondo,
                            unfocusedContainerColor = MaterialTheme.campoFondo
                        ),
                                                value = priceStr,
                        onValueChange = {
                            priceStr = it
                            val parsed = it.replace(",", ".").toDoubleOrNull()
                            selectedWholesale = parsed != null &&
                                item.product.wholesalePriceUsd > 0.0 &&
                                abs(parsed - item.product.wholesalePriceUsd) < 0.001
                        },
                        label = { Text("Precio Unitario ($)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                        supportingText = { Text("Precio original: \$${String.format("%.2f", item.product.priceUsd)}") }
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val q = quantityStr.replace(",", ".").toDoubleOrNull() ?: item.quantity
                val p = when {
                    item.product.isPriceModifiable -> priceStr.replace(",", ".").toDoubleOrNull()
                    item.product.wholesalePriceUsd > 0.0 -> if (selectedWholesale) item.product.wholesalePriceUsd else null
                    else -> null
                }
                
                val finalQ = if (item.product.allowDecimalQuantity) q else q.toInt().toDouble()
                if (finalQ <= 0.0) {
                    onDelete()
                } else {
                    onConfirm(finalQ, p)
                }
            }) {
                Text("Confirmar")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    onDelete()
                    onDismiss()
                }) {
                    Text("Eliminar", color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancelar")
                }
            }
        }
    )
}

@Composable
fun CategoryFilterChipsRow(
    categories: List<String>,
    selectedCategory: String,
    onCategorySelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyRow(
        modifier = modifier.testTag("pos_category_filter_row"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 2.dp)
    ) {
        items(categories) { category ->
            val isSelected = selectedCategory == category
            val tagSlug = category.lowercase(java.util.Locale.ROOT).replace(" ", "_")
            FilterChip(
colors = FilterChipDefaults.filterChipColors(
                    containerColor = MaterialTheme.campoFondo,
                    labelColor = MaterialTheme.colorScheme.onSurface,
                    iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                                selected = isSelected,
                onClick = { onCategorySelected(category) },
                label = {
                    Text(
                        text = category,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                },
                leadingIcon = if (isSelected) {
                    {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else null,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .testTag("pos_category_filter_chip_$tagSlug")
            )
        }
    }
}

private const val MAX_POS_SEARCH_RESULTS = 20

@Composable
fun PosCategoryMenuButton(
    selected: String,
    categories: List<String>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val isFiltered = selected != "Todas"
    Box(modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (isFiltered) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                1.dp,
                if (isFiltered) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
            ),
            modifier = Modifier
                .height(44.dp)
                .clickable { expanded = true }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxHeight()
                    .wrapContentWidth()
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.FilterList,
                    contentDescription = "Categorías",
                    tint = if (isFiltered) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (isFiltered) selected else "Categorías",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isFiltered) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 118.dp)
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 320.dp)
        ) {
            DropdownMenuItem(
                text = { Text("Todas las categorías", fontWeight = if (!isFiltered) FontWeight.Bold else FontWeight.Normal) },
                onClick = {
                    onSelect("Todas")
                    expanded = false
                }
            )
            categories.forEach { cat ->
                DropdownMenuItem(
                    text = { Text(cat, fontWeight = if (selected == cat) FontWeight.Bold else FontWeight.Normal) },
                    onClick = {
                        onSelect(cat)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
fun CompactPosSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    onSearch: () -> Unit = {}
) {
    Surface(
        modifier = modifier.height(44.dp),
        shape = RoundedCornerShape(10.dp),
        // Fondo propio y opaco: la barra de busqueda no puede depender del fondo de la pantalla.
        color = MaterialTheme.campoFondo,
        border = BorderStroke(1.dp, MaterialTheme.campoBorde)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = "Buscar",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (value.isNotEmpty()) {
                IconButton(
                    onClick = { onValueChange("") },
                    modifier = Modifier
                        .size(32.dp)
                        .minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Filled.Clear,
                        contentDescription = "Limpiar",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            IconButton(
                onClick = onSearch,
                modifier = Modifier
                    .size(32.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("pos_search_action_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = "Buscar",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun BcvRateAndLicenseBar(
    bcvRate: Double,
    heldSalesCount: Int = 0,
    isSidebarVisible: Boolean = false,
    onToggleMenu: (() -> Unit)? = null,
    onNavigateHome: (() -> Unit)? = null,
    onHeldSalesClick: () -> Unit = {},
    onEditRateClick: () -> Unit,
    onRefreshRateClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (onToggleMenu != null) {
                IconButton(
                    onClick = onToggleMenu,
                    modifier = Modifier
                        .size(36.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("pos_landscape_menu_button")
                ) {
                    Icon(
                        if (isSidebarVisible) Icons.Filled.MenuOpen else Icons.Filled.Menu,
                        contentDescription = "Alternar menú principal",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (onNavigateHome != null) {
                IconButton(
                    onClick = onNavigateHome,
                    modifier = Modifier
                        .size(36.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("pos_landscape_home_button")
                ) {
                    Icon(
                        Icons.Filled.Home,
                        contentDescription = "Ir a módulos principales",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .clickable { onEditRateClick() }
                    .padding(horizontal = 4.dp, vertical = 4.dp)
            ) {
                Icon(
                    Icons.Filled.CurrencyExchange,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    "Tasa BCV: Bs. ${String.format("%.2f", bcvRate)}",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    Icons.Filled.Edit,
                    contentDescription = "Editar tasa",
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                    modifier = Modifier.size(13.dp)
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (heldSalesCount > 0) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.clickable { onHeldSalesClick() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Filled.PauseCircle,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "En Espera ($heldSalesCount)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            IconButton(
                onClick = onRefreshRateClick,
                modifier = Modifier
                    .size(36.dp)
                    .minimumInteractiveComponentSize()
            ) {
                Icon(
                    Icons.Filled.Refresh,
                    contentDescription = "Actualizar Tasa",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerSelectorCard(
    customerDoc: String,
    customerName: String,
    onCustomerSelected: (String, String) -> Unit,
    filteredCustomers: List<Customer>,
    isCustomerDropdownExpanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onAddNewCustomer: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
) {
    val hasSelectedCustomer = customerName.isNotBlank() || customerDoc.isNotBlank()

    if (hasSelectedCustomer) {
        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Filled.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (customerDoc == "V-00000000") {
                            "Cliente: Consumidor Final"
                        } else if (customerDoc.isNotBlank() && customerName.isNotBlank()) {
                            "Cliente: $customerName ($customerDoc)"
                        } else {
                            "Cliente: ${customerName.ifBlank { customerDoc }}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = {
                        onExpandedChange(false)
                        onCustomerSelected("", "")
                    },
                    modifier = Modifier
                        .size(36.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("pos_clear_customer_button")
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Quitar cliente",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    } else {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ExposedDropdownMenuBox(
                expanded = isCustomerDropdownExpanded,
                onExpandedChange = onExpandedChange,
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        .fillMaxWidth()
                        .height(44.dp)
                        .testTag("pos_customer_selector_field")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Filled.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Seleccionar cliente...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = isCustomerDropdownExpanded)
                    }
                }
                ExposedDropdownMenu(
                    expanded = isCustomerDropdownExpanded,
                    onDismissRequest = { onExpandedChange(false) }
                ) {
                    DropdownMenuItem(
                        text = { Text("Consumidor Final (V-00000000)", fontWeight = FontWeight.SemiBold) },
                        onClick = {
                            onCustomerSelected("Consumidor Final", "V-00000000")
                            onExpandedChange(false)
                        }
                    )
                    HorizontalDivider()
                    filteredCustomers.forEach { customer ->
                        DropdownMenuItem(
                            text = { Text("${customer.documentId} - ${customer.name}") },
                            onClick = {
                                onCustomerSelected(customer.name, customer.documentId)
                                onExpandedChange(false)
                            }
                        )
                    }
                }
            }

            FilledTonalIconButton(
                onClick = onAddNewCustomer,
                modifier = Modifier
                    .size(44.dp)
                    .minimumInteractiveComponentSize()
                    .testTag("pos_add_customer_button"),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(
                    Icons.Filled.PersonAdd,
                    contentDescription = "Añadir cliente",
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
fun ProductQuickGridItem(
    product: Product,
    bcvRate: Double,
    onAddToCart: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onAddToCart() },
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = if (product.isTaxExempt) Color(0xFF10B981).copy(alpha = 0.15f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                ) {
                    Text(
                        text = if (product.isTaxExempt) "Exento" else "IVA 16%",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (product.isTaxExempt) Color(0xFF047857) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
                if (product.isRecipe) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = Color(0xFFF59E0B).copy(alpha = 0.15f)
                    ) {
                        Text(
                            text = "Receta",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFD97706),
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                } else {
                    Text(
                        text = "Stock: ${product.stock}",
                        fontSize = 10.sp,
                        color = if (product.stock <= 3) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = product.name,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                minLines = 2
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "\$${String.format("%.2f", product.priceUsd)}",
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 14.sp
                    )
                    Text(
                        text = "Bs. ${String.format("%.2f", product.priceUsd * bcvRate)}",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (product.wholesalePriceUsd > 0.0) {
                        Text(
                            text = "Mayor: \$${String.format("%.2f", product.wholesalePriceUsd)}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF2563EB)
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(26.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Add, contentDescription = "Añadir", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun CartItemRow(
    item: CartItem,
    bcvRate: Double,
    viewModel: PosViewModel,
    onEditClick: () -> Unit = {},
    isRequirePinRemoval: Boolean = false,
    onRequirePin: (() -> Unit) -> Unit = {}
) {
    val ofrecerGarantia by viewModel.ofrecerGarantia.collectAsStateWithLifecycle()

    Card(
        modifier = Modifier.fillMaxWidth().clickable { onEditClick() },
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))
    ) {
        Row(
            modifier = Modifier
                .padding(10.dp)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        item.product.name,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (item.product.isTaxExempt) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = Color(0xFF10B981).copy(alpha = 0.15f)
                        ) {
                            Text(
                                "Exento",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF047857),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                    if (item.product.wholesalePriceUsd > 0.0 && abs(item.effectivePrice - item.product.wholesalePriceUsd) < 0.001) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = Color(0xFF2563EB).copy(alpha = 0.14f)
                        ) {
                            Text(
                                "Al Mayor",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF1D4ED8),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                    if (item.product.isRecipe) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                "Receta",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Text(
                    "${item.quantity} x \$${String.format("%.2f", item.effectivePrice)} (Bs. ${String.format("%.2f", item.effectivePrice * bcvRate)})",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                // Botón Menos
                Surface(
                    onClick = {
                        if (item.quantity > 1.0) {
                            viewModel.updateCartItem(item, item.quantity - 1.0, item.customPrice)
                        } else {
                            val action = { viewModel.removeFromCart(item.product) }
                            if (isRequirePinRemoval) {
                                onRequirePin(action)
                            } else {
                                action()
                            }
                        }
                    },
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.Remove, 
                            contentDescription = "Disminuir", 
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Cantidad
                Box(
                    modifier = Modifier
                        .height(34.dp)
                        .padding(horizontal = 2.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        .clickable { onEditClick() }
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (item.product.allowDecimalQuantity) String.format("%.3f", item.quantity) else "${item.quantity.toInt()}",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Botón Más
                Surface(
                    onClick = { viewModel.updateCartItem(item, item.quantity + 1.0, item.customPrice) },
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.Add, 
                            contentDescription = "Aumentar", 
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                // Botón Eliminar
                IconButton(
                    onClick = {
                        val action = { viewModel.removeCartItemCompletely(item) }
                        if (isRequirePinRemoval) {
                            onRequirePin(action)
                        } else {
                            action()
                        }
                    },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        Icons.Filled.Delete, 
                        contentDescription = "Eliminar", 
                        tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f), 
                        modifier = Modifier.size(18.dp)
                    )
                }

                Text(
                    "$${String.format("%.2f", item.quantity * item.effectivePrice)}",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 2.dp)
                )
            }
        }

        if (ofrecerGarantia) {
            GarantiaRenglon(item = item, viewModel = viewModel)
        }
    }
}

/**
 * Garantia del renglon dentro del carrito. Va pegada al producto, no en un cuadro aparte, para
 * que el carrito siga a la vista mientras se cobra. Apagada por defecto: se prende renglon por
 * renglon.
 */
@Composable
private fun GarantiaRenglon(item: CartItem, viewModel: PosViewModel) {
    GarantiaRenglonContenido(item = item, onCambiar = { valor, unidad ->
        viewModel.setGarantiaCarrito(item, valor, unidad)
    })
}

/**
 * El control en si, sin el ViewModel, para poder dibujarlo en una prueba y revisarlo en pixeles.
 */
@Composable
internal fun GarantiaRenglonContenido(item: CartItem, onCambiar: (Int, String) -> Unit) {
    var pidiendoDuracion by remember { mutableStateOf(false) }
    var valorManual by remember { mutableStateOf("") }
    var unidadManual by remember { mutableStateOf(Garantia.UNIDAD_DIAS) }

    val vencimiento = remember(item.garantiaValor, item.garantiaUnidad) {
        Garantia.fechaVencimiento(
            Garantia.vencimientoDesde(System.currentTimeMillis(), item.garantiaValor, item.garantiaUnidad)
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.clickable {
                if (item.tieneGarantia) {
                    onCambiar(0, "")
                } else {
                    val primero = Garantia.ATAJOS.first()
                    onCambiar(primero.first, primero.second)
                }
            }
        ) {
            Checkbox(
                checked = item.tieneGarantia,
                onCheckedChange = { marcado ->
                    if (marcado) {
                        val primero = Garantia.ATAJOS.first()
                        onCambiar(primero.first, primero.second)
                    } else {
                        onCambiar(0, "")
                    }
                },
                modifier = Modifier.size(22.dp)
            )
            Text(
                "Garantía",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (item.tieneGarantia) FontWeight.Bold else FontWeight.Normal,
                color = if (item.tieneGarantia) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (item.tieneGarantia) {
                Text(
                    "${Garantia.textoDuracion(item.garantiaValor, item.garantiaUnidad)} · hasta $vencimiento",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (item.tieneGarantia) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(Garantia.ATAJOS) { atajo ->
                    val (valor, unidad) = atajo
                    FilterChip(
colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.campoFondo,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                                                selected = item.garantiaValor == valor && item.garantiaUnidad == unidad,
                        onClick = { onCambiar(valor, unidad) },
                        label = { Text(Garantia.textoDuracion(valor, unidad), style = MaterialTheme.typography.labelSmall) }
                    )
                }
                item {
                    FilterChip(
colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.campoFondo,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                                                selected = false,
                        onClick = {
                            valorManual = item.garantiaValor.toString()
                            unidadManual = item.garantiaUnidad.ifBlank { Garantia.UNIDAD_DIAS }
                            pidiendoDuracion = true
                        },
                        label = { Text("Otra…", style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }
        }
    }

    if (pidiendoDuracion) {
        val valor = valorManual.toIntOrNull()?.coerceIn(1, 3650)
        KeyboardAwareAlertDialog(
            onDismissRequest = { pidiendoDuracion = false },
            title = { Text("Duración de la garantía") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "${item.product.name} · ${Garantia.textoDuracion(item.garantiaValor, item.garantiaUnidad).ifBlank { "sin garantía" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.campoFondo,
                            unfocusedContainerColor = MaterialTheme.campoFondo
                        ),
                                                value = valorManual,
                        onValueChange = { valorManual = it.filter { c -> c.isDigit() }.take(4) },
                        label = { Text("Cantidad") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.campoFondo,
                                labelColor = MaterialTheme.colorScheme.onSurface,
                                iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                                                        selected = unidadManual == Garantia.UNIDAD_DIAS,
                            onClick = { unidadManual = Garantia.UNIDAD_DIAS },
                            label = { Text("Días") }
                        )
                        FilterChip(
colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.campoFondo,
                                labelColor = MaterialTheme.colorScheme.onSurface,
                                iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                                                        selected = unidadManual == Garantia.UNIDAD_MESES,
                            onClick = { unidadManual = Garantia.UNIDAD_MESES },
                            label = { Text("Meses") }
                        )
                    }
                    if (valor != null) {
                        Text(
                            "Vence el ${Garantia.fechaVencimiento(Garantia.vencimientoDesde(System.currentTimeMillis(), valor, unidadManual))}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = valor != null,
                    onClick = {
                        if (valor != null) onCambiar(valor, unidadManual)
                        pidiendoDuracion = false
                    }
                ) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { pidiendoDuracion = false }) { Text("Cancelar") }
            }
        )
    }
}

@Composable
fun TotalsAndCheckoutSection(
    cart: List<CartItem>,
    bcvRate: Double,
    canProcessInvoices: Boolean,
    onLimitReached: () -> Unit,
    onCheckoutClick: () -> Unit,
    onHoldCartClick: () -> Unit = {},
    onDeliveryNoteClick: () -> Unit = {}
) {
    val taxableItems = cart.filter { !it.product.isTaxExempt }
    val exemptItems = cart.filter { it.product.isTaxExempt }

    val taxableTotalUsd = taxableItems.sumOf { it.effectivePrice * it.quantity }
    val baseTaxableUsd = taxableTotalUsd / 1.16
    val ivaUsd = taxableTotalUsd - baseTaxableUsd
    val baseExemptUsd = exemptItems.sumOf { it.effectivePrice * it.quantity }

    val totalUsd = taxableTotalUsd + baseExemptUsd
    val totalBs = totalUsd * bcvRate

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                "Base: \$${String.format("%.2f", baseTaxableUsd)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (baseExemptUsd > 0.001) {
                Text(
                    "Exento: \$${String.format("%.2f", baseExemptUsd)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF047857),
                    fontWeight = FontWeight.Medium
                )
            }
            Text(
                "IVA: \$${String.format("%.2f", ivaUsd)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Medium
            )
            Text(
                "Tasa: Bs. ${String.format("%.2f", bcvRate)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp),
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Total a Facturar:",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium
            )
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "\$${String.format("%.2f", totalUsd)} USD",
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    "• Bs. ${String.format("%.2f", totalBs)}",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Button(
            onClick = {
                if (!canProcessInvoices) {
                    onLimitReached()
                } else {
                    onCheckoutClick()
                }
            },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .height(46.dp)
        ) {
            Icon(Icons.Filled.Payment, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Cobrar / Facturar", fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = MaterialTheme.campoFondo
                ),
                                onClick = onHoldCartClick,
                enabled = cart.isNotEmpty(),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f).height(38.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Icon(Icons.Filled.PauseCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("En Espera", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }

            OutlinedButton(
                onClick = onDeliveryNoteClick,
                enabled = cart.isNotEmpty(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF0284C7)),
                border = BorderStroke(1.dp, Color(0xFF0284C7).copy(alpha = if (cart.isNotEmpty()) 0.6f else 0.2f)),
                modifier = Modifier.weight(1f).height(38.dp),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
            ) {
                Icon(Icons.Filled.LocalShipping, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Nota Entrega", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun AdminPinVerificationDialog(
    onDismiss: () -> Unit,
    onPinVerified: () -> Unit,
    viewModel: PosViewModel
) {
    var pin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf("") }
    var isChecking by remember { mutableStateOf(false) }
    var isPinVisible by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    KeyboardAwareAlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                Icons.Filled.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                "Autorización Requerida",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Se requiere el PIN de un Administrador o Supervisor para retirar productos de la cuenta antes de cobrar.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = pin,
                    onValueChange = {
                        pin = it
                        errorMessage = ""
                    },
                    label = { Text("PIN de Supervisor o Administrador") },
                    placeholder = { Text("••••") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = if (isPinVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { isPinVisible = !isPinVisible }) {
                            Icon(
                                if (isPinVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (isPinVisible) "Ocultar PIN" else "Mostrar PIN"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("admin_supervisor_pin_input"),
                    shape = RoundedCornerShape(12.dp)
                )

                if (errorMessage.isNotEmpty()) {
                    Text(
                        errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (pin.isBlank()) {
                        errorMessage = "Ingresa el PIN de seguridad"
                        return@Button
                    }
                    isChecking = true
                    coroutineScope.launch {
                        val isValid = viewModel.verifyAdminOrSupervisorPin(pin)
                        isChecking = false
                        if (isValid) {
                            onPinVerified()
                        } else {
                            errorMessage = "PIN incorrecto o sin privilegios de supervisor/administrador"
                        }
                    }
                },
                enabled = !isChecking,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("admin_pin_confirm_button")
            ) {
                Text(if (isChecking) "Verificando..." else "Autorizar")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Cancelar")
            }
        }
    )
}
