package com.example.ui.update

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.ui.PosViewModel

/**
 * Aviso que no bloquea: hay una version nueva publicada, o la licencia pide una version minima
 * que todavia esta dentro del margen. Se puede cerrar y seguir trabajando.
 */
@Composable
fun AvisoVersionNueva(viewModel: PosViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth().padding(8.dp).testTag("aviso_version_nueva")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                "Hay una versión nueva de la app",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                "Versión instalada: ${BuildConfig.VERSION_NAME}. Descargala desde Ajustes > Actualizaciones.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss) { Text("Después") }
                TextButton(onClick = { abrirDescarga(context) }) { Text("Descargar") }
            }
        }
    }
}

/**
 * Bloqueo por version minima. Solo aparece cuando la app sabe con certeza que quedo por debajo
 * del minimo y el margen ya se cumplio (ver VersionMinima.decidir). No se puede cerrar: la unica
 * salida es actualizar o volver a comprobar.
 */
@Composable
fun BloqueoPorVersionDialog(viewModel: PosViewModel) {
    val context = LocalContext.current
    val bloqueo = viewModel.bloqueoVersion.collectAsState().value
    if (!bloqueo.bloquear) return
    AlertDialog(
        onDismissRequest = {},
        modifier = Modifier.testTag("bloqueo_por_version"),
        title = { Text("La app necesita actualizarse", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Esta copia es la versión ${BuildConfig.VERSION_NAME} y tu licencia pide al menos " +
                        "una versión más nueva para seguir trabajando. Tus datos no se tocan."
                )
                Text(
                    "Descargá la versión nueva e instalala encima: no hace falta desinstalar ni volver a " +
                        "registrar nada.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { abrirDescarga(context) }) { Text("Descargar") }
        },
        dismissButton = {
            TextButton(onClick = {
                viewModel.buscarActualizaciones(context)
                viewModel.evaluarVersionMinima()
            }) { Text("Volver a comprobar") }
        }
    )
}
