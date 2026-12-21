package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface CloudIdMappingDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(mapping: CloudIdMapping)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(mappings: List<CloudIdMapping>)

    @Query("SELECT cloudId FROM cloud_id_mappings WHERE entityType = :entityType AND localId = :localId LIMIT 1")
    suspend fun getCloudId(entityType: String, localId: Int): String?

    @Query("SELECT localId FROM cloud_id_mappings WHERE entityType = :entityType AND cloudId = :cloudId LIMIT 1")
    suspend fun getLocalId(entityType: String, cloudId: String): Int?

    @Query("SELECT * FROM cloud_id_mappings WHERE entityType = :entityType")
    suspend fun getAllByType(entityType: String): List<CloudIdMapping>

    @Query("DELETE FROM cloud_id_mappings WHERE entityType = :entityType AND localId = :localId")
    suspend fun deleteByLocalId(entityType: String, localId: Int)
}
