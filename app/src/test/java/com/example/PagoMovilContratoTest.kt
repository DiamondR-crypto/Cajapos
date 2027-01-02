package com.example

import com.example.data.remote.PagoMovilConsulta
import com.example.data.remote.PagoMovilRespuesta
import com.example.data.repository.PagoMovilRepository
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Contrato del API de Conciliacion del BDV (manual MDU-006), al pie de la letra:
 * nombres de campo, fecha aaaa-mm-dd sin barras, importe con punto decimal y
 * lectura de code, message, data.status, data.amount y data.reason.
 */
class PagoMovilContratoTest {

    private val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()

    @Test
    fun `el cuerpo lleva exactamente los campos del manual`() {
        val consulta = PagoMovilConsulta(
            cedulaPagador = "V27037606",
            telefonoPagador = "04127141363",
            telefonoDestino = "04127141363",
            referencia = "123112313",
            fechaPago = "2023-02-12",
            importe = "120.00",
            bancoOrigen = "0102"
        )
        val json = moshi.adapter(PagoMovilConsulta::class.java).toJson(consulta)
        val esperado = "{\"cedulaPagador\":\"V27037606\",\"telefonoPagador\":\"04127141363\"," +
            "\"telefonoDestino\":\"04127141363\",\"referencia\":\"123112313\"," +
            "\"fechaPago\":\"2023-02-12\",\"importe\":\"120.00\",\"bancoOrigen\":\"0102\"}"
        assertEquals(esperado, json)
    }

    @Test
    fun `lee la respuesta de pago encontrado`() {
        val cuerpo = """
            {"code":1000,"message":"Monto: 120.00 - estatus : Transaccion realizada",
             "data":{"status":"1000","amount":"120.00","reason":"Transaccion realizada"},"status":200}
        """.trimIndent()
        val r = moshi.adapter(PagoMovilRespuesta::class.java).fromJson(cuerpo)!!
        assertEquals(1000, r.code)
        assertEquals("1000", r.data?.status)
        assertEquals("120.00", r.data?.amount)
        assertEquals("Transaccion realizada", r.data?.reason)
        assertEquals(200, r.status)
    }

    @Test
    fun `lee la respuesta de registro que no existe`() {
        val cuerpo = """
            {"code":1010,"message":"No se pudo validar el movimiento: Registro solicitado no existe","data":null,"status":200}
        """.trimIndent()
        val r = moshi.adapter(PagoMovilRespuesta::class.java).fromJson(cuerpo)!!
        assertEquals(1010, r.code)
        assertNull(r.data)
        assertEquals(200, r.status)
    }

    @Test
    fun `el 1010 por datos mandatorios no es un pago inexistente`() {
        val r = PagoMovilRepository.interpretar(
            200,
            PagoMovilRespuesta(
                code = 1010,
                message = "No se pudo validar el movimiento: Datos Mandatorios no pueden estar en null",
                status = 200
            ),
            null
        )
        assertEquals(PagoMovilRepository.Estado.DATOS_INCOMPLETOS, r.estado)
    }

    @Test
    fun `el 1010 de registro que no existe sigue siendo no encontrado`() {
        val r = PagoMovilRepository.interpretar(
            200,
            PagoMovilRespuesta(
                code = 1010,
                message = "No se pudo validar el movimiento: Registro solicitado no existe",
                status = 200
            ),
            null
        )
        assertEquals(PagoMovilRepository.Estado.NO_ENCONTRADO, r.estado)
    }

    @Test
    fun `normaliza cedula telefonos referencia y banco antes de enviar`() {
        val limpia = PagoMovilRepository.normalizar(
            PagoMovilConsulta(
                cedulaPagador = "v-12.345.678",
                telefonoPagador = "0414-123 45 67",
                telefonoDestino = "(0412) 714-1363",
                referencia = "123.112.313",
                fechaPago = "2026-12-29",
                importe = "120,5",
                bancoOrigen = "0102"
            )
        )!!
        assertEquals("V12345678", limpia.cedulaPagador)
        assertEquals("04141234567", limpia.telefonoPagador)
        assertEquals("04127141363", limpia.telefonoDestino)
        assertEquals("123112313", limpia.referencia)
        assertEquals("120.50", limpia.importe)
        assertEquals("0102", limpia.bancoOrigen)
    }

    @Test
    fun `sin telefono del pagador no se consulta`() {
        val falta = PagoMovilRepository.normalizar(
            PagoMovilConsulta(
                cedulaPagador = "V27037606",
                telefonoPagador = "",
                telefonoDestino = "04127141363",
                referencia = "123112313",
                fechaPago = "2026-12-29",
                importe = "120.00",
                bancoOrigen = "0102"
            )
        )
        assertNull(falta)
    }

    @Test
    fun `lee la respuesta de contrato invalido`() {
        val cuerpo = """
            {"timestamp":"2023-07-27T15:35:58.751+00:00","path":"/getMovement","status":400,
             "error":"Bad Request","requestId":"c7ebcb1c-9"}
        """.trimIndent()
        val r = moshi.adapter(PagoMovilRespuesta::class.java).fromJson(cuerpo)!!
        assertNull(r.code)
        assertEquals("Bad Request", r.error)
        assertEquals(400, r.status)
    }
}
