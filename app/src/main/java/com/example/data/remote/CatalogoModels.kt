package com.example.data.remote

import com.example.data.local.Product
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.Normalizer
import java.util.Locale
import kotlin.random.Random

const val CATALOGO_BASE_URL = "https://tienda.smart286.store/index.html"
const val CATALOGO_BUCKET = "catalogo"
const val CATALOGO_FIRESTORE_MAX_ENTRIES = 400
const val CATALOGO_MAX_PHOTO_PX = 1024
const val CATALOGO_PHOTO_QUALITY = 85
const val CATALOGO_TARGET_MAX_PHOTO_BYTES = 400 * 1024

@Serializable
data class NegocioCatalogo(
    val id: String,
    val dueno: String? = null,
    val slug: String,
    val nombre: String,
    val lema: String? = null,
    @SerialName("logo_url") val logoUrl: String? = null,
    val whatsapp: String? = null,
    val moneda: String = "USD",
    val tasa: Double? = null,
    @SerialName("tasa_modo") val tasaModo: String = "auto",
    @SerialName("tasa_fecha") val tasaFecha: String? = null,
    @SerialName("tasa_fuente") val tasaFuente: String? = null,
    @SerialName("mostrar_usd") val mostrarUsd: Boolean = true,
    val publicado: Boolean = false
)

@Serializable
data class ProductoCatalogo(
    val id: String = "",
    @SerialName("negocio_id") val negocioId: String,
    val nombre: String,
    val categoria: String = "Otros",
    val precio: Double = 0.0,
    @SerialName("existencias") val existencias: Double? = null,
    @SerialName("foto_url") val fotoUrl: String? = null,
    val publicado: Boolean = true,
    val orden: Int = 0,
    @SerialName("origen_id") val origenId: String? = null
)

/**
 * Una linea del pedido de la tienda publica. La tienda arma cada linea asi
 * (tienda.smart286.store/assets/app.js): {origen_id, producto_id, variante_id, nombre, cantidad, precio},
 * con el precio unitario en USD.
 */
@Serializable
data class LineaPedidoCatalogo(
    @SerialName("origen_id") val origenId: String? = null,
    @SerialName("producto_id") val productoId: String? = null,
    @SerialName("variante_id") val varianteId: String? = null,
    val nombre: String = "",
    val cantidad: Double = 0.0,
    val precio: Double = 0.0
)

private val jsonPedido = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

/**
 * Pedido hecho desde la tienda publica (tabla `pedidos`).
 * `detalle` es el jsonb con las lineas. Se lee como JsonElement a proposito: hay filas viejas
 * que lo guardaron como objeto en vez de lista, y asi una fila rara no tumba el pedido entero.
 */
@Serializable
data class PedidoCatalogo(
    val id: String = "",
    @SerialName("negocio_id") val negocioId: String = "",
    val detalle: JsonElement? = null,
    val total: Double = 0.0,
    val nota: String? = null,
    val estado: String = "pendiente",
    val creado: String? = null,
    val telefono: String? = null,
    val nombre: String? = null,
    val cedula: String? = null,
    @SerialName("metodo_pago") val metodoPago: String? = null,
    val correo: String? = null,
    @SerialName("descuento_usd") val descuentoUsd: Double? = null,
    @SerialName("descuento_pct") val descuentoPct: Double? = null,
    /** 'confirmado' cuando el banco ya confirmo el pago movil. */
    @SerialName("pago_estado") val pagoEstado: String? = null,
    @SerialName("pago_referencia") val pagoReferencia: String? = null,
    @SerialName("pago_banco_origen") val pagoBancoOrigen: String? = null,
    @SerialName("pago_mensaje") val pagoMensaje: String? = null
) {
    /** Lineas del pedido, tolerando lista u objeto y filas que no se puedan leer. */
    fun lineasDetalle(): List<LineaPedidoCatalogo> {
        val el = detalle ?: return emptyList()
        val arr = when (el) {
            is JsonArray -> el
            is JsonObject -> (el["lineas"] as? JsonArray) ?: (el["items"] as? JsonArray) ?: JsonArray(emptyList())
            else -> return emptyList()
        }
        return arr.mapNotNull { item ->
            runCatching { jsonPedido.decodeFromJsonElement(LineaPedidoCatalogo.serializer(), item) }.getOrNull()
        }
    }
}

