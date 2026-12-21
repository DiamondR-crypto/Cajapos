package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PendingWriteDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(write: PendingWrite): Long

    @Query("SELECT * FROM pending_writes WHERE nextAttemptAtMs <= :nowMs ORDER BY createdAt ASC, id ASC")
    suspend fun getDueWrites(nowMs: Long = System.currentTimeMillis()): List<PendingWrite>

    @Query("SELECT * FROM pending_writes ORDER BY createdAt ASC, id ASC")
    suspend fun getAllPendingWrites(): List<PendingWrite>

    @Query("SELECT COUNT(*) FROM pending_writes")
    suspend fun getPendingCount(): Int

    @Query("SELECT COUNT(*) FROM pending_writes")
    fun observePendingCount(): Flow<Int>

    @Query("UPDATE pending_writes SET attempts = :attempts, lastError = :lastError, nextAttemptAtMs = :nextAttemptAtMs WHERE id = :id")
    suspend fun markFailedAttempt(id: Long, attempts: Int, lastError: String, nextAttemptAtMs: Long)

    @Query("DELETE FROM pending_writes WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM pending_writes WHERE tableName = :tableName AND operation = :operation AND recordId = :recordId")
    suspend fun deleteByTableOpAndRecord(tableName: String, operation: String, recordId: String)

    @Query("DELETE FROM pending_writes")
    suspend fun clearAll()
}
