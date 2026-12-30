package com.example.ui.customers

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.campoFondo
import com.example.data.local.Customer
import com.example.ui.PosViewModel
import com.example.ui.components.KeyboardAwareAlertDialog
import com.example.ui.components.ResponsiveActionRow
import com.example.ui.components.bringIntoViewOnFocus

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CustomersScreen(viewModel: PosViewModel) {
    val customers by viewModel.allCustomers.collectAsStateWithLifecycle()
    var showAddDialog by remember { mutableStateOf(false) }
    var editingCustomer by remember { mutableStateOf<Customer?>(null) }
    var deletingCustomer by remember { mutableStateOf<Customer?>(null) }
    var selectedFilterType by remember { mutableStateOf("TODOS") }
    var busqueda by remember { mutableStateOf("") }

    // Busqueda sin acentos ni mayusculas: "maria" encuentra a "María" y "jose" a "José".
    fun normalizar(texto: String): String = java.text.Normalizer
        .normalize(texto, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .lowercase()
        .trim()

    val filteredCustomers = remember(customers, selectedFilterType, busqueda) {
        val porTipo = when (selectedFilterType) {
            "TODOS" -> customers
            "V" -> customers.filter {
                it.clientType == "PERSONA_NATURAL" && it.documentId.trim().uppercase().startsWith("V")
            }
            "E" -> customers.filter {
                it.clientType == "PERSONA_NATURAL" && it.documentId.trim().uppercase().startsWith("E")
            }
            "J" -> customers.filter { it.clientType == "PERSONA_JURIDICA" }
            "G" -> customers.filter { it.clientType == "GOBIERNO" }
            else -> customers
        }
        val texto = normalizar(busqueda)
        if (texto.isBlank()) {
            porTipo
        } else {
            porTipo.filter { cliente ->
                normalizar(cliente.name).contains(texto) ||
                    normalizar(cliente.documentId).contains(texto) ||
                    normalizar(cliente.phone).contains(texto)
            }
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showAddDialog = true },
                icon = { Icon(Icons.Filled.PersonAdd, contentDescription = null) },
                text = { Text("Nuevo Cliente SENIAT", fontWeight = FontWeight.Bold) },
                containerColor = MaterialTheme.colorScheme.primary
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            // Header - Compact Layout
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Directorio de Clientes SENIAT",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                    ) {
                        Text(
                            "${customers.size}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // Busqueda + selector de tipo, en una sola fila
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                    value = busqueda,
                    onValueChange = { busqueda = it },
                    placeholder = { Text("Buscar por nombre, cédula o RIF, teléfono…", fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (busqueda.isNotEmpty()) {
                            IconButton(onClick = { busqueda = "" }) {
                                Icon(Icons.Filled.Clear, contentDescription = "Limpiar búsqueda")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                )

                var menuTipo by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.campoFondo
                        ),
                                                onClick = { menuTipo = true },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 52.dp)
                    ) {
                        Text(if (selectedFilterType == "TODOS") "Todos" else selectedFilterType, fontWeight = FontWeight.Bold)
                        Icon(Icons.Filled.ArrowDropDown, contentDescription = "Tipo de cliente", modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(
                        expanded = menuTipo,
                        onDismissRequest = { menuTipo = false },
                        containerColor = MaterialTheme.campoFondo
                    ) {
                        listOf(
                            "TODOS" to "Todos",
                            "V" to "V — Natural",
                            "E" to "E — Extranjero",
                            "J" to "J — Jurídico",
                            "G" to "G — Gobierno"
                        ).forEach { (valor, etiqueta) ->
                            DropdownMenuItem(
                                text = { Text(etiqueta) },
                                onClick = {
                                    selectedFilterType = valor
                                    menuTipo = false
                                }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (filteredCustomers.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            Icons.Filled.People,
                            contentDescription = null,
                            modifier = Modifier.size(56.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        )
                        Text(
                            "No hay clientes registrados en esta categoría.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(onClick = { showAddDialog = true }) {
                            Text("+ Crear Cliente")
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 320.dp),
                    modifier = Modifier.weight(1f),
                    // Espacio suficiente para que la ultima tarjeta se pueda scrollear por
                    // encima del boton flotante y no le tape Editar / Eliminar.
                    contentPadding = PaddingValues(bottom = 130.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredCustomers, key = { it.id }) { customer ->
                        CustomerCardItem(
                            customer = customer,
                            onEdit = { editingCustomer = customer },
                            onDelete = { deletingCustomer = customer }
                        )
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddCustomerDialog(
            viewModel = viewModel,
            onDismiss = { showAddDialog = false }
        )
    }

    editingCustomer?.let { customer ->
        EditCustomerDialog(
            customer = customer,
            onDismiss = { editingCustomer = null },
            onSave = { updated ->
                viewModel.updateCustomer(updated)
                editingCustomer = null
            }
        )
    }

    deletingCustomer?.let { customer ->
        KeyboardAwareAlertDialog(
            onDismissRequest = { deletingCustomer = null },
            icon = { Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("¿Eliminar cliente?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Se borra a ${customer.name} del directorio. Las ventas, facturas y saldos ya registrados se conservan con su nombre y cédula."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteCustomer(customer)
                        deletingCustomer = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Sí, eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { deletingCustomer = null }) { Text("Cancelar") }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditCustomerDialog(
    customer: Customer,
    onDismiss: () -> Unit,
    onSave: (Customer) -> Unit
) {
    var name by remember { mutableStateOf(customer.name) }
    var documentId by remember { mutableStateOf(customer.documentId) }
    var phone by remember { mutableStateOf(customer.phone) }
    var email by remember { mutableStateOf(customer.email) }
    var address by remember { mutableStateOf(customer.address) }
    var isWithholdingAgent by remember { mutableStateOf(customer.isWithholdingAgent) }
    var ivaPerc by remember { mutableStateOf(customer.ivaRetentionPercentage.toString()) }
    var islrPerc by remember { mutableStateOf(customer.islrRetentionPercentage.toString()) }

    KeyboardAwareAlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Editar cliente", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre o razón social") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus()
                )
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = documentId,
                    onValueChange = { documentId = it },
                    label = { Text("Cédula / RIF") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus()
                )
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Teléfono") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus()
                )
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = email,
                    onValueChange = { email = it },
                    label = { Text("Correo (factura digital)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus()
                )
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = address,
                    onValueChange = { address = it },
                    label = { Text("Dirección") },
                    modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = isWithholdingAgent,
                        onCheckedChange = { isWithholdingAgent = it }
                    )
                    Text(
                        "Agente de retención SENIAT",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }
                if (isWithholdingAgent) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.campoFondo,
                                unfocusedContainerColor = MaterialTheme.campoFondo
                            ),
                                                        value = ivaPerc,
                            onValueChange = { ivaPerc = it },
                            label = { Text("Retención IVA %") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f).bringIntoViewOnFocus()
                        )
                        OutlinedTextField(
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.campoFondo,
                                unfocusedContainerColor = MaterialTheme.campoFondo
                            ),
                                                        value = islrPerc,
                            onValueChange = { islrPerc = it },
                            label = { Text("Retención ISLR %") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f).bringIntoViewOnFocus()
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        customer.copy(
                            name = name.trim().ifBlank { customer.name },
                            documentId = documentId.trim(),
                            phone = phone.trim(),
                            email = email.trim(),
                            address = address.trim(),
                            isWithholdingAgent = isWithholdingAgent,
                            ivaRetentionPercentage = ivaPerc.replace(",", ".").toDoubleOrNull()
                                ?: customer.ivaRetentionPercentage,
                            islrRetentionPercentage = islrPerc.replace(",", ".").toDoubleOrNull()
                                ?: customer.islrRetentionPercentage
                        )
                    )
                }
            ) { Text("Guardar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
fun CustomerCardItem(
    customer: Customer,
    onEdit: () -> Unit = {},
    onDelete: () -> Unit = {}
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ResponsiveActionRow(
                breakpoint = 300.dp,
                stackedActionAlignment = Alignment.Start,
                content = {
                    Text(
                        customer.name,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium
                    )
                },
                action = {
                    // SENIAT Type Badge
                    val (badgeBg, badgeText, label) = when (customer.clientType) {
                        "PERSONA_JURIDICA" -> Triple(Color(0xFFDBEAFE), Color(0xFF1E40AF), "JURÍDICA (J)")
                        "GOBIERNO" -> Triple(Color(0xFFFEF3C7), Color(0xFF92400E), "GOBIERNO (G)")
                        else -> Triple(Color(0xFFF3F4F6), Color(0xFF374151), "NATURAL (V/E)")
                    }

                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = badgeBg
                    ) {
                        Text(
                            label,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = badgeText,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            )

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.Badge, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                Text("CI / RIF: ${customer.documentId}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }

            if (customer.phone.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.Phone, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    Text("Telf: ${customer.phone}", style = MaterialTheme.typography.bodySmall)
                }
            }

            if (customer.email.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.Email, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Text("Correo: ${customer.email}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (customer.address.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                    Text("Dir: ${customer.address}", style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onEdit) {
                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Editar", fontSize = 12.sp)
                }
                TextButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Eliminar", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                }
            }

            if (customer.isWithholdingAgent) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0xFFDCFCE7),
                    border = BorderStroke(1.dp, Color(0xFF86EFAC))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Filled.Verified, contentDescription = null, tint = Color(0xFF166534), modifier = Modifier.size(14.dp))
                        Text(
                            "Agente de Retención SENIAT (IVA ${customer.ivaRetentionPercentage.toInt()}% • ISLR ${customer.islrRetentionPercentage.toInt()}%)",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF166534)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddCustomerDialog(
    viewModel: PosViewModel,
    onDismiss: () -> Unit,
    onCustomerAdded: ((Customer) -> Unit)? = null
) {
    val context = LocalContext.current

    var name by remember { mutableStateOf("") }
    var documentPrefix by remember { mutableStateOf("V-") }
    var documentNumber by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    val imprentaFallbackEmail by viewModel.imprentaFallbackEmail.collectAsStateWithLifecycle()

    // SENIAT Classification
    var clientType by remember { mutableStateOf("PERSONA_NATURAL") } // PERSONA_NATURAL, PERSONA_JURIDICA, GOBIERNO
    var isWithholdingAgent by remember { mutableStateOf(false) }
    var ivaRetentionPercentage by remember { mutableStateOf("75") } // 75 o 100
    var islrRetentionPercentage by remember { mutableStateOf("2.0") } // 0, 1, 2, 3, 5

    // Auto-adjust prefix when client type changes
    LaunchedEffect(clientType) {
        documentPrefix = when (clientType) {
            "PERSONA_JURIDICA" -> "J-"
            "GOBIERNO" -> "G-"
            else -> "V-"
        }
        if (clientType == "GOBIERNO") {
            isWithholdingAgent = true
        }
    }

    KeyboardAwareAlertDialog(
        onDismissRequest = onDismiss,
        title = {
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
                    Text("Registrar Cliente SENIAT", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Cerrar")
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Client Type SENIAT Selector
                Text("Tipo de Contribuyente / Cliente SENIAT:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.campoFondo,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                                                selected = clientType == "PERSONA_NATURAL",
                        onClick = { clientType = "PERSONA_NATURAL" },
                        label = { Text("Natural (V/E)", fontSize = 11.sp) }
                    )
                    FilterChip(
colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.campoFondo,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                                                selected = clientType == "PERSONA_JURIDICA",
                        onClick = { clientType = "PERSONA_JURIDICA" },
                        label = { Text("Jurídica (J)", fontSize = 11.sp) }
                    )
                    FilterChip(
colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.campoFondo,
                            labelColor = MaterialTheme.colorScheme.onSurface,
                            iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                                                selected = clientType == "GOBIERNO",
                        onClick = { clientType = "GOBIERNO" },
                        label = { Text("Gobierno (G)", fontSize = 11.sp) }
                    )
                }

                // Customer Name
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre Completo o Razón Social *") },
                    placeholder = { Text("Ej: Comercializadora Los Andes C.A.") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus()
                )

                // Document ID (RIF / Cédula) with Prefix Dropdown
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val prefixes = listOf("V-", "J-", "G-", "E-", "P-")
                    var expandedPrefix by remember { mutableStateOf(false) }

                    Box(modifier = Modifier.width(84.dp)) {
                        OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.campoFondo
                            ),
                                                        onClick = { expandedPrefix = true },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Text(documentPrefix, fontWeight = FontWeight.Bold)
                            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                        }
                        DropdownMenu(
                            expanded = expandedPrefix,
                            onDismissRequest = { expandedPrefix = false }
                        ) {
                            prefixes.forEach { p ->
                                DropdownMenuItem(
                                    text = { Text(p, fontWeight = FontWeight.Bold) },
                                    onClick = {
                                        documentPrefix = p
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
                                                value = documentNumber,
                        onValueChange = { documentNumber = it.filter { char -> char.isDigit() } },
                        label = { Text("Número Cédula / RIF *") },
                        placeholder = { Text("12345678") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f).bringIntoViewOnFocus()
                    )
                }

                // Email field for Digital Printing Invoices with N/A Button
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
                            // El boton N/A usa el correo de respaldo del negocio (Ajustes), no el de la cuenta.
                            val defaultEmail = imprentaFallbackEmail.ifBlank { viewModel.getEffectiveAccountEmail() }
                            email = defaultEmail
                            Toast.makeText(context, "Correo de respaldo asignado: $defaultEmail", Toast.LENGTH_SHORT).show()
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

                // Phone & Address
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = phone,
                    onValueChange = { phone = it },
                    label = { Text("Teléfono de Contacto") },
                    placeholder = { Text("Ej: 0414-1234567") },
                    singleLine = true,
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
                    label = { Text("Dirección Fiscal SENIAT") },
                    placeholder = { Text("Ej: Av. Principal, Edif. Centro, Local 1") },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus()
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                // Withholding Agent Settings (Sujetos Pasivos Especiales SENIAT)
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ResponsiveActionRow(
                            breakpoint = 280.dp,
                            content = {
                                Column {
                                    Text("¿Es Agente de Retención SENIAT?", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                    Text("Sujeto Pasivo Especial o Ente Público autorizado a retener IVA/ISLR", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            },
                            action = {
                                Switch(
                                    checked = isWithholdingAgent,
                                    onCheckedChange = { isWithholdingAgent = it }
                                )
                            }
                        )

                        if (isWithholdingAgent) {
                            Text("Porcentaje Retención de IVA:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                FilterChip(
colors = FilterChipDefaults.filterChipColors(
                                        containerColor = MaterialTheme.campoFondo,
                                        labelColor = MaterialTheme.colorScheme.onSurface,
                                        iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                                                        selected = ivaRetentionPercentage == "75",
                                    onClick = { ivaRetentionPercentage = "75" },
                                    label = { Text("75% IVA (Estándar)") }
                                )
                                FilterChip(
colors = FilterChipDefaults.filterChipColors(
                                        containerColor = MaterialTheme.campoFondo,
                                        labelColor = MaterialTheme.colorScheme.onSurface,
                                        iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                                                        selected = ivaRetentionPercentage == "100",
                                    onClick = { ivaRetentionPercentage = "100" },
                                    label = { Text("100% IVA (Especial/Gob)") }
                                )
                            }

                            Text("Porcentaje Retención de ISLR:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                listOf("0.0", "1.0", "2.0", "3.0", "5.0").forEach { perc ->
                                    FilterChip(
colors = FilterChipDefaults.filterChipColors(
                                            containerColor = MaterialTheme.campoFondo,
                                            labelColor = MaterialTheme.colorScheme.onSurface,
                                            iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                        ),
                                                                                selected = islrRetentionPercentage == perc,
                                        onClick = { islrRetentionPercentage = perc },
                                        label = { Text("${perc.replace(".0", "")}% ISLR", fontSize = 11.sp) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isBlank() || documentNumber.isBlank()) {
                        Toast.makeText(context, "Por favor completa el nombre y cédula/RIF", Toast.LENGTH_SHORT).show()
                        return@Button
                    }

                    val fullDocument = "$documentPrefix${documentNumber.trim()}"
                    val ivaPerc = ivaRetentionPercentage.toDoubleOrNull() ?: 75.0
                    val islrPerc = islrRetentionPercentage.toDoubleOrNull() ?: 2.0

                    viewModel.addCustomer(
                        name = name.trim(),
                        documentId = fullDocument,
                        address = address.trim(),
                        phone = phone.trim(),
                        email = email.trim(),
                        clientType = clientType,
                        isWithholdingAgent = isWithholdingAgent,
                        ivaRetentionPercentage = ivaPerc,
                        islrRetentionPercentage = islrPerc
                    )

                    Toast.makeText(context, "Cliente SENIAT registrado correctamente", Toast.LENGTH_SHORT).show()
                    onDismiss()
                },
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("Guardar Cliente SENIAT", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}
