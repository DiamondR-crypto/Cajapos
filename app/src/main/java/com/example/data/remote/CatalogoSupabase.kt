package com.example.data.remote

import android.content.Context
import android.content.SharedPreferences
import com.example.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.SessionManager
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.providers.builtin.IDToken
import io.github.jan.supabase.auth.user.UserSession
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.storage.Storage
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Almacén de sesión aislado para el cliente de Supabase del catálogo (SmartList286).
 * Usa su propio SharedPreferences ("catalogo_auth") y clave ("sesion") para no pisar
 * jamás la sesión de Google del cliente principal en CloudSyncRepository.
 */
class CatalogoPrefsSessionManager(
    context: Context,
    prefsName: String = "catalogo_auth",
    private val key: String = "sesion"
) : SessionManager {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    override suspend fun saveSession(session: UserSession) {
        val raw = json.encodeToString(session)
        prefs.edit().putString(key, raw).apply()
    }

    override suspend fun loadSession(): UserSession? {
        val raw = prefs.getString(key, null) ?: return null
        return try {
            json.decodeFromString<UserSession>(raw)
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun deleteSession() {
        prefs.edit().remove(key).apply()
    }
}

/**
 * Segundo cliente Supabase dedicado exclusivamente a SmartList286.
 * No comparte sesión ni almacén con el cliente principal.
 */
class CatalogoSupabase(context: Context) {

    private val appContext = context.applicationContext

    val client: SupabaseClient by lazy {
        createSupabaseClient(
            supabaseUrl = BuildConfig.SUPABASE_URL.trim(),
            supabaseKey = BuildConfig.SUPABASE_KEY.trim()
        ) {
            install(Postgrest)
            install(Storage)
            install(Auth) {
                sessionManager = CatalogoPrefsSessionManager(
                    context = appContext,
                    prefsName = "catalogo_auth",
                    key = "sesion"
                )
            }
        }
    }

    fun isConfigured(): Boolean {
        val url = BuildConfig.SUPABASE_URL.trim()
        val key = BuildConfig.SUPABASE_KEY.trim()
        return url.isNotBlank() &&
            url.startsWith("https://") &&
            !url.contains("demo.supabase.co", ignoreCase = true) &&
            !url.contains("example", ignoreCase = true) &&
            key.isNotBlank() &&
            key != "demo-key" &&
            !key.contains("demo", ignoreCase = true)
    }

    suspend fun sesionActual(): UserSession? {
        if (!isConfigured()) return null
        return try {
            client.auth.currentSessionOrNull() ?: client.auth.sessionManager.loadSession()
        } catch (_: Exception) {
            null
        }
    }

    suspend fun cargarSesionGuardada(): Boolean {
        if (!isConfigured()) return false
        return try {
            client.auth.loadFromStorage()
        } catch (_: Exception) {
            false
        }
    }

    suspend fun entrarConCorreo(email: String, password: String): Result<UserSession> {
        if (!isConfigured()) {
            return Result.failure(IllegalStateException("Supabase no está configurado en esta compilación."))
        }
        return try {
            client.auth.signInWith(Email) {
                this.email = email.trim()
                this.password = password
            }
            val session = client.auth.currentSessionOrNull()
                ?: return Result.failure(IllegalStateException("No se pudo iniciar la sesión del catálogo."))
            Result.success(session)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Firma el cliente del catálogo con el mismo ID token de Google del cliente principal.
     * Así negocios, productos y pedidos de la tienda funcionan con el ingreso de Google,
     * sin pedir una contraseña aparte. Cada cliente guarda su propia sesión.
     */
    suspend fun entrarConIdTokenGoogle(idToken: String): Result<UserSession> {
        if (!isConfigured()) {
            return Result.failure(IllegalStateException("Supabase no está configurado en esta compilación."))
        }
        val token = idToken.trim()
        if (token.isBlank()) {
            return Result.failure(IllegalArgumentException("Token de Google vacío."))
        }
        return try {
            client.auth.signInWith(IDToken) {
                this.idToken = token
                provider = Google
            }
            val session = client.auth.currentSessionOrNull()
                ?: return Result.failure(IllegalStateException("El catálogo no devolvió una sesión activa."))
            Result.success(session)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun salir() {
        if (!isConfigured()) return
        try {
            client.auth.signOut()
        } catch (_: Exception) {
        }
        try {
            client.auth.sessionManager.deleteSession()
        } catch (_: Exception) {
        }
    }

    fun usuarioId(): String? {
        if (!isConfigured()) return null
        return try {
            client.auth.currentUserOrNull()?.id
                ?: client.auth.currentSessionOrNull()?.user?.id
        } catch (_: Exception) {
            null
        }
    }

    fun usuarioEmail(): String? {
        if (!isConfigured()) return null
        return try {
            client.auth.currentUserOrNull()?.email
                ?: client.auth.currentSessionOrNull()?.user?.email
        } catch (_: Exception) {
            null
        }
    }
}
