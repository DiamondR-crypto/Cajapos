package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "pending_writes",
    indices = [
        Index(value = ["nextAttemptAtMs", "createdAt"]),
        Index(value = ["tableName", "recordId"])
    ]
)
data class PendingWrite(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val tableName: String,
    val operation: String,
    val recordId: String = "",
    val payloadJson: String,
    val attempts: Int = 0,
    val lastError: String = "",
    val nextAttemptAtMs: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)
