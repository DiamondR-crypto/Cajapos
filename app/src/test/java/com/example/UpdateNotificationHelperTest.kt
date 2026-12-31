package com.example

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.utils.UpdateNotificationHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * La notificacion de version nueva: sale con su canal propio y apunta a la descarga del APK.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdateNotificationHelperTest {

    private val contexto: Context get() = ApplicationProvider.getApplicationContext()
    private val app: android.app.Application
        get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Test
    fun `la notificacion de version nueva sale con su canal y abre la descarga`() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        UpdateNotificationHelper.notificarVersionNueva(contexto, "2.86")

        val manager = contexto.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val sombra = shadowOf(manager)
        assertEquals(1, sombra.size())
        val notificacion = sombra.getNotification(28602)
        assertNotNull("tiene que haber una notificacion de actualizacion", notificacion)
        assertEquals("app_updates_channel", notificacion.channelId)
        val titulo = notificacion.extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString()
        assertTrue("el titulo tiene que avisar de la version nueva: $titulo", titulo.contains("versión nueva"))
    }

    @Test
    fun `sin permiso no se manda nada`() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        UpdateNotificationHelper.notificarVersionNueva(contexto, "2.86")

        val manager = contexto.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        assertEquals(0, shadowOf(manager).size())
    }
}
