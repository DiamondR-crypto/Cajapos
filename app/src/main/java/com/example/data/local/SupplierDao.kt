package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SupplierDao {
    @Insert
    suspend fun insertSupplier(supplier: Supplier)

    @Insert
    suspend fun insertSupplierAndGetId(supplier: Supplier): Long

    @Query("SELECT * FROM suppliers ORDER BY name ASC")
    fun getAllSuppliers(): Flow<List<Supplier>>

    @Query("SELECT * FROM suppliers WHERE upper(trim(documentId)) = upper(trim(:documentId)) OR (trim(:documentId) = '' AND trim(documentId) = '' AND lower(trim(name)) = lower(trim(:name))) LIMIT 1")
    suspend fun findExisting(documentId: String, name: String): Supplier?

    @Query("DELETE FROM suppliers WHERE id NOT IN (SELECT MIN(id) FROM suppliers GROUP BY CASE WHEN trim(documentId) = '' THEN 'N:' || lower(trim(name)) ELSE 'D:' || upper(trim(documentId)) END)")
    suspend fun dedupeSuppliers(): Int
}
