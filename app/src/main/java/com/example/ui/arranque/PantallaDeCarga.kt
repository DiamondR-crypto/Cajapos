package com.example.ui.arranque

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import kotlinx.coroutines.delay

private val AzulArranque = Color(0xFF031633)

/**
 * Pantalla de carga de NOMA Suite: el logo solo (sin el cuadro), el nombre, un giro de carga y
 * abajo el texto que aparece con desenfoque y fundido.
 *
 * Es la misma que dibuja el sistema en Android 12 y mas: mismo azul y mismo logo, asi el paso de
 * una a otra no se nota.
 */
@Composable
fun PantallaDeCarga(modifier: Modifier = Modifier) {
    var textoVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(450)
        textoVisible = true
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

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AzulArranque)
            .testTag("pantalla_de_carga"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.logo_noma_solo),
                contentDescription = "NOMA Suite",
                modifier = Modifier.size(116.dp)
            )
            Box(modifier = Modifier.height(14.dp))
            Text(
                text = "NOMA Suite",
                color = Color.White,
                fontSize = 27.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.4.sp,
                textAlign = TextAlign.Center
            )
            Box(modifier = Modifier.height(30.dp))
            CircularProgressIndicator(
                modifier = Modifier.size(26.dp),
                color = Color(0xFF7DD3FC),
                strokeWidth = 2.5.dp
            )
            Box(modifier = Modifier.height(22.dp))
            Text(
                text = "Estamos preparando tu suite",
                color = Color.White.copy(alpha = 0.72f * opacidad),
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .blur(desenfoque.dp)
                    .testTag("texto_arranque")
            )
        }
    }
}
