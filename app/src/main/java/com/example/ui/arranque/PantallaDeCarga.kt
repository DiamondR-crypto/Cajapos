package com.example.ui.arranque

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import kotlinx.coroutines.delay

private val AzulArranque = Color(0xFF031633)

/** Una pasada de brillo cada 2,8 s, lenta y suave. */
private const val MS_POR_PASADA = 2800

/**
 * Pantalla de carga de NOMA Suite: el logo solo (sin el cuadro), el nombre, un giro de carga y
 * abajo el texto que aparece con desenfoque y fundido.
 *
 * El logo lleva un brillo que barre en diagonal, en el mismo angulo que el logo original (la luz
 * viene de arriba a la derecha). Es un solo rectangulo con un degradado por cuadro: no suma trabajo
 * apreciable. Con la interfaz ligera prendida el logo queda quieto y el texto aparece sin efectos.
 *
 * Es la misma pantalla que dibuja el sistema en Android 12 y mas: mismo azul y mismo logo, asi el
 * paso de una a otra no se nota.
 */
@Composable
fun PantallaDeCarga(
    modifier: Modifier = Modifier,
    sinAnimaciones: Boolean = false
) {
    var textoVisible by remember { mutableStateOf(sinAnimaciones) }
    LaunchedEffect(Unit) {
        if (!sinAnimaciones) {
            delay(450)
            textoVisible = true
        }
    }
    // El desenfoque entra grande y se va a cero; en Android 11 o menos Compose lo ignora y queda
    // solo el fundido.
    val desenfoque by animateFloatAsState(
        targetValue = if (textoVisible) 0f else 18f,
        animationSpec = tween(durationMillis = 900, easing = LinearEasing),
        label = "desenfoque_arranque"
    )
    val opacidad by animateFloatAsState(
        targetValue = if (textoVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 900, easing = LinearEasing),
        label = "fundido_arranque"
    )
    // Con la interfaz ligera prendida no se crea la animacion: el logo queda quieto.
    val barrido = if (sinAnimaciones) {
        null
    } else {
        val transicion = rememberInfiniteTransition(label = "brillo_logo")
        transicion.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = MS_POR_PASADA, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "barrido_logo"
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(AzulArranque)
            .testTag("pantalla_de_carga"),
        contentAlignment = Alignment.Center
    ) {
        // En tablet el logo de 116 dp quedaria chico y perdido en el medio: todo escala con el lado
        // corto de la pantalla. En telefono queda igual que antes.
        val ladoCortoDp = minOf(maxWidth.value, maxHeight.value)
        val tamanoLogo = (ladoCortoDp * 0.26f).coerceIn(116f, 280f).dp
        val tamanoNombre = (tamanoLogo.value * 0.24f).coerceIn(27f, 52f).sp
        val tamanoGiro = (tamanoLogo.value * 0.20f).coerceIn(26f, 52f).dp
        val tamanoTexto = (tamanoLogo.value * 0.11f).coerceIn(14f, 26f).sp

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.logo_noma_solo),
                contentDescription = "NOMA Suite",
                modifier = Modifier
                    .size(tamanoLogo)
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        val avance = barrido?.value ?: return@drawWithContent
                        val ancho = size.width
                        val alto = size.height
                        // Mismo angulo que el logo: la luz viene de arriba a la derecha, asi que la
                        // banda viaja de abajo-izquierda hacia arriba-derecha.
                        val centroX = -0.7f * ancho + avance * 2.4f * ancho
                        val centroY = 1.7f * alto - avance * 2.4f * alto
                        drawRect(
                            brush = Brush.linearGradient(
                                // El logo es blanco: un brillo blanco no se veria. La banda va
                                // celeste muy suave, el mismo tono del giro de carga.
                                colors = listOf(
                                    Color.Transparent,
                                    Color(0xFFBFDBFE).copy(alpha = 0.22f),
                                    Color.Transparent
                                ),
                                start = Offset(centroX, centroY),
                                end = Offset(centroX + 0.45f * ancho, centroY - 0.45f * alto)
                            ),
                            // SrcAtop deja el brillo solo sobre el logo, no sobre el fondo.
                            blendMode = BlendMode.SrcAtop
                        )
                    }
            )
            Box(modifier = Modifier.height((tamanoLogo.value * 0.12f).dp))
            Text(
                text = "NOMA Suite",
                color = Color.White,
                fontSize = tamanoNombre,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.4.sp,
                textAlign = TextAlign.Center
            )
            Box(modifier = Modifier.height((tamanoLogo.value * 0.26f).dp))
            CircularProgressIndicator(
                modifier = Modifier.size(tamanoGiro),
                color = Color(0xFF7DD3FC),
                strokeWidth = (tamanoGiro.value * 0.096f).dp
            )
            Box(modifier = Modifier.height((tamanoLogo.value * 0.19f).dp))
            Text(
                text = "Estamos preparando tu suite",
                color = Color.White.copy(alpha = 0.72f * opacidad),
                fontSize = tamanoTexto,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .blur(desenfoque.dp)
                    .testTag("texto_arranque")
            )
        }
    }
}
