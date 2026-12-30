package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.BorderStroke
import kotlin.math.roundToInt

/**
 * Dialogo del asistente que se adapta a la pantalla:
 *
 * - En tablet (ventana de 720 dp o mas) es un panel flotante del lado derecho,
 *   abierto desde la burbuja, con ancho acotado y movible arrastrando la barra
 *   de arriba. La posicion se guarda y se recupera la proxima vez.
 * - En telefono queda como estaba: el dialogo de siempre, casi pantalla completa.
 */
@Composable
fun AsistenteDialogAdaptativo(
    onDismissRequest: () -> Unit,
    anchoMax: Dp = 620.dp,
    shape: Shape = RoundedCornerShape(24.dp),
    containerColor: Color = MaterialTheme.colorScheme.surface,
    tonalElevation: Dp = 8.dp,
    border: BorderStroke? = null,
    posicionInicial: Offset = Offset(-1f, -1f),
    onPosicionCambia: (Offset) -> Unit = {},
    content: @Composable () -> Unit
) {
    // El chat NO va en una ventana aparte (Dialog). Esa ventana no se redimensiona con el
    // teclado en el telefono: el campo de escritura queda tapado aunque el contenido tenga
    // imePadding, porque el inset nunca llega a esa ventana. Se dibuja como capa encima de la
    // pantalla principal, en la misma ventana de la actividad, asi el inset del teclado que
    // achica la pantalla es el mismo que corre el panel hacia arriba.
    BackHandler(enabled = true) { onDismissRequest() }

    val anchoVentanaDp = LocalConfiguration.current.screenWidthDp.dp
    val esTablet = anchoVentanaDp >= 720.dp

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
    ) {
        // Velo: tocar afuera cierra el chat, igual que antes con la ventana.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismissRequest
                )
        )
        if (!esTablet) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = shape,
                    color = containerColor,
                    tonalElevation = tonalElevation,
                    border = border,
                    modifier = Modifier
                        .widthIn(max = anchoMax)
                        .fillMaxWidth()
                        .fillMaxHeight(0.92f)
                ) {
                    content()
                }
            }
        } else {
            val densidad = LocalDensity.current
            val anchoPanel = minOf(anchoMax, this.maxWidth * 0.42f).coerceAtLeast(320.dp)
            val altoPanel = this.maxHeight * 0.92f
            val anchoPanelPx = with(densidad) { anchoPanel.toPx() }
            val altoPanelPx = with(densidad) { altoPanel.toPx() }
            val limiteX = (with(densidad) { this@BoxWithConstraints.maxWidth.toPx() } - anchoPanelPx).coerceAtLeast(0f)
            val limiteY = (with(densidad) { this@BoxWithConstraints.maxHeight.toPx() } - altoPanelPx).coerceAtLeast(0f)

            // Arranca a la derecha, centrado, que es donde esta la burbuja.
            val xInicial = if (posicionInicial.x >= 0f) posicionInicial.x else limiteX - with(densidad) { 12.dp.toPx() }
            val yInicial = if (posicionInicial.y >= 0f) posicionInicial.y else limiteY / 2f

            var posicion by remember {
                mutableStateOf(
                    Offset(xInicial.coerceIn(0f, limiteX), yInicial.coerceIn(0f, limiteY))
                )
            }
            var arrastrando by remember { mutableStateOf(false) }

            Box(
                modifier = Modifier
                    .offset {
                        // Se vuelve a acotar en cada medida: si aparece el teclado o
                        // gira la pantalla, el panel no queda fuera de la vista.
                        IntOffset(
                            posicion.x.coerceIn(0f, limiteX).roundToInt(),
                            posicion.y.coerceIn(0f, limiteY).roundToInt()
                        )
                    }
                    .width(anchoPanel)
                    .height(altoPanel)
            ) {
                Surface(
                    shape = shape,
                    color = containerColor,
                    tonalElevation = tonalElevation,
                    border = border,
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        // Barra para mover el panel, como se mueve la burbuja.
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(22.dp)
                                .pointerInput(limiteX, limiteY) {
                                    detectDragGestures(
                                        onDragStart = { arrastrando = true },
                                        onDragEnd = {
                                            arrastrando = false
                                            onPosicionCambia(posicion)
                                        },
                                        onDragCancel = {
                                            arrastrando = false
                                            onPosicionCambia(posicion)
                                        }
                                    ) { cambio, arrastre ->
                                        cambio.consume()
                                        posicion = Offset(
                                            (posicion.x + arrastre.x).coerceIn(0f, limiteX),
                                            (posicion.y + arrastre.y).coerceIn(0f, limiteY)
                                        )
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(44.dp)
                                    .height(4.dp)
                                    .background(Color.White.copy(alpha = if (arrastrando) 0.6f else 0.3f), RoundedCornerShape(2.dp))
                            )
                        }
                        Box(modifier = Modifier.fillMaxSize()) {
                            content()
                        }
                    }
                }
            }
        }
    }
}
