package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.PreferencesManager
import com.example.data.remote.CatalogoPrefsSessionManager
import com.example.data.repository.AppRepository
import com.example.data.repository.CloudSyncRepository
import com.example.ui.PosViewModel
import io.github.jan.supabase.auth.user.UserInfo
import io.github.jan.supabase.auth.user.UserSession
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class SupabaseSessionBlock1Test {

    private lateinit var context: Context
    private lateinit var prefs: PreferencesManager
    private lateinit var database: AppDatabase
    private lateinit var repository: AppRepository
    private lateinit var cloudSyncRepository: CloudSyncRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("pos_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("supabase_pos_auth", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("catalogo_auth", Context.MODE_PRIVATE).edit().clear().commit()
        prefs = PreferencesManager(context)
        database = androidx.room.Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AppRepository(database, prefs)
        cloudSyncRepository = CloudSyncRepository(repository)
    }

    @Test
    fun ownerIdentityPrefs_normalizeEmailLowercaseAndTrimUid() {
        prefs.ownerEmail = "  LeornardCano@Gmail.COM "
        prefs.ownerUid = "  fb_uid_12345  "

        assertEquals("leornardcano@gmail.com", prefs.ownerEmail)
        assertEquals("fb_uid_12345", prefs.ownerUid)
    }

    @Test
    fun signInWithSupabaseGoogle_failsSafelyWhenBlankTokenOrUnconfigured() = runBlocking {
        val result = cloudSyncRepository.signInWithSupabaseGoogle("   ")
        assertTrue(result.isFailure)
        assertFalse(cloudSyncRepository.hasActiveSupabaseSession())
        assertNull(cloudSyncRepository.supabaseUserId())
        assertNull(cloudSyncRepository.supabaseUserEmail())
    }

    @Test
    fun logStartupConfigStatus_matchesIsConfiguredWithoutThrowing() {
        val logged = cloudSyncRepository.logStartupConfigStatus()
        assertEquals(cloudSyncRepository.isConfigured(), logged)
    }

    @Test
    fun resolveInitialBackendMode_defaultsToSupabaseForNewAccountsAndKeepsExisting() {
        assertEquals("SUPABASE", PosViewModel.resolveInitialBackendMode(""))
        assertEquals("SUPABASE", PosViewModel.resolveInitialBackendMode("   "))
        assertEquals("GOOGLE_CLOUD", PosViewModel.resolveInitialBackendMode("GOOGLE_CLOUD"))
        assertEquals("SUPABASE", PosViewModel.resolveInitialBackendMode("SUPABASE"))
    }

    @Test
    fun posAndCatalogSupabaseSessionManagers_areCompletelyIsolated() = runBlocking {
        val posManager = CatalogoPrefsSessionManager(context, prefsName = "supabase_pos_auth", key = "sesion")
        val catalogManager = CatalogoPrefsSessionManager(context, prefsName = "catalogo_auth", key = "sesion")

        val sampleSession = UserSession(
            accessToken = "pos-access-token",
            refreshToken = "pos-refresh-token",
            expiresIn = 3600L,
            tokenType = "bearer",
            user = UserInfo(
                id = "supa-uid-pos",
                aud = "authenticated",
                email = "pos@example.com",
                userMetadata = buildJsonObject {}
            )
        )

        posManager.saveSession(sampleSession)

        assertNotNull(posManager.loadSession())
        assertEquals("pos@example.com", posManager.loadSession()?.user?.email)
        assertNull(catalogManager.loadSession())

        posManager.deleteSession()
        assertNull(posManager.loadSession())
    }
}
