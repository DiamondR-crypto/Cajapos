package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesManager
import com.example.data.remote.PosApplySaleRpcParams
import com.example.data.remote.PosApplySaleResponse
import com.example.data.remote.PosApplyStockDeltaRpcParams
import com.example.data.remote.SupaProduct
import com.example.data.repository.AppRepository
import com.example.data.repository.SupabaseOutboxGateway
import com.example.data.repository.SupabaseOutboxHelper
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * El stock de un producto no puede viajar como valor absoluto: una escritura atrasada de la cola
 * no tiene que poder pisar un stock mas nuevo. Fue lo que dejo el airpods en 0 en la nube.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StockSinPisadasTest {

    private lateinit var context: Context
    private lateinit var prefs: PreferencesManager
    private lateinit var database: AppDatabase
    private lateinit var repository: AppRepository
    private lateinit var outbox: SupabaseOutboxHelper

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; isLenient = true }
    private val ownerEmail = "dueno@tienda.com"
    private val ownerUid = "uid_dueno"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("pos_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        prefs = PreferencesManager(context)
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AppRepository(database, prefs)
        outbox = SupabaseOutboxHelper(repository.pendingWriteDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    private inner class FakeGateway : SupabaseOutboxGateway {
        val products = linkedMapOf<String, SupaProduct>()
        val upserts = mutableListOf<String>()
        var stockDeltas = 0

        override suspend fun applySaleRpc(params: PosApplySaleRpcParams): PosApplySaleResponse =
            PosApplySaleResponse(applied = true)

        override suspend fun applyStockDeltaRpc(params: PosApplyStockDeltaRpcParams): Double? {
            stockDeltas++
            val p = products[params.p_product_id] ?: return null
            val next = maxOf(0.0, p.stock + params.p_delta)
            products[params.p_product_id] = p.copy(stock = next)
            return next
        }

        override suspend fun upsertJson(tableName: String, payloadElement: JsonElement, ignoreDuplicates: Boolean) {
            if (tableName != "pos_products") return
            val obj = payloadElement as JsonObject
            val id = obj["id"]?.jsonPrimitive?.content ?: return
            upserts.add(id)
            // Igual que Supabase: sin la columna stock, el valor que ya estaba no se toca.
            val stock = obj["stock"]?.jsonPrimitive?.contentOrNull
            val existing = products[id]
            if (existing == null) {
                products[id] = json.decodeFromJsonElement(SupaProduct.serializer(), obj)
            } else if (stock != null) {
                products[id] = existing.copy(stock = stock.toDoubleOrNull() ?: existing.stock)
            }
        }

        override suspend fun deleteRow(tableName: String, idColumn: String, id: String, ownerEmail: String) {
            products.remove(id)
        }
    }

    private fun productDto(code: String, stock: Double) = SupaProduct(
        id = "p:${code.lowercase()}",
        ownerEmail = ownerEmail,
        ownerUid = ownerUid,
        code = code,
        name = "Airpods Pro 2",
        category = "Tecnologia",
        priceUsd = 8.12,
        costPriceUsd = 5.0,
        stock = stock
    )

    // 1) Una fila vieja con stock absoluto no pisa el stock de la nube.
    @Test
    fun una_escritura_vieja_no_pisa_el_stock() = runBlocking {
        val gateway = FakeGateway()
        val dto = productDto("P-77367", stock = 2.0)
        gateway.products[dto.id] = dto

        // Cola vieja: fila completa con stock 0 (como la dejaba la version anterior).
        outbox.enqueueUpsert("pos_products", dto.id, json.encodeToString(dto.copy(stock = 0.0)))
        outbox.flushDueWrites(gateway, ownerEmail, ignoreBackoff = true)

        assertEquals(2.0, gateway.products[dto.id]!!.stock, 1e-6)
    }

    // 2) La cola se queda con una sola escritura por producto: la mas nueva.
    @Test
    fun la_cola_descarta_la_fila_vieja_del_mismo_producto() = runBlocking {
        val dto = productDto("P-77367", stock = 0.0)
        outbox.enqueueUpsert("pos_products", dto.id, json.encodeToString(dto.copy(name = "Viejo")))
        outbox.enqueueUpsert("pos_products", dto.id, json.encodeToString(dto.copy(name = "Nuevo")))

        val pending = repository.pendingWriteDao().getAllPendingWrites()
        assertEquals(1, pending.size)
        assertTrue(pending.first().payloadJson.contains("Nuevo"))
    }

    // 3) Mientras una escritura del producto esta en espera, la nueva no se adelanta.
    @Test
    fun no_pasa_una_nueva_mientras_la_vieja_esta_en_espera() = runBlocking {
        val gateway = FakeGateway()
        val dto = productDto("P-77367", stock = 2.0)

        outbox.enqueueUpsert("pos_products", dto.id, json.encodeToString(dto.copy(name = "Vieja")))
        val vieja = repository.pendingWriteDao().getAllPendingWrites().first()
        repository.pendingWriteDao().markFailedAttempt(
            id = vieja.id,
            attempts = 1,
            lastError = "sin red",
            nextAttemptAtMs = System.currentTimeMillis() + 60_000L
        )

        // Otra escritura del mismo producto, de otra tabla para que no la agrupe el punto 2.
        outbox.enqueueDelete("pos_products", dto.id)
        outbox.flushDueWrites(gateway, ownerEmail, ignoreBackoff = false)

        assertEquals(0, gateway.upserts.size)
        assertNull(gateway.products[dto.id])
        // La vieja sigue en espera y el borrado tambien: no se adelanto.
        val pendientes = repository.pendingWriteDao().getAllPendingWrites()
        assertEquals(2, pendientes.size)
    }
}
