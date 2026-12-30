package com.example.data.local

import androidx.room.Entity
import kotlinx.serialization.Serializable
import androidx.room.ColumnInfo
import androidx.room.PrimaryKey
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
@Serializable
@Entity(tableName = "sales")
data class Sale(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val customerName: String,
    val customerDocument: String,
    val timestamp: Long,
    val rateBcv: Double,
    val totalUsd: Double,
    val totalBs: Double,
    val paymentCashUsd: Double,
    val paymentMobileBs: Double,
    val paymentCardBs: Double,
    /** Cobrado por Biopago (debito con huella por el punto). Va aparte del punto comun. */
    val paymentBiopagoBs: Double = 0.0,
    /** Efectivo en bolivares. Va aparte del efectivo en divisas, que se registra en dolares. */
    val paymentCashBs: Double = 0.0,
    /** Divisas electronicas: dolares que entran por transferencia o zinli, no en efectivo. */
    val paymentDivisasElectronicasUsd: Double = 0.0,
    val paymentCreditUsd: Double = 0.0,
    val paymentCasheaUsd: Double = 0.0,
    val isCreditPaid: Boolean = false,
    val creditPaidAmountUsd: Double = 0.0,
    val creditDueDate: Long = 0L,
    val creditNotes: String = "",
    val igtfUsd: Double = 0.0,
    val igtfBs: Double = 0.0,
    /** Descuento por pagar en divisas: se resta. El IGTF es un impuesto y se suma. */
    val divisasDiscountUsd: Double = 0.0,
    val divisasDiscountPct: Double = 0.0,
    val baseTaxableUsd: Double = 0.0,
    val baseExemptUsd: Double = 0.0,
    val ivaUsd: Double = 0.0,
    val discountUsd: Double = 0.0,
    val cashierName: String = "",
    val cashRegisterNumber: String = "",
    val totalCommissionUsd: Double = 0.0,
    val retencionIvaUsd: Double = 0.0,
    val retencionIvaPercentage: Double = 0.0,
    val retencionIslrUsd: Double = 0.0,
    val retencionIslrPercentage: Double = 0.0,
    val withholdingVoucherNumber: String = "",
    val withholdingStatus: String = "SIN_RETENCION", // "SIN_RETENCION", "PENDIENTE_COMPROBANTE", "COMPROBANTE_RECIBIDO"
    val customerEmail: String = "",
    val fiscalStatus: String = "NO_APLICA", // "NO_APLICA", "PENDIENTE", "EMITIDA", "FALLIDA"
    val fiscalDocNumber: String = "",
    @ColumnInfo(defaultValue = "''")
    val fiscalControlNumber: String = "",
    @ColumnInfo(defaultValue = "''")
    val fiscalErrorMessage: String = "",
    @ColumnInfo(defaultValue = "''")
    val fiscalAssignedAt: String = "",
    @ColumnInfo(defaultValue = "''")
    val fiscalControlRange: String = "",
    @ColumnInfo(defaultValue = "''")
    val fiscalConsultUrl: String = "",

    /** Nota de credito emitida contra esta factura: numero de documento y numero de control. */
    val notaCreditoNumero: String = "",
    val notaCreditoControl: String = "",
    /** Nota de debito emitida contra esta factura. */
    val notaDebitoNumero: String = "",
    val notaDebitoControl: String = "",

    /** Retencion de IVA registrada en la imprenta sobre esta factura. */
    val retencionIvaComprobante: String = "",
    val retencionIvaFecha: String = "",
    val retencionIvaBase: Double = 0.0,
    val retencionIvaTotal: Double = 0.0,
    val retencionIvaRetenido: Double = 0.0,
    /** Retencion de ISLR registrada en la imprenta sobre esta factura. */
    val retencionIslrComprobante: String = "",
    val retencionIslrFecha: String = "",
    val retencionIslrRetenido: Double = 0.0,
    val retencionIslrRifAgente: String = "",
    val retencionIslrPorcentaje: Double = 0.0,
    val retencionIslrCodigoOperacion: String = "",
    /** Anulada: la venta queda registrada (no se borra) pero no cuenta en totales ni en caja. */
    @ColumnInfo(defaultValue = "0")
    val anulada: Boolean = false,
    @ColumnInfo(defaultValue = "''")
    val anuladaMotivo: String = "",
    @ColumnInfo(defaultValue = "0")
    val anuladaAt: Long = 0L,
    /** Verificacion del pago movil contra el API del banco: "", "APROBADO", "NO_ENCONTRADO", "ERROR", "SIN_CONEXION". */
    @ColumnInfo(defaultValue = "''")
    val pagoMovilEstado: String = "",
    @ColumnInfo(defaultValue = "''")
    val pagoMovilReferencia: String = "",
    @ColumnInfo(defaultValue = "''")
    val pagoMovilMensaje: String = "",
    /** Cantidades realmente descontadas del inventario por esta venta, como "id:cantidad;id:cantidad". */
    @ColumnInfo(defaultValue = "''")
    val stockDeducido: String = ""
)
