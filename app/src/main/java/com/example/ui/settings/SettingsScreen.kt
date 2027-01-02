package com.example.ui.settings

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.campoFondo
import com.example.BuildConfig
import com.example.data.local.AppDatabase
import com.example.ui.MetodosPagoHabilitados
import com.example.ui.PosViewModel
import com.example.ui.SEARCH_MODE_BUTTON
import com.example.ui.SEARCH_MODE_LIVE
import com.example.ui.SEARCH_MODE_SUBMIT
import com.example.ui.components.CambiarClaveNubeDialog
import com.example.ui.components.ChangePasswordDialog
import com.example.ui.components.LicenseDialog
import com.example.ui.components.PrinterScanDialog
import com.example.utils.BackupManager
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

import android.graphics.BitmapFactory
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import com.example.ui.assistant.AiRuleCategory
import com.example.ui.components.KeyboardAwareAlertDialog
import com.example.ui.components.ResponsiveActionRow
import com.example.ui.components.ResponsivePair
import com.example.ui.components.bringIntoViewOnFocus
import java.io.File
import java.io.FileOutputStream

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(viewModel: PosViewModel) {
    val context = LocalContext.current
    val prefs = viewModel.prefs
    val scope = rememberCoroutineScope()
    val appTheme by viewModel.appTheme.collectAsStateWithLifecycle()
    val backupMode by viewModel.backupMode.collectAsStateWithLifecycle()
    val googleAccount by viewModel.googleAccount.collectAsStateWithLifecycle()
    val isGoogleSignedIn by viewModel.isGoogleSignedIn.collectAsStateWithLifecycle()

    val isCompanyRegistered by viewModel.isCompanyRegistered.collectAsStateWithLifecycle()
    val companyGoogleAccount by viewModel.companyGoogleAccount.collectAsStateWithLifecycle()
    val companyRegisteredAt by viewModel.companyRegisteredAt.collectAsStateWithLifecycle()
    val lastPartialBackupTimestamp by viewModel.lastPartialBackupTimestamp.collectAsStateWithLifecycle()

    val currentStoreName by viewModel.storeName.collectAsStateWithLifecycle()
    val currentStoreRif by viewModel.storeRif.collectAsStateWithLifecycle()
    val currentStorePhone by viewModel.storePhone.collectAsStateWithLifecycle()
    val currentStoreAddress by viewModel.storeAddress.collectAsStateWithLifecycle()
    val storeLogoPath by viewModel.storeLogoPath.collectAsStateWithLifecycle()
    val currentCashRegisterNumber by viewModel.cashRegisterNumber.collectAsStateWithLifecycle()

    val logoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val logoFile = File(context.filesDir, "company_logo.png")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(logoFile).use { output ->
                        input.copyTo(output)
                    }
                }
                viewModel.updateStoreLogo(logoFile.absolutePath)
                Toast.makeText(context, "¡Logo de la empresa actualizado correctamente!", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(context, "Error al guardar el logo: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val metodosPago by viewModel.metodosPago.collectAsStateWithLifecycle()
    val ofrecerGarantia by viewModel.ofrecerGarantia.collectAsStateWithLifecycle()
    val isCashRegisterCommissionEnabled by viewModel.isCashRegisterCommissionEnabled.collectAsStateWithLifecycle()
    val commissionEnabledRegisters by viewModel.commissionEnabledRegisters.collectAsStateWithLifecycle()
    val isMinProfitMarginEnabled by viewModel.isMinProfitMarginEnabled.collectAsStateWithLifecycle()
    val minProfitMarginPercent by viewModel.minProfitMarginPercent.collectAsStateWithLifecycle()
    val isRequirePinToRemoveProduct by viewModel.isRequirePinToRemoveProduct.collectAsStateWithLifecycle()
    var editRequirePinToRemoveProduct by remember(isRequirePinToRemoveProduct) { mutableStateOf(isRequirePinToRemoveProduct) }

    val supabaseOnly by viewModel.supabaseOnly.collectAsStateWithLifecycle()
    val isSupabaseSessionActive by viewModel.isSupabaseSessionActive.collectAsStateWithLifecycle()
    val supabaseEmail by viewModel.supabaseEmail.collectAsStateWithLifecycle()
    val pendingWritesCount by viewModel.pendingWritesCount.collectAsStateWithLifecycle()
    val lastSupabaseBackupTimestamp by viewModel.lastSupabaseBackupTimestamp.collectAsStateWithLifecycle()
    val lastLicenseServerCheck by viewModel.lastLicenseServerCheck.collectAsStateWithLifecycle()
    var isUploadingSupabaseBackup by remember { mutableStateOf(false) }

    var editCashRegisterCommissionEnabled by remember(isCashRegisterCommissionEnabled) { mutableStateOf(isCashRegisterCommissionEnabled) }
    var editCommissionEnabledRegisters by remember(commissionEnabledRegisters) { mutableStateOf(commissionEnabledRegisters) }
    var editMinProfitMarginEnabled by remember(isMinProfitMarginEnabled) { mutableStateOf(isMinProfitMarginEnabled) }
    var editMinProfitMarginPercentStr by remember(minProfitMarginPercent) {
        mutableStateOf(
            if (minProfitMarginPercent % 1.0 == 0.0) minProfitMarginPercent.toInt().toString()
            else String.format(Locale.US, "%.1f", minProfitMarginPercent)
        )
    }

    var regName by remember(currentStoreName) {
        mutableStateOf(if (currentStoreName != "Mi Tienda") currentStoreName else "")
    }
    var regRif by remember(currentStoreRif) {
        mutableStateOf(if (currentStoreRif != "J-00000000-0") currentStoreRif else "")
    }
    var regPhone by remember(currentStorePhone) {
        mutableStateOf(if (currentStorePhone != "0000-0000000") currentStorePhone else "")
    }
    var regAddress by remember(currentStoreAddress) {
        mutableStateOf(if (currentStoreAddress != "Dirección") currentStoreAddress else "")
    }
    var regError by remember { mutableStateOf("") }

    var editName by remember(currentStoreName) { mutableStateOf(currentStoreName) }
    var editRif by remember(currentStoreRif) { mutableStateOf(currentStoreRif) }
    var editPhone by remember(currentStorePhone) { mutableStateOf(currentStorePhone) }
    var editAddress by remember(currentStoreAddress) { mutableStateOf(currentStoreAddress) }
    var editCashRegisterNumber by remember(currentCashRegisterNumber) { mutableStateOf(currentCashRegisterNumber) }

    val isLicensed by viewModel.isLicensed.collectAsStateWithLifecycle()
    val licenseKey by viewModel.licenseKey.collectAsStateWithLifecycle()
    val licenseExpiryTimestamp by viewModel.licenseExpiryTimestamp.collectAsStateWithLifecycle()
    val licensePlanLabel by viewModel.licensePlanLabel.collectAsStateWithLifecycle()
    val licenseStatus by viewModel.licenseStatus.collectAsStateWithLifecycle()
    val isUnlimitedInventory by viewModel.isUnlimitedInventory.collectAsStateWithLifecycle()
    val customProductLimit by viewModel.customProductLimit.collectAsStateWithLifecycle()
    val isUnlimitedDailyInvoices by viewModel.isUnlimitedDailyInvoices.collectAsStateWithLifecycle()
    val customDailyInvoiceLimit by viewModel.customDailyInvoiceLimit.collectAsStateWithLifecycle()
    val allProducts by viewModel.allProducts.collectAsStateWithLifecycle()

    val currentPrinterConnectionType by viewModel.printerConnectionType.collectAsStateWithLifecycle()
    val currentPrinterPaperWidth by viewModel.printerPaperWidth.collectAsStateWithLifecycle()
    val currentPrinterMac by viewModel.printerMacAddress.collectAsStateWithLifecycle()
    val currentPrinterName by viewModel.printerName.collectAsStateWithLifecycle()
    val currentUsbVid by viewModel.printerUsbVendorId.collectAsStateWithLifecycle()
    var showPrinterScanDialog by remember { mutableStateOf(false) }
    // Traza cruda del modo prueba de la impresora fiscal.
    var trazaFiscal by remember { mutableStateOf<String?>(null) }
    var showLicenseDialog by remember { mutableStateOf(false) }
    var showChangePasswordDialog by remember { mutableStateOf(false) }
    var showCambiarClaveNubeDialog by remember { mutableStateOf(false) }
    val puedeCambiarClaveNube by viewModel.puedeCambiarClaveNube.collectAsStateWithLifecycle()
    var showTermsDialog by remember { mutableStateOf(false) }

    // La opcion de cambiar la clave de la nube depende del tipo de cuenta: se revisa al abrir Ajustes.
    LaunchedEffect(Unit) { viewModel.refrescarPuedeCambiarClaveNube() }

    val isAdmin = currentUser == null || currentUser?.role == "ADMIN" || (BuildConfig.MASTER_USER.isNotBlank() && currentUser?.username.equals(BuildConfig.MASTER_USER, ignoreCase = true))
    var showEncryptedExportDialog by remember { mutableStateOf(false) }
    var showEncryptedImportDialog by remember { mutableStateOf(false) }
    var nuevaClaveRespaldo by remember { mutableStateOf("") }
    var encryptedPassphrase by remember { mutableStateOf("") }
    var useCustomPassphrase by remember { mutableStateOf(false) }
    var importAppendMode by remember { mutableStateOf(true) }
    var isProcessingEncrypted by remember { mutableStateOf(false) }

    val systemNotifications by viewModel.systemNotifications.collectAsStateWithLifecycle()
    var showNotificationsDialog by remember { mutableStateOf(false) }

    val googleAuthUserEmail by viewModel.googleAuthUserEmail.collectAsStateWithLifecycle()
    val isImprentaDigitalEnabled by viewModel.isImprentaDigitalEnabled.collectAsStateWithLifecycle()
    val imprentaDigitalBaseUrl by viewModel.imprentaDigitalBaseUrl.collectAsStateWithLifecycle()
    val imprentaDigitalUser by viewModel.imprentaDigitalUser.collectAsStateWithLifecycle()
    var inputImprentaUrl by remember(imprentaDigitalBaseUrl) { mutableStateOf(imprentaDigitalBaseUrl) }
    var inputImprentaUser by remember(imprentaDigitalUser) { mutableStateOf(imprentaDigitalUser) }
    var inputImprentaPass by remember { mutableStateOf("") }
    val imprentaFallbackEmail by viewModel.imprentaFallbackEmail.collectAsStateWithLifecycle()
    var inputImprentaFallbackEmail by remember(imprentaFallbackEmail) { mutableStateOf(imprentaFallbackEmail) }
    var isTestingImprenta by remember { mutableStateOf(false) }
    var pagoMovilEnabled by remember { mutableStateOf(viewModel.prefs.isPagoMovilVerificacionEnabled) }
    var inputPagoMovilEndpoint by remember { mutableStateOf(viewModel.prefs.pagoMovilEndpoint) }
    var inputPagoMovilApiKey by remember { mutableStateOf(viewModel.prefs.pagoMovilApiKey) }
    var inputPagoMovilTelefono by remember { mutableStateOf(viewModel.prefs.pagoMovilTelefonoDestino) }
    var inputPagoMovilBanco by remember { mutableStateOf(viewModel.prefs.pagoMovilBanco) }
    var probandoPagoMovil by remember { mutableStateOf(false) }
    var pagoMovilPrueba by remember { mutableStateOf<String?>(null) }
    val isGoogleAuthLoading by viewModel.isGoogleAuthLoading.collectAsStateWithLifecycle()
    val searchMode by viewModel.searchMode.collectAsStateWithLifecycle()
    val lastFirebaseBackupTimestamp by viewModel.lastFirebaseBackupTimestamp.collectAsStateWithLifecycle()
    val lastFirebaseBackupSummary by viewModel.lastFirebaseBackupSummary.collectAsStateWithLifecycle()
    val remoteEncryptedBackupInfo by viewModel.remoteEncryptedBackupInfo.collectAsStateWithLifecycle()
    val isUploadingFirebaseBackup by viewModel.isUploadingFirebaseBackup.collectAsStateWithLifecycle()
    val isRestoringFirebaseBackup by viewModel.isRestoringFirebaseBackup.collectAsStateWithLifecycle()
    var showRestoreGoogleBackupDialog by remember { mutableStateOf(false) }
    var googleRestoreAppendMode by remember { mutableStateOf(false) }
    var showDisableSupabaseOnlyConfirm by remember { mutableStateOf(false) }

    val database = AppDatabase.getDatabase(context)
    val backupManager = remember { BackupManager(context, database) }

    val encryptedExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri: Uri? ->
        uri?.let {
            isProcessingEncrypted = true
            val pass = if (useCustomPassphrase && encryptedPassphrase.isNotBlank()) encryptedPassphrase else viewModel.currentBackupPassphrase()
            viewModel.exportEncryptedBackup(context, it, pass) { success, msg ->
                isProcessingEncrypted = false
                showEncryptedExportDialog = false
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    // Restaurar en modo reemplazo borra el catalogo actual: se confirma antes de aplicarlo.
    var pendingEncryptedReplaceUri by remember { mutableStateOf<Uri?>(null) }
    val runEncryptedImport: (Uri) -> Unit = { uri ->
        isProcessingEncrypted = true
        val pass = if (useCustomPassphrase && encryptedPassphrase.isNotBlank()) encryptedPassphrase else viewModel.currentBackupPassphrase()
        viewModel.importEncryptedBackup(context, uri, importAppendMode, pass) { result ->
            isProcessingEncrypted = false
            showEncryptedImportDialog = false
            Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
        }
    }

    val encryptedImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            if (importAppendMode) runEncryptedImport(it) else pendingEncryptedReplaceUri = it
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        uri?.let {
            scope.launch {
                val success = backupManager.exportToUri(it)
                Toast.makeText(context, if (success) "Copia guardada exitosamente" else "Error al guardar", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let {
            scope.launch {
                val success = backupManager.importFromUri(it)
                Toast.makeText(context, if (success) "Datos restaurados exitosamente" else "Error al restaurar", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Secciones plegables: solo una abierta a la vez. Se recuerda la ultima usada
    // y la primera (Busqueda) queda abierta por defecto para no ver la pantalla vacia.
    // Cada seccion se abre y se cierra por su cuenta: abrir una no cierra las demas.
    var openSections by remember {
        mutableStateOf(
            viewModel.prefs.settingsOpenSection
                .split(',')
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .toSet()
                .ifEmpty { setOf("SEARCH") }
        )
    }
    fun abierta(key: String): Boolean = key in openSections
    val toggleSection: (String) -> Unit = { key ->
        openSections = if (key in openSections) openSections - key else openSections + key
        viewModel.prefs.settingsOpenSection = openSections.joinToString(",")
    }

    pendingEncryptedReplaceUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingEncryptedReplaceUri = null },
            icon = { Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("¿Reemplazar el inventario?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "La copia se va a restaurar en modo reemplazo: se borra el catálogo actual de este teléfono y queda el de la copia. Los clientes, ventas y gastos se conservan. Esto no se puede deshacer."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = uri
                        pendingEncryptedReplaceUri = null
                        runEncryptedImport(target)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Sí, reemplazar") }
            },
            dismissButton = {
                TextButton(onClick = { pendingEncryptedReplaceUri = null }) { Text("Cancelar") }
            }
        )
    }

    if (showDisableSupabaseOnlyConfirm) {
        AlertDialog(
            onDismissRequest = { showDisableSupabaseOnlyConfirm = false },
            icon = { Icon(Icons.Filled.CloudOff, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("¿Apagar el modo Solo Supabase?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Al apagarlo se reactiva la sincronización secundaria con Firestore, que hoy tiene la cuota agotada: las dos nubes vuelven a escribir lo mismo y las subidas pueden fallar. Si solo querés usar Supabase, dejalo activo."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.setSupabaseOnly(false)
                        showDisableSupabaseOnlyConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Sí, apagarlo") }
            },
            dismissButton = {
                TextButton(onClick = { showDisableSupabaseOnlyConfirm = false }) { Text("Cancelar") }
            }
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // --- HEADER WITH NOTIFICATIONS BUBBLE ---
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Perfil de Administrador",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (isAdmin) {
                    Box {
                        IconButton(onClick = { showNotificationsDialog = true }) {
                            Icon(
                                Icons.Filled.Notifications,
                                contentDescription = "Notificaciones",
                                tint = if (systemNotifications.isNotEmpty()) Color(0xFFEF4444) else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        if (systemNotifications.isNotEmpty()) {
                            Badge(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp),
                                containerColor = Color(0xFFEF4444),
                                contentColor = Color.White
                            ) {
                                Text(systemNotifications.size.toString())
                            }
                        }
                    }
                }
            }


        val isFirebaseGoogleActive = !googleAuthUserEmail.isNullOrBlank()
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(
                1.5.dp,
                if (isFirebaseGoogleActive) Color(0xFF0284C7).copy(alpha = 0.55f)
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
            ),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isFirebaseGoogleActive) Color(0xFF0284C7).copy(alpha = 0.12f)
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    border = BorderStroke(
                        1.dp,
                        if (isFirebaseGoogleActive) Color(0xFF0284C7).copy(alpha = 0.35f)
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ResponsiveActionRow(
                        modifier = Modifier.padding(14.dp),
                        breakpoint = 440.dp,
                        stackedActionAlignment = Alignment.Start,
                        content = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    if (isFirebaseGoogleActive) Icons.Filled.CloudDone else Icons.Filled.CloudOff,
                                    contentDescription = "Estado de cuenta Google",
                                    tint = if (isFirebaseGoogleActive) Color(0xFF0284C7) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(26.dp)
                                )
                                Column {
                                    Text(
                                        text = when {
                                            !isFirebaseGoogleActive -> "Cuenta de Google no vinculada"
                                            supabaseOnly -> "Google + Supabase Activo (Tiempo Real)"
                                            else -> "Google Firebase Activo (Cada 20 min)"
                                        },
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (isFirebaseGoogleActive) Color(0xFF0284C7) else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = when {
                                            isFirebaseGoogleActive && !isSupabaseSessionActive ->
                                                "Cuenta: $googleAuthUserEmail · sesión caída, vuelve a conectar Google para sincronizar."
                                            isFirebaseGoogleActive -> "Cuenta: $googleAuthUserEmail"
                                            else -> "Inicia sesión con Google para activar la sincronización y respaldos en la nube."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        },
                        action = {
                            // El boton se muestra cuando no hay sesion viva de Supabase, aunque el correo
                            // siga guardado: asi se puede volver a entrar sin salir de la cuenta.
                            if (!isFirebaseGoogleActive || !isSupabaseSessionActive) {
                                Button(
                                    onClick = {
                                        viewModel.signInWithGoogle(context) { _, msg ->
                                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                        }
                                    },
                                    enabled = !isGoogleAuthLoading,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("settings_google_sign_in_button")
                                ) {
                                    if (isGoogleAuthLoading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Text(
                                            if (isFirebaseGoogleActive) "Volver a conectar Google" else "Conectar Google",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    )
                }

                Text(
                    if (supabaseOnly) {
                        "La sincronización incremental con Supabase está activa en Modo Solo Supabase. Puedes restaurar tu último respaldo cifrado de Google cuando cambies de dispositivo."
                    } else {
                        "Cada 20 minutos se actualiza y sobrescribe el mismo archivo encriptado (AES-256 GCM) en Firebase bajo tu cuenta de Google para mantener todos tus dispositivos sincronizados."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val fbSdf = SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.getDefault())
                        val activeBackupTs = if (supabaseOnly) lastSupabaseBackupTimestamp else lastFirebaseBackupTimestamp
                        val fbTimeText = if (activeBackupTs > 0L) {
                            fbSdf.format(Date(activeBackupTs))
                        } else {
                            "Aún sin respaldo en la nube"
                        }
                        ResponsiveActionRow(
                            breakpoint = 360.dp,
                            verticalSpacing = 2.dp,
                            stackedActionAlignment = Alignment.Start,
                            content = {
                                Text("Último Respaldo Encriptado:", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            },
                            action = {
                                Text(fbTimeText, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF0284C7))
                            }
                        )

                        val remoteSummary = lastFirebaseBackupSummary.ifBlank {
                            remoteEncryptedBackupInfo?.let {
                                "${it.productsCount} prod. • ${it.salesCount} ventas • ${it.deviceModel}"
                            }.orEmpty()
                        }
                        if (remoteSummary.isNotBlank()) {
                            ResponsiveActionRow(
                                breakpoint = 360.dp,
                                verticalSpacing = 2.dp,
                                stackedActionAlignment = Alignment.Start,
                                content = {
                                    Text("Registro en la Nube:", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                },
                                action = {
                                    Text(remoteSummary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                }
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            if (!isFirebaseGoogleActive) {
                                viewModel.signInWithGoogle(context) { success, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    if (success) {
                                        showRestoreGoogleBackupDialog = true
                                    }
                                }
                            } else {
                                showRestoreGoogleBackupDialog = true
                            }
                        },
                        enabled = !isRestoringFirebaseBackup && !isUploadingFirebaseBackup && !isGoogleAuthLoading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("restore_google_backup_button"),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7))
                    ) {
                        if (isRestoringFirebaseBackup) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Recuperando y Sincronizando...", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Recuperar Respaldo de Google y Sincronizar", fontWeight = FontWeight.Bold)
                        }
                    }

                    OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.campoFondo
                        ),
                                                onClick = {
                            if (!isFirebaseGoogleActive) {
                                Toast.makeText(context, "Primero conecta tu cuenta de Google.", Toast.LENGTH_SHORT).show()
                            } else if (supabaseOnly) {
                                isUploadingSupabaseBackup = true
                                viewModel.backupEncryptedToSupabaseNow { _, msg ->
                                    isUploadingSupabaseBackup = false
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                }
                            } else {
                                viewModel.backupEncryptedJsonToFirebaseNow { _, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        enabled = !isUploadingFirebaseBackup && !isUploadingSupabaseBackup && !isRestoringFirebaseBackup && isFirebaseGoogleActive,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("backup_firebase_now_button"),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color(0xFF0284C7).copy(alpha = 0.5f))
                    ) {
                        if (isUploadingFirebaseBackup || isUploadingSupabaseBackup) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (supabaseOnly) "Subiendo respaldo a Supabase..." else "Actualizando respaldo en Firebase...")
                        } else {
                            Icon(Icons.Filled.CloudUpload, contentDescription = null, tint = Color(0xFF0284C7), modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (supabaseOnly) "Respaldar Cifrado en Supabase" else "Actualizar Respaldo Encriptado Ahora",
                                color = Color(0xFF0284C7),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }


        }
            // --- BÚSQUEDA DE PRODUCTOS ---
        SettingsSectionHeader(
            title = "Búsqueda de productos",
            expanded = abierta("SEARCH"),
            onToggle = { toggleSection("SEARCH") }
        )
        if (abierta("SEARCH")) {

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(2.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                    Column {
                        Text(
                            "Cuándo buscar en Facturación e Inventario",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "El tope de resultados es fijo: nunca se pintan más de 20 coincidencias a la vez.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                SearchModeOption(
                    title = "Mientras escribes",
                    subtitle = "Busca solo, con una pausa corta de 0,3 s al dejar de teclear.",
                    selected = searchMode == SEARCH_MODE_LIVE,
                    onSelect = { viewModel.setSearchMode(SEARCH_MODE_LIVE) }
                )
                SearchModeOption(
                    title = "Al terminar de escribir",
                    subtitle = "Busca con la lupa o al dar enter en el teclado.",
                    selected = searchMode == SEARCH_MODE_SUBMIT,
                    onSelect = { viewModel.setSearchMode(SEARCH_MODE_SUBMIT) }
                )
                SearchModeOption(
                    title = "Solo con la lupa",
                    subtitle = "No busca al teclear. Solo al tocar la lupa.",
                    selected = searchMode == SEARCH_MODE_BUTTON,
                    onSelect = { viewModel.setSearchMode(SEARCH_MODE_BUTTON) }
                )
            }
        }

        }
            // --- VISUAL THEME SECTION ---
        SettingsSectionHeader(
            title = "Apariencia y Tema Visual",
            expanded = abierta("THEME"),
            onToggle = { toggleSection("THEME") }
        )
        if (abierta("THEME")) {

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(2.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        if (appTheme == "DARK") Icons.Filled.DarkMode else Icons.Filled.LightMode,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                    Column {
                        Text(
                            "Tema de la Aplicación",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            if (appTheme == "DARK") "Tema Oscuro activo (Azul Marino Plano)" else "Tema Claro activo (Azul Cielo Plano)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = (appTheme == "DARK"),
                        onClick = { viewModel.setAppTheme("DARK") },
                        label = { Text("Tema Oscuro") },
                        leadingIcon = {
                            Icon(
                                Icons.Filled.DarkMode,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )

                    FilterChip(
                        selected = (appTheme == "LIGHT"),
                        onClick = { viewModel.setAppTheme("LIGHT") },
                        label = { Text("Tema Claro") },
                        leadingIcon = {
                            Icon(
                                Icons.Filled.LightMode,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                }
            }
        }

        }
        // --- LICENSE SECTION ---
        SettingsSectionHeader(
            title = "Licencia del Sistema y Capacidades",
            expanded = abierta("LICENSE"),
            onToggle = { toggleSection("LICENSE") }
        )
        if (abierta("LICENSE")) {

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = if (isLicensed) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
            ),
            border = BorderStroke(
                1.dp,
                if (isLicensed) MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                else MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
            )
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ResponsiveActionRow(
                    breakpoint = 440.dp,
                    stackedActionAlignment = Alignment.Start,
                    content = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(
                                if (isLicensed) Icons.Filled.VerifiedUser else Icons.Filled.LockClock,
                                contentDescription = null,
                                tint = if (isLicensed) Color(0xFF059669) else Color(0xFFD97706),
                                modifier = Modifier.size(28.dp)
                            )
                            Column {
                                Text(
                                    text = if (isLicensed) "Licencia Registrada Activa ($licensePlanLabel)"
                                    else if (licenseStatus.equals("DISABLED", true)) "Licencia Desactivada en la nube"
                                    else if (licenseStatus.equals("EXPIRED", true)) "Licencia Vencida ($licensePlanLabel)"
                                    else "Versión Sin Licencia (Límites Activos)",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (isLicensed) Color(0xFF059669) else Color(0xFFD97706)
                                )
                                Text(
                                    text = if (isLicensed) {
                                        val emailSuffix = googleAuthUserEmail?.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
                                        if (licenseExpiryTimestamp > 0L) {
                                            val expStr = java.text.SimpleDateFormat("dd/MM/yyyy", java.util.Locale.getDefault()).format(java.util.Date(licenseExpiryTimestamp))
                                            "Plan: $licensePlanLabel • Vence: $expStr$emailSuffix"
                                        } else "Clave: $licenseKey • Permanente$emailSuffix"
                                    } else {
                                        val emailPrefix = googleAuthUserEmail?.takeIf { it.isNotBlank() }?.let { "$it • " }.orEmpty()
                                        "${emailPrefix}Máximo 10 productos y 5 facturas al día"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    action = {
                        Button(
                            onClick = { showLicenseDialog = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isLicensed) MaterialTheme.colorScheme.primary else Color(0xFFD97706)
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(if (isLicensed) "Gestionar" else "Activar Clave")
                        }
                    }
                )

                val thirtyDaysMs = 30L * 24L * 60L * 60L * 1000L
                val isLicenseCheckStale = lastLicenseServerCheck > 0L &&
                    (System.currentTimeMillis() - lastLicenseServerCheck) > thirtyDaysMs
                if (isLicenseCheckStale) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFFFEF3C7),
                        border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.WifiOff, contentDescription = null, tint = Color(0xFFD97706), modifier = Modifier.size(18.dp))
                            Text(
                                "Llevas más de 30 días sin validar tu licencia en línea. Conéctate a internet y presiona Gestionar → Verificar Licencia.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF92400E)
                            )
                        }
                    }
                }

                OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.campoFondo
                    ),
                                        onClick = { showTermsDialog = true },
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Filled.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Términos y Condiciones de Uso")
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))

                ResponsivePair(
                    breakpoint = 380.dp,
                    horizontalSpacing = 12.dp,
                    verticalSpacing = 8.dp,
                    first = { mod ->
                        Column(modifier = mod) {
                            Text("Capacidad Inventario:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                if (!isLicensed) "${allProducts.size} / 10 productos (Límite Free)"
                                else if (isUnlimitedInventory) "Ilimitado (${allProducts.size} cargados)"
                                else "${allProducts.size} / $customProductLimit productos máx.",
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    },
                    second = { mod ->
                        Column(modifier = mod) {
                            Text("Tope Facturas Diarias:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                if (!isLicensed) "Máximo 5 por día"
                                else if (isUnlimitedDailyInvoices) "Ilimitadas"
                                else "Máx. $customDailyInvoiceLimit por día",
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                )
            }
        }

        }
        SettingsSectionHeader(
            title = "Registro Único de la Empresa (Datos Fiscales)",
            expanded = abierta("COMPANY"),
            onToggle = { toggleSection("COMPANY") }
        )
        if (abierta("COMPANY")) {

        if (!isCompanyRegistered) {
            // Company Registration Form - Immutable Once Created (No Google Sign-In required)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Notice about immutability of Name and RIF
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Text(
                                "Aviso Importante: El Nombre de la empresa y el RIF serán un registro único e inmutable y NO se podrán modificar más adelante. La dirección y el número de teléfono sí podrán ser modificados posteriormente.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedTextField(
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.campoFondo,
                            unfocusedContainerColor = MaterialTheme.campoFondo
                        ),
                                                value = regName,
                        onValueChange = { regName = it; regError = "" },
                        label = { Text("Nombre de la Empresa (Registro Único)") },
                        placeholder = { Text("Ej. Inversiones Comerciales C.A.") },
                        leadingIcon = { Icon(Icons.Filled.Business, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    OutlinedTextField(
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.campoFondo,
                            unfocusedContainerColor = MaterialTheme.campoFondo
                        ),
                                                value = regRif,
                        onValueChange = { regRif = it.uppercase(); regError = "" },
                        label = { Text("RIF / Documento Fiscal (Registro Único)") },
                        placeholder = { Text("Ej. J-12345678-9") },
                        leadingIcon = { Icon(Icons.Filled.Badge, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    OutlinedTextField(
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.campoFondo,
                            unfocusedContainerColor = MaterialTheme.campoFondo
                        ),
                                                value = regPhone,
                        onValueChange = { regPhone = it },
                        label = { Text("Número de Teléfono (Modificable)") },
                        placeholder = { Text("Ej. 0414-1234567") },
                        leadingIcon = { Icon(Icons.Filled.Phone, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    OutlinedTextField(
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.campoFondo,
                            unfocusedContainerColor = MaterialTheme.campoFondo
                        ),
                                                value = regAddress,
                        onValueChange = { regAddress = it },
                        label = { Text("Dirección de la Empresa (Modificable)") },
                        placeholder = { Text("Ej. Av. Bolívar, Local 12") },
                        leadingIcon = { Icon(Icons.Filled.LocationOn, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    if (regError.isNotBlank()) {
                        Text(regError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }

                    Button(
                        onClick = {
                            if (regName.isBlank()) {
                                regError = "El nombre de la empresa no puede estar vacío."
                                return@Button
                            }
                            if (regRif.isBlank()) {
                                regError = "El RIF de la empresa no puede estar vacío."
                                return@Button
                            }
                            val result = viewModel.registerCompany(regName, regRif, regPhone, regAddress)
                            result.onSuccess {
                                Toast.makeText(context, "¡Empresa registrada exitosamente como registro único!", Toast.LENGTH_LONG).show()
                                regError = ""
                            }.onFailure { err ->
                                regError = err.message ?: "Error al registrar la empresa."
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.AppRegistration, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Crear Registro Único de la Empresa")
                    }
                }
            }
        } else {
            // Company is Already Registered: Name and RIF are strictly immutable, Phone and Address are editable
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, Color(0xFF059669).copy(alpha = 0.35f)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF059669).copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, Color(0xFF059669).copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = Color(0xFF059669), modifier = Modifier.size(28.dp))
                            Column {
                                Text(
                                    "Registro Único de la Empresa Activo",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color(0xFF059669)
                                )
                                val linkedAccount = companyGoogleAccount.takeIf { it.isNotBlank() }
                                    ?: if (isGoogleSignedIn) googleAccount else ""
                                Text(
                                    if (linkedAccount.isNotBlank()) "Vinculado a Google: $linkedAccount"
                                    else "Registro local activo (Sin sesión de Google requerida)",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                if (companyRegisteredAt > 0L) {
                                    val dateStr = SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.getDefault()).format(Date(companyRegisteredAt))
                                    Text(
                                        "Fecha de Registro: $dateStr",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    Text(
                        "Datos de la Empresa",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    OutlinedTextField(
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.campoFondo,
                            unfocusedContainerColor = MaterialTheme.campoFondo
                        ),
                                                value = editName,
                        onValueChange = { editName = it },
                        label = { Text("Nombre de la Empresa") },
                        leadingIcon = { Icon(Icons.Filled.Business, contentDescription = null) },
                        trailingIcon = { Icon(Icons.Filled.Edit, contentDescription = "Editable") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    OutlinedTextField(
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.campoFondo,
                            unfocusedContainerColor = MaterialTheme.campoFondo
                        ),
                                                value = editRif,
                        onValueChange = { editRif = it.uppercase() },
                        label = { Text("RIF / Documento Fiscal") },
                        leadingIcon = { Icon(Icons.Filled.Badge, contentDescription = null) },
                        trailingIcon = { Icon(Icons.Filled.Edit, contentDescription = "Editable") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                    Text(
                        "Datos de Contacto Actualizables",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    OutlinedTextField(
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.campoFondo,
                            unfocusedContainerColor = MaterialTheme.campoFondo
                        ),
                                                value = editPhone,
                        onValueChange = { editPhone = it },
                        label = { Text("Teléfono de Contacto") },
                        leadingIcon = { Icon(Icons.Filled.Phone, contentDescription = null) },
                        trailingIcon = { Icon(Icons.Filled.Edit, contentDescription = "Editable") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    OutlinedTextField(
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.campoFondo,
                            unfocusedContainerColor = MaterialTheme.campoFondo
                        ),
                                                value = editAddress,
                        onValueChange = { editAddress = it },
                        label = { Text("Dirección") },
                        leadingIcon = { Icon(Icons.Filled.LocationOn, contentDescription = null) },
                        trailingIcon = { Icon(Icons.Filled.Edit, contentDescription = "Editable") },
                        modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    OutlinedTextField(
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.campoFondo,
                            unfocusedContainerColor = MaterialTheme.campoFondo
                        ),
                                                value = editCashRegisterNumber,
                        onValueChange = { editCashRegisterNumber = it },
                        label = { Text("Número o Nombre de Caja / Terminal") },
                        supportingText = { Text("Se imprimirá en el ticket (ej: 01, Caja 1, Caja Principal)") },
                        leadingIcon = { Icon(Icons.Filled.PointOfSale, contentDescription = null) },
                        trailingIcon = { Icon(Icons.Filled.Edit, contentDescription = "Editable") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Button(
                        onClick = {
                            val res = viewModel.updateCompanyProfile(editName, editRif, editPhone, editAddress)
                            res.onSuccess {
                                viewModel.setCashRegisterNumber(editCashRegisterNumber)
                                Toast.makeText(context, "Datos de la empresa y caja actualizados correctamente", Toast.LENGTH_SHORT).show()
                            }.onFailure { err ->
                                Toast.makeText(context, err.message ?: "Error al actualizar empresa", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Guardar Cambios de la Empresa y Caja")
                    }
                }
            }
        }

        // --- COMPANY LOGO UPLOAD SECTION ---
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Image, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Logo de la Empresa (Imagen)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                }

                Text(
                    "Carga el logo oficial en formato de imagen desde tu dispositivo. Aparecerá en la esquina superior derecha del ticket cuadrado optimizado para enviar por WhatsApp e imágenes de venta.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    val logoFile = remember(storeLogoPath) { if (storeLogoPath.isNotBlank()) File(storeLogoPath) else null }
                    if (logoFile != null && logoFile.exists()) {
                        val logoBitmap = remember(storeLogoPath) {
                            try {
                                BitmapFactory.decodeFile(logoFile.absolutePath)
                            } catch (e: Exception) {
                                null
                            }
                        }
                        if (logoBitmap != null) {
                            Image(
                                bitmap = logoBitmap.asImageBitmap(),
                                contentDescription = "Logo de la Empresa",
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White)
                                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), RoundedCornerShape(12.dp)),
                                contentScale = ContentScale.Fit
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(76.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.BrokenImage, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(76.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Sin Logo", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                logoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (storeLogoPath.isNotBlank()) "Cambiar Logo" else "Cargar Logo (Imagen)")
                        }

                        if (storeLogoPath.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.updateStoreLogo("")
                                    Toast.makeText(context, "Logo eliminado", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Eliminar Logo")
                            }
                        }
                    }
                }
            }
        }

        }
        // --- OPTIONAL MINIMUM FIXED PROFIT PERCENTAGE ---
        if (isAdmin || currentUser?.role == "SUPERVISOR") {
            SettingsSectionHeader(
                title = "Ganancia Mínima Automática (Opcional)",
                expanded = abierta("PROFIT"),
                onToggle = { toggleSection("PROFIT") }
            )
            if (abierta("PROFIT")) {

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(
                    1.dp,
                    if (editMinProfitMarginEnabled) Color(0xFF10B981).copy(alpha = 0.4f)
                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                )
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f).padding(end = 12.dp)
                        ) {
                            Icon(
                                Icons.Filled.TrendingUp,
                                contentDescription = null,
                                tint = if (editMinProfitMarginEnabled) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp)
                            )
                            Column {
                                Text(
                                    "Calcular Precio de Venta Automáticamente",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    "Si está activo, al agregar un producto (manual o por voz) indicando solo el costo, se calculará el precio de venta usando este % mínimo.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = editMinProfitMarginEnabled,
                            onCheckedChange = { enabled ->
                                editMinProfitMarginEnabled = enabled
                                val parsedPct = editMinProfitMarginPercentStr.replace(",", ".").toDoubleOrNull()?.coerceAtLeast(0.0) ?: 30.0
                                viewModel.setMinProfitMarginSettings(enabled = enabled, percent = parsedPct)
                                Toast.makeText(
                                    context,
                                    if (enabled) "Ganancia mínima automática activada ($parsedPct%)" else "Ganancia mínima automática desactivada",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            modifier = Modifier.testTag("settings_min_profit_switch")
                        )
                    }

                    AnimatedVisibility(visible = editMinProfitMarginEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))

                            OutlinedTextField(
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = MaterialTheme.campoFondo,
                                    unfocusedContainerColor = MaterialTheme.campoFondo
                                ),
                                                                value = editMinProfitMarginPercentStr,
                                onValueChange = { editMinProfitMarginPercentStr = it },
                                label = { Text("Porcentaje de Ganancia Fija Mínima (%)") },
                                placeholder = { Text("Ej: 30") },
                                leadingIcon = { Icon(Icons.Filled.Percent, contentDescription = null) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .bringIntoViewOnFocus()
                                    .testTag("settings_min_profit_input")
                            )

                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    "Rápido:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.align(Alignment.CenterVertically)
                                )
                                listOf(15, 20, 30, 40, 50).forEach { pct ->
                                    SuggestionChip(
                                        onClick = { editMinProfitMarginPercentStr = pct.toString() },
                                        label = { Text("$pct%", fontSize = 11.sp) }
                                    )
                                }
                            }

                            val previewPct = editMinProfitMarginPercentStr.replace(",", ".").toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                            val exampleCost = 10.0
                            val exampleSale = exampleCost * (1.0 + previewPct / 100.0)
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFF10B981).copy(alpha = 0.1f),
                                border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.25f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Ejemplo: Si un producto cuesta \$10.00 y el % mínimo es ${String.format("%.1f", previewPct).removeSuffix(".0")}%, el precio de venta sugerido será \$${String.format("%.2f", exampleSale)}.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF047857),
                                    modifier = Modifier.padding(10.dp)
                                )
                            }

                            Button(
                                onClick = {
                                    val parsedPct = editMinProfitMarginPercentStr.replace(",", ".").toDoubleOrNull()
                                    if (parsedPct == null || parsedPct < 0.0) {
                                        Toast.makeText(context, "Ingresa un porcentaje válido (>= 0)", Toast.LENGTH_SHORT).show()
                                    } else {
                                        viewModel.setMinProfitMarginSettings(
                                            enabled = editMinProfitMarginEnabled,
                                            percent = parsedPct
                                        )
                                        Toast.makeText(
                                            context,
                                            "Ganancia mínima automática guardada (${String.format("%.1f", parsedPct).removeSuffix(".0")}%)",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_save_min_profit_button"),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669))
                            ) {
                                Icon(Icons.Filled.Save, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Guardar Ganancia Mínima")
                            }
                        }
                    }
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(2.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
        ) {
            Row(
                modifier = Modifier.padding(16.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Filled.Lock,
                        contentDescription = null,
                        tint = if (editRequirePinToRemoveProduct) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(26.dp)
                    )
                    Column {
                        Text(
                            "Seguridad de Facturación",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            "Solicitar PIN de administrador o supervisor para eliminar un producto o vaciar el carrito antes de cobrar.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = editRequirePinToRemoveProduct,
                    onCheckedChange = { enabled ->
                        editRequirePinToRemoveProduct = enabled
                        viewModel.setRequirePinToRemoveProduct(enabled)
                        Toast.makeText(
                            context,
                            if (enabled) "PIN requerido para eliminar productos activado" else "PIN requerido para eliminar productos desactivado",
                            Toast.LENGTH_SHORT
                        ).show()
                    },
                    modifier = Modifier.testTag("settings_require_pin_switch")
                )
            }
        }

        }
        // --- COMMISSION MANAGEMENT BY CASH REGISTER (ADMIN ONLY) ---
        if (currentUser?.role == "ADMIN" || currentUser?.role == "SUPERVISOR") {
            SettingsSectionHeader(
                title = "Configuración de Comisiones de Venta",
                expanded = abierta("COMMISSIONS"),
                onToggle = { toggleSection("COMMISSIONS") }
            )
            if (abierta("COMMISSIONS")) {

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, Color(0xFF6366F1).copy(alpha = 0.3f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f).padding(end = 12.dp)
                        ) {
                            Icon(Icons.Filled.MonetizationOn, contentDescription = null, tint = Color(0xFF6366F1), modifier = Modifier.size(28.dp))
                            Column {
                                Text("Comisiones en esta Caja / Terminal", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Si está activo, las ventas de productos con comisión generarán ganancia al vendedor en este dispositivo.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = editCashRegisterCommissionEnabled,
                            onCheckedChange = { editCashRegisterCommissionEnabled = it }
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))

                    OutlinedTextField(
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.campoFondo,
                            unfocusedContainerColor = MaterialTheme.campoFondo
                        ),
                                                value = editCommissionEnabledRegisters,
                        onValueChange = { editCommissionEnabledRegisters = it },
                        label = { Text("Cajas Autorizadas para Comisiones") },
                        placeholder = { Text("Ej: 01, 02, Caja 1 (Dejar vacío para habilitar todas)") },
                        supportingText = {
                            Text(
                                "Indica los números o nombres de cajas separados por coma. Si se deja vacío, cualquier caja con el interruptor activo generará comisiones."
                            )
                        },
                        leadingIcon = { Icon(Icons.Filled.PointOfSale, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Button(
                        onClick = {
                            viewModel.setCashRegisterCommissionSettings(
                                enabled = editCashRegisterCommissionEnabled,
                                registers = editCommissionEnabledRegisters
                            )
                            Toast.makeText(context, "Configuración de comisiones por caja guardada", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4F46E5))
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Guardar Reglas de Comisión por Caja")
                    }
                }
            }

            }
            // --- ADMIN THERMAL PRINTER MANAGEMENT (BLE, CLASSIC BT, USB) ---
            val isPrinterConfigured = viewModel.isPrinterConfigured()

            SettingsSectionHeader(
                title = "Impresoras Térmicas y Facturación (Bluetooth / USB)",
                expanded = abierta("PRINTERS"),
                onToggle = { toggleSection("PRINTERS") }
            )
            if (abierta("PRINTERS")) {

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = if (isPrinterConfigured) MaterialTheme.colorScheme.surface
                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                ),
                border = BorderStroke(
                    1.dp,
                    if (isPrinterConfigured) Color(0xFF059669).copy(alpha = 0.35f)
                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                ),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ResponsiveActionRow(
                        breakpoint = 440.dp,
                        stackedActionAlignment = Alignment.Start,
                        content = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isPrinterConfigured) Color(0xFF10B981).copy(alpha = 0.15f)
                                    else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            when (currentPrinterConnectionType) {
                                                "USB" -> Icons.Filled.Usb
                                                "BLUETOOTH_CLASSIC" -> Icons.Filled.Bluetooth
                                                else -> Icons.Filled.Print
                                            },
                                            contentDescription = null,
                                            tint = if (isPrinterConfigured) Color(0xFF059669) else MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }
                                Column {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = if (isPrinterConfigured)
                                                currentPrinterName
                                            else
                                                "Ninguna impresora configurada",
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (isPrinterConfigured) Color(0xFF059669) else MaterialTheme.colorScheme.onSurface
                                        )
                                        if (isPrinterConfigured) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = when (currentPrinterConnectionType) {
                                                    "USB" -> Color(0xFF3B82F6).copy(alpha = 0.15f)
                                                    "BLUETOOTH_CLASSIC" -> Color(0xFF8B5CF6).copy(alpha = 0.15f)
                                                    else -> Color(0xFF10B981).copy(alpha = 0.15f)
                                                }
                                            ) {
                                                Text(
                                                    when (currentPrinterConnectionType) {
                                                        "USB" -> "USB OTG"
                                                        "BLUETOOTH_CLASSIC" -> "BT Clásico"
                                                        else -> "BLE FunPrint"
                                                    },
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = when (currentPrinterConnectionType) {
                                                        "USB" -> Color(0xFF2563EB)
                                                        "BLUETOOTH_CLASSIC" -> Color(0xFF7C3AED)
                                                        else -> Color(0xFF059669)
                                                    },
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = if (isPrinterConfigured) {
                                            val idStr = if (currentPrinterConnectionType == "USB") "VID: $currentUsbVid" else currentPrinterMac
                                            "Dispositivo: $idStr • Formato: $currentPrinterPaperWidth"
                                        } else {
                                            "Compatible con USB OTG, Bluetooth Clásico (ESC/POS) y Mini BLE (MX06/C9)"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        },
                        action = {
                            if (isPrinterConfigured) {
                                OutlinedButton(
                                    onClick = {
                                        viewModel.unlinkPrinter()
                                        Toast.makeText(context, "Impresora desvinculada del sistema", Toast.LENGTH_SHORT).show()
                                    },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Desvincular")
                                }
                            }
                        }
                    )

                    // Formato de Papel Térmico rápido
                    ResponsiveActionRow(
                        breakpoint = 380.dp,
                        verticalSpacing = 6.dp,
                        stackedActionAlignment = Alignment.Start,
                        content = {
                            Text(
                                "Ancho de papel de la factura:",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                        },
                        action = {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
colors = FilterChipDefaults.filterChipColors(
                                        containerColor = MaterialTheme.campoFondo,
                                        labelColor = MaterialTheme.colorScheme.onSurface,
                                        iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                                                        selected = currentPrinterPaperWidth == "58mm",
                                    onClick = { viewModel.setPrinterPaperWidth("58mm") },
                                    label = { Text("58 mm", fontSize = 11.sp) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                )
                                FilterChip(
colors = FilterChipDefaults.filterChipColors(
                                        containerColor = MaterialTheme.campoFondo,
                                        labelColor = MaterialTheme.colorScheme.onSurface,
                                        iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                                                        selected = currentPrinterPaperWidth == "80mm",
                                    onClick = { viewModel.setPrinterPaperWidth("80mm") },
                                    label = { Text("80 mm", fontSize = 11.sp) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                )
                            }
                        }
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { showPrinterScanDialog = true },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.Print, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (isPrinterConfigured) "Cambiar / Gestionar Impresora" else "Vincular Impresora (BT / USB)")
                        }

                        if (isPrinterConfigured) {
                            FilledTonalButton(
                                onClick = {
                                    viewModel.printTestTicket(
                                        context = context,
                                        onResult = { success, msg ->
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Prueba Térmica")
                            }

                            OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = MaterialTheme.campoFondo
                                ),
                                                                onClick = {
                                    trazaFiscal = "Consultando la impresora..."
                                    viewModel.probarImpresoraFiscal(context) { texto ->
                                        trazaFiscal = texto
                                    }
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Filled.AccountBalance, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Prueba Fiscal")
                            }
                        }
                    }
                }
            }

            if (trazaFiscal != null) {
                AlertDialog(
                    onDismissRequest = { trazaFiscal = null },
                    title = { Text("Respuesta de la impresora fiscal", fontWeight = FontWeight.Bold) },
                    text = {
                        Text(
                            trazaFiscal.orEmpty(),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { trazaFiscal = null }) { Text("Cerrar") }
                    }
                )
            }

            // --- MEDIOS DE PAGO DE LA IMPRESORA FISCAL ---
            if (viewModel.prefs.isFiscalPrinter) {
                var mediosDraft by remember { mutableStateOf(viewModel.prefs.fiscalMediosPago) }
                val medios = com.example.fiscal.MediosPagoHka.desde(mediosDraft)
                Card(
                    modifier = Modifier.fillMaxWidth().testTag("fiscal_medios_pago"),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.35f))
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Medios de pago de la impresora",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Cada forma de pago de la app va a un medio de la impresora, en este orden: " +
                                com.example.fiscal.MediosPagoHka.orden.joinToString(", ") +
                                ". Dejalo vacío para usar los de fábrica (01 a 09). Si la impresora está programada distinto, escribí los números separados por coma.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = mediosDraft,
                            onValueChange = {
                                mediosDraft = it
                                viewModel.prefs.fiscalMediosPago = it
                            },
                            label = { Text("Números de medio (01,02,03,…)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("fiscal_medios_pago_campo"),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.campoFondo,
                                unfocusedContainerColor = MaterialTheme.campoFondo
                            )
                        )
                        Text(
                            com.example.fiscal.MediosPagoHka.descripcion(medios),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            }
            // --- ASISTENTE OLI & IA ADAPTATIVA ---
            val isLearningEnabled by viewModel.isGeminiLearningAiEnabled.collectAsStateWithLifecycle()
            val aiLearnedRules by viewModel.aiLearnedRules.collectAsStateWithLifecycle()
            val customApiKey by viewModel.geminiCustomApiKey.collectAsStateWithLifecycle()
            var apiKeyDraft by remember { mutableStateOf(customApiKey) }
            var apiKeySaved by remember { mutableStateOf(false) }
            var isLearningRulesExpanded by remember { mutableStateOf(false) }
            var selectedRuleIdsForDeletion by remember { mutableStateOf(setOf<String>()) }
            var showClearLearningMemoryDialog by remember { mutableStateOf(false) }

            LaunchedEffect(aiLearnedRules) {
                val activeIds = aiLearnedRules.map { it.id }.toSet()
                selectedRuleIdsForDeletion = selectedRuleIdsForDeletion.intersect(activeIds)
            }

            val divisasPct by viewModel.divisasDiscountPct.collectAsStateWithLifecycle()
            var divisasDraft by remember(divisasPct) {
                mutableStateOf(
                    if (divisasPct % 1.0 == 0.0) divisasPct.toInt().toString()
                    else String.format(Locale.US, "%.2f", divisasPct)
                )
            }

            SettingsSectionHeader(
                title = "Descuento por pago en divisas",
                expanded = abierta("DIVISAS"),
                onToggle = { toggleSection("DIVISAS") }
            )
            if (abierta("DIVISAS")) {

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Se resta del total cuando el cliente paga en divisas. Es distinto del IGTF (3%), que es un impuesto y se suma. Dejalo en 0 para no descontar.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.campoFondo,
                            unfocusedContainerColor = MaterialTheme.campoFondo
                        ),
                                                value = divisasDraft,
                        onValueChange = { divisasDraft = it },
                        label = { Text("Porcentaje (%)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val pct = divisasDraft.replace(",", ".").toDoubleOrNull()?.coerceIn(0.0, 100.0) ?: 0.0
                            viewModel.setDivisasDiscountPct(pct)
                        }) {
                            Text("Guardar")
                        }
                        OutlinedButton(onClick = {
                                                        divisasDraft = "0"
                            viewModel.setDivisasDiscountPct(0.0)
                        }) {
                            Text("Sin descuento")
                        }
                    }
                }
            }

            }
            SettingsSectionHeader(
                title = "Métodos de pago del cobro",
                expanded = abierta("PAGOS"),
                onToggle = { toggleSection("PAGOS") }
            )
            if (abierta("PAGOS")) {

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "En el cobro solo aparecen los métodos que estén prendidos. Si apagás uno, esa venta no se puede cobrar por ahí y las ventas viejas que lo usaron se siguen viendo igual en el historial y en los reportes.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FilaMetodoPago(
                        titulo = "Efectivo en divisas",
                        detalle = "Pago en dólares en efectivo. Lleva el 3% de IGTF y el descuento por divisas si está configurado.",
                        activo = metodosPago.divisas,
                        onCambio = { viewModel.setMetodoPagoHabilitado(MetodosPagoHabilitados.DIVISAS, it) }
                    )
                    FilaMetodoPago(
                        titulo = "Efectivo Bs",
                        detalle = "Billetes en bolívares. Va aparte del efectivo en divisas.",
                        activo = metodosPago.efectivoBs,
                        onCambio = { viewModel.setMetodoPagoHabilitado(MetodosPagoHabilitados.EFECTIVO_BS, it) }
                    )
                    FilaMetodoPago(
                        titulo = "Punto de venta / tarjeta",
                        detalle = "Cobro con el punto de venta en bolívares.",
                        activo = metodosPago.punto,
                        onCambio = { viewModel.setMetodoPagoHabilitado(MetodosPagoHabilitados.PUNTO, it) }
                    )
                    FilaMetodoPago(
                        titulo = "Biopago",
                        detalle = "Débito con huella por el punto de venta, en bolívares. Va aparte del punto común.",
                        activo = metodosPago.biopago,
                        onCambio = { viewModel.setMetodoPagoHabilitado(MetodosPagoHabilitados.BIOPAGO, it) }
                    )
                    FilaMetodoPago(
                        titulo = "Divisas electrónicas",
                        detalle = "Dólares que entran por transferencia o zinli, no en efectivo.",
                        activo = metodosPago.divisasElectronicas,
                        onCambio = { viewModel.setMetodoPagoHabilitado(MetodosPagoHabilitados.DIVISAS_ELECTRONICAS, it) }
                    )
                    FilaMetodoPago(
                        titulo = "Pago móvil",
                        detalle = "Transferencia por pago móvil en bolívares, con la verificación del banco si está configurada.",
                        activo = metodosPago.pagoMovil,
                        onCambio = { viewModel.setMetodoPagoHabilitado(MetodosPagoHabilitados.PAGO_MOVIL, it) }
                    )
                    FilaMetodoPago(
                        titulo = "Cashea",
                        detalle = "Pago con Cashea en dólares. Apagalo si tu negocio no trabaja con Cashea.",
                        activo = metodosPago.cashea,
                        onCambio = { viewModel.setMetodoPagoHabilitado(MetodosPagoHabilitados.CASHEA, it) }
                    )
                    FilaMetodoPago(
                        titulo = "Crédito / cuenta por cobrar",
                        detalle = "Venta a crédito: queda pendiente de cobro con su fecha de vencimiento.",
                        activo = metodosPago.credito,
                        onCambio = { viewModel.setMetodoPagoHabilitado(MetodosPagoHabilitados.CREDITO, it) }
                    )
                }
            }

            }
            SettingsSectionHeader(
                title = "Garantía de productos",
                expanded = abierta("GARANTIA"),
                onToggle = { toggleSection("GARANTIA") }
            )
            if (abierta("GARANTIA")) {

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Filled.Verified,
                                contentDescription = null,
                                tint = if (ofrecerGarantia) Color(0xFF059669) else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp)
                            )
                            Column {
                                Text(
                                    text = if (ofrecerGarantia) "Ofrecer garantía (Activada)" else "Ofrecer garantía (Desactivada)",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (ofrecerGarantia) Color(0xFF059669) else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Con esto activo, al cobrar cada producto lleva su casilla de garantía y la duración. " +
                                        "Apagado, el cobro queda como está y no se imprime nada de garantía.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = ofrecerGarantia,
                            onCheckedChange = {
                                viewModel.setOfrecerGarantia(it)
                                Toast.makeText(
                                    context,
                                    if (it) "Garantía activada: aparece en el cobro" else "Garantía desactivada",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        )
                    }
                    Text(
                        "La garantía sale impresa en el ticket térmico y en el PDF de la factura, con la duración y la fecha de vencimiento. " +
                            "El vencimiento se cuenta desde el momento de la venta.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            }
            SettingsSectionHeader(
                title = "Asistente Conversacional (Oli)",
                expanded = abierta("ASSISTANT"),
                onToggle = { toggleSection("ASSISTANT") }
            )
            if (abierta("ASSISTANT")) {

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, Color(0xFF6366F1).copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF4F46E5).copy(alpha = 0.2f),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = Color(0xFF818CF8),
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Asistente Comercial Oli",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                "Versiones activas: Gemini 3.5 Flash Lite y Live",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                Icons.Filled.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Oli utiliza aprendizaje adaptativo local para memorizar correcciones de inventario, márgenes de ganancia, datos de tu tienda, sinónimos, consultas repetidas y hábitos de facturación, generando un filtro previo por palabras clave antes de consultar a Gemini.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    // Clave propia de Gemini: la app puede traer una de fabrica; si no,
                    // el usuario pega la suya y queda guardada solo en este equipo.
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "Clave de Gemini (opcional)",
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "Solo si el asistente dice que no esta configurado: pega aca tu clave de Google AI Studio. Se guarda en este equipo y no se sincroniza.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = if (customApiKey.isNotBlank()) "Usando una clave propia en este equipo." else "Usando la clave de fabrica de la app.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            OutlinedTextField(
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = MaterialTheme.campoFondo,
                                    unfocusedContainerColor = MaterialTheme.campoFondo
                                ),
                                                                value = apiKeyDraft,
                                onValueChange = { apiKeyDraft = it; apiKeySaved = false },
                                label = { Text("Clave de API") },
                                placeholder = { Text("AIza...") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = {
                                    viewModel.setGeminiCustomApiKey(apiKeyDraft)
                                    apiKeySaved = true
                                }) {
                                    Text("Guardar clave")
                                }
                                OutlinedButton(onClick = {
                                                                        apiKeyDraft = ""
                                    viewModel.setGeminiCustomApiKey("")
                                    apiKeySaved = true
                                }) {
                                    Text("Volver a la de fabrica")
                                }
                            }
                            if (apiKeySaved) {
                                Text(
                                    "Clave guardada. Cierra y vuelve a abrir el asistente.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    // IA de Aprendizaje Adaptativo Switch + Botón Limpiar Memoria + Desplegable de Reglas
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isLearningEnabled) Color(0xFF6366F1).copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isLearningEnabled) Color(0xFF6366F1).copy(alpha = 0.4f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.AutoAwesome,
                                            contentDescription = null,
                                            tint = if (isLearningEnabled) Color(0xFF6366F1) else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            "IA de Aprendizaje Adaptativo",
                                            fontWeight = FontWeight.Bold,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = if (isLearningEnabled) Color(0xFF4F46E5) else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        "Guarda patrones locales, correcciones de nombres, márgenes, datos de tienda, sinónimos y uso de facturación para pre-filtrar consultas con palabras clave y ahorrar tokens.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Switch(
                                    checked = isLearningEnabled,
                                    onCheckedChange = { viewModel.setGeminiLearningAiEnabled(it) },
                                    modifier = Modifier.testTag("ai_learning_toggle_switch"),
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = Color.White,
                                        checkedTrackColor = Color(0xFF6366F1)
                                    )
                                )
                            }

                            // Botón junto al aprendizaje IA: Limpiar memoria + Toggle lista desplegable
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { showClearLearningMemoryDialog = true },
                                    enabled = aiLearnedRules.isNotEmpty(),
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("ai_learning_clear_button"),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    ),
                                    border = BorderStroke(
                                        1.dp,
                                        if (aiLearnedRules.isNotEmpty()) MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
                                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                                    )
                                ) {
                                    Icon(
                                        Icons.Filled.DeleteSweep,
                                        contentDescription = "Limpiar memoria de aprendizaje",
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Limpiar memoria")
                                }

                                OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = MaterialTheme.campoFondo
                                    ),
                                                                        onClick = { isLearningRulesExpanded = !isLearningRulesExpanded },
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("ai_learning_rules_dropdown"),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        Color(0xFF6366F1).copy(alpha = 0.45f)
                                    )
                                ) {
                                    Icon(
                                        Icons.Filled.Psychology,
                                        contentDescription = "Ver reglas aprendidas",
                                        tint = Color(0xFF4F46E5),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        "Reglas aprendidas (${aiLearnedRules.size})",
                                        color = Color(0xFF4F46E5)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = if (isLearningRulesExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                        contentDescription = if (isLearningRulesExpanded) "Contraer reglas" else "Desplegar reglas",
                                        tint = Color(0xFF4F46E5),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            AnimatedVisibility(visible = isLearningRulesExpanded) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                                    if (aiLearnedRules.isEmpty()) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = "Aún no hay reglas guardadas. Activa el aprendizaje adaptativo y usa el chat IA, la facturación o edita productos/márgenes/datos de tienda para que Oli genere reglas locales automáticamente.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(12.dp)
                                            )
                                        }
                                    } else {
                                        Text(
                                            "Selecciona manualmente las reglas que la IA haya deducido mal para eliminarlas:",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )

                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            val allSelected = selectedRuleIdsForDeletion.size == aiLearnedRules.size && aiLearnedRules.isNotEmpty()
                                            TextButton(
                                                onClick = {
                                                    selectedRuleIdsForDeletion = if (allSelected) {
                                                        emptySet()
                                                    } else {
                                                        aiLearnedRules.map { it.id }.toSet()
                                                    }
                                                },
                                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                            ) {
                                                Text(if (allSelected) "Deseleccionar todas" else "Seleccionar todas")
                                            }

                                            Button(
                                                onClick = {
                                                    val count = selectedRuleIdsForDeletion.size
                                                    viewModel.deleteAiLearnedRules(selectedRuleIdsForDeletion)
                                                    selectedRuleIdsForDeletion = emptySet()
                                                    Toast.makeText(
                                                        context,
                                                        "Se eliminaron $count regla(s) seleccionadas.",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                },
                                                enabled = selectedRuleIdsForDeletion.isNotEmpty(),
                                                modifier = Modifier
                                                    .defaultMinSize(minHeight = 48.dp)
                                                    .testTag("ai_learning_delete_selected_button"),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = MaterialTheme.colorScheme.error
                                                ),
                                                shape = RoundedCornerShape(10.dp)
                                            ) {
                                                Icon(
                                                    Icons.Filled.DeleteOutline,
                                                    contentDescription = "Eliminar reglas seleccionadas",
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Eliminar marcadas (${selectedRuleIdsForDeletion.size})")
                                            }
                                        }

                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            aiLearnedRules.forEachIndexed { idx, rule ->
                                                val isChecked = rule.id in selectedRuleIdsForDeletion
                                                val badgeColor = when (rule.category) {
                                                    AiRuleCategory.INVENTORY_NAME_CORRECTION -> Color(0xFF0284C7)
                                                    AiRuleCategory.PROFIT_MARGIN -> Color(0xFF059669)
                                                    AiRuleCategory.STORE_FACT -> Color(0xFF7C3AED)
                                                    AiRuleCategory.SYNONYM -> Color(0xFFD97706)
                                                    AiRuleCategory.QUERY_PATTERN -> Color(0xFF4F46E5)
                                                    AiRuleCategory.BILLING_USAGE -> Color(0xFFDB2777)
                                                }
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = if (isChecked) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f)
                                                    else MaterialTheme.colorScheme.surface,
                                                    border = BorderStroke(
                                                        1.dp,
                                                        if (isChecked) MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
                                                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                                                    ),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .clickable {
                                                            selectedRuleIdsForDeletion = if (isChecked) {
                                                                selectedRuleIdsForDeletion - rule.id
                                                            } else {
                                                                selectedRuleIdsForDeletion + rule.id
                                                            }
                                                        }
                                                        .testTag("ai_learning_rule_item_$idx")
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .defaultMinSize(minHeight = 56.dp)
                                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Checkbox(
                                                            checked = isChecked,
                                                            onCheckedChange = { checked ->
                                                                selectedRuleIdsForDeletion = if (checked) {
                                                                    selectedRuleIdsForDeletion + rule.id
                                                                } else {
                                                                    selectedRuleIdsForDeletion - rule.id
                                                                }
                                                            },
                                                            modifier = Modifier.testTag("ai_learning_rule_checkbox_$idx")
                                                        )
                                                        Column(
                                                            modifier = Modifier.weight(1f),
                                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                                        ) {
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                            ) {
                                                                Surface(
                                                                    shape = RoundedCornerShape(6.dp),
                                                                    color = badgeColor.copy(alpha = 0.14f)
                                                                ) {
                                                                    Text(
                                                                        text = rule.category.displayName,
                                                                        style = MaterialTheme.typography.labelSmall,
                                                                        fontWeight = FontWeight.SemiBold,
                                                                        color = badgeColor,
                                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                                    )
                                                                }
                                                                if (rule.hitCount > 1) {
                                                                    Surface(
                                                                        shape = RoundedCornerShape(6.dp),
                                                                        color = MaterialTheme.colorScheme.secondaryContainer
                                                                    ) {
                                                                        Text(
                                                                            text = "${rule.hitCount}x",
                                                                            style = MaterialTheme.typography.labelSmall,
                                                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                            Text(
                                                                text = rule.detailText,
                                                                style = MaterialTheme.typography.bodySmall,
                                                                fontWeight = FontWeight.Medium,
                                                                color = MaterialTheme.colorScheme.onSurface
                                                            )
                                                            if (rule.keywords.isNotEmpty()) {
                                                                Text(
                                                                    text = "Claves: ${rule.keywords.take(6).joinToString(", ")}",
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis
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
                }
            }

            if (showClearLearningMemoryDialog) {
                KeyboardAwareAlertDialog(
                    onDismissRequest = { showClearLearningMemoryDialog = false },
                    icon = { Icon(Icons.Filled.DeleteSweep, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    title = { Text("Limpiar Memoria de Aprendizaje", fontWeight = FontWeight.Bold) },
                    text = {
                        Text(
                            "Se eliminarán todas las ${aiLearnedRules.size} regla(s) aprendidas localmente (correcciones de inventario, márgenes, datos de tienda, sinónimos, patrones y estadísticas de facturación). ¿Deseas continuar?"
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                viewModel.clearAiLearningMemory()
                                selectedRuleIdsForDeletion = emptySet()
                                showClearLearningMemoryDialog = false
                                Toast.makeText(context, "Memoria de aprendizaje eliminada.", Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.testTag("confirm_clear_ai_memory_button")
                        ) {
                            Text("Limpiar Todo")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showClearLearningMemoryDialog = false }) {
                            Text("Cancelar")
                        }
                    }
                )
            }
            }
        }

        // --- IMPRENTA DIGITAL API (FACTURACIÓN FISCAL PRINCIPAL) ---
        SettingsSectionHeader(
            title = "Imprenta Digital API (Facturación Fiscal Principal)",
            expanded = abierta("IMPRENTA"),
            onToggle = { toggleSection("IMPRENTA") }
        )
        if (abierta("IMPRENTA")) {

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, if (isImprentaDigitalEnabled) Color(0xFF059669).copy(alpha = 0.4f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isImprentaDigitalEnabled) Color(0xFF059669).copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    border = BorderStroke(1.dp, if (isImprentaDigitalEnabled) Color(0xFF059669).copy(alpha = 0.35f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Filled.ReceiptLong,
                                contentDescription = null,
                                tint = if (isImprentaDigitalEnabled) Color(0xFF059669) else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp)
                            )
                            Column {
                                Text(
                                    text = if (isImprentaDigitalEnabled) "Imprenta Digital API (Activa como Principal)" else "Imprenta Digital API (Desactivada)",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isImprentaDigitalEnabled) Color(0xFF059669) else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Emisión automática de facturas y documentos fiscales vía API Postman",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = isImprentaDigitalEnabled,
                            onCheckedChange = {
                                viewModel.setImprentaDigitalEnabled(it)
                                Toast.makeText(context, if (it) "Imprenta Digital API activada como principal" else "Imprenta Digital API desactivada", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
                }

                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = inputImprentaUrl,
                    onValueChange = { inputImprentaUrl = it },
                    label = { Text("URL Base API (Base URL)") },
                    placeholder = { Text("https://mi-imprenta.com/api") },
                    leadingIcon = { Icon(Icons.Filled.Link, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                    shape = RoundedCornerShape(12.dp)
                )

                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = inputImprentaUser,
                    onValueChange = { inputImprentaUser = it },
                    label = { Text("Usuario API") },
                    placeholder = { Text("usuario_api") },
                    leadingIcon = { Icon(Icons.Filled.Person, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                    shape = RoundedCornerShape(12.dp)
                )

                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = inputImprentaPass,
                    onValueChange = { inputImprentaPass = it },
                    label = { Text("Clave API (Contraseña)") },
                    placeholder = { Text("********") },
                    leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                    shape = RoundedCornerShape(12.dp)
                )

                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = inputImprentaFallbackEmail,
                    onValueChange = { inputImprentaFallbackEmail = it },
                    label = { Text("Correo de respaldo del negocio") },
                    placeholder = { Text("facturacion@minegocio.com") },
                    leadingIcon = { Icon(Icons.Filled.Email, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                    shape = RoundedCornerShape(12.dp)
                )
                Text(
                    "Se usa cuando el cliente no tiene correo. La imprenta manda la copia del documento a ese correo.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Numeracion y sucursal: se guardan en la configuracion de la cuenta.
                var numeroDesdeDraft by remember { mutableStateOf(viewModel.prefs.imprentaNumeroDesde) }
                // Si el usuario no lo cargo a mano, el campo sigue solo al ultimo documento que
                // informa la imprenta y se refresca al abrir la pantalla y despues de cada emision.
                val numeroDesdeState by viewModel.numeroDesde.collectAsStateWithLifecycle()
                val numeroDesdeManual by viewModel.numeroDesdeManual.collectAsStateWithLifecycle()
                LaunchedEffect(numeroDesdeState) { numeroDesdeDraft = numeroDesdeState }
                var sucursalDraft by remember { mutableStateOf(viewModel.prefs.imprentaSucursal) }
                ResponsivePair(
                    breakpoint = 380.dp,
                    horizontalSpacing = 10.dp,
                    verticalSpacing = 10.dp,
                    first = { mod ->
                        OutlinedTextField(
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.campoFondo,
                                unfocusedContainerColor = MaterialTheme.campoFondo
                            ),
                            value = numeroDesdeDraft,
                            onValueChange = {
                                numeroDesdeDraft = it.filter { c -> c.isDigit() }.take(12)
                                viewModel.setImprentaNumeroDesde(numeroDesdeDraft)
                            },
                            label = { Text("Número desde el que intentar") },
                            placeholder = { Text("Vacío: sigue a la imprenta") },
                            supportingText = {
                                val origen by viewModel.origenNumeroDesde.collectAsStateWithLifecycle()
                                Text(
                                    when {
                                        numeroDesdeManual || origen == com.example.ui.ORIGEN_MANUAL ->
                                            "Origen: lo cargaste vos. Después de emitir vuelve a seguir a la imprenta."
                                        origen == com.example.ui.ORIGEN_CAJA ->
                                            "Origen: el último documento emitido desde esta caja (era mayor que el de la imprenta)."
                                        else -> "Origen: lo informó la imprenta."
                                    },
                                    fontSize = 10.sp
                                )
                            },
                            singleLine = true,
                            modifier = mod.bringIntoViewOnFocus(),
                            shape = RoundedCornerShape(12.dp)
                        )
                    },
                    second = { mod ->
                        OutlinedTextField(
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.campoFondo,
                                unfocusedContainerColor = MaterialTheme.campoFondo
                            ),
                            value = sucursalDraft,
                            onValueChange = {
                                sucursalDraft = it.take(10)
                                viewModel.setImprentaSucursal(sucursalDraft)
                            },
                            label = { Text("Código de sucursal") },
                            placeholder = { Text("0001") },
                            singleLine = true,
                            modifier = mod.bringIntoViewOnFocus(),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                )
                Text(
                    "El número de arranque se usa solo si es mayor que el último documento que emitió la imprenta. " +
                        "La sucursal viaja en el campo sucursal de la emisión.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                ResponsivePair(
                    breakpoint = 380.dp,
                    horizontalSpacing = 10.dp,
                    verticalSpacing = 10.dp,
                    first = { mod ->
                        Button(
                            onClick = {
                                if (inputImprentaUrl.isBlank() || inputImprentaUser.isBlank()) {
                                    Toast.makeText(context, "Ingrese la URL Base y el Usuario API", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                viewModel.setImprentaDigitalConfig(inputImprentaUrl, inputImprentaUser, inputImprentaPass, inputImprentaFallbackEmail) { success, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                }
                            },
                            modifier = mod.defaultMinSize(minHeight = 48.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Guardar Config")
                        }
                    },
                    second = { mod ->
                        OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.campoFondo
                            ),
                                                        onClick = {
                                isTestingImprenta = true
                                viewModel.testImprentaDigitalAuth { success, msg ->
                                    isTestingImprenta = false
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                }
                            },
                            enabled = !isTestingImprenta,
                            modifier = mod.defaultMinSize(minHeight = 48.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (isTestingImprenta) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.Verified, contentDescription = null, tint = Color(0xFF059669))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Probar conexión")
                        }
                    }
                )

                val salesForImprenta by viewModel.allSales.collectAsStateWithLifecycle()

                // El ultimo numero de control que entrego la imprenta, tal cual quedo guardado en
                // la venta. La consulta previa se saco: devolvia numeros de documento y confundia.
                val ultimaEmitida = remember(salesForImprenta) {
                    salesForImprenta
                        .filter { it.fiscalControlNumber.isNotBlank() }
                        .maxByOrNull { it.fiscalAssignedAt.ifBlank { it.timestamp.toString() } }
                }
                // El ultimo numero ya no se configura a mano: lo informa la imprenta. Se refresca
                // al abrir esta pantalla y despues de cada emision confirmada.
                val ultimoImprenta by viewModel.ultimoNumeroImprenta.collectAsStateWithLifecycle()
                LaunchedEffect(isImprentaDigitalEnabled) {
                    if (isImprentaDigitalEnabled) viewModel.refrescarUltimoNumeroImprenta()
                }
                val errorUltimo by viewModel.errorUltimoNumero.collectAsStateWithLifecycle()
                if (errorUltimo.isNotBlank()) {
                    Text(
                        "No se pudo consultar la imprenta: $errorUltimo. El número del campo queda como estaba.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Text(
                    if (ultimoImprenta.isNotBlank())
                        "Último documento conocido: $ultimoImprenta (el mayor entre la imprenta y esta caja)."
                    else if (ultimaEmitida != null)
                        "Último documento emitido desde esta caja: ${ultimaEmitida.fiscalDocNumber}."
                    else
                        "Último documento conocido: todavía sin dato. Se actualiza al abrir esta pantalla.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // El contador compartido puede quedar adelante de la imprenta (pruebas, reservas
                // sin usar). Este boton lo vuelve a dejar en el numero configurado arriba.
                OutlinedButton(
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.campoFondo
                    ),
                    onClick = {
                        viewModel.reiniciarContadorFiscal { _, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Reiniciar contador compartido")
                }

                // Motivo visible de las pendientes: sin esto, una factura trabada no decia nada.
                val motivoPendiente = remember(salesForImprenta) {
                    salesForImprenta
                        .filter { (it.fiscalStatus == "PENDIENTE" || it.fiscalStatus == "FALLIDA") && it.fiscalErrorMessage.isNotBlank() }
                        .maxByOrNull { it.timestamp }
                        ?.fiscalErrorMessage
                }
                val pendingFiscalInvoicesCount = remember(salesForImprenta) {
                    salesForImprenta.count { it.fiscalStatus == "PENDIENTE" || it.fiscalStatus == "FALLIDA" }
                }
                val isSyncingInvoices by viewModel.isSyncingFiscalInvoices.collectAsStateWithLifecycle()

                if (isImprentaDigitalEnabled) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (pendingFiscalInvoicesCount > 0) Color(0xFFFEF3C7) else Color(0xFFDCFCE7).copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, if (pendingFiscalInvoicesCount > 0) Color(0xFFF59E0B) else Color(0xFF86EFAC)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    if (pendingFiscalInvoicesCount > 0) Icons.Filled.CloudOff else Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    tint = if (pendingFiscalInvoicesCount > 0) Color(0xFFD97706) else Color(0xFF166534),
                                    modifier = Modifier.size(20.dp)
                                )
                                Column {
                                    Text(
                                        if (pendingFiscalInvoicesCount > 0)
                                            "$pendingFiscalInvoicesCount factura(s) en espera de envío fiscal"
                                        else
                                            "Cola de facturas fiscales al día (0 en espera)",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (pendingFiscalInvoicesCount > 0) Color(0xFF92400E) else Color(0xFF166534)
                                    )
                                    Text(
                                        if (pendingFiscalInvoicesCount > 0)
                                            "Si facturaste sin conexión a internet, se enviarán automáticamente al pulsar reintentar."
                                        else
                                            "Todas las facturas emitidas están registradas correctamente.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (pendingFiscalInvoicesCount > 0 && !motivoPendiente.isNullOrBlank()) {
                                        Text(
                                            "Último motivo: ${motivoPendiente.take(160)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }

                            if (pendingFiscalInvoicesCount > 0) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = { viewModel.syncPendingFiscalInvoices(context, includeFailed = true) },
                                    enabled = !isSyncingInvoices,
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD97706)),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(36.dp)
                                ) {
                                    if (isSyncingInvoices) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                                    } else {
                                        Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Reintentar", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }

                // Detalle del ultimo reintento: que paso con cada factura, sin tener que adivinar.
                val detalleReintento by viewModel.detalleReintentoFiscal.collectAsStateWithLifecycle()
                if (detalleReintento.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "Resultado del último reintento:",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        detalleReintento.forEach { linea ->
                            Text(
                                "• $linea",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (linea.contains("Motivo:")) MaterialTheme.colorScheme.error
                                else Color(0xFF166534)
                            )
                        }
                    }
                }
            }
        }


        // --- SUPABASE REALTIME SYNC, OUTBOX & SOLO MODE SECTION ---
        }

        // --- VERIFICACION DE PAGO MOVIL (API CONCILIACION BDV) ---
        SettingsSectionHeader(
            title = "Verificación de pago móvil (BDV)",
            expanded = abierta("PAGOMOVIL"),
            onToggle = { toggleSection("PAGOMOVIL") }
        )
        if (abierta("PAGOMOVIL")) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Phone,
                        contentDescription = null,
                        tint = if (pagoMovilEnabled) Color(0xFF059669) else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp)
                    )
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        Text(
                            if (pagoMovilEnabled) "Verificación de pago móvil (activa)" else "Verificación de pago móvil (desactivada)",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            "Opcional. Al facturar con pago móvil, la app puede consultar el API de Conciliación del banco y confirmar el pago antes de cerrar la venta.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = pagoMovilEnabled,
                        onCheckedChange = {
                            pagoMovilEnabled = it
                            viewModel.setPagoMovilVerificacion(it)
                        }
                    )
                }

                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = inputPagoMovilEndpoint,
                    onValueChange = { inputPagoMovilEndpoint = it },
                    label = { Text("Endpoint del servicio") },
                    placeholder = { Text("https://host:444/getMovement") },
                    leadingIcon = { Icon(Icons.Filled.Link, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = inputPagoMovilApiKey,
                    onValueChange = { inputPagoMovilApiKey = it },
                    label = { Text("API Key (header X-API-Key)") },
                    placeholder = { Text("La que entrega el banco") },
                    leadingIcon = { Icon(Icons.Filled.Key, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = inputPagoMovilTelefono,
                    onValueChange = { inputPagoMovilTelefono = it },
                    label = { Text("Teléfono destino (el del comercio)") },
                    placeholder = { Text("04127141363") },
                    leadingIcon = { Icon(Icons.Filled.Phone, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = inputPagoMovilBanco,
                    onValueChange = { inputPagoMovilBanco = it },
                    label = { Text("Código de banco de origen") },
                    placeholder = { Text("0102 (Banco de Venezuela)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                ResponsivePair(
                    breakpoint = 380.dp,
                    horizontalSpacing = 10.dp,
                    verticalSpacing = 10.dp,
                    first = { mod ->
                        Button(
                            onClick = {
                                viewModel.guardarConfigPagoMovil(
                                    inputPagoMovilEndpoint,
                                    inputPagoMovilApiKey,
                                    inputPagoMovilTelefono,
                                    inputPagoMovilBanco
                                ) { ok, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    if (ok) {
                                        inputPagoMovilEndpoint = viewModel.prefs.pagoMovilEndpoint
                                        inputPagoMovilApiKey = viewModel.prefs.pagoMovilApiKey
                                    }
                                }
                            },
                            modifier = mod.defaultMinSize(minHeight = 48.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Guardar Config")
                        }
                    },
                    second = { mod ->
                        OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.campoFondo
                            ),
                                                        onClick = {
                                probandoPagoMovil = true
                                pagoMovilPrueba = null
                                viewModel.probarPagoMovil { ok, msg ->
                                    probandoPagoMovil = false
                                    pagoMovilPrueba = (if (ok) "OK: " else "ERROR: ") + msg
                                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                }
                            },
                            enabled = !probandoPagoMovil,
                            modifier = mod.defaultMinSize(minHeight = 48.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (probandoPagoMovil) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Filled.Verified, contentDescription = null, tint = Color(0xFF059669))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("Probar conexión")
                        }
                    }
                )

                pagoMovilPrueba?.let { texto ->
                    Text(
                        texto,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (texto.startsWith("OK")) Color(0xFF047857) else Color(0xFFB91C1C)
                    )
                }
                Text(
                    "El manual del banco publica el ambiente de calidad como http://IP:444, pero el servicio contesta por https en ese mismo puerto: la app prueba el endpoint tal cual y, si no llega, reintenta con el otro esquema. Si la consulta falla o no hay internet, la venta NO se bloquea: se avisa que no se pudo verificar.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        }
        SettingsSectionHeader(
            title = "Sincronización Supabase y Respaldos",
            expanded = abierta("SUPABASE"),
            onToggle = { toggleSection("SUPABASE") }
        )
        if (abierta("SUPABASE")) {

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(
                1.dp,
                if (isSupabaseSessionActive) Color(0xFF059669).copy(alpha = 0.4f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
            ),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSupabaseSessionActive) Color(0xFF059669).copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    border = BorderStroke(
                        1.dp,
                        if (isSupabaseSessionActive) Color(0xFF059669).copy(alpha = 0.35f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ResponsiveActionRow(
                        modifier = Modifier.padding(14.dp),
                        breakpoint = 420.dp,
                        stackedActionAlignment = Alignment.Start,
                        content = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    if (isSupabaseSessionActive) Icons.Filled.CloudDone else Icons.Filled.CloudOff,
                                    contentDescription = null,
                                    tint = if (isSupabaseSessionActive) Color(0xFF059669) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(24.dp)
                                )
                                Column {
                                    Text(
                                        text = if (isSupabaseSessionActive) "Sesión Supabase Activa" else "Modo local: NO se está subiendo nada",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (isSupabaseSessionActive) Color(0xFF059669) else MaterialTheme.colorScheme.onSurface
                                    )
                                    val activeMail = supabaseEmail ?: googleAuthUserEmail ?: googleAccount
                                    Text(
                                        text = if (isSupabaseSessionActive) {
                                            if (activeMail.isNotBlank()) "Cuenta: $activeMail" else "Sincronizando con Supabase"
                                        } else if (activeMail.isNotBlank()) {
                                            "Cuenta: $activeMail. Sin sesión del negocio: lo que se venda ahora queda solo en este teléfono."
                                        } else {
                                            "Sin sesión del negocio: lo que se venda queda solo en este teléfono. Entra con el correo y la contraseña de tu negocio para sincronizar entre cajas."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        },
                        action = {
                            if (pendingWritesCount > 0) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0xFFFEF3C7),
                                    border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f))
                                ) {
                                    Text(
                                        text = "$pendingWritesCount en cola",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF92400E),
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    )
                }

                // Bloque 7 toggle: Modo Solo Supabase (Desactivar Firestore)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(
                                "Modo Solo Supabase (Desactivar Firestore)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                if (supabaseOnly) "Activo: Firestore está apagado; solo se lee tu respaldo previo si solicitas restaurarlo."
                                else "Desactivado: Firestore mantiene sincronización secundaria activa.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = supabaseOnly,
                            onCheckedChange = { enabled ->
                                if (enabled) {
                                    viewModel.setSupabaseOnly(true)
                                } else {
                                    showDisableSupabaseOnlyConfirm = true
                                }
                            },
                            modifier = Modifier.testTag("supabase_only_switch")
                        )
                    }
                }

                // Streaming / Device / Outbox Info
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ResponsiveActionRow(
                            breakpoint = 360.dp,
                            verticalSpacing = 2.dp,
                            stackedActionAlignment = Alignment.Start,
                            content = {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Filled.PhonelinkSetup, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                    Text("Dispositivo Registrado:", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            },
                            action = {
                                Text("${android.os.Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${android.os.Build.MODEL}", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                        )

                        ResponsiveActionRow(
                            breakpoint = 360.dp,
                            verticalSpacing = 2.dp,
                            stackedActionAlignment = Alignment.Start,
                            content = {
                                Text("Cambios Pendientes (Outbox):", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            },
                            action = {
                                Text(
                                    if (pendingWritesCount == 0) "Al día (0 pendientes)" else "$pendingWritesCount operación(es) por enviar",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (pendingWritesCount == 0) Color(0xFF059669) else Color(0xFFD97706)
                                )
                            }
                        )

                        val backupSdf = SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.getDefault())
                        val supaTimeStr = if (lastSupabaseBackupTimestamp > 0L) backupSdf.format(Date(lastSupabaseBackupTimestamp)) else "Sin respaldo manual aún"
                        ResponsiveActionRow(
                            breakpoint = 360.dp,
                            verticalSpacing = 2.dp,
                            stackedActionAlignment = Alignment.Start,
                            content = {
                                Text("Respaldo Cifrado Supabase:", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            },
                            action = {
                                Text(supaTimeStr, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            }
                        )
                    }
                }

                ResponsivePair(
                    breakpoint = 380.dp,
                    horizontalSpacing = 10.dp,
                    verticalSpacing = 10.dp,
                    first = { mod ->
                        Button(
                            onClick = {
                                viewModel.syncSupabaseNow { ok, msg ->
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = mod.defaultMinSize(minHeight = 48.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer)
                        ) {
                            Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Sincronizar Ahora", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    },
                    second = { mod ->
                        OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.campoFondo
                            ),
                                                        onClick = { showChangePasswordDialog = true },
                            modifier = mod.defaultMinSize(minHeight = 48.dp),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                        ) {
                            Icon(Icons.Filled.LockReset, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Cambiar Clave Local", fontWeight = FontWeight.SemiBold)
                        }
                    }
                )

                // Cambiar la contraseña de la cuenta del negocio en Supabase.
                // No aparece en cuentas que entran con Google: esas no tienen contraseña en Supabase.
                if (puedeCambiarClaveNube) {
                    OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.campoFondo
                        ),
                                                onClick = { showCambiarClaveNubeDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("abrir_cambiar_clave_nube"),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                    ) {
                        Icon(Icons.Filled.VpnKey, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Cambiar Contraseña de la Nube", fontWeight = FontWeight.SemiBold)
                    }
                }


                ResponsivePair(
                    breakpoint = 380.dp,
                    horizontalSpacing = 10.dp,
                    verticalSpacing = 10.dp,
                    first = { mod ->
                        Button(
                            onClick = { exportLauncher.launch("pos_backup.json") },
                            modifier = mod.defaultMinSize(minHeight = 48.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Exportar Copia")
                        }
                    },
                    second = { mod ->
                        OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.campoFondo
                            ),
                                                        onClick = { importLauncher.launch(arrayOf("application/json")) },
                            modifier = mod.defaultMinSize(minHeight = 48.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Restaurar")
                        }
                    }
                )

                // El respaldo que se sube a Supabase antes no se podia recuperar: este boton lo
                // baja del ultimo guardado y lo restaura igual que el de la nube de Google.
                OutlinedButton(
                    onClick = {
                        viewModel.restoreSupabaseBackup { ok, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("restaurar_desde_supabase"),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                ) {
                    Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Restaurar desde Supabase")
                }
            }
        }

        }
        // --- ENCRYPTED JSON DATA EXPORT / IMPORT SECTION (ADMINISTRATOR PROFILE) ---
        if (isAdmin) {
            SettingsSectionHeader(
                title = "Exportación Segura de Datos Encriptados (Perfil Administrador)",
                expanded = abierta("EXPORT"),
                onToggle = { toggleSection("EXPORT") }
            )
            if (abierta("EXPORT")) {

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.5.dp, Color(0xFF6366F1).copy(alpha = 0.5f)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF4F46E5).copy(alpha = 0.15f),
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Filled.Lock,
                                    contentDescription = null,
                                    tint = Color(0xFF4F46E5),
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                "Archivo Encriptado Anti-Manipulación",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color(0xFF10B981).copy(alpha = 0.15f)
                            ) {
                                Text(
                                    "AES-256 GCM",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF059669),
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Text(
                                "Protege el inventario, facturación, gastos y clientes en un archivo inalterable desde el exterior pero portable entre dispositivos con la app.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = Color(0xFF4F46E5), modifier = Modifier.size(16.dp))
                                Text("Garantías de Seguridad:", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            Text("• Cifrado simétrico AES-256 con modo de autenticación GCM (Tag 128-bit).", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("• Inmodificable: Si alguien edita el archivo externamente, el sistema rechaza la importación automáticamente.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("• Interoperable: Abre y anexa la información en cualquier otro dispositivo con la aplicación.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                "Contraseña de respaldo: " + if (viewModel.backupPassphraseIsSet()) "definida en este teléfono" else "sin definir",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                            Text(
                                "Sin esta contraseña el respaldo no se puede abrir, y no es la misma con la que entras a la app. Guárdala aparte: no se puede recuperar.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedTextField(
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = MaterialTheme.campoFondo,
                                    unfocusedContainerColor = MaterialTheme.campoFondo
                                ),
                                                                value = nuevaClaveRespaldo,
                                onValueChange = { nuevaClaveRespaldo = it },
                                label = { Text("Nueva contraseña de respaldo") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    viewModel.saveBackupPassphrase(nuevaClaveRespaldo) { _, msg ->
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                        nuevaClaveRespaldo = ""
                                    }
                                },
                                enabled = nuevaClaveRespaldo.isNotBlank(),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Guardar contraseña de respaldo", fontSize = 12.sp)
                            }
                        }
                    }

                    ResponsivePair(
                        breakpoint = 400.dp,
                        horizontalSpacing = 10.dp,
                        verticalSpacing = 10.dp,
                        first = { mod ->
                            Button(
                                onClick = {
                                    encryptedPassphrase = ""
                                    useCustomPassphrase = false
                                    showEncryptedExportDialog = true
                                },
                                modifier = mod.defaultMinSize(minHeight = 48.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4F46E5))
                            ) {
                                Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Exportar Encriptado", fontSize = 13.sp)
                            }
                        },
                        second = { mod ->
                            FilledTonalButton(
                                onClick = {
                                    encryptedPassphrase = ""
                                    useCustomPassphrase = false
                                    importAppendMode = true
                                    showEncryptedImportDialog = true
                                },
                                modifier = mod.defaultMinSize(minHeight = 48.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Filled.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Importar / Anexar", fontSize = 13.sp)
                            }
                        }
                    )
                }
            }
            }
        }

        // --- REPORTAR UN ERROR O UNA SUGERENCIA ---
        com.example.ui.components.ReporteErrorCard(viewModel = viewModel)

        // --- INTERFAZ LIGERA ---
        com.example.ui.update.InterfazLigeraCard(viewModel = viewModel)

        // --- ACTUALIZACIONES ---
        com.example.ui.update.ActualizacionesCard(viewModel = viewModel)

        // --- VERSION & SYSTEM STATUS CARD ---
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            ResponsiveActionRow(
                modifier = Modifier.padding(16.dp),
                breakpoint = 380.dp,
                stackedActionAlignment = Alignment.Start,
                content = {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "NOMA Suite",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            "Versión ${com.example.BuildConfig.VERSION_NAME} • Base de Datos v18",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "Esquema de datos optimizado con soporte para cantidades decimales y recetas",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                },
                action = {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF059669).copy(alpha = 0.15f)
                    ) {
                        Text(
                            "ACTUALIZADO",
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = Color(0xFF059669),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            )
        }
        Spacer(modifier = Modifier.height(24.dp))
        }
    }

    // --- DIALOG EXPORTAR DATA ENCRIPTADA ---
    if (showEncryptedExportDialog) {
        val dateStamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.getDefault()).format(Date())
        val defaultFileName = "cajapos_backup_$dateStamp.cajapos"

        KeyboardAwareAlertDialog(
            onDismissRequest = { if (!isProcessingEncrypted) showEncryptedExportDialog = false },
            icon = { Icon(Icons.Filled.EnhancedEncryption, contentDescription = null, tint = Color(0xFF4F46E5)) },
            title = { Text("Exportar Data Encriptada (AES-256)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Se generará un archivo cifrado e inmodificable que contiene todo el inventario, ventas, notas de entrega, clientes y facturación.",
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Archivo: $defaultFileName",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(10.dp)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Personalizar clave de cifrado:", fontSize = 13.sp, modifier = Modifier.weight(1f).padding(end = 8.dp))
                        Switch(
                            checked = useCustomPassphrase,
                            onCheckedChange = { useCustomPassphrase = it }
                        )
                    }

                    if (useCustomPassphrase) {
                        OutlinedTextField(
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.campoFondo,
                                unfocusedContainerColor = MaterialTheme.campoFondo
                            ),
                                                        value = encryptedPassphrase,
                            onValueChange = { encryptedPassphrase = it },
                            label = { Text("Clave / Passphrase personal") },
                            placeholder = { Text("Ej. MiClaveSegura2026") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                            shape = RoundedCornerShape(10.dp)
                        )
                        Text(
                            "Nota: Deberás ingresar esta misma clave en el otro dispositivo para poder desencriptar.",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else {
                        Text(
                            "Se usará la clave maestra del sistema para que cualquier otro dispositivo con la app pueda anexar la data automáticamente.",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    if (isProcessingEncrypted) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Encriptando y empaquetando datos...")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        encryptedExportLauncher.launch(defaultFileName)
                    },
                    enabled = !isProcessingEncrypted,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4F46E5))
                ) {
                    Text("Seleccionar Destino y Guardar")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showEncryptedExportDialog = false },
                    enabled = !isProcessingEncrypted
                ) {
                    Text("Cancelar")
                }
            }
        )
    }

    // --- DIALOG IMPORTAR Y ANEXAR DATA ENCRIPTADA ---
    if (showEncryptedImportDialog) {
        KeyboardAwareAlertDialog(
            onDismissRequest = { if (!isProcessingEncrypted) showEncryptedImportDialog = false },
            icon = { Icon(Icons.Filled.LockOpen, contentDescription = null, tint = Color(0xFF059669)) },
            title = { Text("Importar y Desencriptar Data") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Selecciona un archivo .cajapos o .enc para desencriptar, verificar su autenticidad y agregar los datos a la base local.",
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Text("Modo de Integración:", fontWeight = FontWeight.Bold, fontSize = 13.sp)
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
                                                        selected = importAppendMode,
                            onClick = { importAppendMode = true },
                            label = { Text("Anexar / Sumar") }
                        )
                        FilterChip(
colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.campoFondo,
                                labelColor = MaterialTheme.colorScheme.onSurface,
                                iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                                                        selected = !importAppendMode,
                            onClick = { importAppendMode = false },
                            label = { Text("Sobrescribir Todo") }
                        )
                    }

                    Text(
                        if (importAppendMode)
                            "• Modo Anexar: Conserva tus productos y ventas actuales; agrega los nuevos y suma stock."
                        else
                            "• Modo Sobrescribir: Reemplaza todos los datos locales con los del archivo.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("¿Fue exportado con clave personalizada?:", fontSize = 13.sp, modifier = Modifier.weight(1f).padding(end = 8.dp))
                        Switch(
                            checked = useCustomPassphrase,
                            onCheckedChange = { useCustomPassphrase = it }
                        )
                    }

                    if (useCustomPassphrase) {
                        OutlinedTextField(
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.campoFondo,
                                unfocusedContainerColor = MaterialTheme.campoFondo
                            ),
                                                        value = encryptedPassphrase,
                            onValueChange = { encryptedPassphrase = it },
                            label = { Text("Clave / Passphrase") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().bringIntoViewOnFocus(),
                            shape = RoundedCornerShape(10.dp)
                        )
                    }

                    if (isProcessingEncrypted) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Desencriptando y verificando integridad...")
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        encryptedImportLauncher.launch(arrayOf("*/*"))
                    },
                    enabled = !isProcessingEncrypted,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669))
                ) {
                    Text("Seleccionar Archivo")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showEncryptedImportDialog = false },
                    enabled = !isProcessingEncrypted
                ) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showNotificationsDialog) {
        KeyboardAwareAlertDialog(
            onDismissRequest = { showNotificationsDialog = false },
            icon = { Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = Color(0xFFEF4444)) },
            title = { Text("Notificaciones del Sistema", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (systemNotifications.isEmpty()) {
                        Text("No tienes notificaciones pendientes. Todo está operando normalmente.", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        systemNotifications.forEach { notif ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(
                                    containerColor = when (notif.type) {
                                        com.example.ui.NotificationType.ORDER -> Color(0xFFEFF6FF)
                                        com.example.ui.NotificationType.LOW_STOCK -> Color(0xFFFEF2F2)
                                        com.example.ui.NotificationType.LICENSE_EXPIRY -> Color(0xFFFFF7ED)
                                        com.example.ui.NotificationType.SYSTEM_ALERT -> Color(0xFFEFF6FF)
                                    }
                                ),
                                border = BorderStroke(1.dp, when (notif.type) {
                                    com.example.ui.NotificationType.ORDER -> Color(0xFFBFDBFE)
                                    com.example.ui.NotificationType.LOW_STOCK -> Color(0xFFFECACA)
                                    com.example.ui.NotificationType.LICENSE_EXPIRY -> Color(0xFFFED7AA)
                                    com.example.ui.NotificationType.SYSTEM_ALERT -> Color(0xFFBFDBFE)
                                })
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(
                                            imageVector = when (notif.type) {
                                                com.example.ui.NotificationType.ORDER -> Icons.Filled.ShoppingBag
                                                com.example.ui.NotificationType.LOW_STOCK -> Icons.Filled.Inventory
                                                com.example.ui.NotificationType.LICENSE_EXPIRY -> Icons.Filled.VpnKey
                                                com.example.ui.NotificationType.SYSTEM_ALERT -> Icons.Filled.Warning
                                            },
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                            tint = when (notif.type) {
                                                com.example.ui.NotificationType.ORDER -> Color(0xFF1D4ED8)
                                                com.example.ui.NotificationType.LOW_STOCK -> Color(0xFFDC2626)
                                                com.example.ui.NotificationType.LICENSE_EXPIRY -> Color(0xFFD97706)
                                                com.example.ui.NotificationType.SYSTEM_ALERT -> Color(0xFF2563EB)
                                            }
                                        )
                                        Text(notif.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(notif.message, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showNotificationsDialog = false }) {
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

    if (showPrinterScanDialog) {
        PrinterScanDialog(
            viewModel = viewModel,
            onDismiss = { showPrinterScanDialog = false }
        )
    }

    if (showChangePasswordDialog) {
        ChangePasswordDialog(
            viewModel = viewModel,
            onDismissRequest = { showChangePasswordDialog = false }
        )
    }

    if (showCambiarClaveNubeDialog) {
        CambiarClaveNubeDialog(
            viewModel = viewModel,
            onDismissRequest = { showCambiarClaveNubeDialog = false }
        )
    }

    if (showRestoreGoogleBackupDialog) {
        KeyboardAwareAlertDialog(
            onDismissRequest = { if (!isRestoringFirebaseBackup) showRestoreGoogleBackupDialog = false },
            icon = { Icon(Icons.Filled.CloudDownload, contentDescription = null, tint = Color(0xFF0284C7)) },
            title = { Text("Recuperar Respaldo de Google", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Se descargará el último respaldo encriptado desde la nube de Google para la cuenta ${googleAuthUserEmail.orEmpty()}, se verificará su integridad AES-256 GCM y se sincronizará este dispositivo.",
                        style = MaterialTheme.typography.bodyMedium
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
                                                        selected = !googleRestoreAppendMode,
                            onClick = { googleRestoreAppendMode = false },
                            label = { Text("Sincronizar Exacto") }
                        )
                        FilterChip(
colors = FilterChipDefaults.filterChipColors(
                                containerColor = MaterialTheme.campoFondo,
                                labelColor = MaterialTheme.colorScheme.onSurface,
                                iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                                                        selected = googleRestoreAppendMode,
                            onClick = { googleRestoreAppendMode = true },
                            label = { Text("Fusionar Nuevos") }
                        )
                    }

                    Text(
                        if (!googleRestoreAppendMode)
                            "• Actualiza precios/stock existentes desde la nube y agrega ventas, clientes y facturas faltantes sin duplicar."
                        else
                            "• Mantiene tus datos locales actuales e incorpora registros faltantes desde el respaldo de la nube.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRestoreGoogleBackupDialog = false
                        viewModel.restoreGoogleFirebaseBackupAndSync(appendMode = googleRestoreAppendMode) { _, msg ->
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0284C7)),
                    modifier = Modifier.testTag("confirm_restore_google_backup_button")
                ) {
                    Text("Recuperar y Sincronizar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreGoogleBackupDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showTermsDialog) {
        TermsAndConditionsDialog(onDismiss = { showTermsDialog = false })
    }
}

@Composable
fun TermsAndConditionsDialog(onDismiss: () -> Unit) {
    KeyboardAwareAlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Gavel, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Términos y Condiciones de Uso", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Cerrar")
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    "Bienvenido a NOMA Suite. Al utilizar nuestra aplicación, usted acepta los siguientes términos y condiciones oficiales de uso y operación:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                TermSection(
                    title = "1. Acceso a la Cuenta de Google y Almacenamiento de Datos",
                    body = "La aplicación accede de manera segura a su cuenta de Google (a través de Credential Manager) para la autenticación de usuarios y el almacenamiento o respaldo sincronizado de los datos comerciales en la nube (Supabase / Google Cloud), garantizando la integridad y respaldo de su información."
                )

                TermSection(
                    title = "2. Facturación Digital y Validez Legal",
                    body = "El uso del sistema de facturación digital está sujeto a la legislación tributaria aplicable. **Hoy las facturas fiscales se emiten únicamente con un usuario y una API de Imprenta Digital activos. La emisión por impresora fiscal física todavía no está implementada.** Sin imprenta digital activa, la app emite tickets de control interno, presupuestos o notas de entrega."
                )

                TermSection(
                    title = "3. Límites de Planes y Licencias",
                    body = "El uso y las capacidades operativas del sistema (inventario de artículos, número de movimientos diarios que abarca facturas, notas de entrega y presupuestos, y cantidad máxima de dispositivos simultáneos permitidos) están estrictamente limitados según el nivel del plan o licencia elegido y contratado por el usuario."
                )

                TermSection(
                    title = "4. Incumplimiento de Pagos y Bloqueo de Facturación Fiscal",
                    body = "El incumplimiento con los pagos correspondientes o la expiración de la licencia **bloquea totalmente la emisión de nuevas facturas fiscales y transacciones operativas**, restringiendo el acceso exclusivamente a la consulta y **exportación de libros contables, reportes y facturas emitidas** previamente."
                )
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text("Entendido y Aceptado")
            }
        }
    )
}

@Composable
private fun TermSection(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun SearchModeOption(
    title: String,
    subtitle: String,
    selected: Boolean,
    onSelect: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SettingsSectionHeader(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (expanded) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
        else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.primary.copy(alpha = if (expanded) 0.45f else 0.2f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (expanded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = if (expanded) "Cerrar sección" else "Abrir sección",
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

/** Una fila de la lista de métodos de pago: nombre, para qué sirve y su interruptor. */
@Composable
private fun FilaMetodoPago(
    titulo: String,
    detalle: String,
    activo: Boolean,
    onCambio: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                titulo,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.bodyMedium,
                color = if (activo) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                detalle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = activo, onCheckedChange = onCambio)
    }
}
