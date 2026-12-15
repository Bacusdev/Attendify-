package com.attendify.pro.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val Blue = Color(0xFF3B82F6)
private val Green = Color(0xFF22C55E)

/** Slides and fades a composable in; [index] staggers the start (60 ms per step). */
@Composable
fun Modifier.riseIn(index: Int = 0): Modifier {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(60L * index); shown = true }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(450), label = "riseAlpha")
    val shift by animateFloatAsState(if (shown) 0f else 48f, tween(450, easing = FastOutSlowInEasing), label = "riseShift")
    return this.graphicsLayer { this.alpha = alpha; translationY = shift }
}

/** Gentle up-and-down float, used on the logo. */
@Composable
fun Modifier.floating(): Modifier {
    val t = rememberInfiniteTransition(label = "float")
    val y by t.animateFloat(
        -10f, 10f,
        infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "floatY"
    )
    return this.graphicsLayer { translationY = y }
}

/** Soft heartbeat scale, used on the Attendance Engine icon. */
@Composable
fun Modifier.pulsing(): Modifier {
    val t = rememberInfiniteTransition(label = "pulse")
    val s by t.animateFloat(
        1f, 1.12f,
        infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulseScale"
    )
    return this.graphicsLayer { scaleX = s; scaleY = s }
}

@Composable
private fun IntroLetter(ch: Char, index: Int, started: Boolean) {
    val p by animateFloatAsState(
        if (started) 1f else 0f, tween(550, delayMillis = 500 + index * 60), label = "letter$index"
    )
    Text(
        if (ch == ' ') " " else ch.toString(),
        fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp,
        modifier = Modifier.graphicsLayer { alpha = p; translationY = (1f - p) * 40f }
    )
}

/** Start-up animation: logo pops in with a scanning beam, the name types in, a loading bar fills, then it fades out. Tap to skip. */
@Composable
fun IntroSplash(onDone: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    var started by remember { mutableStateOf(false) }
    var out by remember { mutableStateOf(false) }
    val fade by animateFloatAsState(if (out) 0f else 1f, tween(500), label = "introFade")
    val logo by animateFloatAsState(
        if (started) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow), label = "introLogo"
    )
    val bar by animateFloatAsState(
        if (started) 1f else 0f, tween(1500, delayMillis = 900, easing = LinearOutSlowInEasing), label = "introBar"
    )
    val tag by animateFloatAsState(if (started) 1f else 0f, tween(600, delayMillis = 1200), label = "introTag")
    val beamT = rememberInfiniteTransition(label = "beam")
    val beam by beamT.animateFloat(
        0.06f, 0.9f,
        infiniteRepeatable(tween(1200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "beamY"
    )

    LaunchedEffect(Unit) { started = true; delay(2900); out = true }
    LaunchedEffect(out) { if (out) { delay(520); onDone() } }

    val logoShape = RoundedCornerShape(32.dp)
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = fade }
            .background(Brush.radialGradient(listOf(Color(0xFF0F2145), Color(0xFF05070D))))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { out = true },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Box(
                Modifier.size(116.dp)
                    .graphicsLayer {
                        scaleX = logo; scaleY = logo
                        alpha = logo.coerceIn(0f, 1f)
                        rotationZ = (1f - logo) * -14f
                    }
                    .clip(logoShape)
                    .background(Color(0xFF0B1426))
                    .border(1.dp, Color(0xFF23427A), logoShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.School, contentDescription = null, tint = Blue, modifier = Modifier.size(60.dp))
                Box(
                    Modifier.fillMaxWidth().height(3.dp).align(Alignment.TopStart)
                        .offset(y = 116.dp * beam)
                        .background(Brush.horizontalGradient(listOf(Color.Transparent, Color(0xFF60A5FA), Color.Transparent)))
                )
            }
            Row {
                "ATTENDIFY PRO".forEachIndexed { i, ch -> IntroLetter(ch, i, started) }
            }
            Text(
                "School attendance and management platform",
                color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp).graphicsLayer { alpha = tag }
            )
            Box(Modifier.width(170.dp).height(4.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF12203A))) {
                Box(
                    Modifier.fillMaxHeight().fillMaxWidth(bar)
                        .background(Brush.horizontalGradient(listOf(Blue, Green)))
                )
            }
        }
        Text(
            "Tap to skip", color = cs.onSurfaceVariant, fontSize = 12.sp,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp).graphicsLayer { alpha = tag }
        )
    }
}
