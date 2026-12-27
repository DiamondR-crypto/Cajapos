package com.example.ui.documentos

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.documentos.DocumentosApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Documentos de la app: lista de lo que la propia app generó (PDF, CSV, imágenes) y un visor
 * adentro. Solo lectura: no borra ni renombra.
 *
 * No es un explorador del teléfono: mira únicamente las carpetas de la app.
 */
@Composable
fun DocumentosDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var documentos by remember { mutableStateOf<List<DocumentosApp.Documento>>(emptyList()) }
    var abierto by remember { mutableStateOf<DocumentosApp.Documento?>(null) }
    var cargando by remember { mutableStateOf(true) }
    var refresco by remember { mutableStateOf(0) }

    fun recargar() {
        cargando = true
        documentos = DocumentosApp.listar(context)
        cargando = false
    }

    LaunchedEffect(refresco) { recargar() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxSize().padding(10.dp).testTag("documentos_dialog")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (abierto != null) {
                            IconButton(onClick = { abierto = null }) {
                                Icon(Icons.Filled.ArrowBack, contentDescription = "Volver")
                            }
                        }
                        Text(
                            text = abierto?.nombre ?: "Documentos",
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row {
                        if (abierto == null) {
                            IconButton(onClick = { refresco++ }) {
                                Icon(Icons.Filled.Refresh, contentDescription = "Refrescar")
                            }
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Filled.Close, contentDescription = "Cerrar")
                        }
                    }
                }

                val doc = abierto
                if (doc == null) {
                    if (cargando) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    } else if (documentos.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Text(
                                "Todavía no hay documentos generados por la app. Los PDF y CSV que exportes van a aparecer acá.",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
                            items(documentos) { documento ->
                                FilaDocumento(documento) {
                                    if (!documento.archivo.exists()) {
                                        Toast.makeText(
                                            context,
                                            "Ese archivo ya no está. Se actualizó la lista.",
                                            Toast.LENGTH_LONG
                                        ).show()
                                        refresco++
                                    } else {
                                        abierto = documento
                                    }
                                }
                            }
                        }
                    }
                } else {
                    VisorDocumento(doc, onFalta = {
                        Toast.makeText(context, "Ese archivo ya no está. Se actualizó la lista.", Toast.LENGTH_LONG).show()
                        abierto = null
                        refresco++
                    })
                }
            }
        }
    }
}

