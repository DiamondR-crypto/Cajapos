package com.example.ui.catalog

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ui.theme.campoFondo
import com.example.data.remote.CatalogoLogic
import com.example.data.remote.NegocioCatalogo
import com.example.data.repository.CatalogoRepository
import kotlinx.coroutines.launch

/**
 * Pantalla "Conectar catálogo" (Bloque 2.2).
 * Se muestra la primera vez o cuando no hay sesión válida en el cliente aislado de Supabase.
 */
@Composable
fun CatalogConnectScreen(
    catalogLabel: String,
    repository: CatalogoRepository,
    storeName: String,
    storePhone: String,
    bcvRate: Double,
    hasActiveSessionWithoutBusiness: Boolean = false,
    onConnected: (NegocioCatalogo) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var email by remember { mutableStateOf(repository.supabase.usuarioEmail().orEmpty()) }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var infoMsg by remember { mutableStateOf<String?>(null) }

    var askHasExistingCatalog by remember(hasActiveSessionWithoutBusiness) {
        mutableStateOf(hasActiveSessionWithoutBusiness)
    }
    var toldToUseOwnerAccount by remember { mutableStateOf(false) }
    var connectedNegocio by remember { mutableStateOf<NegocioCatalogo?>(null) }

    fun lookupBusinessAfterLogin() {
        scope.launch {
            isLoading = true
            errorMsg = null
            val res = repository.buscarNegocioDelDueno()
            isLoading = false
            res.onSuccess { negocio ->
                if (negocio != null) {
                    connectedNegocio = negocio
                    onConnected(negocio)
                } else {
                    askHasExistingCatalog = true
                }
            }.onFailure { err ->
                errorMsg = err.localizedMessage ?: "No se pudo consultar el negocio del catálogo."
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 540.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Filled.Storefront,
                                    contentDescription = catalogLabel,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Conectar $catalogLabel",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Usa la cuenta dueña del panel web (dueno.html).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (!repository.supabase.isConfigured()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Text(
                                text = "Supabase no está configurado en esta compilación. Agrega SUPABASE_URL y SUPABASE_KEY en los secretos de la app.",
                                modifier = Modifier.padding(12.dp),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    val activeNegocio = connectedNegocio
                    if (activeNegocio != null) {
                        val url = CatalogoLogic.publicCatalogUrl(activeNegocio.slug)
                        Text(
                            text = "Catálogo conectado: ${activeNegocio.nombre}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = url,
                                modifier = Modifier.padding(10.dp),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = MaterialTheme.campoFondo
                                ),
                                                                onClick = {
                                    clipboard.setText(AnnotatedString(url))
                                    Toast.makeText(context, "Enlace copiado", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("catalog_connect_copy_url")
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Copiar")
                            }
                            Button(
                                onClick = {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                    context.startActivity(intent)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .testTag("catalog_connect_open_url")
                            ) {
                                Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Abrir")
                            }
                        }
                        if (!activeNegocio.publicado) {
                            var isUpdatingVisibility by remember { mutableStateOf(false) }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "El catálogo no es visible para el público",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Switch(
                                        checked = activeNegocio.publicado,
                                        enabled = !isUpdatingVisibility,
                                        onCheckedChange = { newVal ->
                                            scope.launch {
                                                isUpdatingVisibility = true
                                                repository.actualizarPublicacionNegocio(activeNegocio.id, newVal)
                                                    .onSuccess {
                                                        val updated = activeNegocio.copy(publicado = newVal)
                                                        connectedNegocio = updated
                                                    }
                                                    .onFailure { err ->
                                                        errorMsg = err.localizedMessage
                                                    }
                                                isUpdatingVisibility = false
                                            }
                                        }
                                    )
                                }
                            }
                        }
                        OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = MaterialTheme.campoFondo
                            ),
                                                        onClick = {
                                scope.launch {
                                    repository.desconectar()
                                    connectedNegocio = null
                                    askHasExistingCatalog = false
                                    password = ""
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("catalog_disconnect_button")
                        ) {
                            Icon(Icons.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Desconectar")
                        }
                    } else if (askHasExistingCatalog) {
                        Text(
                            text = "¿Ya tienes catálogo web?",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (toldToUseOwnerAccount) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                            ) {
                                Text(
                                    text = "Debes iniciar sesión con la cuenta dueña de ese catálogo, la misma con la que entras al panel web (dueno.html). No se creó ningún negocio nuevo.",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = MaterialTheme.campoFondo
                                    ),
                                                                        onClick = {
                                        scope.launch {
                                            repository.desconectar()
                                            askHasExistingCatalog = false
                                            toldToUseOwnerAccount = false
                                            password = ""
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text("Cambiar cuenta")
                                }
                                Button(
                                    onClick = { lookupBusinessAfterLogin() },
                                    enabled = !isLoading,
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                ) {
                                    Text("Reintentar")
                                }
                            }
                        } else {
                            Text(
                                text = "Esta cuenta todavía no tiene un negocio vinculado en el catálogo.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = MaterialTheme.campoFondo
                                    ),
                                                                        onClick = { toldToUseOwnerAccount = true },
                                    enabled = !isLoading,
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("catalog_already_has_yes_button")
                                ) {
                                    Text("Sí, ya tengo")
                                }
                                Button(
                                    onClick = {
                                        scope.launch {
                                            isLoading = true
                                            errorMsg = null
                                            val res = repository.crearNegocio(
                                                nombre = storeName,
                                                whatsapp = storePhone,
                                                tasaBcv = bcvRate
                                            )
                                            isLoading = false
                                            res.onSuccess { created ->
                                                connectedNegocio = created
                                                Toast.makeText(context, "Catálogo creado correctamente", Toast.LENGTH_SHORT).show()
                                                onConnected(created)
                                            }.onFailure { err ->
                                                errorMsg = err.localizedMessage ?: "No se pudo crear el negocio."
                                            }
                                        }
                                    },
                                    enabled = !isLoading,
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("catalog_already_has_no_create_button")
                                ) {
                                    if (isLoading) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(modifier = Modifier.width(6.dp))
                                    }
                                    Text("No, crear catálogo")
                                }
                            }
                        }
                    } else {
                        OutlinedTextField(
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.campoFondo,
                                unfocusedContainerColor = MaterialTheme.campoFondo
                            ),
                                                        value = email,
                            onValueChange = {
                                email = it
                                errorMsg = null
                            },
                            label = { Text("Correo del panel del catálogo") },
                            placeholder = { Text("dueno@correo.com") },
                            leadingIcon = { Icon(Icons.Filled.Email, contentDescription = null) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Email,
                                capitalization = KeyboardCapitalization.None
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("catalog_login_email_input"),
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.campoFondo,
                                unfocusedContainerColor = MaterialTheme.campoFondo
                            ),
                                                        value = password,
                            onValueChange = {
                                password = it
                                errorMsg = null
                            },
                            label = { Text("Contraseña") },
                            leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                            trailingIcon = {
                                IconButton(
                                    onClick = { showPassword = !showPassword },
                                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                ) {
                                    Icon(
                                        if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = if (showPassword) "Ocultar contraseña" else "Mostrar contraseña"
                                    )
                                }
                            },
                            singleLine = true,
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("catalog_login_password_input"),
                            shape = RoundedCornerShape(12.dp)
                        )

                        Button(
                            onClick = {
                                val cleanEmail = email.trim()
                                if (cleanEmail.isBlank() || password.isBlank()) {
                                    errorMsg = "Ingresa correo y contraseña."
                                    return@Button
                                }
                                scope.launch {
                                    isLoading = true
                                    errorMsg = null
                                    infoMsg = null
                                    val loginRes = repository.supabase.entrarConCorreo(cleanEmail, password)
                                    loginRes.onSuccess {
                                        infoMsg = "Sesión iniciada. Buscando negocio..."
                                        val bizRes = repository.buscarNegocioDelDueno()
                                        isLoading = false
                                        bizRes.onSuccess { negocio ->
                                            if (negocio != null) {
                                                connectedNegocio = negocio
                                                onConnected(negocio)
                                            } else {
                                                askHasExistingCatalog = true
                                                infoMsg = null
                                            }
                                        }.onFailure { err ->
                                            errorMsg = err.localizedMessage ?: "No se pudo consultar el negocio."
                                        }
                                    }.onFailure { err ->
                                        isLoading = false
                                        errorMsg = CatalogoLogic.translateError(err).userMessage
                                    }
                                }
                            },
                            enabled = !isLoading && repository.supabase.isConfigured(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("catalog_login_submit_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Conectando...")
                            } else {
                                Icon(Icons.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Entrar al catálogo")
                            }
                        }
                    }

                    if (!infoMsg.isNullOrBlank()) {
                        Text(
                            text = infoMsg!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (!errorMsg.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Text(
                                text = errorMsg!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
