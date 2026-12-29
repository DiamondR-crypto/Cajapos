package com.example.data.repository

import android.util.Log
import com.example.data.local.PendingWrite
import com.example.data.local.PendingWriteDao
import com.example.data.remote.*
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlin.math.pow

interface SupabaseOutboxGateway {
    suspend fun applySaleRpc(params: PosApplySaleRpcParams): PosApplySaleResponse
    suspend fun applyStockDeltaRpc(params: PosApplyStockDeltaRpcParams): Double?
    suspend fun upsertJson(tableName: String, payloadElement: JsonElement, ignoreDuplicates: Boolean)
    suspend fun deleteRow(tableName: String, idColumn: String, id: String, ownerEmail: String)
}

class PostgrestOutboxGateway(private val client: SupabaseClient) : SupabaseOutboxGateway {
    private val rpcJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    override suspend fun applySaleRpc(params: PosApplySaleRpcParams): PosApplySaleResponse {
        val obj = rpcJson.encodeToJsonElement(PosApplySaleRpcParams.serializer(), params).jsonObject
        val result = client.postgrest.rpc("pos_apply_sale", obj)
        return rpcJson.decodeFromString(PosApplySaleResponse.serializer(), result.data)
    }

    override suspend fun applyStockDeltaRpc(params: PosApplyStockDeltaRpcParams): Double? {
        val obj = rpcJson.encodeToJsonElement(PosApplyStockDeltaRpcParams.serializer(), params).jsonObject
        val result = client.postgrest.rpc("pos_apply_stock_delta", obj)
        return result.data.trim().toDoubleOrNull()
    }

    override suspend fun upsertJson(tableName: String, payloadElement: JsonElement, ignoreDuplicates: Boolean) {
        client.postgrest[tableName].upsert(payloadElement) {
            this.ignoreDuplicates = ignoreDuplicates
        }
    }

    override suspend fun deleteRow(tableName: String, idColumn: String, id: String, ownerEmail: String) {
        client.postgrest[tableName].delete {
            filter {
                eq(idColumn, id)
                eq("ownerEmail", ownerEmail.trim().lowercase())
            }
        }
    }
}

class SupabaseOutboxHelper(private val pendingWriteDao: PendingWriteDao) {

