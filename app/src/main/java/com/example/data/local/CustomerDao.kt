package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CustomerDao {
    @Query("SELECT * FROM customers ORDER BY name ASC")
    fun getAllCustomers(): Flow<List<Customer>>

    @Query("SELECT * FROM customers WHERE id = :id LIMIT 1")
    suspend fun getCustomerById(id: Int): Customer?

    @Query("DELETE FROM customers WHERE id = :id")
    suspend fun deleteCustomerById(id: Int)

    @Query("SELECT * FROM customers WHERE documentId = :documentId LIMIT 1")
    suspend fun getCustomerByDocument(documentId: String): Customer?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCustomer(customer: Customer): Long

    @Query("SELECT * FROM customers WHERE upper(trim(documentId)) = upper(trim(:documentId)) OR (trim(:documentId) = '' AND trim(documentId) = '' AND lower(trim(name)) = lower(trim(:name))) LIMIT 1")
    suspend fun findExisting(documentId: String, name: String): Customer?

    @Query("DELETE FROM customers WHERE id NOT IN (SELECT MIN(id) FROM customers GROUP BY CASE WHEN trim(documentId) = '' THEN 'N:' || lower(trim(name)) ELSE 'D:' || upper(trim(documentId)) END)")
    suspend fun dedupeCustomers(): Int
}