@Composable
private fun FilaDocumento(documento: DocumentosApp.Documento, onClick: () -> Unit) {
    val icono = when (documento.tipo) {
        DocumentosApp.Tipo.PDF -> Icons.Filled.PictureAsPdf
        DocumentosApp.Tipo.CSV -> Icons.Filled.TableChart
        DocumentosApp.Tipo.IMAGEN -> Icons.Filled.Image
        else -> Icons.Filled.Description
    }
    val fecha = remember(documento.fecha) {
        SimpleDateFormat("dd/MM/yyyy hh:mm a", Locale.getDefault()).format(Date(documento.fecha))
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .testTag("documento_${documento.nombre}")
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                icono,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(documento.nombre, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${documento.extension.uppercase()} · $fecha · ${DocumentosApp.tamanoLegible(documento.tamano)}" +
                        if (documento.esFija) "" else " · copia temporal",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun VisorDocumento(documento: DocumentosApp.Documento, onFalta: () -> Unit) {
    when (documento.tipo) {
        DocumentosApp.Tipo.CSV -> VisorCsv(documento.archivo, onFalta)
        DocumentosApp.Tipo.PDF -> VisorPdf(documento.archivo, onFalta)
        DocumentosApp.Tipo.IMAGEN -> VisorImagen(documento.archivo, onFalta)
        else -> VisorTexto(documento.archivo, onFalta)
    }
}

@Composable
private fun VisorCsv(archivo: File, onFalta: () -> Unit) {
    var filas by remember(archivo.path) { mutableStateOf<List<List<String>>>(emptyList()) }
    var error by remember(archivo.path) { mutableStateOf<String?>(null) }

    LaunchedEffect(archivo.path) {
        val texto = withContext(Dispatchers.IO) { DocumentosApp.leerCsv(archivo) }
        if (texto == null) {
            onFalta()
        } else {
            filas = texto.lineSequence()
                .filter { it.isNotBlank() }
                .take(2000)
                .map { linea -> partirCsv(linea) }
                .toList()
            if (filas.isEmpty()) error = "El archivo está vacío."
        }
    }

    if (error != null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(error!!) }
        return
    }
    if (filas.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }

    val columnas = filas.maxOf { it.size }.coerceAtMost(12)
    val scrollH = rememberScrollState()
    LazyColumn(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        items(filas.size) { indice ->
            val fila = filas[indice]
            val esEncabezado = indice == 0
            Row(
                modifier = Modifier
                    .horizontalScroll(scrollH)
                    .background(
                        if (esEncabezado) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        else Color.Transparent
                    )
                    .padding(vertical = 6.dp, horizontal = 4.dp)
            ) {
                for (c in 0 until columnas) {
                    Text(
                        text = fila.getOrElse(c) { "" },
                        fontSize = 12.sp,
                        fontWeight = if (esEncabezado) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(120.dp).padding(end = 8.dp)
                    )
                }
            }
        }
    }
}

/** Parte una línea CSV respetando comillas. */
private fun partirCsv(linea: String): List<String> {
    val campos = mutableListOf<String>()
    val actual = StringBuilder()
    var entreComillas = false
    var i = 0
    while (i < linea.length) {
        val c = linea[i]
        when {
            c == '"' && entreComillas && i + 1 < linea.length && linea[i + 1] == '"' -> {
                actual.append('"')
                i++
            }
            c == '"' -> entreComillas = !entreComillas
            c == ',' && !entreComillas -> {
                campos.add(actual.toString())
                actual.clear()
            }
            else -> actual.append(c)
        }
        i++
    }
    campos.add(actual.toString())
    return campos
}

@Composable
private fun VisorPdf(archivo: File, onFalta: () -> Unit) {
    var paginas by remember(archivo.path) { mutableStateOf<List<Bitmap>>(emptyList()) }
    var cargando by remember(archivo.path) { mutableStateOf(true) }
    var error by remember(archivo.path) { mutableStateOf<String?>(null) }

    LaunchedEffect(archivo.path) {
        cargando = true
        val resultado = withContext(Dispatchers.IO) {
            val bitmaps = mutableListOf<Bitmap>()
            var descriptor: ParcelFileDescriptor? = null
            var renderer: PdfRenderer? = null
            try {
                if (!archivo.exists()) return@withContext null
                descriptor = ParcelFileDescriptor.open(archivo, ParcelFileDescriptor.MODE_READ_ONLY)
                renderer = PdfRenderer(descriptor)
                val total = renderer.pageCount.coerceAtMost(20)
                for (i in 0 until total) {
                    renderer.openPage(i).use { pagina ->
                        // Se renderiza a escala 2 para que se lea bien en pantalla.
                        val ancho = (pagina.width * 2).coerceAtMost(2000)
                        val alto = (pagina.height * 2).coerceAtMost(2800)
                        val bitmap = Bitmap.createBitmap(ancho, alto, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(android.graphics.Color.WHITE)
                        pagina.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmaps.add(bitmap)
                    }
                }
                bitmaps
            } catch (e: Exception) {
                error = "No se pudo abrir el PDF: ${e.message}"
                null
            } finally {
                try { renderer?.close() } catch (_: Exception) {}
                try { descriptor?.close() } catch (_: Exception) {}
            }
        }
        if (resultado == null) {
            if (error == null) onFalta()
        } else {
            paginas = resultado
        }
        cargando = false
    }

    when {
        error != null -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(error!!) }
        cargando -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        paginas.isEmpty() -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("El PDF no tiene páginas para mostrar.") }
        else -> LazyColumn(modifier = Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(paginas.size) { indice ->
                Column {
                    Image(
                        bitmap = paginas[indice].asImageBitmap(),
                        contentDescription = "Página ${indice + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "Página ${indice + 1} de ${paginas.size}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun VisorImagen(archivo: File, onFalta: () -> Unit) {
    var bitmap by remember(archivo.path) { mutableStateOf<Bitmap?>(null) }
    var escala by remember { mutableStateOf(1f) }
    var desplazamientoX by remember { mutableStateOf(0f) }
    var desplazamientoY by remember { mutableStateOf(0f) }

    LaunchedEffect(archivo.path) {
        val cargado = withContext(Dispatchers.IO) {
            try {
                if (!archivo.exists()) return@withContext null
                // Se decodifica con muestreo para no llenar la memoria en equipos flojos.
                val opciones = BitmapFactory.Options().apply { inSampleSize = 2 }
                BitmapFactory.decodeFile(archivo.absolutePath, opciones)
            } catch (_: Exception) {
                null
            }
        }
        if (cargado == null) onFalta() else bitmap = cargado
    }

    val estado = rememberTransformableState { zoom, pan, _ ->
        escala = (escala * zoom).coerceIn(1f, 5f)
        if (escala > 1f) {
            desplazamientoX += pan.x
            desplazamientoY += pan.y
        } else {
            desplazamientoX = 0f
            desplazamientoY = 0f
        }
    }

    val bmp = bitmap
    if (bmp == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0F172A)), contentAlignment = Alignment.Center) {
        Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = archivo.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = escala,
                    scaleY = escala,
                    translationX = desplazamientoX,
                    translationY = desplazamientoY
                )
                .transformable(estado)
        )
        Text(
            "Pellizca para acercar",
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.7f),
            modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp)
        )
    }
}

@Composable
private fun VisorTexto(archivo: File, onFalta: () -> Unit) {
    var texto by remember(archivo.path) { mutableStateOf<String?>(null) }
    LaunchedEffect(archivo.path) {
        texto = withContext(Dispatchers.IO) {
            try {
                if (!archivo.exists()) null else archivo.readText().take(200_000)
            } catch (_: Exception) {
                null
            }
        }
        if (texto == null) onFalta()
    }
    val contenido = texto
    if (contenido == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    } else {
        LazyColumn(modifier = Modifier.fillMaxSize().padding(12.dp)) {
            items(contenido.lines()) { linea ->
                Text(linea, fontSize = 12.sp)
            }
        }
    }
}
