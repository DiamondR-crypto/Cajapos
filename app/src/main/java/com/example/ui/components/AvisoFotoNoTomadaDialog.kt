package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/**
 * Aviso cuando la app de cámara del sistema devuelve que no tomó la foto.
 *
 * Pasa en equipos baratos: la cámara del teléfono abre pero no guarda el archivo, no hay app de
 * cámara que responda, o no queda espacio. Antes la pantalla se quedaba callada; ahora avisa y
 * ofrece la galería como salida.
 */
@Composable
fun AvisoFotoNoTomadaDialog(
    onReintentar: () -> Unit,
    onGaleria: () -> Unit,
    onDismiss: () -> Unit,
    titulo: String = "No se pudo tomar la foto",
    mensaje: String = "La cámara del teléfono no devolvió la foto. Puede ser que la app de cámara no guarde el archivo, que el teléfono no tenga espacio, o que no haya una app de cámara disponible. Puedes reintentar o elegir una foto de la galería."
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("aviso_foto_no_tomada"),
        icon = {
            Icon(
                Icons.Filled.PhotoCamera,
                contentDescription = null,
                modifier = Modifier.size(28.dp)
            )
        },
        title = { Text(titulo) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(mensaje)
            }
        },
        confirmButton = {
            TextButton(
                onClick = onGaleria,
                modifier = Modifier.fillMaxWidth().testTag("aviso_foto_galeria")
            ) {
                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("  Elegir de la galería")
            }
        },
        dismissButton = {
            Column {
                TextButton(
                    onClick = onReintentar,
                    modifier = Modifier.testTag("aviso_foto_reintentar")
                ) {
                    Text("Reintentar cámara")
                }
                TextButton(onClick = onDismiss) {
                    Text("Cancelar")
                }
            }
        }
    )
}
