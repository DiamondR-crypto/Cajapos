package com.example.fiscal

import com.example.data.local.Sale
import com.example.data.local.SaleItem
import com.example.fiscal.ProtocoloHka.Alicuota

/**
 * Codigos de forma de pago del protocolo de la impresora.
 *
 * Los ejemplos del fabricante solo muestran `101` para totalizar una factura con un solo pago, y
 * `207`, `213` y `201` con monto en pagos parciales, sin decir a que forma de pago corresponde cada
 * uno. Por eso quedan vacios: el dia que el usuario tenga el Manual de Protocolos y Comandos, se
 * completa esta tabla y la emision queda habilitada. Mientras esten vacios, la venta queda PENDIENTE
 * con el motivo, en vez de salir con una forma de pago inventada en el libro fiscal.
 */
object TablaFormasPagoHka {

    const val EFECTIVO_USD = "Efectivo USD"
    const val EFECTIVO_BS = "Efectivo Bs"
    const val PAGO_MOVIL = "Pago Móvil"
    const val PUNTO_DE_VENTA = "Punto de Venta"
    const val CASHEA = "Cashea"
    const val BIOPAGO = "Biopago"
    const val DIVISAS_ELECTRONICAS = "Divisas Electrónicas"
    const val CREDITO = "Ventas a Crédito"

    /** Completar con el manual: "Pago Móvil" to "2xx", etc. */
    val codigos: Map<String, String?> = mapOf(
        EFECTIVO_USD to null,
        EFECTIVO_BS to null,
        PAGO_MOVIL to null,
        PUNTO_DE_VENTA to null,
        CASHEA to null,
        BIOPAGO to null,
        DIVISAS_ELECTRONICAS to null,
        CREDITO to null
    )

    fun codigo(forma: String): String? = codigos[forma]
}

/**
 * Arma lo que hay que mandarle a la impresora fiscal a partir de una venta.
 *
 * El precio de cada renglon va SIN IVA cuando el producto lo lleva: la impresora calcula el impuesto
 * y lo discrimina ella. Si se mandara el precio con IVA, el total impreso saldria un 16% mas alto que
 * el cobrado (era el defecto que tenia la trama anterior).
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
            formasPago = formasDePago(sale),
            igtfBs = igtfBs
        )
    }

    /** Una forma de pago por cada medio que la venta uso, con su monto en bolivares. */
    fun formasDePago(sale: Sale): List<ProtocoloHka.FormaPagoFiscal> {
        val tasa = if (sale.rateBcv > 0.001) sale.rateBcv else 1.0
        val formas = mutableListOf<ProtocoloHka.FormaPagoFiscal>()
        fun agregar(nombre: String, montoBs: Double) {
            if (montoBs > 0.004) {
                formas.add(
                    ProtocoloHka.FormaPagoFiscal(
                        nombre = nombre,
                        montoBs = montoBs,
                        codigoHka = TablaFormasPagoHka.codigo(nombre)
                    )
                )
            }
        }
        agregar(TablaFormasPagoHka.EFECTIVO_USD, sale.paymentCashUsd * tasa)
        agregar(TablaFormasPagoHka.EFECTIVO_BS, sale.paymentCashBs)
        agregar(TablaFormasPagoHka.PAGO_MOVIL, sale.paymentMobileBs)
        agregar(TablaFormasPagoHka.PUNTO_DE_VENTA, sale.paymentCardBs)
        agregar(TablaFormasPagoHka.CASHEA, sale.paymentCasheaUsd * tasa)
        agregar(TablaFormasPagoHka.BIOPAGO, sale.paymentBiopagoBs)
        agregar(TablaFormasPagoHka.DIVISAS_ELECTRONICAS, sale.paymentDivisasElectronicasUsd * tasa)
        agregar(TablaFormasPagoHka.CREDITO, sale.paymentCreditUsd * tasa)
        return formas
    }
}
