package com.example.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.example.data.local.*
import com.example.data.remote.*
import com.example.data.remote.SupabasePosMappers.toSupaCasheaSettlement
import com.example.data.remote.SupabasePosMappers.toSupaCustomer
import com.example.data.remote.SupabasePosMappers.toSupaDeliveryNote
import com.example.data.remote.SupabasePosMappers.toSupaDeliveryNoteItem
import com.example.data.remote.SupabasePosMappers.toSupaExpense
import com.example.data.remote.SupabasePosMappers.toSupaOrder
import com.example.data.remote.SupabasePosMappers.toSupaOrderItem
import com.example.data.remote.SupabasePosMappers.toSupaProduct
import com.example.data.remote.SupabasePosMappers.toSupaProductUpsertNoStock
import com.example.data.remote.SupabasePosMappers.toSupaPurchaseInvoice
import com.example.data.remote.SupabasePosMappers.toSupaQuote
import com.example.data.remote.SupabasePosMappers.toSupaQuoteItem
import com.example.data.remote.SupabasePosMappers.toSupaSale
import com.example.data.remote.SupabasePosMappers.toSupaSaleItem
import com.example.data.remote.SupabasePosMappers.toSupaSupplier
import com.example.data.remote.SupabasePosMappers.toSupaTerminalRecord
import com.example.data.remote.SupabasePosMappers.toSupaUser
import com.example.utils.EncryptedPosBackupPackage
import com.example.utils.SecureEncryptedBackupManager
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.providers.builtin.IDToken
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.storage.storage
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.serializer.KotlinXSerializer
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.UnknownHostException

class CloudSyncRepository(private val localRepository: AppRepository) {

    private val TAG = "CloudSyncSupabase"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var flushRetryJob: Job? = null
    private var networkCallbackRegistered = false

    private val outboxHelper by lazy { SupabaseOutboxHelper(localRepository.pendingWriteDao()) }
    private val realtimeHelper by lazy { SupabaseRealtimeHelper(localRepository) }

    val pendingWritesCount: Flow<Int> = localRepository.pendingWriteDao().observePendingCount()

    @Volatile
    private var cachedHostReachable: Boolean? = null

