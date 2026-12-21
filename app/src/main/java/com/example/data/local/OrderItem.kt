package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "order_items")
data class OrderItem(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val cloudId: String = "",
    val orderLocalId: Int = 0,
    val orderCloudId: String = "",
    val productCloudId: String = "",
    val productName: String = "",
    val quantity: Double = 0.0,
    val priceUsd: Double = 0.0,
    val taxExempt: Boolean = false,
    val notes: String = "",
    val position: Int = 0
)
