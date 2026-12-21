package com.example.utils

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.Order

object OrderNotificationHelper {

    private const val CHANNEL_ID = "order_ready_channel"
    private const val CHANNEL_NAME = "Pedidos listos y entregados"
    private const val CHANNEL_DESC = "Notifica cuando un pedido pasa a estado entregado."
    private const val BASE_NOTIFICATION_ID = 28700

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = CHANNEL_DESC
                    enableVibration(true)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun notifyOrderReady(context: Context, order: Order, ordersLabel: String) {
        if (!StockAlertNotificationHelper.hasPostNotificationPermission(context)) return
        ensureChannel(context)

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            BASE_NOTIFICATION_ID + (order.orderNumber % 1000),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = "$ordersLabel: Pedido #${order.orderNumber} entregado"
        val body = buildString {
            append(order.customerName.ifBlank { "Cliente General" })
            if (order.tableLabel.isNotBlank()) append(" • ${order.tableLabel}")
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_inventory_alert)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(
                BASE_NOTIFICATION_ID + (order.orderNumber % 1000),
                notification
            )
        } catch (_: SecurityException) {
            // Permission revoked at runtime
        }
    }
}
