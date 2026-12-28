package com.example.ui.update

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.ui.PosViewModel

/**
 * Interfaz ligera: apaga las animaciones propias de la app, para telefonos a los que la interfaz
 * les queda pesada. Las animaciones del sistema no las puede tocar la app sin permisos especiales,
 * asi que al lado queda el atajo a los ajustes de accesibilidad, donde se apagan de una vez.
 */
@Composable
fun InterfazLigeraCard(viewModel: PosViewModel) {
    val context = LocalContext.current
    val sinAnimaciones by viewModel.sinAnimaciones.collectAsState()
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
        modifier = Modifier.fillMaxWidth().testTag("card_interfaz_ligera")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Interfaz ligera",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "Apaga las animaciones de la app. Para teléfonos lentos.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = sinAnimaciones,
                    onCheckedChange = { viewModel.setSinAnimaciones(it) },
                    modifier = Modifier.testTag("switch_interfaz_ligera")
                )
            }
            TextButton(
                onClick = {
                    try {
                        context.startActivity(
                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    } catch (_: Exception) {
                        // Si el telefono no tiene esa pantalla, queda el interruptor de arriba.
                    }
                },
                modifier = Modifier.testTag("boton_ajustes_accesibilidad")
            ) {
                Text("Apagar también las animaciones del sistema", fontSize = 12.sp)
            }
            Text(
                "Las del sistema se apagan una vez por equipo en Accesibilidad > Quitar animaciones. " +
                    "La app no puede cambiarlas sola.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
    }
}
