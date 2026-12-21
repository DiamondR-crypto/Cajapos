package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "cloud_id_mappings",
    indices = [
        Index(value = ["entityType", "localId"], unique = true),
        Index(value = ["entityType", "cloudId"], unique = true)
    ]
)
data class CloudIdMapping(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val entityType: String,
    val localId: Int,
    val cloudId: String,
    val updatedAt: Long = System.currentTimeMillis()
)
