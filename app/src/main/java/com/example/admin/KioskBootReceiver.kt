package com.example.admin

import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.MainActivity
import com.example.data.local.PreferencesManager

/**
 * Al arrancar el telefono, si el modo kiosco esta prendido y la app es duena del dispositivo,
 * deja la lista de paquetes permitidos y abre la app para que vuelva a entrar en kiosco sola.
 *
 * El bloqueo de tarea (lock task) es estado de ejecucion: se pierde al reiniciar. Sin esto, el
 * telefono abriria la app pero con los botones del sistema funcionando.
 *
 * No bloquea nada si el interruptor esta apagado, si la licencia no esta vigente o si la app no
 * es duena. La salida sigue estando en Ajustes > Modo kiosco.
 */
class KioskBootReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "KioskBootReceiver"
        const val EXTRA_ENTRAR_KIOSCO = "entrar_kiosco_al_arrancar"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val accion = intent.action ?: return
        val esArranque = accion == Intent.ACTION_BOOT_COMPLETED ||
            accion == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            accion == "android.intent.action.QUICKBOOT_POWERON" ||
            accion == "com.htc.intent.action.QUICKBOOT_POWERON"
        if (!esArranque) return

        try {
            val prefs = PreferencesManager(context.applicationContext)
            if (!prefs.kioskEnabled) {
                Log.i(TAG, "Modo kiosco apagado: no se bloquea nada al arrancar.")
                return
            }
            if (!prefs.isLicensed) {
                Log.i(TAG, "Licencia no vigente: no se bloquea al arrancar.")
                return
            }
            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            if (dpm == null || dpm.isDeviceOwnerApp(context.packageName) != true) {
                Log.i(TAG, "La app no es duena del dispositivo: no se bloquea al arrancar.")
                return
            }

            // Lista permitida: la app y los accesos del kiosco.
            dpm.setLockTaskPackages(
                CajaposDeviceAdminReceiver.componente(context),
                AccesosKiosco.paquetesPermitidos(context)
            )

            // Se abre la app marcada para que entre en kiosco en cuanto este en pantalla.
            val abrir = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra(EXTRA_ENTRAR_KIOSCO, true)
            }
            context.startActivity(abrir)
            Log.i(TAG, "Kiosco pedido al arrancar el telefono.")
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo preparar el kiosco al arrancar: ${e.message}")
        }
    }
}
