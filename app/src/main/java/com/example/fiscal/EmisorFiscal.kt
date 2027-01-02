package com.example.fiscal

/**
 * El cable por donde se habla con la impresora. Existe para poder probar la emision sin el equipo:
 * el transporte real va por USB, y en las pruebas se usa una impresora simulada que contesta igual
 * que la de verdad.
 */
interface TransporteFiscal {
    fun abrir(): Boolean
    fun escribir(bytes: ByteArray): Boolean
    /** Lee hasta [cantidad] bytes, esperando como maximo [esperaMs]. Devuelve lo que haya llegado. */
    fun leer(cantidad: Int, esperaMs: Long = 1500): ByteArray
    fun cerrar()
}

/**
 * Emite una factura fiscal contra una impresora HKA y decide si salio o no.
 *
 * La regla es una sola: sin confirmacion de la impresora no hay factura. Cada comando tiene que
 * contestar ACK, y al cerrar tiene que venir el numero de control. Si algo falla, la venta queda
 * pendiente con el motivo, nunca marcada como emitida.
 */
class EmisorFiscal(
    private val transporte: TransporteFiscal,
    private val esperaMs: Long = 1500
) {

    sealed class Resultado {
        data class Emitida(val numeroDocumento: String, val numeroControl: String) : Resultado()
        data class Pendiente(val motivo: String) : Resultado()
    }

    fun emitir(datos: ProtocoloHka.DatosEmision): Resultado {
        val plan = ProtocoloHka.secuencia(datos)
        if (!plan.sePuedeEmitir) {
            return Resultado.Pendiente(plan.motivoPendiente.orEmpty())
        }
        if (!transporte.abrir()) {
            return Resultado.Pendiente("No se pudo abrir el puerto de la impresora fiscal.")
        }
        try {
            plan.comandos.forEachIndexed { indice, comando ->
                if (!transporte.escribir(ProtocoloHka.trama(comando))) {
                    return Resultado.Pendiente("No se pudo enviar el comando ${indice + 1} de ${plan.comandos.size}.")
                }
                val respuesta = transporte.leer(1, esperaMs)
                if (respuesta.isEmpty()) {
                    return Resultado.Pendiente("La impresora no contestó el comando ${indice + 1} de ${plan.comandos.size} (${describir(comando)}).")
                }
                val byte = respuesta[0].toInt() and 0xFF
                if (byte != ProtocoloHka.ACK) {
                    val estado = pedirEstado()
                    val detalle = if (estado != null) " Estado: ${estado.descripcion}." else ""
                    return Resultado.Pendiente(
                        "La impresora rechazó el comando ${indice + 1} de ${plan.comandos.size} (${describir(comando)}).$detalle"
                    )
                }
            }

            // El cierre manda la respuesta con el documento y el numero de control.
            val cierre = String(transporte.leer(256, esperaMs * 2), Charsets.ISO_8859_1)
            val control = ProtocoloHka.numeroControlEn(cierre)
            val documento = ProtocoloHka.numeroDocumentoEn(cierre)
            if (!control.isNullOrBlank()) {
                return Resultado.Emitida(numeroDocumento = documento.orEmpty(), numeroControl = control)
            }
            val estado = pedirEstado()
            if (estado != null && !estado.ok) {
                return Resultado.Pendiente("La impresora no cerró la factura. Estado: ${estado.descripcion}.")
            }
            return Resultado.Pendiente(
                "La impresora aceptó los comandos pero no devolvió el número de control: no se da por emitida."
            )
        } finally {
            transporte.cerrar()
        }
    }

    /** Pide el estado con ENQ, como hace el SDK del fabricante. */
    fun pedirEstado(): ProtocoloHka.Estado? {
        if (!transporte.escribir(byteArrayOf(ProtocoloHka.ENQ.toByte()))) return null
        val bytes = transporte.leer(5, esperaMs)
        return ProtocoloHka.leerEstado(bytes)
    }

    private fun describir(comando: String): String = when {
        comando.startsWith("iR*") -> "RIF del emisor"
        comando.startsWith("iS*") -> "razón social"
        comando.startsWith("i00") -> "dirección"
        comando.startsWith("i01") -> "dirección 2"
        comando.startsWith("i02") -> "cajero"
        comando.startsWith("@") -> "comentario"
        comando == "3" -> "subtotal"
        comando == "120" -> "IGTF"
        comando == "101" -> "totalizar"
        comando == "199" -> "totalizar con pagos"
        else -> "renglón o forma de pago"
    }
}
