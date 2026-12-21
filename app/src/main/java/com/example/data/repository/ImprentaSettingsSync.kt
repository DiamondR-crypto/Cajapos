package com.example.data.repository

import android.util.Log
import com.example.data.local.PreferencesManager
import com.example.data.remote.SupaImprentaConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.postgrest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Configuracion de la Imprenta Digital respaldada con la cuenta.
 *
 * Vive en la fila de pos_company_profiles de la cuenta (columnas imprenta*), que es la que ya
 * existe por cuenta. La escribe el dueno y la baja cualquier dispositivo al arrancar, para que un
 * empleado con un telefono nuevo no tenga que volver a escribirla a mano. Si la cuenta todavia no
 * tiene valores de imprenta, se sube la configuracion local una vez; sin conexion, el valor local
 * del dispositivo sigue funcionando como respaldo.
 */
object ImprentaSettingsSync {
    private const val TAG = "ImprentaSettingsSync"
    private const val TABLE = "pos_company_profiles"

    private fun nowIso(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date())
    }

    private fun hasConfig(row: SupaImprentaConfig): Boolean =
        row.imprentaBaseUrl.isNotBlank() || row.imprentaUsuario.isNotBlank() || row.imprentaClave.isNotBlank()

    /** Baja la configuracion de la cuenta. Devuelve true si aplico los valores de la cuenta. */
    suspend fun pull(client: SupabaseClient, ownerEmail: String, prefs: PreferencesManager): Boolean {
        val email = ownerEmail.trim().lowercase()
        if (email.isBlank()) return false
        val rows = client.postgrest[TABLE]
            .select { filter { eq("ownerEmail", email) } }
            .decodeList<SupaImprentaConfig>()
        val remote = rows.firstOrNull()
        if (remote == null) {
            // La cuenta no tiene fila de empresa: se respalda lo que este dispositivo ya tenia.
            if (prefs.hasLocalImprentaSettings()) push(client, email, prefs.ownerUid, prefs)
            return false
        }
        if (!hasConfig(remote) && prefs.hasLocalImprentaSettings()) {
            // La cuenta no tiene imprenta configurada pero este equipo si: se sube.
            push(client, email, prefs.ownerUid, prefs)
            return false
        }
        if (prefs.imprentaSettingsPendingPush) {
            // Hay un cambio local sin subir: no se pisa con la copia de la cuenta.
            push(client, email, prefs.ownerUid, prefs)
            return false
        }
        prefs.isImprentaDigitalEnabled = remote.imprentaEnabled
        prefs.imprentaDigitalBaseUrl = remote.imprentaBaseUrl
        prefs.imprentaDigitalUser = remote.imprentaUsuario
        prefs.imprentaDigitalPassword = remote.imprentaClave
        prefs.imprentaFallbackEmail = remote.imprentaFallbackEmail
        return true
    }

    /** Sube la configuracion local a la cuenta. Deja marcado el pendiente si falla. */
    suspend fun push(client: SupabaseClient, ownerEmail: String, ownerUid: String, prefs: PreferencesManager): Boolean {
        val email = ownerEmail.trim().lowercase()
        if (email.isBlank()) return false
        val row = SupaImprentaConfig(
            ownerEmail = email,
            ownerUid = ownerUid.trim(),
            imprentaEnabled = prefs.isImprentaDigitalEnabled,
            imprentaBaseUrl = prefs.imprentaDigitalBaseUrl.trim(),
            imprentaUsuario = prefs.imprentaDigitalUser.trim(),
            imprentaClave = prefs.imprentaDigitalPassword,
            imprentaSerie = "",
            imprentaAmbiente = "DEMO",
            imprentaFallbackEmail = prefs.imprentaFallbackEmail.trim(),
            imprentaUpdatedAt = nowIso(),
            imprentaUpdatedByDevice = prefs.deviceUniqueId
        )
        return try {
            client.postgrest[TABLE].upsert(row) { onConflict = "ownerEmail" }
            prefs.imprentaSettingsPendingPush = false
            true
        } catch (e: Exception) {
            Log.d(TAG, "No se pudo respaldar la configuracion de imprenta: ${e.message}")
            prefs.imprentaSettingsPendingPush = true
            false
        }
    }
}
