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

    /**
     * Manda una secuencia y devuelve la traza cruda, comando por comando, con lo que contesto la
     * impresora. Es para el modo prueba de Ajustes: no actualiza ninguna venta.
     */
    fun probar(comandos: List<String>): String {
        val traza = StringBuilder()
        if (!transporte.abrir()) {
            return "No se pudo abrir el puerto USB. Revisá el cable OTG, que la impresora esté prendida y el permiso USB."
        }
        try {
            comandos.forEachIndexed { indice, comando ->
                val trama = ProtocoloHka.trama(comando)
                traza.append("→ ").append(indice + 1).append(". ").append(comando).append("\n")
                traza.append("   bytes: ").append(enHexa(trama)).append("\n")
                if (!transporte.escribir(trama)) {
                    traza.append("   no se pudo enviar\n")
                    return traza.toString()
                }
                val respuesta = transporte.leer(1, esperaMs)
                traza.append("   respuesta: ").append(describirRespuesta(respuesta)).append("\n")
            }
            val cierre = transporte.leer(256, esperaMs * 2)
            traza.append("← cierre: ").append(enHexa(cierre)).append("\n")
            traza.append("   texto: ").append(String(cierre, Charsets.ISO_8859_1).replace("\u0002", "<STX>").replace("\u0003", "<ETX>")).append("\n")
            traza.append("   número de control detectado: ").append(ProtocoloHka.numeroControlEn(String(cierre, Charsets.ISO_8859_1)) ?: "ninguno").append("\n")
            val estado = pedirEstado()
            traza.append("estado: ").append(estado?.descripcion ?: "sin respuesta al ENQ").append("\n")
            if (estado != null) traza.append("   ok: ").append(if (estado.ok) "sí" else "no").append("\n")
            return traza.toString()
        } finally {
            transporte.cerrar()
        }
    }

    private fun enHexa(bytes: ByteArray): String =
        bytes.joinToString(" ") { String.format("%02X", it.toInt() and 0xFF) }

    private fun describirRespuesta(bytes: ByteArray): String = when {
        bytes.isEmpty() -> "nada"
        (bytes[0].toInt() and 0xFF) == ProtocoloHka.ACK -> "ACK (0x06)"
        (bytes[0].toInt() and 0xFF) == ProtocoloHka.NAK -> "NAK (0x15)"
        else -> enHexa(bytes)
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
