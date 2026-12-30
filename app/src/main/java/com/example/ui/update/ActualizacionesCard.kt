package com.example.ui.update

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.campoFondo
import com.example.BuildConfig
import com.example.data.update.Actualizaciones
import com.example.ui.PosViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Tarjeta de Ajustes: buscar actualizaciones y avisar si hay una version nueva o si la app quedo
 * por debajo de la version minima que fija el panel de licencias.
 */
@Composable
fun ActualizacionesCard(viewModel: PosViewModel) {
    val context = LocalContext.current
    val buscando by viewModel.buscandoActualizacion.collectAsState()
    val resultado by viewModel.resultadoActualizacion.collectAsState()
    val hayNueva by viewModel.hayVersionNueva.collectAsState()
    val bloqueo by viewModel.bloqueoVersion.collectAsState()
    val ultimaRevision = viewModel.prefs.ultimaRevisionActualizaciones

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
        modifier = Modifier.fillMaxWidth().testTag("card_actualizaciones")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "Actualizaciones",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                "Versión instalada: ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (ultimaRevision > 0L) {
                Text(
                    "Última búsqueda: ${fecha(ultimaRevision)}",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                )
            }
            if (resultado.isNotBlank()) {
                Text(
                    resultado,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (hayNueva) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            val minima = viewModel.prefs.versionMinimaRemota
            if (minima.isNotBlank()) {
                Text(
                    "Versión mínima de la licencia: $minima" +
                        if (viewModel.prefs.versionMinimaConsultadaEn > 0L) "" else " (sin leer todavía)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (bloqueo.desactualizada) {
                Text(
                    if (bloqueo.bloquear) {
                        "La app necesita actualizarse para seguir trabajando."
                    } else {
                        "La app necesita actualizarse. " + bloqueo.motivo
                    },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = { viewModel.buscarActualizaciones(context) },
                    enabled = !buscando,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("boton_buscar_actualizaciones")
                ) {
                    if (buscando) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text("Buscar actualizaciones")
                    }
                }
                if (hayNueva || bloqueo.desactualizada) {
                    OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.campoFondo
                        ),
                                                onClick = { abrirDescarga(context) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("boton_descargar_actualizacion")
                    ) {
                        Text("Descargar")
                    }
                }
            }
            Text(
                "El chequeo mira la última compilación publicada y la compara con la versión instalada. Si no hay internet, no cambia nada.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
    }
}

internal fun fecha(ms: Long): String {
    return try {
        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(ms))
    } catch (_: Exception) {
        ""
    }
}

/** Abre el navegador en la descarga del APK publicado. */
internal fun abrirDescarga(context: android.content.Context) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(Actualizaciones.URL_DESCARGA))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    } catch (_: Exception) {
        // Si el telefono no tiene navegador, no hay nada que hacer: queda el aviso.
    }
}
