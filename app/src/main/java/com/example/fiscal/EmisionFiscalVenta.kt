package com.example.fiscal

import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.fiscal.ProtocoloHka.Alicuota

/**
 * Los medios de pago de la impresora, uno por cada forma de pago de la app.
 *
 * En el protocolo las formas de pago no son codigos fijos: la impresora maneja medios numerados desde
 * 01 y cada uno tiene un descriptor programable. Estos numeros son los de fabrica mas comunes y se
 * pueden cambiar desde Ajustes, porque dependen de como este programada cada impresora.
 */
object MediosPagoHka {

    const val EFECTIVO_BS = "Efectivo Bs"
    const val EFECTIVO_USD = "Efectivo USD"
    const val PAGO_MOVIL = "Pago Móvil"
    const val PUNTO_DE_VENTA = "Punto de Venta"
    const val TRANSFERENCIA = "Transferencia"
    const val CASHEA = "Cashea"
    const val BIOPAGO = "Biopago"
    const val DIVISAS_ELECTRONICAS = "Divisas Electrónicas"
    const val CREDITO = "Ventas a Crédito"

    /** El orden en que se guardan en la preferencia, uno por medio. */
    val orden: List<String> = listOf(
        EFECTIVO_BS,
        EFECTIVO_USD,
        PAGO_MOVIL,
        PUNTO_DE_VENTA,
        TRANSFERENCIA,
        CASHEA,
        BIOPAGO,
        DIVISAS_ELECTRONICAS,
        CREDITO
    )

    /** Los numeros de fabrica, en el mismo orden. */
    val porDefecto: List<String> = listOf("01", "02", "03", "04", "05", "06", "07", "08", "09")

    /**
     * Lee la preferencia "01,02,03,..." en el orden de [orden]. Si viene vacia o incompleta, usa los
     * valores de fabrica para lo que falte: la venta nunca queda pendiente por esto.
     */
    fun desde(preferencia: String?): Map<String, String> {
        val partes = preferencia.orEmpty()
            .split(",", " ", ";")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return orden.mapIndexed { indice, forma ->
            val valor = partes.getOrNull(indice)?.let { normalizar(it) }
            forma to (valor ?: porDefecto[indice])
        }.toMap()
    }

    /** Dos digitos, con cero adelante: el protocolo pide el numero de medio asi. */
    fun normalizar(valor: String): String? {
        val soloDigitos = valor.filter { it.isDigit() }
        if (soloDigitos.isEmpty()) return null
        val numero = soloDigitos.toIntOrNull() ?: return null
        if (numero < 1 || numero > 99) return null
        return numero.toString().padStart(2, '0')
    }

    /** El texto que se muestra en Ajustes para revisar o corregir la tabla. */
    fun aPreferencia(medios: Map<String, String>): String = orden.joinToString(",") { medios[it] ?: "" }

    fun descripcion(medios: Map<String, String>): String =
        orden.joinToString("\n") { "${medios[it] ?: "?"}  $it" }
}

/**
 * Arma lo que hay que mandarle a la impresora fiscal a partir de una venta.
 *
 * El precio de cada renglon va SIN IVA cuando el producto lo lleva: la impresora calcula el impuesto
 * y lo discrimina ella. Si se mandara el precio con IVA, el total impreso saldria un 16% mas alto que
 * el cobrado.
 */
object EmisionFiscalVenta {

    fun datos(
        rifEmisor: String,
        razonSocial: String,
        direccion: String,
        telefono: String,
        cajero: String,
        sale: Sale,
        items: List<SaleItem>,
        medios: Map<String, String> = MediosPagoHka.desde(null),
        igtfBs: Double = 0.0
    ): ProtocoloHka.DatosEmision {
        val tasa = if (sale.rateBcv > 0.001) sale.rateBcv else 1.0
        val renglones = items.map { item ->
            val precioSinIva = if (item.isTaxExempt) item.priceUsd else item.priceUsd / 1.16
            ProtocoloHka.ItemFiscal(
                nombre = item.productName,
                precioBs = precioSinIva * tasa,
                cantidad = item.quantity,
                alicuota = if (item.isTaxExempt) Alicuota.EXENTO else Alicuota.GENERAL
            )
        }
        return ProtocoloHka.DatosEmision(
            rifEmisor = rifEmisor,
            razonSocial = razonSocial,
            direccion = direccion,
            direccion2 = telefono,
            cajero = cajero,
            items = renglones,
            formasPago = formasDePago(sale, medios),
            igtfBs = igtfBs
        )
    }

    /** Una forma de pago por cada medio que la venta uso, con su monto en bolivares. */
    fun formasDePago(sale: Sale, medios: Map<String, String> = MediosPagoHka.desde(null)): List<ProtocoloHka.FormaPagoFiscal> {
        val tasa = if (sale.rateBcv > 0.001) sale.rateBcv else 1.0
        val formas = mutableListOf<ProtocoloHka.FormaPagoFiscal>()
        fun agregar(nombre: String, montoBs: Double) {
            if (montoBs > 0.004) {
                formas.add(
                    ProtocoloHka.FormaPagoFiscal(
                        nombre = nombre,
                        montoBs = montoBs,
                        medio = medios[nombre] ?: MediosPagoHka.desde(null)[nombre] ?: "01"
                    )
                )
            }
        }
        agregar(MediosPagoHka.EFECTIVO_USD, sale.paymentCashUsd * tasa)
        agregar(MediosPagoHka.EFECTIVO_BS, sale.paymentCashBs)
        agregar(MediosPagoHka.PAGO_MOVIL, sale.paymentMobileBs)
        agregar(MediosPagoHka.PUNTO_DE_VENTA, sale.paymentCardBs)
        agregar(MediosPagoHka.CASHEA, sale.paymentCasheaUsd * tasa)
        agregar(MediosPagoHka.BIOPAGO, sale.paymentBiopagoBs)
        agregar(MediosPagoHka.DIVISAS_ELECTRONICAS, sale.paymentDivisasElectronicasUsd * tasa)
        agregar(MediosPagoHka.CREDITO, sale.paymentCreditUsd * tasa)
        return formas
    }
}
