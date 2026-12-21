package com.example.data.local

import androidx.room.Entity
import kotlinx.serialization.Serializable
import androidx.room.PrimaryKey
import androidx.room.ColumnInfo

@Serializable
@Entity(tableName = "users")
data class User(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val username: String,
    val pin: String,
    val role: String, // "ADMIN", "SUPERVISOR", "CASHIER", "ORDERS"
    val avatarUrl: String = "",
    val canEarnCommission: Boolean = true,
    val allowedModules: String = "",
    @ColumnInfo(defaultValue = "0")
    val isDeviceAuthorized: Boolean = false,
    @ColumnInfo(defaultValue = "'NONE'")
    val assistantLevel: String = "NONE" // "NONE", "LOCAL", "TEXT", "LIVE"
)
