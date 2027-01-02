package com.example.data.repository

import android.util.Log
import com.example.data.local.PreferencesManager
import com.example.data.remote.PagoMovilApi
import com.example.data.remote.PagoMovilConsulta
import com.example.data.remote.PagoMovilRespuesta
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Verificacion opcional de pagos moviles contra el API de Conciliacion del BDV.
 *
 * El cliente carga su propio endpoint y su API key en Ajustes. Si no esta
 * configurado, la app no consulta nada y la venta sigue como siempre.
 *
 * Nota del manual: el ambiente de calidad figura como http://IP:444, pero el
 * servidor responde por https en ese mismo puerto. Por eso, si el pedido no
 * llega con el esquema configurado, se reintenta una vez con el otro esquema.
 */
class PagoMovilRepository(private val prefs: PreferencesManager) {

    enum class Estado { APROBADO, NO_ENCONTRADO, DATOS_INCOMPLETOS, ERROR, SIN_CONEXION }

    data class Resultado(
        val estado: Estado,
        val mensaje: String,
        val codigo: Int? = null,
        val monto: String? = null,
        val motivo: String? = null,
        val verificado: Boolean = estado == Estado.APROBADO
    ) {
        val aprobado: Boolean get() = estado == Estado.APROBADO
    }

    private val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()

    private fun servicio(): PagoMovilApi = Retrofit.Builder()
        .baseUrl("https://pago-movil.local/")
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .client(
            okhttp3.OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .build()
        )
        .build()
        .create(PagoMovilApi::class.java)

    /** Que falta configurar, o null si esta todo. */
    fun faltaConfiguracion(): String? = when {
        !prefs.isPagoMovilVerificacionEnabled -> "La verificacion de pago movil esta desactivada en Ajustes."
        prefs.pagoMovilEndpoint.isBlank() -> "Falta el endpoint de la API de pago movil en Ajustes."
        !prefs.pagoMovilEndpoint.trim().startsWith("http", ignoreCase = true) ->
            "El endpoint de pago movil tiene que empezar con http:// o https://."
        prefs.pagoMovilApiKey.isBlank() -> "Falta la API key de pago movil en Ajustes."
        prefs.pagoMovilTelefonoDestino.isBlank() -> "Falta el telefono destino (el del comercio) en Ajustes."
        prefs.pagoMovilBanco.isBlank() -> "Falta el codigo de banco de origen en Ajustes."
        else -> null
    }

    fun configurado(): Boolean = prefs.isPagoMovilVerificacionEnabled && faltaConfiguracion() == null

    /** Datos de ejemplo del manual, para el boton de probar conexion. */
    fun consultaDePrueba(): PagoMovilConsulta = PagoMovilConsulta(
        cedulaPagador = "V27037606",
        telefonoPagador = "04127141363",
        telefonoDestino = "04127141363",
        referencia = "123112313",
        fechaPago = fechaDeHoy(),
        importe = "120.00",
        bancoOrigen = "0102"
    )

