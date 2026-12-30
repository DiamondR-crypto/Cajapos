package com.example.data.repository

import android.util.Log
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Numero de control compartido entre cajas.
 *
 * El contador vive en Supabase y se pide con una funcion RPC que incrementa y devuelve en una
 * sola operacion. Asi dos cajas que venden al mismo tiempo no sacan el mismo numero y no hay
 * que gastar diez intentos adivinando cual esta libre.
 *
 * Sin conexion (o si la nube no contesta a tiempo) la reserva falla y la emision sigue por el
 * camino de siempre: UltimoDocumento o el numero configurado en Ajustes.
 */
interface ReservaNumeroControl {
    /** Pide el siguiente numero. Falla si no hay sesion, no hay red o la nube no contesta. */
    suspend fun reservar(serie: String, sucursal: String, tipoDocumento: String, desde: Long): Result<Long>

    /** Marca el numero como emitido. Se llama despues de que la imprenta acepto el documento. */
    suspend fun confirmar(numero: Long, serie: String, sucursal: String, tipoDocumento: String)

    /** Suelta un numero reservado que no se llego a emitir. */
    suspend fun devolver(numero: Long, serie: String, sucursal: String, tipoDocumento: String)

    /**
     * Deja el contador compartido en [numero] para que la proxima reserva devuelva ese mismo
     * numero. Se usa cuando el contador quedo adelante de la imprenta.
     */
    suspend fun reiniciar(numero: Long, serie: String, sucursal: String, tipoDocumento: String): Result<Long>
}

class SupabaseReservaNumeroControl(
    private val client: SupabaseClient,
    /** Tope de espera de la nube: pasado esto la emision sigue sin reserva. */
    private val esperaMaximaMs: Long = 8_000
) : ReservaNumeroControl {

    companion object {
        private const val TAG = "ReservaNumeroControl"
        const val RPC_RESERVAR = "pos_reservar_numero_control"
        const val RPC_CONFIRMAR = "pos_confirmar_numero_control"
        const val RPC_DEVOLVER = "pos_devolver_numero_control"
        const val RPC_REINICIAR = "pos_reiniciar_numero_control"
    }

    private fun params(
        numero: Long? = null,
        serie: String,
        sucursal: String,
        tipoDocumento: String,
        desde: Long = 0
    ): JsonObject = buildJsonObject {
        if (numero != null) put("p_numero", numero)
        put("p_serie", serie.trim())
        put("p_sucursal", sucursal.trim())
        put("p_tipo_documento", tipoDocumento.trim().ifBlank { "01" })
        if (numero == null) put("p_desde", desde.coerceAtLeast(0))
    }

    override suspend fun reservar(
        serie: String,
        sucursal: String,
        tipoDocumento: String,
        desde: Long
    ): Result<Long> = try {
        val data = withTimeout(esperaMaximaMs) {
            client.postgrest.rpc(
                RPC_RESERVAR,
                params(serie = serie, sucursal = sucursal, tipoDocumento = tipoDocumento, desde = desde)
            ).data
        }
        val numero = data.trim().trim('"').toLongOrNull()
        if (numero != null) {
            Log.i(TAG, "Numero reservado en la nube: $numero")
            Result.success(numero)
        } else {
            Log.w(TAG, "La reserva no devolvio un numero: $data")
            Result.failure(IllegalStateException("La nube no devolvio un numero de control."))
        }
    } catch (t: Throwable) {
        Log.w(TAG, "No se pudo reservar numero en la nube: ${t.message}")
        Result.failure(t)
    }

    override suspend fun confirmar(numero: Long, serie: String, sucursal: String, tipoDocumento: String) {
        try {
            withTimeout(esperaMaximaMs) {
                client.postgrest.rpc(
                    RPC_CONFIRMAR,
                    params(numero = numero, serie = serie, sucursal = sucursal, tipoDocumento = tipoDocumento)
                )
            }
            Log.i(TAG, "Numero $numero confirmado en la nube")
        } catch (t: Throwable) {
            // Si esto falla el numero ya se emitio igual: el contador queda atras y la
            // proxima reserva vuelve a caer en el, que la imprenta rechaza por duplicado
            // y la app reserva el siguiente.
            Log.w(TAG, "No se pudo confirmar el numero $numero en la nube: ${t.message}")
        }
    }

    override suspend fun devolver(numero: Long, serie: String, sucursal: String, tipoDocumento: String) {
        try {
            withTimeout(esperaMaximaMs) {
                client.postgrest.rpc(
                    RPC_DEVOLVER,
                    params(numero = numero, serie = serie, sucursal = sucursal, tipoDocumento = tipoDocumento)
                )
            }
            Log.i(TAG, "Numero $numero devuelto a la nube")
        } catch (t: Throwable) {
            Log.w(TAG, "No se pudo devolver el numero $numero: ${t.message}")
        }
    }
}

/** Convierte el numero que devuelve la nube al formato del documento (8 cifras por defecto). */
internal fun numeroReservadoComoDocumento(numero: Long, ejemplo: String): String {
    val cifras = Regex("(\\d+)$").find(ejemplo)?.groupValues?.get(1)?.length ?: 8
    val ancho = cifras.coerceAtLeast(numero.toString().length)
    return numero.toString().padStart(ancho, '0')

    override suspend fun reiniciar(
        numero: Long,
        serie: String,
        sucursal: String,
        tipoDocumento: String
    ): Result<Long> = try {
        val data = withTimeout(esperaMaximaMs) {
            client.postgrest.rpc(
                RPC_REINICIAR,
                buildJsonObject {
                    put("p_desde", numero)
                    put("p_serie", serie.trim())
                    put("p_sucursal", sucursal.trim())
                    put("p_tipo_documento", tipoDocumento.trim().ifBlank { "01" })
                }
            ).data
        }
        val quedó = data.trim().trim('"').toLongOrNull()
        Log.i(TAG, "Contador compartido reiniciado: queda en $quedó")
        if (quedó != null) Result.success(quedó) else Result.failure(IllegalStateException("La nube no confirmo el reinicio."))
    } catch (t: Throwable) {
        Log.w(TAG, "No se pudo reiniciar el contador: ${t.message}")
        Result.failure(t)
    }
}
