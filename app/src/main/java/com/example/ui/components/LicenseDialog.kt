package com.example.ui.components

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.campoFondo
import com.example.assistant.AssistantLevel
import com.example.ui.PosViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LicenseDialog(
    viewModel: PosViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isLicensed by viewModel.isLicensed.collectAsStateWithLifecycle()
    val licenseKey by viewModel.licenseKey.collectAsStateWithLifecycle()
    val isUnlimitedInventory by viewModel.isUnlimitedInventory.collectAsStateWithLifecycle()
    val customProductLimit by viewModel.customProductLimit.collectAsStateWithLifecycle()
    val isUnlimitedDailyInvoices by viewModel.isUnlimitedDailyInvoices.collectAsStateWithLifecycle()
    val customDailyInvoiceLimit by viewModel.customDailyInvoiceLimit.collectAsStateWithLifecycle()
    val isFullTimeLicense by viewModel.isFullTimeLicense.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val allProducts by viewModel.allProducts.collectAsStateWithLifecycle()

    val isGoogleSignedIn by viewModel.isGoogleSignedIn.collectAsStateWithLifecycle()
    val googleAccount by viewModel.googleAccount.collectAsStateWithLifecycle()
    val googleAuthUserEmail by viewModel.googleAuthUserEmail.collectAsStateWithLifecycle()
    val licenseGoogleAccount by viewModel.licenseGoogleAccount.collectAsStateWithLifecycle()
    val licenseActivatedAt by viewModel.licenseActivatedAt.collectAsStateWithLifecycle()
    val licenseExpiryTimestamp by viewModel.licenseExpiryTimestamp.collectAsStateWithLifecycle()
    val licenseStatus by viewModel.licenseStatus.collectAsStateWithLifecycle()
    val licensePlanLabel by viewModel.licensePlanLabel.collectAsStateWithLifecycle()
    val lastLicenseServerCheck by viewModel.lastLicenseServerCheck.collectAsStateWithLifecycle()
    val isMasterAccount by viewModel.isMasterAccount.collectAsStateWithLifecycle()
    val maxDevicesAllowed by viewModel.maxDevices.collectAsStateWithLifecycle()
    val assistantModeState by viewModel.assistantModeState.collectAsStateWithLifecycle()
    val assistantLicenseSpec by viewModel.assistantLicenseSpec.collectAsStateWithLifecycle()

    val todaySalesCount = remember(viewModel.allSales, viewModel.allDeliveryNotes, viewModel.allQuotes) {
        viewModel.getTodayMovementsCount()
    }

    var keyInput by remember { mutableStateOf("") }
    var unlimitedInv by remember(isUnlimitedInventory) { mutableStateOf(isUnlimitedInventory) }
    var prodLimitText by remember(customProductLimit) { mutableStateOf(customProductLimit.toString()) }
    var unlimitedInvoices by remember(isUnlimitedDailyInvoices) { mutableStateOf(isUnlimitedDailyInvoices) }
    var invLimitText by remember(customDailyInvoiceLimit) { mutableStateOf(customDailyInvoiceLimit.toString()) }
    var errorMessage by remember { mutableStateOf("") }
    var isVerifyingCloudLicense by remember { mutableStateOf(false) }

    KeyboardAwareDialog(
        onDismissRequest = onDismiss,
        maxWidth = 560.dp,
        shape = RoundedCornerShape(24.dp),
        tonalElevation = 8.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isLicensed) Color(0xFF059669).copy(alpha = 0.15f) else Color(0xFFD97706).copy(alpha = 0.15f),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                if (isLicensed) Icons.Filled.VerifiedUser else Icons.Filled.KeyOff,
                                contentDescription = null,
                                tint = if (isLicensed) Color(0xFF059669) else Color(0xFFD97706)
                            )
                        }
                    }
                    Column {
                        Text(
                            "Gestión de Licencia",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            if (isLicensed) {
                                if (isFullTimeLicense || viewModel.isMasterKey(licenseKey)) "🌟 Licencia de Tiempo Completo Activa"
                                else "Licencia Administrador Activa"
                            } else "Versión sin Licencia (Límites activos)",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isLicensed) Color(0xFF059669) else Color(0xFFD97706),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Cerrar")
                }
            }

                // Current Status Summary Card
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isLicensed) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                        else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
                    ),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isLicensed) MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                        else MaterialTheme.colorScheme.error.copy(alpha = 0.3f)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val activeEmail = (googleAuthUserEmail ?: licenseGoogleAccount).trim()
                        val effExpiry = licenseExpiryTimestamp
                        val effPlanLabel = licensePlanLabel

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isLicensed) Color(0xFF059669).copy(alpha = 0.14f)
                            else Color(0xFFD97706).copy(alpha = 0.14f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        if (isLicensed) Icons.Filled.WorkspacePremium else Icons.Filled.GppMaybe,
                                        contentDescription = null,
                                        tint = if (isLicensed) Color(0xFF059669) else Color(0xFFD97706),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = when {
                                            isLicensed && effExpiry > 0L -> "Licencia Temporal Activa ($effPlanLabel)"
                                            isLicensed -> "Licencia Activa ($effPlanLabel)"
                                            licenseStatus.equals("DISABLED", ignoreCase = true) -> "Licencia Desactivada en la nube"
                                            licenseStatus.equals("EXPIRED", ignoreCase = true) -> "Licencia Vencida ($effPlanLabel)"
                                            else -> "Sin Licencia Activa en la nube"
                                        },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = if (isLicensed) Color(0xFF059669) else Color(0xFFD97706)
                                    )
                                }

                                if (activeEmail.isNotBlank()) {
                                    Text(
                                        text = "Identificador Email: $activeEmail",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                } else {
                                    Text(
                                        text = "Inicia sesión con Google para validar tu licencia en Supabase.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                if (isLicensed) {
                                    if (effExpiry > 0L) {
                                        val expiryStr = SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.getDefault()).format(Date(effExpiry))
                                        val now = System.currentTimeMillis()
                                        val daysLeft = if (effExpiry > now) {
                                            ((effExpiry - now) / (1000L * 60L * 60L * 24L)).toInt() + 1
                                        } else 0
                                        Text(
                                            "Vence el: $expiryStr ($daysLeft días restantes)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (daysLeft <= 3) Color(0xFFDC2626) else Color(0xFF059669),
                                            fontWeight = FontWeight.Bold
                                        )
                                    } else {
                                        Text(
                                            "Validación de Tiempo: Autorización Permanente",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF059669),
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }

                                    if (licenseActivatedAt > 0L) {
                                        val dateStr = SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.getDefault()).format(Date(licenseActivatedAt))
                                        Text(
                                            "Fecha de Activación: $dateStr",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                // Client-visible assistant status & quota (no internal/admin info)
                                val assistantLevel = assistantLicenseSpec.resolvedLevel()
                                val quotaLabel = when {
                                    assistantLevel == AssistantLevel.OFF -> null
                                    assistantLevel == AssistantLevel.LOCAL -> "Sin límite local"
                                    assistantLicenseSpec.dailyTurns > 0 -> "${assistantModeState.turnsToday} de ${assistantLicenseSpec.dailyTurns} consultas hoy"
                                    else -> "Consultas ilimitadas (${assistantModeState.turnsToday} hoy)"
                                }
                                Text(
                                    text = "Asistente: ${assistantLevel.displayLabelEs()}" + (if (quotaLabel != null) " • $quotaLabel" else ""),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (assistantLevel != AssistantLevel.OFF) Color(0xFF059669) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (assistantLevel == AssistantLevel.LIVE) {
                                    val liveMinsUsed = assistantModeState.liveSecondsToday / 60
                                    val liveText = if (assistantLicenseSpec.dailyLiveMinutes > 0) {
                                        "En vivo hoy: $liveMinsUsed de ${assistantLicenseSpec.dailyLiveMinutes} min"
                                    } else {
                                        "En vivo hoy: $liveMinsUsed min (ilimitado)"
                                    }
                                    Text(
                                        text = liveText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Spacer(modifier = Modifier.height(4.dp))
                                val stale30Days = lastLicenseServerCheck > 0L &&
                                    (System.currentTimeMillis() - lastLicenseServerCheck) > 30L * 24L * 60L * 60L * 1000L
                                if (stale30Days) {
                                    Text(
                                        text = "Han pasado más de 30 días sin verificar la licencia en línea. Conéctate a internet para sincronizar tu estado (no detiene las ventas).",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFFD97706),
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = MaterialTheme.campoFondo
                                    ),
                                                                        onClick = {
                                        isVerifyingCloudLicense = true
                                        viewModel.checkLicenseStatusWithServer { _, msg ->
                                            isVerifyingCloudLicense = false
                                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                        }
                                    },
                                    enabled = !isVerifyingCloudLicense,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("verify_supabase_license_button"),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    if (isVerifyingCloudLicense) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Verificando en Supabase...", fontSize = 12.sp)
                                    } else {
                                        Icon(Icons.Filled.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Verificar Licencia en Supabase", fontSize = 12.sp)
                                    }
                                }
                            }
                        }

                        ResponsiveActionRow(
                            breakpoint = 360.dp,
                            verticalSpacing = 2.dp,
                            stackedActionAlignment = Alignment.Start,
                            content = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Filled.Inventory2, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Text("Inventario Registrado:", style = MaterialTheme.typography.bodyMedium)
                                }
                            },
                            action = {
                                Text(
                                    "${allProducts.size} / ${if (!isLicensed) "10 máx." else if (isUnlimitedInventory) "Ilimitado" else "$customProductLimit máx."}",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (!isLicensed && allProducts.size >= 10) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        )

                        ResponsiveActionRow(
                            breakpoint = 360.dp,
                            verticalSpacing = 2.dp,
                            stackedActionAlignment = Alignment.Start,
                            content = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Text("Movimientos de Hoy:", style = MaterialTheme.typography.bodyMedium)
                                }
                            },
                            action = {
                                Text(
                                    "$todaySalesCount / ${if (!isLicensed) "5 máx." else if (isUnlimitedDailyInvoices) "Ilimitadas" else "$customDailyInvoiceLimit máx."}",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (!isLicensed && todaySalesCount >= 5) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        )

                        if (!isLicensed) {
                            Text(
                                "⚠️ Sin una licencia activa en la nube o clave registrada, el sistema permite hasta 10 productos y 5 facturas diarias.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                // Register Key Section
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Código de Licencia",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Ingrese su código de activación para habilitar todas las funciones del sistema.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = keyInput,
                    onValueChange = {
                        keyInput = it
                        errorMessage = ""
                    },
                    label = { Text("Código de Activación") },
                    placeholder = { Text("Ingrese clave...") },
                    leadingIcon = { Icon(Icons.Filled.VpnKey, contentDescription = null) },
                    trailingIcon = {
                        if (keyInput.isNotBlank()) {
                            IconButton(onClick = { keyInput = ""; errorMessage = "" }) {
                                Icon(Icons.Filled.Clear, contentDescription = "Limpiar", modifier = Modifier.size(18.dp))
                            }
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                    shape = RoundedCornerShape(12.dp)
                )

                if (errorMessage.isNotBlank()) {
                    Text(
                        errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (!isLicensed) {
                    var isActivating by remember { mutableStateOf(false) }
                    Button(
                        onClick = {
                            val cleanKey = keyInput.trim()
                            if (cleanKey.isBlank()) {
                                errorMessage = "Por favor ingresa el código de activación"
                                return@Button
                            }
                            val isMaster = viewModel.isMasterKey(cleanKey)
                            val adminName = currentUser?.username ?: "admin"
                            isActivating = true
                            viewModel.activateLicense(
                                key = cleanKey,
                                adminUser = adminName,
                                unlimitedInventory = isMaster || (isMasterAccount && unlimitedInv),
                                productLimit = if (isMaster) 999999 else if (isMasterAccount) (prodLimitText.toIntOrNull() ?: 50) else customProductLimit,
                                unlimitedInvoices = isMaster || (isMasterAccount && unlimitedInvoices),
                                invoiceLimit = if (isMaster) 999999 else if (isMasterAccount) (invLimitText.toIntOrNull() ?: 30) else customDailyInvoiceLimit,
                                onResultMsg = { msg ->
                                    isActivating = false
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    if (msg.isNotBlank()) {
                                        errorMessage = if (msg.contains("activada", ignoreCase = true)) "" else msg
                                    }
                                }
                            )
                        },
                        enabled = !isActivating,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isActivating) "Verificando..." else "Activar Licencia")
                    }
                } else {
                    // License is Active: Option to re-enter or update key
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.campoFondo
                            ),
                                                        onClick = {
                                val cleanKey = keyInput.trim()
                                if (cleanKey.isBlank()) {
                                    errorMessage = "Por favor ingresa un código de activación"
                                    return@OutlinedButton
                                }
                                val isMaster = viewModel.isMasterKey(cleanKey)
                                val adminName = currentUser?.username ?: "admin"
                                viewModel.activateLicense(
                                    key = cleanKey,
                                    adminUser = adminName,
                                    unlimitedInventory = isMaster || (isMasterAccount && unlimitedInv),
                                    productLimit = if (isMaster) 999999 else if (isMasterAccount) (prodLimitText.toIntOrNull() ?: 50) else customProductLimit,
                                    unlimitedInvoices = isMaster || (isMasterAccount && unlimitedInvoices),
                                    invoiceLimit = if (isMaster) 999999 else if (isMasterAccount) (invLimitText.toIntOrNull() ?: 30) else customDailyInvoiceLimit
                                )
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Actualizar Clave")
                        }
                    }
                    if (isMasterAccount) {
                        // License is Active: Configuration Panel (Only for Master Account)
                        Text(
                            "Configuración de Límites de Licencia (Cuenta Maestra)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )

                        // Unlimited Inventory Switch
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Inventario Ilimitado", fontWeight = FontWeight.SemiBold)
                                        Text(
                                            if (unlimitedInv) "Permite registrar productos sin límite" else "Límite numérico fijado por el admin",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = unlimitedInv,
                                        onCheckedChange = { unlimitedInv = it }
                                    )
                                }

                                AnimatedVisibility(visible = !unlimitedInv) {
                                    OutlinedTextField(
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = MaterialTheme.campoFondo,
                                            unfocusedContainerColor = MaterialTheme.campoFondo
                                        ),
                                                                                value = prodLimitText,
                                        onValueChange = { prodLimitText = it.filter { ch -> ch.isDigit() } },
                                        label = { Text("Límite de productos en inventario") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                }
                            }
                        }

                        // Unlimited Invoices Switch
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Movimientos Mensuales Ilimitados", fontWeight = FontWeight.SemiBold)
                                        Text(
                                            if (unlimitedInvoices) "Permite emisión continua de facturas, notas y presupuestos" else "Límite fijado por el admin",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = unlimitedInvoices,
                                        onCheckedChange = { unlimitedInvoices = it }
                                    )
                                }

                                AnimatedVisibility(visible = !unlimitedInvoices) {
                                    OutlinedTextField(
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = MaterialTheme.campoFondo,
                                            unfocusedContainerColor = MaterialTheme.campoFondo
                                        ),
                                                                                value = invLimitText,
                                        onValueChange = { invLimitText = it.filter { ch -> ch.isDigit() } },
                                        label = { Text("Límite de movimientos diarios") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                }
                            }
                        }

                        // Save Limits and Deactivate Buttons (Master only)
                        ResponsivePair(
                            breakpoint = 380.dp,
                            horizontalSpacing = 10.dp,
                            verticalSpacing = 10.dp,
                            first = { mod ->
                                Button(
                                    onClick = {
                                        val pLimit = prodLimitText.toIntOrNull() ?: 50
                                        val iLimit = invLimitText.toIntOrNull() ?: 30
                                        viewModel.updateLicenseLimits(
                                            unlimitedInventory = unlimitedInv,
                                            productLimit = pLimit,
                                            unlimitedInvoices = unlimitedInvoices,
                                            invoiceLimit = iLimit
                                        )
                                        Toast.makeText(context, "Límites de licencia actualizados", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = mod.defaultMinSize(minHeight = 48.dp),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Guardar Cambios")
                                }
                            },
                            second = { mod ->
                                OutlinedButton(
                                    onClick = {
                                        if (viewModel.deactivateLicense()) {
                                            keyInput = ""
                                            Toast.makeText(context, "Licencia desactivada", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, "Solo un administrador puede quitar la licencia", Toast.LENGTH_LONG).show()
                                        }
                                    },
                                    modifier = mod.defaultMinSize(minHeight = 48.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                ) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Quitar")
                                }
                            }
                        )
                    } else {
                        // Non-Master Account: Read-Only Limits Information Card
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        "Límites Asignados a su Cuenta",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    "Los límites de capacidad y emisión son asignados y administrados por la Cuenta Maestra en el panel web.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Artículos en Inventario:", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        if (isUnlimitedInventory) "Ilimitados" else "$customProductLimit artículos máx.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isUnlimitedInventory) Color(0xFF059669) else MaterialTheme.colorScheme.primary
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Movimientos Diarios:", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        if (isUnlimitedDailyInvoices) "Ilimitados (Facturas, notas, etc.)" else "$customDailyInvoiceLimit movimientos máx./día",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isUnlimitedDailyInvoices) Color(0xFF059669) else MaterialTheme.colorScheme.primary
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Dispositivos Permitidos:", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "$maxDevicesAllowed dispositivo(s)",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        // Deactivate Button for non-master
                        OutlinedButton(
                            onClick = {
                                if (viewModel.deactivateLicense()) {
                                    keyInput = ""
                                    Toast.makeText(context, "Licencia desactivada", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, "Solo un administrador puede quitar la licencia", Toast.LENGTH_LONG).show()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Quitar Licencia de este Dispositivo")
                        }
                    }
                }
            }
        }
}