@Serializable
data class ProductoCatalogoInsert(
    @SerialName("negocio_id") val negocioId: String,
    val nombre: String,
    val categoria: String,
    val precio: Double,
    @SerialName("existencias") val existencias: Double? = null,
    @SerialName("foto_url") val fotoUrl: String? = null,
    val publicado: Boolean = true,
    val orden: Int = 0,
    @SerialName("origen_id") val origenId: String
)

@Serializable
data class NegocioCatalogoInsert(
    val dueno: String,
    val slug: String,
    val nombre: String,
    val whatsapp: String? = null,
    val moneda: String = "USD",
    @SerialName("mostrar_usd") val mostrarUsd: Boolean = true,
    @SerialName("tasa_modo") val tasaModo: String = "auto",
    val tasa: Double? = null,
    @SerialName("tasa_fecha") val tasaFecha: String? = null,
    @SerialName("tasa_fuente") val tasaFuente: String? = null,
    val publicado: Boolean = false
)

@Serializable
data class CatalogoPendingOp(
    val op: String,
    val ts: Long
)

@Serializable
data class CatalogoPubEntry(
    val p: Boolean,
    val f: Long,
    val s: Int
)

data class CatalogoPlanItem(
    val product: Product,
    val origenId: String,
    val remote: ProductoCatalogo? = null,
    val targetPrice: Double = 0.0,
    val targetStock: Double = 0.0,
    val pendingPhotoUrl: String? = null
)

data class CatalogoSyncPlan(
    val subir: List<CatalogoPlanItem> = emptyList(),
    val quitar: List<CatalogoPlanItem> = emptyList(),
    val volver: List<CatalogoPlanItem> = emptyList(),
    val precio: List<CatalogoPlanItem> = emptyList(),
    val existencias: List<CatalogoPlanItem> = emptyList(),
    val foto: List<CatalogoPlanItem> = emptyList()
) {
    val totalOperations: Int
        get() = subir.size + quitar.size + volver.size + precio.size + existencias.size + foto.size

    val isEmpty: Boolean
        get() = totalOperations == 0
}

data class CatalogoSyncSummary(
    val subidos: Int = 0,
    val quitados: Int = 0,
    val vueltos: Int = 0,
    val preciosActualizados: Int = 0,
    val existenciasActualizadas: Int = 0,
    val fotosAplicadas: Int = 0,
    val pendientes: Int = 0,
    val errores: List<String> = emptyList(),
    val indiceTopeAlcanzado: Boolean = false
) {
    fun toUserMessage(): String {
        val parts = buildList {
            if (subidos > 0) add("$subidos subido(s)")
            if (vueltos > 0) add("$vueltos reactivado(s)")
            if (preciosActualizados > 0) add("$preciosActualizados precio(s)")
            if (existenciasActualizadas > 0) add("$existenciasActualizadas existencia(s)")
            if (fotosAplicadas > 0) add("$fotosAplicadas foto(s)")
            if (quitados > 0) add("$quitados quitado(s)")
        }
        val base = if (parts.isEmpty()) "Sin cambios por aplicar." else "Hecho: ${parts.joinToString(", ")}."
        val pendingText = if (pendientes > 0) " Pendientes: $pendientes." else ""
        val capText = if (indiceTopeAlcanzado) " El índice de Firestore llegó a su tope; el catálogo sigue en Supabase." else ""
        val errText = if (errores.isNotEmpty()) " Error: ${errores.first()}" else ""
        return base + pendingText + capText + errText
    }
}

sealed class CatalogoError(val userMessage: String, val isAuthExpired: Boolean = false, val isMissingExistenciasColumn: Boolean = false) {
    data object NotOwnerRls : CatalogoError(
        "Esta cuenta no es la dueña del catálogo. Entra con la cuenta del panel del catálogo."
    )
    data object SessionExpired : CatalogoError(
        "Tu sesión del catálogo venció. Vuelve a iniciar sesión.",
        isAuthExpired = true
    )
    data object Offline : CatalogoError(
        "Sin conexión: no se puede publicar ahora"
    )
    data object MissingExistenciasColumn : CatalogoError(
        "Falta la columna existencias en Supabase. Corre el SQL del paso 12.1",
        isMissingExistenciasColumn = true
    )
    data class Generic(val detail: String) : CatalogoError(detail)
}

object CatalogoLogic {

    private val SLUG_CHARS = "abcdefghijklmnopqrstuvwxyz0123456789"

    fun publicCatalogUrl(slug: String): String = "$CATALOGO_BASE_URL?t=${slug.trim()}"

