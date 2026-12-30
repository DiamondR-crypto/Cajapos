package com.example.ui.catalog

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ui.theme.campoFondo
import com.example.data.remote.CatalogoLogic
import com.example.data.remote.CatalogoPlanItem
import com.example.data.remote.CatalogoSyncPlan
import com.example.data.remote.NegocioCatalogo
import com.example.data.remote.ProductoCatalogo
import com.example.utils.CurrencyMath
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun CatalogRateTab(
    bcvRate: Double,
    lastUpdatedMs: Long,
    canEditRateManually: Boolean,
    isRefreshingRate: Boolean,
    rateWarning: String?,
    onRefreshRate: () -> Unit,
    onManualRateChange: (Double) -> Unit,
    onOpenSyncPlan: () -> Unit
) {
    var manualText by remember(bcvRate) { mutableStateOf(CurrencyMath.format2(bcvRate)) }
    val timeLabel = remember(lastUpdatedMs) {
        if (lastUpdatedMs <= 0L) "sin fecha"
        else {
            val todayFmt = SimpleDateFormat("yyyyMMdd", Locale.getDefault())
            val isToday = todayFmt.format(Date(lastUpdatedMs)) == todayFmt.format(Date())
            val fmt = if (isToday) {
                SimpleDateFormat("'hoy' HH:mm", Locale.getDefault())
            } else {
                SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
            }
            fmt.format(Date(lastUpdatedMs))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Tasa BCV: ${CurrencyMath.format2(bcvRate)} Bs/USD · actualizada $timeLabel",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "El catálogo muestra los precios en dólares y los convierte a bolívares con la tasa del día. No se guardan precios en bolívares en la base.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!rateWarning.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
                    ) {
                        Text(
                            text = rateWarning,
                            modifier = Modifier.padding(10.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onRefreshRate,
                        enabled = !isRefreshingRate,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("catalog_refresh_rate_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (isRefreshingRate) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        } else {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Actualizar tasa")
                    }
                    OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.campoFondo
                        ),
                                                onClick = onOpenSyncPlan,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("catalog_update_prices_button"),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Actualizar precios")
                    }
                }
            }
        }

        if (canEditRateManually) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Ajuste manual de tasa (solo Administrador)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedTextField(
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.campoFondo,
                            unfocusedContainerColor = MaterialTheme.campoFondo
                        ),
                                                value = manualText,
                        onValueChange = { manualText = it },
                        label = { Text("Tasa Bs/USD") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Button(
                        onClick = {
                            val parsed = manualText.replace(",", ".").toDoubleOrNull()
                            if (parsed != null && parsed > 0.0) {
                                onManualRateChange(parsed)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Aplicar tasa manual")
                    }
                }
            }
        }
    }
}

