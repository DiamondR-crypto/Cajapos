package com.example.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.example.data.local.PreferencesManager
import com.example.data.local.Product
import com.example.data.remote.*
import com.example.utils.PurchaseInvoiceOcrScanner
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CatalogoRepository(
    context: Context,
    private val prefs: PreferencesManager
) {
    val supabase = CatalogoSupabase(context)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    // --- LOCAL DRAFT, PENDING PHOTOS & PENDING OPS (BLOQUE 12) ---

    fun readDraft(): Map<String, Boolean> {
        return try {
            json.decodeFromString<Map<String, Boolean>>(prefs.catalogoBorrador)
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun saveDraft(map: Map<String, Boolean>) {
        prefs.catalogoBorrador = if (map.isEmpty()) "{}" else json.encodeToString(map)
    }

    fun updateDraftEntry(origenId: String, targetPublished: Boolean, remotePublished: Boolean?) {
        val current = readDraft().toMutableMap()
        val matchesRemote = if (remotePublished != null) {
            targetPublished == remotePublished
        } else {
            !targetPublished
        }
        if (matchesRemote) {
            current.remove(origenId)
        } else {
            current[origenId] = targetPublished
        }
        saveDraft(current)
    }

    fun clearDraft() = saveDraft(emptyMap())

    fun readPendingPhotos(): Map<String, String> {
        return try {
            json.decodeFromString<Map<String, String>>(prefs.catalogoFotosPendientes)
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun savePendingPhotos(map: Map<String, String>) {
        prefs.catalogoFotosPendientes = if (map.isEmpty()) "{}" else json.encodeToString(map)
    }

    fun setPendingPhoto(origenId: String, url: String?) {
        val current = readPendingPhotos().toMutableMap()
        if (url.isNullOrBlank()) current.remove(origenId) else current[origenId] = url
        savePendingPhotos(current)
    }

    fun readPendingOps(): Map<String, CatalogoPendingOp> {
        return try {
            json.decodeFromString<Map<String, CatalogoPendingOp>>(prefs.catalogoPendientes)
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun savePendingOps(map: Map<String, CatalogoPendingOp>) {
        prefs.catalogoPendientes = if (map.isEmpty()) "{}" else json.encodeToString(map)
    }

    private fun markPendingOp(origenId: String, op: String) {
        val current = readPendingOps().toMutableMap()
        current[origenId] = CatalogoPendingOp(op = op, ts = System.currentTimeMillis() / 1000L)
        savePendingOps(current)
    }

    private fun clearPendingOp(origenId: String) {
        val current = readPendingOps().toMutableMap()
        if (current.remove(origenId) != null) {
            savePendingOps(current)
        }
    }

    fun discardPendingOps() = savePendingOps(emptyMap())

    // --- BUSINESS (NEGOCIOS) ---

    suspend fun buscarNegocioDelDueno(): Result<NegocioCatalogo?> = withContext(Dispatchers.IO) {
        try {
            val uid = supabase.usuarioId()
                ?: return@withContext Result.failure(IllegalStateException(CatalogoError.SessionExpired.userMessage))
            val list = supabase.client.postgrest["negocios"]
                .select {
                    filter {
                        eq("dueno", uid)
                    }
                    limit(1)
                }
                .decodeList<NegocioCatalogo>()
            val found = list.firstOrNull()
            if (found != null) {
                prefs.catalogoNegocioId = found.id
                prefs.catalogoSlug = found.slug
            }
            Result.success(found)
        } catch (e: Exception) {
            Result.failure(Exception(CatalogoLogic.translateError(e).userMessage, e))
        }
    }

    suspend fun crearNegocio(
        nombre: String,
        whatsapp: String,
        tasaBcv: Double
    ): Result<NegocioCatalogo> = withContext(Dispatchers.IO) {
        val uid = supabase.usuarioId()
            ?: return@withContext Result.failure(IllegalStateException(CatalogoError.SessionExpired.userMessage))
        val cleanPhone = whatsapp.replace(Regex("[^0-9+]"), "").take(30).ifBlank { null }
        val cleanName = nombre.trim().take(120).ifBlank { "Mi Tienda" }
        val nowIso = currentIsoDate()

        var lastError: Exception? = null
        repeat(4) {
            val slug = CatalogoLogic.generateSlug(cleanName)
            try {
                val payload = NegocioCatalogoInsert(
                    dueno = uid,
                    slug = slug,
                    nombre = cleanName,
                    whatsapp = cleanPhone,
                    moneda = "USD",
                    mostrarUsd = true,
                    tasaModo = "auto",
                    tasa = if (tasaBcv > 0.0) CatalogoLogic.round2(tasaBcv) else null,
                    tasaFecha = if (tasaBcv > 0.0) nowIso else null,
                    tasaFuente = if (tasaBcv > 0.0) "cajapos-android" else null,
                    publicado = false
                )
                val created = supabase.client.postgrest["negocios"]
                    .insert(payload) {
                        select()
                    }
                    .decodeSingle<NegocioCatalogo>()
                prefs.catalogoNegocioId = created.id
                prefs.catalogoSlug = created.slug
                return@withContext Result.success(created)
            } catch (e: Exception) {
                lastError = e
                val msg = e.message.orEmpty().lowercase(Locale.ROOT)
                val isUniqueConflict = msg.contains("23505") || msg.contains("duplicate") || msg.contains("unique")
                if (!isUniqueConflict) {
                    return@withContext Result.failure(Exception(CatalogoLogic.translateError(e).userMessage, e))
                }
            }
        }
        Result.failure(Exception(CatalogoLogic.translateError(lastError ?: IllegalStateException("No se pudo generar un enlace único.")).userMessage))
    }

    suspend fun actualizarPublicacionNegocio(negocioId: String, publicado: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            supabase.client.postgrest["negocios"].update(
                buildJsonObject {
                    put("publicado", publicado)
                }
            ) {
                filter { eq("id", negocioId) }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(Exception(CatalogoLogic.translateError(e).userMessage, e))
        }
    }

    suspend fun actualizarMonedaYTasaNegocio(
        negocioId: String,
        tasaBcv: Double,
        forzarUsdAuto: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val payload = buildJsonObject {
                if (forzarUsdAuto) {
                    put("moneda", "USD")
                    put("mostrar_usd", true)
                    put("tasa_modo", "auto")
                }
                if (tasaBcv > 0.0) {
                    put("tasa", CatalogoLogic.round2(tasaBcv))
                    // La fecha que se publica es la de VALOR de la tasa del BCV, no la de hoy: el
                    // BCV publica la del dia habil siguiente y la tienda mostraba la fecha de sync.
                    // Si no sabemos la fecha de valor, no se publica ninguna: inventar la de hoy
                    // seria fechar la tasa con un dato que no tenemos. Queda la ultima publicada.
                    prefs.lastBcvRateDate.trim().takeIf { it.isNotBlank() }?.let { put("tasa_fecha", it) }
                    put("tasa_fuente", "cajapos-android")
                }
            }
            supabase.client.postgrest["negocios"].update(payload) {
                filter { eq("id", negocioId) }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(Exception(CatalogoLogic.translateError(e).userMessage, e))
        }
    }

    suspend fun desconectar() {
        supabase.salir()
        prefs.catalogoNegocioId = ""
        prefs.catalogoSlug = ""
    }

    // --- PRODUCTS ---

    suspend fun listarProductos(negocioId: String): Result<List<ProductoCatalogo>> = withContext(Dispatchers.IO) {
        try {
            val list = supabase.client.postgrest["productos"]
                .select {
                    filter { eq("negocio_id", negocioId) }
                }
                .decodeList<ProductoCatalogo>()
                .sortedBy { it.orden }
            Result.success(list)
        } catch (e: Exception) {
            Result.failure(Exception(CatalogoLogic.translateError(e).userMessage, e))
        }
    }

    // --- PEDIDOS DE LA TIENDA ---

    /**
     * Pedidos que los clientes hicieron desde la tienda publica.
     * La RLS deja leer solo los pedidos de los negocios del dueno de la sesion.
     */
    suspend fun listarPedidos(negocioId: String, limite: Long = 200): Result<List<PedidoCatalogo>> =
        withContext(Dispatchers.IO) {
            if (negocioId.isBlank()) return@withContext Result.success(emptyList())
            try {
                val list = supabase.client.postgrest["pedidos"]
                    .select {
                        filter { eq("negocio_id", negocioId) }
                        limit(limite)
                    }
                    .decodeList<PedidoCatalogo>()
                    .sortedByDescending { it.creado.orEmpty() }
                Result.success(list)
            } catch (e: Exception) {
                Result.failure(Exception(CatalogoLogic.translateError(e).userMessage, e))
            }
        }

    /**
     * Devuelve a la tienda el estado de un pedido que vino de `pedidos`: se escribe solo el
     * estado (y la fecha de cobro cuando corresponde), sin tocar el resto de la fila.
     */
    suspend fun actualizarEstadoPedido(
        pedidoId: String,
        estado: String,
        cobradoEnIso: String? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (pedidoId.isBlank()) return@withContext Result.success(Unit)
        try {
            supabase.client.postgrest["pedidos"].update(
                buildJsonObject {
                    put("estado", estado)
                    if (cobradoEnIso != null) put("cobrado_en", cobradoEnIso)
                }
            ) {
                filter { eq("id", pedidoId) }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(Exception(CatalogoLogic.translateError(e).userMessage, e))
        }
    }

    private suspend fun buscarProductoPorOrigenId(negocioId: String, origenId: String): ProductoCatalogo? {
        return supabase.client.postgrest["productos"]
            .select {
                filter {
                    eq("negocio_id", negocioId)
                    eq("origen_id", origenId)
                }
                limit(1)
            }
            .decodeList<ProductoCatalogo>()
            .firstOrNull()
    }

    private suspend fun <T> withTimeoutRetries(block: suspend () -> T): T {
        val backoffs = listOf(1000L, 3000L)
        var lastError: Exception? = null
        for (attempt in 0..backoffs.size) {
            try {
                return block()
            } catch (e: Exception) {
                lastError = e
                if (!CatalogoLogic.isTimeoutError(e.message, e) || attempt == backoffs.size) {
                    throw e
                }
                delay(backoffs[attempt])
            }
        }
        throw lastError ?: IllegalStateException("Error desconocido")
    }

    // --- LOGO DE LA TIENDA COMPARTIDO CON LA WEB ---

    /**
     * Publica el logo de la tienda en el negocio del catalogo: lo sube al bucket
     * `catalogo` en la carpeta del dueno y deja la URL publica en `negocios.logo_url`,
     * que es lo que muestran la tienda web y el panel. Requiere la sesion del catalogo.
     */
    suspend fun subirLogoNegocio(negocioId: String, jpegBytes: ByteArray): Result<String> = withContext(Dispatchers.IO) {
        if (negocioId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("La cuenta no tiene tienda creada."))
        }
        if (jpegBytes.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("El logo esta vacio."))
        }
        val uid = supabase.usuarioId()
            ?: return@withContext Result.failure(IllegalStateException(CatalogoError.SessionExpired.userMessage))
        try {
            val epochSec = System.currentTimeMillis() / 1000L
            val path = "$uid/logo-$epochSec.jpg"
            val bucket = supabase.client.storage.from(CATALOGO_BUCKET)
            bucket.upload(path = path, data = jpegBytes) {
                contentType = ContentType.Image.JPEG
                upsert = true
            }
            val publicUrl = bucket.publicUrl(path)
            supabase.client.postgrest["negocios"].update(
                buildJsonObject {
                    put("logo_url", publicUrl)
                }
            ) {
                filter { eq("id", negocioId) }
            }
            prefs.catalogoLogoUrl = publicUrl
            Result.success(publicUrl)
        } catch (e: Exception) {
            Result.failure(Exception(CatalogoLogic.translateError(e).userMessage, e))
        }
    }

    /** Logo publicado en la tienda web del dueno, o null si todavia no tiene. */
    suspend fun leerLogoNegocio(): Result<String?> = withContext(Dispatchers.IO) {
        val uid = supabase.usuarioId()
            ?: return@withContext Result.failure(IllegalStateException(CatalogoError.SessionExpired.userMessage))
        try {
            val list = supabase.client.postgrest["negocios"]
                .select {
                    filter { eq("dueno", uid) }
                    limit(1)
                }
                .decodeList<NegocioCatalogo>()
            Result.success(list.firstOrNull()?.logoUrl?.takeIf { it.isNotBlank() })
        } catch (e: Exception) {
            Result.failure(Exception(CatalogoLogic.translateError(e).userMessage, e))
        }
    }

    // --- PHOTOS (BLOQUE 4 + BLOQUE 12) ---

    suspend fun subirFotoProducto(
        context: Context,
        negocioId: String,
        product: Product,
        croppedBitmap: Bitmap,
        existingRow: ProductoCatalogo?
    ): Result<String> = withContext(Dispatchers.IO) {
        val uid = supabase.usuarioId()
            ?: return@withContext Result.failure(IllegalStateException(CatalogoError.SessionExpired.userMessage))
        val origenId = FirestoreMappers.canonicalProductDocId(product)
        val epochSec = System.currentTimeMillis() / 1000L
        val path = CatalogoLogic.buildPhotoPath(uid, origenId, epochSec)

        try {
            val scaled = if (maxOf(croppedBitmap.width, croppedBitmap.height) > CATALOGO_MAX_PHOTO_PX) {
                val scale = CATALOGO_MAX_PHOTO_PX.toFloat() / maxOf(croppedBitmap.width, croppedBitmap.height).toFloat()
                Bitmap.createScaledBitmap(
                    croppedBitmap,
                    (croppedBitmap.width * scale).toInt().coerceAtLeast(1),
                    (croppedBitmap.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                croppedBitmap
            }
            val bytes = try {
                PurchaseInvoiceOcrScanner.compressBitmapToJpegBytes(
                    bitmap = scaled,
                    quality = CATALOGO_PHOTO_QUALITY,
                    targetMaxBytes = CATALOGO_TARGET_MAX_PHOTO_BYTES
                )
            } finally {
                if (scaled !== croppedBitmap) scaled.recycle()
            }

            markPendingOp(origenId, "foto")
            val bucket = supabase.client.storage.from(CATALOGO_BUCKET)
            bucket.upload(path = path, data = bytes) {
                contentType = ContentType.Image.JPEG
                upsert = false
            }
            val publicUrl = bucket.publicUrl(path)

            if (existingRow != null && existingRow.id.isNotBlank()) {
                val oldUrl = existingRow.fotoUrl
                supabase.client.postgrest["productos"].update(
                    buildJsonObject {
                        put("foto_url", publicUrl)
                    }
                ) {
                    filter { eq("id", existingRow.id) }
                }
                setPendingPhoto(origenId, null)
                deleteOldPhotoIfOwned(oldUrl, uid)
                clearPendingOp(origenId)
                // Refresh Firestore state quietly with new photo timestamp
                val refreshed = listarProductos(negocioId).getOrNull()
                if (refreshed != null) {
                    val slug = prefs.catalogoSlug
                    if (slug.isNotBlank()) {
                        escribirIndiceFirestore(slug, negocioId, refreshed, mapOf(origenId to epochSec))
                    }
                }
            } else {
                // Row doesn't exist yet in Supabase: keep URL pending until "Actualizar catálogo" inserts it
                val previousPending = readPendingPhotos()[origenId]
                setPendingPhoto(origenId, publicUrl)
                deleteOldPhotoIfOwned(previousPending, uid)
                clearPendingOp(origenId)
            }

            Result.success(publicUrl)
        } catch (e: Exception) {
            Result.failure(Exception(CatalogoLogic.translateError(e).userMessage, e))
        }
    }

    suspend fun quitarFotoProducto(
        negocioId: String,
        product: Product,
        existingRow: ProductoCatalogo?
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = supabase.usuarioId()
            ?: return@withContext Result.failure(IllegalStateException(CatalogoError.SessionExpired.userMessage))
        val origenId = FirestoreMappers.canonicalProductDocId(product)
        try {
            val pending = readPendingPhotos()[origenId]
            if (pending != null) {
                setPendingPhoto(origenId, null)
                deleteOldPhotoIfOwned(pending, uid)
            }
            if (existingRow != null && existingRow.id.isNotBlank()) {
                val oldUrl = existingRow.fotoUrl
                supabase.client.postgrest["productos"].update(
                    buildJsonObject {
                        put("foto_url", null as String?)
                    }
                ) {
                    filter { eq("id", existingRow.id) }
                }
                deleteOldPhotoIfOwned(oldUrl, uid)
                val refreshed = listarProductos(negocioId).getOrNull()
                if (refreshed != null && prefs.catalogoSlug.isNotBlank()) {
                    escribirIndiceFirestore(prefs.catalogoSlug, negocioId, refreshed)
                }
            }
            clearPendingOp(origenId)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(Exception(CatalogoLogic.translateError(e).userMessage, e))
        }
    }

    private suspend fun deleteOldPhotoIfOwned(oldUrl: String?, uid: String) {
        val oldPath = CatalogoLogic.extractStoragePathFromPublicUrl(oldUrl, uid) ?: return
        try {
            supabase.client.storage.from(CATALOGO_BUCKET).delete(oldPath)
        } catch (_: Exception) {
            // Best-effort cleanup of replaced image
        }
    }

    suspend fun eliminarProductoDelCatalogo(
        negocioId: String,
        product: Product,
        existingRow: ProductoCatalogo
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val uid = supabase.usuarioId()
            ?: return@withContext Result.failure(IllegalStateException(CatalogoError.SessionExpired.userMessage))
        val origenId = FirestoreMappers.canonicalProductDocId(product)
        try {
            supabase.client.postgrest["productos"].delete {
                filter { eq("id", existingRow.id) }
            }
            deleteOldPhotoIfOwned(existingRow.fotoUrl, uid)
            setPendingPhoto(origenId, null)
            updateDraftEntry(origenId, false, null)
            clearPendingOp(origenId)
            val refreshed = listarProductos(negocioId).getOrNull() ?: emptyList()
            val capReached = if (prefs.catalogoSlug.isNotBlank()) {
                escribirIndiceFirestore(prefs.catalogoSlug, negocioId, refreshed).getOrNull() == false
            } else false
            Result.success(capReached)
        } catch (e: Exception) {
            Result.failure(Exception(CatalogoLogic.translateError(e).userMessage, e))
        }
    }

    // --- ONE-PASS APPLY (BLOQUE 12) ---

    suspend fun aplicarPlanSincronizacion(
        negocio: NegocioCatalogo,
        plan: CatalogoSyncPlan,
        tasaBcv: Double,
        forzarMonedaUsd: Boolean,
        remoteProductsActuales: List<ProductoCatalogo>
    ): CatalogoSyncSummary = withContext(Dispatchers.IO) {
        var subidos = 0
        var quitados = 0
        var vueltos = 0
        var preciosActualizados = 0
        var existenciasActualizadas = 0
        var fotosAplicadas = 0
        var pendientes = 0
        val errores = mutableListOf<String>()
        val photoTimestamps = mutableMapOf<String, Long>()
        var nextOrden = (remoteProductsActuales.maxOfOrNull { it.orden } ?: 0) + 1
        val draft = readDraft().toMutableMap()
        val uid = supabase.usuarioId().orEmpty()

        // 0) Update business rate backup (and USD/auto mode if requested)
        if (forzarMonedaUsd || tasaBcv > 0.0) {
            actualizarMonedaYTasaNegocio(negocio.id, tasaBcv, forzarMonedaUsd)
        }

        // 1) Fotos pendientes para filas que ya existen
        val handledDataUpdate = mutableSetOf<String>()
        for (item in plan.foto) {
            val remote = item.remote ?: continue
            val url = item.pendingPhotoUrl ?: continue
            markPendingOp(item.origenId, "foto")
            try {
                withTimeoutRetries {
                    supabase.client.postgrest["productos"].update(
                        buildJsonObject { put("foto_url", url) }
                    ) {
                        filter { eq("id", remote.id) }
                    }
                }
                deleteOldPhotoIfOwned(remote.fotoUrl, uid)
                setPendingPhoto(item.origenId, null)
                photoTimestamps[item.origenId] = CatalogoLogic.extractPhotoEpochSecondsFromUrl(url)
                clearPendingOp(item.origenId)
                fotosAplicadas++
            } catch (e: Exception) {
                pendientes++
                errores += CatalogoLogic.translateError(e).userMessage
                if (CatalogoLogic.translateError(e).isAuthExpired || CatalogoLogic.translateError(e) is CatalogoError.NotOwnerRls) {
                    return@withContext CatalogoSyncSummary(
                        subidos, quitados, vueltos, preciosActualizados, existenciasActualizadas,
                        fotosAplicadas, pendientes, errores
                    )
                }
            }
        }

        // 2) Altas (re-leer por origen_id antes de insertar para evitar duplicados)
        for (item in plan.subir) {
            markPendingOp(item.origenId, "subir")
            try {
                val existing = withTimeoutRetries { buscarProductoPorOrigenId(negocio.id, item.origenId) }
                if (existing != null) {
                    // Ya existía (creado por otro teléfono): actualizar sin tocar foto_url salvo foto pendiente
                    withTimeoutRetries {
                        supabase.client.postgrest["productos"].update(
                            buildJsonObject {
                                put("nombre", item.product.name.trim().take(200))
                                put("categoria", item.product.category.trim().take(80).ifBlank { "Otros" })
                                put("precio", item.targetPrice)
                                put("existencias", item.targetStock)
                                put("publicado", true)
                                if (!item.pendingPhotoUrl.isNullOrBlank()) {
                                    put("foto_url", item.pendingPhotoUrl)
                                }
                            }
                        ) {
                            filter { eq("id", existing.id) }
                        }
                    }
                    if (!item.pendingPhotoUrl.isNullOrBlank()) {
                        setPendingPhoto(item.origenId, null)
                        fotosAplicadas++
                    }
                    vueltos++
                } else {
                    val insert = ProductoCatalogoInsert(
                        negocioId = negocio.id,
                        nombre = item.product.name.trim().take(200),
                        categoria = item.product.category.trim().take(80).ifBlank { "Otros" },
                        precio = item.targetPrice,
                        existencias = item.targetStock,
                        fotoUrl = item.pendingPhotoUrl,
                        publicado = true,
                        orden = nextOrden++,
                        origenId = item.origenId
                    )
                    withTimeoutRetries {
                        supabase.client.postgrest["productos"].insert(insert)
                    }
                    if (!item.pendingPhotoUrl.isNullOrBlank()) {
                        setPendingPhoto(item.origenId, null)
                        photoTimestamps[item.origenId] = CatalogoLogic.extractPhotoEpochSecondsFromUrl(item.pendingPhotoUrl)
                        fotosAplicadas++
                    }
                    subidos++
                }
                draft.remove(item.origenId)
                handledDataUpdate += item.origenId
                clearPendingOp(item.origenId)
            } catch (e: Exception) {
                pendientes++
                val translated = CatalogoLogic.translateError(e)
                errores += translated.userMessage
                if (translated.isAuthExpired || translated is CatalogoError.NotOwnerRls || translated.isMissingExistenciasColumn) {
                    saveDraft(draft)
                    return@withContext CatalogoSyncSummary(
                        subidos, quitados, vueltos, preciosActualizados, existenciasActualizadas,
                        fotosAplicadas, pendientes, errores
                    )
                }
            }
        }

        // 3) Volver a publicar (publicado = true)
        for (item in plan.volver) {
            val remote = item.remote ?: continue
            markPendingOp(item.origenId, "volver")
            try {
                withTimeoutRetries {
                    supabase.client.postgrest["productos"].update(
                        buildJsonObject {
                            put("nombre", item.product.name.trim().take(200))
                            put("categoria", item.product.category.trim().take(80).ifBlank { "Otros" })
                            put("precio", item.targetPrice)
                            put("existencias", item.targetStock)
                            put("publicado", true)
                            if (!item.pendingPhotoUrl.isNullOrBlank()) {
                                put("foto_url", item.pendingPhotoUrl)
                            }
                        }
                    ) {
                        filter { eq("id", remote.id) }
                    }
                }
                if (!item.pendingPhotoUrl.isNullOrBlank()) {
                    setPendingPhoto(item.origenId, null)
                    fotosAplicadas++
                }
                draft.remove(item.origenId)
                handledDataUpdate += item.origenId
                clearPendingOp(item.origenId)
                vueltos++
            } catch (e: Exception) {
                pendientes++
                val translated = CatalogoLogic.translateError(e)
                errores += translated.userMessage
                if (translated.isAuthExpired || translated is CatalogoError.NotOwnerRls || translated.isMissingExistenciasColumn) {
                    saveDraft(draft)
                    return@withContext CatalogoSyncSummary(
                        subidos, quitados, vueltos, preciosActualizados, existenciasActualizadas,
                        fotosAplicadas, pendientes, errores
                    )
                }
            }
        }

        // 4) Actualizar precio y existencias (una sola escritura por producto)
        val priceByOrigen = plan.precio.associateBy { it.origenId }
        val stockByOrigen = plan.existencias.associateBy { it.origenId }
        val dataOrigenIds = (priceByOrigen.keys + stockByOrigen.keys) - handledDataUpdate
        for (origenId in dataOrigenIds) {
            val priceItem = priceByOrigen[origenId]
            val stockItem = stockByOrigen[origenId]
            val ref = priceItem ?: stockItem ?: continue
            val remote = ref.remote ?: continue
            markPendingOp(origenId, "datos")
            try {
                withTimeoutRetries {
                    supabase.client.postgrest["productos"].update(
                        buildJsonObject {
                            put("nombre", ref.product.name.trim().take(200))
                            put("categoria", ref.product.category.trim().take(80).ifBlank { "Otros" })
                            if (priceItem != null) put("precio", priceItem.targetPrice)
                            if (stockItem != null) put("existencias", stockItem.targetStock)
                        }
                    ) {
                        filter { eq("id", remote.id) }
                    }
                }
                if (priceItem != null) preciosActualizados++
                if (stockItem != null) existenciasActualizadas++
                clearPendingOp(origenId)
            } catch (e: Exception) {
                pendientes++
                val translated = CatalogoLogic.translateError(e)
                errores += translated.userMessage
                if (translated.isAuthExpired || translated is CatalogoError.NotOwnerRls || translated.isMissingExistenciasColumn) {
                    saveDraft(draft)
                    return@withContext CatalogoSyncSummary(
                        subidos, quitados, vueltos, preciosActualizados, existenciasActualizadas,
                        fotosAplicadas, pendientes, errores
                    )
                }
            }
        }

        // 5) Quitar (publicado = false; nunca borra fila ni foto)
        for (item in plan.quitar) {
            val remote = item.remote ?: continue
            markPendingOp(item.origenId, "quitar")
            try {
                withTimeoutRetries {
                    supabase.client.postgrest["productos"].update(
                        buildJsonObject { put("publicado", false) }
                    ) {
                        filter { eq("id", remote.id) }
                    }
                }
                draft.remove(item.origenId)
                clearPendingOp(item.origenId)
                quitados++
            } catch (e: Exception) {
                pendientes++
                errores += CatalogoLogic.translateError(e).userMessage
            }
        }

        saveDraft(draft)

        // 6) Escribir UN solo documento users/{uid}/catalog/state en Firestore
        var capReached = false
        val refreshed = listarProductos(negocio.id).getOrNull()
        if (refreshed != null) {
            val indexRes = escribirIndiceFirestore(negocio.slug, negocio.id, refreshed, photoTimestamps)
            if (indexRes.getOrNull() == false) {
                capReached = true
            }
        }

        CatalogoSyncSummary(
            subidos = subidos,
            quitados = quitados,
            vueltos = vueltos,
            preciosActualizados = preciosActualizados,
            existenciasActualizadas = existenciasActualizadas,
            fotosAplicadas = fotosAplicadas,
            pendientes = pendientes,
            errores = errores,
            indiceTopeAlcanzado = capReached
        )
    }

    // --- FIRESTORE COMPACT INDEX (BLOQUE 5) ---

    suspend fun escribirIndiceFirestore(
        slug: String,
        negocioId: String,
        remoteProducts: List<ProductoCatalogo>,
        photoTimestamps: Map<String, Long> = emptyMap()
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val fbUid = FirebaseAuth.getInstance().currentUser?.uid
            ?: return@withContext Result.failure(IllegalStateException("Inicia sesión con Google para guardar el índice en Firestore."))
        val pubMap = CatalogoLogic.buildCatalogStatePubMap(remoteProducts, photoTimestamps)
            ?: return@withContext Result.success(false) // Tope de 400 entradas alcanzado

        return@withContext try {
            val docRef = FirebaseFirestore.getInstance()
                .collection("users")
                .document(fbUid)
                .collection("catalog")
                .document("state")
            val snap = docRef.get().await()
            if (!snap.exists()) {
                docRef.set(
                    mapOf(
                        "v" to 1,
                        "slug" to slug.take(80),
                        "negocioId" to negocioId.take(64),
                        "pub" to pubMap,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.update(
                    mapOf(
                        "v" to 1,
                        "slug" to slug.take(80),
                        "negocioId" to negocioId.take(64),
                        "pub" to pubMap,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(true)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun asegurarIndiceFirestore(negocio: NegocioCatalogo, remoteProducts: List<ProductoCatalogo>): Result<Boolean> =
        withContext(Dispatchers.IO) {
            val fbUid = FirebaseAuth.getInstance().currentUser?.uid ?: return@withContext Result.success(true)
            return@withContext try {
                val docRef = FirebaseFirestore.getInstance()
                    .collection("users")
                    .document(fbUid)
                    .collection("catalog")
                    .document("state")
                val snap = docRef.get().await()
                val existingSlug = snap.getString("slug")
                val existingNegocioId = snap.getString("negocioId")
                if (!snap.exists() || existingSlug != negocio.slug || existingNegocioId != negocio.id) {
                    escribirIndiceFirestore(negocio.slug, negocio.id, remoteProducts)
                } else {
                    Result.success(true)
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    // --- CONNECTION TEST (BLOQUE 8.4f) ---

    suspend fun probarConexion(negocioId: String): Result<String> = withContext(Dispatchers.IO) {
        val uid = supabase.usuarioId()
            ?: return@withContext Result.failure(IllegalStateException(CatalogoError.SessionExpired.userMessage))
        try {
            // 1. select a productos
            supabase.client.postgrest["productos"]
                .select {
                    filter { eq("negocio_id", negocioId) }
                    limit(1)
                }
                .decodeList<ProductoCatalogo>()

            // 2. subida de prueba de 1 KB que se borra enseguida
            val probePath = "$uid/probe-${System.currentTimeMillis() / 1000L}.jpg"
            val probeBytes = ByteArray(1024) { 0x00 }
            val bucket = supabase.client.storage.from(CATALOGO_BUCKET)
            bucket.upload(path = probePath, data = probeBytes) {
                contentType = ContentType.Image.JPEG
                upsert = true
            }
            bucket.delete(probePath)
            Result.success("Conexión exitosa: lectura en productos y subida de 1 KB en Storage verificadas.")
        } catch (e: Exception) {
            Result.failure(Exception(CatalogoLogic.translateError(e).userMessage, e))
        }
    }

    fun decodeOrientedBitmapForCrop(context: Context, uri: Uri): Bitmap? =
        PurchaseInvoiceOcrScanner.decodeOrientedBitmap(context, uri, maxDim = CATALOGO_MAX_PHOTO_PX * 2)

    private fun currentIsoDate(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
}
