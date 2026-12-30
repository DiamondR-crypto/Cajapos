package com.example.ui.components

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.campoFondo
import com.example.ui.PosViewModel

/**
 * Cambio de la contraseña de la cuenta del negocio en Supabase, hecho desde la app.
 * Pide la contraseña actual, la verifica contra Supabase y cambia la nueva ahí mismo.
 * No manda correo: el correo de Supabase en plan gratis es limitado.
 */
@Composable
fun CambiarClaveNubeDialog(
    viewModel: PosViewModel,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    val supabaseEmail by viewModel.supabaseEmail.collectAsStateWithLifecycle()
    val googleAccount by viewModel.googleAccount.collectAsStateWithLifecycle()
    val cuenta = supabaseEmail?.takeIf { it.isNotBlank() } ?: googleAccount

    var claveActual by remember { mutableStateOf("") }
    var claveNueva by remember { mutableStateOf("") }
    var confirmacion by remember { mutableStateOf("") }

    var verActual by remember { mutableStateOf(false) }
    var verNueva by remember { mutableStateOf(false) }
    var verConfirmacion by remember { mutableStateOf(false) }

    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }

    val coinciden = claveNueva.isNotEmpty() && claveNueva == confirmacion
    val noCoinciden = confirmacion.isNotEmpty() && claveNueva != confirmacion

    fun enviar() {
        if (claveActual.isBlank()) {
            errorMessage = "Escribe tu contraseña actual."
            return
        }
        if (claveNueva.length < 6) {
            errorMessage = "La contraseña nueva debe tener al menos 6 caracteres."
            return
        }
        if (claveNueva != confirmacion) {
            errorMessage = "La contraseña nueva y la confirmación no coinciden."
            return
        }
        isLoading = true
        errorMessage = ""
        viewModel.cambiarClaveNube(
            claveActual = claveActual,
            claveNueva = claveNueva,
            confirmacion = confirmacion
        ) { success, msg ->
            isLoading = false
            if (success) {
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                onDismissRequest()
            } else {
                errorMessage = msg
            }
        }
    }

    KeyboardAwareDialog(
        onDismissRequest = { if (!isLoading) onDismissRequest() },
        dismissOnClickOutside = !isLoading,
        maxWidth = 500.dp,
        shape = RoundedCornerShape(24.dp),
        tonalElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
        modifier = Modifier.testTag("cambiar_clave_nube_dialog")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Filled.VpnKey,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            "Cambiar Contraseña de la Nube",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Cuenta Supabase del negocio",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                IconButton(
                    onClick = { if (!isLoading) onDismissRequest() },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Cerrar")
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Filled.AccountCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = if (cuenta.isBlank()) "Cuenta activa" else "Cuenta: $cuenta",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Text(
                "Se cambia aquí mismo, sin correo de confirmación. Después entra con el correo y la contraseña nueva.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.campoFondo,
                    unfocusedContainerColor = MaterialTheme.campoFondo
                ),
                                value = claveActual,
                onValueChange = { claveActual = it; errorMessage = "" },
                label = { Text("Contraseña actual") },
                leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                trailingIcon = {
                    IconButton(onClick = { verActual = !verActual }) {
                        Icon(
                            if (verActual) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (verActual) "Ocultar" else "Mostrar"
                        )
                    }
                },
                visualTransformation = if (verActual) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Next
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewOnFocus()
                    .testTag("clave_nube_actual_input")
            )

            OutlinedTextField(
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.campoFondo,
                    unfocusedContainerColor = MaterialTheme.campoFondo
                ),
                                value = claveNueva,
                onValueChange = { claveNueva = it; errorMessage = "" },
                label = { Text("Contraseña nueva") },
                placeholder = { Text("Mínimo 6 caracteres") },
                leadingIcon = { Icon(Icons.Filled.VpnKey, contentDescription = null) },
                trailingIcon = {
                    IconButton(onClick = { verNueva = !verNueva }) {
                        Icon(
                            if (verNueva) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (verNueva) "Ocultar" else "Mostrar"
                        )
                    }
                },
                visualTransformation = if (verNueva) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Next
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewOnFocus()
                    .testTag("clave_nube_nueva_input")
            )

            OutlinedTextField(
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.campoFondo,
                    unfocusedContainerColor = MaterialTheme.campoFondo
                ),
                                value = confirmacion,
                onValueChange = { confirmacion = it; errorMessage = "" },
                label = { Text("Confirmar contraseña nueva") },
                leadingIcon = { Icon(Icons.Filled.CheckCircleOutline, contentDescription = null) },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (coinciden) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = "Coinciden",
                                tint = Color(0xFF059669),
                                modifier = Modifier.padding(end = 4.dp)
                            )
                        }
                        IconButton(onClick = { verConfirmacion = !verConfirmacion }) {
                            Icon(
                                if (verConfirmacion) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (verConfirmacion) "Ocultar" else "Mostrar"
                            )
                        }
                    }
                },
                visualTransformation = if (verConfirmacion) VisualTransformation.None else PasswordVisualTransformation(),
                singleLine = true,
                isError = noCoinciden,
                supportingText = {
                    when {
                        coinciden -> Text("✓ Las contraseñas coinciden", color = Color(0xFF059669), fontSize = 12.sp)
                        noCoinciden -> Text("⚠ La confirmación no coincide", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                        else -> Text("Repite la contraseña nueva", fontSize = 12.sp)
                    }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { if (!isLoading) enviar() }),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewOnFocus()
                    .testTag("clave_nube_confirmar_input")
            )

            AnimatedVisibility(visible = errorMessage.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Filled.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            ResponsivePair(
                breakpoint = 380.dp,
                horizontalSpacing = 10.dp,
                verticalSpacing = 10.dp,
                firstWeight = 1f,
                secondWeight = 1.4f,
                first = { mod ->
                    OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.campoFondo
                        ),
                                                onClick = onDismissRequest,
                        enabled = !isLoading,
                        modifier = mod.defaultMinSize(minHeight = 48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Cancelar")
                    }
                },
                second = { mod ->
                    Button(
                        onClick = { enviar() },
                        enabled = !isLoading && claveActual.isNotBlank() && claveNueva.isNotBlank() && coinciden,
                        modifier = mod
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("submit_cambiar_clave_nube_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Guardando...")
                        } else {
                            Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Cambiar Contraseña")
                        }
                    }
                }
            )
        }
    }
}