    fun randomSlugSuffix(length: Int = 4, random: Random = Random.Default): String {
        return buildString(length) {
            repeat(length) {
                append(SLUG_CHARS[random.nextInt(SLUG_CHARS.length)])
            }
        }
    }

    fun generateSlug(storeName: String, suffix: String = randomSlugSuffix(4)): String {
        val normalized = Normalizer.normalize(storeName.trim(), Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(40)
            .trim('-')
            .ifBlank { "mi-tienda" }
        val cleanSuffix = suffix.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }.take(8).ifBlank { "0000" }
        return "$normalized-$cleanSuffix"
    }

    fun normalizeOrigenIdForFilename(origenId: String): String {
        val clean = origenId.trim().replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_')
            .take(80)
        return clean.ifBlank { "item" }
    }

    fun buildPhotoPath(uid: String, origenId: String, epochSeconds: Long): String {
        val norm = normalizeOrigenIdForFilename(origenId)
        return "${uid.trim()}/p-$norm-$epochSeconds.jpg"
    }

    fun extractStoragePathFromPublicUrl(url: String?, uid: String): String? {
        if (url.isNullOrBlank() || uid.isBlank()) return null
        val marker = "/object/public/$CATALOGO_BUCKET/"
        val idx = url.indexOf(marker)
        if (idx < 0) return null
        val path = url.substring(idx + marker.length).substringBefore("?").trim()
        return if (path.startsWith("${uid.trim()}/") && path.length > uid.trim().length + 1) {
            path
        } else {
            null
        }
    }

    fun extractPhotoEpochSecondsFromUrl(url: String?): Long {
        if (url.isNullOrBlank()) return 0L
        val match = Regex("-(\\d{9,12})\\.jpg(?:\\?.*)?$").find(url)
        return match?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
    }

    fun round2(value: Double): Double {
        if (value.isNaN() || value.isInfinite()) return 0.0
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()
    }

    fun round3(value: Double): Double {
        if (value.isNaN() || value.isInfinite()) return 0.0
        return BigDecimal.valueOf(value).setScale(3, RoundingMode.HALF_UP).toDouble()
    }

    fun pricesDiffer(remotePrice: Double, localTargetPrice: Double): Boolean {
        return kotlin.math.abs(round2(remotePrice) - round2(localTargetPrice)) > 0.001
    }

    fun stocksDiffer(remoteStock: Double?, localStock: Double): Boolean {
        if (remoteStock == null) return true
        return kotlin.math.abs(round3(remoteStock) - round3(localStock)) > 0.0001
    }

    fun isPublishableProduct(product: Product): Boolean = !product.isRecipe && !product.isCombo

    fun computeTargetPrice(product: Product, convertToVesRate: Double?): Double {
        val raw = if (convertToVesRate != null && convertToVesRate > 0.0) {
            product.priceUsd * convertToVesRate
        } else {
            product.priceUsd
        }
        return round2(raw.coerceAtLeast(0.0))
    }

    fun buildSyncPlan(
        products: List<Product>,
        remoteProducts: List<ProductoCatalogo>,
        draft: Map<String, Boolean>,
        pendingPhotos: Map<String, String>,
        convertToVesRate: Double? = null
    ): CatalogoSyncPlan {
        val remoteByOrigen = remoteProducts
            .filter { !it.origenId.isNullOrBlank() }
            .associateBy { it.origenId!!.trim() }

        val subir = mutableListOf<CatalogoPlanItem>()
        val quitar = mutableListOf<CatalogoPlanItem>()
        val volver = mutableListOf<CatalogoPlanItem>()
        val precio = mutableListOf<CatalogoPlanItem>()
        val existencias = mutableListOf<CatalogoPlanItem>()
        val foto = mutableListOf<CatalogoPlanItem>()

        for (product in products) {
            if (!isPublishableProduct(product)) continue
            val origenId = FirestoreMappers.canonicalProductDocId(product)
            val remote = remoteByOrigen[origenId]
            val targetPrice = computeTargetPrice(product, convertToVesRate)
            val targetStock = round3(product.stock.coerceAtLeast(0.0))
            val pendingPhoto = pendingPhotos[origenId]?.takeIf { it.isNotBlank() }
            val draftState = draft[origenId]

            if (remote == null) {
                if (draftState == true) {
                    subir += CatalogoPlanItem(
                        product = product,
                        origenId = origenId,
                        remote = null,
                        targetPrice = targetPrice,
                        targetStock = targetStock,
                        pendingPhotoUrl = pendingPhoto
                    )
                }
                continue
            }

            val willBePublished = draftState ?: remote.publicado
            if (remote.publicado && draftState == false) {
                quitar += CatalogoPlanItem(product, origenId, remote, targetPrice, targetStock)
                continue
            }
            if (!remote.publicado && draftState == true) {
                volver += CatalogoPlanItem(product, origenId, remote, targetPrice, targetStock, pendingPhoto)
            }

            if (willBePublished) {
                if (pricesDiffer(remote.precio, targetPrice)) {
                    precio += CatalogoPlanItem(product, origenId, remote, targetPrice, targetStock)
                }
                if (stocksDiffer(remote.existencias, targetStock)) {
                    existencias += CatalogoPlanItem(product, origenId, remote, targetPrice, targetStock)
                }
                if (pendingPhoto != null && pendingPhoto != remote.fotoUrl) {
                    foto += CatalogoPlanItem(product, origenId, remote, targetPrice, targetStock, pendingPhoto)
                }
            }
        }

        return CatalogoSyncPlan(
            subir = subir,
            quitar = quitar,
            volver = volver,
            precio = precio,
            existencias = existencias,
            foto = foto
        )
    }

