package com.example.data.remote

import com.squareup.moshi.JsonClass
import retrofit2.http.GET

@JsonClass(generateAdapter = true)
data class BcvRateResponse(
    val current: CurrentRate?
)

@JsonClass(generateAdapter = true)
data class CurrentRate(
    val usd: Double?,
    /** Fecha de valor de la tasa (aaaa-mm-dd). Puede ser futura: el BCV publica la del dia habil siguiente. */
    val date: String? = null
)

interface DolarVzlaService {
    @GET("bcv/current.json")
    suspend fun getCurrentRate(): BcvRateResponse
}
