package com.example.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST

data class ImprentaAuthRequest(
    val usuario: String,
    val clave: String
)

data class ImprentaAuthResponse(
    val token: String?,
    val mensaje: String?,
    val error: String?,
    val accessToken: String?,
    val access_token: String?
) {
    fun extractToken(): String? = token ?: accessToken ?: access_token
}

interface ImprentaDigitalApiService {
    @POST("Autenticacion")
    suspend fun autenticar(
        @Body request: ImprentaAuthRequest
    ): Response<Map<String, Any>>

    @POST("Emision")
    suspend fun emitirDocumento(
        @Header("Authorization") authHeader: String,
        @Body payload: Map<String, @JvmSuppressWildcards Any>
    ): Response<Map<String, Any>>

    @POST("UltimoDocumento")
    suspend fun ultimoDocumento(
        @Header("Authorization") authHeader: String,
        @Body payload: Map<String, @JvmSuppressWildcards Any>
    ): Response<Map<String, Any>>

    @POST("EstadoDocumento")
    suspend fun consultarEstado(
        @Header("Authorization") authHeader: String,
        @Body payload: Map<String, @JvmSuppressWildcards Any>
    ): Response<Map<String, Any>>

    @POST("Anular")
    suspend fun anularDocumento(
        @Header("Authorization") authHeader: String,
        @Body payload: Map<String, @JvmSuppressWildcards Any>
    ): Response<Map<String, Any>>

    /** Registra sobre un documento 01-03 la retencion de IVA que aplico el cliente. */
    @POST("AplicarRetencion")
    suspend fun aplicarRetencion(
        @Header("Authorization") authHeader: String,
        @Body payload: Map<String, @JvmSuppressWildcards Any>
    ): Response<Map<String, Any>>

    /** Registra sobre un documento 01-03 la retencion de ISLR que aplico el cliente. */
    @POST("AplicarRetencionISLR")
    suspend fun aplicarRetencionIslr(
        @Header("Authorization") authHeader: String,
        @Body payload: Map<String, @JvmSuppressWildcards Any>
    ): Response<Map<String, Any>>
}
