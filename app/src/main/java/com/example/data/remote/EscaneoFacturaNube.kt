package com.example.data.remote

import com.example.BuildConfig
import com.example.data.repository.InvoiceExtractionResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Lectura de facturas en la nube.
 *
 * La app manda solo la foto; la funcion de Supabase guarda la clave de Gemini, la manda al
 * modelo y devuelve el mismo JSON organizado que antes se armaba en el telefono.
 * Sin internet o sin sesion no hay lectura: el escaneo avisa en pantalla, no falla en silencio.
 */
object EscaneoFacturaNube {

    private const val RUTA = "/functions/v1/escaneo-factura"

    /** Error del que se puede decir si fue por falta de conexion o por otra cosa. */
    class ErrorNube(mensaje: String, val sinConexion: Boolean) : Exception(mensaje)

    private val cliente: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    private val tipoJson = "application/json; charset=utf-8".toMediaType()

    fun estaConfigurado(): Boolean = BuildConfig.SUPABASE_URL.trim().startsWith("https://")

    suspend fun leerFactura(
        accessToken: String,
        imageBase64: String,
        suppliersSummary: String,
        catalogSummary: String
    ): Result<InvoiceExtractionResponse> = withContext(Dispatchers.IO) {
        if (!estaConfigurado()) {
            return@withContext Result.failure(
                ErrorNube("Esta compilación no tiene la nube configurada, así que no puede leer facturas.", sinConexion = false)
            )
        }
        if (accessToken.isBlank()) {
            return@withContext Result.failure(
                ErrorNube("No hay sesión del negocio. Entra con el correo y la clave para leer facturas.", sinConexion = true)
            )
        }
        if (imageBase64.isBlank()) {
            return@withContext Result.failure(
                ErrorNube("La foto llegó vacía. Tómala otra vez.", sinConexion = false)
            )
        }

        val cuerpo = JSONObject().apply {
            put("imageBase64", imageBase64)
            put("mimeType", "image/jpeg")
            put("suppliersSummary", suppliersSummary)
            put("catalogSummary", catalogSummary)
        }.toString()

        val url = BuildConfig.SUPABASE_URL.trim().trimEnd('/') + RUTA
        val peticion = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer $accessToken")
            .addHeader("apikey", BuildConfig.SUPABASE_KEY.trim())
            .post(cuerpo.toRequestBody(tipoJson))
            .build()

        try {
            cliente.newCall(peticion).execute().use { respuesta ->
                val texto = respuesta.body?.string().orEmpty()
                if (!respuesta.isSuccessful) {
                    val mensaje = runCatching {
                        JSONObject(texto).optString("error").takeIf { it.isNotBlank() }
                    }.getOrNull()
                    val sinConexion = respuesta.code == 401 || respuesta.code == 403
                    return@withContext Result.failure(
                        ErrorNube(
                            mensaje ?: when (respuesta.code) {
                                401 -> "La sesión venció. Entra de nuevo con el correo del negocio."
                                403 -> "Tu licencia no permite leer facturas en la nube."
                                else -> "La nube no pudo leer la factura (código ${respuesta.code})."
                            },
                            sinConexion = sinConexion
                        )
                    )
                }
                val objeto = runCatching { JSONObject(texto) }.getOrNull()
                val jsonText = objeto?.optString("jsonText").orEmpty()
                if (jsonText.isBlank()) {
                    return@withContext Result.failure(
                        ErrorNube("La nube respondió sin renglones para esta factura.", sinConexion = false)
                    )
                }
                val finishReason = objeto?.optString("finishReason")?.takeIf { it.isNotBlank() && it != "null" }
                Result.success(InvoiceExtractionResponse(jsonText = jsonText, finishReason = finishReason))
            }
        } catch (e: IOException) {
            Result.failure(
                ErrorNube(
                    "Sin conexión con la nube. La lectura de facturas se hace en línea: revisa el internet y vuelve a intentar.",
                    sinConexion = true
                )
            )
        } catch (e: Exception) {
            Result.failure(ErrorNube(e.localizedMessage ?: "No se pudo leer la factura en la nube.", sinConexion = false))
        }
    }
}
