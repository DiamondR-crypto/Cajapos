package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.PreferencesManager
import com.example.utils.ExportGate
import com.example.utils.PosTerminalExportUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LimitsAndTrialTest {

    private lateinit var context: Context
    private lateinit var prefs: PreferencesManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        prefs = PreferencesManager(context)
        prefs.isLicensed = false
        prefs.firstLaunchAt = 0L
        prefs.isDeviceLimitBlocked = false
    }

    @Test
    fun exportGate_freshInstallAndWithin15Days_notExpired() {
        assertFalse(ExportGate.isTrialExpired(context))

        prefs.firstLaunchAt = System.currentTimeMillis() - 10L * 24L * 60L * 60L * 1000L
        assertFalse(ExportGate.isTrialExpired(context))
    }

    @Test
    fun exportGate_after16DaysUnlicensed_blocksExports() {
        prefs.firstLaunchAt = System.currentTimeMillis() - 16L * 24L * 60L * 60L * 1000L
        assertTrue(ExportGate.isTrialExpired(context))

        assertNull(PosTerminalExportUtils.createExportFile(context, "a,b", "CSV"))
        val targetUri = Uri.fromFile(File(context.cacheDir, "blocked_test.csv"))
        assertFalse(PosTerminalExportUtils.writeExportToUri(context, targetUri, "a,b", "CSV"))
    }

    @Test
    fun exportGate_after16DaysLicensed_allowsExports() {
        prefs.firstLaunchAt = System.currentTimeMillis() - 16L * 24L * 60L * 60L * 1000L
        prefs.isLicensed = true
        assertFalse(ExportGate.isTrialExpired(context))

        val file = PosTerminalExportUtils.createExportFile(context, "a,b", "CSV")
        assertTrue(file != null && file.exists())
        file?.delete()
    }

    @Test
    fun preferences_defaultsAndPersistence() {
        assertFalse(prefs.isDeviceLimitBlocked)
        prefs.isDeviceLimitBlocked = true
        assertTrue(PreferencesManager(context).isDeviceLimitBlocked)

        val now = System.currentTimeMillis()
        prefs.firstLaunchAt = now
        assertEquals(now, PreferencesManager(context).firstLaunchAt)
    }
}