    /**
     * Builds the compact `pub` map for Firestore `users/{uid}/catalog/state`.
     * Returns null when exceeding [CATALOGO_FIRESTORE_MAX_ENTRIES] (400).
     */
    fun buildCatalogStatePubMap(
        remoteProducts: List<ProductoCatalogo>,
        photoTimestamps: Map<String, Long> = emptyMap()
    ): Map<String, Map<String, Any>>? {
        val withOrigen = remoteProducts.filter { !it.origenId.isNullOrBlank() }
        if (withOrigen.size > CATALOGO_FIRESTORE_MAX_ENTRIES) {
            return null
        }
        val result = linkedMapOf<String, Map<String, Any>>()
        for (item in withOrigen.sortedBy { it.orden }) {
            val key = item.origenId!!.trim()
            val tsFromOverride = photoTimestamps[key]
            val photoTs = when {
                item.fotoUrl.isNullOrBlank() -> 0L
                tsFromOverride != null && tsFromOverride > 0L -> tsFromOverride
                else -> extractPhotoEpochSecondsFromUrl(item.fotoUrl)
            }
            result[key] = mapOf(
                "p" to item.publicado,
                "f" to photoTs,
                "s" to item.orden
            )
        }
        return result
    }

    fun isTimeoutError(rawMessage: String?, throwable: Throwable? = null): Boolean {
        if (throwable is java.net.SocketTimeoutException) return true
        val msg = (rawMessage ?: throwable?.message).orEmpty().lowercase(Locale.ROOT)
        return msg.contains("timeout") || msg.contains("timed out")
    }

    fun translateError(throwable: Throwable): CatalogoError = translateError(throwable.message, throwable)

    fun translateError(rawMessage: String?, throwable: Throwable? = null): CatalogoError {
        val lower = (rawMessage ?: throwable?.message).orEmpty().lowercase(Locale.ROOT)
        return when {
            lower.contains("42703") || (lower.contains("existencias") && lower.contains("does not exist")) ||
                (lower.contains("column") && lower.contains("existencias")) -> {
                CatalogoError.MissingExistenciasColumn
            }
            lower.contains("42501") || lower.contains("row-level security") || lower.contains("violates row-level") -> {
                CatalogoError.NotOwnerRls
            }
            lower.contains("401") || lower.contains("jwt expired") || lower.contains("invalid jwt") ||
                lower.contains("not authenticated") || lower.contains("sesión vencida") -> {
                CatalogoError.SessionExpired
            }
            throwable is java.net.UnknownHostException ||
                throwable is java.net.ConnectException ||
                throwable is java.net.SocketTimeoutException ||
                lower.contains("unable to resolve host") ||
                lower.contains("failed to connect") ||
                lower.contains("network is unreachable") ||
                lower.contains("no address associated") -> {
                CatalogoError.Offline
            }
            lower.contains("invalid login credentials") -> {
                CatalogoError.Generic("Correo o contraseña incorrectos.")
            }
            lower.contains("email not confirmed") -> {
                CatalogoError.Generic("Debes confirmar el correo de esta cuenta antes de entrar.")
            }
            else -> {
                val clean = (rawMessage ?: throwable?.localizedMessage)?.trim()?.take(180)
                CatalogoError.Generic(clean?.takeIf { it.isNotBlank() } ?: "Error al comunicar con el catálogo.")
            }
        }
    }
}
