package com.example.ui.settings

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PhonelinkLock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.PosViewModel

/**
 * Modo kiosco, nivel 1: lo que se puede probar sin computadora.
 *
 * - La app se ofrece como pantalla de inicio, para que al prender el telefono abra sola.
 * - Fijar en pantalla (screen pinning del sistema) al abrir o a mano, con salida clara.
 * - Todo se puede prender y apagar: nada queda forzado para todos.
 *
 * El nivel de verdad (administrador de dispositivos, lock task, enrolamiento por QR) esta
 * documentado en docs/modo-kiosco.md y todavia no esta construido.
 */
@Composable
fun KioskSettingsCard(
    viewModel: PosViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val prefs = viewModel.prefs

    var kioskEnabled by remember { mutableStateOf(prefs.kioskEnabled) }
    var pinOnStart by remember { mutableStateOf(prefs.kioskPinOnStart) }
    var esInicio by remember { mutableStateOf(esPantallaDeInicio(context)) }
    var fijadaAhora by remember { mutableStateOf(estaFijadaEnPantalla(context)) }
    var esDueno by remember { mutableStateOf(esDuenoDeDispositivo(context)) }
    var inicioPersistente by remember { mutableStateOf(hayInicioPersistente(context)) }
    // El paquete instalado y la clase del receptor no siempre coinciden con lo que uno escribe:
    // el comando se arma con los datos reales del APK para que no falle por un nombre mal puesto.
    val comandoDueno = "adb shell dpm set-device-owner " + context.packageName + "/" +
        com.example.admin.CajaposDeviceAdminReceiver::class.java.name
    val comandoQuitar = "adb shell dpm remove-active-admin " + context.packageName + "/" +
        com.example.admin.CajaposDeviceAdminReceiver::class.java.name

    fun actividad(): Activity? {
        var ctx = context
        while (ctx is android.content.ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        modifier = modifier.fillMaxWidth().testTag("kiosk_settings_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    Icons.Filled.PhonelinkLock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Column {
                    Text("Modo kiosco (punto de venta dedicado)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        "Para dejar el teléfono solo para la caja. Se prende y se apaga cuando quieras.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Interruptor general
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                    Text("Activar modo kiosco", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text(
                        if (kioskEnabled) "Activo: la app ofrece abrir sola y fijarse en pantalla."
                        else "Apagado: la app se comporta como una app normal.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = kioskEnabled,
                    onCheckedChange = { valor ->
                        kioskEnabled = valor
                        prefs.kioskEnabled = valor
                        if (!valor) {
                            prefs.kioskPinOnStart = false
                            pinOnStart = false
                        }
                    },
                    modifier = Modifier.testTag("kiosk_enabled_switch")
                )
            }

            if (kioskEnabled) {
                // 1) Abrir sola al prender el equipo
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("1. Abrir sola al prender el teléfono", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                        Text(
                            if (esInicio) "Ahora mismo la app es la pantalla de inicio de este teléfono."
                            else "Ahora mismo el teléfono abre con otra pantalla de inicio. Elige esta app en la lista.",
                            fontSize = 11.sp,
                            color = if (esInicio) Color(0xFF059669) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    try {
                                        context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
                                    } catch (_: Exception) {
                                        Toast.makeText(
                                            context,
                                            "Abre Ajustes del teléfono > Aplicaciones > Aplicación de inicio y elige SmartPOS286.",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                },
                                modifier = Modifier.defaultMinSizeFixed().testTag("kiosk_home_settings"),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Elegir app de inicio", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = { esInicio = esPantallaDeInicio(context) },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Comprobar", fontSize = 12.sp)
                            }
                        }
                    }
                }

                // 2) Fijar en pantalla
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("2. Fijar en pantalla", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                        Text(
                            "El teléfono queda mostrando solo esta app hasta que la sueltes. Android pide confirmar la primera vez.",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Fijar al abrir la app", fontSize = 12.sp)
                            Switch(
                                checked = pinOnStart,
                                onCheckedChange = { valor ->
                                    pinOnStart = valor
                                    prefs.kioskPinOnStart = valor
                                },
                                modifier = Modifier.testTag("kiosk_pin_on_start_switch")
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val act = actividad()
                                    if (act == null) {
                                        Toast.makeText(context, "No se pudo fijar la pantalla desde aquí.", Toast.LENGTH_SHORT).show()
                                        return@Button
                                    }
                                    try {
                                        act.startLockTask()
                                        fijadaAhora = estaFijadaEnPantalla(context)
                                    } catch (e: Exception) {
                                        Toast.makeText(
                                            context,
                                            "El teléfono no dejó fijar la pantalla: ${e.localizedMessage ?: "error"}",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                modifier = Modifier.testTag("kiosk_pin_now")
                            ) {
                                Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Fijar ahora", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    val act = actividad()
                                    try {
                                        act?.stopLockTask()
                                    } catch (_: Exception) {
                                    }
                                    fijadaAhora = estaFijadaEnPantalla(context)
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("kiosk_unpin")
                            ) {
                                Icon(Icons.Filled.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Soltar", fontSize = 12.sp)
                            }
                        }

                        Text(
                            if (fijadaAhora) "Ahora mismo está fijada en pantalla. Para salir: este botón Soltar, o atrás y vista de apps mantenidos."
                            else "No está fijada. Para fijarla, toca Fijar ahora (Android te va a pedir confirmar).",
                            fontSize = 11.sp,
                            color = if (fijadaAhora) Color(0xFF059669) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // 3) Nivel de verdad: dueño del dispositivo
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("3. Kiosco de verdad (dueño del dispositivo)", fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                        Text(
                            if (esDueno) {
                                "Este teléfono ya reconoce a la app como dueño. Aquí el kiosco se bloquea de verdad: nadie sale sin permiso."
                            } else {
                                "Falta un paso por computadora, una sola vez por USB:\n$comandoDueno\nEl paso a paso está en docs/modo-kiosco.md."
                            },
                            fontSize = 11.sp,
                            color = if (esDueno) Color(0xFF059669) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    val act = actividad()
                                    if (act == null) {
                                        Toast.makeText(context, "No se pudo entrar al kiosco desde aquí.", Toast.LENGTH_SHORT).show()
                                        return@Button
                                    }
                                    // Con la app como duena se fija el inicio de forma persistente:
                                    // asi el boton Home vuelve siempre a la app, no al lanzador.
                                    inicioPersistente = fijarInicioPersistente(context)
                                    val ok = entrarEnKioscoFuerte(context, act)
                                    fijadaAhora = estaFijadaEnPantalla(context)
                                    if (!ok) {
                                        Toast.makeText(
                                            context,
                                            "Este teléfono todavía no tiene a la app como dueño. Hace falta el paso por USB.",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                },
                                enabled = esDueno,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB91C1C)),
                                modifier = Modifier.testTag("kiosk_strong_enter")
                            ) {
                                Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Entrar en kiosco", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    // Se saca el inicio persistente para no dejar el telefono
                                    // secuestrado: vuelve a abrir el lanzador de siempre.
                                    quitarInicioPersistente(context)
                                    inicioPersistente = hayInicioPersistente(context)
                                    try {
                                        actividad()?.stopLockTask()
                                    } catch (_: Exception) {
                                    }
                                    fijadaAhora = estaFijadaEnPantalla(context)
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("kiosk_strong_exit")
                            ) {
                                Icon(Icons.Filled.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Salir del kiosco", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    esDueno = esDuenoDeDispositivo(context)
                                    inicioPersistente = hayInicioPersistente(context)
                                },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Comprobar", fontSize = 12.sp)
                            }
                        }
                        Text(
                            if (inicioPersistente) {
                                "Inicio persistente: PUESTO. El botón Home abre esta app aunque el teléfono tenga otro lanzador."
                            } else {
                                "Inicio persistente: no puesto. Mientras no se ponga, el botón Home puede irse al lanzador de fábrica."
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (inicioPersistente) Color(0xFF059669) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "Para quitar el dueño (por ejemplo si hay que devolver el teléfono):\n$comandoQuitar\nUn restablecimiento de fábrica también lo saca.",
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(Modifier.height(2.dp))
                Text(
                    "Salida del dueño: en Ajustes > Modo kiosco, Soltar. Si el teléfono se reinicia, el kiosco se suelta solo hasta que se vuelva a fijar.",
                    fontSize = 10.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun Modifier.defaultMinSizeFixed(): Modifier = this.height(40.dp)

/** Si esta app es la pantalla de inicio elegida en el teléfono. */
private fun esPantallaDeInicio(context: Context): Boolean {
    return try {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resuelto = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }
        resuelto?.activityInfo?.packageName == context.packageName
    } catch (_: Exception) {
        false
    }
}

/** Si la actividad esta fijada en pantalla ahora mismo. */
private fun estaFijadaEnPantalla(context: Context): Boolean {
    return try {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        am?.lockTaskModeState != android.app.ActivityManager.LOCK_TASK_MODE_NONE
    } catch (_: Exception) {
        false
    }
}

/** Si esta app es dueña del dispositivo (modo kiosco de verdad habilitado). */
private fun esDuenoDeDispositivo(context: Context): Boolean {
    return try {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        dpm?.isDeviceOwnerApp(context.packageName) == true
    } catch (_: Exception) {
        false
    }
}

/**
 * Kiosco de verdad: con la app como dueña del dispositivo se permite la tarea bloqueada para
 * esta app y se entra sin que el usuario pueda salir por los gestos del sistema.
 */
private fun entrarEnKioscoFuerte(context: Context, activity: Activity): Boolean {
    return try {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return false
        if (dpm.isDeviceOwnerApp(context.packageName) != true) return false
        dpm.setLockTaskPackages(
            com.example.admin.CajaposDeviceAdminReceiver.componente(context),
            arrayOf(context.packageName)
        )
        activity.startLockTask()
        true
    } catch (_: Exception) {
        false
    }
}

/** Filtro del inicio: lo que Android usa para el boton Home. */
private fun filtroInicio(): IntentFilter = IntentFilter(Intent.ACTION_MAIN).apply {
    addCategory(Intent.CATEGORY_HOME)
    addCategory(Intent.CATEGORY_DEFAULT)
}

/**
 * Con la app como duena del dispositivo, la deja fijada como pantalla de inicio de forma
 * persistente. Es lo que hace que el boton Home vuelva siempre a la app y no al lanzador.
 */
private fun fijarInicioPersistente(context: Context): Boolean {
    return try {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return false
        if (dpm.isDeviceOwnerApp(context.packageName) != true) return false
        val principal = ComponentName(context.packageName, "com.example.MainActivity")
        dpm.addPersistentPreferredActivity(
            com.example.admin.CajaposDeviceAdminReceiver.componente(context),
            filtroInicio(),
            principal
        )
        true
    } catch (_: Exception) {
        false
    }
}

/** Saca el inicio persistente para no dejar el telefono secuestrado. */
private fun quitarInicioPersistente(context: Context): Boolean {
    return try {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return false
        if (dpm.isDeviceOwnerApp(context.packageName) != true) return false
        dpm.clearPackagePersistentPreferredActivities(
            com.example.admin.CajaposDeviceAdminReceiver.componente(context),
            context.packageName
        )
        true
    } catch (_: Exception) {
        false
    }
}

/** Si el inicio persistente de esta app esta puesto. */
private fun hayInicioPersistente(context: Context): Boolean {
    return try {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            ?: return false
        if (dpm.isDeviceOwnerApp(context.packageName) != true) return false
        val admin = com.example.admin.CajaposDeviceAdminReceiver.componente(context)
        val userId = android.os.Process.myUserHandle().hashCode()
        dpm.getPersistentPreferredActivities(admin, userId)
            .any { it.component?.packageName == context.packageName }
    } catch (_: Exception) {
        false
    }
}
