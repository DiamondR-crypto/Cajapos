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
import com.example.assistant.AssistantExhaustedPolicy
import com.example.assistant.AssistantLevel
import com.example.data.remote.FsAccountLicense
import com.example.data.remote.LicenseDurationPlan
import com.example.ui.PosViewModel
import com.example.utils.GoogleSignInHelper
import kotlinx.coroutines.launch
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
    val currentFirebaseLicense by viewModel.currentFirebaseLicense.collectAsStateWithLifecycle()
    val allManagedLicenses by viewModel.allManagedFirebaseLicenses.collectAsStateWithLifecycle()
    val isFirebaseLicenseAdmin by viewModel.isFirebaseLicenseAdmin.collectAsStateWithLifecycle()
    val isMasterAccount by viewModel.isMasterAccount.collectAsStateWithLifecycle()
    val maxDevicesAllowed by viewModel.maxDevices.collectAsStateWithLifecycle()
    val assistantModeState by viewModel.assistantModeState.collectAsStateWithLifecycle()
    val assistantLicenseSpec by viewModel.assistantLicenseSpec.collectAsStateWithLifecycle()

    val scope = rememberCoroutineScope()

    val todaySalesCount = remember(viewModel.allSales, viewModel.allDeliveryNotes, viewModel.allQuotes) {
        viewModel.getTodayMovementsCount()
    }

    var keyInput by remember { mutableStateOf("") }
    var unlimitedInv by remember(isUnlimitedInventory) { mutableStateOf(isUnlimitedInventory) }
    var prodLimitText by remember(customProductLimit) { mutableStateOf(customProductLimit.toString()) }
    var unlimitedInvoices by remember(isUnlimitedDailyInvoices) { mutableStateOf(isUnlimitedDailyInvoices) }
    var invLimitText by remember(customDailyInvoiceLimit) { mutableStateOf(customDailyInvoiceLimit.toString()) }
    var errorMessage by remember { mutableStateOf("") }
    var isVerifyingFirebase by remember { mutableStateOf(false) }

    // Admin Firebase License Panel state
    var adminTargetEmail by remember { mutableStateOf("") }
    var adminSelectedPlan by remember { mutableStateOf(LicenseDurationPlan.ONE_MONTH) }
    var adminLicenseActive by remember { mutableStateOf(true) }
    var adminLicenseNotes by remember { mutableStateOf("") }
    var adminUnlimitedInv by remember { mutableStateOf(true) }
    var adminProdLimitText by remember { mutableStateOf("999999") }
    var adminUnlimitedInvoices by remember { mutableStateOf(true) }
    var adminInvoiceLimitText by remember { mutableStateOf("999999") }
    var adminMaxDevicesText by remember { mutableStateOf("3") }
    var adminAssistantMode by remember { mutableStateOf("OFF") }
    var adminAssistantWebSearch by remember { mutableStateOf(false) }
    var adminAssistantDailyTurnsText by remember { mutableStateOf("0") }
    var adminAssistantDailyLiveMinutesText by remember { mutableStateOf("0") }
    var adminAssistantTurnsPerMinuteText by remember { mutableStateOf("6") }
    var adminAssistantRolesText by remember { mutableStateOf("ADMIN,SUPERVISOR") }
    var adminAssistantWhenExhausted by remember { mutableStateOf("LOCAL") }
    var showBatchApplyConfirm by remember { mutableStateOf(false) }
    var isApplyingBatch by remember { mutableStateOf(false) }
    var adminEditingDocId by remember { mutableStateOf<String?>(null) }
    var adminDevicesList by remember { mutableStateOf<List<com.example.data.remote.FsDevice>>(emptyList()) }
    var adminSelectedOwnerUid by remember { mutableStateOf("") }
    var isSavingFirebaseAdmin by remember { mutableStateOf(false) }
    var isRefreshingManagedList by remember { mutableStateOf(false) }
    var showFirebaseAdminSection by remember(isFirebaseLicenseAdmin) { mutableStateOf(isFirebaseLicenseAdmin) }

    val activeManagedLicensesCount = remember(allManagedLicenses) {
        allManagedLicenses.count { it.isCurrentlyValid() }
    }

    if (showBatchApplyConfirm) {
        AlertDialog(
            onDismissRequest = { if (!isApplyingBatch) showBatchApplyConfirm = false },
            title = { Text("Aplicar a licencias activas", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Se actualizará únicamente la configuración del Asistente IA (${AssistantLevel.fromLicenseRaw(adminAssistantMode, true).displayLabelEs()}) en $activeManagedLicensesCount licencia(s) activa(s) y vigente(s). ¿Deseas continuar?"
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !isApplyingBatch,
                    onClick = {
                        isApplyingBatch = true
                        viewModel.applyAssistantToAllActiveLicenses(
                            assistantMode = adminAssistantMode,
                            assistantWebSearch = adminAssistantWebSearch,
                            assistantDailyTurns = adminAssistantDailyTurnsText.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                            assistantDailyLiveMinutes = adminAssistantDailyLiveMinutesText.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                            assistantTurnsPerMinute = adminAssistantTurnsPerMinuteText.toIntOrNull()?.coerceAtLeast(0) ?: 6,
                            assistantRoles = adminAssistantRolesText.trim().ifBlank { "ADMIN,SUPERVISOR" },
                            assistantWhenExhausted = adminAssistantWhenExhausted
                        ) { _, msg ->
                            isApplyingBatch = false
                            showBatchApplyConfirm = false
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    }
                ) { Text(if (isApplyingBatch) "Aplicando..." else "Confirmar") }
            },
            dismissButton = {
                TextButton(
                    enabled = !isApplyingBatch,
                    onClick = { showBatchApplyConfirm = false }
                ) { Text("Cancelar") }
            }
        )
    }

    LaunchedEffect(isFirebaseLicenseAdmin) {
        if (isFirebaseLicenseAdmin) {
            viewModel.refreshFirebaseManagedLicenses()
        }
    }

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
                        val fbLicense = currentFirebaseLicense
                        val effExpiry = fbLicense?.computeEffectiveExpiryMs() ?: licenseExpiryTimestamp
                        val effPlanLabel = fbLicense?.planLabel?.takeIf { it.isNotBlank() } ?: licensePlanLabel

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
                                            licenseStatus.equals("DISABLED", ignoreCase = true) -> "Licencia Desactivada en Firebase"
                                            licenseStatus.equals("EXPIRED", ignoreCase = true) -> "Licencia Vencida ($effPlanLabel)"
                                            else -> "Sin Licencia Activa en Firebase"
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
                                        text = "Inicia sesión con Google para validar tu licencia por Email en Firebase.",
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
                                OutlinedButton(
                                    onClick = {
                                        isVerifyingFirebase = true
                                        viewModel.checkLicenseStatusWithServer { _, msg ->
                                            isVerifyingFirebase = false
                                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                        }
                                    },
                                    enabled = !isVerifyingFirebase,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("verify_firebase_license_button"),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    if (isVerifyingFirebase) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Verificando en Firebase...", fontSize = 12.sp)
                                    } else {
                                        Icon(Icons.Filled.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Verificar Licencia por Email en Firebase", fontSize = 12.sp)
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
                                "⚠️ Sin una licencia activa en Firebase o clave registrada, el sistema permite hasta 10 productos y 5 facturas diarias.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                // Admin Firebase Email-Based License Control Panel (1M / 3M / 6M / 1Y / 5Y / Lifetime)
                if (isFirebaseLicenseAdmin) {
                    FirebaseLicenseAdminCard(
                        showSection = showFirebaseAdminSection,
                        onToggleSection = { showFirebaseAdminSection = !showFirebaseAdminSection },
                        targetEmail = adminTargetEmail,
                        onTargetEmailChange = {
                            adminTargetEmail = it
                            adminEditingDocId = null
                        },
                        selectedPlan = adminSelectedPlan,
                        onPlanSelected = { adminSelectedPlan = it },
                        licenseActive = adminLicenseActive,
                        onLicenseActiveChange = { adminLicenseActive = it },
                        unlimitedInventory = adminUnlimitedInv,
                        onUnlimitedInventoryChange = { adminUnlimitedInv = it },
                        customProductLimit = adminProdLimitText,
                        onCustomProductLimitChange = { adminProdLimitText = it },
                        unlimitedInvoices = adminUnlimitedInvoices,
                        onUnlimitedInvoicesChange = { adminUnlimitedInvoices = it },
                        customInvoiceLimit = adminInvoiceLimitText,
                        onCustomInvoiceLimitChange = { adminInvoiceLimitText = it },
                        maxDevices = adminMaxDevicesText,
                        onMaxDevicesChange = { adminMaxDevicesText = it },
                        notes = adminLicenseNotes,
                        onNotesChange = { adminLicenseNotes = it },
                        assistantMode = adminAssistantMode,
                        onAssistantModeChange = { adminAssistantMode = it },
                        assistantWebSearch = adminAssistantWebSearch,
                        onAssistantWebSearchChange = { adminAssistantWebSearch = it },
                        assistantDailyTurns = adminAssistantDailyTurnsText,
                        onAssistantDailyTurnsChange = { adminAssistantDailyTurnsText = it.filter { ch -> ch.isDigit() } },
                        assistantDailyLiveMinutes = adminAssistantDailyLiveMinutesText,
                        onAssistantDailyLiveMinutesChange = { adminAssistantDailyLiveMinutesText = it.filter { ch -> ch.isDigit() } },
                        assistantTurnsPerMinute = adminAssistantTurnsPerMinuteText,
                        onAssistantTurnsPerMinuteChange = { adminAssistantTurnsPerMinuteText = it.filter { ch -> ch.isDigit() } },
                        assistantRoles = adminAssistantRolesText,
                        onAssistantRolesChange = { adminAssistantRolesText = it },
                        assistantWhenExhausted = adminAssistantWhenExhausted,
                        onAssistantWhenExhaustedChange = { adminAssistantWhenExhausted = it },
                        activeLicensesCount = activeManagedLicensesCount,
                        onApplyAssistantToAllActive = { showBatchApplyConfirm = true },
                        isSaving = isSavingFirebaseAdmin,
                        isRefreshing = isRefreshingManagedList,
                        managedLicenses = allManagedLicenses,
                        onRefresh = {
                            isRefreshingManagedList = true
                            viewModel.refreshFirebaseManagedLicenses { _, msg ->
                                isRefreshingManagedList = false
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onSaveLicense = {
                            isSavingFirebaseAdmin = true
                            viewModel.saveFirebaseEmailLicense(
                                email = adminTargetEmail,
                                plan = adminSelectedPlan,
                                active = adminLicenseActive,
                                unlimitedInventory = adminUnlimitedInv,
                                customProductLimit = adminProdLimitText.toIntOrNull() ?: 999999,
                                unlimitedDailyInvoices = adminUnlimitedInvoices,
                                customDailyInvoiceLimit = adminInvoiceLimitText.toIntOrNull() ?: 999999,
                                maxDevices = adminMaxDevicesText.toIntOrNull() ?: 3,
                                notes = adminLicenseNotes,
                                existingDocId = adminEditingDocId,
                                assistantMode = adminAssistantMode,
                                assistantWebSearch = adminAssistantWebSearch,
                                assistantDailyTurns = adminAssistantDailyTurnsText.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                                assistantDailyLiveMinutes = adminAssistantDailyLiveMinutesText.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                                assistantTurnsPerMinute = adminAssistantTurnsPerMinuteText.toIntOrNull()?.coerceAtLeast(0) ?: 6,
                                assistantRoles = adminAssistantRolesText.trim().ifBlank { "ADMIN,SUPERVISOR" },
                                assistantWhenExhausted = adminAssistantWhenExhausted
                            ) { ok, msg ->
                                isSavingFirebaseAdmin = false
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                if (ok) {
                                    adminEditingDocId = null
                                }
                            }
                        },
                        onQuickToggleActive = { item, newActive ->
                            viewModel.toggleFirebaseEmailLicenseActive(item, newActive) { _, msg ->
                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onSelectForEdit = { item ->
                            adminTargetEmail = item.normalizedEmail()
                            adminSelectedPlan = item.resolvedPlan().let {
                                if (it == LicenseDurationPlan.NONE) LicenseDurationPlan.ONE_MONTH else it
                            }
                            adminLicenseActive = item.active
                            adminLicenseNotes = item.notes
                            adminUnlimitedInv = item.unlimitedInventory
                            adminProdLimitText = item.customProductLimit.toString()
                            adminUnlimitedInvoices = item.unlimitedDailyInvoices
                            adminInvoiceLimitText = item.customDailyInvoiceLimit.toString()
                            adminMaxDevicesText = item.maxDevices.toString()
                            adminAssistantMode = item.resolvedAssistantMode()
                            adminAssistantWebSearch = item.resolvedAssistantWebSearch()
                            adminAssistantDailyTurnsText = item.resolvedAssistantDailyTurns().toString()
                            adminAssistantDailyLiveMinutesText = item.resolvedAssistantDailyLiveMinutes().toString()
                            adminAssistantTurnsPerMinuteText = item.resolvedAssistantTurnsPerMinute().toString()
                            adminAssistantRolesText = item.resolvedAssistantRoles()
                            adminAssistantWhenExhausted = item.resolvedAssistantWhenExhausted()
                            adminEditingDocId = item.id
                            adminSelectedOwnerUid = item.ownerUid
                            if (item.ownerUid.isNotBlank()) {
                                viewModel.adminFetchDevicesForAccount(item.ownerUid) { devices, _ ->
                                    adminDevicesList = devices
                                }
                            } else {
                                adminDevicesList = emptyList()
                            }
                        },
                        devicesList = adminDevicesList,
                        onDeleteDevice = { deviceId ->
                            if (adminSelectedOwnerUid.isNotBlank()) {
                                viewModel.adminDeleteDevice(adminSelectedOwnerUid, deviceId) { ok, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    if (ok) {
                                        viewModel.adminFetchDevicesForAccount(adminSelectedOwnerUid) { list, _ ->
                                            adminDevicesList = list
                                        }
                                    }
                                }
                            }
                        }
                    )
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
                                        viewModel.deactivateLicense()
                                        keyInput = ""
                                        Toast.makeText(context, "Licencia desactivada", Toast.LENGTH_SHORT).show()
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
                                    "Los límites de capacidad y emisión son asignados y administrados exclusivamente por la Cuenta Maestra en Firebase.",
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
                                viewModel.deactivateLicense()
                                keyInput = ""
                                Toast.makeText(context, "Licencia desactivada", Toast.LENGTH_SHORT).show()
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FirebaseLicenseAdminCard(
    showSection: Boolean,
    onToggleSection: () -> Unit,
    targetEmail: String,
    onTargetEmailChange: (String) -> Unit,
    selectedPlan: LicenseDurationPlan,
    onPlanSelected: (LicenseDurationPlan) -> Unit,
    licenseActive: Boolean,
    onLicenseActiveChange: (Boolean) -> Unit,
    unlimitedInventory: Boolean,
    onUnlimitedInventoryChange: (Boolean) -> Unit,
    customProductLimit: String,
    onCustomProductLimitChange: (String) -> Unit,
    unlimitedInvoices: Boolean,
    onUnlimitedInvoicesChange: (Boolean) -> Unit,
    customInvoiceLimit: String,
    onCustomInvoiceLimitChange: (String) -> Unit,
    maxDevices: String,
    onMaxDevicesChange: (String) -> Unit,
    notes: String,
    onNotesChange: (String) -> Unit,
    assistantMode: String,
    onAssistantModeChange: (String) -> Unit,
    assistantWebSearch: Boolean,
    onAssistantWebSearchChange: (Boolean) -> Unit,
    assistantDailyTurns: String,
    onAssistantDailyTurnsChange: (String) -> Unit,
    assistantDailyLiveMinutes: String,
    onAssistantDailyLiveMinutesChange: (String) -> Unit,
    assistantTurnsPerMinute: String,
    onAssistantTurnsPerMinuteChange: (String) -> Unit,
    assistantRoles: String,
    onAssistantRolesChange: (String) -> Unit,
    assistantWhenExhausted: String,
    onAssistantWhenExhaustedChange: (String) -> Unit,
    activeLicensesCount: Int,
    onApplyAssistantToAllActive: () -> Unit,
    isSaving: Boolean,
    isRefreshing: Boolean,
    managedLicenses: List<FsAccountLicense>,
    devicesList: List<com.example.data.remote.FsDevice>,
    onDeleteDevice: (String) -> Unit,
    onRefresh: () -> Unit,
    onSaveLicense: () -> Unit,
    onQuickToggleActive: (FsAccountLicense, Boolean) -> Unit,
    onSelectForEdit: (FsAccountLicense) -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
        ),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                    Icon(
                        Icons.Filled.AdminPanelSettings,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Column {
                        Text(
                            "Control Firebase por Email",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Activar, cambiar tiempo o desactivar cuentas (${managedLicenses.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onToggleSection,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        if (showSection) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = "Mostrar u ocultar panel Firebase"
                    )
                }
            }

            AnimatedVisibility(visible = showSection) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = targetEmail,
                        onValueChange = onTargetEmailChange,
                        label = { Text("Email de la cuenta") },
                        placeholder = { Text("cliente@gmail.com") },
                        leadingIcon = { Icon(Icons.Filled.AlternateEmail, contentDescription = null) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            capitalization = KeyboardCapitalization.None
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .bringIntoViewOnFocus()
                            .testTag("admin_license_email_input"),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Text(
                        "Duración del Plan:",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        LicenseDurationPlan.assignablePresets.forEach { plan ->
                            val isSelected = selectedPlan == plan
                            FilterChip(
                                selected = isSelected,
                                onClick = { onPlanSelected(plan) },
                                label = { Text(plan.label, fontSize = 12.sp) },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("plan_chip_${plan.code}")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                if (licenseActive) "Estado: ACTIVA" else "Estado: DESACTIVADA",
                                fontWeight = FontWeight.SemiBold,
                                color = if (licenseActive) Color(0xFF059669) else MaterialTheme.colorScheme.error
                            )
                            Text(
                                if (licenseActive) "La cuenta podrá operar con este plan" else "Bloquea funciones premium de inmediato",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = licenseActive,
                            onCheckedChange = onLicenseActiveChange,
                            modifier = Modifier.testTag("admin_license_active_switch")
                        )
                    }

                    // Escala por Niveles / Límites
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                    Text(
                        "Escalado de Licencia por Niveles:",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.secondary
                    )

                    // Artículos / Productos
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Inventario Ilimitado de Artículos", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            Text("Permite registrar cantidad ilimitada de productos", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = unlimitedInventory,
                            onCheckedChange = onUnlimitedInventoryChange
                        )
                    }
                    AnimatedVisibility(visible = !unlimitedInventory) {
                        OutlinedTextField(
                            value = customProductLimit,
                            onValueChange = onCustomProductLimitChange,
                            label = { Text("Máx. artículos / productos") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                            shape = RoundedCornerShape(10.dp)
                        )
                    }

                    // Movimientos Diarios (Facturas, Notas, Presupuestos)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Movimientos Diarios Ilimitados", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            Text("Facturas, notas de entrega, presupuestos", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = unlimitedInvoices,
                            onCheckedChange = onUnlimitedInvoicesChange
                        )
                    }
                    AnimatedVisibility(visible = !unlimitedInvoices) {
                        OutlinedTextField(
                            value = customInvoiceLimit,
                            onValueChange = onCustomInvoiceLimitChange,
                            label = { Text("Máx. movimientos diarios (facturas, notas y presupuestos)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                            shape = RoundedCornerShape(10.dp)
                        )
                    }

                    // Máximo de Dispositivos
                    OutlinedTextField(
                        value = maxDevices,
                        onValueChange = onMaxDevicesChange,
                        label = { Text("Máximo de dispositivos permitidos") },
                        placeholder = { Text("3") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                        shape = RoundedCornerShape(10.dp)
                    )

                    OutlinedTextField(
                        value = notes,
                        onValueChange = onNotesChange,
                        label = { Text("Nota / Referencia (opcional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    // Sección Asistente IA
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                    Text(
                        "Asistente IA:",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.secondary
                    )

                    val assistantEnabled = assistantMode != "OFF"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Habilitar Asistente IA", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (assistantEnabled) "Modo actual: ${AssistantLevel.fromLicenseRaw(assistantMode, true).displayLabelEs()}"
                                else "Oculta la burbuja del asistente",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = assistantEnabled,
                            onCheckedChange = { enabled ->
                                onAssistantModeChange(if (enabled) "TEXT" else "OFF")
                            },
                            modifier = Modifier.testTag("admin_assistant_enabled_switch")
                        )
                    }

                    Text("Modo del Asistente:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        listOf(
                            "OFF" to "Apagado",
                            "LOCAL" to "Solo local",
                            "TEXT" to "Texto",
                            "LIVE" to "Texto + Live"
                        ).forEach { (code, label) ->
                            FilterChip(
                                selected = assistantMode == code,
                                onClick = { onAssistantModeChange(code) },
                                label = { Text(label, fontSize = 11.5.sp) },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("assistant_mode_chip_$code")
                            )
                        }
                    }

                    AnimatedVisibility(visible = assistantMode == "TEXT" || assistantMode == "LIVE") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Búsqueda web", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    Text("Permite consultar información actualizada en internet", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked = assistantWebSearch,
                                    onCheckedChange = onAssistantWebSearchChange,
                                    modifier = Modifier.testTag("admin_assistant_web_search_switch")
                                )
                            }

                            OutlinedTextField(
                                value = assistantDailyTurns,
                                onValueChange = onAssistantDailyTurnsChange,
                                label = { Text("Consultas de texto por día (0 = ilimitado)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                                shape = RoundedCornerShape(10.dp)
                            )

                            if (assistantMode == "LIVE") {
                                OutlinedTextField(
                                    value = assistantDailyLiveMinutes,
                                    onValueChange = onAssistantDailyLiveMinutesChange,
                                    label = { Text("Minutos de Live por día (0 = ilimitado)") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                                    shape = RoundedCornerShape(10.dp)
                                )
                            }

                            OutlinedTextField(
                                value = assistantTurnsPerMinute,
                                onValueChange = onAssistantTurnsPerMinuteChange,
                                label = { Text("Consultas por minuto") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                                shape = RoundedCornerShape(10.dp)
                            )

                            Text("Al agotarse la cuota:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    "LOCAL" to AssistantExhaustedPolicy.LOCAL.displayLabelEs(),
                                    "BLOCK" to AssistantExhaustedPolicy.BLOCK.displayLabelEs()
                                ).forEach { (code, label) ->
                                    FilterChip(
                                        selected = assistantWhenExhausted == code,
                                        onClick = { onAssistantWhenExhaustedChange(code) },
                                        label = { Text(label, fontSize = 11.5.sp) },
                                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                    )
                                }
                            }
                        }
                    }

                    AnimatedVisibility(visible = assistantMode != "OFF") {
                        OutlinedTextField(
                            value = assistantRoles,
                            onValueChange = onAssistantRolesChange,
                            label = { Text("Roles con acceso (CSV)") },
                            placeholder = { Text("ADMIN,SUPERVISOR") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                            shape = RoundedCornerShape(10.dp)
                        )
                    }

                    OutlinedButton(
                        onClick = onApplyAssistantToAllActive,
                        enabled = !isSaving && activeLicensesCount > 0,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("admin_apply_assistant_all_active_button"),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Aplicar asistente a todas las licencias activas ($activeLicensesCount)", fontSize = 11.5.sp)
                    }

                    if (devicesList.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                        Text(
                            "Dispositivos Registrados (${devicesList.size}):",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            devicesList.forEach { dev ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 1.dp,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                            Text(
                                                text = dev.deviceModel.ifBlank { "Dispositivo POS" },
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "ID: ${dev.id.take(16)}...",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(
                                            onClick = { onDeleteDevice(dev.id) },
                                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        ) {
                                            Icon(
                                                Icons.Filled.Delete,
                                                contentDescription = "Eliminar dispositivo",
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    ResponsivePair(
                        breakpoint = 380.dp,
                        horizontalSpacing = 8.dp,
                        verticalSpacing = 8.dp,
                        first = { mod ->
                            Button(
                                onClick = onSaveLicense,
                                enabled = !isSaving && targetEmail.trim().contains("@"),
                                modifier = mod
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("admin_save_firebase_license_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                if (isSaving) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Guardar en Firebase", fontSize = 12.sp)
                            }
                        },
                        second = { mod ->
                            OutlinedButton(
                                onClick = onRefresh,
                                enabled = !isRefreshing,
                                modifier = mod
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("admin_refresh_licenses_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Actualizar Lista", fontSize = 12.sp)
                            }
                        }
                    )

                    if (managedLicenses.isNotEmpty()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                        Text(
                            "Cuentas Registradas en Firebase:",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            managedLicenses.forEach { item ->
                                val now = System.currentTimeMillis()
                                val effStatus = item.effectiveStatus(now)
                                val effExpiry = item.computeEffectiveExpiryMs(now)
                                val dateFmt = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
                                val expiryText = when {
                                    effStatus == "DISABLED" -> "Desactivada"
                                    effStatus == "LIMITED" -> "Sin licencia asignada"
                                    effExpiry == 0L -> "Permanente"
                                    else -> "Vence: ${dateFmt.format(Date(effExpiry))}"
                                }

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 1.dp,
                                    border = BorderStroke(
                                        1.dp,
                                        if (item.isCurrentlyValid(now)) Color(0xFF059669).copy(alpha = 0.3f)
                                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 8.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = item.normalizedEmail(),
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${item.planLabel.ifBlank { item.resolvedPlan().label }} • $expiryText",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = when (effStatus) {
                                                    "ACTIVE" -> Color(0xFF059669)
                                                    "EXPIRED" -> Color(0xFFDC2626)
                                                    "DISABLED" -> MaterialTheme.colorScheme.error
                                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            IconButton(
                                                onClick = { onSelectForEdit(item) },
                                                modifier = Modifier
                                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                                    .testTag("edit_license_${item.normalizedEmail()}")
                                            ) {
                                                Icon(
                                                    Icons.Filled.EditCalendar,
                                                    contentDescription = "Cambiar tiempo de licencia"
                                                )
                                            }
                                            Switch(
                                                checked = item.active,
                                                onCheckedChange = { newVal -> onQuickToggleActive(item, newVal) },
                                                modifier = Modifier.testTag("toggle_license_${item.normalizedEmail()}")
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
    }
}
