package com.example.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Url

/**
 * API de Conciliacion del Banco de Venezuela (manual MDU-006, enero 2024).
 *
 * POST {endpoint}/getMovement con el header X-API-Key y este cuerpo:
 *   cedulaPagador (V27037606), telefonoPagador, telefonoDestino, referencia,
 *   fechaPago (yyyy-mm-dd, sin barras), importe (con punto decimal), bancoOrigen (0102 = BDV).
 *
 * Respuesta: code 1000 = movimiento encontrado (con data.status, data.amount y data.reason).
 * Cualquier otro codigo es un error; 1010 es "registro solicitado no existe" o
 * "datos mandatorios en null".
 */
data class PagoMovilConsulta(
    val cedulaPagador: String,
    val telefonoPagador: String,
    val telefonoDestino: String,
    val referencia: String,
    val fechaPago: String,
    val importe: String,
    val bancoOrigen: String
)

data class PagoMovilData(
    val status: String? = null,
    val amount: String? = null,
    val reason: String? = null
)

data class PagoMovilRespuesta(
    val code: Int? = null,
    val message: String? = null,
    val data: PagoMovilData? = null,
    val status: Int? = null,
    val error: String? = null
)

interface PagoMovilApi {
    @POST
    suspend fun getMovement(
        @Url url: String,
        @Header("X-API-Key") apiKey: String,
        @Body cuerpo: PagoMovilConsulta
    ): Response<PagoMovilRespuesta>
}
