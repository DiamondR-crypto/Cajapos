package com.example.ui.components

import androidx.compose.foundation.layout.*
import com.example.ui.components.KeyboardAwareAlertDialog
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import com.example.ui.theme.campoFondo
import com.example.data.remote.PagoMovilConsulta
import com.example.data.repository.PagoMovilRepository
import com.example.ui.PosViewModel
import kotlinx.coroutines.launch

/**
 * Formulario de confirmacion de pago movil contra el API de Conciliacion del BDV.
 *
 * Pide exactamente los campos del manual: cedula del pagador, su telefono, el
 * telefono del comercio, la referencia, la fecha (aaaa-mm-dd, sin barras), el
 * importe con punto decimal y el banco de origen. Muestra lo que responde el
 * banco: confirmado, no encontrado o el error concreto.
 */
@Composable
fun PagoMovilDialog(
    viewModel: PosViewModel,
    importeBs: Double,
    onDismiss: () -> Unit,
    onVerificado: (PagoMovilRepository.Resultado, PagoMovilConsulta) -> Unit
) {
    val repo = viewModel.pagoMovilRepository
    val prefs = viewModel.prefs
    val scope = rememberCoroutineScope()

    var cedula by remember { mutableStateOf("") }
    var telefonoPagador by remember { mutableStateOf("") }
    var telefonoDestino by remember { mutableStateOf(prefs.pagoMovilTelefonoDestino) }
    var referencia by remember { mutableStateOf("") }
    var fecha by remember { mutableStateOf(repo.fechaDeHoy()) }
    var importe by remember { mutableStateOf(repo.formatearImporte(importeBs)) }
    var banco by remember { mutableStateOf(prefs.pagoMovilBanco.ifBlank { "0102" }) }
    var consultando by remember { mutableStateOf(false) }
    var resultado by remember { mutableStateOf<PagoMovilRepository.Resultado?>(null) }
    var errorFormulario by remember { mutableStateOf<String?>(null) }

    fun armarConsulta(): PagoMovilConsulta? {
        val c = cedula.trim().uppercase()
        val t1 = telefonoPagador.trim()
        val t2 = telefonoDestino.trim()
        val r = referencia.trim()
        val f = fecha.trim()
        val i = importe.trim().replace(",", ".")
        val b = banco.trim()
        errorFormulario = when {
            c.isBlank() -> "Falta la cedula del pagador (formato V27037606)."
            t1.isBlank() -> "Falta el telefono del pagador."
            t2.isBlank() -> "Falta el telefono destino (el del comercio)."
            r.isBlank() -> "Falta la referencia del pago."
            !Regex("""\d{4}-\d{2}-\d{2}""").matches(f) -> "La fecha va como 2026-12-29, sin barras."
            !Regex("""\d+\.\d{2}""").matches(i) -> "El importe va con punto decimal y dos decimales, por ejemplo 120.00."
            b.isBlank() -> "Falta el codigo del banco de origen (0102 es BDV)."
            else -> null
        }
        if (errorFormulario != null) return null
        return PagoMovilConsulta(c, t1, t2, r, f, i, b)
    }

    fun consultar() {
        val consulta = armarConsulta() ?: return
        scope.launch {
            consultando = true
            resultado = repo.verificar(consulta)
            consultando = false
        }
    }

    KeyboardAwareAlertDialog(
        onDismissRequest = { if (!consultando) onDismiss() },
        icon = { Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Color(0xFF059669)) },
        title = { Text("Confirmar pago movil", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Se consulta el API de Conciliacion del banco con estos datos. El importe de la venta es Bs ${repo.formatearImporte(importeBs)}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = cedula,
                    onValueChange = { texto ->
                        cedula = texto.uppercase().filter { it.isLetterOrDigit() }.take(12)
                    },
                    label = { Text("Cedula del pagador") },
                    placeholder = { Text("V27037606") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    modifier = Modifier.fillMaxWidth().testTag("pago_movil_cedula")
                )
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = telefonoPagador,
                    onValueChange = { telefonoPagador = it.filter { c -> c.isDigit() }.take(11) },
                    label = { Text("Telefono del pagador") },
                    placeholder = { Text("04127141363") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("pago_movil_telefono_pagador")
                )
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = telefonoDestino,
                    onValueChange = { telefonoDestino = it.filter { c -> c.isDigit() }.take(11) },
                    label = { Text("Telefono destino (comercio)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("pago_movil_telefono_destino")
                )
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = referencia,
                    onValueChange = { referencia = it.filter { c -> c.isDigit() }.take(20) },
                    label = { Text("Referencia del pago") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("pago_movil_referencia")
                )
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = fecha,
                    onValueChange = { fecha = it.filter { c -> c.isDigit() || c == '-' }.take(10) },
                    label = { Text("Fecha del pago (aaaa-mm-dd)") },
                    placeholder = { Text("2026-12-29") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("pago_movil_fecha")
                )
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = importe,
                    onValueChange = { texto ->
                        // Solo digitos y un punto, para que el banco reciba 120.00.
                        val limpio = texto.filter { c -> c.isDigit() || c == '.' }
                        importe = if (limpio.count { it == '.' } > 1) limpio.dropLast(1) else limpio
                    },
                    label = { Text("Importe (punto decimal)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().testTag("pago_movil_importe")
                )
                OutlinedTextField(
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.campoFondo,
                        unfocusedContainerColor = MaterialTheme.campoFondo
                    ),
                                        value = banco,
                    onValueChange = { banco = it.filter { c -> c.isDigit() }.take(4) },
                    label = { Text("Banco de origen") },
                    placeholder = { Text("0102") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("pago_movil_banco")
                )

                errorFormulario?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                resultado?.let { r ->
                    val color = when (r.estado) {
                        PagoMovilRepository.Estado.APROBADO -> Color(0xFF047857)
                        PagoMovilRepository.Estado.NO_ENCONTRADO -> Color(0xFFB91C1C)
                        else -> Color(0xFFB45309)
                    }
                    val icono = when (r.estado) {
                        PagoMovilRepository.Estado.APROBADO -> Icons.Filled.CheckCircle
                        PagoMovilRepository.Estado.NO_ENCONTRADO -> Icons.Filled.ErrorOutline
                        else -> Icons.Filled.CloudOff
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = color.copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(icono, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text(
                                    when (r.estado) {
                                        PagoMovilRepository.Estado.APROBADO -> "Pago confirmado por el banco"
                                        PagoMovilRepository.Estado.NO_ENCONTRADO -> "El banco no tiene ese pago"
                                        PagoMovilRepository.Estado.SIN_CONEXION -> "No se pudo consultar"
                                        else -> "El banco rechazo la consulta"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = color
                                )
                                Text(
                                    r.mensaje,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis
                                )
                                r.monto?.let {
                                    Text("Monto informado: Bs $it", fontSize = 11.sp, color = color)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (resultado?.aprobado == true) {
                    Button(
                        onClick = {
                            val consulta = armarConsulta()
                            val r = resultado
                            if (consulta != null && r != null) onVerificado(r, consulta)
                        },
                        shape = RoundedCornerShape(10.dp)
                    ) { Text("Usar este pago") }
                } else {
                    Button(
                        onClick = { consultar() },
                        enabled = !consultando,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        if (consultando) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(if (consultando) "Consultando..." else "Consultar al banco")
                    }
                }
                TextButton(onClick = { if (!consultando) onDismiss() }) { Text("Cerrar") }
            }
        }
    )
}
