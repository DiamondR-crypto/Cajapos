package com.example.ui.catalog

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.ui.theme.campoFondo
import com.example.assistant.AssistantGate
import com.example.data.local.PreferencesManager
import com.example.data.local.Product
import com.example.data.remote.*
import com.example.data.repository.CatalogoRepository
import com.example.ui.PosViewModel
import com.example.ui.components.AvisoFotoNoTomadaDialog
import com.example.utils.CurrencyMath
import com.example.utils.PurchaseInvoiceOcrScanner
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class CatalogTab(val label: String) {
    CATALOGO("Catálogo"),
    TASA("Tasa"),
    VISTA_PREVIA("Vista previa"),
    CONEXION("Conexión")
}

@Composable
fun CatalogScreen(
    viewModel: PosViewModel,
    catalogLabel: String
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { PreferencesManager(context) }
    val repository = remember { CatalogoRepository(context, prefs) }

    val allProducts by viewModel.allProducts.collectAsStateWithLifecycle()
    val bcvRate by viewModel.bcvRate.collectAsStateWithLifecycle()
    val storeName by viewModel.storeName.collectAsStateWithLifecycle()
    val storePhone by viewModel.storePhone.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val isMasterAccount by viewModel.isMasterAccount.collectAsStateWithLifecycle()

    // Tope de productos publicados que trae la licencia (0 = sin límite).
    val catalogProductLimit by viewModel.catalogProductLimit.collectAsStateWithLifecycle()

    val canEditRateManually = remember(currentUser, isMasterAccount) {
        AssistantGate.isAdminOrMaster(currentUser?.role, isMasterAccount)
    }

    var checkingSession by remember { mutableStateOf(true) }
    var negocio by remember { mutableStateOf<NegocioCatalogo?>(null) }
    var sessionWithoutBusiness by remember { mutableStateOf(false) }
    var remoteProducts by remember { mutableStateOf<List<ProductoCatalogo>>(emptyList()) }
    var draft by remember { mutableStateOf(repository.readDraft()) }
    var pendingPhotos by remember { mutableStateOf(repository.readPendingPhotos()) }
    var pendingOps by remember { mutableStateOf(repository.readPendingOps()) }

    var activeTab by remember { mutableStateOf(CatalogTab.CATALOGO) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("Todas") }
    var isBusy by remember { mutableStateOf(false) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var rateWarning by remember { mutableStateOf<String?>(null) }
    var isRefreshingRate by remember { mutableStateOf(false) }

    var showPlanDialog by remember { mutableStateOf(false) }
    var currentPlan by remember { mutableStateOf<CatalogoSyncPlan?>(null) }
    var convertVesToUsd by remember { mutableStateOf(true) }

    var productForPhoto by remember { mutableStateOf<Product?>(null) }
    var showPhotoChoiceDialog by remember { mutableStateOf(false) }
    var cropBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var avisoCamaraFallida by remember { mutableStateOf(false) }
    var productToDelete by remember { mutableStateOf<Pair<Product, ProductoCatalogo>?>(null) }

    fun refreshRemoteData(target: NegocioCatalogo, rebuildIndexIfMissing: Boolean = true) {
        scope.launch {
            isBusy = true
            val res = repository.listarProductos(target.id)
            res.onSuccess { list ->
                remoteProducts = list
                draft = repository.readDraft()
                pendingPhotos = repository.readPendingPhotos()
                pendingOps = repository.readPendingOps()
                if (rebuildIndexIfMissing) {
                    repository.asegurarIndiceFirestore(target, list)
                }
            }.onFailure { err ->
                statusBanner = err.localizedMessage
            }
            isBusy = false
        }
    }

    fun checkBcvThrottleOnOpen() {
        val lastMs = prefs.lastBcvAutoUpdateTimestamp
        val now = System.currentTimeMillis()
        if (now - lastMs > 30L * 60L * 1000L) {
            isRefreshingRate = true
            val prevRate = bcvRate
            viewModel.forceVerifyBcvRateOnEntry(context)
            scope.launch {
                kotlinx.coroutines.delay(1500L)
                isRefreshingRate = false
                if (prefs.lastBcvAutoUpdateTimestamp == lastMs && prevRate > 0.0) {
                    val dateStr = if (lastMs > 0L) {
                        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(lastMs))
                    } else "última guardada"
                    rateWarning = "Sin conexión: mostrando la tasa del $dateStr"
                } else {
                    rateWarning = null
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        checkBcvThrottleOnOpen()
        val loaded = repository.supabase.cargarSesionGuardada()
        val session = if (loaded) repository.supabase.sesionActual() else repository.supabase.sesionActual()
        if (session == null) {
            checkingSession = false
            return@LaunchedEffect
        }
        val bizRes = repository.buscarNegocioDelDueno()
        bizRes.onSuccess { found ->
            if (found != null) {
                negocio = found
                sessionWithoutBusiness = false
                refreshRemoteData(found, rebuildIndexIfMissing = true)
            } else {
                sessionWithoutBusiness = true
            }
        }.onFailure { err ->
            statusBanner = err.localizedMessage
            val translated = CatalogoLogic.translateError(err)
            if (translated.isAuthExpired) {
                repository.desconectar()
            }
        }
        checkingSession = false
    }

    fun launchCropForUri(uri: Uri) {
        val bmp = repository.decodeOrientedBitmapForCrop(context, uri)
        if (bmp == null) {
            Toast.makeText(context, "No se pudo leer la imagen seleccionada.", Toast.LENGTH_SHORT).show()
            return
        }
        cropBitmap = bmp
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) launchCropForUri(uri)
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { ok: Boolean ->
        val uri = pendingCameraUri
        if (ok && uri != null) {
            launchCropForUri(uri)
        } else {
            // La camara del sistema no devolvio la foto: se avisa y se ofrece la galeria.
            avisoCamaraFallida = true
        }
    }

    fun startCamera() {
        try {
            val file = PurchaseInvoiceOcrScanner.createTempCameraImageFile(context)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        } catch (e: Exception) {
            avisoCamaraFallida = true
            Toast.makeText(context, "No se pudo abrir la cámara.", Toast.LENGTH_SHORT).show()
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startCamera()
        else Toast.makeText(context, "Se requiere permiso de cámara para tomar la foto.", Toast.LENGTH_SHORT).show()
    }

    val remoteByOrigen = remember(remoteProducts) {
        remoteProducts.filter { !it.origenId.isNullOrBlank() }.associateBy { it.origenId!!.trim() }
    }
    val publishedCount = remember(remoteProducts) { remoteProducts.count { it.publicado } }
    // Publicados que quedarían si se aplica el borrador. El tope cuenta solo los publicados.
    val nuevosEnBorrador = remember(draft, remoteByOrigen) {
        draft.count { (oid, marcar) -> marcar && remoteByOrigen[oid]?.publicado != true }
    }
    val quitadosEnBorrador = remember(draft, remoteByOrigen) {
        draft.count { (oid, marcar) -> !marcar && remoteByOrigen[oid]?.publicado == true }
    }
    val publicadosConBorrador = publishedCount + nuevosEnBorrador - quitadosEnBorrador
    val topeCatalogo = catalogProductLimit
    val topeAlcanzado = topeCatalogo > 0 && publicadosConBorrador >= topeCatalogo
    val avisoTope = "Tu licencia permite $topeCatalogo productos publicados y ya llevas $publicadosConBorrador. " +
        "Despublica uno para publicar otro."

    fun openSyncPlan() {
        val target = negocio ?: return
        if (topeCatalogo > 0 && publicadosConBorrador > topeCatalogo) {
            statusBanner = avisoTope
            return
        }
        // El precio base del catalogo vive en dolares: siempre se publica en USD y
        // los bolivares se calculan en la tienda con la tasa del dia.
        val plan = CatalogoLogic.buildSyncPlan(
            products = allProducts,
            remoteProducts = remoteProducts,
            draft = draft,
            pendingPhotos = pendingPhotos,
            convertToVesRate = null
        )
        currentPlan = plan
        showPlanDialog = true
    }

    fun executeSyncPlan(target: NegocioCatalogo, plan: CatalogoSyncPlan) {
        scope.launch {
            isBusy = true
            val summary = repository.aplicarPlanSincronizacion(
                negocio = target,
                plan = plan,
                tasaBcv = bcvRate,
                forzarMonedaUsd = true,
                remoteProductsActuales = remoteProducts
            )
            if (!target.moneda.equals("USD", ignoreCase = true) && summary.errores.isEmpty()) {
                negocio = target.copy(moneda = "USD", mostrarUsd = true, tasaModo = "auto", tasa = bcvRate)
            }
            draft = repository.readDraft()
            pendingPhotos = repository.readPendingPhotos()
            pendingOps = repository.readPendingOps()
            val refreshed = repository.listarProductos(target.id).getOrNull()
            if (refreshed != null) remoteProducts = refreshed
            isBusy = false
            showPlanDialog = false
            val msg = summary.toUserMessage()
            statusBanner = msg
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }

    if (checkingSession) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val activeNegocio = negocio
    if (activeNegocio == null) {
        CatalogConnectScreen(
            catalogLabel = catalogLabel,
            repository = repository,
            storeName = storeName,
            storePhone = storePhone,
            bcvRate = bcvRate,
            hasActiveSessionWithoutBusiness = sessionWithoutBusiness,
            onConnected = { connected ->
                negocio = connected
                sessionWithoutBusiness = false
                refreshRemoteData(connected, rebuildIndexIfMissing = true)
            }
        )
        return
    }

    val categories = remember(allProducts) {
        listOf("Todas") + allProducts.map { it.category.ifBlank { "Otros" } }.distinct().sorted()
    }
    val filteredProducts = remember(allProducts, searchQuery, selectedCategory) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        allProducts.filter { p ->
            val catOk = selectedCategory == "Todas" || p.category.ifBlank { "Otros" } == selectedCategory
            val qOk = q.isEmpty() || p.name.lowercase(Locale.ROOT).contains(q) || p.code.lowercase(Locale.ROOT).contains(q)
            catOk && qOk
        }
    }
    val pendingDraftChanges = remember(allProducts, remoteByOrigen, draft, pendingPhotos, activeNegocio, bcvRate) {
        val vesRate = if (activeNegocio.moneda.equals("VES", ignoreCase = true) && !convertVesToUsd) bcvRate else null
        CatalogoLogic.buildSyncPlan(allProducts, remoteProducts, draft, pendingPhotos, vesRate).totalOperations
    }

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = activeTab.ordinal) {
            CatalogTab.entries.forEach { tab ->
                Tab(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    text = { Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    modifier = Modifier.testTag("catalog_tab_${tab.name.lowercase(Locale.ROOT)}")
                )
            }
        }

        if (pendingOps.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Quedaron ${pendingOps.size} cambio(s) pendiente(s) de la última vez",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { openSyncPlan() },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Reintentar")
                    }
                    TextButton(
                        onClick = {
                            repository.discardPendingOps()
                            pendingOps = emptyMap()
                        },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Descartar")
                    }
                }
            }
        }

        if (!statusBanner.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = statusBanner!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { statusBanner = null },
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Cerrar aviso")
                    }
                }
            }
        }

        when (activeTab) {
            CatalogTab.CATALOGO -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Header: search + category + counters + Update button
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.campoFondo,
                                unfocusedContainerColor = MaterialTheme.campoFondo
                            ),
                                                        value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Buscar por nombre o código") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotBlank()) {
                                    IconButton(
                                        onClick = { searchQuery = "" },
                                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    ) {
                                        Icon(Icons.Filled.Clear, contentDescription = "Limpiar búsqueda")
                                    }
                                }
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("catalog_search_input"),
                            shape = RoundedCornerShape(12.dp)
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            categories.forEach { cat ->
                                FilterChip(
colors = FilterChipDefaults.filterChipColors(
                                        containerColor = MaterialTheme.campoFondo,
                                        labelColor = MaterialTheme.colorScheme.onSurface,
                                        iconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                                                        selected = selectedCategory == cat,
                                    onClick = { selectedCategory = cat },
                                    label = { Text(cat) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "$publishedCount de ${allProducts.count { CatalogoLogic.isPublishableProduct(it) }} publicados" +
                                    (if (topeCatalogo > 0) " · tope $topeCatalogo" else ""),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(
                                    onClick = {
                                        val porPublicar = filteredProducts
                                            .filter { CatalogoLogic.isPublishableProduct(it) }
                                            .count { p ->
                                                val oid = FirestoreMappers.canonicalProductDocId(p)
                                                remoteByOrigen[oid]?.publicado != true && draft[oid] != true
                                            }
                                        if (topeCatalogo > 0 && publishedCount + porPublicar > topeCatalogo) {
                                            statusBanner = "Tu licencia permite $topeCatalogo productos publicados y ya llevas $publishedCount. " +
                                                "Marca solo los que te faltan o pide más cupo."
                                        } else {
                                            val next = draft.toMutableMap()
                                            filteredProducts.filter { CatalogoLogic.isPublishableProduct(it) }.forEach { p ->
                                                val oid = FirestoreMappers.canonicalProductDocId(p)
                                                val remotePub = remoteByOrigen[oid]?.publicado
                                                if (remotePub != true) next[oid] = true else next.remove(oid)
                                            }
                                            repository.saveDraft(next)
                                            draft = next
                                        }
                                    },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) { Text("Todos") }
                                TextButton(
                                    onClick = {
                                        val next = draft.toMutableMap()
                                        filteredProducts.filter { CatalogoLogic.isPublishableProduct(it) }.forEach { p ->
                                            val oid = FirestoreMappers.canonicalProductDocId(p)
                                            val remotePub = remoteByOrigen[oid]?.publicado
                                            if (remotePub == true) next[oid] = false else next.remove(oid)
                                        }
                                        repository.saveDraft(next)
                                        draft = next
                                    },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                                ) { Text("Ninguno") }
                            }
                        }

                        Button(
                            onClick = { openSyncPlan() },
                            enabled = !isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("catalog_update_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (pendingDraftChanges > 0) "Actualizar catálogo ($pendingDraftChanges)"
                                else "Actualizar catálogo"
                            )
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filteredProducts, key = { it.id }) { product ->
                            val origenId = FirestoreMappers.canonicalProductDocId(product)
                            val remote = remoteByOrigen[origenId]
                            val pendingPhotoUrl = pendingPhotos[origenId]
                            val photoUrl = pendingPhotoUrl ?: remote?.fotoUrl
                            val isPublishable = CatalogoLogic.isPublishableProduct(product)
                            val checked = draft[origenId] ?: (remote?.publicado == true)
                            val hasDraftDiff = draft.containsKey(origenId)
                            val bsPrice = if (bcvRate > 0.0 && product.priceUsd > 0.0) {
                                CurrencyMath.convertUsdToBs(product.priceUsd, bcvRate)
                            } else 0.0

                            CatalogProductRow(
                                product = product,
                                remote = remote,
                                photoUrl = photoUrl,
                                isPublishable = isPublishable,
                                checked = checked,
                                hasDraftDiff = hasDraftDiff,
                                bsPrice = bsPrice,
                                onToggleDraft = { targetVal ->
                                    val yaPublicado = remote?.publicado == true
                                    val sumaria = publicadosConBorrador + if (targetVal && !yaPublicado) 1 else 0
                                    if (targetVal && !yaPublicado && topeCatalogo > 0 && sumaria > topeCatalogo) {
                                        statusBanner = avisoTope
                                    } else {
                                        repository.updateDraftEntry(origenId, targetVal, remote?.publicado)
                                        draft = repository.readDraft()
                                    }
                                },
                                onPhotoClick = {
                                    productForPhoto = product
                                    showPhotoChoiceDialog = true
                                },
                                onDeleteFromCatalog = {
                                    if (remote != null) {
                                        productToDelete = product to remote
                                    }
                                }
                            )
                        }
                    }
                }
            }

            CatalogTab.TASA -> {
                CatalogRateTab(
                    bcvRate = bcvRate,
                    lastUpdatedMs = prefs.lastBcvAutoUpdateTimestamp,
                    canEditRateManually = canEditRateManually,
                    isRefreshingRate = isRefreshingRate,
                    rateWarning = rateWarning,
                    onRefreshRate = {
                        isRefreshingRate = true
                        viewModel.forceVerifyBcvRateOnEntry(context)
                        scope.launch {
                            kotlinx.coroutines.delay(1500L)
                            isRefreshingRate = false
                        }
                    },
                    onManualRateChange = { newRate ->
                        viewModel.setBcvRate(newRate)
                        Toast.makeText(context, "Tasa actualizada a ${CurrencyMath.format2(newRate)} Bs", Toast.LENGTH_SHORT).show()
                    },
                    onOpenSyncPlan = { openSyncPlan() }
                )
            }

            CatalogTab.VISTA_PREVIA -> {
                CatalogPreviewTab(
                    negocio = activeNegocio,
                    publishedProducts = remoteProducts.filter { it.publicado },
                    bcvRate = bcvRate
                )
            }

            CatalogTab.CONEXION -> {
                CatalogConnectionTab(
                    negocio = activeNegocio,
                    sessionEmail = repository.supabase.usuarioEmail().orEmpty(),
                    isBusy = isBusy,
                    statusMessage = statusBanner,
                    onTogglePublished = { newVal ->
                        scope.launch {
                            isBusy = true
                            repository.actualizarPublicacionNegocio(activeNegocio.id, newVal)
                                .onSuccess {
                                    negocio = activeNegocio.copy(publicado = newVal)
                                    statusBanner = if (newVal) "Catálogo visible al público." else "Catálogo ocultado al público."
                                }
                                .onFailure { err ->
                                    statusBanner = err.localizedMessage
                                }
                            isBusy = false
                        }
                    },
                    onRebuildIndex = {
                        scope.launch {
                            isBusy = true
                            val listRes = repository.listarProductos(activeNegocio.id)
                            listRes.onSuccess { list ->
                                remoteProducts = list
                                val idx = repository.escribirIndiceFirestore(activeNegocio.slug, activeNegocio.id, list)
                                statusBanner = when {
                                    idx.isFailure -> idx.exceptionOrNull()?.localizedMessage ?: "No se pudo reconstruir el índice."
                                    idx.getOrNull() == false -> "El índice de Firestore llegó a su tope; el catálogo sigue en Supabase."
                                    else -> "Índice de Firestore reconstruido (${list.size} productos)."
                                }
                            }.onFailure { err ->
                                statusBanner = err.localizedMessage
                            }
                            isBusy = false
                        }
                    },
                    onTestConnection = {
                        scope.launch {
                            isBusy = true
                            val res = repository.probarConexion(activeNegocio.id)
                            statusBanner = res.getOrElse { it.localizedMessage ?: "Error en prueba de conexión." }
                            isBusy = false
                        }
                    },
                    onDisconnect = {
                        scope.launch {
                            repository.desconectar()
                            negocio = null
                            remoteProducts = emptyList()
                            sessionWithoutBusiness = false
                        }
                    }
                )
            }
        }
    }

    // Photo action chooser
    val targetPhotoProduct = productForPhoto
    if (showPhotoChoiceDialog && targetPhotoProduct != null) {
        val origenId = FirestoreMappers.canonicalProductDocId(targetPhotoProduct)
        val existingRow = remoteByOrigen[origenId]
        val hasPhoto = !pendingPhotos[origenId].isNullOrBlank() || !existingRow?.fotoUrl.isNullOrBlank()
        AlertDialog(
            onDismissRequest = { showPhotoChoiceDialog = false },
            title = { Text("Foto de ${targetPhotoProduct.name}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.campoFondo
                        ),
                                                onClick = {
                            showPhotoChoiceDialog = false
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                                startCamera()
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Tomar foto con cámara")
                    }
                    OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.campoFondo
                        ),
                                                onClick = {
                            showPhotoChoiceDialog = false
                            galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Elegir de galería")
                    }
                    if (hasPhoto) {
                        TextButton(
                            onClick = {
                                showPhotoChoiceDialog = false
                                scope.launch {
                                    isBusy = true
                                    val res = repository.quitarFotoProducto(activeNegocio.id, targetPhotoProduct, existingRow)
                                    res.onSuccess {
                                        pendingPhotos = repository.readPendingPhotos()
                                        pendingOps = repository.readPendingOps()
                                        refreshRemoteData(activeNegocio, rebuildIndexIfMissing = false)
                                        Toast.makeText(context, "Foto quitada", Toast.LENGTH_SHORT).show()
                                    }.onFailure { err ->
                                        statusBanner = err.localizedMessage
                                    }
                                    isBusy = false
                                }
                            },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Quitar foto")
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showPhotoChoiceDialog = false }) { Text("Cerrar") }
            }
        )
    }

    // Square crop dialog
    val bmpToCrop = cropBitmap
    if (bmpToCrop != null && targetPhotoProduct != null) {
        CatalogImageCropDialog(
            sourceBitmap = bmpToCrop,
            onCancel = {
                cropBitmap = null
                bmpToCrop.recycle()
            },
            onConfirm = { cropped ->
                cropBitmap = null
                bmpToCrop.recycle()
                val origenId = FirestoreMappers.canonicalProductDocId(targetPhotoProduct)
                val existingRow = remoteByOrigen[origenId]
                scope.launch {
                    isBusy = true
                    val res = repository.subirFotoProducto(context, activeNegocio.id, targetPhotoProduct, cropped, existingRow)
                    cropped.recycle()
                    res.onSuccess {
                        pendingPhotos = repository.readPendingPhotos()
                        pendingOps = repository.readPendingOps()
                        val refreshed = repository.listarProductos(activeNegocio.id).getOrNull()
                        if (refreshed != null) remoteProducts = refreshed
                        val msg = if (existingRow != null) "Foto subida y actualizada." else "Foto subida; se vinculará al actualizar el catálogo."
                        statusBanner = msg
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        statusBanner = err.localizedMessage
                        Toast.makeText(context, err.localizedMessage ?: "No se pudo subir la foto.", Toast.LENGTH_LONG).show()
                    }
                    isBusy = false
                }
            }
        )
    }

    // 6-group sync preview dialog
    val plan = currentPlan
    if (showPlanDialog && plan != null) {
        CatalogSyncPreviewDialog(
            plan = plan,
            negocio = activeNegocio,
            convertVesToUsd = true,
            onConvertVesToUsdChange = { _ -> },
            isApplying = isBusy,
            onDismiss = { showPlanDialog = false },
            onApply = { executeSyncPlan(activeNegocio, plan) }
        )
    }

    // Explicit delete confirmation (separate from unchecking)
    val delTarget = productToDelete
    if (delTarget != null) {
        AlertDialog(
            onDismissRequest = { productToDelete = null },
            title = { Text("Eliminar del catálogo web") },
            text = {
                Text("Se borrará la fila y la foto de \"${delTarget.first.name}\" en Supabase. Tu inventario local no se toca.")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        val (prod, row) = delTarget
                        productToDelete = null
                        scope.launch {
                            isBusy = true
                            repository.eliminarProductoDelCatalogo(activeNegocio.id, prod, row)
                                .onSuccess { capReached ->
                                    draft = repository.readDraft()
                                    pendingPhotos = repository.readPendingPhotos()
                                    pendingOps = repository.readPendingOps()
                                    refreshRemoteData(activeNegocio, rebuildIndexIfMissing = false)
                                    val msg = if (capReached) {
                                        "Eliminado. El índice de Firestore llegó a su tope; el catálogo sigue en Supabase."
                                    } else "Eliminado del catálogo web."
                                    statusBanner = msg
                                }
                                .onFailure { err -> statusBanner = err.localizedMessage }
                            isBusy = false
                        }
                    }
                ) { Text("Eliminar") }
            },
            dismissButton = {
                TextButton(onClick = { productToDelete = null }) { Text("Cancelar") }
            }
        )
    }

    if (avisoCamaraFallida) {
        AvisoFotoNoTomadaDialog(
            onReintentar = {
                avisoCamaraFallida = false
                startCamera()
            },
            onGaleria = {
                avisoCamaraFallida = false
                galleryLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onDismiss = { avisoCamaraFallida = false }
        )
    }
}