@Composable
fun CatalogPreviewTab(
    negocio: NegocioCatalogo,
    publishedProducts: List<ProductoCatalogo>,
    bcvRate: Double
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        contentAlignment = Alignment.TopCenter
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 390.dp)
                .fillMaxHeight(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(3.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
            tonalElevation = 4.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = negocio.nombre,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${publishedProducts.size} producto(s) visible(s) · Tasa ${CurrencyMath.format2(bcvRate)} Bs",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }

                if (publishedProducts.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No hay productos publicados todavía.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(publishedProducts, key = { it.id.ifBlank { it.origenId ?: it.nombre } }) { item ->
                            val hasStock = item.existencias == null || item.existencias > 0.0
                            val bsPrice = if (bcvRate > 0.0 && item.precio > 0.0) {
                                CurrencyMath.convertUsdToBs(item.precio, bcvRate)
                            } else 0.0
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                            ) {
                                Column {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1f)
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (!item.fotoUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = item.fotoUrl,
                                                contentDescription = item.nombre,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Icon(
                                                Icons.Filled.Inventory2,
                                                contentDescription = "Sin foto",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(34.dp)
                                            )
                                        }
                                        if (!hasStock) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.error,
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(6.dp)
                                            ) {
                                                Text(
                                                    text = "Agotado",
                                                    color = MaterialTheme.colorScheme.onError,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                    }
                                    Column(
                                        modifier = Modifier.padding(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = item.nombre,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (bsPrice > 0.0) {
                                            Text(
                                                text = "Bs ${CurrencyMath.format2(bsPrice)}",
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = "$${CurrencyMath.format2(item.precio)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        } else {
                                            Text(
                                                text = "Sin precio",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CatalogConnectionTab(
    negocio: NegocioCatalogo,
    sessionEmail: String,
    isBusy: Boolean,
    statusMessage: String?,
    onTogglePublished: (Boolean) -> Unit,
    onRebuildIndex: () -> Unit,
    onTestConnection: () -> Unit,
    onDisconnect: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val url = remember(negocio.slug) { CatalogoLogic.publicCatalogUrl(negocio.slug) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = negocio.nombre,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                if (sessionEmail.isNotBlank()) {
                    Text(
                        text = "Cuenta conectada: $sessionEmail",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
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
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Copiar")
                    }
                    Button(
                        onClick = {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Abrir")
                    }
                }
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Visible al público",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (negocio.publicado) "Los clientes pueden ver el catálogo web."
                            else "El catálogo no es visible para el público.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = negocio.publicado,
                        enabled = !isBusy,
                        onCheckedChange = onTogglePublished,
                        modifier = Modifier.testTag("catalog_public_switch")
                    )
                }
            }
        }

        Card(shape = RoundedCornerShape(16.dp)) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.campoFondo
                    ),
                                        onClick = onRebuildIndex,
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("catalog_rebuild_index_button")
                ) {
                    Icon(Icons.Filled.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Reconstruir índice")
                }
                OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = MaterialTheme.campoFondo
                    ),
                                        onClick = onTestConnection,
                    enabled = !isBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("catalog_test_connection_button")
                ) {
                    Icon(Icons.Filled.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Probar conexión")
                }
                OutlinedButton(
                    onClick = onDisconnect,
                    enabled = !isBusy,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("catalog_disconnect_tab_button")
                ) {
                    Icon(Icons.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Desconectar")
                }
                if (!statusMessage.isNullOrBlank()) {
                    Text(
                        text = statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
fun CatalogSyncPreviewDialog(
    plan: CatalogoSyncPlan,
    negocio: NegocioCatalogo,
    convertVesToUsd: Boolean,
    onConvertVesToUsdChange: (Boolean) -> Unit,
    isApplying: Boolean,
    onDismiss: () -> Unit,
    onApply: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { if (!isApplying) onDismiss() },
        title = { Text("Resumen para actualizar catálogo", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (negocio.moneda.equals("VES", ignoreCase = true)) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f)
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Tu catálogo web está en Bs (VES).",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (convertVesToUsd) "Se cambiará a USD con tasa automática BCV."
                                else "Se guardarán bolívares fijos (no se actualizarán solos).",
                                style = MaterialTheme.typography.labelSmall
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Cambiar a USD automático", style = MaterialTheme.typography.labelSmall)
                                Switch(
                                    checked = convertVesToUsd,
                                    onCheckedChange = onConvertVesToUsdChange
                                )
                            }
                        }
                    }
                }

                if (plan.isEmpty) {
                    Text("No hay cambios pendientes respecto al catálogo publicado.")
                } else {
                    PlanGroupSection("Subir", plan.subir)
                    PlanGroupSection("Volver", plan.volver)
                    PlanGroupSection("Precio", plan.precio)
                    PlanGroupSection("Existencias", plan.existencias)
                    PlanGroupSection("Foto", plan.foto)
                    PlanGroupSection("Quitar", plan.quitar)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onApply,
                enabled = !isApplying && !plan.isEmpty,
                modifier = Modifier.testTag("catalog_apply_plan_button")
            ) {
                if (isApplying) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Aplicando...")
                } else {
                    Text("Aplicar")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isApplying) {
                Text("Cancelar")
            }
        }
    )
}

@Composable
private fun PlanGroupSection(label: String, items: List<CatalogoPlanItem>) {
    if (items.isEmpty()) return
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "$label (${items.size})",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            items.take(8).forEach { item ->
                Text(
                    text = "• ${item.product.name}",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (items.size > 8) {
                Text(
                    text = "… y ${items.size - 8} más",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