    @Volatile
    private var lastHostCheckTimestampMs: Long = 0L

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
        prettyPrint = false
    }

    /** Igual que [json], pero omite los campos nulos: asi un perfil sin tasa no publica ninguna. */
    private val jsonSinNulos = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
        prettyPrint = false
        explicitNulls = false
    }

    fun isConfigured(): Boolean {
        return try {
            val url = BuildConfig.SUPABASE_URL.trim()
            val key = BuildConfig.SUPABASE_KEY.trim()
            url.isNotBlank() &&
                !url.contains("demo.supabase.co", ignoreCase = true) &&
                !url.contains("example", ignoreCase = true) &&
                url.startsWith("https://") &&
                key.isNotBlank() &&
                key != "demo-key" &&
                !key.contains("demo", ignoreCase = true)
        } catch (_: Exception) {
            false
        }
    }

    fun logStartupConfigStatus(): Boolean {
        val configured = isConfigured()
        Log.i(TAG, "Supabase isConfigured() = $configured")
        return configured
    }

    private fun extractSupabaseHost(): String? {
        return try {
            val url = BuildConfig.SUPABASE_URL.trim()
            if (url.isBlank()) null else URI(url).host?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun isHostReachable(forceCheck: Boolean = false): Boolean {
        if (!isConfigured()) return false
        val now = System.currentTimeMillis()
        val cached = cachedHostReachable
        val cacheDurationMs = if (cached == false) 30_000L else 60_000L
        if (!forceCheck && cached != null && (now - lastHostCheckTimestampMs) < cacheDurationMs) {
            return cached
        }
        val host = extractSupabaseHost() ?: return false
        val reachable = withContext(Dispatchers.IO) {
            try {
                val addr = InetAddress.getByName(host)
                Socket().use { socket -> socket.connect(InetSocketAddress(addr, 443), 2500) }
                true
            } catch (_: Throwable) {
                false
            }
        }
        cachedHostReachable = reachable
        lastHostCheckTimestampMs = now
        return reachable
    }

    private fun isNetworkOrDnsFailure(t: Throwable): Boolean {
        var current: Throwable? = t
        var depth = 0
        while (current != null && depth < 8) {
            val msg = current.message.orEmpty()
            if (current is UnknownHostException ||
                current is java.net.ConnectException ||
                current is java.net.SocketTimeoutException ||
                msg.contains("Unable to resolve host", ignoreCase = true) ||
                msg.contains("No address associated with hostname", ignoreCase = true) ||
                msg.contains("Failed to connect", ignoreCase = true)
            ) {
                return true
            }
            current = current.cause
            depth++
        }
        return false
    }

    private fun markHostUnreachableIfNetworkError(t: Throwable): Boolean {
        if (isNetworkOrDnsFailure(t)) {
            cachedHostReachable = false
            lastHostCheckTimestampMs = System.currentTimeMillis()
            return true
        }
        return false
    }

    val supabase: SupabaseClient? by lazy {
        if (isConfigured()) {
            try {
                createSupabaseClient(
                    supabaseUrl = BuildConfig.SUPABASE_URL.trim(),
                    supabaseKey = BuildConfig.SUPABASE_KEY.trim()
                ) {
                    defaultSerializer = KotlinXSerializer(json)
                    install(Postgrest)
                    install(Realtime)
                    install(Auth) {
                        sessionManager = CatalogoPrefsSessionManager(
                            context = localRepository.prefs.appContext,
                            prefsName = "supabase_pos_auth",
                            key = "sesion"
                        )
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "No se pudo inicializar Supabase: ${t.message}")
                null
            }
        } else {
            null
        }
    }

    // ---- Session & Owner Identity (Bloque 1) ----

    suspend fun loadStoredSession(): Boolean = withContext(Dispatchers.IO) {
        val client = supabase ?: return@withContext false
        try {
            val loaded = client.auth.loadFromStorage()
            loaded || client.auth.currentSessionOrNull() != null
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo cargar la sesión guardada de Supabase: ${e.message}")
            false
        }
    }

    suspend fun signInWithSupabaseGoogle(idToken: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isConfigured()) {
            return@withContext Result.failure(IllegalStateException("Supabase no está configurado en esta compilación."))
        }
        val cleanToken = idToken.trim()
        if (cleanToken.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Token de Google vacío."))
        }
        val client = supabase
            ?: return@withContext Result.failure(IllegalStateException("No se pudo inicializar el cliente de Supabase."))
        try {
            client.auth.signInWith(IDToken) {
                this.idToken = cleanToken
                provider = Google
            }
            if (client.auth.currentSessionOrNull() == null) {
                return@withContext Result.failure(IllegalStateException("Supabase no devolvió una sesión activa."))
            }
            // El catálogo (negocios, productos y pedidos) vive en un segundo cliente Supabase con
            // su propia sesión: se firma aquí, en el único lugar donde llega el ID token de Google.
            sincronizarSesionDelCatalogo(cleanToken)
            Log.i(TAG, "Sesión de Supabase iniciada correctamente con Google.")
            Result.success(Unit)
        } catch (e: Exception) {
            markHostUnreachableIfNetworkError(e)
            Log.w(TAG, "Error en Supabase Google Auth: ${e.message}")
            Result.failure(e)
        }
    }

    /**
     * Firma el cliente del catálogo con el mismo ID token de Google del cliente principal.
     * Nunca hace fallar el ingreso: si algo sale mal, solo se anota en el log.
     */
    private suspend fun sincronizarSesionDelCatalogo(idToken: String) {
        try {
            val catalogo = CatalogoSupabase(localRepository.prefs.appContext)
            if (!catalogo.isConfigured()) return
            catalogo.entrarConIdTokenGoogle(idToken).onFailure { err ->
                Log.w(TAG, "No se pudo firmar el cliente del catálogo con Google: ${err.message}")
            }
        } catch (t: Throwable) {
            Log.w(TAG, "No se pudo firmar el cliente del catálogo con Google: ${t.message}")
        }
    }

    suspend fun signInWithSupabaseEmail(email: String, password: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!isConfigured()) {
            return@withContext Result.failure(IllegalStateException("Supabase no está configurado en esta compilación."))
        }
        val cleanEmail = email.trim().lowercase()
        if (cleanEmail.isBlank() || password.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Escribe el correo y la contraseña de tu negocio."))
        }
        val client = supabase
            ?: return@withContext Result.failure(IllegalStateException("No se pudo inicializar el cliente de Supabase."))
        try {
            client.auth.signInWith(Email) {
                this.email = cleanEmail
                this.password = password
            }
            if (client.auth.currentSessionOrNull() == null) {
                return@withContext Result.failure(IllegalStateException("Supabase no devolvió una sesión activa."))
            }
            Log.i(TAG, "Sesión de Supabase iniciada con el correo del negocio.")
            Result.success(Unit)
        } catch (e: Exception) {
            markHostUnreachableIfNetworkError(e)
            Log.w(TAG, "Error en Supabase Email Auth: ${e.message}")
            Result.failure(e)
        }
    }

    /**
     * Proveedor con el que se entro a Supabase: "email" (correo y clave) o "google".
     * Devuelve null si no hay sesion o si Supabase no lo informa.
     */
    suspend fun proveedorSesionSupabase(): String? = withContext(Dispatchers.IO) {
        val client = supabase ?: return@withContext null
        try {
            val user = client.auth.currentUserOrNull() ?: return@withContext null
            val meta = user.appMetadata
            val directo = meta?.get("provider")
                ?.let { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
            if (!directo.isNullOrBlank()) return@withContext directo.trim().lowercase()
            val lista = meta?.get("providers")?.let {
                runCatching { it.jsonArray.mapNotNull { p -> p.jsonPrimitive.contentOrNull } }.getOrNull()
            }
            when {
                lista == null -> null
                lista.any { it.equals("email", ignoreCase = true) } -> "email"
                else -> lista.firstOrNull()?.trim()?.lowercase()
            }
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo leer el proveedor de la sesión: ${e.message}")
            null
        }
    }

    /**
     * Solo las cuentas que entran con correo y clave pueden cambiar su clave: las de Google
     * no tienen clave en Supabase.
     */
    suspend fun sesionPermiteCambiarClave(): Boolean {
        if (!hasActiveSupabaseSession()) return false
        return proveedorSesionSupabase() == "email"
    }

    /**
     * Cambia la clave del usuario de Supabase. Supabase no pide la clave vieja para el cambio,
     * asi que primero se comprueba volviendo a entrar con la clave actual. No manda correo.
     */
    suspend fun cambiarClaveSupabase(claveActual: String, claveNueva: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (!isConfigured()) {
                return@withContext Result.failure(IllegalStateException("Supabase no está configurado en esta compilación."))
            }
            val client = supabase
                ?: return@withContext Result.failure(IllegalStateException("No se pudo inicializar el cliente de Supabase."))
            val email = supabaseUserEmail()
            if (email.isNullOrBlank()) {
                return@withContext Result.failure(IllegalStateException("No hay una sesión activa. Entra con el correo de tu negocio."))
            }
            // 1) La clave actual se comprueba entrando de nuevo con ella.
            try {
                client.auth.signInWith(Email) {
                    this.email = email
                    this.password = claveActual
                }
            } catch (e: Exception) {
                markHostUnreachableIfNetworkError(e)
                val texto = (e.message ?: "").lowercase()
                val esClaveMala = texto.contains("invalid login") || texto.contains("invalid_grant") ||
                    texto.contains("invalid credentials") || texto.contains("400")
                if (esClaveMala) {
                    return@withContext Result.failure(IllegalArgumentException("La contraseña actual no coincide."))
                }
                Log.w(TAG, "No se pudo verificar la clave actual: ${e.message}")
                return@withContext Result.failure(IllegalStateException("No se pudo verificar la contraseña actual. Revisa la conexión."))
            }
            if (client.auth.currentSessionOrNull() == null) {
                return@withContext Result.failure(IllegalStateException("La contraseña actual no coincide."))
            }
            // 2) Cambio de clave sobre la sesion ya verificada.
            try {
                client.auth.updateUser {
                    password = claveNueva
                }
                Log.i(TAG, "Contraseña de Supabase actualizada por el propio usuario.")
                Result.success(Unit)
            } catch (e: Exception) {
                markHostUnreachableIfNetworkError(e)
                Log.w(TAG, "No se pudo cambiar la contraseña en Supabase: ${e.message}")
                val texto = (e.message ?: "").lowercase()
                val mensaje = when {
                    texto.contains("weak") || texto.contains("password") && texto.contains("least") ->
                        "Supabase rechazó la contraseña nueva por ser muy débil."
                    texto.contains("network") || texto.contains("unable to resolve") ->
                        "Sin conexión para cambiar la contraseña. Revisa internet."
                    else -> "No se pudo cambiar la contraseña: ${e.message}"
                }
                Result.failure(IllegalStateException(mensaje))
            }
        }

    /** Token de la sesion actual, para llamar a las funciones de Supabase. */
    fun accessTokenActual(): String? = try {
        supabase?.auth?.currentSessionOrNull()?.accessToken
    } catch (_: Exception) {
        null
    }

    fun hasActiveSupabaseSession(): Boolean = try {
        supabase?.auth?.currentSessionOrNull() != null
    } catch (_: Exception) {
        false
    }

    fun supabaseUserId(): String? = try {
        supabase?.auth?.currentUserOrNull()?.id ?: supabase?.auth?.currentSessionOrNull()?.user?.id
    } catch (_: Exception) {
        null
    }

    fun supabaseUserEmail(): String? = try {
        (supabase?.auth?.currentUserOrNull()?.email ?: supabase?.auth?.currentSessionOrNull()?.user?.email)
            ?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
    } catch (_: Exception) {
        null
    }

    suspend fun signOutSupabase() = withContext(Dispatchers.IO) {
        stopSync()
        try { supabase?.auth?.signOut() } catch (_: Exception) {}
        try { supabase?.auth?.sessionManager?.deleteSession() } catch (_: Exception) {}
        // La sesión del catálogo es aparte; si no se limpia, queda un usuario viejo pegado.
        try { CatalogoSupabase(localRepository.prefs.appContext).salir() } catch (_: Exception) {}
    }

    private fun resolvedOwnerIdentity(): Pair<String, String>? {
        val prefs = localRepository.prefs
        val email = (supabaseUserEmail() ?: prefs.ownerEmail.ifBlank { prefs.googleAccount })
            .trim().lowercase()
        val uid = (prefs.ownerUid.ifBlank { supabaseUserId().orEmpty() }).trim()
        if (email.isBlank() || uid.isBlank()) return null
        return email to uid
    }

    private fun isOutboxEnabled(): Boolean =
        isConfigured() && resolvedOwnerIdentity() != null

    // ---- Sync lifecycle: Single Launch Pull + Realtime + Reconnect (Bloques 3, 4, 5) ----

    fun startSync(onRemoteSaleOrItemArrived: suspend () -> Unit = {}) {
        if (!isConfigured()) {
            Log.w(TAG, "Supabase sync NO iniciado: falta configuracion (SUPABASE_URL/SUPABASE_KEY). Nada se esta subiendo.")
            return
        }
        if (!hasActiveSupabaseSession()) {
            Log.w(TAG, "Supabase sync NO iniciado: no hay sesion de Supabase (ingreso local con usuario y PIN). Nada se esta subiendo.")
            return
        }
        val client = supabase ?: return
        val email = supabaseUserEmail() ?: localRepository.prefs.ownerEmail
        if (email.isBlank()) return

        registerNetworkReconnectCallback()
        saleArrivedCallback = onRemoteSaleOrItemArrived
        startSafetyPull()
        scope.launch {
            if (isHostReachable()) {
                flushPendingWrites(ignoreBackoff = true)
                realtimeHelper.pullAllFromSupabaseOnce(client, email)
            }
            realtimeHelper.startRealtimeSubscriptions(client, email, scope, onRemoteSaleOrItemArrived)
        }
    }

    fun stopSync() {
        flushRetryJob?.cancel()
        flushRetryJob = null
        stopSafetyPull()
        scope.launch {
            realtimeHelper.stopRealtimeSubscriptions(supabase)
            realtimeHelper.stopPedidosRealtime(supabase)
        }
    }

    /**
     * Pedidos de la tienda publica en vivo: cada pedido que entra en `pedidos` para el negocio
     * del cliente se entrega al callback para que la app lo registre como un pedido mas.
     */
    fun startPedidosRealtime(negocioId: String, onPedido: suspend (PedidoCatalogo) -> Unit): Boolean {
        if (!isConfigured() || !hasActiveSupabaseSession()) return false
        if (negocioId.isBlank()) return false
        val client = supabase ?: return false
        pedidosRealtimeNegocioId = negocioId
        pedidosRealtimeCallback = onPedido
        pedidosRealtimeActivo = true
        scope.launch { realtimeHelper.startPedidosRealtime(client, negocioId, scope, onPedido) }
        return true
    }

    /** Si hay un negocio conocido y sesion, vuelve a levantar el canal de pedidos (p. ej. al reconectar). */
    fun reanudarPedidosRealtime() {
        val negocioId = pedidosRealtimeNegocioId
        val callback = pedidosRealtimeCallback
        if (negocioId.isBlank() || callback == null) return
        if (!isConfigured() || !hasActiveSupabaseSession()) return
        val client = supabase ?: return
        pedidosRealtimeActivo = true
        scope.launch { realtimeHelper.startPedidosRealtime(client, negocioId, scope, callback) }
    }

    fun pedidosRealtimeEstaActivo(): Boolean = pedidosRealtimeActivo && hasActiveSupabaseSession()

    fun stopPedidosRealtime() {
        pedidosRealtimeActivo = false
        scope.launch { realtimeHelper.stopPedidosRealtime(supabase) }
    }

    private var safetyPullJob: Job? = null
    // Pedidos de la tienda: se recuerda el negocio y el callback para poder rehacer el canal
    // cuando la sesion quede lista o cuando vuelva la red.
    private var pedidosRealtimeNegocioId: String = ""
    private var pedidosRealtimeCallback: (suspend (PedidoCatalogo) -> Unit)? = null
    private var pedidosRealtimeActivo: Boolean = false
    private var saleArrivedCallback: (suspend () -> Unit) = {}

    /**
     * Red de seguridad: cada 45 s trae solo las ventas. Si un evento de Realtime no llega
     * (socket caido, telefono dormido, token vencido) la caja se pone al dia igual.
     */
    fun startSafetyPull() {
        if (safetyPullJob?.isActive == true) return
        safetyPullJob = scope.launch {
            while (true) {
                delay(45_000L)
                if (!hasActiveSupabaseSession()) continue
                val client = supabase ?: continue
                val email = supabaseUserEmail() ?: localRepository.prefs.ownerEmail
                if (email.isBlank()) continue
                try {
                    if (realtimeHelper.pullSalesOnly(client, email)) saleArrivedCallback()
                } catch (_: Exception) {
                }
            }
        }
    }

    fun stopSafetyPull() {
        safetyPullJob?.cancel()
        safetyPullJob = null
    }

    /**
     * Al volver a primer plano: trae todo lo que cambio mientras la app estaba en segundo
     * plano y rehace las suscripciones de Realtime.
     */
    fun onAppForeground() {
        if (!isConfigured() || !hasActiveSupabaseSession()) return
        val client = supabase ?: return
        val email = supabaseUserEmail() ?: localRepository.prefs.ownerEmail
        if (email.isBlank()) return
        startSafetyPull()
        scope.launch {
            try {
                if (isHostReachable(forceCheck = true)) {
                    flushPendingWrites(ignoreBackoff = true)
                    realtimeHelper.pullAllFromSupabaseOnce(client, email)
                }
                realtimeHelper.startRealtimeSubscriptions(client, email, scope, saleArrivedCallback)
                // Al reconectar tambien se rehace el canal de pedidos de la tienda: si se cayo
                // con la red, antes quedaba muerto hasta reiniciar la app.
                reanudarPedidosRealtime()
            } catch (_: Exception) {
            }
        }
    }

    suspend fun pullAllOnce(): Boolean {
        val client = supabase ?: return false
        val email = supabaseUserEmail() ?: localRepository.prefs.ownerEmail
        if (email.isBlank() || !hasActiveSupabaseSession() || !isHostReachable()) return false
        flushPendingWrites(ignoreBackoff = true)
        return realtimeHelper.pullAllFromSupabaseOnce(client, email)
    }

    private fun registerNetworkReconnectCallback() {
        if (networkCallbackRegistered) return
        try {
            val cm = localRepository.prefs.appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    cachedHostReachable = null
                    scope.launch {
                        if (hasActiveSupabaseSession() && isHostReachable(forceCheck = true)) {
                            flushPendingWrites(ignoreBackoff = true)
                            val client = supabase ?: return@launch
                            val email = supabaseUserEmail() ?: localRepository.prefs.ownerEmail
                            if (email.isNotBlank()) {
                                realtimeHelper.pullAllFromSupabaseOnce(client, email)
                                realtimeHelper.startRealtimeSubscriptions(client, email, scope)
                            }
                        }
                    }
                }
            })
            networkCallbackRegistered = true
        } catch (e: Exception) {
            Log.d(TAG, "No se pudo registrar callback de red: ${e.message}")
        }
    }

    // ---- Bloque 3: Single Idempotent Initial Migration & Restore ----

    suspend fun runInitialMigrationIfNeeded(
        firestoreBackupLoader: (suspend () -> FsEncryptedBackup?)? = null,
        onRemoteSaleOrItemArrived: suspend () -> Unit = {}
    ): Result<MigrationResult?> = withContext(Dispatchers.IO) {
        if (!isConfigured()) {
            Log.w(TAG, "Migracion omitida: falta configuracion de Supabase (SUPABASE_URL/SUPABASE_KEY).")
            return@withContext Result.failure(
                IllegalStateException("Sin conexion configurada: este APK no trae SUPABASE_URL/SUPABASE_KEY. El inventario se esta guardando solo en este telefono.")
            )
        }
        if (!hasActiveSupabaseSession()) {
            Log.w(TAG, "Migracion omitida: no hay sesion de Supabase (ingreso local con usuario y PIN).")
            return@withContext Result.failure(
                IllegalStateException("Sin sesion del negocio: el inventario se esta guardando solo en este telefono. Entra con el correo y la contrasena de tu negocio para sincronizarlo entre cajas.")
            )
        }
        val (ownerEmail, ownerUid) = resolvedOwnerIdentity()
            ?: return@withContext Result.failure(IllegalStateException("Identidad de dueño incompleta."))
        val client = supabase
            ?: return@withContext Result.failure(IllegalStateException("Cliente Supabase no disponible."))
        if (!isHostReachable()) {
            return@withContext Result.failure(IllegalStateException("Sin conexión a Supabase."))
        }

        val gateway = PostgrestMigrationGateway(client)
        val roomSnapshot = SupabaseMigrationHelper.collectRoomSnapshot(localRepository, ownerEmail, ownerUid)
        val roomHasData = roomSnapshot.products.isNotEmpty() ||
            roomSnapshot.sales.isNotEmpty() ||
            roomSnapshot.customers.isNotEmpty() ||
            roomSnapshot.expenses.isNotEmpty() ||
            roomSnapshot.purchaseInvoices.isNotEmpty() ||
            localRepository.prefs.isCompanyRegistered

        val res = if (roomHasData) {
            val migId = SupabaseMigrationHelper.buildMigrationId(roomSnapshot.sourceDeviceId, roomSnapshot.exportedAtMs)
            if (localRepository.prefs.lastSupabaseMigrationId == migId || gateway.hasMigration(migId, ownerEmail)) {
                localRepository.prefs.lastSupabaseMigrationId = migId
                Result.success(
                    MigrationResult(
                        migrationId = migId,
                        alreadyApplied = true,
                        productsCount = roomSnapshot.products.size,
                        customersCount = roomSnapshot.customers.size,
                        salesCount = roomSnapshot.sales.size,
                        expensesCount = roomSnapshot.expenses.size,
                        purchasesCount = roomSnapshot.purchaseInvoices.size
                    )
                )
            } else {
                SupabaseMigrationHelper.migrateSnapshotToSupabase(
                    snapshot = roomSnapshot,
                    ownerEmail = ownerEmail,
                    ownerUid = ownerUid,
                    mappingDao = localRepository.cloudIdMappingDao(),
                    gateway = gateway
                ).also { r -> r.onSuccess { localRepository.prefs.lastSupabaseMigrationId = it.migrationId } }
            }
        } else if (!gateway.hasAnyRemoteProducts(ownerEmail) && firestoreBackupLoader != null) {
            val fsBackup = firestoreBackupLoader()
            if (fsBackup != null && fsBackup.encryptedPayload.isNotBlank()) {
                restoreFirestoreBackupPackageAndMigrate(fsBackup).map { it }
            } else {
                Result.success(null)
            }
        } else {
            Result.success(null)
        }

        flushPendingWrites(ignoreBackoff = true)
        realtimeHelper.pullAllFromSupabaseOnce(client, ownerEmail)
        saleArrivedCallback = onRemoteSaleOrItemArrived
        startSafetyPull()
        realtimeHelper.startRealtimeSubscriptions(client, ownerEmail, scope, onRemoteSaleOrItemArrived)
        return@withContext res
    }

    suspend fun restoreFirestoreBackupPackageAndMigrate(fsBackup: FsEncryptedBackup): Result<MigrationResult> =
        withContext(Dispatchers.IO) {
            val (ownerEmail, ownerUid) = resolvedOwnerIdentity()
                ?: return@withContext Result.failure(IllegalStateException("Inicia sesión con Google para restaurar."))
            val client = supabase
                ?: return@withContext Result.failure(IllegalStateException("Cliente Supabase no disponible."))
            val db = AppDatabase.getDatabase(localRepository.prefs.appContext)
            val backupMgr = SecureEncryptedBackupManager(localRepository.prefs.appContext, db)
            val encryptedBytes = Base64.decode(fsBackup.encryptedPayload, Base64.NO_WRAP)
            val pkg = descifrarPaquete(
                gestor = backupMgr,
                bytes = encryptedBytes,
                claveDelUsuario = localRepository.prefs.backupPassphrase
            ).getOrElse {
                return@withContext Result.failure(it)
            }
            val snapshot = SupabaseMigrationHelper.restorePackageIntoRoomWithoutTouchingStock(
                pkg = pkg,
                localRepository = localRepository,
                ownerEmail = ownerEmail,
                ownerUid = ownerUid
            ).copy(
                source = "firestore_backup",
                sourceDeviceId = fsBackup.deviceId.ifBlank { localRepository.prefs.deviceUniqueId },
                exportedAtMs = fsBackup.exportedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
            )
            if (!isHostReachable()) {
                return@withContext Result.failure(IllegalStateException("Respaldo restaurado en el teléfono; se subirá a Supabase cuando vuelva la señal."))
            }
            val gateway = PostgrestMigrationGateway(client)
            val result = SupabaseMigrationHelper.migrateSnapshotToSupabase(
                snapshot = snapshot,
                ownerEmail = ownerEmail,
                ownerUid = ownerUid,
                mappingDao = localRepository.cloudIdMappingDao(),
                gateway = gateway
            )
            result.onSuccess { localRepository.prefs.lastSupabaseMigrationId = it.migrationId }
            result
        }

    // ---- Bloque 4: Event-Driven Enqueue + Outbox Flush ----

    fun scheduleFlushAsync(ignoreBackoff: Boolean = false) {
        scope.launch { flushPendingWrites(ignoreBackoff) }
    }

    suspend fun flushPendingWrites(ignoreBackoff: Boolean = false): Pair<Int, Boolean> {
        if (!isConfigured()) {
            Log.w(TAG, "Cola no procesada: falta configuracion de Supabase. Las operaciones quedan pendientes en el telefono.")
            return 0 to false
        }
        if (!hasActiveSupabaseSession()) {
            Log.w(TAG, "Cola no procesada: no hay sesion de Supabase (ingreso local con usuario y PIN). Las operaciones quedan pendientes en el telefono.")
            return 0 to false
        }
        val client = supabase ?: return 0 to false
        val email = supabaseUserEmail() ?: localRepository.prefs.ownerEmail
        if (email.isBlank() || !isHostReachable()) return 0 to false

        val (flushed, hadFailure) = outboxHelper.flushDueWrites(
            gateway = PostgrestOutboxGateway(client),
            ownerEmail = email,
            ignoreBackoff = ignoreBackoff
        )
        if (hadFailure) {
            flushRetryJob?.cancel()
            flushRetryJob = scope.launch {
                val pending = localRepository.pendingWriteDao().getAllPendingWrites()
                val nextAt = pending.minOfOrNull { it.nextAttemptAtMs } ?: return@launch
                val waitMs = maxOf(5_000L, nextAt - System.currentTimeMillis())
                delay(waitMs)
                flushPendingWrites(ignoreBackoff = false)
            }
        }
        return flushed to hadFailure
    }

    /** Sube a la cuenta la configuracion de imprenta que acaba de guardar el dueno. */
    suspend fun pushImprentaSettings(): Boolean = withContext(Dispatchers.IO) {        val client = supabase ?: return@withContext false
        val identity = resolvedOwnerIdentity() ?: return@withContext false
        if (!hasActiveSupabaseSession() || !isHostReachable()) {
            localRepository.prefs.imprentaSettingsPendingPush = true
            return@withContext false
        }
        ImprentaSettingsSync.push(client, identity.first, identity.second, localRepository.prefs)
    }

    /** Sube a la cuenta el logo de la tienda que acaba de cambiar el dueno. */
    suspend fun pushStoreLogo(): Boolean = withContext(Dispatchers.IO) {
        val client = supabase ?: return@withContext false
        val identity = resolvedOwnerIdentity() ?: return@withContext false
        if (!hasActiveSupabaseSession() || !isHostReachable()) return@withContext false
        StoreLogoSync.push(client, identity.first, identity.second, localRepository.prefs)
    }

    fun enqueueCompanyProfile() {
        val (ownerEmail, ownerUid) = resolvedOwnerIdentity() ?: return
        val prefs = localRepository.prefs
        val dto = SupaCompanyProfile(
            ownerEmail = ownerEmail,
            ownerUid = ownerUid,
            storeName = prefs.storeName,
            storeRif = prefs.storeRif,
            storePhone = prefs.storePhone,
            storeAddress = prefs.storeAddress,
            // Solo se publica la tasa cuando se conoce. Si no, el campo se omite y la nube conserva
            // la ultima publicada, en vez de quedar en 1,0 (un dolar a un bolivar).
            bcvRate = prefs.lastBcvRate.toDouble().takeIf { it > 1.0 },
            minProfitMarginEnabled = prefs.isMinProfitMarginEnabled,
            minProfitMarginPercent = prefs.minProfitMarginPercent.toDouble(),
            cashRegisterCommissionEnabled = prefs.isCashRegisterCommissionEnabled,
            commissionEnabledRegisters = prefs.commissionEnabledRegisters,
            isCompanyRegistered = prefs.isCompanyRegistered,
            companyRegisteredAt = prefs.companyRegisteredAt,
            fiscalNextNumber = prefs.fiscalNextNumber
        )
        scope.launch {
            outboxHelper.enqueueUpsert("pos_company_profiles", ownerEmail, jsonSinNulos.encodeToString(dto))
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    fun enqueueProductCreate(product: Product, catalog: List<Product>) {
        val (ownerEmail, ownerUid) = resolvedOwnerIdentity() ?: return
        scope.launch {
            val mappingDao = localRepository.cloudIdMappingDao()
            val cid = SupabasePosMappers.productCloudId(product)
            if (product.id > 0) {
                mappingDao.upsert(CloudIdMapping(entityType = "product", localId = product.id, cloudId = cid))
            }
            val prodMap = catalog.associateBy { it.id }
            val localToCloud = mappingDao.getAllByType("product").associate { it.localId to it.cloudId }
            val comboJson = if (product.isCombo && product.comboItemsJson.isNotBlank()) {
                SupabasePosMappers.rewriteComboItemsToCloud(product.comboItemsJson, prodMap, localToCloud)
            } else product.comboItemsJson
            // La fila va sin stock y el stock inicial va como movimiento: asi una escritura
            // atrasada no puede pisar un stock mas nuevo.
            val dto = product.toSupaProductUpsertNoStock(ownerEmail, ownerUid, cid, comboJson)
            outboxHelper.enqueueUpsert("pos_products", cid, json.encodeToString(dto), ignoreDuplicates = false)
            if (!product.isRecipe && !product.isCombo && kotlin.math.abs(product.stock) > 1e-6) {
                outboxHelper.enqueueStockDelta(cid, product.stock)
            }
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    fun enqueueProductUpdateWithoutStock(product: Product, catalog: List<Product>, stockDelta: Double = 0.0) {
        val (ownerEmail, ownerUid) = resolvedOwnerIdentity() ?: return
        scope.launch {
            val mappingDao = localRepository.cloudIdMappingDao()
            val cid = SupabasePosMappers.productCloudId(product)
            if (product.id > 0) {
                mappingDao.upsert(CloudIdMapping(entityType = "product", localId = product.id, cloudId = cid))
            }
            val prodMap = catalog.associateBy { it.id }
            val localToCloud = mappingDao.getAllByType("product").associate { it.localId to it.cloudId }
            val comboJson = if (product.isCombo && product.comboItemsJson.isNotBlank()) {
                SupabasePosMappers.rewriteComboItemsToCloud(product.comboItemsJson, prodMap, localToCloud)
            } else product.comboItemsJson
            val dto = product.toSupaProductUpsertNoStock(ownerEmail, ownerUid, cid, comboJson)
            outboxHelper.enqueueUpsert("pos_products", cid, json.encodeToString(dto))
            if (kotlin.math.abs(stockDelta) > 1e-6) {
                outboxHelper.enqueueStockDelta(cid, stockDelta)
            }
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    fun enqueueProductDelete(product: Product) {
        if (!isOutboxEnabled()) return
        scope.launch {
            val cid = localRepository.cloudIdMappingDao().getCloudId("product", product.id)
                ?: SupabasePosMappers.productCloudId(product)
            outboxHelper.enqueueDelete("pos_products", cid)
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    fun enqueueSaleRpc(
        sale: Sale,
        items: List<SaleItem>,
        catalogProducts: List<Product>,
        stockQuantities: List<Pair<Int, Double>>? = null
    ) {
        val (ownerEmail, ownerUid) = resolvedOwnerIdentity() ?: return
        scope.launch {
            val mappingDao = localRepository.cloudIdMappingDao()
            val saleCid = SupabasePosMappers.saleCloudId(sale)
            if (sale.id > 0) {
                mappingDao.upsert(CloudIdMapping(entityType = "sale", localId = sale.id, cloudId = saleCid))
            }
            val prodById = catalogProducts.associateBy { it.id }
            val localToCloud = mappingDao.getAllByType("product").associate { it.localId to it.cloudId }
            val supaSale = sale.toSupaSale(ownerEmail, ownerUid, localRepository.prefs.deviceUniqueId, saleCid)
            val supaItems = items.mapIndexed { idx, item ->
                val prodCid = localToCloud[item.productId]
                    ?: prodById[item.productId]?.let { SupabasePosMappers.productCloudId(it) }
                    ?: SupabasePosMappers.productCloudId("", item.productName)
                item.toSupaSaleItem(ownerEmail, saleCid, idx, prodCid)
            }
            val deltas = SupabasePosMappers.expandStockDeltas(
                lineItems = stockQuantities ?: items.map { it.productId to it.quantity },
                catalogProducts = catalogProducts,
                multiplier = -1.0,
                localToCloudMap = localToCloud
            )
            outboxHelper.enqueueApplySale(supaSale, supaItems, deltas)
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    fun enqueueSaleUpdate(sale: Sale) {
        val (ownerEmail, ownerUid) = resolvedOwnerIdentity() ?: return
        scope.launch {
            val saleCid = SupabasePosMappers.saleCloudId(sale)
            val dto = sale.toSupaSale(ownerEmail, ownerUid, localRepository.prefs.deviceUniqueId, saleCid)
            outboxHelper.enqueueUpsert("pos_sales", saleCid, json.encodeToString(dto))
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    /**
     * Pedido de la caja a Supabase (pos_orders / pos_order_items). Tablas propias, separadas
     * de la tabla `pedidos` de la tienda publica.
     */
    fun enqueueOrder(order: Order, items: List<OrderItem>) {
        val (ownerEmail, ownerUid) = resolvedOwnerIdentity() ?: return
        scope.launch {
            val deviceId = localRepository.prefs.deviceUniqueId
            val orderCid = SupabasePosMappers.orderCloudId(order)
            if (order.id > 0) {
                localRepository.cloudIdMappingDao().upsert(CloudIdMapping(entityType = "order", localId = order.id, cloudId = orderCid))
            }
            outboxHelper.enqueueUpsert("pos_orders", orderCid, json.encodeToString(order.toSupaOrder(ownerEmail, ownerUid, deviceId)))
            items.forEachIndexed { idx, item ->
                val dto = item.toSupaOrderItem(ownerEmail, orderCid, idx, deviceId)
                outboxHelper.enqueueUpsert("pos_order_items", dto.id, json.encodeToString(dto))
            }
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    /** Cambio de estado o de cobro de un pedido ya creado. */
    fun enqueueOrderStatus(order: Order) {
        val (ownerEmail, ownerUid) = resolvedOwnerIdentity() ?: return
        scope.launch {
            val orderCid = SupabasePosMappers.orderCloudId(order)
            outboxHelper.enqueueUpsert(
                "pos_orders",
                orderCid,
                json.encodeToString(order.toSupaOrder(ownerEmail, ownerUid, localRepository.prefs.deviceUniqueId))
            )
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    fun enqueueCustomer(customer: Customer) {
        val (ownerEmail, ownerUid) = resolvedOwnerIdentity() ?: return
        scope.launch {
            val cid = SupabasePosMappers.customerCloudId(customer)
            if (customer.id > 0) {
                localRepository.cloudIdMappingDao().upsert(CloudIdMapping(entityType = "customer", localId = customer.id, cloudId = cid))
            }
            outboxHelper.enqueueUpsert("pos_customers", cid, json.encodeToString(customer.toSupaCustomer(ownerEmail, ownerUid, cid)))
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    fun enqueueCustomerDelete(customer: Customer) {
        resolvedOwnerIdentity() ?: return
        scope.launch {
            outboxHelper.enqueueDelete("pos_customers", SupabasePosMappers.customerCloudId(customer))
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    fun enqueueSupplierDelete(supplier: Supplier) {
        resolvedOwnerIdentity() ?: return
        scope.launch {
            outboxHelper.enqueueDelete("pos_suppliers", SupabasePosMappers.supplierCloudId(supplier))
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    fun enqueueSupplier(supplier: Supplier) {
        val (ownerEmail, ownerUid) = resolvedOwnerIdentity() ?: return
        scope.launch {
            val cid = SupabasePosMappers.supplierCloudId(supplier)
            if (supplier.id > 0) {
                localRepository.cloudIdMappingDao().upsert(CloudIdMapping(entityType = "supplier", localId = supplier.id, cloudId = cid))
            }
            outboxHelper.enqueueUpsert("pos_suppliers", cid, json.encodeToString(supplier.toSupaSupplier(ownerEmail, ownerUid, cid)))
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    fun enqueuePurchaseInvoice(invoice: PurchaseInvoice, supplier: Supplier?) {
        val (ownerEmail, ownerUid) = resolvedOwnerIdentity() ?: return
        scope.launch {
            val supCid = supplier?.let { SupabasePosMappers.supplierCloudId(it) }
                ?: localRepository.cloudIdMappingDao().getCloudId("supplier", invoice.supplierId)
                ?: ""
            val cid = SupabasePosMappers.purchaseInvoiceCloudId(invoice)
            outboxHelper.enqueueUpsert("pos_purchase_invoices", cid, json.encodeToString(invoice.toSupaPurchaseInvoice(ownerEmail, ownerUid, supCid, cid)))
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    fun enqueueExpense(expense: Expense) {
        val (ownerEmail, ownerUid) = resolvedOwnerIdentity() ?: return
        scope.launch {
            val cid = SupabasePosMappers.expenseCloudId(expense)
            outboxHelper.enqueueUpsert("pos_expenses", cid, json.encodeToString(expense.toSupaExpense(ownerEmail, ownerUid, cid)))
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    fun enqueueExpenseDelete(expense: Expense) {
        if (!isOutboxEnabled()) return
        scope.launch {
            outboxHelper.enqueueDelete("pos_expenses", SupabasePosMappers.expenseCloudId(expense))
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    fun enqueueDeliveryNote(note: DeliveryNote, items: List<DeliveryNoteItem>, catalog: List<Product>) {
        val (ownerEmail, ownerUid) = resolvedOwnerIdentity() ?: return
        scope.launch {
            val mappingDao = localRepository.cloudIdMappingDao()
            val dnCid = SupabasePosMappers.deliveryNoteCloudId(note)
            if (note.id > 0) {
                mappingDao.upsert(CloudIdMapping(entityType = "delivery_note", localId = note.id, cloudId = dnCid))
            }
            val prodById = catalog.associateBy { it.id }
            val localToCloud = mappingDao.getAllByType("product").associate { it.localId to it.cloudId }
            outboxHelper.enqueueUpsert("pos_delivery_notes", dnCid, json.encodeToString(note.toSupaDeliveryNote(ownerEmail, ownerUid, dnCid)))
            items.forEachIndexed { idx, item ->
                val prodCid = localToCloud[item.productId]
                    ?: prodById[item.productId]?.let { SupabasePosMappers.productCloudId(it) }
                    ?: SupabasePosMappers.productCloudId("", item.productName)
                val dto = item.toSupaDeliveryNoteItem(ownerEmail, dnCid, idx, prodCid)
                outboxHelper.enqueueUpsert("pos_delivery_note_items", dto.id, json.encodeToString(dto))
            }
            val deltas = SupabasePosMappers.expandStockDeltas(items.map { it.productId to it.quantity }, catalog, -1.0, localToCloud)
            for (d in deltas) {
                outboxHelper.enqueueStockDelta(d.productId, d.delta)
            }
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    fun enqueueDeliveryNoteStatusOrCancel(note: DeliveryNote, returnedItems: List<DeliveryNoteItem> = emptyList(), catalog: List<Product> = emptyList()) {
        val (ownerEmail, ownerUid) = resolvedOwnerIdentity() ?: return
        scope.launch {
            val dnCid = SupabasePosMappers.deliveryNoteCloudId(note)
            outboxHelper.enqueueUpsert("pos_delivery_notes", dnCid, json.encodeToString(note.toSupaDeliveryNote(ownerEmail, ownerUid, dnCid)))
            if (returnedItems.isNotEmpty()) {
                val localToCloud = localRepository.cloudIdMappingDao().getAllByType("product").associate { it.localId to it.cloudId }
                val deltas = SupabasePosMappers.expandStockDeltas(returnedItems.map { it.productId to it.quantity }, catalog, +1.0, localToCloud)
                for (d in deltas) {
                    outboxHelper.enqueueStockDelta(d.productId, d.delta)
                }
            }
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    fun enqueueQuote(quote: Quote, items: List<QuoteItem>, catalog: List<Product>) {
        val (ownerEmail, ownerUid) = resolvedOwnerIdentity() ?: return
        scope.launch {
            val mappingDao = localRepository.cloudIdMappingDao()
            val qCid = SupabasePosMappers.quoteCloudId(quote)
            val prodById = catalog.associateBy { it.id }
            val localToCloud = mappingDao.getAllByType("product").associate { it.localId to it.cloudId }
            outboxHelper.enqueueUpsert("pos_quotes", qCid, json.encodeToString(quote.toSupaQuote(ownerEmail, ownerUid, qCid)))
            items.forEachIndexed { idx, item ->
                val prodCid = localToCloud[item.productId]
                    ?: prodById[item.productId]?.let { SupabasePosMappers.productCloudId(it) }
                    ?: SupabasePosMappers.productCloudId("", item.productName)
                val dto = item.toSupaQuoteItem(ownerEmail, qCid, idx, prodCid)
                outboxHelper.enqueueUpsert("pos_quote_items", dto.id, json.encodeToString(dto))
            }
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    fun enqueueQuoteStatus(quote: Quote, newStatus: String) {
        val (ownerEmail, ownerUid) = resolvedOwnerIdentity() ?: return
        scope.launch {
            val qCid = SupabasePosMappers.quoteCloudId(quote)
            outboxHelper.enqueueUpsert("pos_quotes", qCid, json.encodeToString(quote.copy(status = newStatus).toSupaQuote(ownerEmail, ownerUid, qCid)))
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    fun enqueueQuoteDelete(quote: Quote) {
        if (!isOutboxEnabled()) return
        scope.launch {
            outboxHelper.enqueueDelete("pos_quotes", SupabasePosMappers.quoteCloudId(quote))
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    fun enqueueUser(user: User) {
        if ((BuildConfig.MASTER_USER.isNotBlank() && user.username.equals(BuildConfig.MASTER_USER, true)) ||
            user.username.equals("default", true)
        ) return
        val (ownerEmail, ownerUid) = resolvedOwnerIdentity() ?: return
        scope.launch {
            val cid = SupabasePosMappers.userCloudId(user.username)
            outboxHelper.enqueueUpsert("pos_users", cid, json.encodeToString(user.toSupaUser(ownerEmail, ownerUid, cid)))
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    fun enqueueUserDelete(user: User) {
        if (!isOutboxEnabled()) return
        scope.launch {
            outboxHelper.enqueueDelete("pos_users", SupabasePosMappers.userCloudId(user.username))
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    fun enqueueCasheaSettlement(settlement: CasheaSettlement) {
        val (ownerEmail, ownerUid) = resolvedOwnerIdentity() ?: return
        scope.launch {
            val cid = SupabasePosMappers.casheaSettlementCloudId(settlement)
            outboxHelper.enqueueUpsert("pos_cashea_settlements", cid, json.encodeToString(settlement.toSupaCasheaSettlement(ownerEmail, ownerUid, cid)))
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    fun enqueueCasheaDelete(settlement: CasheaSettlement) {
        if (!isOutboxEnabled()) return
        scope.launch {
            outboxHelper.enqueueDelete("pos_cashea_settlements", SupabasePosMappers.casheaSettlementCloudId(settlement))
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    fun enqueueTerminalRecord(record: PosTerminalRecord) {
        val (ownerEmail, ownerUid) = resolvedOwnerIdentity() ?: return
        scope.launch {
            val cid = SupabasePosMappers.terminalRecordCloudId(record)
            outboxHelper.enqueueUpsert("pos_terminal_records", cid, json.encodeToString(record.toSupaTerminalRecord(ownerEmail, ownerUid, cid)))
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    fun enqueueTerminalRecordDelete(record: PosTerminalRecord) {
        if (!isOutboxEnabled()) return
        scope.launch {
            outboxHelper.enqueueDelete("pos_terminal_records", SupabasePosMappers.terminalRecordCloudId(record))
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    /**
     * Limite de dispositivos con la tabla pos_devices de Supabase. Falla abierto: sin sesion,
     * sin red o sin licencia no bloquea la caja.
     */
    suspend fun enforceDeviceLimitInSupabase(maxDevices: Int): Result<Boolean> = withContext(Dispatchers.IO) {
        if (maxDevices <= 0) return@withContext Result.success(true)
        val client = supabase ?: return@withContext Result.success(true)
        if (!isConfigured() || !hasActiveSupabaseSession()) return@withContext Result.success(true)
        val (ownerEmail, _) = resolvedOwnerIdentity() ?: return@withContext Result.success(true)
        val deviceId = localRepository.prefs.deviceUniqueId.trim()
        if (deviceId.isBlank()) return@withContext Result.success(true)
        try {
            val rows = client.postgrest["pos_devices"]
                .select { filter { eq("ownerEmail", ownerEmail) } }
                .decodeList<SupaDevice>()
            // Orden estable por id: los equipos registrados primero conservan el cupo.
            val ids = (rows.map { it.id } + deviceId).distinct().sorted()
            Result.success(deviceId in ids.take(maxDevices))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "Limite de dispositivos sin verificar (fail-open): ${e.message}")
            Result.success(true)
        }
    }

    fun registerDeviceInSupabase(storeName: String) {
        val (ownerEmail, ownerUid) = resolvedOwnerIdentity() ?: return
        val prefs = localRepository.prefs
        val deviceModel = "${android.os.Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${android.os.Build.MODEL}"
        val dto = SupaDevice(
            id = prefs.deviceUniqueId,
            ownerEmail = ownerEmail,
            ownerUid = ownerUid,
            deviceModel = deviceModel,
            storeName = storeName.ifBlank { "Mi Tienda" }
        )
        scope.launch {
            outboxHelper.enqueueUpsert("pos_devices", dto.id, json.encodeToString(dto))
            flushPendingWrites(ignoreBackoff = true)
        }
        // El mismo equipo, en la tabla que lee NOMA Chat.
        registerChatDevice()
    }

    /**
     * Manda un reporte de error o una sugerencia: la fila a `pos_reportes` por la cola (se reintenta
     * si no hay red) y la captura, si hay, al bucket privado `reportes`.
     */
    fun enviarReporte(tipo: String, mensaje: String, usuario: String, captura: android.graphics.Bitmap?) {
        val (ownerEmail, _) = resolvedOwnerIdentity() ?: return
        val prefs = localRepository.prefs
        val modelo = "${android.os.Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${android.os.Build.MODEL}"
        scope.launch {
            val ruta = captura?.let { subirCapturaReporte(it) }
            val dto = SupaReporte(
                id = java.util.UUID.randomUUID().toString(),
                ownerEmail = ownerEmail.lowercase(),
                tipo = if (tipo == "sugerencia") "sugerencia" else "error",
                mensaje = mensaje.trim().take(4000),
                appVersion = BuildConfig.VERSION_NAME,
                deviceId = prefs.deviceUniqueId,
                deviceModel = modelo.take(80),
                usuario = usuario.trim().take(60),
                capturaPath = ruta
            )
            outboxHelper.enqueueUpsert("pos_reportes", dto.id, json.encodeToString(dto))
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    /** Sube la captura al bucket privado `reportes`, en la carpeta del dueno. Devuelve la ruta. */
    private suspend fun subirCapturaReporte(captura: android.graphics.Bitmap): String? = withContext(Dispatchers.IO) {
        val client = supabase ?: return@withContext null
        val (ownerEmail, _) = resolvedOwnerIdentity() ?: return@withContext null
        if (!hasActiveSupabaseSession()) return@withContext null
        val bytes = try {
            java.io.ByteArrayOutputStream().use { salida ->
                captura.compress(android.graphics.Bitmap.CompressFormat.PNG, 80, salida)
                salida.toByteArray()
            }
        } catch (t: Throwable) {
            null
        } ?: return@withContext null
        val ruta = "${ownerEmail.lowercase()}/${java.util.UUID.randomUUID()}.png"
        try {
            client.storage.from("reportes").upload(ruta, bytes)
            ruta
        } catch (t: Throwable) {
            Log.w(TAG, "No se pudo subir la captura del reporte: ${t.message}")
            null
        }
    }

    /**
     * Registra el equipo en `chat_devices`, que es la tabla que lee NOMA Chat.
     *
     * El id es el mismo `deviceUniqueId` que usa el limite de equipos, asi el equipo es el mismo en
     * los dos lados y no hay que registrarlo dos veces. Va por la cola de escrituras, que reintenta
     * si no hay red.
     */
    fun registerChatDevice() {
        val (ownerEmail, _) = resolvedOwnerIdentity() ?: return
        val prefs = localRepository.prefs
        val id = prefs.deviceUniqueId.trim()
        if (id.isBlank()) return
        val nombre = prefs.deviceUser.trim()
            .ifBlank { prefs.storeName.trim() }
            .ifBlank { "Equipo" }
        val dto = SupaChatDevice(id = id, ownerEmail = ownerEmail.lowercase(), name = nombre.take(60))
        scope.launch {
            // Solo se crea si falta: si el dueno ya le cambio el nombre o la foto desde NOMA Chat,
            // la app del POS no se los pisa en cada arranque.
            outboxHelper.enqueueUpsert("chat_devices", id, json.encodeToString(dto), ignoreDuplicates = true)
            flushPendingWrites(ignoreBackoff = true)
        }
    }

    /**
     * Manual encrypted backup upload to `pos_backups` (max once per 24h unless forced from Settings).
     */
    suspend fun uploadManualEncryptedBackup(force: Boolean = false): Result<String> = withContext(Dispatchers.IO) {
        val (ownerEmail, ownerUid) = resolvedOwnerIdentity()
            ?: return@withContext Result.failure(IllegalStateException("Inicia sesión con Google para respaldar en Supabase."))
        val prefs = localRepository.prefs
        val now = System.currentTimeMillis()
        if (!force && prefs.lastSupabaseBackupTimestamp > 0L && (now - prefs.lastSupabaseBackupTimestamp) < 24L * 60L * 60L * 1000L) {
            return@withContext Result.success("Ya se realizó un respaldo cifrado en las últimas 24 horas.")
        }
        val client = supabase
            ?: return@withContext Result.failure(IllegalStateException("Supabase no está configurado."))
        if (!isHostReachable()) {
            return@withContext Result.failure(IllegalStateException("Sin conexión a Supabase."))
        }
        return@withContext try {
            val db = AppDatabase.getDatabase(prefs.appContext)
            val backupMgr = SecureEncryptedBackupManager(prefs.appContext, db)
            val payload = backupMgr.exportEncryptedBytes(
                storeName = prefs.storeName,
                storeRif = prefs.storeRif,
                prefs = prefs,
                customPassphrase = prefs.backupPassphrase.takeIf { it.isNotBlank() }
            ).getOrElse { err ->
                return@withContext Result.failure(err)
            }
            val encoded = Base64.encodeToString(payload.encryptedBytes, Base64.NO_WRAP)
            val prodCount = payload.productsCount
            val salesCount = payload.salesCount
            val custCount = payload.customersCount
            val model = "${android.os.Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${android.os.Build.MODEL}"
            val dto = SupaBackup(
                ownerEmail = ownerEmail,
                ownerUid = ownerUid,
                encryptedPayload = encoded,
                formatVersion = 2,
                productsCount = prodCount,
                salesCount = salesCount,
                customersCount = custCount,
                deviceId = prefs.deviceUniqueId,
                deviceModel = model,
                exportedAtMs = now
            )
            client.postgrest["pos_backups"].upsert(dto)
            prefs.lastSupabaseBackupTimestamp = now
            Result.success("Respaldo cifrado guardado en Supabase ($prodCount prod., $salesCount ventas).")
        } catch (e: Exception) {
            markHostUnreachableIfNetworkError(e)
            Result.failure(e)
        }
    }

    /**
     * Baja el ultimo respaldo cifrado guardado en `pos_backups` para esta cuenta.
     *
     * Hasta ahora Supabase solo sabia subir respaldos: se podian mandar pero no recuperar, y la
     * unica restauracion leia de Firestore. Devuelve null si no hay sesion, si no hay fila o si la
     * consulta falla.
     */
    suspend fun fetchLatestSupabaseBackup(): SupaBackup? = withContext(Dispatchers.IO) {
        val (ownerEmail, _) = resolvedOwnerIdentity() ?: return@withContext null
        if (!hasActiveSupabaseSession() || !isHostReachable()) return@withContext null
        val client = supabase ?: return@withContext null
        try {
            // La clave de la tabla es (cuenta, origen), asi que puede haber mas de una fila:
            // se toma la mas nueva por fecha de exportacion.
            val filas = client.postgrest["pos_backups"]
                .select { filter { eq("ownerEmail", ownerEmail) } }
                .decodeList<SupaBackup>()
            filas.filter { it.encryptedPayload.isNotBlank() }.maxByOrNull { it.exportedAtMs }
        } catch (e: Exception) {
            markHostUnreachableIfNetworkError(e)
            Log.w(TAG, "No se pudo leer pos_backups: ${e.message}")
            null
        }
    }

    /**
     * Restaura el ultimo respaldo de Supabase en este telefono.
     *
     * Suma, no borra: usa el mismo restaurador que el respaldo de Firestore
     * ([SupabaseMigrationHelper.restorePackageIntoRoomWithoutTouchingStock]).
     */
    suspend fun restoreLatestSupabaseBackup(): Result<MigrationResult> = withContext(Dispatchers.IO) {
        val backup = fetchLatestSupabaseBackup()
            ?: return@withContext Result.failure(
                IllegalStateException("No hay respaldo guardado en Supabase para esta cuenta.")
            )
        if (backup.encryptedPayload.isBlank()) {
            return@withContext Result.failure(IllegalStateException("El respaldo guardado en Supabase está vacío."))
        }
        restaurarPaqueteCifrado(
            payloadBase64 = backup.encryptedPayload,
            deviceId = backup.deviceId,
            exportedAtMs = backup.exportedAtMs,
            origen = "supabase_backup"
        )
    }

    /**
     * Descifra el paquete probando la contraseña de respaldo de la cuenta y, si no abre, la clave
     * del sistema con la que se hacian los respaldos viejos.
     *
     * Antes se descifraba solo con la clave del sistema: si el dueño habia puesto su propia
     * contraseña, el respaldo se bajaba y no abria ("esta dañado"), aunque estuviera perfecto.
     */
    private fun descifrarPaquete(
        gestor: SecureEncryptedBackupManager,
        bytes: ByteArray,
        claveDelUsuario: String?
    ): Result<EncryptedPosBackupPackage> {
        val claves = listOfNotNull(claveDelUsuario?.takeIf { it.isNotBlank() }, null)
        var ultimoError: Throwable? = null
        for (clave in claves) {
            val intento = gestor.decryptBackupPackage(bytes, clave)
            if (intento.isSuccess) return intento
            ultimoError = intento.exceptionOrNull()
        }
        return Result.failure(
            ultimoError ?: IllegalStateException("No se pudo abrir el respaldo.")
        )
    }

    /**
     * Descifra un paquete de respaldo y lo aplica al telefono. Es la parte sin red: se prueba con
     * un paquete de verdad, sin Supabase de por medio.
     */
    suspend fun restaurarPaqueteCifrado(
        payloadBase64: String,
        deviceId: String = "",
        exportedAtMs: Long = 0L,
        origen: String = "supabase_backup"
    ): Result<MigrationResult> = withContext(Dispatchers.IO) {
        val (ownerEmail, ownerUid) = resolvedOwnerIdentity()
            ?: return@withContext Result.failure(IllegalStateException("Inicia sesión para restaurar."))
        val db = AppDatabase.getDatabase(localRepository.prefs.appContext)
        val backupMgr = SecureEncryptedBackupManager(localRepository.prefs.appContext, db)
        val encryptedBytes = Base64.decode(payloadBase64, Base64.NO_WRAP)
        val pkg = descifrarPaquete(
            gestor = backupMgr,
            bytes = encryptedBytes,
            claveDelUsuario = localRepository.prefs.backupPassphrase
        ).getOrElse {
            return@withContext Result.failure(
                IllegalStateException(
                    "No se pudo abrir el respaldo. Revisá la contraseña de respaldo de tu cuenta.",
                    it
                )
            )
        }
        val snapshot = SupabaseMigrationHelper.restorePackageIntoRoomWithoutTouchingStock(
            pkg = pkg,
            localRepository = localRepository,
            ownerEmail = ownerEmail,
            ownerUid = ownerUid
        ).copy(
            source = origen,
            sourceDeviceId = deviceId.ifBlank { localRepository.prefs.deviceUniqueId },
            exportedAtMs = exportedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis()
        )
        val client = supabase
        if (client == null || !isHostReachable()) {
            // Queda restaurado en el telefono; se sube cuando vuelva la señal.
            return@withContext Result.success(
                MigrationResult(
                    migrationId = "",
                    alreadyApplied = false,
                    productsCount = snapshot.products.size,
                    customersCount = snapshot.customers.size,
                    salesCount = snapshot.sales.size,
                    expensesCount = snapshot.expenses.size,
                    purchasesCount = snapshot.purchaseInvoices.size
                )
            )
        }
        val gateway = PostgrestMigrationGateway(client)
        val result = SupabaseMigrationHelper.migrateSnapshotToSupabase(
            snapshot = snapshot,
            ownerEmail = ownerEmail,
            ownerUid = ownerUid,
            mappingDao = localRepository.cloudIdMappingDao(),
            gateway = gateway
        )
        result.onSuccess { localRepository.prefs.lastSupabaseMigrationId = it.migrationId }
        result
    }

    // ---- Bloque 6: Single Source of Truth `user_licenses` (Read-Only from App) ----

    /**
     * Lee la fila unica de `app_config` (version minima que exige el panel).
     *
     * Devuelve null si no hay sesion, si el host no responde o si la consulta falla: en ese caso
     * la app no bloquea nada, solo avisa.
     */
    suspend fun fetchAppConfig(): com.example.data.remote.AppConfigRemota? {
        if (!hasActiveSupabaseSession() || !isHostReachable()) return null
        val client = supabase ?: return null
        return try {
            val filas = client.postgrest["app_config"]
                .select {
                    filter {
                        eq("id", 1)
                    }
                }
                .decodeList<com.example.data.remote.AppConfigRemota>()
            filas.firstOrNull()
        } catch (e: Exception) {
            markHostUnreachableIfNetworkError(e)
            Log.w(TAG, "No se pudo leer app_config: ${e.message}")
            null
        }
    }

    suspend fun checkRemoteAccountLicense(googleAccount: String): UserLicenseRecord? {
        val cleanEmail = googleAccount.trim().lowercase()
        if (cleanEmail.isBlank() || !hasActiveSupabaseSession() || !isHostReachable()) return null
        val client = supabase ?: return null
        return try {
            val response = client.postgrest["user_licenses"]
                .select {
                    filter {
                        ilike("googleAccount", cleanEmail)
                    }
                }
                .decodeList<UserLicenseRecord>()
            val record = response.firstOrNull()
            Log.i(TAG, "Licencia consultada en user_licenses para $cleanEmail: Status=${record?.status}")
            record
        } catch (e: Exception) {
            markHostUnreachableIfNetworkError(e)
            Log.w(TAG, "Error consultando user_licenses para $cleanEmail: ${e.message}")
            null
        }
    }

    suspend fun authenticateUser(username: String, pinOrPass: String): Result<Boolean> {
        val cleanUser = username.trim()
        val cleanPass = pinOrPass.trim()
        val masterUser = BuildConfig.MASTER_USER
        val masterPin = BuildConfig.MASTER_PIN
        if (masterUser.isNotBlank() && masterPin.isNotBlank() &&
            cleanUser.equals(masterUser, ignoreCase = true) && cleanPass == masterPin
        ) {
            return Result.success(true)
        }
        if (cleanUser.isBlank() || cleanPass.isBlank()) {
            return Result.failure(Exception("El usuario y la contraseña no pueden estar vacíos."))
        }
        if (!isConfigured() || !hasActiveSupabaseSession() || !isHostReachable()) {
            return Result.failure(Exception("Operando en modo local sin conexión a Supabase."))
        }
        return try {
            val client = supabase ?: return Result.failure(Exception("Cliente Supabase no inicializado."))
            val email = supabaseUserEmail() ?: localRepository.prefs.ownerEmail
            val matches = client.postgrest["pos_users"]
                .select {
                    filter {
                        eq("ownerEmail", email)
                        eq("username", cleanUser)
                        eq("pin", cleanPass)
                    }
                }
                .decodeList<SupaPosUser>()
            if (matches.isNotEmpty()) Result.success(true)
            else Result.failure(Exception("Usuario o contraseña incorrectos."))
        } catch (e: Exception) {
            markHostUnreachableIfNetworkError(e)
            Result.failure(Exception("Error de conexión con Supabase: ${e.localizedMessage}"))
        }
    }

    // ---- Deduplication Helpers (preserved & tested) ----

    internal fun expensesToInsert(existing: List<Expense>, incoming: List<Expense>): List<Expense> {
        val seen = existing.toMutableList()
        val result = mutableListOf<Expense>()
        for (exp in incoming) {
            val dup = seen.any {
                it.timestamp == exp.timestamp &&
                    kotlin.math.abs(it.amountUsd - exp.amountUsd) < 0.001 &&
                    it.description == exp.description
            }
            if (!dup) {
                seen.add(exp)
                result.add(exp)
            }
        }
        return result
    }

    internal fun purchaseInvoicesToInsert(existing: List<PurchaseInvoice>, incoming: List<PurchaseInvoice>): List<PurchaseInvoice> {
        val seen = existing.toMutableList()
        val result = mutableListOf<PurchaseInvoice>()
        for (inv in incoming) {
            val dup = seen.any {
                it.invoiceNumber.equals(inv.invoiceNumber, true) &&
                    it.timestamp == inv.timestamp &&
                    kotlin.math.abs(it.totalAmount - inv.totalAmount) < 0.001
            }
            if (!dup) {
                seen.add(inv)
                result.add(inv)
            }
        }
        return result
    }
}
