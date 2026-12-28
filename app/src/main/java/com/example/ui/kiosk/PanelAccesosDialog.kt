package com.example.ui.kiosk

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.admin.AccesosKiosco
import com.example.ui.components.KeyboardAwareDialog

/**
 * Pantalla de accesos del modo kiosco: cuatro botones grandes (WhatsApp, calculadora, llamadas
 * y wifi). No es un lanzador: solo estos atajos.
 *
 * Si una app no esta instalada, su boton sale deshabilitado con el motivo, no falla al tocarlo.
 */
@Composable
fun PanelAccesosDialog(
    onDismiss: () -> Unit,
    /** En kiosco los accesos abren en ventana flotante encima de la caja. */
    ventanaFlotante: Boolean = false
) {
    val context = LocalContext.current
    val accesos = remember(ventanaFlotante) { AccesosKiosco.resolver(context, ventanaFlotante) }

    KeyboardAwareDialog(
        onDismissRequest = onDismiss,
        maxWidth = 560.dp,
        shape = RoundedCornerShape(24.dp),
        tonalElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
        modifier = Modifier.testTag("panel_accesos_dialog")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Accesos", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Atajos del modo kiosco",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Cerrar")
                }
            }

            // Dos columnas con botones grandes
            accesos.chunked(2).forEach { fila ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    fila.forEach { acceso ->
                        val icono = when (acceso.id) {
                            "whatsapp" -> Icons.Filled.Call
                            "calculadora" -> Icons.Filled.Calculate
                            "llamadas" -> Icons.Filled.Call
                            else -> Icons.Filled.Wifi
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (acceso.disponible) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            },
                            border = BorderStroke(
                                1.dp,
                                if (acceso.disponible) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                            ),
                            onClick = {
                                if (!acceso.disponible) return@Surface
                                if (!AccesosKiosco.abrir(context, acceso, ventanaFlotante)) {
                                    Toast.makeText(
                                        context,
                                        "No se pudo abrir ${acceso.etiqueta}.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    onDismiss()
                                }
                            },
                            enabled = acceso.disponible,
                            modifier = Modifier
                                .weight(1f)
                                .height(112.dp)
                                .testTag("acceso_${acceso.id}")
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    icono,
                                    contentDescription = null,
                                    modifier = Modifier.size(30.dp),
                                    tint = if (acceso.disponible) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                )
                                Box(modifier = Modifier.height(6.dp))
                                Text(
                                    acceso.etiqueta,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    textAlign = TextAlign.Center,
                                    color = if (acceso.disponible) MaterialTheme.colorScheme.onSurface
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                )
                                Text(
                                    acceso.detalle,
                                    fontSize = 10.5.sp,
                                    textAlign = TextAlign.Center,
                                    color = if (acceso.disponible) MaterialTheme.colorScheme.onSurfaceVariant
                                    else Color(0xFFB45309)
                                )
                            }
                        }
                    }
                    if (fila.size == 1) {
                        Box(modifier = Modifier.weight(1f))
                    }
                }
            }

            val soporta = remember { AccesosKiosco.soportaVentanaFlotante(context) }
            Text(
                when {
                    !ventanaFlotante ->
                        "Fuera del kiosco los accesos abren a pantalla completa. Wi-Fi siempre abre a pantalla completa: es un panel del sistema."
                    soporta ->
                        "En kiosco, WhatsApp, calculadora y llamadas abren en ventana flotante del tamaño que fija la app, encima de la caja. Wi-Fi abre a pantalla completa: es un panel del sistema."
                    else ->
                        "Este equipo no tiene ventana flotante, así que los accesos abren a pantalla completa. " +
                            "Para tenerla hace falta una vez por USB: adb shell settings put global enable_freeform_support 1 " +
                            "y adb shell settings put global force_resizable_activities 1, y reiniciar el teléfono."
                },
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("accesos_nota_ventana")
            )
            Text(
                "Si una app no está instalada, el botón queda apagado. Los accesos se abren sin salir del kiosco.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
