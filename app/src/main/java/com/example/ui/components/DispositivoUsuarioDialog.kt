package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Primera vez que abre el equipo: quien lo va a usar.
 *
 * El nombre queda guardado en el equipo y es el que se registra en la nube y el que muestra
 * NOMA Chat. Se pregunta una sola vez; no se puede cerrar sin elegir un nombre.
 */
@Composable
fun DispositivoUsuarioDialog(
    sugerencias: List<String>,
    onGuardar: (String) -> Unit
) {
    var nombre by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = {},
        title = { Text("¿Quién usará este dispositivo?", fontWeight = FontWeight.Bold) },
        text = {
            ContenidoUsuarioDispositivo(
                sugerencias = sugerencias,
                nombre = nombre,
                onNombreChange = { nombre = it }
            )
        },
        confirmButton = {
            TextButton(onClick = { onGuardar(nombre) }, enabled = nombre.isNotBlank()) {
                Text("Guardar")
            }
        }
    )
}

/**
 * El cuerpo del popup, aparte del dialogo: asi se puede dibujar y mirar en una captura, porque
 * el dialogo se pinta en su propia ventana y no sale en la captura de la pantalla.
 */
@Composable
fun ContenidoUsuarioDispositivo(
    sugerencias: List<String>,
    nombre: String,
    onNombreChange: (String) -> Unit
) {
            Column {
                Text(
                    "Se pregunta una sola vez. El nombre queda guardado con este equipo y es el que aparece en el chat de la tienda.",
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = nombre,
                    onValueChange = { onNombreChange(it.take(60)) },
                    label = { Text("Nombre del equipo o de quien lo usa") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("dispositivo_usuario")
                )
                if (sugerencias.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "O elegí uno:",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    sugerencias.forEach { sugerencia ->
                        Text(
                            sugerencia,
                            fontSize = 14.sp,
                            fontWeight = if (nombre == sugerencia) FontWeight.Bold else FontWeight.Normal,
                            color = if (nombre == sugerencia) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onNombreChange(sugerencia) }
                                .padding(vertical = 8.dp)
                        )
                    }
                }
            }
}