@Composable
private fun CatalogProductRow(
    product: Product,
    remote: ProductoCatalogo?,
    photoUrl: String?,
    isPublishable: Boolean,
    checked: Boolean,
    hasDraftDiff: Boolean,
    bsPrice: Double,
    onToggleDraft: (Boolean) -> Unit,
    onPhotoClick: () -> Unit,
    onDeleteFromCatalog: () -> Unit
) {
    val isPublished = remote?.publicado == true
    val hasPhoto = !photoUrl.isNullOrBlank()
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (hasDraftDiff) 1.5.dp else 1.dp,
            color = if (hasDraftDiff) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Checkbox(
                checked = if (isPublishable) checked else false,
                enabled = isPublishable,
                onCheckedChange = { onToggleDraft(it) },
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("catalog_product_checkbox_${product.id}")
            )
            Surface(
                onClick = { if (isPublishable) onPhotoClick() },
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (hasPhoto) {
                        AsyncImage(
                            model = photoUrl,
                            contentDescription = product.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            Icons.Filled.AddAPhoto,
                            contentDescription = "Agregar foto",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = product.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${product.category.ifBlank { "Otros" }} · Stock ${CatalogoLogic.round3(product.stock)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (bsPrice > 0.0) {
                    Text(
                        text = "Bs ${CurrencyMath.format2(bsPrice)}  ·  $${CurrencyMath.format2(product.priceUsd)}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Text(
                        text = "Sin precio",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusBadge(
                        text = if (!isPublishable) "No aplica" else if (isPublished) "Publicado" else "No publicado",
                        highlighted = isPublishable && isPublished
                    )
                    if (isPublishable) {
                        StatusBadge(
                            text = if (hasPhoto) "Con foto" else "Sin foto",
                            highlighted = hasPhoto
                        )
                    }
                }
            }
            if (remote != null) {
                IconButton(
                    onClick = onDeleteFromCatalog,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        Icons.Filled.DeleteOutline,
                        contentDescription = "Eliminar del catálogo",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(text: String, highlighted: Boolean) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
