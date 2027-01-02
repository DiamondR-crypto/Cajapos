package com.example

import com.example.data.remote.BcvRateResponse
import com.squareup.moshi.Moshi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * El parseo de la tasa del BCV, con la respuesta real del servicio.
 *
 * El servicio devuelve la tasa con su fecha de valor, que puede ser futura: el BCV publica la del dia
 * habil siguiente. Eso esta bien y se tiene que leer; lo que no puede pasar es guardar una tasa que
 * no sirve (un dolar a un bolivar) cuando la respuesta viene incompleta.
 */
class TasaBcvTest {

    // El adaptador lo genera el propio modelo (@JsonClass(generateAdapter = true)).
    private val moshi = Moshi.Builder().build()
    private val adaptador = moshi.adapter(BcvRateResponse::class.java)

    @Test
    fun `lee la tasa y su fecha de valor de la respuesta real`() {
        val json = """
            {"current":{"date":"2027-01-04","usd":950.7704,"eur":1009.7181648},
             "previous":{"date":"2026-12-30","usd":950.6469,"eur":1014.42580052},
             "changePercentage":{"usd":0.012991153708073468,"eur":-0.46406900510485233}}
        """.trimIndent()
        val respuesta = adaptador.fromJson(json)
        assertNotNull(respuesta)
        assertEquals(950.7704, respuesta!!.current?.usd ?: 0.0, 0.0001)
        assertEquals("2027-01-04", respuesta.current?.date)
    }

    @Test
    fun `una respuesta sin el valor no da una tasa`() {
        val respuesta = adaptador.fromJson("""{"current":{"date":"2027-01-04"}}""")
        assertNull(respuesta?.current?.usd)
    }

    @Test
    fun `una respuesta vacia tampoco`() {
        val respuesta = adaptador.fromJson("""{}""")
        assertNull(respuesta?.current?.usd)
    }
}
