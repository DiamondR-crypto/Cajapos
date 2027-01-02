package com.example.fiscal

import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.roundToLong

/**
 * El protocolo de la impresora fiscal The Factory HKA (Venezuela), armado con lo que muestran los
 * ejemplos de integracion publicados por el propio fabricante:
 *
 * - `TFHKA-Venezuela-Python-SDK` (departamento de integracion de HKA): los archivos `FACT.txt`,
 *   `FACT_IGTF.txt` y `FACT_PP.txt` son la secuencia real de una factura, con IGTF y con pagos
 *   parciales.
 * - `sdkpyhka_factory_public`: `Tfhka.py` muestra como se arma la trama (STX + comando + ETX + LRC),
 *   que la impresora contesta con ACK (0x06) o nada, y que el estado se pide con ENQ (0x05).
 *
 * Lo que sale de ahi, y por lo tanto es lo que hace este archivo:
 *
 * ```
 * iR*<RIF del emisor>
 * iS*<razon social>
 * i00<direccion>
 * i01<direccion o telefono>
 * i02CAJERO: <numero>
 * @<comentario>                      (opcional)
 * <prefijo><precio><cantidad><nombre>  por cada renglon
 * 3                                  subtotal
 * 101                                totalizar (pago total)
 * ```
 *
 * El prefijo del renglon es la alicuota: espacio exento, `!` general, `"` reducida, `#` adicional,
 * `$` especial. El precio son 10 digitos con dos decimales y la cantidad 8 digitos con tres: con eso
 * el ejemplo del fabricante `" 000000001000001000Producto 1"` da monto 0,10 Bs y cantidad 1, tal
 * como dice su comentario.
 *
 * PENDIENTE DE CONFIRMAR CON EL MANUAL DE PROTOCOLOS Y COMANDOS (lo tiene el usuario):
 * - el codigo de cada forma de pago. Los ejemplos solo muestran `101` (pago total), y en pagos
 *   parciales `207`, `213` y `201` con el monto en 12 digitos, cerrando con `199`.
 * - de donde sale el numero de control despues de totalizar. Aca se toma de la respuesta del cierre
 *   y, si no viene, se pide el estado; sin numero de control la factura NO se da por emitida.
 */
object ProtocoloHka {

    const val STX = 0x02
    const val ETX = 0x03
    const val ACK = 0x06
    const val NAK = 0x15
    const val ENQ = 0x05

    /** La alicuota de un renglon, con el prefijo que usa el protocolo. */
    enum class Alicuota(val prefijo: Char) {
        EXENTO(' '),
        GENERAL('!'),
        REDUCIDA('"'),
        ADICIONAL('#'),
        ESPECIAL('$')
    }

    data class ItemFiscal(
        val nombre: String,
        val precioBs: Double,
        val cantidad: Double,
        val alicuota: Alicuota = Alicuota.GENERAL
    )

    /**
     * Una forma de pago. [codigoHka] es el codigo del protocolo; si es null no se inventa: la venta
     * queda pendiente con el motivo, porque emitir con un codigo equivocado es peor que no emitir.
     */
    data class FormaPagoFiscal(
        val nombre: String,
        val montoBs: Double,
        val codigoHka: String?
    )

    data class DatosEmision(
        val rifEmisor: String,
        val razonSocial: String,
        val direccion: String,
        val direccion2: String = "",
        val cajero: String = "00001",
        val comentario: String? = null,
        val items: List<ItemFiscal>,
        val formasPago: List<FormaPagoFiscal>,
        val igtfBs: Double = 0.0
    )

    /** Lo que hay que mandar, en orden, o el motivo por el que no se puede emitir. */
    data class Plan(val comandos: List<String>, val motivoPendiente: String? = null) {
        val sePuedeEmitir: Boolean get() = motivoPendiente == null
    }

    /** XOR de todos los bytes: es el LRC que cierra la trama. */
    fun lrc(texto: String): Int =
        texto.toByteArray(Charsets.ISO_8859_1).fold(0) { acumulado, byte -> acumulado xor (byte.toInt() and 0xFF) }

    /** STX + comando + ETX + LRC, como lo arma el SDK del fabricante. */
    fun trama(comando: String): ByteArray {
        val cuerpo = comando + ETX.toChar()
        val salida = ByteArrayOutputStream()
        salida.write(STX)
        salida.write(cuerpo.toByteArray(Charsets.ISO_8859_1))
        salida.write(lrc(cuerpo))
        return salida.toByteArray()
    }

