package com.example.utils

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.R
import com.example.data.update.Actualizaciones

/**
 * Avisa por notificacion que hay una version nueva publicada.
 *
 * Es un canal aparte del de stock y del de pedidos: si el usuario silencia las actualizaciones no
 * pierde los otros avisos. Al tocarla abre la descarga del APK, igual que el boton de la app.
 */
object UpdateNotificationHelper {

    private const val CHANNEL_ID = "app_updates_channel"
    private const val CHANNEL_NAME = "Actualizaciones de la app"
    private const val CHANNEL_DESC = "Avisa cuando hay una versión nueva de la app publicada."
    private const val NOTIFICATION_ID = 28602

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = CHANNEL_DESC
                enableVibration(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun notificarVersionNueva(context: Context, versionInstalada: String) {
        if (!StockAlertNotificationHelper.hasPostNotificationPermission(context)) return
        ensureChannel(context)

        val abrirDescarga = Intent(Intent.ACTION_VIEW, Uri.parse(Actualizaciones.URL_DESCARGA)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            abrirDescarga,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cuerpo = "Toca para descargar la versión nueva e instalarla encima. " +
            "No hace falta desinstalar ni volver a registrar nada. Tenés la $versionInstalada."

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_inventory_alert)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setContentTitle("Hay una versión nueva de la app")
            .setContentText(cuerpo)
            .setStyle(NotificationCompat.BigTextStyle().bigText(cuerpo))

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
        } catch (_: SecurityException) {
            // Permiso revocado mientras la app estaba abierta.
        }
    }
}
