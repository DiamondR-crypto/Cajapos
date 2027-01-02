package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import android.net.Uri
import android.content.Context
import com.example.BuildConfig
import com.example.data.local.AppDatabase
import com.example.data.local.CasheaSettlement
import com.example.utils.Garantia
import com.example.utils.ReglasFiscales
import com.example.utils.SecureEncryptedBackupManager
import com.example.utils.ImportBackupResult
import com.example.data.local.Customer
import com.example.data.local.DeliveryNote
import com.example.data.local.DeliveryNoteItem
import com.example.data.local.Expense
import com.example.data.local.HeldSale
import com.example.data.local.HeldSaleItem
import com.example.data.local.Order
import com.example.data.local.OrderItem
import com.example.data.local.OrderOrigin
import com.example.data.local.OrderPaymentStatus
import com.example.data.local.OrderStatus
import com.example.data.local.OrderTransitions
import com.example.data.local.PosTerminalRecord
import com.example.data.local.Product
import com.example.data.local.Quote
import com.example.data.local.QuoteItem
import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.data.local.User
import com.example.data.local.Supplier
import com.example.data.local.PurchaseInvoice
import com.example.data.repository.AppRepository
import com.example.data.repository.GeminiRepository
import com.example.data.repository.CloudSyncRepository
import com.example.data.repository.FirestoreSyncRepository
import com.example.data.repository.numeroControlConAncho
import com.example.data.repository.ImprentaRechazada
import com.example.data.repository.ImprentaRechazadaFiscal
import com.example.data.repository.ImprentaSinConexion
import com.example.data.repository.ImprentaSinConfirmar
import com.example.data.repository.CatalogoRepository
import com.example.data.remote.PedidoCatalogo
import com.example.data.repository.StoreLogoSync
import com.example.data.repository.leerControlDeRespuesta
import com.example.data.repository.leerRangoAsignado
import com.example.data.repository.leerUrlConsulta
import com.example.data.repository.leerNumeroDeRespuesta
import com.example.ui.assistant.*
import com.example.utils.GeminiLiveCallbacks
import com.example.utils.GeminiLiveManager
import com.example.utils.GeminiLiveStatus
import com.example.utils.SpeechToTextManager
import com.example.utils.ExtractedInvoiceItem
import com.example.utils.InvoiceReadStatus
import com.example.utils.OrderNotificationHelper
import com.example.utils.ParsedInvoiceOcrResult
import com.example.utils.ParsedPosTicketResult
import com.example.utils.PosTicketOcrParser
import com.example.utils.PosTicketOcrScanner
import com.example.utils.PurchaseInvoiceOcrParser
import com.example.utils.PurchaseInvoiceOcrScanner
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.assistant.AssistantExhaustedPolicy
import com.example.assistant.AssistantGate
import com.example.assistant.AssistantGrant
import com.example.assistant.AssistantLevel
import com.example.assistant.AssistantLicenseSpec
import com.example.assistant.AssistantModeController
import com.example.assistant.AssistantModeState
import com.example.assistant.AssistantPath
import com.example.assistant.AssistantQuotaDecision
import com.example.assistant.AssistantUsageTracker
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.Calendar
import java.util.Locale

/** De donde salio el numero de arranque que muestra Ajustes. */
const val ORIGEN_IMPRENTA = "IMPRENTA"
const val ORIGEN_CAJA = "CAJA"
const val ORIGEN_MANUAL = "MANUAL"

class PosViewModel(
    private val repository: AppRepository,
    private val geminiRepository: GeminiRepository,
    private val cloudSyncRepository: CloudSyncRepository,
    private val firestoreSyncRepository: FirestoreSyncRepository
) : ViewModel() {

    val prefs = repository.prefs

    private val _searchMode = MutableStateFlow(
        prefs.searchModeFor(prefs.ownerEmail).ifBlank { SEARCH_MODE_LIVE }
    )
    val searchMode = _searchMode.asStateFlow()

    fun setSearchMode(mode: String) {
        val clean = mode.trim().uppercase()
        prefs.setSearchModeFor(prefs.ownerEmail, clean)
        _searchMode.value = clean
    }

    val allProducts = repository.allProducts.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val allCustomers = repository.allCustomers.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val allSales = repository.allSales.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    /** Ventas incluyendo las anuladas: solo para la lista de facturas, que las muestra marcadas. */
    val allSalesIncludingVoided = repository.allSalesIncludingVoided
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val allSaleItems = repository.allSaleItems.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val allCreditSales = repository.allCreditSales.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val allSuppliers = repository.allSuppliers.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val allPurchaseInvoices = repository.allPurchaseInvoices.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val allUsers = repository.allUsers
        .map { list -> list.filterNot { (BuildConfig.MASTER_USER.isNotBlank() && it.username.equals(BuildConfig.MASTER_USER, ignoreCase = true)) || it.username.equals("default", ignoreCase = true) } }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val allHeldSales = repository.allHeldSales.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val allDeliveryNotes = repository.allDeliveryNotes.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val allQuotes = repository.allQuotes.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val allExpenses = repository.allExpenses.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val allCasheaSettlements = repository.allCasheaSettlements.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    val allPosTerminalRecords = repository.allPosTerminalRecords.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val _currentUser = MutableStateFlow<User?>(null)
    val currentUser = _currentUser.asStateFlow()

    /**
     * Hay que preguntar quien usa este equipo: solo la primera vez, o si se borraron los datos de
     * la app (la preferencia vuelve a estar vacia). Liberar el equipo desde el panel no la borra:
     * al volver a abrir, el equipo se registra solo otra vez con el mismo nombre.
     */
    private val _preguntarUsuarioDelDispositivo = MutableStateFlow(prefs.deviceUser.isBlank())
    val preguntarUsuarioDelDispositivo = _preguntarUsuarioDelDispositivo.asStateFlow()

    /**
     * Manda un reporte de error o una sugerencia desde Ajustes, con la captura de la pantalla si
     * la pidio. Va por la cola de escrituras: si no hay red, se reintenta y no se pierde.
     */
    fun enviarReporte(tipo: String, mensaje: String, conCaptura: android.graphics.Bitmap?) {
        val limpio = mensaje.trim()
        if (limpio.isBlank()) return
        cloudSyncRepository.enviarReporte(
            tipo = tipo,
            mensaje = limpio,
            usuario = _currentUser.value?.username ?: "Administrador",
            captura = conCaptura
        )
    }

    /** Guarda quien usa el equipo y lo registra en la nube, incluida la tabla que lee NOMA Chat. */
    fun guardarUsuarioDelDispositivo(nombre: String) {
        val limpio = nombre.trim().take(60)
        if (limpio.isBlank()) return
        prefs.deviceUser = limpio
        _preguntarUsuarioDelDispositivo.value = false
        cloudSyncRepository.registerDeviceInSupabase(prefs.storeName)
        cloudSyncRepository.registerChatDevice()
    }

    private val _bcvRate = MutableStateFlow(prefs.lastBcvRate.toDouble())
    val bcvRate = _bcvRate.asStateFlow()

    private val _cart = MutableStateFlow<List<CartItem>>(emptyList())
    val cart = _cart.asStateFlow()

    private val _quoteCart = MutableStateFlow<List<CartItem>>(emptyList())
    val quoteCart = _quoteCart.asStateFlow()

    private val _deliveryNoteCart = MutableStateFlow<List<CartItem>>(emptyList())
    val deliveryNoteCart = _deliveryNoteCart.asStateFlow()

    private val _deliveryNoteCurrency = MutableStateFlow("USD")
    val deliveryNoteCurrency = _deliveryNoteCurrency.asStateFlow()

    private val _posPrefillCustomer = MutableStateFlow<Pair<String, String>?>(null)
    val posPrefillCustomer = _posPrefillCustomer.asStateFlow()

    private val _voiceStatus = MutableStateFlow("")
    val voiceStatus = _voiceStatus.asStateFlow()

    // --- CONVERSATIONAL ASSISTANT & GEMINI AI ---
    val aiLearningMemory = AiLearningMemoryManager(prefs)
    val assistantEngine = ConversationalAssistantEngine(geminiRepository, aiLearningMemory)
    val aiLearnedRules: StateFlow<List<AiLearnedRule>> = aiLearningMemory.rules

    private val _assistantMessages = MutableStateFlow<List<AssistantChatMessage>>(
        listOf(
            AssistantChatMessage(
                sender = AssistantSender.ASSISTANT,
                text = "¡Hola! Soy Oli, tu asistente comercial y consultor inteligente en tiempo real. Puedo ayudarte con todo lo relacionado al POS, inventario, facturación, presupuestos, notas de entrega, regulaciones SENIAT, así como también con consultas de conocimiento general, especificaciones técnicas (como compatibilidad de cargadores, tecnología) e información para que no tengas que salir de la aplicación. ¿Qué necesitas hoy?"
            )
        )
    )
    val assistantMessages = _assistantMessages.asStateFlow()

    private val _isAssistantThinking = MutableStateFlow(false)
    val isAssistantThinking = _isAssistantThinking.asStateFlow()

    private val _pendingAssistantAction = MutableStateFlow<PendingAssistantAction?>(null)
    val pendingAssistantAction = _pendingAssistantAction.asStateFlow()

    private val _geminiCustomApiKey = MutableStateFlow(prefs.geminiCustomApiKey)
    val geminiCustomApiKey = _geminiCustomApiKey.asStateFlow()

    private val _isGeminiLearningAiEnabled = MutableStateFlow(prefs.isGeminiLearningAiEnabled)
    val isGeminiLearningAiEnabled = _isGeminiLearningAiEnabled.asStateFlow()

    private val _geminiSelectedModel = MutableStateFlow(prefs.geminiSelectedModel)
    val geminiSelectedModel = _geminiSelectedModel.asStateFlow()

    private val _isWelcomeSetupCompleted = MutableStateFlow(prefs.isWelcomeSetupCompleted)
    val isWelcomeSetupCompleted = _isWelcomeSetupCompleted.asStateFlow()

    private val _isRequirePinToRemoveProduct = MutableStateFlow(prefs.isRequirePinToRemoveProduct)
    val isRequirePinToRemoveProduct = _isRequirePinToRemoveProduct.asStateFlow()

    fun setRequirePinToRemoveProduct(enabled: Boolean) {
        prefs.isRequirePinToRemoveProduct = enabled
        _isRequirePinToRemoveProduct.value = enabled
    }

    suspend fun verifyAdminOrSupervisorPin(pin: String): Boolean {
        val cleanPin = pin.trim()
        if (cleanPin.isBlank()) return false
        val masterPin = BuildConfig.MASTER_PIN
        if (masterPin.isNotBlank() && cleanPin == masterPin) return true
        val masterUser = BuildConfig.MASTER_USER
        val usersList = allUsers.value
        return usersList.any { user ->
            val role = user.role.uppercase()
            val isPrivileged = role == "ADMIN" || role == "ADMINISTRADOR" || role == "SUPERVISOR" ||
                (masterUser.isNotBlank() && user.username.equals(masterUser, ignoreCase = true))
            isPrivileged && user.pin == cleanPin
        }
    }

    fun completeWelcomeSetup(mode: String) {
        prefs.isWelcomeSetupCompleted = true
        _isWelcomeSetupCompleted.value = true
        if (mode == "GOOGLE") {
            val email = googleAuthUserEmail.value ?: prefs.googleAccount
            if (email.isNotBlank()) {
                applyBackendChoice(email, "SUPABASE")
            } else {
                prefs.backupMode = "OFFLINE_LOCAL"
                _backupMode.value = "OFFLINE_LOCAL"
            }
        } else if (mode == "OFFLINE") {
            prefs.backupMode = "OFFLINE_LOCAL"
            _backupMode.value = "OFFLINE_LOCAL"
        }
    }

    // --- GEMINI LIVE & FLUID CONTINUOUS VOICE ---
    private val _isGeminiLiveActive = MutableStateFlow(false)
    val isGeminiLiveActive = _isGeminiLiveActive.asStateFlow()

    private val _geminiLiveStatus = MutableStateFlow(GeminiLiveStatus.DISCONNECTED)
    val geminiLiveStatus = _geminiLiveStatus.asStateFlow()

    private val _geminiLiveStatusText = MutableStateFlow("")
    val geminiLiveStatusText = _geminiLiveStatusText.asStateFlow()

    private val _isGeminiLiveMuted = MutableStateFlow(false)
    val isGeminiLiveMuted = _isGeminiLiveMuted.asStateFlow()

    private val _liveUserTranscript = MutableStateFlow("")
    val liveUserTranscript = _liveUserTranscript.asStateFlow()

    private val _liveModelTranscript = MutableStateFlow("")
    val liveModelTranscript = _liveModelTranscript.asStateFlow()

    private val _liveAudioLevel = MutableStateFlow(0f)
    val liveAudioLevel = _liveAudioLevel.asStateFlow()

    private val _assistantNavigationRequest = MutableStateFlow<String?>(null)
    val assistantNavigationRequest = _assistantNavigationRequest.asStateFlow()

    /** Una accion del catalogo de la app pedida por Oli (abrir, filtrar, exportar un reporte). */
    private val _assistantActionRequest = MutableStateFlow<com.example.ui.navigation.OrdenApp?>(null)
    val assistantActionRequest = _assistantActionRequest.asStateFlow()

    private var geminiLiveManager: GeminiLiveManager? = null
    private var continuousSttManager: SpeechToTextManager? = null

    private val _appTheme = MutableStateFlow(prefs.appTheme)
    val appTheme = _appTheme.asStateFlow()

    fun setAppTheme(theme: String) {
        prefs.appTheme = theme
        _appTheme.value = theme
    }

    private val _backupMode = MutableStateFlow<String?>(prefs.backupMode.ifBlank { null })
    val backupMode = _backupMode.asStateFlow()

    private val _googleAccount = MutableStateFlow<String>(prefs.googleAccount)
    val googleAccount = _googleAccount.asStateFlow()

    private val _googleAuthUserEmail = MutableStateFlow<String?>(firestoreSyncRepository.currentUserEmail)
    val googleAuthUserEmail = _googleAuthUserEmail.asStateFlow()

    private val _isGoogleAuthLoading = MutableStateFlow(false)
    val isGoogleAuthLoading = _isGoogleAuthLoading.asStateFlow()

    // Hay sesion de nube de verdad (no solo una marca guardada en preferencias).
    private val _haySesionNube = MutableStateFlow(false)

    // Solo las cuentas con correo y clave pueden cambiar su clave: las de Google no tienen clave.
    private val _puedeCambiarClaveNube = MutableStateFlow(false)
    val puedeCambiarClaveNube = _puedeCambiarClaveNube.asStateFlow()

    fun refrescarPuedeCambiarClaveNube() {
        viewModelScope.launch {
            _puedeCambiarClaveNube.value = try {
                cloudSyncRepository.sesionPermiteCambiarClave()
            } catch (_: Exception) {
                false
            }
        }
    }

    val isGoogleSignedIn: StateFlow<Boolean> = combine(
        _backupMode,
        _googleAccount,
        _googleAuthUserEmail,
        _haySesionNube
    ) { mode, account, authEmail, sesionReal ->
        val hasAccount = account.isNotBlank() || !authEmail.isNullOrBlank()
        hasAccount && sesionReal && (mode == "SUPABASE" || mode == "GOOGLE_CLOUD")
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /**
     * Comprueba si la sesion de nube existe de verdad (Supabase o Firebase). Si no existe,
     * borra las marcas guardadas para que la pantalla no diga "conectado" cuando no lo esta.
     */
    fun verificarSesionNubeReal() {
        val supa = cloudSyncRepository.hasActiveSupabaseSession()
        val firebase = try {
            com.google.firebase.auth.FirebaseAuth.getInstance().currentUser != null
        } catch (_: Exception) {
            false
        }
        // La cuenta recordada NO se borra: sirve para ofrecer "Reconectar con Google".
        // Lo que se corrige es que la pantalla diga "conectado" sin sesion real.
        _haySesionNube.value = supa || firebase
    }


    private val _supabaseEmail = MutableStateFlow<String?>(cloudSyncRepository.supabaseUserEmail())
    val supabaseEmail: StateFlow<String?> = _supabaseEmail.asStateFlow()

    private val _supabaseUserId = MutableStateFlow<String?>(cloudSyncRepository.supabaseUserId())
    val supabaseUserId: StateFlow<String?> = _supabaseUserId.asStateFlow()

    private val _isSupabaseSessionActive = MutableStateFlow(cloudSyncRepository.hasActiveSupabaseSession())
    val isSupabaseSessionActive: StateFlow<Boolean> = _isSupabaseSessionActive.asStateFlow()

    val isCloudConnected: StateFlow<Boolean> = _isSupabaseSessionActive

    private val _supabaseOnly = MutableStateFlow(prefs.supabaseOnly)
    val supabaseOnly: StateFlow<Boolean> = _supabaseOnly.asStateFlow()

    private val _lastLicenseServerCheck = MutableStateFlow(prefs.lastLicenseServerCheck)
    val lastLicenseServerCheck: StateFlow<Long> = _lastLicenseServerCheck.asStateFlow()

    private val _lastSupabaseBackupTimestamp = MutableStateFlow(prefs.lastSupabaseBackupTimestamp)
    val lastSupabaseBackupTimestamp: StateFlow<Long> = _lastSupabaseBackupTimestamp.asStateFlow()

    val pendingWritesCount: StateFlow<Int> = cloudSyncRepository.pendingWritesCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    private val _ownerEmail = MutableStateFlow(prefs.ownerEmail)
    val ownerEmail: StateFlow<String> = _ownerEmail.asStateFlow()

    private val _ownerUid = MutableStateFlow(prefs.ownerUid)
    val ownerUid: StateFlow<String> = _ownerUid.asStateFlow()

    private fun syncSupabaseSessionStateFromRepo() {
        _supabaseEmail.value = cloudSyncRepository.supabaseUserEmail()
        _supabaseUserId.value = cloudSyncRepository.supabaseUserId()
        _isSupabaseSessionActive.value = cloudSyncRepository.hasActiveSupabaseSession()
        _ownerEmail.value = prefs.ownerEmail
        _ownerUid.value = prefs.ownerUid
        // Si la sesion acaba de quedar activa (login, reintento), se levanta el canal de pedidos.
        if (_isSupabaseSessionActive.value && prefs.ordersEnabled) ensurePedidosRealtime()
        refrescarPuedeCambiarClaveNube()
    }

    fun setSupabaseOnly(enabled: Boolean) {
        prefs.supabaseOnly = enabled
        _supabaseOnly.value = enabled
        if (enabled) {
            firestoreSyncRepository.stopSync()
        } else if (!googleAuthUserEmail.value.isNullOrBlank()) {
            firestoreSyncRepository.startSync()
        }
    }

    fun onAppForeground() {
        cloudSyncRepository.onAppForeground()
        ensurePedidosRealtime()
    }

    private var pedidosRealtimeNegocioId: String = ""

    /**
     * Deja escuchando los pedidos de la tienda publica (tabla `pedidos`) del negocio del cliente,
     * para que un pedido entre a la app al instante, como una venta de otro dispositivo.
     * Si el equipo no tiene guardado el negocio del catalogo, se busca una vez y se guarda.
     */
    private fun ensurePedidosRealtime() {
        if (!prefs.ordersEnabled) return
        viewModelScope.launch {
            var negocioId = prefs.catalogoNegocioId
            if (negocioId.isBlank()) {
                val ctx = lastAppContext ?: return@launch
                val repo = CatalogoRepository(ctx, prefs)
                // El cliente del catálogo tiene su propia sesión: hay que cargarla antes de consultar.
                repo.supabase.cargarSesionGuardada()
                repo.buscarNegocioDelDueno()
                    .onSuccess { negocio -> negocioId = negocio?.id.orEmpty() }
                    .onFailure { err ->
                        android.util.Log.i(
                            "PosViewModel",
                            "Pedidos: no se pudo resolver el negocio del catálogo (${err.message})."
                        )
                    }
            }
            if (negocioId.isBlank()) return@launch
            // Solo se salta si el canal esta vivo de verdad. Antes se guardaba el negocio antes
            // de suscribir, asi que si la sesion todavia no estaba lista el canal no se creaba
            // nunca mas en toda la sesion.
            if (negocioId == pedidosRealtimeNegocioId && cloudSyncRepository.pedidosRealtimeEstaActivo()) return@launch
            val ok = cloudSyncRepository.startPedidosRealtime(negocioId) { pedido ->
                onPedidoCatalogoRecibido(pedido)
            }
            pedidosRealtimeNegocioId = if (ok) negocioId else ""
        }
    }

    /**
     * Trae los pedidos de la tienda publica y los importa al telefono. Sin esto, un pedido que
     * entra en `pedidos` no aparece en la lista de notificaciones hasta abrir el modulo Pedidos.
     */
    fun sincronizarPedidosDeLaTienda() {
        viewModelScope.launch {
            try {
                val repo = com.example.data.repository.CatalogoRepository(prefs.appContext, prefs)
                repo.supabase.cargarSesionGuardada()
                if (repo.supabase.usuarioId() == null) return@launch
                var negocioId = prefs.catalogoNegocioId
                if (negocioId.isBlank()) {
                    negocioId = repo.buscarNegocioDelDueno().getOrNull()?.id.orEmpty()
                    if (negocioId.isNotBlank()) prefs.catalogoNegocioId = negocioId
                }
                if (negocioId.isBlank()) return@launch
                repo.listarPedidos(negocioId).onSuccess { pedidos ->
                    if (pedidos.isNotEmpty()) importarPedidosCatalogo(pedidos)
                }
            } catch (e: Exception) {
                android.util.Log.d("PosViewModel", "No se pudieron sincronizar los pedidos de la tienda: ${e.message}")
            }
        }
    }

    private suspend fun onPedidoCatalogoRecibido(pedido: PedidoCatalogo) {
        val nuevos = importarPedidosCatalogo(listOf(pedido))
        if (nuevos > 0) {
            lastAppContext?.let { ctx ->
                OrderNotificationHelper.notifyCatalogOrder(
                    context = ctx,
                    count = nuevos,
                    ordersLabel = prefs.ordersLabel,
                    totalUsd = pedido.total
                )
            }
        }
    }

    fun syncSupabaseNow(onResult: ((Boolean, String) -> Unit)? = null) {
        viewModelScope.launch {
            if (!cloudSyncRepository.isConfigured() || !cloudSyncRepository.hasActiveSupabaseSession()) {
                onResult?.invoke(false, "Inicia sesión con Google para sincronizar con Supabase.")
                return@launch
            }
            val ok = cloudSyncRepository.pullAllOnce()
            if (ok) {
                refreshCompanyAndLicenseStateFromPrefs()
                onResult?.invoke(true, "Sincronización con Supabase completada.")
            } else {
                onResult?.invoke(false, "Sin señal: tus cambios permanecen en cola para enviarse automáticamente.")
            }
        }
    }

    fun backupEncryptedToSupabaseNow(onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val res = cloudSyncRepository.uploadManualEncryptedBackup(force = true)
            _lastSupabaseBackupTimestamp.value = prefs.lastSupabaseBackupTimestamp
            res.fold(
                onSuccess = { msg -> onResult(true, msg) },
                onFailure = { err -> onResult(false, err.localizedMessage ?: "Error al respaldar en Supabase.") }
            )
        }
    }

    private fun persistOwnerIdentityFromFirebase(fallbackEmail: String? = null) {
        val fbUser = try {
            com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
        } catch (_: Exception) {
            null
        }
        val normalizedEmail = (fbUser?.email ?: fallbackEmail.orEmpty()).trim().lowercase()
        val uid = fbUser?.uid.orEmpty().trim()
        if (normalizedEmail.isNotBlank()) {
            prefs.ownerEmail = normalizedEmail
            _ownerEmail.value = normalizedEmail
        }
        if (uid.isNotBlank()) {
            prefs.ownerUid = uid
            _ownerUid.value = uid
        }
    }

    companion object {
        internal fun resolveInitialBackendMode(existingMode: String): String =
            existingMode.trim().ifBlank { "SUPABASE" }

        /**
         * Estado que se escribe en la tabla `pedidos` de la tienda para un estado del modulo
         * Pedidos. Devuelve null cuando no hay que avisarle nada a la web.
         */
        fun estadoTiendaPara(targetStatus: String): String? = when (targetStatus.trim().uppercase()) {
            OrderStatus.CANCELADO -> "anulado"
            OrderStatus.ENTREGADO -> "cobrado"
            OrderStatus.EN_REVISION -> "en_revision"
            else -> null
        }

        /**
         * Aviso de pedidos por cobrar. Va primero en la lista de notificaciones; null cuando no
         * hay ninguno, para no dejar un aviso vacio.
         */
        fun avisoDePedidosPendientes(orders: List<Order>): SystemNotification? {
            val pendientes = orders.filter {
                it.status != OrderStatus.CANCELADO && it.paymentStatus == OrderPaymentStatus.POR_COBRAR
            }
            if (pendientes.isEmpty()) return null
            val preview = pendientes.take(3).joinToString(", ") { pedido ->
                val cliente = pedido.customerName.trim().ifBlank { "sin cliente" }
                "#${pedido.orderNumber} $cliente"
            }
            val extra = if (pendientes.size > 3) " y ${pendientes.size - 3} más" else ""
            return SystemNotification(
                id = "orders_pending",
                title = "Pedidos por cobrar (${pendientes.size})",
                message = "Esperando cobro o entrega: $preview$extra.",
                type = NotificationType.ORDER
            )
        }

        /** Id del pedido en la tabla `pedidos` de la tienda, o null si el pedido no vino de ahi. */
        fun pedidoIdDeLaTienda(cloudId: String, origin: String): String? {
            if (origin != OrderOrigin.CATALOGO) return null
            if (!cloudId.startsWith("cat:")) return null
            return cloudId.removePrefix("cat:").trim().ifBlank { null }
        }
    }

    val firestoreSyncError: StateFlow<String?> = firestoreSyncRepository.lastError

    val lastFirebaseBackupTimestamp: StateFlow<Long> = firestoreSyncRepository.lastEncryptedBackupTimestamp
    val lastFirebaseBackupSummary: StateFlow<String> = firestoreSyncRepository.lastEncryptedBackupSummary
    val remoteEncryptedBackupInfo: StateFlow<com.example.data.remote.FsEncryptedBackup?> = firestoreSyncRepository.remoteEncryptedBackupInfo
    val isUploadingFirebaseBackup: StateFlow<Boolean> = firestoreSyncRepository.isUploadingEncryptedBackup
    val isRestoringFirebaseBackup: StateFlow<Boolean> = firestoreSyncRepository.isRestoringEncryptedBackup

    private val _pendingBackendChoiceEmail = MutableStateFlow<String?>(null)
    val pendingBackendChoiceEmail: StateFlow<String?> = _pendingBackendChoiceEmail.asStateFlow()

    fun clearPendingBackendChoice() {
        _pendingBackendChoiceEmail.value = null
    }

    private val _legacyPinNotice = MutableStateFlow<String?>(null)
    val legacyPinNotice: StateFlow<String?> = _legacyPinNotice.asStateFlow()

    fun clearLegacyPinNotice() {
        _legacyPinNotice.value = null
    }

    fun applyBackendChoice(email: String, mode: String) {
        prefs.setBackupModeFor(email, mode)
        prefs.backupMode = mode
        _backupMode.value = mode
        prefs.googleAccount = email
        _googleAccount.value = email

        if (mode == "SUPABASE") {
            prefs.isCloudConnected = true
            cloudSyncRepository.startSync()
            ensurePedidosRealtime()
            firestoreSyncRepository.stopSync()
        } else if (mode == "GOOGLE_CLOUD") {
            if (!prefs.supabaseOnly) {
                firestoreSyncRepository.startSync()
            } else {
                firestoreSyncRepository.stopSync()
            }
            cloudSyncRepository.stopSync()
            prefs.isCloudConnected = false
        }
    }

    /**
     * Trae los pedidos que entraron por la tienda publica (tabla `pedidos` de Supabase)
     * y los deja en el modulo de Pedidos como PENDIENTE con origen CATALOGO.
     * Nunca pisa un pedido local: solo agrega los que faltan y refleja cobrado/anulado
     * cuando el panel de la tienda ya lo movio.
     */
    suspend fun importarPedidosCatalogo(pedidos: List<com.example.data.remote.PedidoCatalogo>): Int {
        if (pedidos.isEmpty()) return 0
        var nuevos = 0
        var nextNum = repository.getMaxOrderNumber()
        val nowMs = System.currentTimeMillis()
        for (p in pedidos) {
            if (p.id.isBlank()) continue
            val cloudId = "cat:${p.id}"
            val estado = p.estado.trim().lowercase()
            val existente = repository.getOrderByCloudId(cloudId)
            if (existente == null) {
                nextNum += 1
                val items = construirItemsPedido(p, cloudId, 0)
                val cliente = asegurarClienteDesdePedido(p)
                val nombreCliente = cliente?.name?.trim().orEmpty()
                    .ifBlank { p.nombre?.trim().orEmpty() }
                    .ifBlank { "Pedido de la tienda" }
                val documentoCliente = cliente?.documentId?.trim().orEmpty()
                    .ifBlank { p.cedula?.trim().orEmpty() }
                val detalleNota = listOfNotNull(
                    p.nota?.trim()?.takeIf { it.isNotBlank() },
                    p.metodoPago?.trim()?.takeIf { it.isNotBlank() }?.let { "Pago: $it" },
                    p.pagoReferencia?.trim()?.takeIf { it.isNotBlank() }?.let { "Ref: $it" },
                    p.pagoBancoOrigen?.trim()?.takeIf { it.isNotBlank() }?.let { "Banco: $it" },
                    p.telefono?.trim()?.takeIf { it.isNotBlank() }?.let { "Tel: $it" },
                    p.correo?.trim()?.takeIf { it.isNotBlank() }?.let { "Correo: $it" }
                ).joinToString(" · ").take(500)
                val creadoMs = runCatching {
                    val limpio = p.creado.orEmpty().take(19)
                    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
                    fmt.timeZone = java.util.TimeZone.getTimeZone("UTC")
                    fmt.parse(limpio)?.time ?: nowMs
                }.getOrDefault(nowMs)
                val localOrderId = repository.insertOrder(
                    Order(
                        cloudId = cloudId,
                        orderNumber = nextNum,
                        customerName = nombreCliente,
                        customerDocument = documentoCliente,
                        origin = OrderOrigin.CATALOGO,
                        status = OrderStatus.PENDIENTE,
                        // Si el banco ya confirmo el pago movil, entra cobrado y solo falta facturar.
                        paymentStatus = if (p.pagoEstado.equals("confirmado", ignoreCase = true))
                            OrderPaymentStatus.COBRADO else OrderPaymentStatus.POR_COBRAR,
                        linesCount = items.size,
                        totalUsd = p.total,
                        notes = detalleNota,
                        createdAtMs = creadoMs,
                        updatedAtMs = nowMs
                    )
                ).toInt()
                if (items.isNotEmpty()) {
                    repository.insertOrderItems(items.map { it.copy(orderLocalId = localOrderId) })
                }
                nuevos += 1
            } else {
                // Pedidos importados antes de este cambio quedaron guardados sin lineas:
                // se completan aqui para que se puedan facturar sin crear otro pedido.
                if (repository.getItemsByOrderCloudId(cloudId).isEmpty()) {
                    val items = construirItemsPedido(p, cloudId, existente.id)
                    if (items.isNotEmpty()) {
                        repository.insertOrderItems(items)
                        val cliente = asegurarClienteDesdePedido(p)
                        repository.updateOrder(
                            existente.copy(
                                linesCount = items.size,
                                customerName = existente.customerName
                                    .ifBlank { cliente?.name?.trim().orEmpty() }
                                    .ifBlank { "Pedido de la tienda" },
                                customerDocument = existente.customerDocument
                                    .ifBlank { cliente?.documentId?.trim().orEmpty() },
                                updatedAtMs = nowMs
                            )
                        )
                    }
                }
                // El pago confirmado despues (a mano en el panel o por el banco) se refleja aca.
                if (p.pagoEstado.equals("confirmado", ignoreCase = true) &&
                    existente.paymentStatus != OrderPaymentStatus.COBRADO
                ) {
                    repository.updateOrder(
                        existente.copy(
                            paymentStatus = OrderPaymentStatus.COBRADO,
                            updatedAtMs = nowMs
                        )
                    )
                }
                val objetivo = when (estado) {
                    "cobrado" -> OrderStatus.ENTREGADO
                    "anulado" -> OrderStatus.CANCELADO
                    else -> null
                }
                if (objetivo != null && existente.status != objetivo && existente.status != OrderStatus.CANCELADO) {
                    repository.updateOrder(
                        existente.copy(
                            status = objetivo,
                            updatedAtMs = nowMs,
                            statusChangedAtMs = nowMs,
                            statusChangedBy = "Tienda",
                            deliveredAtMs = if (objetivo == OrderStatus.ENTREGADO) nowMs else existente.deliveredAtMs,
                            cancelledAtMs = if (objetivo == OrderStatus.CANCELADO) nowMs else existente.cancelledAtMs
                        )
                    )
                }
            }
        }
        return nuevos
    }

    /**
     * Arma las lineas (OrderItem) de un pedido de la tienda. Vincula cada linea con el producto
     * local por origen_id o por nombre; si no existe, crea el producto en la categoria "Pedidos"
     * con el precio de la linea y stock 0, para que el pedido se pueda facturar.
     */
    private suspend fun construirItemsPedido(
        p: com.example.data.remote.PedidoCatalogo,
        cloudId: String,
        localOrderId: Int
    ): List<OrderItem> {
        val lineas = p.lineasDetalle()
        if (lineas.isEmpty()) return emptyList()
        val catalogoLocal = repository.allProducts.firstOrNull().orEmpty()
        val items = mutableListOf<OrderItem>()
        lineas.forEachIndexed { idx, linea ->
            val nombre = linea.nombre.trim().ifBlank { "Producto" }
            val cantidad = if (linea.cantidad > 0.0) linea.cantidad else 1.0
            val precio = linea.precio
            val origen = linea.origenId?.trim().orEmpty()
            // Primero por el id del producto en la app (origen_id), despues por nombre.
            var prod = catalogoLocal.firstOrNull {
                origen.isNotBlank() &&
                    com.example.data.remote.FirestoreMappers.canonicalProductDocId(it) == origen
            } ?: catalogoLocal.firstOrNull { it.name.trim().equals(nombre, ignoreCase = true) }
            if (prod == null) {
                // La linea no esta en el inventario local: se crea para poder facturarla.
                // Stock 0 y sin publicarla al catalogo; el duenio la puede borrar despues.
                val nuevo = Product(
                    code = "PED-" + (origen.ifBlank { p.id + "-" + idx }).takeLast(12),
                    name = nombre,
                    category = "Pedidos",
                    priceUsd = precio,
                    stock = 0.0
                )
                val nuevoId = repository.insertProductAndGetId(nuevo).toInt()
                prod = nuevo.copy(id = nuevoId)
            }
            items += OrderItem(
                cloudId = com.example.data.remote.FirestoreMappers.canonicalOrderItemDocId(cloudId, idx),
                orderLocalId = localOrderId,
                orderCloudId = cloudId,
                productCloudId = com.example.data.remote.FirestoreMappers.canonicalProductDocId(prod),
                productName = nombre,
                quantity = cantidad,
                priceUsd = precio,
                taxExempt = prod.isTaxExempt,
                notes = "",
                position = idx
            )
        }
        return items
    }

    /**
     * Crea o reutiliza el cliente del pedido de la tienda. Deduplica por cedula, despues por
     * telefono y al final por nombre. Si el pedido no trae ningun dato del cliente devuelve null.
     */
    private suspend fun asegurarClienteDesdePedido(
        p: com.example.data.remote.PedidoCatalogo
    ): Customer? {
        val nombre = p.nombre?.trim().orEmpty()
        val cedula = p.cedula?.trim().orEmpty()
        val telefono = p.telefono?.trim().orEmpty()
        val correo = p.correo?.trim().orEmpty()
        if (nombre.isBlank() && cedula.isBlank() && telefono.isBlank()) return null

        if (cedula.isNotBlank()) {
            repository.getCustomerByDocument(cedula)?.let { return it }
        }
        val existentes = repository.allCustomers.firstOrNull().orEmpty()
        if (telefono.isNotBlank()) {
            existentes.firstOrNull { it.phone.trim() == telefono }?.let { return it }
        }
        if (nombre.isNotBlank()) {
            existentes.firstOrNull { it.name.trim().equals(nombre, ignoreCase = true) }?.let { return it }
        }

        val nuevo = Customer(
            name = nombre.ifBlank { "Cliente de la tienda" },
            documentId = cedula,
            address = "",
            phone = telefono,
            email = correo
        )
        val nuevoId = repository.insertCustomer(nuevo).toInt()
        return nuevo.copy(id = nuevoId)
    }

    fun signInWithGoogle(context: Context, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            _isGoogleAuthLoading.value = true
            try {
                val helper = com.example.utils.GoogleSignInHelper(context)
                val res = helper.signInWithGoogle()
                res.onSuccess { session ->
                    val emailLower = session.email.trim().lowercase()
                    _googleAuthUserEmail.value = emailLower
                    prefs.googleAccount = emailLower
                    _googleAccount.value = emailLower
                    persistOwnerIdentityFromFirebase(fallbackEmail = emailLower)

                    // Esperar resultado real del intercambio idToken -> sesión Supabase sin bloquear modo local si falla
                    val supabaseRes = cloudSyncRepository.signInWithSupabaseGoogle(session.idToken)
                    syncSupabaseSessionStateFromRepo()
                    if (supabaseRes.isFailure) {
                        android.util.Log.i(
                            "PosViewModel",
                            "Login Google ok; Supabase pendiente (${supabaseRes.exceptionOrNull()?.message}). Se mantiene modo local y se reintentará al abrir."
                        )
                    }

                    // Igual que el ingreso con correo y clave: Google no es una puerta trasera.
                    val nowMs = System.currentTimeMillis()
                    if (supabaseRes.isSuccess) {
                        val licencia = cloudSyncRepository.checkRemoteAccountLicense(emailLower)
                        if (licencia == null || !licencia.isCurrentlyValid(nowMs)) {
                            cloudSyncRepository.signOutSupabase()
                            syncSupabaseSessionStateFromRepo()
                            _isGoogleAuthLoading.value = false
                            onResult(
                                false,
                                "Acceso rechazado: el correo $emailLower no tiene una licencia activa en NOMA Suite. Pide la activación a tu proveedor."
                            )
                            return@launch
                        }
                        applyRemoteUserLicenseRecord(licencia, now = nowMs)
                        refreshCompanyAndLicenseStateFromPrefs()
                    } else {
                        // Sin conexion no se puede verificar: solo entra si este equipo ya tiene
                        // guardada una licencia vigente (la ultima buena).
                        val licenciaLocalVigente = prefs.isLicensed &&
                            (prefs.licenseExpiryTimestamp <= 0L || nowMs < prefs.licenseExpiryTimestamp)
                        if (!licenciaLocalVigente) {
                            _isGoogleAuthLoading.value = false
                            onResult(
                                false,
                                "No hay conexión para verificar tu licencia y este equipo no tiene una licencia vigente guardada. Conéctate a internet para entrar."
                            )
                            return@launch
                        }
                    }

                    val existingMode = prefs.backupModeFor(emailLower)
                    val targetMode = PosViewModel.resolveInitialBackendMode(existingMode)
                    applyBackendChoice(emailLower, targetMode)

                    if (supabaseRes.isSuccess) {
                        viewModelScope.launch {
                            cloudSyncRepository.registerDeviceInSupabase(prefs.storeName)
                            cloudSyncRepository.runInitialMigrationIfNeeded(
                                firestoreBackupLoader = { firestoreSyncRepository.fetchLatestEncryptedBackup() }
                            )
                            refreshCompanyAndLicenseStateFromPrefs()
                            checkLicenseStatusWithServer()
                        }
                    }

                    _isGoogleAuthLoading.value = false
                    _haySesionNube.value = true
                    checkDeviceLimit()
                    sincronizarPedidosDeLaTienda()
                    val msg = if (supabaseRes.isSuccess) {
                        "¡Sesión iniciada con Google ($emailLower)!"
                    } else {
                        "Sesión iniciada en modo local ($emailLower). La nube se conectará automáticamente cuando haya señal."
                    }
                    onResult(true, msg)
                }.onFailure { err ->
                    _isGoogleAuthLoading.value = false
                    onResult(false, err.localizedMessage ?: "Error al iniciar sesión con Google.")
                }
            } catch (e: Exception) {
                _isGoogleAuthLoading.value = false
                onResult(false, e.localizedMessage ?: "Error desconocido en Google Sign-In.")
            }
        }
    }

    fun signInWithEmailPassword(email: String, password: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val emailLower = email.trim().lowercase()
            val res = cloudSyncRepository.signInWithSupabaseEmail(emailLower, password)
            syncSupabaseSessionStateFromRepo()
            if (res.isFailure) {
                val detail = res.exceptionOrNull()?.message ?: "Error de conexión."
                onResult(false, "No se pudo iniciar sesión con $emailLower: revisa el correo y la contraseña. ($detail)")
                return@launch
            }

            _googleAuthUserEmail.value = emailLower
            prefs.googleAccount = emailLower
            _googleAccount.value = emailLower
            prefs.ownerEmail = emailLower
            _ownerEmail.value = emailLower
            persistOwnerIdentityFromFirebase(fallbackEmail = emailLower)

            val now = System.currentTimeMillis()
            val licencia = cloudSyncRepository.checkRemoteAccountLicense(emailLower)
            if (licencia == null || !licencia.isCurrentlyValid(now)) {
                cloudSyncRepository.signOutSupabase()
                syncSupabaseSessionStateFromRepo()
                onResult(
                    false,
                    "Acceso rechazado: el correo $emailLower no tiene una licencia activa en NOMA Suite. Pide la activación a tu proveedor."
                )
                return@launch
            }
            applyRemoteUserLicenseRecord(licencia, now = now)
            refreshCompanyAndLicenseStateFromPrefs()
            _haySesionNube.value = true
            sincronizarPedidosDeLaTienda()

            val existingMode = prefs.backupModeFor(emailLower)
            val targetMode = PosViewModel.resolveInitialBackendMode(existingMode)
            applyBackendChoice(emailLower, targetMode)

            cloudSyncRepository.registerDeviceInSupabase(prefs.storeName)
            cloudSyncRepository.runInitialMigrationIfNeeded(
                firestoreBackupLoader = { firestoreSyncRepository.fetchLatestEncryptedBackup() }
            )
            refreshCompanyAndLicenseStateFromPrefs()
            checkDeviceLimit()
            onResult(true, "Sesión iniciada con el correo del negocio ($emailLower). El inventario ya se sincroniza.")
        }
    }

    /**
     * Al abrir la app se restaura la sesion guardada de Supabase y se reutiliza: no se vuelve a
     * pedir la cuenta de Google. El selector de cuentas solo aparece cuando el usuario toca
     * "Conectar con Google", o sea la primera vez o cuando de verdad no hay sesion guardada.
     */
    fun restoreOrRetrySupabaseSessionOnLaunch(context: Context) {
        viewModelScope.launch {
            try {
                persistOwnerIdentityFromFirebase()
                if (!cloudSyncRepository.logStartupConfigStatus()) {
                    syncSupabaseSessionStateFromRepo()
                    verificarSesionNubeReal()
                    return@launch
                }

                // Primero se carga la sesion guardada; despues se decide si hay sesion real.
                cloudSyncRepository.loadStoredSession()
                syncSupabaseSessionStateFromRepo()
                verificarSesionNubeReal()

                if (cloudSyncRepository.hasActiveSupabaseSession()) {
                    val activeEmail = cloudSyncRepository.supabaseUserEmail()
                    if (!activeEmail.isNullOrBlank() && prefs.ownerEmail.isBlank()) {
                        prefs.ownerEmail = activeEmail
                        _ownerEmail.value = activeEmail
                    }
                    cloudSyncRepository.registerDeviceInSupabase(prefs.storeName)
                    cloudSyncRepository.runInitialMigrationIfNeeded(
                        firestoreBackupLoader = { firestoreSyncRepository.fetchLatestEncryptedBackup() }
                    )
                    refreshCompanyAndLicenseStateFromPrefs()
                    checkLicenseStatusWithServer()
                    _haySesionNube.value = true
                    sincronizarPedidosDeLaTienda()
                    return@launch
                }

                // No hay sesion guardada: NO se abre el selector de cuentas de Google solo.
                // La app queda en modo local y el ingreso con Google se ofrece en la entrada
                // de usuario, donde el usuario decide tocarlo.
                val fbUser = try {
                    com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                } catch (_: Exception) {
                    null
                }
                persistOwnerIdentityFromFirebase(fallbackEmail = fbUser?.email)
                verificarSesionNubeReal()
                android.util.Log.i(
                    "PosViewModel",
                    "Sin sesión de nube guardada: modo local. El ingreso con Google queda a un toque."
                )
            } catch (e: Exception) {
                android.util.Log.w("PosViewModel", "Error en restauración silenciosa de Supabase: ${e.message}")
            }
        }
    }

    fun signOutGoogle(context: Context, onComplete: () -> Unit) {
        viewModelScope.launch {
            val helper = com.example.utils.GoogleSignInHelper(context)
            helper.signOut()
            cloudSyncRepository.signOutSupabase()
            cloudSyncRepository.stopSync()
            firestoreSyncRepository.stopSync()
            _googleAuthUserEmail.value = null
            _haySesionNube.value = false
            prefs.googleAccount = ""
            prefs.ownerEmail = ""
            prefs.ownerUid = ""
            prefs.backupMode = ""
            _backupMode.value = null
            _googleAccount.value = ""
            syncSupabaseSessionStateFromRepo()
            onComplete()
        }
    }

    // --- COMPANY PROFILE (REGISTRO ÚNICO) ---
    private val _isCompanyRegistered = MutableStateFlow(prefs.isCompanyRegistered)
    val isCompanyRegistered = _isCompanyRegistered.asStateFlow()

    private val _companyGoogleAccount = MutableStateFlow(prefs.companyGoogleAccount)
    val companyGoogleAccount = _companyGoogleAccount.asStateFlow()

    private val _companyRegisteredAt = MutableStateFlow(prefs.companyRegisteredAt)
    val companyRegisteredAt = _companyRegisteredAt.asStateFlow()

    private val _storeName = MutableStateFlow(prefs.storeName)
    val storeName = _storeName.asStateFlow()

    private val _storeRif = MutableStateFlow(prefs.storeRif)
    val storeRif = _storeRif.asStateFlow()

    private val _storeAddress = MutableStateFlow(prefs.storeAddress)
    val storeAddress = _storeAddress.asStateFlow()

    private val _storePhone = MutableStateFlow(prefs.storePhone)
    val storePhone = _storePhone.asStateFlow()

    private val _storeLogoPath = MutableStateFlow(prefs.storeLogoPath)
    val storeLogoPath = _storeLogoPath.asStateFlow()

    private val _cashRegisterNumber = MutableStateFlow(prefs.cashRegisterNumber)
    val cashRegisterNumber = _cashRegisterNumber.asStateFlow()

    private val _isCashRegisterCommissionEnabled = MutableStateFlow(prefs.isCashRegisterCommissionEnabled)
    val isCashRegisterCommissionEnabled = _isCashRegisterCommissionEnabled.asStateFlow()

    private val _commissionEnabledRegisters = MutableStateFlow(prefs.commissionEnabledRegisters)
    val commissionEnabledRegisters = _commissionEnabledRegisters.asStateFlow()

    fun setCashRegisterNumber(number: String) {
        val cleanNumber = number.trim().ifBlank { "01" }
        prefs.cashRegisterNumber = cleanNumber
        _cashRegisterNumber.value = cleanNumber
    }

    fun setCashRegisterCommissionEnabled(enabled: Boolean) {
        prefs.isCashRegisterCommissionEnabled = enabled
        _isCashRegisterCommissionEnabled.value = enabled
        cloudSyncRepository.enqueueCompanyProfile()
        if (!prefs.supabaseOnly) {
            viewModelScope.launch { firestoreSyncRepository.syncCompanySettingsOnly() }
        }
    }

    fun setCommissionEnabledRegisters(registers: String) {
        prefs.commissionEnabledRegisters = registers.trim()
        _commissionEnabledRegisters.value = registers.trim()
        cloudSyncRepository.enqueueCompanyProfile()
        if (!prefs.supabaseOnly) {
            viewModelScope.launch { firestoreSyncRepository.syncCompanySettingsOnly() }
        }
    }

    fun setCashRegisterCommissionSettings(enabled: Boolean, registers: String) {
        prefs.isCashRegisterCommissionEnabled = enabled
        _isCashRegisterCommissionEnabled.value = enabled
        prefs.commissionEnabledRegisters = registers.trim()
        _commissionEnabledRegisters.value = registers.trim()
        cloudSyncRepository.enqueueCompanyProfile()
        if (!prefs.supabaseOnly) {
            viewModelScope.launch { firestoreSyncRepository.syncCompanySettingsOnly() }
        }
    }

    fun isCommissionActiveForCurrentRegister(): Boolean {
        val allowedRegistersStr = _commissionEnabledRegisters.value.trim()
        val currentReg = _cashRegisterNumber.value.trim()
        if (allowedRegistersStr.isNotBlank()) {
            val list = allowedRegistersStr.split(",").map { it.trim().lowercase() }
            return list.contains(currentReg.lowercase())
        }
        return _isCashRegisterCommissionEnabled.value
    }

    // --- OPTIONAL MINIMUM FIXED PROFIT MARGIN ---
    private val _isMinProfitMarginEnabled = MutableStateFlow(prefs.isMinProfitMarginEnabled)
    val isMinProfitMarginEnabled = _isMinProfitMarginEnabled.asStateFlow()

    private val _minProfitMarginPercent = MutableStateFlow(prefs.minProfitMarginPercent.toDouble())
    val minProfitMarginPercent = _minProfitMarginPercent.asStateFlow()

    fun setMinProfitMarginSettings(enabled: Boolean, percent: Double) {
        val safePercent = percent.coerceAtLeast(0.0)
        prefs.isMinProfitMarginEnabled = enabled
        prefs.minProfitMarginPercent = safePercent.toFloat()
        _isMinProfitMarginEnabled.value = enabled
        _minProfitMarginPercent.value = safePercent
        aiLearningMemory.recordProfitMargin(enabled = enabled, percent = safePercent)
        cloudSyncRepository.enqueueCompanyProfile()
        if (!prefs.supabaseOnly) {
            viewModelScope.launch { firestoreSyncRepository.syncCompanySettingsOnly() }
        }
    }

    // --- LICENSE VALIDATION WITH GOOGLE ---
    private val _licenseGoogleAccount = MutableStateFlow(prefs.licenseGoogleAccount)
    val licenseGoogleAccount = _licenseGoogleAccount.asStateFlow()

    private val _licenseActivatedAt = MutableStateFlow(prefs.licenseActivatedAt)
    val licenseActivatedAt = _licenseActivatedAt.asStateFlow()

    // --- METODOS DE PAGO DEL COBRO ---
    private val _metodosPago = MutableStateFlow(leerMetodosPago())
    val metodosPago = _metodosPago.asStateFlow()

    private fun leerMetodosPago() = MetodosPagoHabilitados(
        divisas = prefs.pagoDivisasHabilitado,
        punto = prefs.pagoPuntoHabilitado,
        biopago = prefs.pagoBiopagoHabilitado,
        efectivoBs = prefs.pagoEfectivoBsHabilitado,
        divisasElectronicas = prefs.pagoDivisasElectronicasHabilitado,
        pagoMovil = prefs.pagoPagoMovilHabilitado,
        cashea = prefs.pagoCasheaHabilitado,
        credito = prefs.pagoCreditoHabilitado
    )

    /** Prende o apaga un metodo de pago del cobro. La clave es una de las de [MetodosPagoHabilitados]. */
    fun setMetodoPagoHabilitado(clave: String, habilitado: Boolean) {
        when (clave) {
            MetodosPagoHabilitados.DIVISAS -> prefs.pagoDivisasHabilitado = habilitado
            MetodosPagoHabilitados.PUNTO -> prefs.pagoPuntoHabilitado = habilitado
            MetodosPagoHabilitados.PAGO_MOVIL -> prefs.pagoPagoMovilHabilitado = habilitado
            MetodosPagoHabilitados.BIOPAGO -> prefs.pagoBiopagoHabilitado = habilitado
            MetodosPagoHabilitados.EFECTIVO_BS -> prefs.pagoEfectivoBsHabilitado = habilitado
            MetodosPagoHabilitados.DIVISAS_ELECTRONICAS -> prefs.pagoDivisasElectronicasHabilitado = habilitado
            MetodosPagoHabilitados.CASHEA -> prefs.pagoCasheaHabilitado = habilitado
            MetodosPagoHabilitados.CREDITO -> prefs.pagoCreditoHabilitado = habilitado
        }
        _metodosPago.value = leerMetodosPago()
    }

    // --- GARANTIA ---
    private val _ofrecerGarantia = MutableStateFlow(prefs.ofrecerGarantia)
    val ofrecerGarantia = _ofrecerGarantia.asStateFlow()

    fun setOfrecerGarantia(valor: Boolean) {
        prefs.ofrecerGarantia = valor
        _ofrecerGarantia.value = valor
        // Apagado no se ofrece nada: se limpia lo que ya estuviera marcado en el carrito.
        if (!valor) {
            _cart.value = _cart.value.map { it.copy(garantiaValor = 0, garantiaUnidad = "") }
        }
    }

    /** Marca o quita la garantia de un renglon del carrito y le pone la duracion. */
    fun setGarantiaCarrito(item: CartItem, valor: Int, unidad: String) {
        val seguro = valor.coerceAtLeast(0)
        val unidadSegura = if (seguro <= 0) "" else unidad
        val actual = _cart.value.toMutableList()
        var index = actual.indexOfFirst { it === item }
        if (index == -1) {
            index = actual.indexOfFirst { it.product.id == item.product.id && it.customPrice == item.customPrice }
        }
        if (index == -1) return
        actual[index] = actual[index].copy(garantiaValor = seguro, garantiaUnidad = unidadSegura)
        _cart.value = actual
    }

    // --- INTERFAZ LIGERA ---
    private val _sinAnimaciones = MutableStateFlow(prefs.sinAnimaciones)
    val sinAnimaciones = _sinAnimaciones.asStateFlow()

    fun setSinAnimaciones(valor: Boolean) {
        prefs.sinAnimaciones = valor
        _sinAnimaciones.value = valor
    }

    // --- ACTUALIZACIONES ---
    private val _buscandoActualizacion = MutableStateFlow(false)
    val buscandoActualizacion = _buscandoActualizacion.asStateFlow()

    private val _resultadoActualizacion = MutableStateFlow(prefs.ultimoResultadoActualizaciones)
    val resultadoActualizacion = _resultadoActualizacion.asStateFlow()

    private val _hayVersionNueva = MutableStateFlow(false)
    val hayVersionNueva = _hayVersionNueva.asStateFlow()

    private val _bloqueoVersion = MutableStateFlow(
        com.example.data.update.VersionMinima.decidir(
            versionInstalada = BuildConfig.VERSION_NAME,
            versionMinima = prefs.versionMinimaRemota,
            publicadaEnMs = prefs.versionMinimaPublicadaEn.takeIf { it > 0L },
            diasGracia = prefs.versionMinimaDiasGracia
        )
    )
    val bloqueoVersion = _bloqueoVersion.asStateFlow()

    /**
     * Busca si hay una version nueva publicada. Nunca bloquea por esto: si la consulta falla,
     * solo deja el mensaje y la app sigue trabajando.
     */
    fun buscarActualizaciones(context: Context) {
        if (_buscandoActualizacion.value) return
        viewModelScope.launch {
            _buscandoActualizacion.value = true
            refrescarVersionMinima()
            val estado = com.example.data.update.Actualizaciones.consultar(context)
            _buscandoActualizacion.value = false
            _hayVersionNueva.value = estado.hayNueva
            val texto = when {
                !estado.consultado -> estado.detalle
                estado.hayNueva -> "Hay una versión nueva publicada. Versión instalada: ${BuildConfig.VERSION_NAME}."
                else -> "Estás al día. Versión instalada: ${BuildConfig.VERSION_NAME}."
            }
            prefs.ultimoResultadoActualizaciones = texto
            prefs.ultimaRevisionActualizaciones = System.currentTimeMillis()
            _resultadoActualizacion.value = texto
        }
    }

    /**
     * Chequeo automatico al abrir la app: como mucho una vez por dia, sin bloquear el arranque.
     *
     * Si hay version nueva y esa publicacion todavia no se aviso, manda una notificacion. Si la
     * consulta falla no hace nada: no se molesta al usuario por algo que no se pudo confirmar.
     */
    fun chequearActualizacionesAlAbrir(context: Context) {
        if (!com.example.data.update.AvisoActualizacion.tocaConsultar(
                ahoraMs = System.currentTimeMillis(),
                ultimaConsultaMs = prefs.ultimaRevisionActualizaciones
            )
        ) {
            return
        }
        viewModelScope.launch {
            val estado = com.example.data.update.Actualizaciones.consultar(context)
            prefs.ultimaRevisionActualizaciones = System.currentTimeMillis()
            if (!estado.consultado) return@launch
            _hayVersionNueva.value = estado.hayNueva
            if (com.example.data.update.AvisoActualizacion.tocaAvisar(
                    estado = estado,
                    fechaAvisadaMs = prefs.ultimaActualizacionAvisadaMs
                )
            ) {
                com.example.utils.UpdateNotificationHelper.notificarVersionNueva(
                    context = context,
                    versionInstalada = BuildConfig.VERSION_NAME
                )
                prefs.ultimaActualizacionAvisadaMs = estado.fechaPublicadaMs ?: 0L
            }
        }
    }

    /** Vuelve a evaluar la version minima contra la instalada, con lo ultimo que se leyo. */
    fun evaluarVersionMinima() {
        _bloqueoVersion.value = com.example.data.update.VersionMinima.decidir(
            versionInstalada = BuildConfig.VERSION_NAME,
            versionMinima = prefs.versionMinimaRemota,
            publicadaEnMs = prefs.versionMinimaPublicadaEn.takeIf { it > 0L },
            diasGracia = prefs.versionMinimaDiasGracia
        )
    }

    /**
     * Lee la version minima de `app_config` y la guarda. Si la consulta falla, deja lo que ya
     * habia y no bloquea nada nuevo: la app sigue trabajando.
     */
    suspend fun refrescarVersionMinima() {
        val config = cloudSyncRepository.fetchAppConfig() ?: run {
            evaluarVersionMinima()
            return
        }
        val minima = config.versionMinima?.trim().orEmpty()
        prefs.versionMinimaRemota = minima
        prefs.versionMinimaPublicadaEn = parsearFechaUtc(config.publicadaEn) ?: 0L
        prefs.versionMinimaDiasGracia = (config.diasGracia
            ?: com.example.data.update.VersionMinima.DIAS_GRACIA_POR_DEFECTO).coerceIn(0, 90)
        prefs.versionMinimaConsultadaEn = System.currentTimeMillis()
        evaluarVersionMinima()
    }

    private fun parsearFechaUtc(valor: String?): Long? {
        val limpio = valor?.trim().orEmpty()
        if (limpio.isBlank()) return null
        val sinFraccion = if (limpio.contains('.')) limpio.substringBefore('.') + limpio.substringAfter('.', "").dropWhile { it != '+' && it != '-' && it != 'Z' } else limpio
        return try {
            val formato = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", java.util.Locale.US)
            formato.parse(sinFraccion)?.time
        } catch (_: Exception) {
            try {
                val formato = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
                formato.timeZone = java.util.TimeZone.getTimeZone("UTC")
                formato.parse(sinFraccion)?.time
            } catch (_: Exception) {
                null
            }
        }
    }

    // --- LICENSE MANAGEMENT & LIMITS ---
    private val _isLicensed = MutableStateFlow(prefs.isLicensed)
    val isLicensed = _isLicensed.asStateFlow()

    private val _licenseKey = MutableStateFlow(prefs.licenseKey)
    val licenseKey = _licenseKey.asStateFlow()

    private val _licenseAdminUser = MutableStateFlow(prefs.licenseAdminUser)
    val licenseAdminUser = _licenseAdminUser.asStateFlow()

    private val _isUnlimitedInventory = MutableStateFlow(prefs.isUnlimitedInventory)
    val isUnlimitedInventory = _isUnlimitedInventory.asStateFlow()

    private val _customProductLimit = MutableStateFlow(prefs.customProductLimit)
    val customProductLimit = _customProductLimit.asStateFlow()

    private val _isUnlimitedDailyInvoices = MutableStateFlow(prefs.isUnlimitedDailyInvoices)
    val isUnlimitedDailyInvoices = _isUnlimitedDailyInvoices.asStateFlow()

    private val _customDailyInvoiceLimit = MutableStateFlow(prefs.customDailyInvoiceLimit)
    val customDailyInvoiceLimit = _customDailyInvoiceLimit.asStateFlow()

    private val _isFullTimeLicense = MutableStateFlow(prefs.isFullTimeLicense)
    val isFullTimeLicense = _isFullTimeLicense.asStateFlow()

    private val _licenseExpiryTimestamp = MutableStateFlow(prefs.licenseExpiryTimestamp)
    val licenseExpiryTimestamp = _licenseExpiryTimestamp.asStateFlow()

    private val _licenseStatus = MutableStateFlow(prefs.licenseStatus)
    val licenseStatus = _licenseStatus.asStateFlow()

    private val _licensePlanCode = MutableStateFlow(prefs.licensePlanCode)
    val licensePlanCode = _licensePlanCode.asStateFlow()

    private val _licensePlanLabel = MutableStateFlow(prefs.licensePlanLabel)
    val licensePlanLabel = _licensePlanLabel.asStateFlow()

    // --- ASSISTANT LICENSE MIRRORS & ACCESS CONTROL (Blocks 1.4, 3, 4) ---
    private val _assistantMode = MutableStateFlow(prefs.assistantMode)
    val assistantMode = _assistantMode.asStateFlow()

    private val _assistantWebSearch = MutableStateFlow(prefs.assistantWebSearch)
    val assistantWebSearch = _assistantWebSearch.asStateFlow()

    private val _assistantDailyTurns = MutableStateFlow(prefs.assistantDailyTurns)
    val assistantDailyTurns = _assistantDailyTurns.asStateFlow()

    private val _assistantDailyLiveMinutes = MutableStateFlow(prefs.assistantDailyLiveMinutes)
    val assistantDailyLiveMinutes = _assistantDailyLiveMinutes.asStateFlow()

    private val _assistantTurnsPerMinute = MutableStateFlow(prefs.assistantTurnsPerMinute)
    val assistantTurnsPerMinute = _assistantTurnsPerMinute.asStateFlow()

    private val _assistantRoles = MutableStateFlow(prefs.assistantRoles)
    val assistantRoles = _assistantRoles.asStateFlow()

    private val _assistantWhenExhausted = MutableStateFlow(prefs.assistantWhenExhausted)
    val assistantWhenExhausted = _assistantWhenExhausted.asStateFlow()

    // --- ORDERS LICENSE MIRRORS ---
    private val _ordersEnabled = MutableStateFlow(prefs.ordersEnabled)
    val ordersEnabled = _ordersEnabled.asStateFlow()

    private val _ordersLabel = MutableStateFlow(prefs.ordersLabel)
    val ordersLabel = _ordersLabel.asStateFlow()

    private val _ordersRoles = MutableStateFlow(prefs.ordersRoles)
    val ordersRoles = _ordersRoles.asStateFlow()

    // --- SMARTLIST286 CATALOG LICENSE MIRRORS ---
    private val _catalogEnabled = MutableStateFlow(prefs.catalogEnabled)
    val catalogEnabled = _catalogEnabled.asStateFlow()

    // Escaner de facturas: interruptor por licencia, igual que asistente, pedidos y catalogo.
    private val _invoiceScannerEnabled = MutableStateFlow(prefs.invoiceScannerEnabled)
    val invoiceScannerEnabled = _invoiceScannerEnabled.asStateFlow()

    private val _invoiceScannerLabel = MutableStateFlow(prefs.invoiceScannerLabel)
    val invoiceScannerLabel = _invoiceScannerLabel.asStateFlow()

    private val _invoiceScannerRoles = MutableStateFlow(prefs.invoiceScannerRoles)
    val invoiceScannerRoles = _invoiceScannerRoles.asStateFlow()

    /** El escaner de facturas solo existe si la licencia lo habilita y el rol lo permite. */
    fun puedeEscanearFacturas(): Boolean {
        if (!prefs.invoiceScannerEnabled) return false
        val user = _currentUser.value
        val esMaestra = BuildConfig.MASTER_USER.isNotBlank() &&
            user?.username?.equals(BuildConfig.MASTER_USER, ignoreCase = true) == true
        return com.example.assistant.AssistantGate.roleAllowed(prefs.invoiceScannerRoles, user?.role, esMaestra)
    }

    private val _catalogLabel = MutableStateFlow(prefs.catalogLabel)
    val catalogLabel = _catalogLabel.asStateFlow()

    private val _catalogRoles = MutableStateFlow(prefs.catalogRoles)
    val catalogRoles = _catalogRoles.asStateFlow()

    private val _catalogProductLimit = MutableStateFlow(prefs.catalogProductLimit)
    val catalogProductLimit = _catalogProductLimit.asStateFlow()

    // --- ORDERS MODULE STATE (P4, P5, P8) ---
    val allOrders: StateFlow<List<Order>> = repository.allOrders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val allOrderItems: StateFlow<List<OrderItem>> = repository.allOrderItems
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val orderReadyAlertOrder: StateFlow<Order?> = firestoreSyncRepository.orderReadyAlertOrder

    private val _activeLinkedOrderCloudId = MutableStateFlow<String?>(null)
    val activeLinkedOrderCloudId = _activeLinkedOrderCloudId.asStateFlow()
    private val _activeLinkedOrderShortage = MutableStateFlow(false)
    // Nota de entrega que se esta facturando: su mercancia ya salio del inventario al crearla.
    private val _activeDeliveryNoteToInvoiceId = MutableStateFlow<Int?>(null)
    private val _pendingOrderCustomer = MutableStateFlow<Pair<String, String>?>(null)
    val pendingOrderCustomer = _pendingOrderCustomer.asStateFlow()
    // Presupuesto que se esta cobrando: se marca FACTURADO recien cuando la venta se registra.
    private val _activeQuoteToInvoiceId = MutableStateFlow<Int?>(null)

    /** Accion que espera confirmacion porque va a reemplazar la venta en curso. */
    data class PendingCartReplace(val description: String, val action: () -> Unit)
    private val _pendingCartReplace = MutableStateFlow<PendingCartReplace?>(null)
    val pendingCartReplace = _pendingCartReplace.asStateFlow()

    fun confirmPendingCartReplace() {
        val pending = _pendingCartReplace.value ?: return
        _pendingCartReplace.value = null
        pending.action()
    }

    fun cancelPendingCartReplace() {
        _pendingCartReplace.value = null
    }

    /** Si hay una venta a medias, pide confirmacion antes de reemplazarla; si no, ejecuta. */
    private fun withCartReplaceGuard(description: String, block: () -> Unit) {
        if (_cart.value.isEmpty()) block() else _pendingCartReplace.value = PendingCartReplace(description, block)
    }

    private val _pendingNavigationRoute = MutableStateFlow<String?>(null)
    val pendingNavigationRoute = _pendingNavigationRoute.asStateFlow()

    private val _loginBlockedMessage = MutableStateFlow<String?>(null)
    val loginBlockedMessage = _loginBlockedMessage.asStateFlow()

    fun clearLoginBlockedMessage() {
        _loginBlockedMessage.value = null
    }

    fun requestNavigateToRoute(route: String) {
        _pendingNavigationRoute.value = route
    }

    fun consumePendingNavigationRoute() {
        _pendingNavigationRoute.value = null
    }

    fun consumePendingOrderCustomer(): Pair<String, String>? {
        val v = _pendingOrderCustomer.value
        _pendingOrderCustomer.value = null
        return v
    }

    fun consumeOrderReadyAlert() {
        firestoreSyncRepository.consumeOrderReadyAlert()
    }

    val assistantUsageTracker = AssistantUsageTracker(prefs)
    val assistantModeController = AssistantModeController()

    private val _assistantLicenseSpec = MutableStateFlow(AssistantLicenseSpec.fromPrefs(prefs))
    val assistantLicenseSpec: StateFlow<AssistantLicenseSpec> = _assistantLicenseSpec.asStateFlow()

    private val _assistantGrant = MutableStateFlow(AssistantGrant.DENIED)
    val assistantGrant: StateFlow<AssistantGrant> = _assistantGrant.asStateFlow()

    val assistantModeState: StateFlow<AssistantModeState> = assistantModeController.state

    private var lastAppContext: Context? = null
    private var assistantSendJob: Job? = null
    private var queuedAssistantTurn: Pair<String, Boolean>? = null
    private var liveDurationJob: Job? = null

    fun setAppContext(context: Context) {
        lastAppContext = context.applicationContext
    }

    private fun isDeviceOnline(): Boolean {
        val ctx = lastAppContext ?: return true
        return try {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: Exception) {
            true
        }
    }

    private fun isCurrentSessionMaster(): Boolean {
        val masterUser = BuildConfig.MASTER_USER.trim()
        val u = _currentUser.value
        return (masterUser.isNotBlank() && u?.username?.equals(masterUser, ignoreCase = true) == true) ||
            isMasterAccount()
    }

    fun refreshAssistantAccessState() {
        val spec = AssistantLicenseSpec.fromPrefs(prefs)
        _assistantLicenseSpec.value = spec
        val grant = AssistantGate.grantFor(
            license = spec,
            user = _currentUser.value,
            isMasterAccount = isCurrentSessionMaster()
        )
        _assistantGrant.value = grant
        val online = isDeviceOnline()
        val liveActive = _isGeminiLiveActive.value &&
            _geminiLiveStatus.value in setOf(
                GeminiLiveStatus.CONNECTING,
                GeminiLiveStatus.CONNECTED_LISTENING,
                GeminiLiveStatus.MODEL_SPEAKING,
                GeminiLiveStatus.PROCESSING_TOOL
            )
        if (liveActive && (!AssistantGate.canUseLive(grant) || assistantUsageTracker.isExhaustedForLive(grant))) {
            stopGeminiLive()
            val notice = if (!AssistantGate.canUseLive(grant)) {
                "Tu licencia ya no incluye el asistente en vivo."
            } else if (grant.whenExhausted == AssistantExhaustedPolicy.BLOCK) {
                "Se agotó la cuota de IA de tu licencia. Se renueva mañana."
            } else {
                "Modo local activo: se agotó la cuota de IA de hoy."
            }
            _assistantMessages.value = _assistantMessages.value + AssistantChatMessage(
                sender = AssistantSender.SYSTEM,
                text = notice
            )
        }
        assistantModeController.refresh(
            grant = grant,
            usageTracker = assistantUsageTracker,
            isOnline = online,
            isLiveSessionActive = _isGeminiLiveActive.value
        )
        ensurePedidosRealtime()
    }

    fun selectAssistantPath(path: AssistantPath) {
        val grant = _assistantGrant.value
        assistantModeController.selectPath(
            path = path,
            grant = grant,
            usageTracker = assistantUsageTracker,
            isOnline = isDeviceOnline(),
            isLiveSessionActive = _isGeminiLiveActive.value
        )
    }

    private val _maxDevices = MutableStateFlow(prefs.maxDevices)
    val maxDevices: StateFlow<Int> = _maxDevices.asStateFlow()

    private val _isDeviceLimitBlocked = MutableStateFlow(prefs.isDeviceLimitBlocked)
    val isDeviceLimitBlocked: StateFlow<Boolean> = _isDeviceLimitBlocked.asStateFlow()

    fun checkDeviceLimit() {
        if (!prefs.isLicensed || isMasterAccount()) {
            prefs.isDeviceLimitBlocked = false
            _isDeviceLimitBlocked.value = false
            return
        }
        viewModelScope.launch {
            val permitido = if (prefs.supabaseOnly) {
                cloudSyncRepository.enforceDeviceLimitInSupabase(_maxDevices.value).getOrDefault(true)
            } else {
                firestoreSyncRepository.enforceDeviceLimit(_maxDevices.value).getOrDefault(true)
            }
            prefs.isDeviceLimitBlocked = !permitido
            _isDeviceLimitBlocked.value = !permitido
        }
    }

    /**
     * Unica regla de "cuenta maestra": correo del administrador, clave maestra o el usuario
     * maestro configurado. La usan tanto la propiedad como isMasterAccount(), para que la
     * pantalla y el asistente no decidan distinto.
     */
    private fun calcularCuentaMaestra(emailRaw: String?, key: String?, username: String?): Boolean {
        val email = emailRaw.orEmpty().trim().lowercase()
        if (email == com.example.data.repository.FirestoreSyncRepository.LICENSE_ADMIN_EMAIL) return true
        if (isMasterKey(key.orEmpty())) return true
        if (BuildConfig.MASTER_USER.isNotBlank() && username?.equals(BuildConfig.MASTER_USER, ignoreCase = true) == true) return true
        return false
    }

    val isMasterAccount: StateFlow<Boolean> = combine(
        _licenseKey,
        googleAuthUserEmail,
        googleAccount,
        _currentUser
    ) { key, authEmail, gEmail, user ->
        val email = authEmail ?: gEmail ?: firestoreSyncRepository.currentUserEmail
        calcularCuentaMaestra(email, key, user?.username)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val lowStockAlertProducts: StateFlow<List<Product>> = allProducts
        .map { products ->
            products
                .filter { it.isLowStockAlertTriggered(products) }
                .sortedWith(
                    compareBy<Product> { it.effectiveStockForAlert(products) > 1e-6 }
                        .thenBy { it.effectiveStockForAlert(products) }
                        .thenBy { it.name.lowercase(java.util.Locale.ROOT) }
                )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // --- SYSTEM NOTIFICATIONS (REAL-TIME ALERTS) ---
    val systemNotifications: StateFlow<List<SystemNotification>> = combine(
        allProducts,
        allOrders,
        _isLicensed,
        _licenseExpiryTimestamp,
        _isFullTimeLicense
    ) { products, orders, licensed, expiry, fullTime ->
        val list = mutableListOf<SystemNotification>()

        // 0. Pedidos por cobrar: van primero, antes que cualquier alerta de inventario.
        avisoDePedidosPendientes(orders)?.let { list.add(it) }

        // 1. Configurable per-product Low Stock & Out-of-Stock check
        val triggeredProducts = products.filter { it.isLowStockAlertTriggered(products) }
        val outOfStock = triggeredProducts.filter { it.isOutOfStockAlertTriggered(products) }
        val lowStockProducts = triggeredProducts.filter { !it.isOutOfStockAlertTriggered(products) }

        if (lowStockProducts.isNotEmpty()) {
            val previewNames = lowStockProducts.take(3).joinToString(", ") { it.name }
            val extra = if (lowStockProducts.size > 3) " y ${lowStockProducts.size - 3} más" else ""
            list.add(SystemNotification(
                id = "low_stock",
                title = "Existencias en Stock Mínimo (${lowStockProducts.size})",
                message = "Alcanzaron su mínimo definido: $previewNames$extra.",
                type = NotificationType.LOW_STOCK
            ))
        }

        if (outOfStock.isNotEmpty()) {
            val previewNames = outOfStock.take(3).joinToString(", ") { it.name }
            val extra = if (outOfStock.size > 3) " y ${outOfStock.size - 3} más" else ""
            list.add(SystemNotification(
                id = "out_of_stock",
                title = "Productos Agotados (${outOfStock.size})",
                message = "Sin existencias en inventario: $previewNames$extra.",
                type = NotificationType.LOW_STOCK
            ))
        }

        // 2. License expiry check
        if (!fullTime) {
            if (licensed && expiry > 0) {
                val now = System.currentTimeMillis()
                val diff = expiry - now
                val days = diff / (24 * 60 * 60 * 1000)
                if (days in 0..7) {
                    list.add(SystemNotification(
                        id = "license_expiry",
                        title = "Licencia por Vencer",
                        message = if (days == 0L) "Tu licencia vence hoy." else "Tu licencia vence en $days días.",
                        type = NotificationType.LICENSE_EXPIRY
                    ))
                } else if (days < 0) {
                    list.add(SystemNotification(
                        id = "license_expired",
                        title = "Licencia Vencida",
                        message = "Tu licencia ha expirado. Favor renovar para continuar con todos los servicios.",
                        type = NotificationType.LICENSE_EXPIRY
                    ))
                }
            } else if (!licensed) {
                list.add(SystemNotification(
                    id = "no_license",
                    title = "Sin Licencia Activa",
                    message = "El sistema está operando en modo limitado. Activa una licencia para acceso total.",
                    type = NotificationType.LICENSE_EXPIRY
                ))
                if (!isMasterAccount()) {
                    val daysLeft = trialDaysLeft()
                    if (isTrialExpired()) {
                        list.add(SystemNotification(
                            id = "trial_expired",
                            title = "Prueba Finalizada",
                            message = "La prueba de 15 días terminó. Registra tu licencia para seguir facturando y exportar.",
                            type = NotificationType.LICENSE_EXPIRY
                        ))
                    } else if (daysLeft <= 3) {
                        list.add(SystemNotification(
                            id = "trial_expiring",
                            title = "Prueba por Vencer",
                            message = "Tu prueba gratis vence en $daysLeft días.",
                            type = NotificationType.LICENSE_EXPIRY
                        ))
                    }
                }
            }
        }

        // 3. System Health / Sync Alerts
        if ((prefs.backupMode == "SUPABASE" || prefs.isCloudConnected) && !cloudSyncRepository.isConfigured()) {
            list.add(SystemNotification(
                id = "cloud_sync_error",
                title = "Error de Sincronización",
                message = "La nube está habilitada pero las credenciales de Supabase no son válidas.",
                type = NotificationType.SYSTEM_ALERT
            ))
        }

        list
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // --- BLUETOOTH & USB THERMAL PRINTER (BLE, CLASSIC & USB OTG) ---
    private val _printerConnectionType = MutableStateFlow(prefs.printerConnectionType)
    val printerConnectionType = _printerConnectionType.asStateFlow()

    private val _printerPaperWidth = MutableStateFlow(prefs.printerPaperWidth)
    val printerPaperWidth = _printerPaperWidth.asStateFlow()

    private val _printerMacAddress = MutableStateFlow(prefs.printerMacAddress)
    val printerMacAddress = _printerMacAddress.asStateFlow()

    private val _printerName = MutableStateFlow(prefs.printerName)
    val printerName = _printerName.asStateFlow()

    private val _printerUsbVendorId = MutableStateFlow(prefs.printerUsbVendorId)
    val printerUsbVendorId = _printerUsbVendorId.asStateFlow()

    private val _printerUsbProductId = MutableStateFlow(prefs.printerUsbProductId)
    val printerUsbProductId = _printerUsbProductId.asStateFlow()

    private val _isFiscalPrinter = MutableStateFlow(prefs.isFiscalPrinter)
    val isFiscalPrinter = _isFiscalPrinter.asStateFlow()

    private val _fiscalPrinterBrand = MutableStateFlow(prefs.fiscalPrinterBrand)
    val fiscalPrinterBrand = _fiscalPrinterBrand.asStateFlow()

    fun setIsFiscalPrinter(enabled: Boolean) {
        prefs.isFiscalPrinter = enabled
        _isFiscalPrinter.value = enabled
    }

    fun setFiscalPrinterBrand(brand: String) {
        prefs.fiscalPrinterBrand = brand
        _fiscalPrinterBrand.value = brand
    }

    // --- IMPRENTA DIGITAL API INTEGRATION ---
    val imprentaDigitalRepository = com.example.data.repository.ImprentaDigitalRepository(
        prefs = prefs,
        // Con sesion de Supabase el numero de control se reserva en la nube; sin ella, la
        // emision sigue con UltimoDocumento o el numero configurado.
        reservaNumero = cloudSyncRepository.supabase?.let { cliente ->
            com.example.data.repository.SupabaseReservaNumeroControl(cliente)
        }
    )

    /** Verificacion opcional de pago movil contra el API de Conciliacion del BDV. */
    val pagoMovilRepository = com.example.data.repository.PagoMovilRepository(prefs)

    /**
     * Registra en la imprenta la retencion de IVA que aplico el cliente sobre una factura
     * emitida y guarda el comprobante en la venta.
     */
    fun registrarRetencionIva(
        saleId: Int,
        numeroComprobante: String,
        fechaComprobante: String,
        baseImponible: Double,
        totalIva: Double,
        totalRetenido: Double,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val sale = repository.getSaleById(saleId)
            if (sale == null) {
                onResult(false, "No se encontró la venta.")
                return@launch
            }
            if (numeroComprobante.isBlank()) {
                onResult(false, "Falta el número del comprobante de retención.")
                return@launch
            }
            val res = imprentaDigitalRepository.aplicarRetencionIva(
                sale,
                com.example.data.repository.RetencionIva(
                    numeroComprobante = numeroComprobante,
                    fechaComprobante = fechaComprobante,
                    baseImponible = baseImponible,
                    totalIva = totalIva,
                    totalRetenido = totalRetenido
                )
            )
            res.onSuccess {
                repository.updateSale(
                    sale.copy(
                        retencionIvaComprobante = numeroComprobante.trim(),
                        retencionIvaFecha = fechaComprobante.trim(),
                        retencionIvaBase = baseImponible,
                        retencionIvaTotal = totalIva,
                        retencionIvaRetenido = totalRetenido
                    )
                )
                onResult(true, "Retención de IVA registrada (comprobante $numeroComprobante).")
            }.onFailure { err ->
                onResult(false, "No se registró la retención de IVA: ${err.message}")
            }
        }
    }

    /** Registra la retencion de ISLR que aplico el cliente sobre una factura emitida. */
    fun registrarRetencionIslr(
        saleId: Int,
        numeroComprobante: String,
        fechaComprobante: String,
        impuestoRetenido: Double,
        rifAgente: String,
        porcentaje: Double,
        codigoOperacion: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val sale = repository.getSaleById(saleId)
            if (sale == null) {
                onResult(false, "No se encontró la venta.")
                return@launch
            }
            if (numeroComprobante.isBlank()) {
                onResult(false, "Falta el número del comprobante de retención.")
                return@launch
            }
            val res = imprentaDigitalRepository.aplicarRetencionIslr(
                sale,
                com.example.data.repository.RetencionIslr(
                    numeroComprobante = numeroComprobante,
                    fechaComprobante = fechaComprobante,
                    impuestoRetenido = impuestoRetenido,
                    rifAgenteRetencion = rifAgente,
                    porcentaje = porcentaje,
                    codigoOperacion = codigoOperacion
                )
            )
            res.onSuccess {
                repository.updateSale(
                    sale.copy(
                        retencionIslrComprobante = numeroComprobante.trim(),
                        retencionIslrFecha = fechaComprobante.trim(),
                        retencionIslrRetenido = impuestoRetenido,
                        retencionIslrRifAgente = rifAgente.trim(),
                        retencionIslrPorcentaje = porcentaje,
                        retencionIslrCodigoOperacion = codigoOperacion.trim()
                    )
                )
                onResult(true, "Retención de ISLR registrada (comprobante $numeroComprobante).")
            }.onFailure { err ->
                onResult(false, "No se registró la retención de ISLR: ${err.message}")
            }
        }
    }

    /**
     * Anula una factura fiscal en dos pasos, en el orden que pide el instructivo: primero la
     * nota de credito y, solo si la imprenta la acepta, la anulacion del documento.
     * Si la nota falla no se llama a Anular y la factura queda como estaba.
     */
    fun anularFacturaFiscal(
        saleId: Int,
        motivo: String,
        devolverStock: Boolean,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val sale = repository.getSaleById(saleId)
            if (sale == null) {
                onResult(false, "No se encontró la venta.")
                return@launch
            }
            val items = repository.getItemsForSaleDirect(saleId)
            val cliente = repository.getCustomerByDocument(sale.customerDocument)
            val nota = imprentaDigitalRepository.emitirNotaFiscal(
                sale = sale,
                items = items,
                tipo = com.example.data.repository.TIPO_NOTA_CREDITO,
                motivo = motivo,
                customerEmail = cliente?.email.orEmpty().ifBlank { sale.customerEmail },
                customerPhone = cliente?.phone.orEmpty(),
                customerAddress = cliente?.address.orEmpty()
            )
            val respNota = nota.getOrNull()
            if (respNota == null) {
                onResult(
                    false,
                    "No se anuló: la nota de crédito falló (${nota.exceptionOrNull()?.message}). " +
                        "La factura queda como estaba y la anulación no se envió."
                )
                return@launch
            }
            val numeroNota = leerNumeroDeRespuesta(respNota)
            val controlNota = numeroControlConAncho(leerControlDeRespuesta(respNota), numeroNota)
            repository.updateSale(sale.copy(notaCreditoNumero = numeroNota, notaCreditoControl = controlNota))

            val anulacion = imprentaDigitalRepository.anularDocumentoFiscal(sale, motivo)
            if (anulacion.isFailure) {
                onResult(
                    false,
                    "Nota de crédito emitida ($numeroNota), pero la anulación falló: " +
                        "${anulacion.exceptionOrNull()?.message}. La venta sigue activa."
                )
                return@launch
            }
            // Recien ahora se anula la venta localmente.
            val ok = repository.voidSale(sale.id, motivo, devolverStock)
            if (ok) {
                cloudSyncRepository.enqueueSaleUpdate(sale.copy(anulada = true))
                onResult(true, "Factura anulada. Nota de crédito $numeroNota, control $controlNota.")
            } else {
                onResult(false, "La imprenta anuló el documento ($numeroNota), pero la venta no se pudo marcar como anulada acá.")
            }
        }
    }

    /**
     * Emite una nota de credito (02) o de debito (03) contra una factura ya emitida.
     * Guarda en la venta el numero y el control de la nota para poder mostrarla despues.
     */
    fun emitirNotaFiscal(
        saleId: Int,
        tipo: String,
        motivo: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            val sale = repository.getSaleById(saleId)
            if (sale == null) {
                onResult(false, "No se encontró la venta.")
                return@launch
            }
            if (tipo == com.example.data.repository.TIPO_NOTA_CREDITO && sale.notaCreditoNumero.isNotBlank()) {
                onResult(false, "Esta factura ya tiene nota de crédito: ${sale.notaCreditoNumero}.")
                return@launch
            }
            if (tipo == com.example.data.repository.TIPO_NOTA_DEBITO && sale.notaDebitoNumero.isNotBlank()) {
                onResult(false, "Esta factura ya tiene nota de débito: ${sale.notaDebitoNumero}.")
                return@launch
            }
            val items = repository.getItemsForSaleDirect(saleId)
            val cliente = repository.getCustomerByDocument(sale.customerDocument)
            val res = imprentaDigitalRepository.emitirNotaFiscal(
                sale = sale,
                items = items,
                tipo = tipo,
                motivo = motivo,
                customerEmail = cliente?.email.orEmpty().ifBlank { sale.customerEmail },
                customerPhone = cliente?.phone.orEmpty(),
                customerAddress = cliente?.address.orEmpty()
            )
            res.onSuccess { resp ->
                val numeroNota = leerNumeroDeRespuesta(resp)
                val controlNota = numeroControlConAncho(leerControlDeRespuesta(resp), numeroNota)
                val actualizada = if (tipo == com.example.data.repository.TIPO_NOTA_CREDITO) {
                    sale.copy(notaCreditoNumero = numeroNota, notaCreditoControl = controlNota)
                } else {
                    sale.copy(notaDebitoNumero = numeroNota, notaDebitoControl = controlNota)
                }
                repository.updateSale(actualizada)
                cloudSyncRepository.enqueueSaleUpdate(actualizada)
                val etiqueta = if (tipo == com.example.data.repository.TIPO_NOTA_CREDITO) "Nota de crédito" else "Nota de débito"
                onResult(true, "$etiqueta emitida: documento $numeroNota, control $controlNota.")
            }.onFailure { err ->
                onResult(false, "No se pudo emitir la nota: ${err.message}")
            }
        }
    }

    /**
     * Reinicia el contador compartido de numeros de control.
     *
     * El numero sale del campo "Numero desde el que intentar" y, si el campo esta vacio, del
     * siguiente al ultimo documento que informa la imprenta. Nunca se reinicia por debajo del
     * ultimo emitido: eso haria que el ciclo vuelva a gastar intentos en numeros ya usados.
     */
    fun reiniciarContadorFiscal(onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val configurado = Regex("(\\d+)$").find(prefs.imprentaNumeroDesde.trim())
                ?.groupValues?.get(1)?.toLongOrNull()
            val ultimo = imprentaDigitalRepository.ultimoNumeroEmitido().getOrNull()
                ?.let { Regex("(\\d+)$").find(it.trim())?.groupValues?.get(1)?.toLongOrNull() }
            val objetivo = configurado ?: ultimo?.plus(1)
            if (objetivo == null) {
                onResult(false, "No se pudo saber por dónde va la imprenta. Probá la conexión primero.")
                return@launch
            }
            if (ultimo != null && objetivo <= ultimo) {
                onResult(
                    false,
                    "La imprenta ya emitió hasta el $ultimo: no se reinicia por debajo de eso. " +
                        "Dejá el campo vacío para arrancar en el ${ultimo + 1}."
                )
                return@launch
            }
            val origen = if (configurado != null) "el número configurado" else "el siguiente al último que emitió la imprenta"
            val res = imprentaDigitalRepository.reiniciarContadorCompartido(objetivo)
            onResult(
                res.isSuccess,
                if (res.isSuccess) "Contador reiniciado en $objetivo (tomado de $origen)."
                else "No se pudo reiniciar: ${res.exceptionOrNull()?.message}"
            )
        }
    }

    fun setPagoMovilVerificacion(enabled: Boolean) {
        prefs.isPagoMovilVerificacionEnabled = enabled
    }

    fun guardarConfigPagoMovil(
        endpoint: String,
        apiKey: String,
        telefonoDestino: String,
        banco: String,
        onResult: (Boolean, String) -> Unit
    ) {
        prefs.pagoMovilEndpoint = endpoint.trim()
        prefs.pagoMovilApiKey = apiKey.trim()
        prefs.pagoMovilTelefonoDestino = telefonoDestino.trim()
        prefs.pagoMovilBanco = banco.trim()
        val falta = pagoMovilRepository.faltaConfiguracion()
        onResult(falta == null, falta ?: "Configuracion de pago movil guardada.")
    }

    /** Manda la consulta de ejemplo del manual: cualquier respuesta prueba el contrato. */
    fun probarPagoMovil(onResult: (Boolean, String) -> Unit) {
        val falta = pagoMovilRepository.faltaConfiguracion()
        if (falta != null) {
            onResult(false, falta)
            return
        }
        viewModelScope.launch {
            val r = pagoMovilRepository.verificar(pagoMovilRepository.consultaDePrueba())
            val detalle = when (r.estado) {
                com.example.data.repository.PagoMovilRepository.Estado.APROBADO ->
                    "El banco respondio: pago encontrado (monto ${r.monto ?: "no informado"})."
                com.example.data.repository.PagoMovilRepository.Estado.NO_ENCONTRADO ->
                    "El banco respondio y no encontro ese pago: ${r.mensaje}"
                com.example.data.repository.PagoMovilRepository.Estado.SIN_CONEXION ->
                    "No se pudo conectar: ${r.mensaje}"
                else -> "El banco respondio con error: ${r.mensaje}"
            }
            onResult(r.estado != com.example.data.repository.PagoMovilRepository.Estado.SIN_CONEXION, detalle)
        }
    }

    /** Guarda en la venta que el pago movil se verifico, con la referencia consultada. */
    fun registrarPagoMovilVerificado(saleId: Int, estado: String, referencia: String, mensaje: String) {
        viewModelScope.launch {
            val sale = repository.getSaleById(saleId) ?: return@launch
            val actualizada = sale.copy(
                pagoMovilEstado = estado,
                pagoMovilReferencia = referencia,
                pagoMovilMensaje = mensaje.take(300)
            )
            repository.updateSale(actualizada)
            cloudSyncRepository.enqueueSaleUpdate(actualizada)
        }
    }

    private val _isImprentaDigitalEnabled = MutableStateFlow(prefs.isImprentaDigitalEnabled)
    val isImprentaDigitalEnabled = _isImprentaDigitalEnabled.asStateFlow()

    /**
     * Ultimo documento que informa la imprenta. No se configura a mano: se pide a la imprenta al
     * abrir Ajustes y se refresca despues de cada emision.
     */
    private val _ultimoNumeroImprenta = MutableStateFlow("")
    val ultimoNumeroImprenta = _ultimoNumeroImprenta.asStateFlow()

    /** Numero de arranque vigente y de donde salio, para mostrarlo en Ajustes. */
    private val _numeroDesde = MutableStateFlow(prefs.imprentaNumeroDesde)
    val numeroDesde = _numeroDesde.asStateFlow()
    private val _numeroDesdeManual = MutableStateFlow(prefs.imprentaNumeroDesdeManual)
    val numeroDesdeManual = _numeroDesdeManual.asStateFlow()

    /** De donde salio el numero que muestra el campo: imprenta, esta caja o el usuario. */
    private val _origenNumeroDesde = MutableStateFlow("")
    val origenNumeroDesde = _origenNumeroDesde.asStateFlow()

    /** Por que no se pudo consultar el ultimo numero, cuando la consulta falla. */
    private val _errorUltimoNumero = MutableStateFlow("")
    val errorUltimoNumero = _errorUltimoNumero.asStateFlow()

    fun refrescarUltimoNumeroImprenta() {
        viewModelScope.launch {
            val res = imprentaDigitalRepository.ultimoNumeroEmitido()
            val deImprenta = res.getOrNull()?.let { texto ->
                Regex("(\\d+)$").find(texto.trim())?.groupValues?.get(1)?.toLongOrNull()
            }
            // Si la imprenta informa menos que lo ya emitido desde esta caja, manda el local.
            val deLaCaja = allSales.value
                .filter { it.fiscalStatus == "EMITIDA" && it.fiscalDocNumber.isNotBlank() }
                .mapNotNull { Regex("(\\d+)$").find(it.fiscalDocNumber)?.groupValues?.get(1)?.toLongOrNull() }
                .maxOrNull()
            if (deImprenta == null && deLaCaja == null) {
                _errorUltimoNumero.value = res.exceptionOrNull()?.message
                    ?: "La imprenta no informó el último documento."
                return@launch
            }
            _errorUltimoNumero.value = ""
            val ultimo = maxOf(deImprenta ?: 0L, deLaCaja ?: 0L)
            _ultimoNumeroImprenta.value = ultimo.toString().padStart(8, '0')
            _origenNumeroDesde.value =
                if (deLaCaja != null && (deImprenta == null || deLaCaja >= deImprenta)) ORIGEN_CAJA
                else ORIGEN_IMPRENTA
            // El campo sigue al mayor, salvo que el usuario haya cargado uno mas alto a mano.
            val actual = Regex("(\\d+)$").find(prefs.imprentaNumeroDesde.trim())
                ?.groupValues?.get(1)?.toLongOrNull()
            val manualMasAlto = prefs.imprentaNumeroDesdeManual && actual != null && actual > ultimo
            if (!manualMasAlto) {
                prefs.imprentaNumeroDesde = ultimo.toString().padStart(8, '0')
                _numeroDesde.value = prefs.imprentaNumeroDesde
                prefs.imprentaNumeroDesdeManual = false
                _numeroDesdeManual.value = false
            }
        }
    }

    private val _imprentaDigitalBaseUrl = MutableStateFlow(prefs.imprentaDigitalBaseUrl)
    val imprentaDigitalBaseUrl = _imprentaDigitalBaseUrl.asStateFlow()

    private val _imprentaDigitalUser = MutableStateFlow(prefs.imprentaDigitalUser)
    val imprentaDigitalUser = _imprentaDigitalUser.asStateFlow()

    private val _imprentaFallbackEmail = MutableStateFlow(prefs.imprentaFallbackEmail)
    val imprentaFallbackEmail = _imprentaFallbackEmail.asStateFlow()

    fun setImprentaDigitalEnabled(enabled: Boolean) {
        prefs.isImprentaDigitalEnabled = enabled
        _isImprentaDigitalEnabled.value = enabled
        viewModelScope.launch { cloudSyncRepository.pushImprentaSettings() }
    }

    fun setImprentaDigitalFallbackEmail(email: String) {
        prefs.imprentaFallbackEmail = email.trim()
        _imprentaFallbackEmail.value = prefs.imprentaFallbackEmail
        viewModelScope.launch { cloudSyncRepository.pushImprentaSettings() }
    }

    fun setImprentaDigitalConfig(
        baseUrl: String,
        user: String,
        pass: String,
        fallbackEmail: String = "",
        onResult: (Boolean, String) -> Unit
    ) {
        val cleanUrl = com.example.utils.ReglasFiscales.normalizarUrl(baseUrl)
        val cleanUser = user.trim()
        val cleanPass = pass.trim()
        // No se inventa una direccion: si falta, se avisa y no se guarda nada.
        val falta = com.example.utils.ReglasFiscales.faltaConfiguracion(
            cleanUrl,
            cleanUser,
            cleanPass.ifBlank { prefs.imprentaDigitalPassword }
        )
        if (falta != null) {
            onResult(false, falta)
            return
        }
        prefs.imprentaDigitalBaseUrl = cleanUrl
        prefs.imprentaDigitalUser = cleanUser
        if (cleanPass.isNotBlank()) {
            prefs.imprentaDigitalPassword = cleanPass
        }
        prefs.imprentaFallbackEmail = fallbackEmail.trim()
        _imprentaDigitalBaseUrl.value = prefs.imprentaDigitalBaseUrl
        _imprentaDigitalUser.value = cleanUser
        _imprentaFallbackEmail.value = prefs.imprentaFallbackEmail
        // La configuracion queda respaldada con la cuenta para los demas dispositivos.
        viewModelScope.launch { cloudSyncRepository.pushImprentaSettings() }

        viewModelScope.launch {
            val res = imprentaDigitalRepository.authenticate()
            res.onSuccess {
                onResult(true, "¡Configuración guardada y autenticación exitosa en Imprenta Digital API!")
            }.onFailure { err ->
                onResult(false, "Configuración guardada, pero falló la autenticación: ${err.message}")
            }
        }
    }

    /**
     * Prueba de conexion desde Ajustes: valida que este todo configurado, pide el
     * token y devuelve un mensaje concreto de lo que fallo.
     */
    /** Numero de documento desde el que intentar emitir. Vacio = desde UltimoDocumento. */
    fun setImprentaNumeroDesde(valor: String) {
        val limpio = valor.filter { it.isDigit() }
        prefs.imprentaNumeroDesde = limpio
        // Si escribe algo, el numero pasa a ser suyo hasta que emita de nuevo.
        prefs.imprentaNumeroDesdeManual = limpio.isNotBlank()
        _numeroDesde.value = limpio
        _numeroDesdeManual.value = prefs.imprentaNumeroDesdeManual
        if (limpio.isNotBlank()) _origenNumeroDesde.value = ORIGEN_MANUAL
    }

    /** Codigo de sucursal con el que se emite. */
    fun setImprentaSucursal(valor: String) {
        prefs.imprentaSucursal = valor
    }

    fun testImprentaDigitalAuth(onResult: (Boolean, String) -> Unit) {
        imprentaDigitalRepository.faltaConfiguracion()?.let { falta ->
            onResult(false, falta)
            return
        }
        val direccion = imprentaDigitalRepository.direccionBase()
        val avisoUrl = com.example.utils.ReglasFiscales.avisoDeUrl(direccion)
        viewModelScope.launch {
            val res = imprentaDigitalRepository.authenticate()
            res.onSuccess {
                val extra = if (avisoUrl != null) " Ojo: $avisoUrl" else ""
                onResult(true, "Conexion OK. La API respondio y entrego el token ($direccion).$extra")
            }.onFailure { err ->
                val detalle = err.message?.takeIf { it.isNotBlank() }
                    ?: err.localizedMessage
                    ?: "sin detalle"
                onResult(false, "No se pudo conectar con $direccion. Respuesta: $detalle")
            }
        }
    }

    fun setPrinterConfig(
        connectionType: String,
        macOrId: String,
        name: String,
        usbVendorId: Int = -1,
        usbProductId: Int = -1,
        paperWidth: String = prefs.printerPaperWidth
    ) {
        prefs.printerConnectionType = connectionType
        prefs.printerMacAddress = macOrId.trim()
        prefs.printerName = name.trim()
        prefs.printerUsbVendorId = usbVendorId
        prefs.printerUsbProductId = usbProductId
        prefs.printerPaperWidth = paperWidth

        _printerConnectionType.value = connectionType
        _printerMacAddress.value = macOrId.trim()
        _printerName.value = name.trim()
        _printerUsbVendorId.value = usbVendorId
        _printerUsbProductId.value = usbProductId
        _printerPaperWidth.value = paperWidth
    }

    fun setPrinterPaperWidth(width: String) {
        prefs.printerPaperWidth = width
        _printerPaperWidth.value = width
    }

    fun unlinkPrinter() {
        prefs.printerConnectionType = "BLE_FUNPRINT"
        prefs.printerMacAddress = ""
        prefs.printerName = ""
        prefs.printerUsbVendorId = -1
        prefs.printerUsbProductId = -1
        prefs.printerUsbDeviceName = ""

        _printerConnectionType.value = "BLE_FUNPRINT"
        _printerMacAddress.value = ""
        _printerName.value = ""
        _printerUsbVendorId.value = -1
        _printerUsbProductId.value = -1
    }

    fun isPrinterConfigured(): Boolean {
        return _printerMacAddress.value.isNotBlank() || _printerUsbVendorId.value != -1
    }

    fun printSaleTicket(
        context: android.content.Context,
        sale: Sale,
        items: List<SaleItem>,
        onStatus: ((String) -> Unit)? = null,
        onResult: (Boolean, String) -> Unit
    ) {
        if (!isPrinterConfigured()) {
            onResult(false, "No hay ninguna impresora configurada")
            return
        }

        viewModelScope.launch {
            try {
                val widthLabel = if (prefs.printerPaperWidth.contains("80")) "80mm (576px)" else "58mm (384px)"
                onStatus?.invoke("Generando formato de factura $widthLabel...")
                val bitmap = com.example.ui.components.TicketUtils.generateTicketBitmap(context, prefs, sale, items)
                val printerManager = com.example.utils.ThermalPrinterManager(context)
                val result = printerManager.printUniversal(prefs, bitmap, onStatus)
                result.onSuccess {
                    onResult(true, "Factura enviada a la impresora y confirmada.")
                }.onFailure { err ->
                    onResult(false, err.message ?: "Error al imprimir en el dispositivo térmico")
                }
            } catch (e: Exception) {
                onResult(false, e.message ?: "Error desconocido al procesar impresión")
            }
        }
    }

    fun printDeliveryNoteTicket(
        context: android.content.Context,
        note: DeliveryNote,
        items: List<DeliveryNoteItem>,
        onStatus: ((String) -> Unit)? = null,
        onResult: (Boolean, String) -> Unit
    ) {
        if (!isPrinterConfigured()) {
            onResult(false, "No hay ninguna impresora configurada")
            return
        }

        viewModelScope.launch {
            try {
                val widthLabel = if (prefs.printerPaperWidth.contains("80")) "80mm (576px)" else "58mm (384px)"
                onStatus?.invoke("Generando nota de entrega $widthLabel...")
                val bitmap = com.example.ui.components.TicketUtils.generateDeliveryNoteBitmap(context, prefs, note, items)
                val printerManager = com.example.utils.ThermalPrinterManager(context)
                val result = printerManager.printUniversal(prefs, bitmap, onStatus)
                result.onSuccess {
                    onResult(true, "Nota de entrega enviada a la impresora y confirmada.")
                }.onFailure { err ->
                    onResult(false, err.message ?: "Error al imprimir en el dispositivo térmico")
                }
            } catch (e: Exception) {
                onResult(false, e.message ?: "Error al procesar impresión")
            }
        }
    }

    fun printQuoteTicket(
        context: android.content.Context,
        quote: Quote,
        items: List<QuoteItem>,
        onStatus: ((String) -> Unit)? = null,
        onResult: (Boolean, String) -> Unit
    ) {
        if (!isPrinterConfigured()) {
            onResult(false, "No hay ninguna impresora configurada")
            return
        }

        viewModelScope.launch {
            try {
                val widthLabel = if (prefs.printerPaperWidth.contains("80")) "80mm (576px)" else "58mm (384px)"
                onStatus?.invoke("Generando presupuesto $widthLabel...")
                val bitmap = com.example.ui.components.TicketUtils.generateQuoteTicketBitmap(context, prefs, quote, items)
                val printerManager = com.example.utils.ThermalPrinterManager(context)
                val result = printerManager.printUniversal(prefs, bitmap, onStatus)
                result.onSuccess {
                    onResult(true, "Presupuesto enviado a la impresora y confirmado.")
                }.onFailure { err ->
                    onResult(false, err.message ?: "Error al imprimir en el dispositivo térmico")
                }
            } catch (e: Exception) {
                onResult(false, e.message ?: "Error al procesar impresión")
            }
        }
    }

    fun printTestTicket(
        context: android.content.Context,
        onStatus: ((String) -> Unit)? = null,
        onResult: (Boolean, String) -> Unit
    ) {
        if (!isPrinterConfigured()) {
            onResult(false, "No hay ninguna impresora configurada")
            return
        }

        viewModelScope.launch {
            try {
                val printerManager = com.example.utils.ThermalPrinterManager(context)
                val bitmap = printerManager.generateTestTicketBitmap(prefs)
                val result = printerManager.printUniversal(prefs, bitmap, onStatus)
                result.onSuccess {
                    onResult(true, "Prueba enviada a la impresora y confirmada.")
                }.onFailure { err ->
                    onResult(false, err.message ?: "Error al enviar prueba a la impresora")
                }
            } catch (e: Exception) {
                onResult(false, e.message ?: "Error en la prueba de impresión")
            }
        }
    }

    /**
     * Modo prueba de la impresora fiscal: manda la secuencia de ejemplo y devuelve la traza cruda
     * (comandos, bytes, lo que contesto cada uno y el estado). No toca ninguna venta.
     */
    fun probarImpresoraFiscal(
        context: android.content.Context,
        onTraza: (String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val emisor = com.example.fiscal.EmisorFiscal(
                    com.example.fiscal.TransporteUsbFiscal(
                        context = context,
                        vendorId = prefs.printerUsbVendorId,
                        productId = prefs.printerUsbProductId
                    )
                )
                val comandos = com.example.fiscal.ProtocoloHka.secuenciaDePrueba(
                    rifEmisor = prefs.storeRif,
                    razonSocial = prefs.storeName,
                    direccion = prefs.storeAddress
                )
                onTraza(emisor.probar(comandos))
            } catch (e: Exception) {
                onTraza("Error en la prueba: ${e.message}")
            }
        }
    }

    fun printFiscalTestTicket(
        context: android.content.Context,
        onStatus: (String) -> Unit,
        onResult: (Boolean, String) -> Unit
    ) {
        if (!isPrinterConfigured()) {
            onResult(false, "No hay ninguna impresora configurada")
            return
        }

        viewModelScope.launch {
            try {
                val printerManager = com.example.utils.ThermalPrinterManager(context)
                val fiscalPayload = com.example.utils.FiscalPrinterHelper.buildFiscalTestCommands(
                    brand = prefs.fiscalPrinterBrand
                )
                val result = printerManager.printFiscalCommands(prefs, fiscalPayload, onStatus)
                result.onSuccess {
                    onResult(true, "Prueba enviada a la impresora. Esto no verifica emisión fiscal: la emisión por impresora física todavía no está implementada.")
                }.onFailure { err ->
                    onResult(false, err.message ?: "Error en protocolo de impresora fiscal")
                }
            } catch (e: Exception) {
                onResult(false, e.message ?: "Error al enviar comandos a la impresora fiscal")
            }
        }
    }

    private val _cartDiscountUsd = MutableStateFlow(0.0)
    val cartDiscountUsd = _cartDiscountUsd.asStateFlow()

    fun setCartDiscountUsd(amount: Double) {
        _cartDiscountUsd.value = if (amount > 0.0) amount else 0.0
    }

    fun isMasterKey(code: String): Boolean {
        val masterKey = BuildConfig.MASTER_LICENSE_KEY
        if (masterKey.isBlank()) return false
        return code.trim() == masterKey
    }

    fun isMasterAccount(): Boolean {
        val email = googleAuthUserEmail.value ?: googleAccount.value ?: firestoreSyncRepository.currentUserEmail
        return calcularCuentaMaestra(email, _licenseKey.value, _currentUser.value?.username)
    }

    fun getMaxProductsAllowed(): Int {
        return if (!_isLicensed.value) 10
        else if (_isUnlimitedInventory.value) Int.MAX_VALUE
        else _customProductLimit.value
    }

    fun getMaxDailyInvoicesAllowed(): Int {
        return if (!_isLicensed.value) 5
        else if (_isUnlimitedDailyInvoices.value) Int.MAX_VALUE
        else _customDailyInvoiceLimit.value
    }

    fun getTodaySalesCount(): Int {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startOfDay = cal.timeInMillis
        return allSales.value.count { it.timestamp >= startOfDay }
    }

    fun getTodayMovementsCount(): Int {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val startOfDay = cal.timeInMillis
        // Las ventas anuladas ya no llegan aca (allSales las excluye). Notas y presupuestos
        // anulados tampoco cuentan para el cupo.
        return allSales.value.count { it.timestamp >= startOfDay } +
            allDeliveryNotes.value.count { it.timestamp >= startOfDay && it.status != "ANULADO" } +
            allQuotes.value.count { it.timestamp >= startOfDay && it.status != "ANULADO" }
    }

    private fun movementLimitMessage(): String {
        val maxAllowed = getMaxDailyInvoicesAllowed()
        return if (!_isLicensed.value) {
            "Límite diario alcanzado: La versión sin licencia permite un máximo de $maxAllowed movimientos al día (ventas, notas de entrega y presupuestos). El administrador debe registrar una clave de licencia para facturación ilimitada."
        } else {
            "Límite diario alcanzado: Has alcanzado el límite configurado de $maxAllowed movimientos por día (ventas, notas de entrega y presupuestos) para esta licencia."
        }
    }

    fun trialDaysLeft(): Int {
        if (prefs.firstLaunchAt == 0L) return 15
        val elapsed = System.currentTimeMillis() - prefs.firstLaunchAt
        return (15 - elapsed / (24L * 60L * 60L * 1000L)).toInt().coerceAtLeast(0)
    }

    fun isTrialExpired(): Boolean = !prefs.isLicensed && !isMasterAccount() && trialDaysLeft() <= 0

    // Exportar el catalogo tampoco se bloquea: es informacion del cliente.
    fun exportProductsBlocked(): Boolean = false

    fun canAddMoreProducts(): Boolean {
        val count = allProducts.value.size
        return count < getMaxProductsAllowed()
    }

    fun canProcessMoreInvoicesToday(): Boolean {
        val todayCount = getTodayMovementsCount()
        return todayCount < getMaxDailyInvoicesAllowed()
    }

    fun activateLicense(
        key: String,
        adminUser: String = "admin",
        unlimitedInventory: Boolean = true,
        productLimit: Int = 50,
        unlimitedInvoices: Boolean = true,
        invoiceLimit: Int = 30,
        onResultMsg: ((String) -> Unit)? = null
    ) {
        if (key.isBlank()) return

        val cleanKey = key.trim()
        val isMaster = isMasterKey(cleanKey)
        val now = System.currentTimeMillis()
        val activeGoogleAcc = (_googleAuthUserEmail.value
            ?: _supabaseEmail.value
            ?: prefs.ownerEmail.ifBlank { prefs.googleAccount }).trim().lowercase()

        if (isMaster) {
            prefs.isLicensed = true
            prefs.licenseKey = cleanKey
            prefs.licenseAdminUser = adminUser
            if (activeGoogleAcc.isNotBlank()) {
                prefs.licenseGoogleAccount = activeGoogleAcc
                _licenseGoogleAccount.value = activeGoogleAcc
            }
            prefs.isFullTimeLicense = true
            prefs.isUnlimitedInventory = true
            prefs.customProductLimit = 999999
            prefs.isUnlimitedDailyInvoices = true
            prefs.customDailyInvoiceLimit = 999999
            prefs.licenseActivatedAt = now
            prefs.licenseExpiryTimestamp = 0L
            prefs.licenseStatus = "ACTIVE (MASTER)"
            prefs.licensePlanCode = "LIFETIME"
            prefs.licensePlanLabel = "Permanente"

            refreshCompanyAndLicenseStateFromPrefs()
            triggerLicenseBackupSync()
            onResultMsg?.invoke("¡Licencia Maestra activada correctamente!")
            return
        } else {
            viewModelScope.launch {
                if (activeGoogleAcc.isBlank()) {
                    onResultMsg?.invoke("Para activar la licencia necesitas iniciar sesión con tu cuenta de Google.")
                    return@launch
                }
                val remoto = cloudSyncRepository.checkRemoteAccountLicense(activeGoogleAcc)
                if (remoto == null) {
                    onResultMsg?.invoke("No se pudo verificar el código en Supabase. Revisa tu conexión e inténtalo de nuevo.")
                    return@launch
                }
                if (remoto.licenseKey != cleanKey || !remoto.isCurrentlyValid(now)) {
                    onResultMsg?.invoke("Código no válido o vencido. Verifícalo con el administrador.")
                    return@launch
                }
                prefs.lastLicenseServerCheck = now
                _lastLicenseServerCheck.value = now
                applyRemoteUserLicenseRecord(remoto, adminUserFallback = adminUser, now = now)
                refreshCompanyAndLicenseStateFromPrefs()
                triggerLicenseBackupSync()
                onResultMsg?.invoke("¡Licencia registrada y activada en Supabase!")
            }
        }
    }

    private fun applyRemoteUserLicenseRecord(
        record: com.example.data.local.UserLicenseRecord,
        adminUserFallback: String = prefs.licenseAdminUser.ifBlank { "admin" },
        now: Long = System.currentTimeMillis()
    ) {
        val effStatus = record.effectiveStatus(now)
        val valid = record.isCurrentlyValid(now)
        val normalizedEmail = record.googleAccount.trim().lowercase()

        prefs.isLicensed = valid
        prefs.licenseStatus = effStatus
        if (record.licenseKey.isNotBlank()) prefs.licenseKey = record.licenseKey
        prefs.licenseAdminUser = adminUserFallback
        if (normalizedEmail.isNotBlank()) prefs.licenseGoogleAccount = normalizedEmail
        if (prefs.licenseActivatedAt == 0L) prefs.licenseActivatedAt = now
        prefs.licenseExpiryTimestamp = record.expiryTimestamp

        val resolvedPlanLabel = record.planLabel?.takeIf { it.isNotBlank() }
            ?: if (record.expiryTimestamp == 0L && valid) "Permanente" else "Plan Activo"
        val resolvedPlanCode = record.planCode?.takeIf { it.isNotBlank() }
            ?: if (record.expiryTimestamp == 0L && valid) "LIFETIME" else "1_MONTH"

        prefs.licensePlanCode = if (valid) resolvedPlanCode else "NONE"
        prefs.licensePlanLabel = if (valid) resolvedPlanLabel else when (effStatus) {
            "DISABLED" -> "Desactivada"
            "EXPIRED" -> "Vencida"
            else -> "Sin Licencia"
        }

        prefs.isFullTimeLicense = record.fullTime ?: (valid && record.expiryTimestamp == 0L)
        prefs.isUnlimitedInventory = record.unlimitedInventory ?: valid
        prefs.customProductLimit = record.customProductLimit ?: if (valid) 999999 else 10
        prefs.isUnlimitedDailyInvoices = record.unlimitedDailyInvoices ?: valid
        prefs.customDailyInvoiceLimit = record.customDailyInvoiceLimit ?: if (valid) 999999 else 5
        prefs.maxDevices = (record.maxDevices ?: prefs.maxDevices).coerceAtLeast(1)

        // Assistant, Orders, Catalog flags from user_licenses
        prefs.assistantMode = record.resolvedAssistantMode()
        prefs.assistantWebSearch = record.resolvedAssistantWebSearch()
        prefs.assistantDailyTurns = record.resolvedAssistantDailyTurns()
        prefs.assistantDailyLiveMinutes = record.resolvedAssistantDailyLiveMinutes()
        prefs.assistantTurnsPerMinute = record.resolvedAssistantTurnsPerMinute()
        prefs.assistantRoles = record.resolvedAssistantRoles()
        prefs.assistantWhenExhausted = record.resolvedAssistantWhenExhausted()

        prefs.ordersEnabled = valid && record.resolvedOrdersEnabled()
        prefs.ordersLabel = record.resolvedOrdersLabel()
        prefs.ordersRoles = record.resolvedOrdersRoles()

        prefs.invoiceScannerEnabled = valid && record.resolvedInvoiceScannerEnabled()
        prefs.invoiceScannerLabel = record.resolvedInvoiceScannerLabel()
        prefs.invoiceScannerRoles = record.resolvedInvoiceScannerRoles()

        prefs.catalogEnabled = valid && record.resolvedCatalogEnabled()
        prefs.catalogLabel = record.resolvedCatalogLabel()
        prefs.catalogRoles = record.resolvedCatalogRoles()
        prefs.catalogProductLimit = record.resolvedCatalogProductLimit()
    }

    /**
     * Checks Supabase `user_licenses` (Bloque 6 single source of truth) and updates local license state.
     * Offline failures never block POS operation.
     */
    fun checkLicenseStatusWithServer(onResult: ((Boolean, String) -> Unit)? = null) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val googleAcc = (_googleAuthUserEmail.value
                ?: _supabaseEmail.value
                ?: _googleAccount.value.ifBlank { prefs.ownerEmail.ifBlank { prefs.googleAccount } }).trim().lowercase()

            // Local expiry check first
            if (prefs.isLicensed && prefs.licenseExpiryTimestamp > 0L && now >= prefs.licenseExpiryTimestamp) {
                prefs.isLicensed = false
                prefs.licenseStatus = "EXPIRED"
                _isLicensed.value = false
                _licenseStatus.value = "EXPIRED"
            }

            if (googleAcc.isBlank()) {
                if (_isLicensed.value) {
                    onResult?.invoke(true, "Licencia activa en modo local.")
                } else {
                    onResult?.invoke(false, "Inicia sesión con Google para verificar tu licencia en Supabase.")
                }
                return@launch
            }

            refrescarVersionMinima()
            val remoteRecord = cloudSyncRepository.checkRemoteAccountLicense(googleAcc)
            if (remoteRecord != null) {
                prefs.lastLicenseServerCheck = now
                _lastLicenseServerCheck.value = now
                applyRemoteUserLicenseRecord(remoteRecord, now = now)
                refreshCompanyAndLicenseStateFromPrefs()

                if (remoteRecord.isCurrentlyValid(now)) {
                    val daysLeft = if (remoteRecord.expiryTimestamp > now) {
                        ((remoteRecord.expiryTimestamp - now) / (1000L * 60L * 60L * 24L)).toInt() + 1
                    } else 0
                    val detail = if (remoteRecord.expiryTimestamp == 0L) {
                        "Licencia Supabase activa (${prefs.licensePlanLabel} • Permanente) para $googleAcc."
                    } else {
                        "Licencia Supabase activa (${prefs.licensePlanLabel} • $daysLeft días restantes) para $googleAcc."
                    }
                    onResult?.invoke(true, detail)
                } else {
                    val reason = when (remoteRecord.effectiveStatus(now)) {
                        "DISABLED" -> "La licencia de $googleAcc está desactivada en la nube."
                        "EXPIRED" -> "La licencia de $googleAcc ha vencido."
                        else -> "La cuenta $googleAcc no tiene una licencia activa en Supabase."
                    }
                    onResult?.invoke(false, reason)
                }
            } else {
                // Offline / unreachable: preserve last known local state
                if (_isLicensed.value) {
                    onResult?.invoke(true, "Licencia activa en modo local (sin conexión a Supabase).")
                } else {
                    onResult?.invoke(false, "El producto no está licenciado. Inicia sesión con Google o verifica tu conexión.")
                }
            }
        }
    }

    fun updateLicenseLimits(
        unlimitedInventory: Boolean,
        productLimit: Int,
        unlimitedInvoices: Boolean,
        invoiceLimit: Int
    ) {
        if (!isMasterAccount()) return
        prefs.isUnlimitedInventory = unlimitedInventory
        prefs.customProductLimit = productLimit
        prefs.isUnlimitedDailyInvoices = unlimitedInvoices
        prefs.customDailyInvoiceLimit = invoiceLimit

        _isUnlimitedInventory.value = unlimitedInventory
        _customProductLimit.value = productLimit
        _isUnlimitedDailyInvoices.value = unlimitedInvoices
        _customDailyInvoiceLimit.value = invoiceLimit
        triggerLicenseBackupSync()
    }

    /** Quitar la licencia deja la caja limitada: solo lo puede hacer un administrador. */
    fun canDeactivateLicense(): Boolean {
        val role = _currentUser.value?.role?.uppercase() ?: return isMasterAccount()
        return role == "ADMIN" || role == "ADMINISTRADOR" || isMasterAccount()
    }

    fun deactivateLicense(): Boolean {
        if (!canDeactivateLicense()) return false
        prefs.isLicensed = false
        prefs.licenseKey = ""
        prefs.licenseAdminUser = ""
        prefs.isFullTimeLicense = false
        prefs.isUnlimitedInventory = false
        prefs.customProductLimit = 10
        prefs.isUnlimitedDailyInvoices = false
        prefs.customDailyInvoiceLimit = 5
        prefs.licenseGoogleAccount = ""
        prefs.licenseActivatedAt = 0L
        prefs.licenseExpiryTimestamp = 0L
        prefs.licenseStatus = "LIMITED"
        prefs.licensePlanCode = "NONE"
        prefs.licensePlanLabel = "Sin Licencia"

        _isLicensed.value = false
        _licenseKey.value = ""
        _licenseAdminUser.value = ""
        _isFullTimeLicense.value = false
        _isUnlimitedInventory.value = false
        _customProductLimit.value = 10
        _isUnlimitedDailyInvoices.value = false
        _customDailyInvoiceLimit.value = 5
        _licenseGoogleAccount.value = ""
        _licenseActivatedAt.value = 0L
        _licenseExpiryTimestamp.value = 0L
        _licenseStatus.value = "LIMITED"
        _licensePlanCode.value = "NONE"
        _licensePlanLabel.value = "Sin Licencia"
        triggerLicenseBackupSync()
        return true
    }

    private fun triggerLicenseBackupSync() {
        if (!prefs.supabaseOnly) {
            viewModelScope.launch {
                firestoreSyncRepository.uploadEncryptedJsonBackup(skipIfLocalEmptyAndRemoteExists = false)
            }
        }
    }

    private fun refreshCompanyAndLicenseStateFromPrefs() {
        _storeName.value = prefs.storeName
        _storeRif.value = prefs.storeRif
        _storePhone.value = prefs.storePhone
        _storeAddress.value = prefs.storeAddress
        _companyRegisteredAt.value = prefs.companyRegisteredAt
        _companyGoogleAccount.value = prefs.companyGoogleAccount
        _isCompanyRegistered.value = prefs.isCompanyRegistered
        if (prefs.lastBcvRate > 0f) {
            _bcvRate.value = prefs.lastBcvRate.toDouble()
        }

        val now = System.currentTimeMillis()
        if (prefs.isLicensed && prefs.licenseExpiryTimestamp > 0L && now >= prefs.licenseExpiryTimestamp) {
            prefs.isLicensed = false
            prefs.licenseStatus = "EXPIRED"
        }

        _isLicensed.value = prefs.isLicensed
        _licenseKey.value = prefs.licenseKey
        _licenseAdminUser.value = prefs.licenseAdminUser
        _licenseGoogleAccount.value = prefs.licenseGoogleAccount
        _licenseActivatedAt.value = prefs.licenseActivatedAt
        _isUnlimitedInventory.value = prefs.isUnlimitedInventory
        _customProductLimit.value = prefs.customProductLimit
        _isUnlimitedDailyInvoices.value = prefs.isUnlimitedDailyInvoices
        _customDailyInvoiceLimit.value = prefs.customDailyInvoiceLimit
        _isFullTimeLicense.value = prefs.isFullTimeLicense
        _licenseExpiryTimestamp.value = prefs.licenseExpiryTimestamp
        _licenseStatus.value = prefs.licenseStatus
        _licensePlanCode.value = prefs.licensePlanCode
        _licensePlanLabel.value = prefs.licensePlanLabel
        _maxDevices.value = prefs.maxDevices

        _assistantMode.value = prefs.assistantMode
        _assistantWebSearch.value = prefs.assistantWebSearch
        _assistantDailyTurns.value = prefs.assistantDailyTurns
        _assistantDailyLiveMinutes.value = prefs.assistantDailyLiveMinutes
        _assistantTurnsPerMinute.value = prefs.assistantTurnsPerMinute
        _assistantRoles.value = prefs.assistantRoles
        _assistantWhenExhausted.value = prefs.assistantWhenExhausted

        _ordersEnabled.value = prefs.ordersEnabled
        _ordersLabel.value = prefs.ordersLabel
        _ordersRoles.value = prefs.ordersRoles

        _invoiceScannerEnabled.value = prefs.invoiceScannerEnabled
        _invoiceScannerLabel.value = prefs.invoiceScannerLabel
        _invoiceScannerRoles.value = prefs.invoiceScannerRoles

        _catalogEnabled.value = prefs.catalogEnabled
        _catalogLabel.value = prefs.catalogLabel
        _catalogRoles.value = prefs.catalogRoles
        _catalogProductLimit.value = prefs.catalogProductLimit

        if (BuildConfig.MASTER_USER.isNotBlank() && _currentUser.value?.username?.equals(BuildConfig.MASTER_USER, ignoreCase = true) == true) {
            _isLicensed.value = true
            _isUnlimitedInventory.value = true
            _isUnlimitedDailyInvoices.value = true
            _isFullTimeLicense.value = true
        }
        refreshAssistantAccessState()
    }

    // --- COMPANY UNIQUE REGISTRATION ---

    private fun isPlaceholderCompany(name: String, rif: String): Boolean {
        val n = name.trim()
        val r = rif.trim()
        val defName = n.isBlank() || n.equals("Mi Tienda", ignoreCase = true)
        val defRif = r.isBlank() || r.equals("J-00000000-0", ignoreCase = true) || r == "00000000"
        return defName && defRif
    }

    fun registerCompany(
        name: String,
        rif: String,
        phone: String,
        address: String
    ): Result<Unit> {
        val cleanName = name.trim()
        val cleanRif = rif.trim().uppercase()
        val cleanPhone = phone.trim()
        val cleanAddress = address.trim()

        if (cleanName.isBlank()) {
            return Result.failure(IllegalArgumentException("El nombre de la empresa no puede estar vacío."))
        }
        if (cleanRif.isBlank()) {
            return Result.failure(IllegalArgumentException("El RIF no puede estar vacío."))
        }

        val googleAcc = (_googleAuthUserEmail.value ?: _supabaseEmail.value ?: _googleAccount.value).trim()
        val now = if (prefs.companyRegisteredAt > 0L) prefs.companyRegisteredAt else System.currentTimeMillis()

        prefs.storeName = cleanName
        prefs.storeRif = cleanRif
        prefs.storePhone = cleanPhone
        prefs.storeAddress = cleanAddress
        prefs.companyGoogleAccount = googleAcc
        prefs.companyRegisteredAt = now
        prefs.isCompanyRegistered = true

        _storeName.value = cleanName
        _storeRif.value = cleanRif
        _storePhone.value = cleanPhone
        _storeAddress.value = cleanAddress
        _companyGoogleAccount.value = googleAcc
        _companyRegisteredAt.value = now
        _isCompanyRegistered.value = true

        cloudSyncRepository.enqueueCompanyProfile()
        cloudSyncRepository.registerDeviceInSupabase(cleanName)
        if (!prefs.supabaseOnly) {
            viewModelScope.launch {
                firestoreSyncRepository.syncCompanyProfile(cleanName, cleanRif, cleanPhone, cleanAddress)
            }
        }

        return Result.success(Unit)
    }

    fun updateCompanyProfile(
        newName: String,
        newRif: String,
        newPhone: String,
        newAddress: String
    ): Result<Unit> {
        val cleanName = newName.trim()
        val cleanRif = newRif.trim().uppercase()
        val cleanPhone = newPhone.trim()
        val cleanAddress = newAddress.trim()

        if (cleanName.isBlank()) {
            return Result.failure(IllegalArgumentException("El nombre de la empresa no puede estar vacío."))
        }
        if (cleanRif.isBlank()) {
            return Result.failure(IllegalArgumentException("El RIF no puede estar vacío."))
        }

        prefs.storeName = cleanName
        prefs.storeRif = cleanRif
        prefs.storePhone = cleanPhone
        prefs.storeAddress = cleanAddress
        prefs.isCompanyRegistered = true

        _storeName.value = cleanName
        _storeRif.value = cleanRif
        _storePhone.value = cleanPhone
        _storeAddress.value = cleanAddress
        _isCompanyRegistered.value = true

        aiLearningMemory.recordStoreFact("Nombre de la tienda", cleanName, listOf("nombre", "razon social"))
        aiLearningMemory.recordStoreFact("RIF de la tienda", cleanRif, listOf("rif", "fiscal", "seniat"))
        if (cleanPhone.isNotBlank()) {
            aiLearningMemory.recordStoreFact("Teléfono de la tienda", cleanPhone, listOf("telefono", "contacto", "whatsapp"))
        }
        if (cleanAddress.isNotBlank()) {
            aiLearningMemory.recordStoreFact("Dirección de la tienda", cleanAddress, listOf("direccion", "ubicacion", "local"))
        }

        cloudSyncRepository.enqueueCompanyProfile()
        cloudSyncRepository.registerDeviceInSupabase(cleanName)
        if (!prefs.supabaseOnly) {
            viewModelScope.launch {
                firestoreSyncRepository.syncCompanyProfile(cleanName, cleanRif, cleanPhone, cleanAddress)
            }
        }
        return Result.success(Unit)
    }

    fun updateCompanyContact(newPhone: String, newAddress: String) {
        val cleanPhone = newPhone.trim()
        val cleanAddress = newAddress.trim()
        prefs.storePhone = cleanPhone
        prefs.storeAddress = cleanAddress
        _storePhone.value = cleanPhone
        _storeAddress.value = cleanAddress
        if (cleanPhone.isNotBlank()) {
            aiLearningMemory.recordStoreFact("Teléfono de la tienda", cleanPhone, listOf("telefono", "contacto", "whatsapp"))
        }
        if (cleanAddress.isNotBlank()) {
            aiLearningMemory.recordStoreFact("Dirección de la tienda", cleanAddress, listOf("direccion", "ubicacion", "local"))
        }
        cloudSyncRepository.enqueueCompanyProfile()
        if (!prefs.supabaseOnly) {
            viewModelScope.launch {
                firestoreSyncRepository.syncCompanyProfile(_storeName.value, _storeRif.value, cleanPhone, cleanAddress)
            }
        }
    }

    fun updateStoreLogo(path: String) {
        prefs.storeLogoPath = path
        _storeLogoPath.value = path
        // El logo tambien se guarda como data URL para compartirlo con la web por la cuenta.
        viewModelScope.launch {
            val dataUrl = StoreLogoSync.encodeFileToDataUrl(prefs.appContext, path)
            if (dataUrl.isNotBlank()) {
                prefs.storeLogoDataUrl = dataUrl
                prefs.storeLogoUpdatedAtMs = System.currentTimeMillis()
                cloudSyncRepository.pushStoreLogo()
                publicarLogoEnTienda(dataUrl)
            }
        }
    }

    /**
     * Sube el logo a la tienda web (negocios.logo_url) para que la pagina publica y el
     * panel muestren el mismo logo que la app. Necesita la sesion del catalogo; si no
     * hay sesion o la cuenta no tiene tienda, se queda callado y no rompe nada.
     */
    private suspend fun publicarLogoEnTienda(dataUrl: String) {
        try {
            val commaIndex = dataUrl.indexOf(',')
            if (commaIndex <= 0) return
            val bytes = android.util.Base64.decode(dataUrl.substring(commaIndex + 1), android.util.Base64.DEFAULT)
            if (bytes.isEmpty()) return
            val repo = CatalogoRepository(prefs.appContext, prefs)
            repo.supabase.cargarSesionGuardada()
            if (repo.supabase.usuarioId() == null) return
            val negocio = repo.buscarNegocioDelDueno().getOrNull() ?: return
            if (negocio.id.isBlank()) return
            repo.subirLogoNegocio(negocio.id, bytes)
        } catch (_: Exception) {
            // El logo local ya quedo guardado; la tienda se puede actualizar luego.
        }
    }

    /**
     * Al abrir la app: si hay un logo local y la tienda web todavia no tiene ninguno,
     * lo publica solo. Asi el arreglo se ve apenas se instala la version nueva, sin
     * tener que volver a elegir el logo.
     */
    private suspend fun sincronizarLogoConTienda() {
        try {
            val dataUrl = prefs.storeLogoDataUrl
            if (dataUrl.isBlank()) return
            val commaIndex = dataUrl.indexOf(',')
            if (commaIndex <= 0) return
            val repo = CatalogoRepository(prefs.appContext, prefs)
            repo.supabase.cargarSesionGuardada()
            if (repo.supabase.usuarioId() == null) return
            val negocio = repo.buscarNegocioDelDueno().getOrNull() ?: return
            if (negocio.id.isBlank()) return
            // Si la tienda ya tiene logo, no lo pisamos: puede haberlo puesto el panel web.
            if (!negocio.logoUrl.isNullOrBlank()) return
            val bytes = android.util.Base64.decode(dataUrl.substring(commaIndex + 1), android.util.Base64.DEFAULT)
            if (bytes.isEmpty()) return
            repo.subirLogoNegocio(negocio.id, bytes)
        } catch (_: Exception) {
            // Si falla, no molesta: se reintenta la proxima vez que se abra la app.
        }
    }

    private val _lastPartialBackupTimestamp = MutableStateFlow(prefs.lastPartialBackupTimestamp)
    val lastPartialBackupTimestamp = _lastPartialBackupTimestamp.asStateFlow()

    fun setBackupModeGoogle(
        email: String,
        onRestoreCompleted: ((Boolean, String) -> Unit)? = null
    ) {
        applyBackendChoice(email, "SUPABASE")
        viewModelScope.launch {
            cloudSyncRepository.registerDeviceInSupabase(prefs.storeName)
            val res = cloudSyncRepository.runInitialMigrationIfNeeded(
                firestoreBackupLoader = { firestoreSyncRepository.fetchLatestEncryptedBackup() }
            )
            refreshCompanyAndLicenseStateFromPrefs()
            res.fold(
                onSuccess = { mig ->
                    if (mig != null) {
                        onRestoreCompleted?.invoke(true, "Sincronización con Supabase lista (${mig.productsCount} productos).")
                    } else {
                        onRestoreCompleted?.invoke(false, "Conectado a Supabase ($email).")
                    }
                },
                onFailure = { err ->
                    onRestoreCompleted?.invoke(
                        false,
                        err.message ?: "Modo local activo ($email): el inventario no se está subiendo a la nube."
                    )
                }
            )
        }
    }

    fun setBackupModeOffline() {
        prefs.backupMode = "OFFLINE_LOCAL"
        _backupMode.value = "OFFLINE_LOCAL"
    }

    fun resetBackupMode() {
        prefs.backupMode = ""
        _backupMode.value = null
    }

    /**
     * Cambia la clave de Supabase del propio cliente. La clave local de este telefono (el PIN de
     * los usuarios) es otra cosa y no se toca aqui.
     */
    fun cambiarClaveNube(
        claveActual: String,
        claveNueva: String,
        confirmacion: String,
        onResult: (Boolean, String) -> Unit
    ) {
        when {
            claveActual.isBlank() -> {
                onResult(false, "Escribe tu contraseña actual.")
                return
            }
            claveNueva.isBlank() -> {
                onResult(false, "Escribe la contraseña nueva.")
                return
            }
            claveNueva.length < 6 -> {
                onResult(false, "La contraseña nueva debe tener al menos 6 caracteres.")
                return
            }
            claveNueva != confirmacion -> {
                onResult(false, "La contraseña nueva y la confirmación no coinciden.")
                return
            }
            claveNueva == claveActual -> {
                onResult(false, "La contraseña nueva debe ser distinta de la actual.")
                return
            }
        }
        viewModelScope.launch {
            cloudSyncRepository.cambiarClaveSupabase(claveActual, claveNueva)
                .onSuccess {
                    onResult(true, "Contraseña cambiada. Úsala la próxima vez que entres con el correo del negocio.")
                }
                .onFailure { err ->
                    onResult(false, err.message ?: "No se pudo cambiar la contraseña.")
                }
        }
    }

    fun changeCloudPassword(
        currentPass: String,
        newPass: String,
        confirmPass: String,
        onResult: (Boolean, String) -> Unit
    ) {
        val cleanCurrent = currentPass.trim()
        val cleanNew = newPass.trim()
        val cleanConfirm = confirmPass.trim()

        if (cleanCurrent.isEmpty()) {
            onResult(false, "Ingrese su contraseña actual.")
            return
        }
        if (cleanNew.isEmpty()) {
            onResult(false, "Ingrese la nueva contraseña.")
            return
        }
        if (cleanConfirm.isEmpty()) {
            onResult(false, "Confirme la nueva contraseña.")
            return
        }
        if (cleanNew != cleanConfirm) {
            onResult(false, "La nueva contraseña y la confirmación no coinciden.")
            return
        }
        if (cleanNew.length < 4) {
            onResult(false, "La nueva contraseña debe tener al menos 4 caracteres.")
            return
        }

        val targetUser = _currentUser.value?.username?.ifBlank { null } ?: "admin"

        viewModelScope.launch {
            val localUser = repository.getUserByUsername(targetUser)
            if (localUser == null) {
                onResult(false, "No se encontró el usuario local '$targetUser'.")
                return@launch
            }
            if (localUser.pin != cleanCurrent) {
                onResult(false, "La contraseña actual no coincide.")
                return@launch
            }
            val updated = localUser.copy(pin = cleanNew)
            repository.updateUser(updated)
            if (_currentUser.value?.id == updated.id) {
                _currentUser.value = updated
            }
            cloudSyncRepository.enqueueUser(updated)
            if (!prefs.supabaseOnly) {
                firestoreSyncRepository.syncPosUser(updated)
            }
            onResult(true, "¡Contraseña actualizada localmente y encolada para Supabase!")
        }
    }

    init {
        if (prefs.firstLaunchAt == 0L) prefs.firstLaunchAt = System.currentTimeMillis()
        cloudSyncRepository.logStartupConfigStatus()
        persistOwnerIdentityFromFirebase()
        if (prefs.isCompanyRegistered && isPlaceholderCompany(prefs.storeName, prefs.storeRif)) {
            prefs.isCompanyRegistered = false
            _isCompanyRegistered.value = false
        }
        refreshCompanyAndLicenseStateFromPrefs()
        checkDeviceLimit()
        checkAndForceDailyBcvRateUpdate()
        completarCodigosFaltantes()

        viewModelScope.launch {
            kotlinx.coroutines.delay(6_000)
            sincronizarLogoConTienda()
        }

        viewModelScope.launch {
            firestoreSyncRepository.encryptedBackupAppliedAt.collect { appliedAt ->
                if (appliedAt > 0L) {
                    refreshCompanyAndLicenseStateFromPrefs()
                }
            }
        }

        viewModelScope.launch {
            firestoreSyncRepository.companyProfile.collect { profile ->
                if (profile != null && !prefs.supabaseOnly) {
                    if (profile.bcvRate > 1.0) {
                        _bcvRate.value = profile.bcvRate
                    }
                    _isMinProfitMarginEnabled.value = profile.minProfitMarginEnabled
                    _minProfitMarginPercent.value = profile.minProfitMarginPercent
                    _isCashRegisterCommissionEnabled.value = profile.cashRegisterCommissionEnabled
                    _commissionEnabledRegisters.value = profile.commissionEnabledRegisters

                    if (!isPlaceholderCompany(profile.storeName, profile.storeRif)) {
                        if (profile.storeName.isNotBlank() && !profile.storeName.equals("Mi Tienda", ignoreCase = true)) {
                            _storeName.value = profile.storeName
                        }
                        if (profile.storeRif.isNotBlank() && !profile.storeRif.equals("J-00000000-0", ignoreCase = true) && profile.storeRif != "00000000") {
                            _storeRif.value = profile.storeRif
                        }
                        if (profile.storePhone.isNotBlank() && profile.storePhone != "0000-0000000") {
                            _storePhone.value = profile.storePhone
                        }
                        if (profile.storeAddress.isNotBlank() && profile.storeAddress != "Dirección") {
                            _storeAddress.value = profile.storeAddress
                        }
                        if (profile.googleEmail.isNotBlank()) {
                            _companyGoogleAccount.value = profile.googleEmail
                        }
                        _isCompanyRegistered.value = true
                    }
                }
            }
        }

        viewModelScope.launch {
            try {
                val masterUser = BuildConfig.MASTER_USER
                val masterPin = BuildConfig.MASTER_PIN
                if (repository.getUsersCount() == 0) {
                    if (masterUser.isNotBlank() && masterPin.isNotBlank()) {
                        repository.insertUser(User(username = masterUser, pin = masterPin, role = "ADMIN", canEarnCommission = false))
                    }
                    repository.insertUser(User(username = "admin", pin = "1234", role = "ADMIN", canEarnCommission = false))
                    repository.insertUser(User(username = "supervisor", pin = "0000", role = "SUPERVISOR", canEarnCommission = false))
                    repository.insertUser(User(username = "caja", pin = "1111", role = "CASHIER", canEarnCommission = true))
                } else {
                    val oldDefault = repository.getUserByUsername("default")
                    if (oldDefault != null) {
                        repository.deleteUser(oldDefault)
                    }
                    if (masterUser.isNotBlank() && masterPin.isNotBlank() &&
                        repository.getUserByUsername(masterUser) == null
                    ) {
                        repository.insertUser(User(username = masterUser, pin = masterPin, role = "ADMIN", canEarnCommission = false))
                    }
                }
            } catch (e: Throwable) {
                android.util.Log.e("PosViewModel", "Error al inicializar usuarios base: ${e.message}")
            }

            try {
                if (cloudSyncRepository.isConfigured() && cloudSyncRepository.hasActiveSupabaseSession()) {
                    cloudSyncRepository.startSync()
                    ensurePedidosRealtime()
                }
                if (!prefs.supabaseOnly && !googleAuthUserEmail.value.isNullOrBlank()) {
                    firestoreSyncRepository.startSync()
                }

                try {
                    repository.dedupeCustomersAndSuppliers()
                } catch (e: Throwable) {
                    android.util.Log.e("PosViewModel", "Error deduplicating customers/suppliers: ${e.message}")
                }

                if (prefs.fiscalNextNumber == 0) {
                    val maxExisting = repository.allSalesIncludingVoided.firstOrNull().orEmpty()
                        .mapNotNull { it.fiscalDocNumber.trim().toIntOrNull() }
                        .maxOrNull() ?: 0
                    prefs.fiscalNextNumber = maxExisting + 1
                }
                if (prefs.isImprentaDigitalEnabled) {
                    syncPendingFiscalInvoices(null, null)
                }

                val legacy = repository.getUserByUsername("Olivtech")
                if (legacy != null && legacy.pin == "Sr4K1L!") {
                    val nuevoPin = (java.security.SecureRandom().nextInt(900000) + 100000).toString()
                    val updatedLegacy = legacy.copy(pin = nuevoPin)
                    repository.updateUser(updatedLegacy)
                    cloudSyncRepository.enqueueUser(updatedLegacy)
                    if (!prefs.supabaseOnly) {
                        firestoreSyncRepository.syncPosUser(updatedLegacy)
                    }
                    _legacyPinNotice.value = nuevoPin
                }
            } catch (e: Throwable) {
                android.util.Log.e("PosViewModel", "Error al inicializar sincronización: ${e.message}")
            }
        }
        refreshRate()
    }

    suspend fun login(username: String, pin: String): Boolean {
        val cleanUser = username.trim()
        val cleanPin = pin.trim()
        val masterUser = BuildConfig.MASTER_USER
        val masterPin = BuildConfig.MASTER_PIN
        if (masterUser.isNotBlank() && masterPin.isNotBlank() &&
            cleanUser.equals(masterUser, ignoreCase = true) && cleanPin == masterPin
        ) {
            val dbMasterUser = repository.getUserByUsername(masterUser) ?: User(
                username = masterUser,
                pin = masterPin,
                role = "ADMIN",
                canEarnCommission = false
            ).also { repository.insertUser(it) }
            _currentUser.value = dbMasterUser
            prefs.isLicensed = true
            prefs.isUnlimitedInventory = true
            prefs.isUnlimitedDailyInvoices = true
            prefs.isFullTimeLicense = true
            prefs.licenseStatus = "Licencia Completa y Servicios Ilimitados ($masterUser)"
            _isLicensed.value = true
            _isUnlimitedInventory.value = true
            _isUnlimitedDailyInvoices.value = true
            _isFullTimeLicense.value = true
            _licenseStatus.value = "Licencia Completa y Servicios Ilimitados ($masterUser)"
            refreshAssistantAccessState()
            return true
        }

        val user = repository.getUserByUsername(cleanUser)
        if (user != null && user.pin == cleanPin) {
            if (user.role.equals("ORDERS", ignoreCase = true) && !prefs.ordersEnabled) {
                _loginBlockedMessage.value = "El módulo Pedidos no está activo en esta licencia"
                return false
            }
            _loginBlockedMessage.value = null
            _currentUser.value = user
            refreshAssistantAccessState()
            checkLicenseStatusWithServer()
            checkAndForceDailyBcvRateUpdate()
            return true
        }
        return false
    }

    fun logout() {
        stopGeminiLive()
        _currentUser.value = null
        refreshAssistantAccessState()
    }

    /** Aviso para la pantalla cuando la tasa no se pudo actualizar: no se queda callado. */
    private val _avisoTasaBcv = MutableStateFlow<String?>(null)
    val avisoTasaBcv = _avisoTasaBcv.asStateFlow()

    fun consumirAvisoTasaBcv() {
        _avisoTasaBcv.value = null
    }

    /**
     * Al entrar se consulta la tasa en vivo (antes se hacia una vez por dia y quedaba una tasa
     * vieja todo el dia). Si falla, no se usa la vieja: se avisa y se pide a mano.
     */
    private fun checkAndForceDailyBcvRateUpdate() {
        viewModelScope.launch {
            val rate = tasaEnVivo()
            if (rate != null) {
                prefs.lastBcvAutoUpdateTimestamp = System.currentTimeMillis()
                android.util.Log.i("PosViewModel", "Tasa BCV consultada: $rate (valor ${prefs.lastBcvRateDate})")
            }
        }
    }

    fun forceVerifyBcvRateOnEntry(context: android.content.Context) {
        viewModelScope.launch {
            val rate = tasaEnVivo()
            if (rate != null) {
                prefs.lastBcvAutoUpdateTimestamp = System.currentTimeMillis()
            } else {
                android.widget.Toast.makeText(
                    context.applicationContext,
                    "No se pudo consultar la tasa del BCV. Escribila a mano para cobrar en bolívares.",
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    fun changePin(userId: Int, newPin: String) {
        viewModelScope.launch {
            val user = repository.getUserById(userId)
            if (user != null) {
                val updated = user.copy(pin = newPin)
                repository.updateUser(updated)
                cloudSyncRepository.enqueueUser(updated)
                if (!prefs.supabaseOnly) firestoreSyncRepository.syncPosUser(updated)
                if (_currentUser.value?.id == userId) {
                    _currentUser.value = updated
                }
            }
        }
    }

    fun addUser(username: String, pin: String, role: String) {
        viewModelScope.launch {
            val canEarn = if (role.equals("SUPERVISOR", ignoreCase = true)) false else true
            val user = User(username = username, pin = pin, role = role, canEarnCommission = canEarn)
            repository.insertUser(user)
            cloudSyncRepository.enqueueUser(user)
            if (!prefs.supabaseOnly) firestoreSyncRepository.syncPosUser(user)
        }
    }

    fun insertUser(user: User) {
        viewModelScope.launch {
            val adjusted = if (user.role.equals("SUPERVISOR", ignoreCase = true)) user.copy(canEarnCommission = false) else user
            repository.insertUser(adjusted)
            cloudSyncRepository.enqueueUser(adjusted)
            if (!prefs.supabaseOnly) firestoreSyncRepository.syncPosUser(adjusted)
        }
    }

    fun updateUser(user: User) {
        viewModelScope.launch {
            val adjusted = if (user.role.equals("SUPERVISOR", ignoreCase = true)) user.copy(canEarnCommission = false) else user
            repository.updateUser(adjusted)
            cloudSyncRepository.enqueueUser(adjusted)
            if (!prefs.supabaseOnly) firestoreSyncRepository.syncPosUser(adjusted)
            if (_currentUser.value?.id == user.id) {
                _currentUser.value = adjusted
                refreshAssistantAccessState()
            }
        }
    }

    fun updateUserAvatarAndPin(user: User, newPin: String, newAvatarUrl: String) {
        viewModelScope.launch {
            val updated = user.copy(
                pin = if (newPin.isNotBlank()) newPin else user.pin,
                avatarUrl = newAvatarUrl
            )
            repository.updateUser(updated)
            cloudSyncRepository.enqueueUser(updated)
            if (!prefs.supabaseOnly) firestoreSyncRepository.syncPosUser(updated)
            if (_currentUser.value?.id == user.id) {
                _currentUser.value = updated
            }
        }
    }

    fun deleteUser(user: User) {
        viewModelScope.launch {
            repository.deleteUser(user)
            cloudSyncRepository.enqueueUserDelete(user)
            if (!prefs.supabaseOnly) firestoreSyncRepository.syncPosUserDelete(user)
        }
    }

    /** Cuanto vale una tasa consultada antes de volver a preguntar: 5 minutos. */
    private val tasaEnVivoVigenciaMs = 5 * 60 * 1000L

    /**
     * La tasa para operar, consultada en vivo.
     *
     * Si hay una tasa pedida a mano, vale esa: la escribio el dueno a proposito. Si la ultima
     * consulta tiene menos de 5 minutos, se usa esa para no golpear la fuente en cada pantalla.
     * Si no, se consulta ahora. Si la consulta falla NO se usa la vieja por su cuenta: se avisa,
     * se deja la tasa en cero y el cajero la escribe a mano.
     */
    private suspend fun tasaEnVivo(): Double? {
        val manual = prefs.lastBcvRateManual
        val guardada = prefs.lastBcvRate.toDouble()
        if (manual && guardada > 1.0) return guardada
        val ahora = System.currentTimeMillis()
        if (guardada > 1.0 && ahora - prefs.lastBcvRateAt <= tasaEnVivoVigenciaMs) return guardada

        val fresca = repository.fetchLatestBcvRateOrNull()
        if (fresca != null && fresca > 1.0) {
            prefs.lastBcvRate = fresca.toFloat()
            prefs.lastBcvRateAt = ahora
            prefs.lastBcvRateManual = false
            prefs.lastBcvRateFromNetwork = true
            _bcvRate.value = fresca
            _avisoTasaBcv.value = null
            return fresca
        }
        // No se pudo consultar: no se sigue con la vieja como si fuera de hoy.
        prefs.lastBcvRateManual = false
        _bcvRate.value = 0.0
        _avisoTasaBcv.value =
            "No se pudo consultar la tasa del BCV. Escribila a mano para cobrar en bolívares."
        return null
    }

    /** Consulta la tasa ahora (boton de la tasa y al abrir la pantalla de cobro). */
    fun refrescarTasaEnVivo() {
        viewModelScope.launch { tasaEnVivo() }
    }

    fun refreshRate() {
        viewModelScope.launch { tasaEnVivo() }
    }

    fun setBcvRate(rate: Double) {
        if (rate > 0) {
            _bcvRate.value = rate
            prefs.lastBcvRate = rate.toFloat()
            prefs.lastBcvRateAt = System.currentTimeMillis()
            prefs.lastBcvRateManual = true
            _avisoTasaBcv.value = null
            cloudSyncRepository.enqueueCompanyProfile()
            viewModelScope.launch {
                if (!prefs.supabaseOnly) firestoreSyncRepository.syncCompanySettingsOnly()
            }
        }
    }

    fun addSupplier(name: String, documentId: String, phone: String, address: String) {
        viewModelScope.launch {
            val supplier = Supplier(
                name = name,
                documentId = documentId,
                phone = phone,
                address = address
            )
            val id = repository.insertSupplierAndGetId(supplier).toInt()
            val saved = supplier.copy(id = id)
            cloudSyncRepository.enqueueSupplier(saved)
            if (!prefs.supabaseOnly) firestoreSyncRepository.syncSupplier(saved)
        }
    }

    /** Linea de una compra cargada a mano: que producto entra, cuanto y a que costo unitario. */
    data class PurchaseLineInput(
        val productId: Int,
        val quantity: Double,
        val unitCostUsd: Double = 0.0
    )

    fun addPurchaseInvoice(
        supplierId: Int,
        invoiceNumber: String,
        totalAmount: Double,
        description: String = "",
        timestamp: Long = System.currentTimeMillis(),
        isPaid: Boolean = false,
        dueDate: Long = 0L,
        paymentNotes: String = "",
        subtotalUsd: Double = 0.0,
        taxAmountUsd: Double = 0.0,
        retencionIvaUsd: Double = 0.0,
        retencionIvaPercentage: Double = 0.0,
        retencionIslrUsd: Double = 0.0,
        retencionIslrPercentage: Double = 0.0,
        withholdingVoucherNumber: String = "",
        withholdingStatus: String = "NO_APLICA",
        items: List<PurchaseLineInput> = emptyList()
    ) {
        viewModelScope.launch {
            val inv = PurchaseInvoice(
                supplierId = supplierId,
                invoiceNumber = invoiceNumber,
                timestamp = timestamp,
                totalAmount = totalAmount,
                description = description,
                isPaid = isPaid,
                paidTimestamp = if (isPaid) System.currentTimeMillis() else 0L,
                dueDate = dueDate,
                paymentNotes = paymentNotes,
                subtotalUsd = subtotalUsd,
                taxAmountUsd = taxAmountUsd,
                retencionIvaUsd = retencionIvaUsd,
                retencionIvaPercentage = retencionIvaPercentage,
                retencionIslrUsd = retencionIslrUsd,
                retencionIslrPercentage = retencionIslrPercentage,
                withholdingVoucherNumber = withholdingVoucherNumber,
                withholdingStatus = withholdingStatus
            )
            val id = repository.insertPurchaseInvoiceAndGetId(inv).toInt()
            val savedInv = inv.copy(id = id)
            val supplier = repository.allSuppliers.firstOrNull()?.find { it.id == supplierId }
            cloudSyncRepository.enqueuePurchaseInvoice(savedInv, supplier)
            if (!prefs.supabaseOnly) firestoreSyncRepository.syncPurchaseInvoice(savedInv, supplier)

            // La compra manual suma existencias igual que la escaneada: es el mismo documento.
            if (items.isNotEmpty()) {
                val catalogSnapshot = repository.allProducts.firstOrNull().orEmpty()
                for (line in items) {
                    if (line.quantity <= 0.0001) continue
                    val product = repository.getProductById(line.productId) ?: continue
                    if (product.isRecipe || product.isCombo) continue
                    val nuevoCosto = if (line.unitCostUsd > product.costPriceUsd + 0.0001) line.unitCostUsd else product.costPriceUsd
                    val updated = product.copy(
                        stock = product.stock + line.quantity,
                        costPriceUsd = nuevoCosto
                    )
                    repository.updateProduct(updated)
                    cloudSyncRepository.enqueueProductUpdateWithoutStock(updated, catalogSnapshot, line.quantity)
                    if (!prefs.supabaseOnly) {
                        firestoreSyncRepository.syncAiBatchInventoryUpdates(
                            listOf(
                                com.example.data.repository.AiBatchProductUpdate(
                                    product = updated,
                                    stockDelta = line.quantity,
                                    isNewProduct = false,
                                    oldProductBeforeEdit = product
                                )
                            )
                        )
                    }
                }
            }
        }
    }

    fun addExpense(
        category: String,
        invoiceNumber: String,
        amountUsd: Double,
        paymentMethod: String,
        description: String = "",
        timestamp: Long = System.currentTimeMillis(),
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            // Sin tasa no se inventa 1,0: el gasto queda en dolares y el equivalente en bolivares
            // en cero, en vez de decir que un dolar vale un bolivar.
            val rate = _bcvRate.value
            val amountBs = amountUsd * rate
            val registeredUser = _currentUser.value?.username ?: "Administrador"

            val expense = Expense(
                category = category,
                invoiceNumber = invoiceNumber.trim(),
                amountUsd = amountUsd,
                amountBs = amountBs,
                bcvRateUsed = rate,
                paymentMethod = paymentMethod,
                description = description.trim(),
                timestamp = timestamp,
                registeredBy = registeredUser
            )
            repository.insertExpense(expense)
            cloudSyncRepository.enqueueExpense(expense)
            if (!prefs.supabaseOnly) firestoreSyncRepository.syncExpense(expense)
            onSuccess()
        }
    }

    fun deleteExpense(expense: Expense, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteExpense(expense)
            cloudSyncRepository.enqueueExpenseDelete(expense)
            if (!prefs.supabaseOnly) firestoreSyncRepository.syncExpenseDelete(expense)
            onSuccess()
        }
    }

    fun addCasheaSettlement(
        settlementDate: Long,
        grossAmountUsd: Double,
        commissionPercentage: Double,
        notes: String = "",
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val safeGross = maxOf(0.0, grossAmountUsd)
            val safePct = commissionPercentage.coerceIn(0.0, 100.0)
            val commissionAmountUsd = safeGross * (safePct / 100.0)
            val netReceivedUsd = maxOf(0.0, safeGross - commissionAmountUsd)
            // Sin tasa no se inventa 1,0 (ver addExpense): queda el monto en dolares.
            val rate = _bcvRate.value
            val registeredUser = _currentUser.value?.username ?: "Administrador"

            val settlement = CasheaSettlement(
                settlementDate = settlementDate,
                grossAmountUsd = safeGross,
                commissionPercentage = safePct,
                commissionAmountUsd = commissionAmountUsd,
                netReceivedUsd = netReceivedUsd,
                rateBcv = rate,
                notes = notes.trim(),
                registeredBy = registeredUser
            )
            repository.insertCasheaSettlement(settlement)
            cloudSyncRepository.enqueueCasheaSettlement(settlement)
            if (!prefs.supabaseOnly) firestoreSyncRepository.scheduleEncryptedBackupSync()
            onSuccess()
        }
    }

    fun deleteCasheaSettlement(settlement: CasheaSettlement, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteCasheaSettlement(settlement)
            cloudSyncRepository.enqueueCasheaDelete(settlement)
            if (!prefs.supabaseOnly) firestoreSyncRepository.scheduleEncryptedBackupSync()
            onSuccess()
        }
    }

    // --- POS Terminal Voucher Records (Puntos de Venta) ---

    suspend fun scanPosTicketImage(context: Context, imageUri: Uri): Result<ParsedPosTicketResult> {
        return PosTicketOcrScanner.scanAndExtractTicket(
            context = context,
            imageUri = imageUri,
            geminiRepository = geminiRepository
        )
    }

    suspend fun reparsePosTicketText(rawText: String): ParsedPosTicketResult {
        if (geminiRepository.hasValidApiKey() && rawText.isNotBlank()) {
            val aiJson = geminiRepository.preProcessAndExtractPosTicketFromText(rawText).getOrNull()
            if (!aiJson.isNullOrBlank()) {
                val parsedAi = PosTicketOcrParser.parseFromGeminiJson(
                    jsonText = aiJson,
                    rawOcrText = rawText
                )
                if (parsedAi != null) return parsedAi
            }
        }
        return PosTicketOcrParser.parseFromRawText(rawText)
    }

    fun addPosTerminalRecord(
        transactionDateTime: String,
        receiptNumber: String,
        referenceNumber: String,
        approvalNumber: String,
        maskedCardNumber: String,
        operationType: String,
        totalAmount: Double,
        currency: String,
        transactionStatus: String,
        bankOrTerminal: String = "",
        notes: String = "",
        rawOcrText: String = "",
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val cleanDateTime = transactionDateTime.trim().ifBlank {
                PosTicketOcrParser.formatMillis(System.currentTimeMillis())
            }
            val parsedTs = PosTicketOcrParser.parseDateTimeToMillis(cleanDateTime) ?: System.currentTimeMillis()
            val registeredUser = _currentUser.value?.username ?: "Administrador"

            val record = PosTerminalRecord(
                transactionDateTime = cleanDateTime,
                transactionTimestamp = parsedTs,
                receiptNumber = receiptNumber.trim(),
                referenceNumber = referenceNumber.trim(),
                approvalNumber = approvalNumber.trim(),
                maskedCardNumber = maskedCardNumber.trim(),
                operationType = operationType.trim().ifBlank { "COMPRA" },
                totalAmount = maxOf(0.0, totalAmount),
                currency = if (currency.equals("USD", ignoreCase = true)) "USD" else "VES",
                transactionStatus = PosTicketOcrParser.normalizeStatus(transactionStatus),
                bankOrTerminal = bankOrTerminal.trim(),
                notes = notes.trim(),
                rawOcrText = rawOcrText,
                registeredBy = registeredUser
            )
            val id = repository.insertPosTerminalRecord(record).toInt()
            cloudSyncRepository.enqueueTerminalRecord(record.copy(id = id))
            if (!prefs.supabaseOnly) firestoreSyncRepository.scheduleEncryptedBackupSync()
            onSuccess()
        }
    }

    fun updatePosTerminalRecord(
        record: PosTerminalRecord,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val parsedTs = PosTicketOcrParser.parseDateTimeToMillis(record.transactionDateTime)
                ?: record.transactionTimestamp
            val updated = record.copy(
                transactionTimestamp = parsedTs,
                transactionStatus = PosTicketOcrParser.normalizeStatus(record.transactionStatus)
            )
            repository.updatePosTerminalRecord(updated)
            cloudSyncRepository.enqueueTerminalRecord(updated)
            if (!prefs.supabaseOnly) firestoreSyncRepository.scheduleEncryptedBackupSync()
            onSuccess()
        }
    }

    fun deletePosTerminalRecord(record: PosTerminalRecord, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deletePosTerminalRecord(record)
            cloudSyncRepository.enqueueTerminalRecordDelete(record)
            if (!prefs.supabaseOnly) firestoreSyncRepository.scheduleEncryptedBackupSync()
            onSuccess()
        }
    }

    fun getItemsForSale(saleId: Int): kotlinx.coroutines.flow.Flow<List<SaleItem>> {
        return repository.getItemsForSale(saleId)
    }

    fun getItemsForSales(saleIds: List<Int>): kotlinx.coroutines.flow.Flow<List<SaleItem>> {
        return repository.getItemsForSales(saleIds)
    }

    fun addProduct(
        code: String,
        barcode: String = "",
        name: String,
        category: String,
        priceUsd: Double,
        stock: Double,
        costPriceUsd: Double = 0.0,
        invoiceNumber: String = "",
        isTaxExempt: Boolean = false,
        hasCommission: Boolean = false,
        commissionPercentage: Double = 0.0,
        commissionAmountUsd: Double = 0.0,
        isRecipe: Boolean = false,
        isCombo: Boolean = false,
        comboItemsJson: String = "",
        aisleNumber: String = "",
        aisleQuantity: Double = 0.0,
        depotQuantity: Double = 0.0,
        counterQuantity: Double = 0.0,
        allowDecimalQuantity: Boolean = false,
        isPriceModifiable: Boolean = false,
        wholesalePriceUsd: Double = 0.0,
        minStockAlertQuantity: Double = 5.0,
        isLowStockAlertEnabled: Boolean = true,
        onError: ((String) -> Unit)? = null,
        onSuccess: (() -> Unit)? = null
    ): Boolean {
        if (!canAddMoreProducts()) {
            val maxAllowed = getMaxProductsAllowed()
            val msg = if (!_isLicensed.value) {
                "Límite de versión gratuita alcanzado: solo permite hasta $maxAllowed productos en inventario. El administrador debe registrar una clave de licencia para ampliar o desbloquear el inventario."
            } else {
                "Límite de inventario alcanzado: Has alcanzado el límite de $maxAllowed productos configurado en la licencia."
            }
            onError?.invoke(msg)
            return false
        }
        viewModelScope.launch {
            // Todo producto tiene que tener un codigo: si no lo escribieron, se le asigna el
            // siguiente de la serie interna P-00001.
            val catalogoActual = repository.allProducts.firstOrNull().orEmpty()
            val codigoFinal = code.trim().ifBlank {
                com.example.utils.ProductCodes.nextInternalCode(catalogoActual.map { it.code })
            }
            val product = Product(
                code = codigoFinal,
                barcode = barcode,
                name = name,
                category = category,
                priceUsd = priceUsd,
                stock = if (isRecipe || isCombo) 0.0 else stock,
                costPriceUsd = if (isRecipe || isCombo) 0.0 else costPriceUsd,
                invoiceNumber = if (isRecipe || isCombo) "" else invoiceNumber.trim(),
                isTaxExempt = isTaxExempt,
                hasCommission = hasCommission,
                commissionPercentage = commissionPercentage,
                commissionAmountUsd = commissionAmountUsd,
                isRecipe = isRecipe,
                isCombo = isCombo,
                comboItemsJson = comboItemsJson,
                aisleNumber = aisleNumber,
                aisleQuantity = aisleQuantity,
                depotQuantity = depotQuantity,
                counterQuantity = counterQuantity,
                allowDecimalQuantity = allowDecimalQuantity,
                isPriceModifiable = isPriceModifiable,
                wholesalePriceUsd = wholesalePriceUsd,
                minStockAlertQuantity = minStockAlertQuantity.coerceAtLeast(0.0),
                isLowStockAlertEnabled = if (isRecipe) false else isLowStockAlertEnabled
            )
            val id = repository.insertProductAndGetId(product).toInt()
            val savedProd = product.copy(id = id)
            val catalog = repository.allProducts.firstOrNull().orEmpty()
            assistantEngine.invalidateCatalogCache()
            cloudSyncRepository.enqueueProductCreate(savedProd, catalog)
            onSuccess?.invoke()
            if (!prefs.supabaseOnly) {
                firestoreSyncRepository.syncProductDeltaOrUpsert(
                    product = savedProd,
                    stockDelta = null,
                    isNewProduct = true
                )
            }
        }
        return true
    }

    /**
     * Los productos que quedaron sin codigo (cargados antes de que existiera el SKU) reciben uno
     * de la serie interna, para que se puedan buscar y reconocer como cualquier otro.
     */
    fun completarCodigosFaltantes() {
        viewModelScope.launch {
            val catalogo = repository.allProducts.firstOrNull().orEmpty()
            val sinCodigo = catalogo.filter { it.code.isBlank() }
            if (sinCodigo.isEmpty()) return@launch
            val usados = catalogo.map { it.code }.toMutableList()
            sinCodigo.forEach { prod ->
                val nuevo = com.example.utils.ProductCodes.nextInternalCode(usados)
                usados.add(nuevo)
                repository.updateProduct(prod.copy(code = nuevo))
            }
            assistantEngine.invalidateCatalogCache()
        }
    }

    fun updateProduct(product: Product) {
        viewModelScope.launch {
            val previous = repository.getProductById(product.id)
            if (previous != null && !previous.name.equals(product.name, ignoreCase = true)) {
                aiLearningMemory.recordProductCorrection(
                    oldName = previous.name,
                    newName = product.name,
                    category = product.category,
                    priceUsd = product.priceUsd
                )
            }
            repository.updateProduct(product)
            assistantEngine.invalidateCatalogCache()
            val stockDelta = if (previous != null &&
                !product.isRecipe &&
                !product.isCombo &&
                kotlin.math.abs(product.stock - previous.stock) > 0.0001
            ) {
                product.stock - previous.stock
            } else {
                null
            }
            val catalog = repository.allProducts.firstOrNull().orEmpty()
            cloudSyncRepository.enqueueProductUpdateWithoutStock(product, catalog, stockDelta ?: 0.0)
            if (!prefs.supabaseOnly) {
                firestoreSyncRepository.syncProductDeltaOrUpsert(
                    product = product,
                    stockDelta = stockDelta,
                    isNewProduct = false,
                    oldProductBeforeEdit = previous
                )
            }
        }
    }

    fun setProductStockAlert(
        product: Product,
        enabled: Boolean,
        minQuantity: Double = product.minStockAlertQuantity
    ) {
        updateProduct(
            product.copy(
                isLowStockAlertEnabled = enabled,
                minStockAlertQuantity = minQuantity.coerceAtLeast(0.0)
            )
        )
    }

    fun deleteProduct(product: Product) {
        viewModelScope.launch {
            repository.deleteProduct(product.id)
            assistantEngine.invalidateCatalogCache()
            cloudSyncRepository.enqueueProductDelete(product)
            if (!prefs.supabaseOnly) firestoreSyncRepository.syncProductDelete(product)
        }
    }

    fun getEffectiveAccountEmail(): String {
        return prefs.imprentaFallbackEmail.trim().ifBlank { null }
            ?: _googleAuthUserEmail.value?.trim()?.ifBlank { null }
            ?: prefs.companyGoogleAccount.trim().ifBlank { null }
            ?: prefs.googleAccount.trim().ifBlank { null }
            ?: prefs.licenseGoogleAccount.trim().ifBlank { null }
            ?: ""
    }

    fun addCustomer(
        name: String,
        documentId: String,
        address: String,
        phone: String,
        email: String = "",
        clientType: String = "PERSONA_NATURAL",
        isWithholdingAgent: Boolean = false,
        ivaRetentionPercentage: Double = 75.0,
        islrRetentionPercentage: Double = 2.0
    ) {
        viewModelScope.launch {
            val customer = Customer(
                name = name,
                documentId = documentId,
                address = address,
                phone = phone,
                email = email.trim(),
                clientType = clientType,
                isWithholdingAgent = isWithholdingAgent,
                ivaRetentionPercentage = ivaRetentionPercentage,
                islrRetentionPercentage = islrRetentionPercentage
            )
            val saved = repository.upsertCustomer(customer)
            cloudSyncRepository.enqueueCustomer(saved)
            if (!prefs.supabaseOnly) firestoreSyncRepository.syncCustomer(saved)
        }
    }

    /**
     * Anula una venta sin borrarla: queda marcada con su motivo y sale de los totales de caja,
     * resumen y creditos. El inventario se devuelve segun lo que esa venta habia descontado.
     */
    fun voidSale(
        sale: Sale,
        motivo: String,
        restoreStockFromItems: Boolean = true,
        onResult: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            val ok = repository.voidSale(sale.id, motivo, restoreStockFromItems)
            if (ok) {
                // Que las otras cajas la vean anulada (pos_sales.anulada).
                cloudSyncRepository.enqueueSaleUpdate(sale.copy(anulada = true))
            }
            onResult(
                if (ok) "Venta #${sale.id} anulada."
                else "No se pudo anular la venta #${sale.id} (¿ya estaba anulada?)."
            )
        }
    }

    fun updateCustomer(customer: Customer) {
        viewModelScope.launch {
            repository.insertCustomer(customer)
            cloudSyncRepository.enqueueCustomer(customer)
            if (!prefs.supabaseOnly) firestoreSyncRepository.syncCustomer(customer)
        }
    }

    /** Borra un cliente. Las ventas y facturas ya registradas se conservan con su nombre y cedula. */
    fun deleteCustomer(customer: Customer, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.deleteCustomer(customer.id)
            cloudSyncRepository.enqueueCustomerDelete(customer)
            onDone()
        }
    }

    fun updateSupplier(supplier: Supplier, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            repository.updateSupplier(supplier)
            cloudSyncRepository.enqueueSupplier(supplier)
            if (!prefs.supabaseOnly) firestoreSyncRepository.syncSupplier(supplier)
            onDone()
        }
    }

    /**
     * Borra un proveedor solo si no tiene compras registradas: si las tiene, la factura de compra
     * quedaria sin proveedor y se perderia el rastro de la deuda.
     */
    fun deleteSupplier(supplier: Supplier, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val compras = repository.getPurchaseInvoicesForSupplier(supplier.id)
            if (compras.isNotEmpty()) {
                onResult(false, "No se puede borrar: ${supplier.name} tiene ${compras.size} compra(s) registradas.")
                return@launch
            }
            repository.deleteSupplier(supplier.id)
            cloudSyncRepository.enqueueSupplierDelete(supplier)
            onResult(true, "Proveedor ${supplier.name} eliminado.")
        }
    }

    fun updateSaleWithholding(saleId: Int, voucherNumber: String, status: String) {
        viewModelScope.launch {
            repository.updateSaleWithholding(saleId, voucherNumber, status)
            repository.getSaleById(saleId)?.let { updatedSale ->
                cloudSyncRepository.enqueueSaleUpdate(updatedSale)
                if (!prefs.supabaseOnly) firestoreSyncRepository.syncSaleUpdate(updatedSale)
            }
        }
    }

    fun updatePurchaseInvoiceWithholding(id: Int, voucherNumber: String, status: String) {
        viewModelScope.launch {
            repository.updatePurchaseInvoiceWithholding(id, voucherNumber, status)
            repository.getPurchaseInvoiceById(id)?.let { updatedInv ->
                val supplier = repository.allSuppliers.firstOrNull()?.find { it.id == updatedInv.supplierId }
                cloudSyncRepository.enqueuePurchaseInvoice(updatedInv, supplier)
                if (!prefs.supabaseOnly) firestoreSyncRepository.syncPurchaseInvoice(updatedInv, supplier)
            }
        }
    }

    fun addToCart(product: Product) {
        val current = _cart.value.toMutableList()
        val existing = current.find { it.product.id == product.id && it.customPrice == null }
        val maxAvailable = if (product.isRecipe) 9999.0
                           else if (product.isCombo) product.calculateAvailableComboStock(allProducts.value).toDouble()
                           else product.stock.toDouble()

        if (product.isRecipe) {
            if (existing != null) {
                current[current.indexOf(existing)] = existing.copy(quantity = existing.quantity + 1.0)
            } else {
                current.add(CartItem(product, 1.0))
            }
        } else {
            if (existing != null) {
                if (existing.quantity < maxAvailable) {
                    current[current.indexOf(existing)] = existing.copy(quantity = existing.quantity + 1.0)
                }
            } else {
                if (maxAvailable > 0) {
                    current.add(CartItem(product, 1.0))
                }
            }
        }
        _cart.value = current
    }

    fun updateCartItem(item: CartItem, newQuantity: Double, newPrice: Double? = null) {
        val current = _cart.value.toMutableList()
        var index = current.indexOfFirst { it === item }
        if (index == -1) {
            index = current.indexOfFirst {
                it.product.id == item.product.id && it.customPrice == item.customPrice
            }
        }
        if (index != -1) {
            if (newQuantity <= 0.0) {
                current.removeAt(index)
            } else {
                current[index] = current[index].copy(quantity = newQuantity, customPrice = newPrice)
            }
            _cart.value = current
        }
    }

    fun removeFromCart(product: Product) {
        val current = _cart.value.toMutableList()
        val existing = current.findLast { it.product.id == product.id }
        if (existing != null) {
            if (existing.quantity > 1.0) {
                current[current.indexOf(existing)] = existing.copy(quantity = existing.quantity - 1.0)
            } else {
                current.remove(existing)
            }
        }
        _cart.value = current
    }

    fun removeCartItemCompletely(item: CartItem) {
        val current = _cart.value.toMutableList()
        var index = current.indexOfFirst { it === item }
        if (index == -1) {
            index = current.indexOfFirst {
                it.product.id == item.product.id && it.customPrice == item.customPrice
            }
        }
        if (index != -1) {
            current.removeAt(index)
            _cart.value = current
        }
    }

    fun clearCart() {
        _cart.value = emptyList()
        _cartDiscountUsd.value = 0.0
        // Un carrito nuevo no puede seguir enlazado a un pedido, a una nota ni a un cliente anterior.
        _activeLinkedOrderCloudId.value = null
        _activeLinkedOrderShortage.value = false
        _pendingOrderCustomer.value = null
        _activeDeliveryNoteToInvoiceId.value = null
        _activeQuoteToInvoiceId.value = null
    }

    private val saleInFlight = java.util.concurrent.atomic.AtomicBoolean(false)

    fun processSale(
        customerName: String,
        customerDocument: String,
        paymentCashUsd: Double,
        paymentMobileBs: Double,
        paymentCardBs: Double,
        paymentBiopagoBs: Double = 0.0,
        paymentCashBs: Double = 0.0,
        paymentDivisasElectronicasUsd: Double = 0.0,
        paymentCreditUsd: Double = 0.0,
        paymentCasheaUsd: Double = 0.0,
        creditDueDate: Long = 0L,
        creditNotes: String = "",
        discountUsd: Double = 0.0,
        retencionIvaUsd: Double = 0.0,
        retencionIvaPercentage: Double = 0.0,
        retencionIslrUsd: Double = 0.0,
        retencionIslrPercentage: Double = 0.0,
        withholdingVoucherNumber: String = "",
        withholdingStatus: String = "SIN_RETENCION",
        customerEmail: String = "",
        onError: ((String) -> Unit)? = null,
        onSuccess: (Sale) -> Unit
    ): Boolean {
        if (_cart.value.isEmpty()) return false

        if (isTrialExpired()) {
            onError?.invoke("El período de prueba de 15 días terminó. Registra una clave de licencia para seguir facturando.")
            return false
        }

        if (_isDeviceLimitBlocked.value) {
            onError?.invoke("Este equipo supera el máximo de dispositivos de la licencia. Libera uno desde el panel de licencias o amplía el plan.")
            return false
        }

        if (!canProcessMoreInvoicesToday()) {
            onError?.invoke(movementLimitMessage())
            return false
        }

        if (!saleInFlight.compareAndSet(false, true)) return false

        val taxableItems = _cart.value.filter { !it.product.isTaxExempt }
        val exemptItems = _cart.value.filter { it.product.isTaxExempt }

        val taxableGrossUsd = taxableItems.sumOf { it.effectivePrice * it.quantity }
        val exemptGrossUsd = exemptItems.sumOf { it.effectivePrice * it.quantity }

        val subtotalTaxableBase = taxableGrossUsd / 1.16
        val subtotalExemptBase = exemptGrossUsd
        val subtotalBeforeTax = subtotalTaxableBase + subtotalExemptBase

        val effectiveDiscount = minOf(maxOf(0.0, discountUsd), subtotalBeforeTax)

        // Deduct discount from subtotal before calculating IVA
        val ratioTaxable = if (subtotalBeforeTax > 0.0001) subtotalTaxableBase / subtotalBeforeTax else 1.0
        val ratioExempt = if (subtotalBeforeTax > 0.0001) subtotalExemptBase / subtotalBeforeTax else 0.0

        val discountTaxable = effectiveDiscount * ratioTaxable
        val discountExempt = effectiveDiscount * ratioExempt

        val baseTaxableUsd = maxOf(0.0, subtotalTaxableBase - discountTaxable)
        val baseExemptUsd = maxOf(0.0, subtotalExemptBase - discountExempt)

        // IVA 16% on the discounted taxable base
        val ivaUsd = baseTaxableUsd * 0.16
        val productsTotalUsd = baseTaxableUsd + baseExemptUsd + ivaUsd

        // Sin tasa del BCV no se cobra: antes se usaba 1,0 y una venta de 100 USD se habria
        // cobrado en 100 Bs. Se avisa y se deja el carrito como esta.
        if (_bcvRate.value <= 0.001) {
            saleInFlight.set(false)
            onError?.invoke(
                "No hay tasa del BCV: no se puede cobrar sin tasa. Consultala con el boton de la tasa " +
                    "o escribila a mano, y volve a intentar."
            )
            return false
        }
        // Una venta no usa una tasa de hace horas: si vencio y no la escribio el dueno, se consulta
        // ahora. Si la consulta falla, la tasa queda en cero y el cobro se corta en el chequeo de arriba.
        if (!prefs.lastBcvRateManual &&
            System.currentTimeMillis() - prefs.lastBcvRateAt > tasaEnVivoVigenciaMs
        ) {
            saleInFlight.set(false)
            onError?.invoke(
                "La tasa del BCV que hay en pantalla está vencida. Estamos consultando la actual: " +
                    "tocá Cobrar otra vez en un segundo."
            )
            refrescarTasaEnVivo()
            return false
        }
        val rate = _bcvRate.value

        // IGTF 3% applies exclusively to payments made in foreign currency (divisas en efectivo)
        val igtfUsd = if (paymentCashUsd > 0.001) paymentCashUsd * 0.03 else 0.0
        val igtfBs = igtfUsd * rate

        // Descuento por pagar en divisas: se RESTA del total y es configurable.
        // No confundir con el IGTF, que es un impuesto del 3% y se SUMA.
        val divisasPct = prefs.divisasDiscountPct.coerceIn(0.0, 100.0)
        val pagaEnDivisas = paymentCashUsd > 0.001
        val divisasDiscountUsd = if (pagaEnDivisas && divisasPct > 0.0) {
            productsTotalUsd * (divisasPct / 100.0)
        } else 0.0

        val finalTotalUsd = productsTotalUsd - divisasDiscountUsd + igtfUsd
        val finalTotalBs = ((productsTotalUsd - divisasDiscountUsd) * rate) + igtfBs

        val currentCashier = _currentUser.value?.username ?: "Cajero"
        val currentRegister = prefs.cashRegisterNumber.ifBlank { "01" }

        val isRegisterEligible = isCommissionActiveForCurrentRegister()
        val isSupervisor = _currentUser.value?.role?.equals("SUPERVISOR", ignoreCase = true) == true
        val userCanEarn = if (isSupervisor) false else (_currentUser.value?.canEarnCommission ?: true)
        val isCommissionApplicable = isRegisterEligible && userCanEarn

        // Un solo instante para la venta y sus garantias: el vencimiento se cuenta desde aca.
        val momentoVenta = System.currentTimeMillis()

        val items = _cart.value.map {
            val itemCommission = if (isCommissionApplicable && it.product.hasCommission) {
                it.product.calculateUnitCommission() * it.quantity
            } else {
                0.0
            }
            val garantiaValor = if (prefs.ofrecerGarantia) it.garantiaValor else 0
            SaleItem(
                saleId = 0,
                productId = it.product.id,
                productName = it.product.name,
                quantity = it.quantity,
                priceUsd = it.effectivePrice,
                isTaxExempt = it.product.isTaxExempt,
                commissionUsd = itemCommission,
                garantiaValor = garantiaValor,
                garantiaUnidad = if (garantiaValor > 0) it.garantiaUnidad else "",
                garantiaVencimiento = Garantia.vencimientoDesde(momentoVenta, garantiaValor, it.garantiaUnidad)
            )
        }

        val totalCommissionUsd = items.sumOf { it.commissionUsd }

        val matchedCustomer = allCustomers.value.find { it.documentId.equals(customerDocument, ignoreCase = true) }

        // Retenciones del cliente: solo si esta marcado como agente de retencion y el cobro no
        // trajo sus propios porcentajes. La app no inventa alicuotas: usa las que el usuario
        // cargo en el cliente (IVA sobre el IVA facturado, ISLR sobre la base sin IVA).
        val agenteRetencion = matchedCustomer?.takeIf { it.isWithholdingAgent }
        val retIvaPct = if (retencionIvaPercentage > 0.0) retencionIvaPercentage
            else agenteRetencion?.ivaRetentionPercentage ?: 0.0
        val retIslrPct = if (retencionIslrPercentage > 0.0) retencionIslrPercentage
            else agenteRetencion?.islrRetentionPercentage ?: 0.0
        val retIvaUsd = if (retencionIvaUsd > 0.0) retencionIvaUsd
            else if (retIvaPct > 0.0) ivaUsd * (retIvaPct / 100.0) else 0.0
        val retIslrUsd = if (retencionIslrUsd > 0.0) retencionIslrUsd
            else if (retIslrPct > 0.0) (baseTaxableUsd + baseExemptUsd) * (retIslrPct / 100.0) else 0.0
        val hayRetencion = retIvaUsd > 0.001 || retIslrUsd > 0.001
        val resolvedWithholdingStatus = if (hayRetencion) {
            if (withholdingStatus.isBlank() || withholdingStatus == "SIN_RETENCION") "PENDIENTE_COMPROBANTE" else withholdingStatus
        } else withholdingStatus
        val resolvedCustomerEmail = customerEmail.trim().ifBlank {
            matchedCustomer?.email.orEmpty().trim().ifBlank {
                if (prefs.isImprentaDigitalEnabled) prefs.imprentaFallbackEmail.trim() else ""
            }
        }

        val sale = Sale(
            customerName = customerName,
            customerDocument = customerDocument,
            timestamp = momentoVenta,
            rateBcv = rate,
            totalUsd = finalTotalUsd,
            totalBs = finalTotalBs,
            paymentCashUsd = paymentCashUsd,
            paymentMobileBs = paymentMobileBs,
            paymentCardBs = paymentCardBs,
            paymentBiopagoBs = paymentBiopagoBs,
            paymentCashBs = paymentCashBs,
            paymentDivisasElectronicasUsd = paymentDivisasElectronicasUsd,
            paymentCreditUsd = paymentCreditUsd,
            paymentCasheaUsd = paymentCasheaUsd,
            isCreditPaid = paymentCreditUsd <= 0.001,
            creditPaidAmountUsd = 0.0,
            creditDueDate = creditDueDate,
            creditNotes = creditNotes,
            igtfUsd = igtfUsd,
            igtfBs = igtfBs,
            divisasDiscountUsd = divisasDiscountUsd,
            divisasDiscountPct = if (pagaEnDivisas) divisasPct else 0.0,
            baseTaxableUsd = baseTaxableUsd,
            baseExemptUsd = baseExemptUsd,
            ivaUsd = ivaUsd,
            discountUsd = effectiveDiscount,
            cashierName = currentCashier,
            cashRegisterNumber = currentRegister,
            totalCommissionUsd = totalCommissionUsd,
            retencionIvaUsd = retIvaUsd,
            retencionIvaPercentage = if (retIvaUsd > 0.001) retIvaPct else 0.0,
            retencionIslrUsd = retIslrUsd,
            retencionIslrPercentage = if (retIslrUsd > 0.001) retIslrPct else 0.0,
            withholdingVoucherNumber = withholdingVoucherNumber,
            withholdingStatus = resolvedWithholdingStatus,
            customerEmail = resolvedCustomerEmail,
            fiscalStatus = if (prefs.isImprentaDigitalEnabled) "PENDIENTE" else "NO_APLICA",
            fiscalDocNumber = ""
        )

        viewModelScope.launch {
            try {
                val preSaleCatalog = repository.allProducts.firstOrNull().orEmpty()
                val linkedOrderId = _activeLinkedOrderCloudId.value
                val linkedShortage = _activeLinkedOrderShortage.value
                val noteToInvoiceId = _activeDeliveryNoteToInvoiceId.value
                val quoteToInvoiceId = _activeQuoteToInvoiceId.value
                // Si esta venta factura una nota de entrega, esa mercancia ya se desconto del inventario
                // al crear la nota: solo se descuenta la diferencia agregada despues en el carrito.
                val preDeductedQuantities = if (noteToInvoiceId != null) {
                    repository.getItemsForDeliveryNoteDirect(noteToInvoiceId)
                        .groupBy { it.productId }
                        .mapValues { entry -> entry.value.sumOf { it.quantity } }
                } else emptyMap()
                val stockQuantities = if (noteToInvoiceId != null) {
                    items.map { it.productId to (it.quantity - (preDeductedQuantities[it.productId] ?: 0.0)).coerceAtLeast(0.0) }
                        .filter { it.second > 0.0001 }
                } else null
                val saleId = repository.processSaleAndGetId(sale, items, preDeductedQuantities).toInt()
                val savedSale = sale.copy(id = saleId)
                val savedItems = items.map { it.copy(saleId = saleId) }
                aiLearningMemory.recordBillingPattern(
                    customerName = customerName,
                    totalUsd = finalTotalUsd,
                    paymentCashUsd = paymentCashUsd,
                    paymentMobileBs = paymentMobileBs,
                    paymentCardBs = paymentCardBs,
                    paymentCreditUsd = paymentCreditUsd,
                    paymentCasheaUsd = paymentCasheaUsd,
                    itemNames = items.map { it.productName }
                )
                cloudSyncRepository.enqueueSaleRpc(savedSale, savedItems, preSaleCatalog, stockQuantities)
                clearCart()
                onSuccess(savedSale)
                if (linkedOrderId != null) {
                    // El pedido cobrado tiene que quedar COBRADO tambien en local y en Supabase,
                    // no solo en Firestore.
                    val nowMs = System.currentTimeMillis()
                    repository.getOrderByCloudId(linkedOrderId)?.let { order ->
                        val charged = order.copy(
                            paymentStatus = OrderPaymentStatus.COBRADO,
                            saleCloudId = com.example.data.remote.FirestoreMappers.canonicalSaleDocId(savedSale),
                            saleLocalId = saleId,
                            chargedAtMs = nowMs,
                            chargedBy = _currentUser.value?.username.orEmpty(),
                            stockShortageAtCharge = linkedShortage,
                            updatedAtMs = nowMs
                        )
                        repository.updateOrder(charged)
                        cloudSyncRepository.enqueueOrderStatus(charged)
                        escribirEstadoEnPedidoDeLaTienda(charged, OrderStatus.ENTREGADO)
                    }
                }
                quoteToInvoiceId?.let { quoteId ->
                    val quote = repository.getQuoteById(quoteId)
                    if (quote != null) {
                        repository.updateQuoteStatus(quoteId, "FACTURADO")
                        cloudSyncRepository.enqueueQuoteStatus(quote, "FACTURADO")
                        if (!prefs.supabaseOnly) firestoreSyncRepository.syncQuoteStatus(quote, "FACTURADO")
                    }
                }
                if (noteToInvoiceId != null) {
                    // La nota queda facturada: no se puede volver a facturar ni anular devolviendo stock.
                    repository.markDeliveryNoteAsInvoiced(noteToInvoiceId)
                    repository.getDeliveryNoteById(noteToInvoiceId)?.let { note ->
                        cloudSyncRepository.enqueueDeliveryNoteStatusOrCancel(note.copy(status = "FACTURADO"))
                    }
                }
                val txRes = if (!prefs.supabaseOnly) {
                    firestoreSyncRepository.recordSaleAtomically(
                        savedSale,
                        savedItems,
                        preSaleCatalog,
                        linkedOrderCloudId = linkedOrderId,
                        stockQuantitiesOverride = stockQuantities,
                        actorUsername = _currentUser.value?.username.orEmpty(),
                        stockShortageAtCharge = linkedShortage
                    )
                } else {
                    Result.success(Unit)
                }
                if (txRes.isFailure && linkedOrderId != null) {
                    val errMsg = txRes.exceptionOrNull()?.message ?: "Este pedido ya fue cobrado en otro equipo"
                    lastAppContext?.let { ctx ->
                        android.widget.Toast.makeText(ctx, errMsg, android.widget.Toast.LENGTH_LONG).show()
                    }
                }

                if (prefs.isImprentaDigitalEnabled) {
                    val numero = repository.assignFiscalNumber(saleId)
                    val saleToEmit = savedSale.copy(fiscalDocNumber = numero)
                    try {
                        val res = imprentaDigitalRepository.emitirFacturaFiscal(
                            saleToEmit,
                            savedItems,
                            resolvedCustomerEmail,
                            matchedCustomer?.phone.orEmpty(),
                            matchedCustomer?.address.orEmpty()
                        )
                        res.onSuccess { resp ->
                            val numDoc = leerNumeroDeRespuesta(resp).ifBlank { numero }
                            val control = leerControlDeRespuesta(resp)
                            val asignado = (resp["resultado"] as? Map<*, *>)?.let { r ->
                                listOfNotNull(r["fechaAsignacion"] as? String, r["horaAsignacion"] as? String).joinToString(" ").trim()
                            }.orEmpty()
                            val updatedFiscal = savedSale.copy(fiscalStatus = "EMITIDA", fiscalDocNumber = numDoc, fiscalControlNumber = numeroControlConAncho(control, numDoc), fiscalErrorMessage = "", fiscalAssignedAt = asignado, fiscalControlRange = leerRangoAsignado(resp), fiscalConsultUrl = leerUrlConsulta(resp))
                            repository.updateSale(updatedFiscal)
                            prefs.imprentaNumeroDesdeManual = false
                            _numeroDesdeManual.value = false
                            refrescarUltimoNumeroImprenta()
                            cloudSyncRepository.enqueueSaleUpdate(updatedFiscal)
                            android.util.Log.i("PosViewModel", "Factura emitida en Imprenta Digital API exitosamente: $numDoc")
                        }.onFailure { err ->
                            val estado = estadoFiscalPara(err)
                            android.util.Log.w("PosViewModel", "Imprenta Digital API ($estado): ${err.message}")
                            val updatedFiscal = savedSale.copy(fiscalStatus = estado, fiscalDocNumber = numero, fiscalErrorMessage = err.message.orEmpty().take(400))
                            repository.updateSale(updatedFiscal)
                            prefs.imprentaNumeroDesdeManual = false
                            _numeroDesdeManual.value = false
                            refrescarUltimoNumeroImprenta()
                            cloudSyncRepository.enqueueSaleUpdate(updatedFiscal)
                        }
                    } catch (e: Exception) {
                        val estado = estadoFiscalPara(e)
                        android.util.Log.e("PosViewModel", "Fallo en Imprenta Digital ($estado).", e)
                        val updatedFiscal = savedSale.copy(fiscalStatus = estado, fiscalDocNumber = numero, fiscalErrorMessage = e.message.orEmpty().take(400))
                        repository.updateSale(updatedFiscal)
                        cloudSyncRepository.enqueueSaleUpdate(updatedFiscal)
                    }
                    syncPendingFiscalInvoices(null, null)
                }
            } catch (e: Exception) {
                android.util.Log.e("PosViewModel", "Error guardando la venta", e)
                onError?.invoke("No se pudo guardar la venta: " + e.message)
            } finally {
                saleInFlight.set(false)
            }
        }
        return true
    }

    private val _isSyncingFiscalInvoices = MutableStateFlow(false)
    val isSyncingFiscalInvoices: StateFlow<Boolean> = _isSyncingFiscalInvoices.asStateFlow()

    /**
     * Un solo criterio para decidir si una emision fiscal queda en la cola o se marca fallida.
     * Todo lo que no es un rechazo definitivo de la imprenta queda PENDIENTE y se reintenta:
     * sin conexion, URL sin configurar, timeout, 5xx, 429 y el codigo 99 (documento ya enviado antes).
     */
    private fun estadoFiscalPara(error: Throwable): String = when (error) {
        is ImprentaRechazadaFiscal -> "FALLIDA"
        else -> "PENDIENTE"
    }

    /** Como quedo la factura despues de intentar asegurarla antes de compartir el ticket. */
    data class ResultadoEmisionFiscal(
        val sale: Sale?,
        val emitida: Boolean,
        val motivo: String = "",
        val intentos: Int = 0
    )

    /**
     * Asegura la factura fiscal de una venta antes de dejar compartir el ticket:
     * primero consulta el estado del documento y, si no existe, emite. Si falla
     * por algo que no es un rechazo definitivo, reintenta una vez.
     *
     * Nunca lanza: devuelve la venta como quedo y el motivo para que la pantalla
     * decida si comparte igual (marcado sin numero fiscal) o no.
     */
    suspend fun asegurarEmisionFiscal(saleId: Int): ResultadoEmisionFiscal {
        val original = repository.getSaleById(saleId)
            ?: return ResultadoEmisionFiscal(
                null,
                false,
                "No se encontro la venta en el equipo."
            )

        if (!prefs.isImprentaDigitalEnabled) {
            return ResultadoEmisionFiscal(original, true, "La imprenta digital esta desactivada.")
        }
        if (ReglasFiscales.yaEmitida(original.fiscalStatus, original.fiscalControlNumber)) {
            return ResultadoEmisionFiscal(original, true)
        }
        imprentaDigitalRepository.faltaConfiguracion()?.let { falta ->
            return ResultadoEmisionFiscal(original, false, falta)
        }

        var sale = original
        if (sale.fiscalDocNumber.isBlank()) {
            val numero = repository.assignFiscalNumber(sale.id)
            if (numero.isBlank()) {
                return ResultadoEmisionFiscal(sale, false, "No se pudo asignar el numero fiscal de la venta.")
            }
            sale = repository.getSaleById(sale.id) ?: sale.copy(fiscalDocNumber = numero, fiscalStatus = "PENDIENTE")
        }

        val items = repository.getItemsForSaleDirect(sale.id)
        val email = sale.customerEmail.ifBlank { getEffectiveAccountEmail() }
        val cliente = allCustomers.value.find { it.documentId.equals(sale.customerDocument, ignoreCase = true) }

        var ultimoMotivo = ""
        var intentos = 0
        repeat(2) { vuelta ->
            intentos = vuelta + 1

            // La consulta de estado no se usa como puerta: se emite directo y, si la imprenta
            // contesta que el documento ya existe, la emision avanza al numero siguiente.
            // 1) Emision.
            val res = imprentaDigitalRepository.emitirFacturaFiscal(
                sale,
                items,
                email,
                cliente?.phone.orEmpty(),
                cliente?.address.orEmpty()
            )
            val resp = res.getOrNull()
            if (resp != null) {
                val numeroUsado = (resp["numeroDocumentoUsado"] as? String)?.trim().orEmpty()
                val numDoc = leerNumeroDeRespuesta(resp).ifBlank { numeroUsado }.ifBlank { sale.fiscalDocNumber }
                val control = leerControlDeRespuesta(resp)
                val asignado = (resp["resultado"] as? Map<*, *>)?.let { r ->
                    listOfNotNull(r["fechaAsignacion"] as? String, r["horaAsignacion"] as? String)
                        .joinToString(" ").trim()
                }.orEmpty()
                val emitida = sale.copy(
                    fiscalStatus = "EMITIDA",
                    fiscalDocNumber = numDoc,
                    fiscalControlNumber = numeroControlConAncho(control, numDoc),
                    fiscalErrorMessage = "",
                    fiscalAssignedAt = asignado,
                    fiscalControlRange = leerRangoAsignado(resp),
                    fiscalConsultUrl = leerUrlConsulta(resp)
                )
                repository.updateSale(emitida)
                cloudSyncRepository.enqueueSaleUpdate(emitida)
                return ResultadoEmisionFiscal(emitida, true, intentos = intentos)
            }

            val err = res.exceptionOrNull()
            ultimoMotivo = err?.message.orEmpty().ifBlank { "La imprenta no respondio." }
            val estadoFiscal = estadoFiscalPara(err ?: Exception(ultimoMotivo))
            val conError = sale.copy(fiscalStatus = estadoFiscal, fiscalErrorMessage = ultimoMotivo.take(400))
            repository.updateSale(conError)
            cloudSyncRepository.enqueueSaleUpdate(conError)
            sale = conError

            // Un rechazo de la imprenta no mejora reintentando: se corta y se avisa.
            if (estadoFiscal == "FALLIDA") return ResultadoEmisionFiscal(sale, false, ultimoMotivo, intentos)
            if (vuelta == 0) delay(1500)
        }

        return ResultadoEmisionFiscal(sale, false, ultimoMotivo, intentos)
    }

    fun confirmarFiscal(saleId: Int, context: android.content.Context? = null) {
        viewModelScope.launch {
            val sale = repository.getSaleById(saleId) ?: return@launch
            if (sale.fiscalDocNumber.isBlank()) {
                context?.let {
                    android.widget.Toast.makeText(it, "La venta no tiene número fiscal asignado.", android.widget.Toast.LENGTH_SHORT).show()
                }
                return@launch
            }
            val res = imprentaDigitalRepository.consultarEstadoDocumento(sale.fiscalDocNumber)
            res.onSuccess { estado ->
                when (estado) {
                    "EXISTE" -> {
                        val updatedFiscal = sale.copy(fiscalStatus = "EMITIDA")
                        repository.updateSale(updatedFiscal)
                        cloudSyncRepository.enqueueSaleUpdate(updatedFiscal)
                        context?.let {
                            android.widget.Toast.makeText(it, "Factura confirmada como EMITIDA (${sale.fiscalDocNumber}).", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                    "NO_EXISTE" -> {
                        val updatedFiscal = sale.copy(fiscalStatus = "PENDIENTE")
                        repository.updateSale(updatedFiscal)
                        cloudSyncRepository.enqueueSaleUpdate(updatedFiscal)
                        context?.let {
                            android.widget.Toast.makeText(it, "La factura no existe en la imprenta. Quedó PENDIENTE para reintento.", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                    else -> {
                        // Un estado que no conocemos no cambia nada, pero el usuario se entera.
                        context?.let {
                            android.widget.Toast.makeText(
                                it,
                                "La imprenta respondió \"$estado\": la factura ${sale.fiscalDocNumber} quedó como estaba. Revísala en el portal.",
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            }.onFailure {
                val msg = "No se pudo consultar el estado. Revísalo en el portal de la imprenta."
                context?.let {
                    android.widget.Toast.makeText(it, msg, android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    /** Resultado del ultimo reintento, factura por factura, para mostrarlo en pantalla. */
    private val _detalleReintentoFiscal = MutableStateFlow<List<String>>(emptyList())
    val detalleReintentoFiscal = _detalleReintentoFiscal.asStateFlow()

    fun syncPendingFiscalInvoices(
        context: android.content.Context? = null,
        onComplete: ((sent: Int, failed: Int, msg: String) -> Unit)? = null,
        includeFailed: Boolean = false
    ) {
        if (!prefs.isImprentaDigitalEnabled) {
            val msg = "La Imprenta Digital API no está habilitada en Ajustes."
            context?.let { android.widget.Toast.makeText(it, msg, android.widget.Toast.LENGTH_SHORT).show() }
            onComplete?.invoke(0, 0, msg)
            return
        }
        if (!_isSyncingFiscalInvoices.compareAndSet(false, true)) {
            return
        }
        viewModelScope.launch {
            var sent = 0
            var failed = 0
            val detalle = mutableListOf<String>()
            try {
                val pending = (if (includeFailed) repository.getFiscalSalesToRetry() else repository.getPendingFiscalSales()).take(5)
                if (pending.isEmpty()) {
                    val msg = "No hay facturas fiscales en espera."
                    context?.let { android.widget.Toast.makeText(it, msg, android.widget.Toast.LENGTH_SHORT).show() }
                    onComplete?.invoke(0, 0, msg)
                    return@launch
                }
                for (sale in pending) {
                    val numero = sale.fiscalDocNumber.ifBlank { repository.assignFiscalNumber(sale.id) }
                    android.util.Log.i("Fiscal", "Reintento de la venta #${sale.id}, numero de documento $numero")
                    val saleToEmit = sale.copy(fiscalDocNumber = numero)
                    val items = repository.getItemsForSaleDirect(sale.id)
                    val emailToUse = sale.customerEmail.ifBlank { getEffectiveAccountEmail() }
                    val matchedCust = allCustomers.value.find { it.documentId.equals(sale.customerDocument, ignoreCase = true) }
                    val res = imprentaDigitalRepository.emitirFacturaFiscal(
                        saleToEmit,
                        items,
                        emailToUse,
                        matchedCust?.phone.orEmpty(),
                        matchedCust?.address.orEmpty()
                    )
                    res.onSuccess { resp ->
                        val numeroUsado = (resp["numeroDocumentoUsado"] as? String)?.trim().orEmpty()
                        val numDoc = leerNumeroDeRespuesta(resp).ifBlank { numeroUsado }.ifBlank { numero }
                        val control = leerControlDeRespuesta(resp)
                        val asignado = (resp["resultado"] as? Map<*, *>)?.let { r ->
                            listOfNotNull(r["fechaAsignacion"] as? String, r["horaAsignacion"] as? String).joinToString(" ").trim()
                        }.orEmpty()
                        val updatedFiscal = sale.copy(fiscalStatus = "EMITIDA", fiscalDocNumber = numDoc, fiscalControlNumber = numeroControlConAncho(control, numDoc), fiscalErrorMessage = "", fiscalAssignedAt = asignado, fiscalControlRange = leerRangoAsignado(resp), fiscalConsultUrl = leerUrlConsulta(resp))
                        repository.updateSale(updatedFiscal)
                        cloudSyncRepository.enqueueSaleUpdate(updatedFiscal)
                        sent++
                        val lineaOk = "Venta #${sale.id}: emitida. Control ${control.ifBlank { "sin numero" }}, documento $numDoc."
                        detalle.add(lineaOk)
                        android.util.Log.i("Fiscal", lineaOk)
                    }.onFailure { err ->
                        val estado = estadoFiscalPara(err)
                        val motivo = err.message.orEmpty().ifBlank { "La imprenta no respondio." }
                        val updatedFiscal = sale.copy(fiscalStatus = estado, fiscalDocNumber = numero, fiscalErrorMessage = motivo.take(400))
                        repository.updateSale(updatedFiscal)
                        cloudSyncRepository.enqueueSaleUpdate(updatedFiscal)
                        failed++
                        val lineaError = "Venta #${sale.id}: ${if (estado == "FALLIDA") "rechazada" else "pendiente"} con el documento $numero. Motivo: $motivo"
                        detalle.add(lineaError)
                        android.util.Log.w("Fiscal", lineaError)
                    }
                }
                _detalleReintentoFiscal.value = detalle
                val msg = if (failed == 0) {
                    "¡$sent factura(s) enviadas con éxito a la Imprenta Digital!"
                } else {
                    "$sent enviadas, $failed pendientes o sin confirmar. " +
                        detalle.filter { it.contains("Motivo:") }.joinToString(" ")
                }
                context?.let { android.widget.Toast.makeText(it, msg, android.widget.Toast.LENGTH_LONG).show() }
                onComplete?.invoke(sent, failed, msg)
            } catch (e: Exception) {
                val err = "Error al sincronizar facturas pendientes: ${e.message}"
                context?.let { android.widget.Toast.makeText(it, err, android.widget.Toast.LENGTH_SHORT).show() }
                onComplete?.invoke(sent, failed, err)
            } finally {
                _isSyncingFiscalInvoices.value = false
            }
        }
    }

    /**
     * Emite la factura en la impresora fiscal y actualiza la venta con lo que la impresora conteste.
     *
     * Sin confirmacion de la impresora no hay factura: si rechaza un comando, no contesta o no
     * devuelve el numero de control, la venta queda PENDIENTE con el motivo, igual que cuando falla
     * la imprenta digital. Nunca se marca emitida por haber mandado los comandos.
     */
    fun printFiscalInvoice(
        context: android.content.Context,
        sale: Sale,
        items: List<SaleItem>
    ) {
        if (!prefs.isFiscalPrinter) return
        viewModelScope.launch {
            val datos = com.example.fiscal.EmisionFiscalVenta.datos(
                rifEmisor = prefs.storeRif,
                razonSocial = prefs.storeName,
                direccion = prefs.storeAddress,
                telefono = prefs.storePhone,
                cajero = sale.cashRegisterNumber.ifBlank { "00001" },
                sale = sale,
                items = items,
                medios = com.example.fiscal.MediosPagoHka.desde(prefs.fiscalMediosPago),
                // Si la venta guardada no tiene tasa, el IGTF en bolivares queda en cero: no se
                // inventa 1,0 para completar el numero.
                igtfBs = sale.igtfUsd * sale.rateBcv
            )
            val emisor = com.example.fiscal.EmisorFiscal(
                com.example.fiscal.TransporteUsbFiscal(
                    context = context,
                    vendorId = prefs.printerUsbVendorId,
                    productId = prefs.printerUsbProductId
                )
            )
            when (val resultado = emisor.emitir(datos)) {
                is com.example.fiscal.EmisorFiscal.Resultado.Emitida -> {
                    val actualizada = sale.copy(
                        fiscalStatus = "EMITIDA",
                        fiscalDocNumber = resultado.numeroDocumento,
                        fiscalControlNumber = resultado.numeroControl,
                        fiscalErrorMessage = "",
                        fiscalAssignedAt = java.text.SimpleDateFormat("dd/MM/yyyy hh:mm a", java.util.Locale.US)
                            .format(java.util.Date())
                    )
                    repository.updateSale(actualizada)
                    cloudSyncRepository.enqueueSaleUpdate(actualizada)
                    android.util.Log.i("Fiscal", "Venta #${sale.id} emitida en impresora fiscal. Control ${resultado.numeroControl}.")
                }
                is com.example.fiscal.EmisorFiscal.Resultado.Pendiente -> {
                    val actualizada = sale.copy(
                        fiscalStatus = "PENDIENTE",
                        fiscalErrorMessage = resultado.motivo.take(400)
                    )
                    repository.updateSale(actualizada)
                    cloudSyncRepository.enqueueSaleUpdate(actualizada)
                    android.util.Log.w("Fiscal", "Venta #${sale.id} pendiente: ${resultado.motivo}")
                }
            }
        }
    }

    fun processSale(
        customerName: String,
        customerDocument: String,
        paymentCashUsd: Double,
        paymentMobileBs: Double,
        paymentCardBs: Double,
        discountUsd: Double = 0.0,
        onError: ((String) -> Unit)? = null,
        onSuccess: (Sale) -> Unit
    ): Boolean = processSale(
        customerName = customerName,
        customerDocument = customerDocument,
        paymentCashUsd = paymentCashUsd,
        paymentMobileBs = paymentMobileBs,
        paymentCardBs = paymentCardBs,
        paymentCreditUsd = 0.0,
        creditDueDate = 0L,
        creditNotes = "",
        discountUsd = discountUsd,
        onError = onError,
        onSuccess = onSuccess
    )

    fun processSale(
        customerName: String,
        customerDocument: String,
        paymentCashUsd: Double,
        paymentMobileBs: Double,
        paymentCardBs: Double,
        onSuccess: (Sale) -> Unit
    ): Boolean = processSale(customerName, customerDocument, paymentCashUsd, paymentMobileBs, paymentCardBs, 0.0, null, onSuccess)

    fun processSale(
        customerName: String,
        customerDocument: String,
        paymentCashUsd: Double,
        paymentMobileBs: Double,
        paymentCardBs: Double,
        discountUsd: Double,
        onSuccess: (Sale) -> Unit
    ): Boolean = processSale(customerName, customerDocument, paymentCashUsd, paymentMobileBs, paymentCardBs, discountUsd, null, onSuccess)

    // --- CLIENT CREDIT / DEBT MANAGEMENT (CUENTAS POR COBRAR) ---
    fun payCustomerCredit(
        saleId: Int,
        amountPaidUsd: Double,
        paymentMethod: String,
        notes: String = "",
        onComplete: () -> Unit
    ) {
        viewModelScope.launch {
            val sale = repository.getSaleById(saleId) ?: return@launch
            val newTotalPaid = (sale.creditPaidAmountUsd + amountPaidUsd).coerceAtMost(sale.paymentCreditUsd)
            val isFullyPaid = (sale.paymentCreditUsd - newTotalPaid) <= 0.009
            val appendNote = if (notes.isNotBlank()) "[$paymentMethod: \$${String.format(java.util.Locale.US, "%.2f", amountPaidUsd)}] $notes" else "[$paymentMethod: \$${String.format(java.util.Locale.US, "%.2f", amountPaidUsd)}]"
            val updatedNotes = if (sale.creditNotes.isBlank()) appendNote else "${sale.creditNotes} | $appendNote"

            repository.updateCreditPayment(saleId, isFullyPaid, newTotalPaid, updatedNotes)
            val updatedSale = sale.copy(
                isCreditPaid = isFullyPaid,
                creditPaidAmountUsd = newTotalPaid,
                creditNotes = updatedNotes
            )
            cloudSyncRepository.enqueueSaleUpdate(updatedSale)
            if (!prefs.supabaseOnly) firestoreSyncRepository.syncSaleUpdate(updatedSale)
            onComplete()
        }
    }

    // --- PURCHASE INVOICE STATUS (CUENTAS POR PAGAR A PROVEEDORES) ---
    fun updatePurchaseInvoicePayment(
        invoiceId: Int,
        isPaid: Boolean,
        notes: String = "",
        onComplete: () -> Unit = {}
    ) {
        viewModelScope.launch {
            repository.updatePurchaseInvoicePayment(
                id = invoiceId,
                isPaid = isPaid,
                paidTimestamp = if (isPaid) System.currentTimeMillis() else 0L,
                notes = notes
            )
            repository.getPurchaseInvoiceById(invoiceId)?.let { updatedInv ->
                val supplier = repository.allSuppliers.firstOrNull()?.find { it.id == updatedInv.supplierId }
                cloudSyncRepository.enqueuePurchaseInvoice(updatedInv, supplier)
                if (!prefs.supabaseOnly) firestoreSyncRepository.syncPurchaseInvoice(updatedInv, supplier)
            }
            onComplete()
        }
    }

    // --- INVENTORY IMPORT & EXPORT (CSV & JSON) ---
    fun exportProductsToCsv(): String {
        if (isTrialExpired()) return ""
        val list = allProducts.value
        val sb = StringBuilder()
        sb.append("Codigo,Nombre,Categoria,PrecioUSD,PrecioMayorUSD,Stock,CostoUSD,FacturaCompra,ExentoIVA,TieneComision,PorcentajeComision,MontoComisionUSD,EsReceta\n")
        val escapeCsv = { text: String ->
            if (text.contains(",") || text.contains("\"") || text.contains("\n")) {
                "\"" + text.replace("\"", "\"\"") + "\""
            } else {
                text
            }
        }
        list.forEach { p ->
            sb.append("${escapeCsv(p.code)},")
            sb.append("${escapeCsv(p.name)},")
            sb.append("${escapeCsv(p.category)},")
            sb.append("${String.format(java.util.Locale.US, "%.2f", p.priceUsd)},")
            sb.append("${String.format(java.util.Locale.US, "%.2f", p.wholesalePriceUsd)},")
            sb.append("${p.stock},")
            sb.append("${String.format(java.util.Locale.US, "%.2f", p.costPriceUsd)},")
            sb.append("${escapeCsv(p.invoiceNumber)},")
            sb.append("${if (p.isTaxExempt) "1" else "0"},")
            sb.append("${if (p.hasCommission) "1" else "0"},")
            sb.append("${String.format(java.util.Locale.US, "%.2f", p.commissionPercentage)},")
            sb.append("${String.format(java.util.Locale.US, "%.2f", p.commissionAmountUsd)},")
            sb.append("${if (p.isRecipe) "1" else "0"}\n")
        }
        return sb.toString()
    }

    fun exportProductsToJson(): String {
        if (isTrialExpired()) return ""
        val list = allProducts.value
        val jsonArray = org.json.JSONArray()
        list.forEach { p ->
            val obj = org.json.JSONObject()
            obj.put("code", p.code)
            obj.put("name", p.name)
            obj.put("category", p.category)
            obj.put("priceUsd", p.priceUsd)
            obj.put("stock", p.stock)
            obj.put("costPriceUsd", p.costPriceUsd)
            obj.put("invoiceNumber", p.invoiceNumber)
            obj.put("isTaxExempt", p.isTaxExempt)
            obj.put("hasCommission", p.hasCommission)
            obj.put("commissionPercentage", p.commissionPercentage)
            obj.put("commissionAmountUsd", p.commissionAmountUsd)
            obj.put("isRecipe", p.isRecipe)
            obj.put("wholesalePriceUsd", p.wholesalePriceUsd)
            jsonArray.put(obj)
        }
        return jsonArray.toString(2)
    }

    fun importProductsFromJson(
        jsonString: String,
        replaceAll: Boolean,
        onResult: (success: Boolean, count: Int, message: String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val trimmed = jsonString.trim()
                val jsonArray = if (trimmed.startsWith("[")) {
                    org.json.JSONArray(trimmed)
                } else if (trimmed.startsWith("{")) {
                    val root = org.json.JSONObject(trimmed)
                    if (root.has("products")) {
                        root.getJSONArray("products")
                    } else if (root.has("inventory")) {
                        root.getJSONArray("inventory")
                    } else {
                        val arr = org.json.JSONArray()
                        arr.put(root)
                        arr
                    }
                } else {
                    onResult(false, 0, "El formato JSON ingresado no es válido.")
                    return@launch
                }

                val parsedProducts = mutableListOf<Product>()
                for (i in 0 until jsonArray.length()) {
                    val item = jsonArray.getJSONObject(i)
                    val code = item.optString("code", item.optString("codigo", "")).trim()
                    val name = item.optString("name", item.optString("nombre", "")).trim()
                    if (name.isBlank()) continue

                    val category = item.optString("category", item.optString("categoria", "General")).trim()
                    val priceUsd = item.optDouble("priceUsd", item.optDouble("precioUsd", item.optDouble("price", item.optDouble("precio", 0.0))))
                    val stock = item.optDouble("stock", item.optDouble("cantidad", 0.0))
                    val costPriceUsd = item.optDouble("costPriceUsd", item.optDouble("costoUsd", item.optDouble("cost", 0.0)))
                    val invoiceNumber = item.optString("invoiceNumber", item.optString("factura", "")).trim()
                    val isTaxExempt = item.optBoolean("isTaxExempt", item.optBoolean("exento", false))
                    val hasCommission = item.optBoolean("hasCommission", item.optBoolean("comision", false))
                    val commissionPercentage = item.optDouble("commissionPercentage", 0.0)
                    val commissionAmountUsd = item.optDouble("commissionAmountUsd", 0.0)
                    val isRecipe = item.optBoolean("isRecipe", false)
                    val wholesalePriceUsd = item.optDouble("wholesalePriceUsd", item.optDouble("precioMayor", item.optDouble("precioAlMayor", 0.0)))

                    val finalCode = if (code.isNotBlank()) code else "P${System.currentTimeMillis() % 100000 + i}"
                    parsedProducts.add(
                        Product(
                            id = 0,
                            code = finalCode,
                            name = name,
                            category = if (category.isNotBlank()) category else "General",
                            priceUsd = maxOf(0.0, priceUsd),
                            stock = stock,
                            costPriceUsd = maxOf(0.0, costPriceUsd),
                            invoiceNumber = invoiceNumber,
                            isTaxExempt = isTaxExempt,
                            hasCommission = hasCommission,
                            commissionPercentage = commissionPercentage,
                            commissionAmountUsd = commissionAmountUsd,
                            isRecipe = isRecipe,
                            wholesalePriceUsd = maxOf(0.0, wholesalePriceUsd)
                        )
                    )
                }

                if (parsedProducts.isEmpty()) {
                    onResult(false, 0, "No se encontraron productos válidos en el archivo JSON.")
                    return@launch
                }

                // El tope de productos de la licencia se respeta tambien al importar.
                val maxAllowedJson = getMaxProductsAllowed()
                val catalogBeforeJson = repository.allProducts.firstOrNull().orEmpty()
                val codigosExistentes = catalogBeforeJson.map { it.code.trim().uppercase() }.toSet()
                val nuevosJson = if (replaceAll) parsedProducts.size else parsedProducts.count {
                    it.code.isBlank() || it.code.trim().uppercase() !in codigosExistentes
                }
                val totalQuedariaJson = (if (replaceAll) 0 else catalogBeforeJson.size) + nuevosJson
                if (totalQuedariaJson > maxAllowedJson) {
                    onResult(
                        false,
                        0,
                        "Tu licencia permite $maxAllowedJson productos y esta importación dejaría $totalQuedariaJson. No se importó nada: pide ampliar la licencia o reduce el archivo."
                    )
                    return@launch
                }

                val firestoreBatch = mutableListOf<com.example.data.repository.AiBatchProductUpdate>()
                if (replaceAll) {
                    val previousCatalog = repository.allProducts.firstOrNull().orEmpty()
                    repository.deleteAllProducts()
                    for (oldProd in previousCatalog) {
                        cloudSyncRepository.enqueueProductDelete(oldProd)
                        if (!prefs.supabaseOnly) firestoreSyncRepository.syncProductDelete(oldProd)
                    }
                    val savedImported = mutableListOf<Product>()
                    for (p in parsedProducts) {
                        val newId = repository.insertProductAndGetId(p).toInt()
                        savedImported.add(p.copy(id = newId))
                    }
                    for (saved in savedImported) {
                        cloudSyncRepository.enqueueProductCreate(saved, savedImported)
                        firestoreBatch.add(
                            com.example.data.repository.AiBatchProductUpdate(
                                product = saved,
                                stockDelta = null,
                                isNewProduct = true
                            )
                        )
                    }
                } else {
                    val catalogSnapshot = repository.allProducts.firstOrNull().orEmpty()
                    for (p in parsedProducts) {
                        val existing = repository.getProductByCode(p.code)
                        if (existing != null) {
                            val updated = p.copy(id = existing.id)
                            repository.updateProduct(updated)
                            val delta = if (!updated.isRecipe && !updated.isCombo && kotlin.math.abs(updated.stock - existing.stock) > 0.0001) {
                                updated.stock - existing.stock
                            } else null
                            cloudSyncRepository.enqueueProductUpdateWithoutStock(updated, catalogSnapshot, delta ?: 0.0)
                            firestoreBatch.add(
                                com.example.data.repository.AiBatchProductUpdate(
                                    product = updated,
                                    stockDelta = delta,
                                    isNewProduct = false,
                                    oldProductBeforeEdit = existing
                                )
                            )
                        } else {
                            val newId = repository.insertProductAndGetId(p).toInt()
                            val saved = p.copy(id = newId)
                            cloudSyncRepository.enqueueProductCreate(saved, catalogSnapshot)
                            firestoreBatch.add(
                                com.example.data.repository.AiBatchProductUpdate(
                                    product = saved,
                                    stockDelta = null,
                                    isNewProduct = true
                                )
                            )
                        }
                    }
                }
                if (!prefs.supabaseOnly) firestoreSyncRepository.syncAiBatchInventoryUpdates(firestoreBatch)

                onResult(true, parsedProducts.size, "Se importaron exitosamente ${parsedProducts.size} productos y se sincronizaron con la nube en tiempo real.")
            } catch (e: Exception) {
                onResult(false, 0, "Error al procesar JSON: ${e.localizedMessage ?: e.message}")
            }
        }
    }

    /**
     * Importa productos procesados y validados desde un archivo CSV.
     * Si el producto ya existe (por código o nombre), suma la cantidad nueva a la existente y actualiza los precios.
     * Si es nuevo, lo crea e inserta en la base de datos y la nube.
     */
    fun importProductsFromCsv(
        parsedRows: List<com.example.utils.ParsedCsvProductRow>,
        onResult: (success: Boolean, importedCount: Int, updatedCount: Int, createdCount: Int, message: String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                if (parsedRows.isEmpty()) {
                    onResult(false, 0, 0, 0, "No hay filas válidas para importar.")
                    return@launch
                }

                var updatedCount = 0
                var createdCount = 0
                var skippedByLimit = 0
                val maxAllowedCsv = getMaxProductsAllowed()
                val currentProducts = repository.allProducts.firstOrNull() ?: allProducts.value
                val firestoreBatch = mutableListOf<com.example.data.repository.AiBatchProductUpdate>()

                for ((index, row) in parsedRows.withIndex()) {
                    // Buscar coincidencia existente por código (si está presente) o por nombre
                    val existing = if (row.code.isNotBlank()) {
                        repository.getProductByCode(row.code)
                            ?: currentProducts.find { it.code.equals(row.code, ignoreCase = true) }
                            ?: currentProducts.find { it.name.trim().equals(row.productName.trim(), ignoreCase = true) }
                    } else {
                        repository.getProductByName(row.productName)
                            ?: currentProducts.find { it.name.trim().equals(row.productName.trim(), ignoreCase = true) }
                    }

                    if (existing != null) {
                        // Suma la cantidad nueva a la existente y actualiza los precios con los del CSV
                        val newStock = existing.stock + row.quantity
                        val updatedProduct = existing.copy(
                            stock = newStock,
                            priceUsd = row.salePrice,
                            costPriceUsd = row.costPrice,
                            wholesalePriceUsd = if (row.wholesalePrice > 0.0) row.wholesalePrice else existing.wholesalePriceUsd,
                            category = if (row.category.isNotBlank() && row.category != "General") row.category else existing.category
                        )
                        repository.updateProduct(updatedProduct)
                        cloudSyncRepository.enqueueProductUpdateWithoutStock(
                            updatedProduct,
                            currentProducts,
                            row.quantity.toDouble()
                        )
                        firestoreBatch.add(
                            com.example.data.repository.AiBatchProductUpdate(
                                product = updatedProduct,
                                stockDelta = row.quantity.toDouble(),
                                isNewProduct = false,
                                oldProductBeforeEdit = existing
                            )
                        )
                        updatedCount++
                    } else if (currentProducts.size + createdCount >= maxAllowedCsv) {
                        // Tope de productos de la licencia: los nuevos de mas no se crean.
                        skippedByLimit++
                    } else {
                        val finalCode = if (row.code.isNotBlank()) {
                            row.code
                        } else {
                            "P${(System.currentTimeMillis() % 1000000) + index}"
                        }
                        val newProduct = Product(
                            id = 0,
                            code = finalCode,
                            name = row.productName.trim(),
                            category = if (row.category.isNotBlank()) row.category.trim() else "General",
                            priceUsd = row.salePrice,
                            stock = row.quantity.toDouble(),
                            costPriceUsd = row.costPrice,
                            wholesalePriceUsd = row.wholesalePrice
                        )
                        val newId = repository.insertProductAndGetId(newProduct).toInt()
                        val savedProduct = newProduct.copy(id = newId)
                        cloudSyncRepository.enqueueProductCreate(savedProduct, currentProducts)
                        firestoreBatch.add(
                            com.example.data.repository.AiBatchProductUpdate(
                                product = savedProduct,
                                stockDelta = row.quantity.toDouble(),
                                isNewProduct = true
                            )
                        )
                        createdCount++
                    }
                }
                if (!prefs.supabaseOnly) firestoreSyncRepository.syncAiBatchInventoryUpdates(firestoreBatch)

                val totalImported = updatedCount + createdCount
                val avisoTope = if (skippedByLimit > 0) {
                    " Se omitieron $skippedByLimit producto(s) nuevos porque tu licencia permite $maxAllowedCsv."
                } else ""
                onResult(
                    true,
                    totalImported,
                    updatedCount,
                    createdCount,
                    "Se importaron $totalImported productos correctamente ($createdCount nuevos, $updatedCount actualizados).$avisoTope"
                )
            } catch (e: Exception) {
                onResult(false, 0, 0, 0, "Error al importar productos: ${e.localizedMessage ?: e.message}")
            }
        }
    }

    // --- HELD SALES (FACTURAS EN ESPERA / GUARDADAS) ---
    fun holdCurrentCart(
        note: String,
        customerName: String = "Cliente General",
        customerDocument: String = "V-00000000",
        onSuccess: () -> Unit
    ) {
        if (_cart.value.isEmpty()) return
        val currentCart = _cart.value
        val discount = _cartDiscountUsd.value
        val totalUsd = currentCart.sumOf { it.product.priceUsd * it.quantity } - discount
        val count = currentCart.sumOf { it.quantity }
        val currentCashier = _currentUser.value?.username ?: "Cajero"
        val currentRegister = prefs.cashRegisterNumber.ifBlank { "01" }
        val heldSale = HeldSale(
            note = if (note.isBlank()) "Cliente en Espera" else note.trim(),
            customerName = customerName.ifBlank { "Cliente General" },
            customerDocument = customerDocument.ifBlank { "V-00000000" },
            timestamp = System.currentTimeMillis(),
            discountUsd = discount,
            totalEstimatedUsd = maxOf(0.0, totalUsd),
            itemCount = count,
            cashierName = currentCashier,
            cashRegisterNumber = currentRegister
        )
        val heldItems = currentCart.map {
            HeldSaleItem(
                heldSaleId = 0,
                productId = it.product.id,
                productName = it.product.name,
                quantity = it.quantity,
                priceUsd = it.product.priceUsd,
                isTaxExempt = it.product.isTaxExempt,
                garantiaValor = it.garantiaValor,
                garantiaUnidad = it.garantiaUnidad
            )
        }
        viewModelScope.launch {
            repository.saveHeldSale(heldSale, heldItems)
            clearCart()
            onSuccess()
        }
    }

    fun restoreHeldCart(heldSaleId: Int, onSuccess: () -> Unit) {
        viewModelScope.launch {
            val items = repository.getItemsForHeldSaleDirect(heldSaleId)
            val products = repository.allProducts.firstOrNull() ?: emptyList()
            val newCartItems = mutableListOf<CartItem>()
            for (item in items) {
                val prod = products.find { it.id == item.productId } ?: Product(
                    id = item.productId,
                    code = "P-${item.productId}",
                    name = item.productName,
                    priceUsd = item.priceUsd,
                    costPriceUsd = 0.0,
                    stock = 999.0,
                    category = "General",
                    isTaxExempt = item.isTaxExempt
                )
                newCartItems.add(
                    CartItem(
                        prod,
                        item.quantity,
                        garantiaValor = item.garantiaValor,
                        garantiaUnidad = item.garantiaUnidad
                    )
                )
            }
            _cart.value = newCartItems
            repository.deleteHeldSale(heldSaleId)
            onSuccess()
        }
    }

    fun deleteHeldSale(heldSaleId: Int) {
        viewModelScope.launch {
            repository.deleteHeldSale(heldSaleId)
        }
    }

    // --- ORDERS MODULE ACTIONS (P4, P5, P6, P7) ---

    fun canCurrentUserAccessOrders(): Boolean {
        if (!prefs.ordersEnabled) return false
        val role = _currentUser.value?.role?.trim()?.uppercase().orEmpty()
        if (role == "ADMIN" || role == "ADMINISTRADOR" || role == "ORDERS" || isMasterAccount()) return true
        val allowed = prefs.ordersRoles.split(",").map { it.trim().uppercase() }.filter { it.isNotBlank() }.toSet()
        return role in allowed
    }

    fun generateOrderFromSale(
        sale: Sale,
        items: List<SaleItem>,
        tableLabel: String = "",
        notes: String = "",
        onDone: (Order) -> Unit,
        onError: (String) -> Unit
    ) {
        if (sale.id <= 0) {
            onError("Primero cobra la venta")
            return
        }
        viewModelScope.launch {
            try {
                val saleCloudId = com.example.data.remote.FirestoreMappers.canonicalSaleDocId(sale)
                val existing = repository.getOrderBySaleCloudId(saleCloudId)
                    ?: repository.getOrderBySaleLocalId(sale.id)
                if (existing != null) {
                    onDone(existing)
                    return@launch
                }

                val catalog = repository.allProducts.firstOrNull().orEmpty()
                val nowMs = System.currentTimeMillis()
                val nextNum = repository.getMaxOrderNumber() + 1
                val actor = _currentUser.value?.username.orEmpty()
                val actorRole = _currentUser.value?.role.orEmpty()
                val draft = Order(
                    orderNumber = nextNum,
                    saleCloudId = saleCloudId,
                    saleLocalId = sale.id,
                    customerName = sale.customerName.ifBlank { "Cliente General" },
                    customerDocument = sale.customerDocument,
                    tableLabel = tableLabel.trim(),
                    origin = OrderOrigin.CAJA,
                    status = OrderStatus.PENDIENTE,
                    paymentStatus = OrderPaymentStatus.COBRADO,
                    linesCount = items.size,
                    totalUsd = sale.totalUsd,
                    notes = notes.trim(),
                    createdAtMs = nowMs,
                    updatedAtMs = nowMs,
                    createdByUsername = actor,
                    createdByRole = actorRole,
                    chargedAtMs = sale.timestamp.takeIf { it > 0L } ?: nowMs,
                    chargedBy = actor
                )
                val cloudId = com.example.data.remote.FirestoreMappers.canonicalOrderDocId(draft)
                val orderWithId = draft.copy(cloudId = cloudId)
                val localOrderId = repository.insertOrder(orderWithId).toInt()
                val savedOrder = orderWithId.copy(id = localOrderId)

                val orderItems = items.mapIndexed { idx, si ->
                    val prod = catalog.find { it.id == si.productId }
                    val prodCloudId = if (prod != null) {
                        com.example.data.remote.FirestoreMappers.canonicalProductDocId(prod)
                    } else {
                        si.productId.toString()
                    }
                    OrderItem(
                        cloudId = com.example.data.remote.FirestoreMappers.canonicalOrderItemDocId(cloudId, idx),
                        orderLocalId = localOrderId,
                        orderCloudId = cloudId,
                        productCloudId = prodCloudId,
                        productName = si.productName,
                        quantity = si.quantity,
                        priceUsd = si.priceUsd,
                        taxExempt = si.isTaxExempt,
                        notes = "",
                        position = idx
                    )
                }
                if (orderItems.isNotEmpty()) {
                    repository.insertOrderItems(orderItems)
                }

                // Supabase primero (outbox): asi el pedido sale del telefono aunque no haya red.
                cloudSyncRepository.enqueueOrder(savedOrder, orderItems)
                // Escritura inmediata transaccional; si falla la red queda local para reconciliación al iniciar
                if (!prefs.supabaseOnly) firestoreSyncRepository.recordOrderAtomically(savedOrder, orderItems)
                onDone(savedOrder)
            } catch (e: Exception) {
                onError(e.message ?: "No se pudo generar el pedido.")
            }
        }
    }

    fun createManualOrder(
        customerName: String,
        customerDocument: String,
        tableLabel: String,
        notes: String,
        lines: List<Pair<Product, Double>>,
        onDone: (Order) -> Unit,
        onError: (String) -> Unit
    ) {
        if (lines.isEmpty()) {
            onError("Agrega al menos un producto al pedido.")
            return
        }
        viewModelScope.launch {
            try {
                val nowMs = System.currentTimeMillis()
                val nextNum = repository.getMaxOrderNumber() + 1
                val actor = _currentUser.value?.username.orEmpty()
                val actorRole = _currentUser.value?.role.orEmpty()
                val totalUsd = lines.sumOf { (prod, qty) -> prod.priceUsd * qty }
                val draft = Order(
                    orderNumber = nextNum,
                    saleCloudId = "",
                    saleLocalId = 0,
                    customerName = customerName.trim().ifBlank { "Cliente General" },
                    customerDocument = customerDocument.trim(),
                    tableLabel = tableLabel.trim(),
                    origin = OrderOrigin.MANUAL,
                    status = OrderStatus.PENDIENTE,
                    paymentStatus = OrderPaymentStatus.POR_COBRAR,
                    linesCount = lines.size,
                    totalUsd = totalUsd,
                    notes = notes.trim(),
                    createdAtMs = nowMs,
                    updatedAtMs = nowMs,
                    createdByUsername = actor,
                    createdByRole = actorRole
                )
                val cloudId = com.example.data.remote.FirestoreMappers.canonicalOrderDocId(draft)
                val orderWithId = draft.copy(cloudId = cloudId)
                val localOrderId = repository.insertOrder(orderWithId).toInt()
                val savedOrder = orderWithId.copy(id = localOrderId)

                val orderItems = lines.mapIndexed { idx, (prod, qty) ->
                    OrderItem(
                        cloudId = com.example.data.remote.FirestoreMappers.canonicalOrderItemDocId(cloudId, idx),
                        orderLocalId = localOrderId,
                        orderCloudId = cloudId,
                        productCloudId = com.example.data.remote.FirestoreMappers.canonicalProductDocId(prod),
                        productName = prod.name,
                        quantity = qty,
                        priceUsd = prod.priceUsd,
                        taxExempt = prod.isTaxExempt,
                        notes = "",
                        position = idx
                    )
                }
                repository.insertOrderItems(orderItems)
                cloudSyncRepository.enqueueOrder(savedOrder, orderItems)
                if (!prefs.supabaseOnly) firestoreSyncRepository.recordOrderAtomically(savedOrder, orderItems)
                onDone(savedOrder)
            } catch (e: Exception) {
                onError(e.message ?: "No se pudo crear el pedido.")
            }
        }
    }

    fun computeOrderStockShortages(items: List<OrderItem>, catalog: List<Product>): Map<String, Double> {
        val shortages = linkedMapOf<String, Double>()
        for (item in items) {
            val prod = catalog.find {
                com.example.data.remote.FirestoreMappers.canonicalProductDocId(it) == item.productCloudId
            } ?: catalog.find { it.name.trim().equals(item.productName.trim(), ignoreCase = true) }
            if (prod == null || prod.isRecipe) continue
            val available = if (prod.isCombo) {
                prod.calculateAvailableComboStock(catalog).toDouble()
            } else {
                prod.stock
            }
            if (available < item.quantity - 1e-6) {
                shortages[item.productName] = (item.quantity - available).coerceAtLeast(0.0)
            }
        }
        return shortages
    }

    /**
     * Cuando el pedido vino de la tienda publica (tabla `pedidos`), el estado se escribe de vuelta
     * en esa fila para que la web no lo siga ofreciendo como pendiente. Solo estado y fecha.
     */
    private suspend fun escribirEstadoEnPedidoDeLaTienda(order: Order, targetStatus: String) {
        val pedidoId = pedidoIdDeLaTienda(order.cloudId, order.origin) ?: return
        val estadoTienda = estadoTiendaPara(targetStatus) ?: return
        val cobradoEn = if (estadoTienda == "cobrado") {
            val fmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US)
            fmt.timeZone = java.util.TimeZone.getTimeZone("UTC")
            fmt.format(java.util.Date())
        } else null
        try {
            val repo = com.example.data.repository.CatalogoRepository(prefs.appContext, prefs)
            repo.supabase.cargarSesionGuardada()
            if (repo.supabase.usuarioId() == null) return
            val res = repo.actualizarEstadoPedido(pedidoId, estadoTienda, cobradoEn)
            if (res.isFailure) {
                lastAppContext?.let { ctx ->
                    android.widget.Toast.makeText(
                        ctx,
                        "El pedido quedó ${OrderStatus.displayLabelEs(targetStatus)} en este equipo, pero no se pudo avisar a la tienda. Se reintenta al abrir la app.",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("PosViewModel", "No se pudo escribir el estado en pedidos: ${e.message}")
        }
    }

    fun updateOrderStatus(
        order: Order,
        targetStatus: String,
        reason: String = "",
        onResult: (Boolean, String) -> Unit
    ) {
        if (!OrderTransitions.canTransition(order.status, targetStatus)) {
            onResult(false, OrderTransitions.rejectionMessage(order.status, targetStatus))
            return
        }
        if (targetStatus == OrderStatus.CANCELADO && order.paymentStatus == OrderPaymentStatus.COBRADO) {
            onResult(false, "Un pedido cobrado se cancela anulando la venta correspondiente.")
            return
        }
        val actor = _currentUser.value?.username.orEmpty()
        val role = _currentUser.value?.role.orEmpty()
        viewModelScope.launch {
            val res = if (!prefs.supabaseOnly) {
                firestoreSyncRepository.updateOrderStatusAtomically(
                    orderCloudId = order.cloudId,
                    target = targetStatus,
                    actorUsername = actor,
                    actorRole = role,
                    reason = reason
                )
            } else {
                val nowMs = System.currentTimeMillis()
                val updated = order.copy(
                    status = targetStatus,
                    updatedAtMs = nowMs,
                    statusChangedAtMs = nowMs,
                    statusChangedBy = actor,
                    deliveredAtMs = if (targetStatus == OrderStatus.ENTREGADO) nowMs else order.deliveredAtMs,
                    cancelledAtMs = if (targetStatus == OrderStatus.CANCELADO) nowMs else order.cancelledAtMs,
                    cancelledBy = if (targetStatus == OrderStatus.CANCELADO) actor else order.cancelledBy,
                    cancelReason = if (targetStatus == OrderStatus.CANCELADO) reason else order.cancelReason
                )
                repository.updateOrder(updated)
                cloudSyncRepository.enqueueOrderStatus(updated)
                Result.success(Unit)
            }
            res.onSuccess {
                escribirEstadoEnPedidoDeLaTienda(order, targetStatus)
                onResult(true, "Pedido #${order.orderNumber} actualizado a ${OrderStatus.displayLabelEs(targetStatus)}.")
            }.onFailure { err ->
                onResult(false, err.message ?: "No se pudo actualizar el pedido.")
            }
        }
    }

    fun loadOrderIntoCart(order: Order, onReady: () -> Unit, onError: (String) -> Unit) {
        if (order.paymentStatus == OrderPaymentStatus.COBRADO) {
            onError("Este pedido ya fue cobrado")
            return
        }
        withCartReplaceGuard("cargar el pedido de ${order.customerName}") {
            loadOrderIntoCartConfirmed(order, onReady, onError)
        }
    }

    private fun loadOrderIntoCartConfirmed(order: Order, onReady: () -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            val remote = if (!prefs.supabaseOnly) firestoreSyncRepository.fetchRemoteOrderByCloudId(order.cloudId) else null
            if (remote != null && remote.paymentStatus == OrderPaymentStatus.COBRADO) {
                repository.updateOrder(order.copy(paymentStatus = OrderPaymentStatus.COBRADO, saleCloudId = remote.saleCloudId, saleLocalId = remote.saleLocalId))
                onError("Este pedido ya fue cobrado")
                return@launch
            }
            val items = repository.getItemsByOrderCloudId(order.cloudId)
                .ifEmpty { repository.getItemsByOrderLocalId(order.id) }
            if (items.isEmpty()) {
                onError("El pedido no tiene productos cargados.")
                return@launch
            }
            val catalog = repository.allProducts.firstOrNull().orEmpty()
            val shortages = computeOrderStockShortages(items, catalog)
            val newCart = items.map { oi ->
                val prod = catalog.find {
                    com.example.data.remote.FirestoreMappers.canonicalProductDocId(it) == oi.productCloudId
                } ?: catalog.find { it.name.trim().equals(oi.productName.trim(), ignoreCase = true) }
                ?: Product(
                    id = 0,
                    code = oi.productCloudId.ifBlank { "PED-${oi.position}" },
                    name = oi.productName,
                    category = "Pedidos",
                    priceUsd = oi.priceUsd,
                    stock = oi.quantity,
                    costPriceUsd = 0.0,
                    isTaxExempt = oi.taxExempt
                )
                CartItem(prod, oi.quantity, customPrice = oi.priceUsd)
            }
            _cart.value = newCart
            _activeDeliveryNoteToInvoiceId.value = null
            _activeLinkedOrderCloudId.value = order.cloudId
            _activeLinkedOrderShortage.value = shortages.isNotEmpty()
            _pendingOrderCustomer.value = order.customerName to order.customerDocument
            onReady()
        }
    }

    fun cancelOrderLinkedToSale(sale: Sale, onResult: ((Boolean, String) -> Unit)? = null) {
        viewModelScope.launch {
            val res = if (!prefs.supabaseOnly) {
                firestoreSyncRepository.cancelOrderLinkedToSale(sale, _currentUser.value?.username.orEmpty())
            } else {
                val actor = _currentUser.value?.username.orEmpty()
                val linked = repository.allOrders.firstOrNull().orEmpty().firstOrNull {
                    it.saleCloudId == sale.let { s -> com.example.data.remote.FirestoreMappers.canonicalSaleDocId(s) }
                }
                if (linked != null && linked.status != OrderStatus.CANCELADO) {
                    val nowMs = System.currentTimeMillis()
                    val cancelled = linked.copy(
                        status = OrderStatus.CANCELADO,
                        updatedAtMs = nowMs,
                        statusChangedAtMs = nowMs,
                        statusChangedBy = actor,
                        cancelledAtMs = nowMs,
                        cancelledBy = actor,
                        cancelReason = "Venta anulada"
                    )
                    repository.updateOrder(cancelled)
                    cloudSyncRepository.enqueueOrderStatus(cancelled)
                    // Si el pedido vino de la tienda, la web tiene que verlo anulado.
                    escribirEstadoEnPedidoDeLaTienda(cancelled, OrderStatus.CANCELADO)
                }
                Result.success(Unit)
            }
            res.onSuccess { onResult?.invoke(true, "Pedido enlazado cancelado.") }
                .onFailure { err -> onResult?.invoke(false, err.message ?: "No se pudo cancelar el pedido enlazado.") }
        }
    }

    fun getItemsForHeldSale(heldSaleId: Int) = repository.getItemsForHeldSale(heldSaleId)

    // --- DELIVERY NOTES (NOTAS DE ENTREGA SIN FACTURAR) ---
    fun setDeliveryNoteCurrency(currency: String) {
        _deliveryNoteCurrency.value = if (currency.equals("BS", ignoreCase = true)) "BS" else "USD"
    }

    fun addToDeliveryNoteCart(product: Product): Boolean {
        val current = _deliveryNoteCart.value.toMutableList()
        val existing = current.find { it.product.id == product.id && it.customPrice == null }
        val maxAvailable = if (product.isRecipe) 9999.0
                           else if (product.isCombo) product.calculateAvailableComboStock(allProducts.value).toDouble()
                           else product.stock

        val totalQtyForProduct = current.filter { it.product.id == product.id }.sumOf { it.quantity }

        return if (product.isRecipe) {
            if (existing != null) {
                current[current.indexOf(existing)] = existing.copy(quantity = existing.quantity + 1.0)
            } else {
                current.add(CartItem(product, 1.0))
            }
            _deliveryNoteCart.value = current
            true
        } else if (totalQtyForProduct + 1.0 <= maxAvailable + 0.0001) {
            if (existing != null) {
                current[current.indexOf(existing)] = existing.copy(quantity = existing.quantity + 1.0)
            } else {
                current.add(CartItem(product, 1.0))
            }
            _deliveryNoteCart.value = current
            true
        } else {
            false
        }
    }

    fun updateDeliveryNoteCartItem(item: CartItem, newQuantity: Double, newPriceUsd: Double? = null) {
        val current = _deliveryNoteCart.value.toMutableList()
        var index = current.indexOfFirst { it === item }
        if (index == -1) {
            index = current.indexOfFirst {
                it.product.id == item.product.id && it.customPrice == item.customPrice
            }
        }
        if (index != -1) {
            if (newQuantity <= 0.0) {
                current.removeAt(index)
            } else {
                val product = current[index].product
                val maxAvailable = if (product.isRecipe) 9999.0
                                   else if (product.isCombo) product.calculateAvailableComboStock(allProducts.value).toDouble()
                                   else product.stock
                val otherQty = current.filterIndexed { i, cartItem -> i != index && cartItem.product.id == product.id }
                    .sumOf { it.quantity }
                val cappedQty = if (product.isRecipe) newQuantity else newQuantity.coerceAtMost(maxOf(0.0, maxAvailable - otherQty))
                if (cappedQty <= 0.0) {
                    current.removeAt(index)
                } else {
                    val normalizedPrice = newPriceUsd?.let { p ->
                        if (kotlin.math.abs(p - product.priceUsd) < 0.0001) null else maxOf(0.0, p)
                    }
                    current[index] = current[index].copy(quantity = cappedQty, customPrice = normalizedPrice)
                }
            }
            _deliveryNoteCart.value = current
        }
    }

    fun removeFromDeliveryNoteCart(item: CartItem) {
        val current = _deliveryNoteCart.value.toMutableList()
        var index = current.indexOfFirst { it === item }
        if (index == -1) {
            index = current.indexOfFirst {
                it.product.id == item.product.id && it.customPrice == item.customPrice
            }
        }
        if (index != -1) {
            current.removeAt(index)
            _deliveryNoteCart.value = current
        }
    }

    fun clearDeliveryNoteCart() {
        _deliveryNoteCart.value = emptyList()
    }

    fun processDedicatedDeliveryNote(
        customerName: String,
        customerDocument: String,
        recipientName: String,
        reasonOrObservation: String,
        displayCurrency: String,
        onSuccess: (DeliveryNote, List<DeliveryNoteItem>) -> Unit,
        onLimitReached: ((String) -> Unit)? = null
    ): Boolean {
        val currentCart = _deliveryNoteCart.value
        if (currentCart.isEmpty()) return false
        if (isTrialExpired()) {
            onLimitReached?.invoke("El período de prueba de 15 días terminó. Registra una clave de licencia para seguir facturando.")
            return false
        }
        if (_isDeviceLimitBlocked.value) {
            onLimitReached?.invoke("Este equipo supera el máximo de dispositivos de la licencia. Libera uno desde el panel de licencias o amplía el plan.")
            return false
        }
        if (!canProcessMoreInvoicesToday()) {
            onLimitReached?.invoke(movementLimitMessage())
            return false
        }
        // Sin tasa del BCV no se emite: antes se usaba 1,0 y el total en bolivares salia 1 a 1.
        if (_bcvRate.value <= 0.001) {
            onLimitReached?.invoke(
                "No hay tasa del BCV: no se puede emitir sin tasa. Actualizala desde el boton de la tasa " +
                    "o cargala a mano, y volve a intentar."
            )
            return false
        }
        val rate = _bcvRate.value
        val totalUsd = currentCart.sumOf { it.effectivePrice * it.quantity }
        val totalBs = totalUsd * rate
        val currencyNormalized = if (displayCurrency.equals("BS", ignoreCase = true)) "BS" else "USD"

        val currentCashier = _currentUser.value?.username ?: "Cajero"
        val currentRegister = prefs.cashRegisterNumber.ifBlank { "01" }

        viewModelScope.launch {
            val noteNumber = repository.getNextDeliveryNoteNumber()
            val note = DeliveryNote(
                noteNumber = noteNumber,
                customerName = customerName.ifBlank { "Cliente General" },
                customerDocument = customerDocument.ifBlank { "V-00000000" },
                recipientName = recipientName.ifBlank { customerName.ifBlank { "Persona Receptora" } },
                reasonOrObservation = reasonOrObservation.ifBlank { "Despacho de mercancía - No válido para crédito fiscal" },
                timestamp = System.currentTimeMillis(),
                totalEstimatedUsd = totalUsd,
                totalEstimatedBs = totalBs,
                rateBcv = rate,
                status = "ENTREGADO",
                cashierName = currentCashier,
                cashRegisterNumber = currentRegister,
                displayCurrency = currencyNormalized
            )
            val items = currentCart.map {
                DeliveryNoteItem(
                    deliveryNoteId = 0,
                    productId = it.product.id,
                    productName = it.product.name,
                    quantity = it.quantity,
                    priceUsd = it.effectivePrice
                )
            }
            val preNoteCatalog = repository.allProducts.firstOrNull().orEmpty()
            val id = repository.processDeliveryNote(note, items)
            val finalNote = note.copy(id = id.toInt())
            val finalItems = items.map { it.copy(deliveryNoteId = id.toInt()) }
            clearDeliveryNoteCart()
            onSuccess(finalNote, finalItems)
            cloudSyncRepository.enqueueDeliveryNote(finalNote, finalItems, preNoteCatalog)
            if (!prefs.supabaseOnly) firestoreSyncRepository.recordDeliveryNoteAtomically(finalNote, finalItems, preNoteCatalog)
        }
        return true
    }

    fun processDeliveryNote(
        customerName: String,
        customerDocument: String,
        recipientName: String,
        reasonOrObservation: String,
        displayCurrency: String = "USD",
        onSuccess: (DeliveryNote) -> Unit,
        onLimitReached: ((String) -> Unit)? = null
    ): Boolean {
        if (_cart.value.isEmpty()) return false
        if (isTrialExpired()) {
            onLimitReached?.invoke("El período de prueba de 15 días terminó. Registra una clave de licencia para seguir facturando.")
            return false
        }
        if (_isDeviceLimitBlocked.value) {
            onLimitReached?.invoke("Este equipo supera el máximo de dispositivos de la licencia. Libera uno desde el panel de licencias o amplía el plan.")
            return false
        }
        if (!canProcessMoreInvoicesToday()) {
            onLimitReached?.invoke(movementLimitMessage())
            return false
        }
        val currentCart = _cart.value
        // Sin tasa del BCV no se emite: antes se usaba 1,0 y el total en bolivares salia 1 a 1.
        if (_bcvRate.value <= 0.001) {
            onLimitReached?.invoke(
                "No hay tasa del BCV: no se puede emitir sin tasa. Actualizala desde el boton de la tasa " +
                    "o cargala a mano, y volve a intentar."
            )
            return false
        }
        val rate = _bcvRate.value
        val totalUsd = currentCart.sumOf { it.effectivePrice * it.quantity }
        val totalBs = totalUsd * rate
        val currencyNormalized = if (displayCurrency.equals("BS", ignoreCase = true)) "BS" else "USD"

        val currentCashier = _currentUser.value?.username ?: "Cajero"
        val currentRegister = prefs.cashRegisterNumber.ifBlank { "01" }

        viewModelScope.launch {
            val preNoteCatalog = repository.allProducts.firstOrNull().orEmpty()
            val noteNumber = repository.getNextDeliveryNoteNumber()
            val note = DeliveryNote(
                noteNumber = noteNumber,
                customerName = customerName.ifBlank { "Cliente General" },
                customerDocument = customerDocument.ifBlank { "V-00000000" },
                recipientName = recipientName.ifBlank { customerName.ifBlank { "Persona Receptora" } },
                reasonOrObservation = reasonOrObservation.ifBlank { "Despacho de mercancía - No válido para crédito fiscal" },
                timestamp = System.currentTimeMillis(),
                totalEstimatedUsd = totalUsd,
                totalEstimatedBs = totalBs,
                rateBcv = rate,
                status = "ENTREGADO",
                cashierName = currentCashier,
                cashRegisterNumber = currentRegister,
                displayCurrency = currencyNormalized
            )
            val items = currentCart.map {
                DeliveryNoteItem(
                    deliveryNoteId = 0,
                    productId = it.product.id,
                    productName = it.product.name,
                    quantity = it.quantity,
                    priceUsd = it.effectivePrice
                )
            }
            val id = repository.processDeliveryNote(note, items)
            val finalNote = note.copy(id = id.toInt())
            val finalItems = items.map { it.copy(deliveryNoteId = id.toInt()) }
            clearCart()
            onSuccess(finalNote)
            cloudSyncRepository.enqueueDeliveryNote(finalNote, finalItems, preNoteCatalog)
            if (!prefs.supabaseOnly) firestoreSyncRepository.recordDeliveryNoteAtomically(finalNote, finalItems, preNoteCatalog)
        }
        return true
    }

    fun getItemsForDeliveryNote(noteId: Int) = repository.getItemsForDeliveryNote(noteId)

    fun cancelDeliveryNote(noteId: Int) {
        viewModelScope.launch {
            val note = repository.getDeliveryNoteById(noteId)
            val items = repository.getItemsForDeliveryNoteDirect(noteId)
            val catalog = repository.allProducts.firstOrNull().orEmpty()
            repository.cancelDeliveryNote(noteId)
            if (note != null && note.status != "ANULADO") {
                cloudSyncRepository.enqueueDeliveryNoteStatusOrCancel(note.copy(status = "ANULADO"), items, catalog)
                if (!prefs.supabaseOnly) firestoreSyncRepository.cancelDeliveryNoteAtomically(note, items, catalog)
            }
        }
    }

    fun loadDeliveryNoteToCart(noteId: Int, onSuccess: () -> Unit) {
        val noteLabel = allDeliveryNotes.value.find { it.id == noteId }?.noteNumber ?: "la nota"
        withCartReplaceGuard("facturar la nota $noteLabel") {
            loadDeliveryNoteToCartConfirmed(noteId, onSuccess)
        }
    }

    private fun loadDeliveryNoteToCartConfirmed(noteId: Int, onSuccess: () -> Unit) {
        viewModelScope.launch {
            val note = allDeliveryNotes.value.find { it.id == noteId } ?: repository.getDeliveryNoteById(noteId)
            if (note != null && (note.status == "FACTURADO" || note.status == "ANULADO")) {
                lastAppContext?.let { ctx ->
                    val msg = if (note.status == "FACTURADO") {
                        "La nota ${note.noteNumber} ya fue facturada."
                    } else {
                        "La nota ${note.noteNumber} esta anulada."
                    }
                    android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_LONG).show()
                }
                return@launch
            }
            val items = repository.getItemsForDeliveryNoteDirect(noteId)
            val products = repository.allProducts.firstOrNull() ?: emptyList()
            val newCartItems = mutableListOf<CartItem>()
            for (item in items) {
                val prod = products.find { it.id == item.productId } ?: Product(
                    id = item.productId,
                    code = "P-${item.productId}",
                    name = item.productName,
                    priceUsd = item.priceUsd,
                    costPriceUsd = 0.0,
                    stock = 999.0,
                    category = "General"
                )
                val customPrice = if (kotlin.math.abs(item.priceUsd - prod.priceUsd) > 0.001) item.priceUsd else null
                newCartItems.add(CartItem(prod, item.quantity, customPrice = customPrice))
            }
            _cart.value = newCartItems
            _activeLinkedOrderCloudId.value = null
            _activeLinkedOrderShortage.value = false
            _activeDeliveryNoteToInvoiceId.value = noteId
            if (note != null) {
                _posPrefillCustomer.value = note.customerName to note.customerDocument
            }
            onSuccess()
        }
    }

    // --- QUOTES / ESTIMATES (PRESUPUESTOS PARA CLIENTES) ---

    fun consumePosPrefillCustomer() {
        _posPrefillCustomer.value = null
    }

    fun addToQuoteCart(product: Product) {
        val current = _quoteCart.value.toMutableList()
        val existing = current.find { it.product.id == product.id && it.customPrice == null }
        if (existing != null) {
            current[current.indexOf(existing)] = existing.copy(quantity = existing.quantity + 1.0)
        } else {
            current.add(CartItem(product, 1.0))
        }
        _quoteCart.value = current
    }

    fun updateQuoteCartItem(item: CartItem, newQuantity: Double, newPrice: Double? = null) {
        val current = _quoteCart.value.toMutableList()
        val index = current.indexOfFirst { it === item }
        if (index != -1) {
            if (newQuantity <= 0.0) {
                current.removeAt(index)
            } else {
                current[index] = item.copy(quantity = newQuantity, customPrice = newPrice)
            }
            _quoteCart.value = current
        }
    }

    fun removeFromQuoteCart(item: CartItem) {
        val current = _quoteCart.value.toMutableList()
        current.removeIf { it === item }
        _quoteCart.value = current
    }

    fun clearQuoteCart() {
        _quoteCart.value = emptyList()
    }

    fun createQuote(
        customerName: String,
        customerDocument: String,
        customerPhone: String = "",
        validityDays: Int = 7,
        discountUsd: Double = 0.0,
        notesOrConditions: String = "",
        onSuccess: (Quote, List<QuoteItem>) -> Unit,
        onLimitReached: ((String) -> Unit)? = null
    ): Boolean {
        val currentCart = _quoteCart.value
        if (currentCart.isEmpty()) return false
        if (isTrialExpired()) {
            onLimitReached?.invoke("El período de prueba de 15 días terminó. Registra una clave de licencia para seguir facturando.")
            return false
        }
        if (_isDeviceLimitBlocked.value) {
            onLimitReached?.invoke("Este equipo supera el máximo de dispositivos de la licencia. Libera uno desde el panel de licencias o amplía el plan.")
            return false
        }
        if (!canProcessMoreInvoicesToday()) {
            onLimitReached?.invoke(movementLimitMessage())
            return false
        }

        val taxableItems = currentCart.filter { !it.product.isTaxExempt }
        val exemptItems = currentCart.filter { it.product.isTaxExempt }

        val taxableGrossUsd = taxableItems.sumOf { it.effectivePrice * it.quantity }
        val exemptGrossUsd = exemptItems.sumOf { it.effectivePrice * it.quantity }

        val subtotalTaxableBase = taxableGrossUsd / 1.16
        val subtotalExemptBase = exemptGrossUsd
        val subtotalBeforeTax = subtotalTaxableBase + subtotalExemptBase

        val effectiveDiscount = minOf(maxOf(0.0, discountUsd), subtotalBeforeTax)

        val ratioTaxable = if (subtotalBeforeTax > 0.0001) subtotalTaxableBase / subtotalBeforeTax else 1.0
        val ratioExempt = if (subtotalBeforeTax > 0.0001) subtotalExemptBase / subtotalBeforeTax else 0.0

        val discountTaxable = effectiveDiscount * ratioTaxable
        val discountExempt = effectiveDiscount * ratioExempt

        val baseTaxableUsd = maxOf(0.0, subtotalTaxableBase - discountTaxable)
        val baseExemptUsd = maxOf(0.0, subtotalExemptBase - discountExempt)

        val ivaUsd = baseTaxableUsd * 0.16
        val totalUsd = baseTaxableUsd + baseExemptUsd + ivaUsd

        // Presupuesto: si no hay tasa, el equivalente en bolivares queda en cero (no 1 a 1).
        val rate = _bcvRate.value
        val totalBs = totalUsd * rate

        val now = System.currentTimeMillis()
        val safeValidityDays = validityDays.coerceIn(1, 365)
        val validUntil = now + safeValidityDays.toLong() * 24L * 60L * 60L * 1000L

        val currentCashier = _currentUser.value?.username ?: "Cajero"
        val currentRegister = prefs.cashRegisterNumber.ifBlank { "01" }

        viewModelScope.launch {
            val quoteNumber = repository.getNextQuoteNumber()
            val quote = Quote(
                quoteNumber = quoteNumber,
                customerName = customerName.ifBlank { "Consumidor Final" },
                customerDocument = customerDocument.ifBlank { "V-00000000" },
                customerPhone = customerPhone.trim(),
                timestamp = now,
                validityDays = safeValidityDays,
                validUntil = validUntil,
                rateBcv = rate,
                baseTaxableUsd = baseTaxableUsd,
                baseExemptUsd = baseExemptUsd,
                ivaUsd = ivaUsd,
                discountUsd = effectiveDiscount,
                totalUsd = totalUsd,
                totalBs = totalBs,
                notesOrConditions = notesOrConditions.trim(),
                status = "VIGENTE",
                cashierName = currentCashier,
                cashRegisterNumber = currentRegister
            )
            val items = currentCart.map {
                QuoteItem(
                    quoteId = 0,
                    productId = it.product.id,
                    productName = it.product.name,
                    quantity = it.quantity,
                    priceUsd = it.effectivePrice,
                    isTaxExempt = it.product.isTaxExempt
                )
            }
            val catalog = repository.allProducts.firstOrNull().orEmpty()
            val id = repository.createQuote(quote, items)
            val finalQuote = quote.copy(id = id.toInt())
            val finalItems = items.map { it.copy(quoteId = id.toInt()) }
            clearQuoteCart()
            onSuccess(finalQuote, finalItems)
            cloudSyncRepository.enqueueQuote(finalQuote, finalItems, catalog)
            if (!prefs.supabaseOnly) firestoreSyncRepository.syncQuote(finalQuote, finalItems, catalog)
        }
        return true
    }

    fun getItemsForQuote(quoteId: Int) = repository.getItemsForQuote(quoteId)

    fun updateQuoteStatus(quoteId: Int, status: String) {
        viewModelScope.launch {
            repository.updateQuoteStatus(quoteId, status)
            repository.getQuoteById(quoteId)?.let { quote ->
                cloudSyncRepository.enqueueQuoteStatus(quote, status)
                if (!prefs.supabaseOnly) firestoreSyncRepository.syncQuoteStatus(quote, status)
            }
        }
    }

    fun deleteQuote(quoteId: Int) {
        viewModelScope.launch {
            val quote = repository.getQuoteById(quoteId)
            repository.deleteQuote(quoteId)
            if (quote != null) {
                cloudSyncRepository.enqueueQuoteDelete(quote)
                if (!prefs.supabaseOnly) firestoreSyncRepository.syncQuoteDelete(quote)
            }
        }
    }

    fun loadQuoteToBillingCart(quote: Quote, onSuccess: () -> Unit) {
        withCartReplaceGuard("cargar el presupuesto ${quote.quoteNumber}") {
            loadQuoteToBillingCartConfirmed(quote, onSuccess)
        }
    }

    private fun loadQuoteToBillingCartConfirmed(quote: Quote, onSuccess: () -> Unit) {
        viewModelScope.launch {
            val items = repository.getItemsForQuoteDirect(quote.id)
            val products = repository.allProducts.firstOrNull() ?: emptyList()
            val newCartItems = mutableListOf<CartItem>()
            for (item in items) {
                val prod = products.find { it.id == item.productId } ?: Product(
                    id = item.productId,
                    code = "P-${item.productId}",
                    name = item.productName,
                    priceUsd = item.priceUsd,
                    costPriceUsd = 0.0,
                    stock = 999.0,
                    category = "General",
                    isTaxExempt = item.isTaxExempt
                )
                val customPrice = if (kotlin.math.abs(item.priceUsd - prod.priceUsd) > 0.001) item.priceUsd else null
                newCartItems.add(CartItem(prod, item.quantity, customPrice = customPrice))
            }
            _cart.value = newCartItems
            _activeDeliveryNoteToInvoiceId.value = null
            _activeLinkedOrderCloudId.value = null
            _activeLinkedOrderShortage.value = false
            _posPrefillCustomer.value = quote.customerName to quote.customerDocument
            // No se marca FACTURADO aqui: solo cuando la venta se registra de verdad.
            _activeQuoteToInvoiceId.value = quote.id
            onSuccess()
        }
    }

    // --- CONVERSATIONAL ASSISTANT & GEMINI LIVE METHODS ---

    fun consumeAssistantNavigationRequest() {
        _assistantNavigationRequest.value = null
    }

    fun consumeAssistantActionRequest() {
        _assistantActionRequest.value = null
    }

    fun toggleGeminiLive(context: Context) {
        if (_isGeminiLiveActive.value) {
            stopGeminiLive()
        } else {
            startGeminiLive(context.applicationContext)
        }
    }

    fun toggleGeminiLiveMute() {
        val nextMuted = !_isGeminiLiveMuted.value
        _isGeminiLiveMuted.value = nextMuted
        geminiLiveManager?.setMuted(nextMuted)
        if (_geminiLiveStatus.value == GeminiLiveStatus.FALLBACK_CONTINUOUS) {
            if (nextMuted) {
                continuousSttManager?.stopListening()
                _geminiLiveStatusText.value = "Micrófono silenciado (Voz continua en espera)"
            } else {
                _geminiLiveStatusText.value = "Voz continua activa • Habla sin pausas"
            }
        }
    }

    fun startGeminiLive(appContext: Context) {
        lastAppContext = appContext.applicationContext
        refreshAssistantAccessState()
        val grant = _assistantGrant.value

        if (!AssistantGate.canUseLive(grant)) {
            _assistantMessages.value = _assistantMessages.value + AssistantChatMessage(
                sender = AssistantSender.SYSTEM,
                text = "Tu licencia no incluye el asistente en vivo. Puedes usar el dictado por voz."
            )
            return
        }

        when (val liveQuota = assistantUsageTracker.checkLiveQuota(grant)) {
            is AssistantQuotaDecision.Exhausted -> {
                _assistantMessages.value = _assistantMessages.value + AssistantChatMessage(
                    sender = AssistantSender.SYSTEM,
                    text = liveQuota.message
                )
                return
            }
            is AssistantQuotaDecision.RateLimited -> {
                _assistantMessages.value = _assistantMessages.value + AssistantChatMessage(
                    sender = AssistantSender.SYSTEM,
                    text = "Espera ${liveQuota.waitSeconds} segundos antes de volver a iniciar el modo en vivo."
                )
                return
            }
            AssistantQuotaDecision.Allowed -> Unit
        }

        if (!isDeviceOnline()) {
            _assistantMessages.value = _assistantMessages.value + AssistantChatMessage(
                sender = AssistantSender.SYSTEM,
                text = "Sin conexión a internet. Puedes seguir usando el modo local."
            )
            return
        }

        val apiKey = geminiRepository.getEffectiveApiKeyOrNull()
        if (apiKey == null) {
            _assistantMessages.value = _assistantMessages.value + AssistantChatMessage(
                sender = AssistantSender.SYSTEM,
                text = "El asistente en vivo no está configurado en este equipo. Puedes usar el dictado por voz."
            )
            return
        }

        stopGeminiLive()
        _isGeminiLiveActive.value = true
        _isGeminiLiveMuted.value = false
        _liveUserTranscript.value = ""
        _liveModelTranscript.value = ""
        assistantModeController.selectPath(
            path = AssistantPath.LIVE,
            grant = grant,
            usageTracker = assistantUsageTracker,
            isOnline = true,
            isLiveSessionActive = true
        )

        _geminiLiveStatus.value = GeminiLiveStatus.CONNECTING
        _geminiLiveStatusText.value = "Conectando con el asistente en vivo..."

        viewModelScope.launch {
            val products = repository.allProducts.firstOrNull() ?: emptyList()
            val suppliers = repository.allSuppliers.firstOrNull() ?: emptyList()
            val customers = repository.allCustomers.firstOrNull() ?: emptyList()
            val sales = repository.allSales.firstOrNull() ?: emptyList()
            val (todayUsd, todayBs, todayCount) = computeTodaySalesMetrics(sales)

            val effectiveMinMargin = if (_isMinProfitMarginEnabled.value && _minProfitMarginPercent.value > 0.0) {
                _minProfitMarginPercent.value
            } else null

            val systemInstruction = geminiRepository.buildSystemInstruction(
                catalogSummary = ConversationalAssistantEngine.buildCatalogSummary(products),
                suppliersSummary = ConversationalAssistantEngine.buildSuppliersSummary(suppliers),
                customersSummary = ConversationalAssistantEngine.buildCustomersSummary(customers),
                bcvRate = _bcvRate.value,
                todaySalesSummary = "Ventas: $todayCount | Total: $${"%.2f".format(Locale.US, todayUsd)} USD (Bs. ${"%.2f".format(Locale.US, todayBs)})",
                minProfitMarginPercent = effectiveMinMargin,
                pendingActionSummary = ConversationalAssistantEngine.summarizePendingAction(_pendingAssistantAction.value),
                isLiveMode = true
            )

            var createdManager: GeminiLiveManager? = null
            val manager = GeminiLiveManager(
                callbacks = object : GeminiLiveCallbacks {
                    override fun onStatusChanged(status: GeminiLiveStatus, detail: String) {
                        if (geminiLiveManager !== createdManager) return
                        _geminiLiveStatus.value = status
                        if (detail.isNotBlank()) {
                            _geminiLiveStatusText.value = detail
                        }
                        when (status) {
                            GeminiLiveStatus.CONNECTING,
                            GeminiLiveStatus.CONNECTED_LISTENING,
                            GeminiLiveStatus.MODEL_SPEAKING,
                            GeminiLiveStatus.PROCESSING_TOOL,
                            GeminiLiveStatus.FALLBACK_CONTINUOUS -> {
                                _isGeminiLiveActive.value = true
                            }
                            GeminiLiveStatus.DISCONNECTED -> {
                                _isGeminiLiveActive.value = false
                                stopLiveDurationTicker()
                            }
                            GeminiLiveStatus.ERROR -> {
                                _isGeminiLiveActive.value = false
                                stopLiveDurationTicker()
                            }
                        }
                        refreshAssistantAccessState()
                    }

                    override fun onUserTranscript(partialOrFull: String, isTurnComplete: Boolean) {
                        if (geminiLiveManager !== createdManager) return
                        if (isTurnComplete) {
                            _liveUserTranscript.value = ""
                            if (partialOrFull.isNotBlank()) {
                                aiLearningMemory.observeAndLearnFromUserPrompt(partialOrFull, allProducts.value)
                                _assistantMessages.value = _assistantMessages.value + AssistantChatMessage(
                                    sender = AssistantSender.USER,
                                    text = partialOrFull
                                )
                            }
                        } else {
                            _liveUserTranscript.value = partialOrFull
                        }
                    }

                    override fun onModelTranscript(partialOrFull: String, isTurnComplete: Boolean) {
                        if (geminiLiveManager !== createdManager) return
                        if (isTurnComplete) {
                            _liveModelTranscript.value = ""
                            if (partialOrFull.isNotBlank()) {
                                _assistantMessages.value = _assistantMessages.value + AssistantChatMessage(
                                    sender = AssistantSender.ASSISTANT,
                                    text = partialOrFull
                                )
                            }
                        } else {
                            _liveModelTranscript.value = partialOrFull
                        }
                    }

                    override fun onAudioLevelChanged(level: Float) {
                        if (geminiLiveManager !== createdManager) return
                        _liveAudioLevel.value = level
                    }

                    override suspend fun onToolCall(functionName: String, args: Map<String, Any>): Map<String, Any> {
                        return executeLiveToolCall(functionName, args)
                    }

                    override fun onError(message: String) {
                        if (geminiLiveManager === createdManager) {
                            stopGeminiLive()
                            _assistantMessages.value = _assistantMessages.value + AssistantChatMessage(
                                sender = AssistantSender.SYSTEM,
                                text = "No se pudo mantener la sesión en vivo. Puedes usar el modo texto o dictado."
                            )
                        }
                    }
                },
                context = appContext.applicationContext
            )
            createdManager = manager
            geminiLiveManager = manager
            startLiveDurationTicker()
            manager.connect(
                apiKey = apiKey,
                model = geminiRepository.getLiveModel(),
                systemInstruction = systemInstruction,
                toolDeclarations = geminiRepository.getToolDeclarationsJson(),
                allowWebSearch = AssistantGate.canSearchWeb(grant) && isDeviceOnline()
            )
        }
    }

    private fun startLiveDurationTicker() {
        liveDurationJob?.cancel()
        liveDurationJob = viewModelScope.launch {
            while (isActive && _isGeminiLiveActive.value) {
                delay(10_000L)
                if (_isGeminiLiveActive.value) {
                    assistantUsageTracker.addLiveSeconds(10)
                    refreshAssistantAccessState()
                }
            }
        }
    }

    private fun stopLiveDurationTicker() {
        liveDurationJob?.cancel()
        liveDurationJob = null
    }

    fun stopGeminiLive() {
        stopLiveDurationTicker()
        _isGeminiLiveActive.value = false
        _isGeminiLiveMuted.value = false
        _liveUserTranscript.value = ""
        _liveModelTranscript.value = ""
        _liveAudioLevel.value = 0f
        _geminiLiveStatus.value = GeminiLiveStatus.DISCONNECTED
        _geminiLiveStatusText.value = ""
        geminiLiveManager?.disconnect()
        geminiLiveManager = null
        continuousSttManager?.stopListening()
        continuousSttManager = null
        assistantModeController.clearExplicitPath(
            grant = _assistantGrant.value,
            usageTracker = assistantUsageTracker,
            isOnline = isDeviceOnline(),
            isLiveSessionActive = false
        )
    }

    private suspend fun executeLiveToolCall(functionName: String, args: Map<String, Any>): Map<String, Any> {
        refreshAssistantAccessState()
        if (!AssistantGate.canUseLive(_assistantGrant.value)) {
            return mapOf("status" to "denied", "message" to "Tu licencia no incluye el asistente en vivo.")
        }
        val products = repository.allProducts.firstOrNull() ?: emptyList()
        val suppliers = repository.allSuppliers.firstOrNull() ?: emptyList()
        val customers = repository.allCustomers.firstOrNull() ?: emptyList()
        val quotes = repository.allQuotes.firstOrNull() ?: emptyList()
        val sales = repository.allSales.firstOrNull() ?: emptyList()
        val saleItems = repository.allSaleItems.firstOrNull() ?: emptyList()
        val expenses = repository.allExpenses.firstOrNull() ?: emptyList()
        val casheaSettlements = repository.allCasheaSettlements.firstOrNull() ?: emptyList()
        val (todayUsd, todayBs, todayCount) = computeTodaySalesMetrics(sales)

        val readOnlyResult = assistantEngine.executeReadOnlyLookup(
            name = functionName,
            args = args,
            products = products,
            customers = customers,
            quotes = quotes,
            sales = sales,
            bcvRate = _bcvRate.value,
            todaySalesTotalUsd = todayUsd,
            todaySalesTotalBs = todayBs,
            todaySalesCount = todayCount,
            saleItems = saleItems,
            expenses = expenses,
            casheaSettlements = casheaSettlements
        )
        if (readOnlyResult != null) {
            return readOnlyResult
        }

        val effectiveMinMargin = if (_isMinProfitMarginEnabled.value && _minProfitMarginPercent.value > 0.0) {
            _minProfitMarginPercent.value
        } else null

        val result = assistantEngine.handleGeminiFunctionCall(
            name = functionName,
            args = args,
            currentPendingAction = _pendingAssistantAction.value,
            products = products,
            suppliers = suppliers,
            customers = customers,
            quotes = quotes,
            sales = sales,
            bcvRate = _bcvRate.value,
            todaySalesTotalUsd = todayUsd,
            todaySalesTotalBs = todayBs,
            todaySalesCount = todayCount,
            minProfitMarginPercent = effectiveMinMargin,
            saleItems = saleItems,
            expenses = expenses,
            casheaSettlements = casheaSettlements
        )

        return when (result) {
            is ProcessResult.ProposeAction -> {
                _pendingAssistantAction.value = result.action
                val resolvedPrevious = _assistantMessages.value.map {
                    if (it.pendingAction != null && !it.isConfirmedOrResolved) it.copy(isConfirmedOrResolved = true) else it
                }
                _assistantMessages.value = resolvedPrevious + AssistantChatMessage(
                    sender = AssistantSender.ASSISTANT,
                    text = result.proposalText,
                    pendingAction = result.action
                )
                mapOf(
                    "status" to "proposed",
                    "summary" to (ConversationalAssistantEngine.summarizePendingAction(result.action) ?: result.proposalText),
                    "instruction" to "Se mostró el borrador en pantalla. Resúmelo en 1 o 2 frases cortas."
                )
            }
            is ProcessResult.ConfirmAction -> {
                val msg = executePendingActionAndAwait(result.action)
                mapOf("status" to "confirmed", "message" to msg)
            }
            is ProcessResult.CancelAction -> {
                cancelPendingAction()
                mapOf("status" to "cancelled", "message" to result.cancellationText)
            }
            is ProcessResult.Navigate -> {
                _assistantNavigationRequest.value = result.route
                _assistantMessages.value = _assistantMessages.value + AssistantChatMessage(
                    sender = AssistantSender.ASSISTANT,
                    text = result.text
                )
                mapOf("status" to "navigated", "route" to result.route)
            }
            is ProcessResult.EjecutarAccion -> {
                val orden = com.example.ui.navigation.EjecutorAcciones.ejecutar(result.id, result.args)
                if (orden != null) _assistantActionRequest.value = orden
                _assistantMessages.value = _assistantMessages.value + AssistantChatMessage(
                    sender = AssistantSender.ASSISTANT,
                    text = if (orden != null) result.text else "Eso no lo puedo ejecutar desde acá. Te digo dónde está: ${result.text}"
                )
                mapOf("status" to if (orden != null) "executed" else "not_executable", "action" to result.id)
            }
            is ProcessResult.DirectReply -> {
                mapOf("status" to "ok", "message" to result.text)
            }
        }
    }

    private fun computeTodaySalesMetrics(sales: List<Sale>): Triple<Double, Double, Int> {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val startOfDay = cal.timeInMillis
        val todaySales = sales.filter { it.timestamp >= startOfDay }
        return Triple(todaySales.sumOf { it.totalUsd }, todaySales.sumOf { it.totalBs }, todaySales.size)
    }

    fun sendAssistantMessage(rawText: String, fromDictation: Boolean = false) {
        val userPrompt = rawText.trim()
        if (userPrompt.isBlank()) return

        refreshAssistantAccessState()
        val grant = _assistantGrant.value
        val modeState = assistantModeState.value
        if (!AssistantGate.canOpen(grant)) {
            return
        }

        // Strict path separation: forward text to Live WebSocket ONLY when activePath == LIVE
        val liveWsActive = !fromDictation &&
            modeState.activePath == AssistantPath.LIVE &&
            _isGeminiLiveActive.value &&
            _geminiLiveStatus.value in setOf(
                GeminiLiveStatus.CONNECTED_LISTENING,
                GeminiLiveStatus.MODEL_SPEAKING,
                GeminiLiveStatus.PROCESSING_TOOL
            )

        val userMsg = AssistantChatMessage(
            sender = AssistantSender.USER,
            text = userPrompt
        )
        _assistantMessages.value = _assistantMessages.value + userMsg

        if (liveWsActive) {
            aiLearningMemory.observeAndLearnFromUserPrompt(userPrompt, allProducts.value)
            val preFilterForLive = aiLearningMemory.buildLocalPreFilter(
                rawPrompt = userPrompt,
                products = allProducts.value,
                customers = allCustomers.value,
                suppliers = allSuppliers.value,
                storeName = _storeName.value,
                storeRif = _storeRif.value,
                storePhone = _storePhone.value,
                storeAddress = _storeAddress.value,
                minProfitMarginPercent = if (_isMinProfitMarginEnabled.value && _minProfitMarginPercent.value > 0.0) _minProfitMarginPercent.value else null
            )
            if (geminiLiveManager?.sendTextTurn(preFilterForLive.enrichedPromptLine) == true) {
                return
            }
        }

        // Hard BLOCK policy when daily quota exhausted
        if (modeState.blockInputWhenExhausted && AssistantGate.canUseCloudText(grant)) {
            _assistantMessages.value = _assistantMessages.value + AssistantChatMessage(
                sender = AssistantSender.SYSTEM,
                text = "Se agotó la cuota de IA de tu licencia. Se renueva mañana."
            )
            return
        }

        // Serialize text turns: keep at most 1 queued turn (never 2 concurrent requests)
        if (assistantSendJob?.isActive == true) {
            queuedAssistantTurn = userPrompt to fromDictation
            return
        }

        dispatchAssistantMessageJob(userPrompt, fromDictation)
    }

    private fun dispatchAssistantMessageJob(userPrompt: String, fromDictation: Boolean) {
        _isAssistantThinking.value = true
        assistantSendJob = viewModelScope.launch {
            try {
                val products = repository.allProducts.firstOrNull() ?: emptyList()
                val suppliers = repository.allSuppliers.firstOrNull() ?: emptyList()
                val customers = repository.allCustomers.firstOrNull() ?: emptyList()
                val quotes = repository.allQuotes.firstOrNull() ?: emptyList()
                val sales = repository.allSales.firstOrNull() ?: emptyList()
                val saleItems = repository.allSaleItems.firstOrNull() ?: emptyList()
                val expenses = repository.allExpenses.firstOrNull() ?: emptyList()
                val casheaSettlements = repository.allCasheaSettlements.firstOrNull() ?: emptyList()

                val (totalUsd, totalBs, salesCount) = computeTodaySalesMetrics(sales)
                val currentPending = _pendingAssistantAction.value
                val effectiveMinMargin = if (_isMinProfitMarginEnabled.value && _minProfitMarginPercent.value > 0.0) {
                    _minProfitMarginPercent.value
                } else null

                val historyPairs = _assistantMessages.value
                    .dropLast(1)
                    .filter { it.sender == AssistantSender.USER || it.sender == AssistantSender.ASSISTANT }
                    .takeLast(4)
                    .map { (if (it.sender == AssistantSender.USER) "USER" else "MODEL") to it.text.take(240) }

                val grant = _assistantGrant.value
                val modeState = assistantModeState.value
                val online = isDeviceOnline()
                val wantsLocalOnly = !fromDictation && modeState.activePath == AssistantPath.LOCAL
                val allowCloud = !wantsLocalOnly && online &&
                    AssistantGate.canUseCloudText(grant) &&
                    !assistantUsageTracker.isExhaustedForText(grant)
                val allowWebSearch = allowCloud && AssistantGate.canSearchWeb(grant)

                // If exhausted with LOCAL fallback, show once-per-day notice
                if (!wantsLocalOnly && AssistantGate.canUseCloudText(grant) && assistantUsageTracker.isExhaustedForText(grant)) {
                    val decision = assistantUsageTracker.checkTextTurnQuota(grant)
                    if (decision is AssistantQuotaDecision.Exhausted && decision.shouldShowNotice) {
                        _assistantMessages.value = _assistantMessages.value + AssistantChatMessage(
                            sender = AssistantSender.SYSTEM,
                            text = decision.message
                        )
                    }
                }

                val result = assistantEngine.processMessage(
                    rawText = userPrompt,
                    currentPendingAction = currentPending,
                    products = products,
                    suppliers = suppliers,
                    sales = sales,
                    bcvRate = _bcvRate.value,
                    todaySalesTotalUsd = totalUsd,
                    todaySalesTotalBs = totalBs,
                    todaySalesCount = salesCount,
                    minProfitMarginPercent = effectiveMinMargin,
                    customers = customers,
                    quotes = quotes,
                    conversationHistory = historyPairs,
                    saleItems = saleItems,
                    expenses = expenses,
                    casheaSettlements = casheaSettlements,
                    storeName = _storeName.value,
                    storeRif = _storeRif.value,
                    storePhone = _storePhone.value,
                    storeAddress = _storeAddress.value,
                    allowCloud = allowCloud,
                    allowWebSearch = allowWebSearch,
                    beforeCloudCall = {
                        when (val q = assistantUsageTracker.checkTextTurnQuota(grant)) {
                            AssistantQuotaDecision.Allowed -> {
                                assistantUsageTracker.recordTextTurn()
                                refreshAssistantAccessState()
                                null
                            }
                            is AssistantQuotaDecision.RateLimited ->
                                "Vas muy rápido. Espera ${q.waitSeconds} segundos para tu próxima consulta."
                            is AssistantQuotaDecision.Exhausted -> {
                                refreshAssistantAccessState()
                                q.message
                            }
                        }
                    }
                )

                _isAssistantThinking.value = false

                when (result) {
                    is ProcessResult.DirectReply -> {
                        _assistantMessages.value = _assistantMessages.value + AssistantChatMessage(
                            sender = AssistantSender.ASSISTANT,
                            text = result.text
                        )
                    }
                    is ProcessResult.ProposeAction -> {
                        _pendingAssistantAction.value = result.action
                        val resolvedPrevious = _assistantMessages.value.map {
                            if (it.pendingAction != null && !it.isConfirmedOrResolved) it.copy(isConfirmedOrResolved = true) else it
                        }
                        _assistantMessages.value = resolvedPrevious + AssistantChatMessage(
                            sender = AssistantSender.ASSISTANT,
                            text = result.proposalText,
                            pendingAction = result.action
                        )
                    }
                    is ProcessResult.ConfirmAction -> {
                        executePendingAction(result.action)
                    }
                    is ProcessResult.CancelAction -> {
                        cancelPendingAction()
                    }
                    is ProcessResult.Navigate -> {
                        _assistantNavigationRequest.value = result.route
                        _assistantMessages.value = _assistantMessages.value + AssistantChatMessage(
                            sender = AssistantSender.ASSISTANT,
                            text = result.text
                        )
                    }
                    is ProcessResult.EjecutarAccion -> {
                        val orden = com.example.ui.navigation.EjecutorAcciones.ejecutar(result.id, result.args)
                        if (orden != null) _assistantActionRequest.value = orden
                        _assistantMessages.value = _assistantMessages.value + AssistantChatMessage(
                            sender = AssistantSender.ASSISTANT,
                            text = if (orden != null) result.text else "Eso no lo puedo ejecutar desde acá. Te digo dónde está: ${result.text}"
                        )
                    }
                }
            } catch (_: Exception) {
                _isAssistantThinking.value = false
                _assistantMessages.value = _assistantMessages.value + AssistantChatMessage(
                    sender = AssistantSender.ASSISTANT,
                    text = "No pude procesar tu solicitud en este momento. Intenta nuevamente."
                )
            } finally {
                val nextTurn = queuedAssistantTurn
                queuedAssistantTurn = null
                if (nextTurn != null) {
                    dispatchAssistantMessageJob(nextTurn.first, nextTurn.second)
                }
            }
        }
    }

    fun confirmPendingAction() {
        if (!AssistantGate.canOpen(_assistantGrant.value)) {
            _pendingAssistantAction.value = null
            return
        }
        val action = _pendingAssistantAction.value ?: return
        executePendingAction(action)
    }

    fun cancelPendingAction() {
        _pendingAssistantAction.value = null
        val resolved = _assistantMessages.value.map {
            if (it.pendingAction != null && !it.isConfirmedOrResolved) it.copy(isConfirmedOrResolved = true) else it
        }
        val cancelMsg = AssistantChatMessage(
            sender = AssistantSender.ASSISTANT,
            text = "❌ Operación cancelada. No se aplicaron modificaciones en la base de datos."
        )
        _assistantMessages.value = resolved + cancelMsg
        geminiLiveManager?.sendContextUpdate("El usuario canceló la acción pendiente.")
    }

    fun selectDisambiguatedProduct(item: DisambiguationItem) {
        val currentPending = _pendingAssistantAction.value
        if (currentPending is PendingAssistantAction.SelectDisambiguation) {
            sendAssistantMessage(item.title)
        }
    }

    fun updatePendingCreateProductAction(
        messageId: String,
        updatedAction: PendingAssistantAction.CreateProductAction
    ) {
        val previousPending = _pendingAssistantAction.value as? PendingAssistantAction.CreateProductAction
        if (previousPending != null && !previousPending.name.equals(updatedAction.name, ignoreCase = true)) {
            aiLearningMemory.recordProductCorrection(
                oldName = previousPending.name,
                newName = updatedAction.name,
                category = updatedAction.category,
                priceUsd = updatedAction.priceUsd
            )
        }
        _pendingAssistantAction.value = updatedAction
        val formattedText = ConversationalAssistantEngine.formatCreateProductProposal(
            action = updatedAction,
            bcvRate = _bcvRate.value,
            viaGemini = false
        )
        _assistantMessages.value = _assistantMessages.value.map { msg ->
            if (msg.id == messageId) {
                msg.copy(
                    text = formattedText,
                    pendingAction = updatedAction
                )
            } else {
                msg
            }
        }
        ConversationalAssistantEngine.summarizePendingAction(updatedAction)?.let {
            geminiLiveManager?.sendContextUpdate(it)
        }
    }

    fun updatePendingCreateQuoteAction(
        messageId: String,
        updatedAction: PendingAssistantAction.CreateQuoteAction
    ) {
        val recalculated = ConversationalAssistantEngine.buildCreateQuoteAction(
            customerName = updatedAction.customerName,
            customerDocument = updatedAction.customerDocument,
            customerPhone = updatedAction.customerPhone,
            items = updatedAction.items,
            validityDays = updatedAction.validityDays,
            discountUsd = updatedAction.discountUsd,
            notesOrConditions = updatedAction.notesOrConditions,
            bcvRate = _bcvRate.value
        )
        _pendingAssistantAction.value = recalculated
        val formattedText = ConversationalAssistantEngine.formatCreateQuoteProposal(
            action = recalculated,
            bcvRate = _bcvRate.value,
            viaGemini = false
        )
        _assistantMessages.value = _assistantMessages.value.map { msg ->
            if (msg.id == messageId) {
                msg.copy(
                    text = formattedText,
                    pendingAction = recalculated
                )
            } else {
                msg
            }
        }
        ConversationalAssistantEngine.summarizePendingAction(recalculated)?.let {
            geminiLiveManager?.sendContextUpdate(it)
        }
    }

    private fun executePendingAction(action: PendingAssistantAction) {
        viewModelScope.launch {
            executePendingActionAndAwait(action)
        }
    }

    private suspend fun executePendingActionAndAwait(action: PendingAssistantAction): String {
        when (action) {
            is PendingAssistantAction.CreateProductAction -> {
                if (action.priceUsd <= 0.0) {
                    val warn = "⚠️ Falta definir el **Precio de Venta** (mayor a $0.00). Pulsa **'Modificar / Agregar Info'** para ingresar el precio de venta o el porcentaje de ganancia."
                    _assistantMessages.value = _assistantMessages.value + AssistantChatMessage(
                        sender = AssistantSender.ASSISTANT,
                        text = warn
                    )
                    return warn
                }
                _pendingAssistantAction.value = null
                val finalCode = action.code.trim().ifBlank { "P-${System.currentTimeMillis() % 100000}" }
                val success = addProduct(
                    code = finalCode,
                    name = action.name,
                    category = action.category.ifBlank { "General" },
                    priceUsd = action.priceUsd,
                    stock = if (action.isRecipe) 0.0 else action.stock,
                    costPriceUsd = if (action.isRecipe) 0.0 else action.costPriceUsd,
                    isRecipe = action.isRecipe,
                    isTaxExempt = action.isTaxExempt,
                    wholesalePriceUsd = action.wholesalePriceUsd
                )

                val replyText = if (success) {
                    val typeText = if (action.isRecipe) "Receta/Servicio" else "Producto (${action.stock} existencias)"
                    val wholesaleText = if (action.wholesalePriceUsd > 0.0) "\n• Precio al Mayor: **$${"%.2f".format(Locale.US, action.wholesalePriceUsd)}**" else ""
                    val profitText = if (!action.isRecipe && action.profitPercentage > 0.0) " (+${"%.1f".format(Locale.US, action.profitPercentage)}%)" else ""
                    "✅ **¡Producto Creado con Éxito!**\n" +
                        "• Código: **$finalCode**\n" +
                        "• Nombre: **${action.name}**\n" +
                        "• Tipo: $typeText\n" +
                        "• Precio de Venta: **$${"%.2f".format(Locale.US, action.priceUsd)}**$profitText$wholesaleText\n" +
                        "• Costo: $${"%.2f".format(Locale.US, action.costPriceUsd)}\n" +
                        "Ya se encuentra disponible en el catálogo del POS."
                } else {
                    "⚠️ No se pudo registrar el producto debido a los límites de inventario de la versión."
                }

                val resolved = _assistantMessages.value.map {
                    if (it.pendingAction != null && !it.isConfirmedOrResolved) it.copy(isConfirmedOrResolved = true) else it
                }
                _assistantMessages.value = resolved + AssistantChatMessage(
                    sender = AssistantSender.ASSISTANT,
                    text = replyText,
                    isConfirmedOrResolved = true
                )
                return replyText
            }
            is PendingAssistantAction.CreateQuoteAction -> {
                if (isTrialExpired() || !canProcessMoreInvoicesToday()) {
                    val deny = if (isTrialExpired()) {
                        "⛔ El período de prueba de 15 días terminó. Registra una clave de licencia para crear presupuestos."
                    } else {
                        "⛔ ${movementLimitMessage()}"
                    }
                    val resolvedDeny = _assistantMessages.value.map {
                        if (it.pendingAction != null && !it.isConfirmedOrResolved) it.copy(isConfirmedOrResolved = true) else it
                    }
                    _assistantMessages.value = resolvedDeny + AssistantChatMessage(
                        sender = AssistantSender.ASSISTANT,
                        text = deny,
                        isConfirmedOrResolved = true
                    )
                    return deny
                }
                if (action.items.isEmpty()) {
                    val warn = "⚠️ El presupuesto no tiene productos."
                    _assistantMessages.value = _assistantMessages.value + AssistantChatMessage(
                        sender = AssistantSender.ASSISTANT,
                        text = warn
                    )
                    return warn
                }
                _pendingAssistantAction.value = null
                val totals = ConversationalAssistantEngine.calculateQuoteTotals(action.items, action.discountUsd, _bcvRate.value)
                val now = System.currentTimeMillis()
                val safeValidityDays = action.validityDays.coerceIn(1, 365)
                val validUntil = now + safeValidityDays.toLong() * 24L * 60L * 60L * 1000L
                // Presupuesto del asistente: sin tasa, el equivalente en bolivares queda en cero.
                val rate = _bcvRate.value
                val quoteNumber = repository.getNextQuoteNumber()

                val quote = Quote(
                    quoteNumber = quoteNumber,
                    customerName = action.customerName.ifBlank { "Consumidor Final" },
                    customerDocument = action.customerDocument.ifBlank { "V-00000000" },
                    customerPhone = action.customerPhone.trim(),
                    timestamp = now,
                    validityDays = safeValidityDays,
                    validUntil = validUntil,
                    rateBcv = rate,
                    baseTaxableUsd = totals.baseTaxableUsd,
                    baseExemptUsd = totals.baseExemptUsd,
                    ivaUsd = totals.ivaUsd,
                    discountUsd = totals.discountUsd,
                    totalUsd = totals.totalUsd,
                    totalBs = totals.totalBs,
                    notesOrConditions = action.notesOrConditions.trim(),
                    status = "VIGENTE",
                    cashierName = _currentUser.value?.username ?: "Asistente",
                    cashRegisterNumber = prefs.cashRegisterNumber.ifBlank { "01" }
                )
                val quoteItems = action.items.map {
                    QuoteItem(
                        quoteId = 0,
                        productId = it.productId,
                        productName = it.productName,
                        quantity = it.quantity,
                        priceUsd = it.priceUsd,
                        isTaxExempt = it.isTaxExempt
                    )
                }
                val catalog = repository.allProducts.firstOrNull().orEmpty()
                val newQuoteId = repository.createQuote(quote, quoteItems).toInt()
                val savedQuote = quote.copy(id = newQuoteId)
                val savedQuoteItems = quoteItems.map { it.copy(quoteId = newQuoteId) }
                cloudSyncRepository.enqueueQuote(savedQuote, savedQuoteItems, catalog)
                if (!prefs.supabaseOnly) firestoreSyncRepository.syncQuote(savedQuote, savedQuoteItems, catalog)
                val replyText = "✅ **¡Presupuesto $quoteNumber Generado!**\n" +
                    "• Cliente: **${quote.customerName}**\n" +
                    "• Artículos: **${quoteItems.size}** • Validez: **$safeValidityDays días**\n" +
                    "• Total: **$${"%.2f".format(Locale.US, quote.totalUsd)} USD** (Bs. ${"%.2f".format(Locale.US, quote.totalBs)})\n\n" +
                    "Toca el botón inferior para ver el ticket o enviarlo directamente por WhatsApp."

                val resolved = _assistantMessages.value.map {
                    if (it.pendingAction != null && !it.isConfirmedOrResolved) it.copy(isConfirmedOrResolved = true) else it
                }
                _assistantMessages.value = resolved + AssistantChatMessage(
                    sender = AssistantSender.ASSISTANT,
                    text = replyText,
                    isConfirmedOrResolved = true,
                    createdQuoteId = newQuoteId
                )
                return replyText
            }
            is PendingAssistantAction.AddStockAction -> {
                _pendingAssistantAction.value = null
                val products = repository.allProducts.firstOrNull() ?: emptyList()
                val target = products.find { it.id == action.productId }
                val resolved = _assistantMessages.value.map {
                    if (it.pendingAction != null && !it.isConfirmedOrResolved) it.copy(isConfirmedOrResolved = true) else it
                }
                val replyText = if (target != null) {
                    val updatedStock = target.stock + action.quantityToAdd
                    val updatedCost = action.newCostPriceUsd ?: target.costPriceUsd
                    val updatedProduct = target.copy(stock = updatedStock, costPriceUsd = updatedCost)
                    repository.updateProduct(updatedProduct)
                    cloudSyncRepository.enqueueProductUpdateWithoutStock(updatedProduct, products, action.quantityToAdd)
                    if (!prefs.supabaseOnly) {
                        firestoreSyncRepository.syncProductDeltaOrUpsert(
                            product = updatedProduct,
                            stockDelta = action.quantityToAdd,
                            isNewProduct = false,
                            oldProductBeforeEdit = target
                        )
                    }
                    "✅ **¡Existencias Actualizadas con Éxito!**\n" +
                        "• Producto: **${target.name}**\n" +
                        "• Existencias previas: ${target.stock} uds\n" +
                        "• Unidades añadidas: **+${action.quantityToAdd} uds**\n" +
                        "• Nuevo Stock Total: **$updatedStock uds**"
                } else {
                    "⚠️ No se encontró el producto en inventario para actualizar."
                }
                _assistantMessages.value = resolved + AssistantChatMessage(
                    sender = AssistantSender.ASSISTANT,
                    text = replyText,
                    isConfirmedOrResolved = true
                )
                return replyText
            }
            is PendingAssistantAction.CreatePurchaseInvoiceAction -> {
                _pendingAssistantAction.value = null
                addPurchaseInvoice(
                    supplierId = action.supplierId,
                    invoiceNumber = action.invoiceNumber,
                    totalAmount = action.totalAmount,
                    description = action.description
                )
                val replyText = "✅ **¡Factura de Proveedor Registrada con Éxito!**\n" +
                    "• Proveedor: **${action.supplierName}**\n" +
                    "• Factura N°: **${action.invoiceNumber}**\n" +
                    "• Monto Total: **$${"%.2f".format(Locale.US, action.totalAmount)} USD**\n" +
                    "El comprobante ha sido almacenado en el módulo de compras."

                val resolved = _assistantMessages.value.map {
                    if (it.pendingAction != null && !it.isConfirmedOrResolved) it.copy(isConfirmedOrResolved = true) else it
                }
                _assistantMessages.value = resolved + AssistantChatMessage(
                    sender = AssistantSender.ASSISTANT,
                    text = replyText,
                    isConfirmedOrResolved = true
                )
                return replyText
            }
            is PendingAssistantAction.CreateCustomerAction -> {
                _pendingAssistantAction.value = null
                addCustomer(
                    name = action.name,
                    documentId = action.documentId,
                    address = action.address,
                    phone = action.phone
                )
                val replyText = "✅ **¡Cliente Registrado con Éxito!**\n• Nombre: **${action.name}**\n• Cédula/RIF: **${action.documentId}**\nYa está disponible para facturación y presupuestos."
                _assistantMessages.value = _assistantMessages.value.map {
                    if (it.pendingAction != null && !it.isConfirmedOrResolved) it.copy(isConfirmedOrResolved = true) else it
                } + AssistantChatMessage(
                    sender = AssistantSender.ASSISTANT,
                    text = replyText,
                    isConfirmedOrResolved = true
                )
                return replyText
            }
            is PendingAssistantAction.RegisterExpenseAction -> {
                _pendingAssistantAction.value = null
                addExpense(
                    category = action.category.ifBlank { "Operativo" },
                    invoiceNumber = "AST-${System.currentTimeMillis() % 10000}",
                    amountUsd = action.amountUsd,
                    paymentMethod = "Efectivo USD",
                    description = action.description
                )
                val replyText = "✅ **¡Gasto Registrado con Éxito!**\n" +
                    "• Concepto: **${action.description}**\n" +
                    "• Categoría: **${action.category}**\n" +
                    "• Monto: **$${"%.2f".format(Locale.US, action.amountUsd)} USD**"
                val resolved = _assistantMessages.value.map {
                    if (it.pendingAction != null && !it.isConfirmedOrResolved) it.copy(isConfirmedOrResolved = true) else it
                }
                _assistantMessages.value = resolved + AssistantChatMessage(
                    sender = AssistantSender.ASSISTANT,
                    text = replyText,
                    isConfirmedOrResolved = true
                )
                return replyText
            }
            is PendingAssistantAction.UpdateBcvRateAction -> {
                _pendingAssistantAction.value = null
                val role = _currentUser.value?.role?.uppercase().orEmpty()
                if (role != "ADMIN" && role != "ADMINISTRADOR" && !isMasterAccount()) {
                    val deny = "⛔ Solo un administrador puede cambiar la tasa del BCV. Pídeselo a un administrador."
                    val resolvedDeny = _assistantMessages.value.map {
                        if (it.pendingAction != null && !it.isConfirmedOrResolved) it.copy(isConfirmedOrResolved = true) else it
                    }
                    _assistantMessages.value = resolvedDeny + AssistantChatMessage(
                        sender = AssistantSender.ASSISTANT,
                        text = deny,
                        isConfirmedOrResolved = true
                    )
                    return deny
                }
                setBcvRate(action.newRateBs)
                val replyText = "✅ **¡Tasa Oficial BCV Actualizada!**\n• Nueva tasa vigente: **Bs. ${"%.2f".format(Locale.US, action.newRateBs)} / USD**"
                val resolved = _assistantMessages.value.map {
                    if (it.pendingAction != null && !it.isConfirmedOrResolved) it.copy(isConfirmedOrResolved = true) else it
                }
                _assistantMessages.value = resolved + AssistantChatMessage(
                    sender = AssistantSender.ASSISTANT,
                    text = replyText,
                    isConfirmedOrResolved = true
                )
                return replyText
            }
            is PendingAssistantAction.DeleteProductAction -> {
                _pendingAssistantAction.value = null
                val products = repository.allProducts.firstOrNull() ?: emptyList()
                val target = products.find { it.id == action.productId }
                val resolved = _assistantMessages.value.map {
                    if (it.pendingAction != null && !it.isConfirmedOrResolved) it.copy(isConfirmedOrResolved = true) else it
                }
                val replyText = if (_isRequirePinToRemoveProduct.value) {
                    "🔒 Para borrar productos hace falta el PIN: elimínalo desde Inventario, donde se pide."
                } else if (target != null) {
                    deleteProduct(target)
                    "✅ **Producto Eliminado:** **${action.productName}** ha sido removido del catálogo."
                } else {
                    "⚠️ No se encontró el producto para eliminar."
                }
                _assistantMessages.value = resolved + AssistantChatMessage(
                    sender = AssistantSender.ASSISTANT,
                    text = replyText,
                    isConfirmedOrResolved = true
                )
                return replyText
            }
            is PendingAssistantAction.UpdateProductPriceAction -> {
                _pendingAssistantAction.value = null
                val products = repository.allProducts.firstOrNull() ?: emptyList()
                val target = products.find { it.id == action.productId }
                val resolved = _assistantMessages.value.map {
                    if (it.pendingAction != null && !it.isConfirmedOrResolved) it.copy(isConfirmedOrResolved = true) else it
                }
                val replyText = if (target != null) {
                    val updatedWholesale = action.newWholesaleUsd ?: target.wholesalePriceUsd
                    updateProduct(
                        target.copy(
                            priceUsd = action.newPriceUsd,
                            wholesalePriceUsd = updatedWholesale
                        )
                    )
                    "✅ **¡Precio Actualizado con Éxito!**\n" +
                        "• Producto: **${target.name}**\n" +
                        "• Nuevo Precio: **$${"%.2f".format(Locale.US, action.newPriceUsd)} USD** (Bs. ${"%.2f".format(Locale.US, action.newPriceUsd * _bcvRate.value)})"
                } else {
                    "⚠️ No se encontró el producto para actualizar el precio."
                }
                _assistantMessages.value = resolved + AssistantChatMessage(
                    sender = AssistantSender.ASSISTANT,
                    text = replyText,
                    isConfirmedOrResolved = true
                )
                return replyText
            }
            is PendingAssistantAction.SelectDisambiguation -> {
                _pendingAssistantAction.value = null
                return "Selección cerrada."
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopGeminiLive()
    }

    fun clearAssistantChat() {
        assistantEngine.resetContext()
        _assistantMessages.value = listOf(
            AssistantChatMessage(
                sender = AssistantSender.ASSISTANT,
                text = "Conversación reiniciada. ¿En qué puedo ayudarte hoy?"
            )
        )
        _pendingAssistantAction.value = null
    }

    fun notifyAssistantCsvImportCompleted(summary: String) {
        _assistantMessages.value = _assistantMessages.value + AssistantChatMessage(
            sender = AssistantSender.ASSISTANT,
            text = "📁 **Carga de Inventario CSV Finalizada:**\n$summary\nLos productos se encuentran actualizados en el inventario y sincronizados con la nube."
        )
    }

    suspend fun scanPurchaseInvoiceImage(context: Context, imageUri: Uri): Result<ParsedInvoiceOcrResult> {
        if (!puedeEscanearFacturas()) {
            return Result.failure(
                IllegalStateException("El escáner de facturas no está habilitado en tu licencia.")
            )
        }
        val products = repository.allProducts.firstOrNull().orEmpty()
        val suppliers = repository.allSuppliers.firstOrNull().orEmpty()
        return PurchaseInvoiceOcrScanner.scanAndExtractInvoice(
            context = context,
            imageUri = imageUri,
            accessToken = cloudSyncRepository.accessTokenActual(),
            existingProducts = products,
            existingSuppliers = suppliers
        )
    }

    /**
     * Relee el texto OCR con IA. Si la IA no devuelve renglones, no se cae al lector local:
     * devuelve el resultado marcado como fallo de lectura para que la pantalla pida teclear.
     */
    suspend fun reparsePurchaseInvoiceText(rawText: String): ParsedInvoiceOcrResult {
        val products = repository.allProducts.firstOrNull().orEmpty()
        val suppliers = repository.allSuppliers.firstOrNull().orEmpty()
        if (geminiRepository.hasValidApiKey() && rawText.isNotBlank()) {
            val aiResponse = geminiRepository.preProcessAndExtractPurchaseInvoiceFromText(
                ocrRawText = rawText,
                suppliersSummary = ConversationalAssistantEngine.buildSuppliersSummary(suppliers),
                catalogSummary = ConversationalAssistantEngine.buildCatalogSummary(products)
            ).getOrNull()
            if (aiResponse != null) {
                val parsedAi = PurchaseInvoiceOcrParser.parseFromGeminiJson(
                    jsonText = aiResponse.jsonText,
                    rawOcrText = rawText,
                    existingProducts = products,
                    existingSuppliers = suppliers
                )
                if (parsedAi != null && parsedAi.items.isNotEmpty()) {
                    return parsedAi
                }
            }
        }
        return ParsedInvoiceOcrResult(
            supplierName = "",
            invoiceNumber = "",
            totalAmountUsd = 0.0,
            items = emptyList(),
            rawText = rawText,
            readStatus = InvoiceReadStatus.AI_FAILED,
            readMessage = if (rawText.isBlank()) {
                "No hay texto OCR para releer."
            } else {
                "La IA no pudo leer renglones en este texto. Revisa el texto y agrega los renglones a mano, o usa «Leer como texto»."
            }
        )
    }

    /** Lectura local por expresiones regulares, solo cuando el usuario la pide a mano. */
    suspend fun reparsePurchaseInvoiceTextLocally(rawText: String): Result<ParsedInvoiceOcrResult> {
        val products = repository.allProducts.firstOrNull().orEmpty()
        val suppliers = repository.allSuppliers.firstOrNull().orEmpty()
        return PurchaseInvoiceOcrScanner.extractInvoiceLocally(
            rawOcrText = rawText,
            existingProducts = products,
            existingSuppliers = suppliers
        )
    }

    fun importScannedPurchaseInvoice(
        supplierName: String,
        supplierRif: String = "",
        invoiceNumber: String,
        totalAmountUsd: Double,
        items: List<ExtractedInvoiceItem>,
        subtotalUsd: Double = 0.0,
        taxAmountUsd: Double = 0.0,
        ivaPercent: Double = 0.0,
        applyIvaToProductCost: Boolean = false,
        currencyLabel: String = "USD",
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            try {
                val cleanSupplierName = supplierName.trim()
                val cleanInvoiceNumber = invoiceNumber.trim().ifBlank {
                    "FAC-${System.currentTimeMillis() % 100000}"
                }
                val validItems = items.filter { it.name.isNotBlank() && it.quantity > 0.0 }
                if (validItems.isEmpty()) {
                    onResult(false, "Agrega al menos un producto válido para procesar la factura.")
                    return@launch
                }

                // 1. Resolver o crear proveedor para asociar la factura de compra
                val existingSuppliers = repository.allSuppliers.firstOrNull().orEmpty()
                val matchedSupplier = if (cleanSupplierName.isNotBlank()) {
                    val normTarget = PurchaseInvoiceOcrParser.normalizeText(cleanSupplierName)
                    existingSuppliers.firstOrNull {
                        PurchaseInvoiceOcrParser.normalizeText(it.name) == normTarget
                    } ?: existingSuppliers.firstOrNull {
                        val sNorm = PurchaseInvoiceOcrParser.normalizeText(it.name)
                        sNorm.length >= 4 && (normTarget.contains(sNorm) || sNorm.contains(normTarget))
                    }
                } else null

                val resolvedSupplierPair: Pair<Int, Supplier?> = when {
                    matchedSupplier != null -> matchedSupplier.id to matchedSupplier
                    cleanSupplierName.isNotBlank() -> {
                        val newSup = Supplier(
                            name = cleanSupplierName,
                            // El RIF que se guarda es el del emisor de la factura, no el del cliente.
                            documentId = supplierRif.trim(),
                            phone = "",
                            address = ""
                        )
                        val supId = repository.insertSupplierAndGetId(newSup).toInt()
                        val savedSup = newSup.copy(id = supId)
                        cloudSyncRepository.enqueueSupplier(savedSup)
                        supId to savedSup
                    }
                    else -> 0 to null
                }
                val resolvedSupplierId = resolvedSupplierPair.first
                val resolvedSupplierObj = resolvedSupplierPair.second

                // 2. Actualizar productos existentes (sumar stock + modificar costo SOLO si el nuevo es MAYOR) o crear nuevos
                val currentProducts = repository.allProducts.firstOrNull().orEmpty().toMutableList()
                val firestoreBatch = mutableListOf<com.example.data.repository.AiBatchProductUpdate>()
                var existingUpdatedCount = 0
                var costRaisedCount = 0
                var costKeptCount = 0
                var newCreatedCount = 0
                var skippedLicenseCount = 0
                val maxAllowed = getMaxProductsAllowed()

                val minMarginEnabled = _isMinProfitMarginEnabled.value
                val minMarginPct = _minProfitMarginPercent.value
                val hasIva = taxAmountUsd > 0.0 || ivaPercent > 0.0

                for (item in validItems) {
                    val existing = PurchaseInvoiceOcrParser.findBestMatchingProduct(item.name, currentProducts)
                        ?: item.matchedProductId?.let { id -> currentProducts.firstOrNull { it.id == id } }

                    val incomingUnitCostUsd = item.effectiveUnitCostUsd(
                        applyIva = hasIva,
                        ivaPercent = ivaPercent,
                        includeIvaInCost = applyIvaToProductCost
                    )

                    if (existing != null) {
                        val newStock = existing.stock + item.quantity
                        val newCost = PurchaseInvoiceOcrParser.computeUpdatedCost(
                            existingCostUsd = existing.costPriceUsd,
                            incomingUnitCostUsd = incomingUnitCostUsd,
                            isExisting = true
                        )
                        if (newCost > existing.costPriceUsd + 0.0001) {
                            costRaisedCount++
                        } else if (incomingUnitCostUsd > 0.0) {
                            costKeptCount++
                        }
                        val updatedSalePrice = if (item.salePriceUsd > 0.0) {
                            item.salePriceUsd
                        } else {
                            existing.priceUsd
                        }

                        val updatedProduct = existing.copy(
                            stock = if (existing.isRecipe || existing.isCombo) existing.stock else newStock,
                            costPriceUsd = if (existing.isRecipe || existing.isCombo) existing.costPriceUsd else newCost,
                            priceUsd = updatedSalePrice,
                            invoiceNumber = cleanInvoiceNumber
                        )
                        repository.updateProduct(updatedProduct)
                        val delta = if (existing.isRecipe || existing.isCombo) 0.0 else item.quantity
                        cloudSyncRepository.enqueueProductUpdateWithoutStock(updatedProduct, currentProducts, delta)
                        firestoreBatch.add(
                            com.example.data.repository.AiBatchProductUpdate(
                                product = updatedProduct,
                                stockDelta = if (existing.isRecipe || existing.isCombo) null else item.quantity,
                                isNewProduct = false,
                                oldProductBeforeEdit = existing,
                                raiseCostOnly = true
                            )
                        )

                        val idx = currentProducts.indexOfFirst { it.id == existing.id }
                        if (idx >= 0) currentProducts[idx] = updatedProduct
                        existingUpdatedCount++
                    } else {
                        if (currentProducts.size >= maxAllowed) {
                            skippedLicenseCount++
                            continue
                        }

                        val resolvedSalePrice = when {
                            item.salePriceUsd > 0.0 -> item.salePriceUsd
                            minMarginEnabled && minMarginPct > 0.0 && incomingUnitCostUsd > 0.0 -> {
                                ((incomingUnitCostUsd * (1.0 + minMarginPct / 100.0)) * 100.0).toInt() / 100.0
                            }
                            else -> 0.0
                        }

                        val generatedCode = "FAC-${(System.currentTimeMillis() % 1000000)}-${newCreatedCount + 1}"
                        val newProduct = Product(
                            code = generatedCode,
                            name = item.name.trim(),
                            category = "General",
                            priceUsd = resolvedSalePrice,
                            stock = item.quantity,
                            costPriceUsd = incomingUnitCostUsd.coerceAtLeast(0.0),
                            invoiceNumber = cleanInvoiceNumber,
                            isTaxExempt = item.isTaxExempt
                        )
                        val newId = repository.insertProductAndGetId(newProduct).toInt()
                        val savedNew = newProduct.copy(id = newId)
                        cloudSyncRepository.enqueueProductCreate(savedNew, currentProducts)
                        firestoreBatch.add(
                            com.example.data.repository.AiBatchProductUpdate(
                                product = savedNew,
                                stockDelta = item.quantity,
                                isNewProduct = true,
                                raiseCostOnly = false
                            )
                        )
                        currentProducts.add(savedNew)
                        newCreatedCount++
                    }
                }

                // 3. Registrar la factura de compra en el módulo de Facturas de Proveedores
                val computedSubtotal = if (subtotalUsd > 0.0) subtotalUsd else validItems.sumOf { it.lineTotalUsd }
                val computedTax = maxOf(0.0, taxAmountUsd)
                val computedTotal = if (totalAmountUsd > 0.0) {
                    totalAmountUsd
                } else {
                    computedSubtotal + computedTax
                }
                val descriptionDetail = buildString {
                    append("Escaneo OCR [$currencyLabel] (${validItems.size} ítem(s)): ")
                    append(validItems.take(5).joinToString(", ") { "${it.name} x${it.quantity}" })
                    if (validItems.size > 5) append("...")
                }

                val purchaseInvoice = PurchaseInvoice(
                    supplierId = resolvedSupplierId,
                    invoiceNumber = cleanInvoiceNumber,
                    timestamp = System.currentTimeMillis(),
                    totalAmount = computedTotal,
                    description = descriptionDetail,
                    subtotalUsd = computedSubtotal,
                    taxAmountUsd = computedTax
                )
                val invId = repository.insertPurchaseInvoiceAndGetId(purchaseInvoice).toInt()
                val savedInv = purchaseInvoice.copy(id = invId)
                cloudSyncRepository.enqueuePurchaseInvoice(savedInv, resolvedSupplierObj)
                if (!prefs.supabaseOnly) {
                    firestoreSyncRepository.syncAiBatchInventoryUpdates(
                        items = firestoreBatch,
                        supplier = resolvedSupplierObj,
                        purchaseInvoice = savedInv
                    )
                }

                val summaryMsg = buildString {
                    appendLine("🧾 **Factura Escaneada y Cargada al Inventario**")
                    appendLine("• Proveedor: **${cleanSupplierName.ifBlank { "Sin especificar" }}**")
                    appendLine("• N° Factura: **$cleanInvoiceNumber** ($currencyLabel)")
                    if (computedTax > 0.0) {
                        appendLine("• Base: **$${"%.2f".format(Locale.US, computedSubtotal)}** + IVA (${"%.1f".format(Locale.US, ivaPercent)}%): **$${"%.2f".format(Locale.US, computedTax)} USD**")
                    }
                    appendLine("• Total Factura: **$${"%.2f".format(Locale.US, computedTotal)} USD**")
                    if (existingUpdatedCount > 0) {
                        appendLine("• Existentes sumados al stock: **$existingUpdatedCount** (costo subido: $costRaisedCount, costo mantenido por ser ≤ actual: $costKeptCount)")
                    }
                    if (newCreatedCount > 0) {
                        appendLine("• Productos nuevos creados: **$newCreatedCount**")
                    }
                    if (skippedLicenseCount > 0) {
                        appendLine("• Omitidos por límite de licencia: **$skippedLicenseCount**")
                    }
                }.trim()

                _assistantMessages.value = _assistantMessages.value + AssistantChatMessage(
                    sender = AssistantSender.ASSISTANT,
                    text = summaryMsg,
                    isConfirmedOrResolved = true
                )
                onResult(true, summaryMsg)
            } catch (e: Exception) {
                onResult(false, e.localizedMessage ?: "Error al guardar la factura escaneada.")
            }
        }
    }

    // --- GEMINI API KEY & MODEL SETTINGS ---

    fun setGeminiLearningAiEnabled(enabled: Boolean) {
        prefs.isGeminiLearningAiEnabled = enabled
        _isGeminiLearningAiEnabled.value = enabled
    }

    fun deleteAiLearnedRules(ruleIds: Set<String>) {
        aiLearningMemory.deleteRulesByIds(ruleIds)
    }

    fun clearAiLearningMemory() {
        aiLearningMemory.clearAllMemory()
    }

    private val _divisasDiscountPct = MutableStateFlow(prefs.divisasDiscountPct)
    val divisasDiscountPct = _divisasDiscountPct.asStateFlow()

    fun setDivisasDiscountPct(pct: Double) {
        val clean = pct.coerceIn(0.0, 100.0)
        prefs.divisasDiscountPct = clean
        _divisasDiscountPct.value = clean
    }

    fun setGeminiCustomApiKey(key: String) {
        val cleanKey = key.trim()
        prefs.geminiCustomApiKey = cleanKey
        _geminiCustomApiKey.value = cleanKey
    }

    fun setGeminiSelectedModel(model: String) {
        val cleanModel = model.trim().ifBlank { "gemini-3.5-flash-lite" }
        prefs.geminiSelectedModel = cleanModel
        _geminiSelectedModel.value = cleanModel
    }

    fun testGeminiConnection(key: String, model: String, onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val res = geminiRepository.testGeminiConnection(key, model)
            res.fold(
                onSuccess = { onResult(true, it) },
                onFailure = { onResult(false, it.localizedMessage ?: "Error de conexión") }
            )
        }
    }

    // --- ENCRYPTED JSON BACKUP & RESTORE (ADMIN SECURITY) ---

    fun exportEncryptedBackup(
        context: Context,
        uri: Uri,
        customPassphrase: String? = null,
        onResult: (Boolean, String) -> Unit
    ) {
        // Respaldar la informacion no se bloquea nunca: es la copia de seguridad del cliente.
        viewModelScope.launch {
            val db = AppDatabase.getDatabase(context)
            val manager = SecureEncryptedBackupManager(context, db)
            val result = manager.exportEncryptedDataToUri(
                uri = uri,
                storeName = _storeName.value,
                storeRif = _storeRif.value,
                customPassphrase = customPassphrase
            )
            result.fold(
                onSuccess = { msg -> onResult(true, msg) },
                onFailure = { err -> onResult(false, err.localizedMessage ?: "Error al exportar copia encriptada.") }
            )
        }
    }

    fun backupPassphraseIsSet(): Boolean = prefs.backupPassphrase.isNotBlank()

    fun currentBackupPassphrase(): String? = prefs.backupPassphrase.takeIf { it.isNotBlank() }

    fun saveBackupPassphrase(value: String, onResult: (Boolean, String) -> Unit) {
        val clean = value.trim()
        if (clean.length < 8) {
            onResult(false, "La contraseña de respaldo debe tener al menos 8 caracteres.")
            return
        }
        prefs.backupPassphrase = clean
        onResult(
            true,
            "Contraseña de respaldo guardada en este teléfono. Guárdala aparte: sin ella el respaldo no se puede abrir."
        )
    }

    fun importEncryptedBackup(
        context: Context,
        uri: Uri,
        appendMode: Boolean = true,
        customPassphrase: String? = null,
        onResult: (ImportBackupResult) -> Unit
    ) {
        viewModelScope.launch {
            val db = AppDatabase.getDatabase(context)
            val manager = SecureEncryptedBackupManager(context, db)
            val result = manager.importAndProcessEncryptedUri(
                uri = uri,
                appendMode = appendMode,
                customPassphrase = customPassphrase
            )
            if (result.success) {
                refreshCompanyAndLicenseStateFromPrefs()
                cloudSyncRepository.runInitialMigrationIfNeeded()
                if (!prefs.supabaseOnly) firestoreSyncRepository.scheduleEncryptedBackupSync()
            }
            onResult(result)
        }
    }

    fun backupEncryptedJsonToFirebaseNow(onResult: (Boolean, String) -> Unit) {
        if (prefs.supabaseOnly) {
            onResult(false, "Modo Solo Supabase activo. Usa el respaldo cifrado de Supabase.")
            return
        }
        viewModelScope.launch {
            val res = firestoreSyncRepository.uploadEncryptedJsonBackup(skipIfLocalEmptyAndRemoteExists = false)
            res.fold(
                onSuccess = { msg -> onResult(true, msg) },
                onFailure = { err -> onResult(false, err.localizedMessage ?: "Error al respaldar en Firebase.") }
            )
        }
    }

    fun restoreGoogleFirebaseBackupAndSync(
        appendMode: Boolean = false,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            if (prefs.supabaseOnly) {
                val fsBackup = firestoreSyncRepository.fetchLatestEncryptedBackup()
                if (fsBackup == null || fsBackup.encryptedPayload.isBlank()) {
                    onResult(false, "No se encontró un respaldo previo en Firebase para esta cuenta.")
                    return@launch
                }
                val migRes = cloudSyncRepository.restoreFirestoreBackupPackageAndMigrate(fsBackup)
                refreshCompanyAndLicenseStateFromPrefs()
                migRes.fold(
                    onSuccess = { m ->
                        onResult(true, "Respaldo restaurado y migrado a Supabase (${m.productsCount} prod., ${m.salesCount} ventas).")
                    },
                    onFailure = { err ->
                        onResult(false, err.localizedMessage ?: "Respaldo restaurado localmente; pendiente de subir a Supabase.")
                    }
                )
            } else {
                val res = firestoreSyncRepository.restoreEncryptedJsonBackupAndSync(appendMode = appendMode)
                res.fold(
                    onSuccess = { importRes ->
                        refreshCompanyAndLicenseStateFromPrefs()
                        cloudSyncRepository.runInitialMigrationIfNeeded()
                        onResult(true, importRes.message)
                    },
                    onFailure = { err ->
                        onResult(false, err.localizedMessage ?: "No se pudo recuperar el respaldo de Google.")
                    }
                )
            }
        }
    }

    /**
     * Restaura el ultimo respaldo cifrado guardado en Supabase.
     *
     * Es el camino que faltaba: hasta ahora Supabase solo sabia subir respaldos y la unica
     * restauracion leia de Firestore. Suma, no borra.
     */
    fun restoreSupabaseBackup(onResult: (Boolean, String) -> Unit) {
        viewModelScope.launch {
            val res = cloudSyncRepository.restoreLatestSupabaseBackup()
            refreshCompanyAndLicenseStateFromPrefs()
            res.fold(
                onSuccess = { m ->
                    onResult(
                        true,
                        "Respaldo restaurado desde Supabase (${m.productsCount} productos, " +
                            "${m.salesCount} ventas, ${m.customersCount} clientes)."
                    )
                },
                onFailure = { err ->
                    onResult(false, err.localizedMessage ?: "No se pudo restaurar el respaldo de Supabase.")
                }
            )
        }
    }

    fun smartOrganizeInventory(onResult: (Boolean, String) -> Unit) {
        smartOrganizeInventory(null, onResult)
    }

    fun smartOrganizeInventory(
        onProgress: ((String) -> Unit)?,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            if (!AssistantGate.canUseCloudText(_assistantGrant.value)) {
                onResult(false, "Tu licencia no incluye IA. Organización IA no está disponible.")
                return@launch
            }
            val productsList = repository.allProducts.firstOrNull().orEmpty()
            if (productsList.isEmpty()) {
                onResult(false, "El inventario está vacío.")
                return@launch
            }

            // Chunking into batches of 25 products avoids network timeouts and massive prompt/token overhead
            val batchSize = 25
            val batches = productsList.chunked(batchSize)
            val totalBatches = batches.size

            var updatedCategoriesCount = 0
            var generatedCodesCount = 0
            val firestoreBatch = mutableListOf<com.example.data.repository.AiBatchProductUpdate>()
            var hadError = false
            var lastErrorMessage = ""

            for ((index, batch) in batches.withIndex()) {
                val batchNumber = index + 1
                if (totalBatches > 1) {
                    onProgress?.invoke("Organizando IA ($batchNumber/$totalBatches)...")
                } else {
                    onProgress?.invoke("Organizando IA...")
                }

                val jsonArray = org.json.JSONArray()
                batch.forEach { p ->
                    val obj = org.json.JSONObject().apply {
                        put("id", p.id)
                        put("name", p.name)
                        put("category", p.category)
                        put("code", p.code)
                    }
                    jsonArray.put(obj)
                }

                val result = geminiRepository.smartOrganizeInventoryProducts(jsonArray.toString())
                result.fold(
                    onSuccess = { rawResponse ->
                        try {
                            val cleaned = rawResponse
                                .replace("```json", "", ignoreCase = true)
                                .replace("```", "", ignoreCase = true)
                                .trim()

                            val parsedArray = org.json.JSONArray(cleaned)
                            for (i in 0 until parsedArray.length()) {
                                val item = parsedArray.getJSONObject(i)
                                val id = item.optInt("id", -1)
                                val newCategory = item.optString("category", "").trim()
                                val newCode = item.optString("code", "").trim()

                                val existing = batch.find { it.id == id } ?: productsList.find { it.id == id }
                                if (existing != null) {
                                    var changed = false
                                    var catToSave = existing.category
                                    var codeToSave = existing.code

                                    if (newCategory.isNotBlank() && newCategory != existing.category) {
                                        catToSave = newCategory
                                        updatedCategoriesCount++
                                        changed = true
                                    }
                                    if ((existing.code.isBlank() || existing.code == "S/N" || existing.code == "0") && newCode.isNotBlank()) {
                                        codeToSave = newCode
                                        generatedCodesCount++
                                        changed = true
                                    } else if (existing.code.isBlank() && newCode.isBlank()) {
                                        codeToSave = "PRD-${String.format(Locale.US, "%03d", existing.id)}"
                                        generatedCodesCount++
                                        changed = true
                                    }

                                    if (changed) {
                                        val updatedProduct = existing.copy(category = catToSave, code = codeToSave)
                                        repository.updateProduct(updatedProduct)
                                        cloudSyncRepository.enqueueProductUpdateWithoutStock(updatedProduct, productsList, 0.0)
                                        firestoreBatch.add(
                                            com.example.data.repository.AiBatchProductUpdate(
                                                product = updatedProduct,
                                                stockDelta = null,
                                                isNewProduct = false,
                                                oldProductBeforeEdit = existing
                                            )
                                        )
                                    }
                                }
                            }
                        } catch (e: Exception) {
                            hadError = true
                            lastErrorMessage = e.localizedMessage ?: "Error procesando lote"
                        }
                    },
                    onFailure = { err ->
                        hadError = true
                        lastErrorMessage = err.localizedMessage ?: "Tiempo de espera o error de conexión"
                    }
                )

                // Brief pause between batches if multiple to be gentle on connection / quota
                if (totalBatches > 1 && batchNumber < totalBatches) {
                    kotlinx.coroutines.delay(200)
                }
            }

            if (firestoreBatch.isNotEmpty() && !prefs.supabaseOnly) {
                firestoreSyncRepository.syncAiBatchInventoryUpdates(firestoreBatch)
            }

            if (updatedCategoriesCount > 0 || generatedCodesCount > 0) {
                val warning = if (hadError) " (nota: algunos lotes tuvieron aviso: $lastErrorMessage)" else ""
                onResult(
                    true,
                    "¡Organización inteligente exitosa! Se actualizaron $updatedCategoriesCount categorías y se generaron $generatedCodesCount códigos automáticamente.$warning"
                )
            } else if (hadError) {
                onResult(false, "Error de IA al organizar inventario: $lastErrorMessage")
            } else {
                onResult(true, "¡Inventario verificado! Todas las categorías y códigos ya están organizados correctamente.")
            }
        }
    }
}

/** Que metodos de pago se ofrecen en el cobro. Apagado = no aparece y no se cobra por ahi. */
data class MetodosPagoHabilitados(
    val divisas: Boolean = true,
    val punto: Boolean = true,
    val biopago: Boolean = true,
    val efectivoBs: Boolean = true,
    val divisasElectronicas: Boolean = true,
    val pagoMovil: Boolean = true,
    val cashea: Boolean = true,
    val credito: Boolean = true
) {
    companion object {
        const val DIVISAS = "DIVISAS"
        const val PUNTO = "PUNTO"
        const val BIOPAGO = "BIOPAGO"
        const val EFECTIVO_BS = "EFECTIVO_BS"
        const val DIVISAS_ELECTRONICAS = "DIVISAS_ELECTRONICAS"
        const val PAGO_MOVIL = "PAGO_MOVIL"
        const val CASHEA = "CASHEA"
        const val CREDITO = "CREDITO"
    }
}

data class CartItem(
    val product: Product,
    val quantity: Double,
    val customPrice: Double? = null,
    // Garantia ofrecida en este renglon. Valor 0 = sin garantia.
    val garantiaValor: Int = 0,
    val garantiaUnidad: String = ""
) {
    val effectivePrice: Double get() = customPrice ?: product.priceUsd

    val tieneGarantia: Boolean get() = garantiaValor > 0

    /** "Garantía: 3 meses, hasta 29/03/2027". Nulo si el renglon no lleva garantia. */
    fun textoGarantia(desde: Long = System.currentTimeMillis()): String? = Garantia.textoImpreso(
        garantiaValor,
        garantiaUnidad,
        Garantia.vencimientoDesde(desde, garantiaValor, garantiaUnidad)
    )
}

data class SystemNotification(
    val id: String,
    val title: String,
    val message: String,
    val type: NotificationType,
    val timestamp: Long = System.currentTimeMillis()
)

enum class NotificationType {
    /** Pedidos esperando cobro o entrega. Van primero: son la prioridad del negocio. */
    ORDER,
    LOW_STOCK,
    LICENSE_EXPIRY,
    SYSTEM_ALERT
}

/** Modos de busqueda de productos, configurables por cuenta en Ajustes. */
const val SEARCH_MODE_LIVE = "LIVE"      // busca mientras escribe, con una pausa corta (por defecto)
const val SEARCH_MODE_SUBMIT = "SUBMIT"  // busca al terminar de escribir: lupa o enter
const val SEARCH_MODE_BUTTON = "BUTTON"  // solo con la lupa
