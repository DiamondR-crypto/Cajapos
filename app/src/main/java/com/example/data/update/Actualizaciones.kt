package com.example.data.update

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Busca si hay una version nueva de la app publicada en GitHub.
 *
 * Mira el release `apk-latest` del repositorio, que es el que se reemplaza en cada publicacion, y
 * compara la fecha en que se publico con la fecha en que se instalo esta copia de la app. Si la
 * publicacion es mas nueva, hay version nueva.
 *
 * Nunca decide nada si la consulta falla: devuelve `consultado = false` y la app sigue trabajando.
 */
object Actualizaciones {

    const val REPO = "DiamondR-crypto/Cajapos"
    private const val URL_ULTIMA = "https://api.github.com/repos/$REPO/releases/tags/apk-latest"

    /** Descarga del APK publicado. Es la misma que se usa hoy para el release apk-latest. */
    const val URL_DESCARGA = "https://github.com/$REPO/releases/download/apk-latest/SmartPOS286.apk"

    /** Margen para no avisar por una diferencia de segundos entre instalar y publicar. */
    private const val TOLERANCIA_MS = 5L * 60L * 1000L

    data class Estado(
        val consultado: Boolean,
        val hayNueva: Boolean,
        val fechaPublicadaMs: Long? = null,
        val fechaInstaladaMs: Long? = null,
        val detalle: String = ""
    )

    @Serializable
    private data class Activo(val name: String = "", val updated_at: String? = null)

    @Serializable
    private data class Publicacion(
        val tag_name: String = "",
        val published_at: String? = null,
        val updated_at: String? = null,
        val body: String? = null,
        val assets: List<Activo> = emptyList()
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val cliente = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()

    /** Fecha de instalacion de esta copia, en milisegundos. */
    fun fechaInstalacion(context: Context): Long? = try {
        context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
    } catch (_: PackageManager.NameNotFoundException) {
        null
    } catch (_: Exception) {
        null
    }

    /** Fecha de la ultima publicacion: la mas nueva entre el release y su archivo. */
    private fun fechaDePublicacion(publicacion: Publicacion): Long? {
        val fechas = mutableListOf<Long>()
        parsearIso(publicacion.published_at)?.let { fechas.add(it) }
        parsearIso(publicacion.updated_at)?.let { fechas.add(it) }
        publicacion.assets.forEach { activo -> parsearIso(activo.updated_at)?.let { fechas.add(it) } }
        return fechas.maxOrNull()
    }

    private fun parsearIso(valor: String?): Long? {
        val limpio = valor?.trim().orEmpty()
        if (limpio.isBlank()) return null
        return try {
            val formato = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            formato.timeZone = TimeZone.getTimeZone("UTC")
            formato.parse(limpio)?.time
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Consulta si hay una version nueva. Devuelve [Estado.consultado] en false cuando no se pudo
     * consultar (sin red, servidor caido, respuesta rara): en ese caso la app no avisa ni bloquea.
     */
    suspend fun consultar(context: Context): Estado = withContext(Dispatchers.IO) {
        val instalada = fechaInstalacion(context)
        try {
            val pedido = Request.Builder()
                .url(URL_ULTIMA)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "NOMA-Suite")
                .build()
            cliente.newCall(pedido).execute().use { respuesta ->
                if (!respuesta.isSuccessful) {
                    return@withContext Estado(
                        consultado = false,
                        hayNueva = false,
                        fechaInstaladaMs = instalada,
                        detalle = "El servidor respondio ${respuesta.code}."
                    )
                }
                val cuerpo = respuesta.body?.string().orEmpty()
                val publicacion = json.decodeFromString<Publicacion>(cuerpo)
                val publicada = fechaDePublicacion(publicacion)
                val hay = publicada != null && instalada != null && publicada > instalada + TOLERANCIA_MS
                Estado(
                    consultado = true,
                    hayNueva = hay,
                    fechaPublicadaMs = publicada,
                    fechaInstaladaMs = instalada,
                    detalle = if (hay) {
                        "Hay una version nueva publicada."
                    } else {
                        "La app esta al dia."
                    }
                )
            }
        } catch (e: Exception) {
            Estado(
                consultado = false,
                hayNueva = false,
                fechaInstaladaMs = instalada,
                detalle = "No se pudo consultar: ${e.message ?: "sin conexion"}."
            )
        }
    }
}