    fun fechaDeHoy(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    companion object {
        /* El banco pide los campos tal cual el manual: cedula V27037606 (letra y numeros),
           telefonos y referencia solo digitos, y el importe con punto y dos decimales.
           Si algo se pego con puntos, guiones o espacios, se limpia aca antes de enviar. */
        fun soloDigitos(valor: String): String = valor.replace("[^0-9]".toRegex(), "")

        fun cedulaLimpia(valor: String): String {
            val limpio = valor.uppercase().replace("[^A-Z0-9]".toRegex(), "")
            return if (limpio.isEmpty()) "" else if (limpio.first().isDigit()) "V$limpio" else limpio
        }

        fun importeDosDecimales(valor: Double): String = String.format(Locale.US, "%.2f", valor)

        /** Deja la consulta como la pide el manual; null si falta algun dato obligatorio. */
        fun normalizar(consulta: PagoMovilConsulta): PagoMovilConsulta? {
            val cedula = cedulaLimpia(consulta.cedulaPagador)
            val telPagador = soloDigitos(consulta.telefonoPagador)
            val telDestino = soloDigitos(consulta.telefonoDestino)
            val referencia = soloDigitos(consulta.referencia)
            val banco = soloDigitos(consulta.bancoOrigen)
            val importe = importeDosDecimales(consulta.importe.replace(",", ".").toDoubleOrNull() ?: 0.0)
            val fecha = consulta.fechaPago.trim()
            if (cedula.length < 7 || telPagador.length < 10 || telDestino.length < 10 ||
                referencia.isEmpty() || banco.length != 4 || fecha.isEmpty()
            ) return null
            return consulta.copy(
                cedulaPagador = cedula,
                telefonoPagador = telPagador,
                telefonoDestino = telDestino,
                referencia = referencia,
                importe = importe,
                bancoOrigen = banco
            )
        }

        /** Traduce la respuesta del banco. 1010 significa dos cosas distintas en el manual. */
        fun interpretar(http: Int, cuerpo: PagoMovilRespuesta?, errorBody: String?): Resultado {
            val code = cuerpo?.code
            val mensaje = cuerpo?.message.orEmpty().ifBlank { errorBody.orEmpty().take(300) }
            return when {
                code == 1000 -> Resultado(
                    Estado.APROBADO,
                    mensaje.ifBlank { "Pago movil confirmado por el banco." },
                    codigo = code,
                    monto = cuerpo?.data?.amount,
                    motivo = cuerpo?.data?.reason
                )
                // El manual usa 1010 para dos casos: el pago no existe o falto un dato
                // obligatorio. Si el mensaje habla de datos mandatorios, el problema es
                // del formulario, no del pago.
                code == 1010 && mensaje.contains("mandatorio", ignoreCase = true) -> Resultado(
                    Estado.DATOS_INCOMPLETOS,
                    "El banco respondio que faltan datos obligatorios: $mensaje",
                    codigo = code
                )
                code == 1010 -> Resultado(
                    Estado.NO_ENCONTRADO,
                    mensaje.ifBlank { "El banco no encontro ese pago movil." },
                    codigo = code
                )
                code != null -> Resultado(Estado.ERROR, "El banco respondio codigo $code: $mensaje", codigo = code)
                http == 401 -> Resultado(Estado.ERROR, "La API key fue rechazada: $mensaje")
                http >= 400 -> Resultado(Estado.ERROR, "El banco rechazo la consulta (HTTP $http): $mensaje")
                else -> Resultado(Estado.ERROR, mensaje.ifBlank { "Respuesta inesperada del banco (HTTP $http)." })
            }
        }
    }

    /** Deja el importe con punto decimal y dos decimales, como pide el manual. */
    fun formatearImporte(valor: Double): String = importeDosDecimales(valor)

    suspend fun verificar(consultaOriginal: PagoMovilConsulta): Resultado = withContext(Dispatchers.IO) {
        val endpoint = prefs.pagoMovilEndpoint.trim()
        val apiKey = prefs.pagoMovilApiKey.trim()
        if (endpoint.isBlank() || apiKey.isBlank()) {
            return@withContext Resultado(Estado.ERROR, "Falta configurar el endpoint o la API key de pago movil.")
        }
        val consulta = normalizar(consultaOriginal)
            ?: return@withContext Resultado(
                Estado.DATOS_INCOMPLETOS,
                "Faltan datos para consultar: cedula, telefono del pagador, telefono destino, referencia, fecha, importe y banco de origen."
            )

        val intentos = listOf(endpoint, conOtroEsquema(endpoint)).filterNotNull().distinct()
        var ultimoError = ""
        for (url in intentos) {
            try {
                val respuesta = servicio().getMovement(url, apiKey, consulta)
                return@withContext interpretar(respuesta.code(), respuesta.body(), respuesta.errorBody()?.string())
            } catch (e: UnknownHostException) {
                ultimoError = "No se encontro el servidor de pago movil (${e.message ?: "sin detalle"})."
            } catch (e: SocketTimeoutException) {
                ultimoError = "El servidor de pago movil no respondio a tiempo."
            } catch (e: IOException) {
                ultimoError = "No se pudo conectar con el servidor de pago movil (${e.message ?: "sin detalle"})."
            } catch (e: Exception) {
                Log.e("PagoMovil", "Error consultando el pago movil", e)
                ultimoError = e.message ?: "Error consultando el pago movil."
            }
            Log.w("PagoMovil", "Intento con $url fallo: $ultimoError")
        }
        Resultado(Estado.SIN_CONEXION, ultimoError.ifBlank { "No se pudo conectar con el servidor de pago movil." })
    }

    /** El manual publica http://IP:444 y el servidor contesta https en ese puerto. */
    private fun conOtroEsquema(url: String): String? = when {
        url.startsWith("https://", ignoreCase = true) -> "http://" + url.substring(8)
        url.startsWith("http://", ignoreCase = true) -> "https://" + url.substring(7)
        else -> null
    }

}
