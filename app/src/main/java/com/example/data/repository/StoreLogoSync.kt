package com.example.data.repository

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import com.example.data.local.PreferencesManager
import com.example.data.remote.SupaStoreLogo
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Logo de la tienda compartido entre la app y la web.
 *
 * Vive en la fila de pos_company_profiles de la cuenta, en sus propias columnas
 * (logoDataUrl y logoUpdatedAtMs), con un DTO aparte igual que la imprenta: asi el
 * guardado del perfil de empresa no lo pisa cuando se sincroniza desde el telefono.
 *
 * Se sube como data URL ya reducida (maximo 512 px de lado, JPEG) para que quepa
 * comodo en la columna y la web lo pueda mostrar tal cual en el ticket y el PDF.
 */
object StoreLogoSync {
    private const val TAG = "StoreLogoSync"
    private const val TABLE = "pos_company_profiles"
    private const val MAX_SIDE_PX = 512
    private const val JPEG_QUALITY = 85

    /** Convierte el archivo elegido por el usuario en un data URL reducido. */
    fun encodeFileToDataUrl(context: android.content.Context, path: String): String {
        if (path.isBlank()) return ""
        return try {
            val file = File(path)
            if (!file.exists()) return ""
            val original = BitmapFactory.decodeFile(path) ?: return ""
            val scale = minOf(
                1f,
                MAX_SIDE_PX.toFloat() / maxOf(original.width, original.height).coerceAtLeast(1)
            )
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    original,
                    (original.width * scale).toInt().coerceAtLeast(1),
                    (original.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                original
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            val bytes = out.toByteArray()
            val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
            "data:image/jpeg;base64,$encoded"
        } catch (e: Exception) {
            Log.d(TAG, "No se pudo preparar el logo: ${e.message}")
            ""
        }
    }

    /** Guarda el data URL de la cuenta como archivo local y devuelve la ruta. */
    fun writeDataUrlToFile(prefs: PreferencesManager, dataUrl: String): String {
        if (dataUrl.isBlank()) return ""
        return try {
            val commaIndex = dataUrl.indexOf(',')
            if (commaIndex <= 0) return ""
            val header = dataUrl.substring(0, commaIndex)
            val payload = dataUrl.substring(commaIndex + 1)
            val bytes = Base64.decode(payload, Base64.DEFAULT)
            val extension = if (header.contains("png", ignoreCase = true)) "png" else "jpg"
            val file = File(prefs.appContext.filesDir, "store_logo_cuenta.$extension")
            file.writeBytes(bytes)
            file.absolutePath
        } catch (e: Exception) {
            Log.d(TAG, "No se pudo guardar el logo de la cuenta: ${e.message}")
            ""
        }
    }

    /** Baja el logo de la cuenta si es mas nuevo que el de este equipo. */
    suspend fun pull(client: SupabaseClient, ownerEmail: String, prefs: PreferencesManager): Boolean {
        val email = ownerEmail.trim().lowercase()
        if (email.isBlank()) return false
        return try {
            val rows = client.postgrest[TABLE]
                .select { filter { eq("ownerEmail", email) } }
                .decodeList<SupaStoreLogo>()
            val remote = rows.firstOrNull() ?: return false
            if (remote.logoDataUrl.isBlank()) return false
            if (remote.logoUpdatedAtMs <= prefs.storeLogoUpdatedAtMs) return false
            val path = writeDataUrlToFile(prefs, remote.logoDataUrl)
            if (path.isBlank()) return false
            prefs.storeLogoPath = path
            prefs.storeLogoDataUrl = remote.logoDataUrl
            prefs.storeLogoUpdatedAtMs = remote.logoUpdatedAtMs
            true
        } catch (e: Exception) {
            Log.d(TAG, "No se pudo bajar el logo de la cuenta: ${e.message}")
            false
        }
    }

    /** Sube el logo local a la cuenta. */
    suspend fun push(
        client: SupabaseClient,
        ownerEmail: String,
        ownerUid: String,
        prefs: PreferencesManager
    ): Boolean {
        val email = ownerEmail.trim().lowercase()
        if (email.isBlank()) return false
        if (prefs.storeLogoDataUrl.isBlank()) return false
        return try {
            val row = SupaStoreLogo(
                ownerEmail = email,
                ownerUid = ownerUid.trim(),
                logoDataUrl = prefs.storeLogoDataUrl,
                logoUpdatedAtMs = prefs.storeLogoUpdatedAtMs
            )
            client.postgrest[TABLE].upsert(row) { onConflict = "ownerEmail" }
            true
        } catch (e: Exception) {
            Log.d(TAG, "No se pudo subir el logo a la cuenta: ${e.message}")
            false
        }
    }
}
