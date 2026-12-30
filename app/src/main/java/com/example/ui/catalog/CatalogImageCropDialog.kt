package com.example.ui.catalog

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.campoFondo
import com.example.data.remote.CATALOGO_MAX_PHOTO_PX
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Recorte cuadrado en Compose usando detectTransformGestures y Bitmap.createBitmap (sin librerías externas).
 */
@Composable
fun CatalogImageCropDialog(
    sourceBitmap: Bitmap,
    onCancel: () -> Unit,
    onConfirm: (Bitmap) -> Unit
) {
    val imageBitmap = remember(sourceBitmap) { sourceBitmap.asImageBitmap() }
    var boxSizePx by remember { mutableStateOf(IntSize.Zero) }
    var userScale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Crop, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = "Recortar foto cuadrada",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(
                        onClick = onCancel,
                        modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Cancelar")
                    }
                }

                Text(
                    text = "Arrastra o pellizca para encuadrar el producto.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black)
                        .onSizeChanged { boxSizePx = it }
                        .pointerInput(sourceBitmap, boxSizePx) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val side = min(boxSizePx.width, boxSizePx.height).toFloat().coerceAtLeast(1f)
                                val baseScale = max(
                                    side / sourceBitmap.width.toFloat(),
                                    side / sourceBitmap.height.toFloat()
                                )
                                val newScale = (userScale * zoom).coerceIn(1f, 4f)
                                val drawW = sourceBitmap.width * baseScale * newScale
                                val drawH = sourceBitmap.height * baseScale * newScale
                                val maxOffX = max(0f, (drawW - side) / 2f)
                                val maxOffY = max(0f, (drawH - side) / 2f)
                                userScale = newScale
                                offset = Offset(
                                    x = (offset.x + pan.x).coerceIn(-maxOffX, maxOffX),
                                    y = (offset.y + pan.y).coerceIn(-maxOffY, maxOffY)
                                )
                            }
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val side = min(size.width, size.height)
                        val baseScale = max(
                            side / sourceBitmap.width.toFloat(),
                            side / sourceBitmap.height.toFloat()
                        )
                        val totalScale = baseScale * userScale
                        val drawW = sourceBitmap.width * totalScale
                        val drawH = sourceBitmap.height * totalScale
                        val left = (size.width - drawW) / 2f + offset.x
                        val top = (size.height - drawH) / 2f + offset.y
                        drawImage(
                            image = imageBitmap,
                            dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                            dstSize = IntSize(drawW.roundToInt().coerceAtLeast(1), drawH.roundToInt().coerceAtLeast(1))
                        )
                        drawRect(
                            color = Color.White.copy(alpha = 0.7f),
                            topLeft = Offset.Zero,
                            size = Size(size.width, size.height),
                            style = Stroke(width = 3f)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = MaterialTheme.campoFondo
                        ),
                                                onClick = onCancel,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Cancelar")
                    }
                    Button(
                        onClick = {
                            val cropped = renderSquareCrop(
                                source = sourceBitmap,
                                viewportSize = boxSizePx,
                                userScale = userScale,
                                offset = offset,
                                maxOutputPx = CATALOGO_MAX_PHOTO_PX
                            )
                            onConfirm(cropped)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Usar foto")
                    }
                }
            }
        }
    }
}

private fun renderSquareCrop(
    source: Bitmap,
    viewportSize: IntSize,
    userScale: Float,
    offset: Offset,
    maxOutputPx: Int
): Bitmap {
    val side = min(viewportSize.width, viewportSize.height).toFloat()
    if (side <= 0f) {
        val minDim = min(source.width, source.height)
        val x = ((source.width - minDim) / 2).coerceAtLeast(0)
        val y = ((source.height - minDim) / 2).coerceAtLeast(0)
        val sq = Bitmap.createBitmap(source, x, y, minDim, minDim)
        return scaleDownIfNeeded(sq, maxOutputPx)
    }

    val baseScale = max(side / source.width.toFloat(), side / source.height.toFloat())
    val totalScale = baseScale * userScale
    val drawW = source.width * totalScale
    val drawH = source.height * totalScale
    val left = (side - drawW) / 2f + offset.x
    val top = (side - drawH) / 2f + offset.y

    val srcX = (-left / totalScale).roundToInt().coerceIn(0, (source.width - 1).coerceAtLeast(0))
    val srcY = (-top / totalScale).roundToInt().coerceIn(0, (source.height - 1).coerceAtLeast(0))
    val cropW = (side / totalScale).roundToInt().coerceIn(1, source.width - srcX)
    val cropH = (side / totalScale).roundToInt().coerceIn(1, source.height - srcY)
    val sqSize = min(cropW, cropH).coerceAtLeast(1)

    val cropped = Bitmap.createBitmap(source, srcX, srcY, sqSize, sqSize)
    return scaleDownIfNeeded(cropped, maxOutputPx)
}

private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
    val maxCurrent = max(bitmap.width, bitmap.height)
    if (maxCurrent <= maxDim || maxDim <= 0) return bitmap
    val scale = maxDim.toFloat() / maxCurrent.toFloat()
    val targetW = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
    val targetH = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true).also {
        if (it !== bitmap) bitmap.recycle()
    }
}
