package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.PosViewModel

/**
 * Reportar un error o mandar una sugerencia desde Ajustes.
 *
 * Se guarda en `pos_reportes` (con version, equipo y usuario) y la captura, si la pide, en el
 * bucket privado `reportes`. Va por la cola de escrituras, asi que no se pierde si no hay red.
 */
@Composable
fun ReporteErrorCard(viewModel: PosViewModel) {
    var abierto by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "¿Algo no anda o tenés una idea?",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Contanos qué pasó y nos llega con la versión de la app y el equipo, para poder reproducirlo.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = { abierto = true },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("reportar_error_boton")
            ) {
                Text("Reportar un error o enviar una sugerencia", fontSize = 13.sp)
            }
        }
    }

    if (abierto) {
        DialogoReporte(
            onCerrar = { abierto = false },
            onEnviar = { tipo, mensaje, conCaptura ->
                val contexto = viewModel
                abierto = false
                contexto.enviarReporte(tipo, mensaje, conCaptura)
            }
        )
    }
}

@Composable
private fun DialogoReporte(
    onCerrar: () -> Unit,
    onEnviar: (String, String, Bitmap?) -> Unit
) {
    val contexto = LocalContext.current
    var tipo by remember { mutableStateOf("error") }
    var mensaje by remember { mutableStateOf("") }
    var conCaptura by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onCerrar,
        title = { Text("Reportar un error o una sugerencia", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = tipo == "error",
                        onClick = { tipo = "error" },
                        label = { Text("Es un error") }
                    )
                    FilterChip(
                        selected = tipo == "sugerencia",
                        onClick = { tipo = "sugerencia" },
                        label = { Text("Es una sugerencia") }
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = mensaje,
                    onValueChange = { mensaje = it.take(2000) },
                    label = { Text("Contanos qué pasó o qué te gustaría") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth().testTag("reporte_mensaje")
                )
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = conCaptura, onCheckedChange = { conCaptura = it })
                    Text("Adjuntar una captura de esta pantalla", fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val captura = if (conCaptura) capturarPantalla(contexto) else null
                    onEnviar(tipo, mensaje, captura)
                },
                enabled = mensaje.isNotBlank()
            ) { Text("Enviar") }
        },
        dismissButton = {
            TextButton(onClick = onCerrar) { Text("Cancelar") }
        }
    )
}

/** Dibuja la pantalla actual en un bitmap. Si algo falla, se manda el reporte sin captura. */
private fun capturarPantalla(contexto: Context): Bitmap? {
    val actividad = contexto.findActivity() ?: return null
    return try {
        val vista = actividad.window.decorView
        if (vista.width <= 0 || vista.height <= 0) return null
        val mapa = Bitmap.createBitmap(vista.width, vista.height, Bitmap.Config.ARGB_8888)
        vista.draw(Canvas(mapa))
        mapa
    } catch (t: Throwable) {
        null
    }
}

private fun Context.findActivity(): Activity? {
    var actual: Context? = this
    while (actual is ContextWrapper) {
        if (actual is Activity) return actual
        actual = actual.baseContext
    }
    return null
}