    /** El renglon de un producto: prefijo de alicuota, precio, cantidad y nombre. */
    fun lineaItem(item: ItemFiscal): String {
        val precio = (item.precioBs * 100).roundToLong().coerceIn(0L, 9_999_999_999L)
        val cantidad = (item.cantidad * 1000).roundToLong().coerceIn(0L, 99_999_999L)
        val nombre = item.nombre.replace("\n", " ").replace("\r", " ").trim().take(40)
        return item.alicuota.prefijo.toString() +
            precio.toString().padStart(10, '0') +
            cantidad.toString().padStart(8, '0') +
            nombre
    }

    private fun monto12(montoBs: Double): String =
        String.format(Locale.US, "%012d", (montoBs * 100).roundToLong().coerceIn(0L, 999_999_999_999L))

    /**
     * La secuencia completa de la factura.
     *
     * Si alguna forma de pago no tiene codigo confirmado, no devuelve comandos: devuelve el motivo,
     * para que la venta quede pendiente en vez de salir con un pago inventado.
     */
    fun secuencia(datos: DatosEmision): Plan {
        val sinCodigo = datos.formasPago.filter { it.codigoHka.isNullOrBlank() }
        if (sinCodigo.isNotEmpty()) {
            return Plan(
                comandos = emptyList(),
                motivoPendiente = "Falta el código de impresora para: " +
                    sinCodigo.joinToString(", ") { it.nombre } +
                    ". Está en el Manual de Protocolos y Comandos; no se emite con un código inventado."
            )
        }
        if (datos.items.isEmpty()) {
            return Plan(comandos = emptyList(), motivoPendiente = "La venta no tiene renglones.")
        }

        val comandos = mutableListOf<String>()
        if (datos.rifEmisor.isNotBlank()) comandos.add("iR*" + datos.rifEmisor.trim())
        if (datos.razonSocial.isNotBlank()) comandos.add("iS*" + datos.razonSocial.trim())
        if (datos.direccion.isNotBlank()) comandos.add("i00" + datos.direccion.trim())
        if (datos.direccion2.isNotBlank()) comandos.add("i01" + datos.direccion2.trim())
        comandos.add("i02CAJERO: " + datos.cajero.trim().ifBlank { "00001" })
        datos.comentario?.trim()?.takeIf { it.isNotEmpty() }?.let { comandos.add("@" + it.take(40)) }

        datos.items.forEach { comandos.add(lineaItem(it)) }

        // Subtotal: lo pide el protocolo antes de los pagos.
        comandos.add("3")

        // IGTF: comando propio, como en FACT_IGTF.txt.
        if (datos.igtfBs > 0.004) comandos.add("120")

        val total = datos.formasPago.sumOf { it.montoBs }
        if (datos.formasPago.size == 1 && Math.abs(total - datos.items.sumOf { it.precioBs * it.cantidad }) < 0.05) {
            // Pago total en un solo comando, como en FACT.txt.
            comandos.add("101")
        } else {
            datos.formasPago.forEach { forma ->
                comandos.add(forma.codigoHka!! + monto12(forma.montoBs))
            }
            comandos.add("199")
        }
        return Plan(comandos)
    }

    /** El estado que devuelve la impresora al pedirlo con ENQ: 5 bytes con control por XOR. */
    data class Estado(val status: Int, val error: Int) {
        val ok: Boolean get() = status == 0 && error == 0
        val descripcion: String get() = "status=$status error=$error"
    }

    /**
     * Lee los 5 bytes del estado. Devuelve null si la trama no cierra: sin trama valida no se sabe
     * nada de la impresora.
     */
    fun leerEstado(bytes: ByteArray): Estado? {
        if (bytes.size != 5) return null
        val status = bytes[1].toInt() and 0xFF
        val error = bytes[2].toInt() and 0xFF
        val control = (status xor error xor ETX) and 0xFF
        if (control != (bytes[4].toInt() and 0xFF)) return null
        return Estado(status, error)
    }

    /**
     * El numero de control que devuelve la impresora al cerrar la factura.
     *
     * Se busca la forma "NN-NNNNNNNN" en la respuesta. Si no aparece, no hay numero: la factura no se
     * marca emitida.
     */
    fun numeroControlEn(respuesta: String): String? {
        val limpio = respuesta.replace(Regex("[^0-9A-Za-z\\-]"), " ")
        return Regex("""\b\d{2}-\d{6,8}\b""").find(limpio)?.value
    }

    /** El numero de documento que devuelve la impresora al cerrar. */
    fun numeroDocumentoEn(respuesta: String): String? {
        return Regex("""\b\d{8}\b""").find(respuesta.replace(Regex("[^0-9]"), " "))?.value
    }
}
