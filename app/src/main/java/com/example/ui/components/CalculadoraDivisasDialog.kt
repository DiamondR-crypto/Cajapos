package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CurrencyExchange
import androidx.compose.material.icons.filled.Paid
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.campoFondo
import com.example.ui.PosViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Calculadora de consulta: dólares y bolívares con la tasa BCV que ya usa la app.
 *
 * No toca el cobro ni la facturación: solo convierte. Escribes en un campo y el otro se calcula
 * con la tasa vigente, redondeado a dos decimales. Si no hay tasa, lo dice y no calcula con cero.
 */
@Composable
fun CalculadoraDivisasDialog(
    viewModel: PosViewModel,
    onDismiss: () -> Unit
) {
    val tasa by viewModel.bcvRate.collectAsStateWithLifecycle()
    val prefs = viewModel.prefs
    val tasaDisponible = tasa > 0.001

    var dolares by remember { mutableStateOf("") }
    var bolivares by remember { mutableStateOf("") }
    // Campo que se editó último: evita que los dos se reescriban en círculo.
    var editando by remember { mutableStateOf("USD") }

    fun fmt(valor: Double): String = String.format(Locale.US, "%.2f", valor)

    fun recalcular(desde: String) {
        if (!tasaDisponible) return
        if (desde == "USD") {
            val usd = dolares.replace(",", ".").toDoubleOrNull()
            bolivares = if (usd != null && usd >= 0.0) fmt(usd * tasa) else ""
        } else {
            val ves = bolivares.replace(",", ".").toDoubleOrNull()
            dolares = if (ves != null && ves >= 0.0) fmt(ves / tasa) else ""
        }
    }

    val fechaTasa = remember(prefs.lastBcvAutoUpdateTimestamp) {
        val ts = prefs.lastBcvAutoUpdateTimestamp
        if (ts > 0L) {
            SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.getDefault()).format(Date(ts))
        } else ""
    }

    KeyboardAwareDialog(
        onDismissRequest = onDismiss,
        dismissOnClickOutside = true,
        maxWidth = 460.dp,
        shape = RoundedCornerShape(24.dp),
        tonalElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
        modifier = Modifier.testTag("calculadora_divisas_dialog")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(44.dp)
                    ) {
                        androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Filled.CurrencyExchange,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            "Calculadora de dólares",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "Solo consulta: no toca el cobro",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Cerrar")
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Filled.Paid,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    if (tasaDisponible) {
                        Text(
                            text = "Tasa BCV: ${fmt(tasa)} Bs por dólar" +
                                if (fechaTasa.isNotBlank()) " · actualizada $fechaTasa" else "",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    } else {
                        Text(
                            text = "No hay tasa BCV disponible en este equipo. Conéctate a internet para actualizarla.",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFFB45309)
                        )
                    }
                }
            }

            OutlinedTextField(
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.campoFondo,
                    unfocusedContainerColor = MaterialTheme.campoFondo
                ),
                                value = dolares,
                onValueChange = { texto ->
                    dolares = soloNumero(texto)
                    editando = "USD"
                    recalcular("USD")
                },
                enabled = tasaDisponible,
                label = { Text("Dólares (USD)") },
                leadingIcon = { Icon(Icons.Filled.Payments, contentDescription = null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("calculadora_usd_input")
            )

            OutlinedTextField(
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.campoFondo,
                    unfocusedContainerColor = MaterialTheme.campoFondo
                ),
                                value = bolivares,
                onValueChange = { texto ->
                    bolivares = soloNumero(texto)
                    editando = "VES"
                    recalcular("VES")
                },
                enabled = tasaDisponible,
                label = { Text("Bolívares (VES)") },
                leadingIcon = { Icon(Icons.Filled.Paid, contentDescription = null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().testTag("calculadora_ves_input")
            )

            Text(
                if (!tasaDisponible) {
                    "Sin tasa no se calcula: así no se muestran montos en cero."
                } else if (editando == "USD") {
                    "Escribes en dólares y abajo aparece el equivalente en bolívares."
                } else {
                    "Escribes en bolívares y arriba aparece el equivalente en dólares."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Deja solo dígitos y un punto decimal. */
private fun soloNumero(texto: String): String {
    val limpio = texto.replace(",", ".").filter { it.isDigit() || it == '.' }
    val primerPunto = limpio.indexOf('.')
    if (primerPunto < 0) return limpio.take(14)
    val enteros = limpio.substring(0, primerPunto)
    val decimales = limpio.substring(primerPunto + 1).replace(".", "")
    return (enteros + "." + decimales.take(4)).take(18)
}
