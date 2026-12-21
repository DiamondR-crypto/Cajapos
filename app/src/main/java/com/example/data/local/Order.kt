package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

object OrderStatus {
    const val PENDIENTE = "PENDIENTE"
    const val EN_REVISION = "EN_REVISION"
    const val ENTREGADO = "ENTREGADO"
    const val CANCELADO = "CANCELADO"

    val ALL = listOf(PENDIENTE, EN_REVISION, ENTREGADO, CANCELADO)

    fun displayLabelEs(status: String): String = when (status.trim().uppercase()) {
        PENDIENTE -> "Pendiente"
        EN_REVISION -> "En revisión"
        ENTREGADO -> "Entregado"
        CANCELADO -> "Cancelado"
        else -> status
    }
}

object OrderPaymentStatus {
    const val POR_COBRAR = "POR_COBRAR"
    const val COBRADO = "COBRADO"

    val ALL = listOf(POR_COBRAR, COBRADO)

    fun displayLabelEs(status: String): String = when (status.trim().uppercase()) {
        POR_COBRAR -> "Por cobrar"
        COBRADO -> "Cobrado"
        else -> status
    }
}

object OrderOrigin {
    const val CAJA = "CAJA"
    const val CATALOGO = "CATALOGO"
    const val MANUAL = "MANUAL"

    val ALL = listOf(CAJA, CATALOGO, MANUAL)
}

object OrderTransitions {
    /**
     * Valid transitions:
     * PENDIENTE -> EN_REVISION -> ENTREGADO
     * PENDIENTE -> CANCELADO
     * EN_REVISION -> CANCELADO
     * ENTREGADO and CANCELADO are terminal.
     */
    fun canTransition(fromRaw: String, toRaw: String): Boolean {
        val from = fromRaw.trim().uppercase()
        val to = toRaw.trim().uppercase()
        if (from == to) return true
        return when (from) {
            OrderStatus.PENDIENTE -> to == OrderStatus.EN_REVISION || to == OrderStatus.CANCELADO
            OrderStatus.EN_REVISION -> to == OrderStatus.ENTREGADO || to == OrderStatus.CANCELADO
            OrderStatus.ENTREGADO, OrderStatus.CANCELADO -> false
            else -> false
        }
    }

    fun rejectionMessage(fromRaw: String, toRaw: String): String {
        val fromLabel = OrderStatus.displayLabelEs(fromRaw)
        val toLabel = OrderStatus.displayLabelEs(toRaw)
        return when (fromRaw.trim().uppercase()) {
            OrderStatus.ENTREGADO -> "El pedido ya fue entregado y no puede pasar a $toLabel."
            OrderStatus.CANCELADO -> "El pedido ya fue cancelado y no puede pasar a $toLabel."
            else -> "No se puede cambiar un pedido de $fromLabel a $toLabel."
        }
    }
}

@Serializable
@Entity(tableName = "orders")
data class Order(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val cloudId: String = "",
    val orderNumber: Int = 0,
    val saleCloudId: String = "",
    val saleLocalId: Int = 0,
    val customerName: String = "",
    val customerDocument: String = "",
    val tableLabel: String = "",
    val origin: String = OrderOrigin.CAJA,
    val status: String = OrderStatus.PENDIENTE,
    val paymentStatus: String = OrderPaymentStatus.POR_COBRAR,
    val linesCount: Int = 0,
    val totalUsd: Double = 0.0,
    val notes: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val createdByUsername: String = "",
    val createdByRole: String = "",
    val statusChangedAtMs: Long = 0L,
    val statusChangedBy: String = "",
    val deliveredAtMs: Long = 0L,
    val cancelledAtMs: Long = 0L,
    val cancelledBy: String = "",
    val cancelReason: String = "",
    val chargedAtMs: Long = 0L,
    val chargedBy: String = "",
    val stockShortageAtCharge: Boolean = false,
    val readyNotifiedAtMs: Long = 0L
)