    companion object {
        private const val TAG = "SupabaseOutbox"
        const val OP_UPSERT = "UPSERT"
        const val OP_UPSERT_IGNORE = "UPSERT_IGNORE"
        const val OP_RPC_APPLY_SALE = "RPC_APPLY_SALE"
        const val OP_RPC_STOCK_DELTA = "RPC_STOCK_DELTA"
        const val OP_DELETE = "DELETE"

        /**
         * El stock de un producto nunca viaja como valor absoluto: se mueve solo con el RPC de
         * stock (sumas y restas). Se saca del payload aunque venga de una cola vieja, escrita
         * antes de este cambio, para que no pueda pisar un stock mas nuevo.
         */
        internal fun sanitizeForTable(tableName: String, element: JsonElement): JsonElement {
            if (tableName != "pos_products") return element
            val obj = element as? JsonObject ?: return element
            if (!obj.containsKey("stock")) return element
            return JsonObject(obj - "stock")
        }

        fun computeBackoffMs(attemptCount: Int): Long {
            val exp = 3.0.pow((attemptCount - 1).coerceIn(0, 4))
            return minOf(300_000L, (5_000L * exp).toLong())
        }
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    private val flushMutex = Mutex()

    suspend fun enqueueUpsert(tableName: String, recordId: String, payloadJson: String, ignoreDuplicates: Boolean = false) {
        // Una sola escritura pendiente por registro: si habia una anterior sin salir, se descarta.
        // Asi una fila vieja no puede quedar detras de una nueva y pisarla cuando llega tarde.
        if (recordId.isNotBlank()) {
            pendingWriteDao.deleteByTableOpAndRecord(tableName, OP_UPSERT, recordId)
            pendingWriteDao.deleteByTableOpAndRecord(tableName, OP_UPSERT_IGNORE, recordId)
        }
        pendingWriteDao.enqueue(
            PendingWrite(
                tableName = tableName,
                operation = if (ignoreDuplicates) OP_UPSERT_IGNORE else OP_UPSERT,
                recordId = recordId,
                payloadJson = payloadJson,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun enqueueApplySale(sale: SupaSale, items: List<SupaSaleItem>, deltas: List<PosStockDeltaItem>) {
        val params = PosApplySaleRpcParams(
            p_sale = json.encodeToJsonElement(SupaSale.serializer(), sale),
            p_items = json.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(SupaSaleItem.serializer()), items),
            p_deltas = json.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(PosStockDeltaItem.serializer()), deltas)
        )
        pendingWriteDao.enqueue(
            PendingWrite(
                tableName = "pos_sales",
                operation = OP_RPC_APPLY_SALE,
                recordId = sale.id,
                payloadJson = json.encodeToString(params),
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun enqueueStockDelta(productCloudId: String, delta: Double) {
        if (kotlin.math.abs(delta) < 1e-6 || productCloudId.isBlank()) return
        val params = PosApplyStockDeltaRpcParams(p_product_id = productCloudId, p_delta = delta)
        pendingWriteDao.enqueue(
            PendingWrite(
                tableName = "pos_products",
                operation = OP_RPC_STOCK_DELTA,
                recordId = productCloudId,
                payloadJson = json.encodeToString(params),
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun enqueueDelete(tableName: String, id: String, idColumn: String = "id") {
        val payload = PendingDeletePayload(id = id, idColumn = idColumn)
        pendingWriteDao.enqueue(
            PendingWrite(
                tableName = tableName,
                operation = OP_DELETE,
                recordId = id,
                payloadJson = json.encodeToString(payload),
                createdAt = System.currentTimeMillis()
            )
        )
    }

    /**
     * Flushes due queued writes via [gateway]. Deletes each `PendingWrite` row ONLY when
     * Supabase confirms success; otherwise records attempts & backoff and stops on network failure.
     *
     * @return Pair(flushedCount, hadFailure)
     */
    suspend fun flushDueWrites(
        gateway: SupabaseOutboxGateway,
        ownerEmail: String,
        ignoreBackoff: Boolean = false
    ): Pair<Int, Boolean> = flushMutex.withLock {
        val cleanEmail = ownerEmail.trim().lowercase()
        if (cleanEmail.isBlank()) return@withLock 0 to false
        val due = if (ignoreBackoff) {
            pendingWriteDao.getAllPendingWrites()
        } else {
            pendingWriteDao.getDueWrites(System.currentTimeMillis())
        }
        if (due.isEmpty()) return@withLock 0 to false

        // Registros que todavia tienen una escritura anterior sin salir (en espera por reintento).
        // No se deja pasar la nueva hasta que salga la vieja, para que el orden no se invierta.
        val dueIds = due.map { it.id }.toHashSet()
        val blockedRecords = if (ignoreBackoff) {
            emptySet()
        } else {
            pendingWriteDao.getAllPendingWrites()
                .asSequence()
                .filter { it.id !in dueIds }
                .map { it.tableName to it.recordId }
                .toHashSet()
        }

        var flushed = 0
        for (write in due) {
            if (write.recordId.isNotBlank() && (write.tableName to write.recordId) in blockedRecords) {
                Log.i(TAG, "Se espera la escritura anterior de ${write.tableName}/${write.recordId}")
                continue
            }
            try {
                when (write.operation) {
                    OP_RPC_APPLY_SALE -> {
                        val params = json.decodeFromString<PosApplySaleRpcParams>(write.payloadJson)
                        gateway.applySaleRpc(params)
                    }
                    OP_RPC_STOCK_DELTA -> {
                        val params = json.decodeFromString<PosApplyStockDeltaRpcParams>(write.payloadJson)
                        gateway.applyStockDeltaRpc(params)
                    }
                    OP_UPSERT -> {
                        val el = sanitizeForTable(write.tableName, json.parseToJsonElement(write.payloadJson))
                        gateway.upsertJson(write.tableName, el, ignoreDuplicates = false)
                    }
                    OP_UPSERT_IGNORE -> {
                        val el = sanitizeForTable(write.tableName, json.parseToJsonElement(write.payloadJson))
                        gateway.upsertJson(write.tableName, el, ignoreDuplicates = true)
                    }
                    OP_DELETE -> {
                        val del = json.decodeFromString<PendingDeletePayload>(write.payloadJson)
                        gateway.deleteRow(write.tableName, del.idColumn, del.id, cleanEmail)
                    }
                    else -> {
                        Log.w(TAG, "Operación desconocida en cola: ${write.operation}")
                    }
                }
                pendingWriteDao.deleteById(write.id)
                flushed++
            } catch (e: Exception) {
                val nextAttempts = write.attempts + 1
                val delayMs = computeBackoffMs(nextAttempts)
                pendingWriteDao.markFailedAttempt(
                    id = write.id,
                    attempts = nextAttempts,
                    lastError = (e.message ?: e.javaClass.simpleName).take(300),
                    nextAttemptAtMs = System.currentTimeMillis() + delayMs
                )
                Log.w(TAG, "Fallo enviando cola (${write.tableName}/${write.operation}, intento $nextAttempts): ${e.message}")
                return@withLock flushed to true
            }
        }
        flushed to false
    }
}
