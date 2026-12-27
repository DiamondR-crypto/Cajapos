package com.example.admin

import android.app.admin.DeviceAdminReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.Toast

/**
 * Administrador de dispositivos de Cajapos, para el modo kiosco de verdad (nivel 2).
 *
 * En el manifiesto va con android:testOnly="true" a proposito: asi el dueno puede quitarlo con
 *   adb shell dpm remove-active-admin com.example/.admin.CajaposDeviceAdminReceiver
 * sin tener que restablecer el telefono. Sin testOnly, la unica forma de sacarlo es restablecer
 * de fabrica.
 */
class CajaposDeviceAdminReceiver : DeviceAdminReceiver() {

    companion object {
        private const val TAG = "CajaposDeviceAdmin"

        fun componente(context: Context): ComponentName =
            ComponentName(context.applicationContext, CajaposDeviceAdminReceiver::class.java)
    }

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        Log.i(TAG, "Administrador de dispositivos activado.")
        Toast.makeText(context, "Administrador de Cajapos activado.", Toast.LENGTH_SHORT).show()
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        Log.i(TAG, "Administrador de dispositivos desactivado.")
        Toast.makeText(context, "Administrador de Cajapos desactivado.", Toast.LENGTH_SHORT).show()
    }
}
