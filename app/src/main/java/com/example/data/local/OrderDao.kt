package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface OrderDao {
    @Query("SELECT * FROM orders ORDER BY createdAtMs DESC, id DESC")
    fun getAllOrders(): Flow<List<Order>>

    @Query("SELECT * FROM orders ORDER BY createdAtMs DESC, id DESC")
    suspend fun getAllOrdersList(): List<Order>

    @Query("SELECT * FROM order_items ORDER BY orderCloudId ASC, position ASC, id ASC")
    fun getAllOrderItems(): Flow<List<OrderItem>>

    @Query("SELECT * FROM order_items ORDER BY orderCloudId ASC, position ASC, id ASC")
    suspend fun getAllOrderItemsList(): List<OrderItem>

    @Query("SELECT * FROM orders WHERE cloudId = :cloudId LIMIT 1")
    suspend fun getOrderByCloudId(cloudId: String): Order?

    @Query("SELECT * FROM orders WHERE id = :id LIMIT 1")
    suspend fun getOrderById(id: Int): Order?

    @Query("SELECT * FROM orders WHERE saleCloudId = :saleCloudId LIMIT 1")
    suspend fun getOrderBySaleCloudId(saleCloudId: String): Order?

    @Query("SELECT * FROM orders WHERE saleLocalId = :saleLocalId AND saleLocalId > 0 LIMIT 1")
    suspend fun getOrderBySaleLocalId(saleLocalId: Int): Order?

    @Query("SELECT COALESCE(MAX(orderNumber), 0) FROM orders")
    suspend fun getMaxOrderNumber(): Int

    @Query("SELECT * FROM order_items WHERE orderCloudId = :orderCloudId ORDER BY position ASC, id ASC")
    suspend fun getItemsByOrderCloudId(orderCloudId: String): List<OrderItem>

    @Query("SELECT * FROM order_items WHERE orderLocalId = :orderLocalId ORDER BY position ASC, id ASC")
    suspend fun getItemsByOrderLocalId(orderLocalId: Int): List<OrderItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrder(order: Order): Long

    @Update
    suspend fun updateOrder(order: Order)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrderItems(items: List<OrderItem>)

    @Query("DELETE FROM order_items WHERE orderCloudId = :orderCloudId")
    suspend fun deleteItemsByOrderCloudId(orderCloudId: String)

    @Query("DELETE FROM order_items WHERE orderLocalId = :orderLocalId")
    suspend fun deleteItemsByOrderLocalId(orderLocalId: Int)

    @Query("DELETE FROM orders WHERE cloudId = :cloudId")
    suspend fun deleteOrderByCloudId(cloudId: String)
}
