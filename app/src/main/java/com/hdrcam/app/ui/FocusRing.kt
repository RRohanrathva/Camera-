package com.hdrcam.app.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
fun FocusRing(at: Offset) {
    val scale = remember { Animatable(1.5f) }
    LaunchedEffect(at) {
        scale.snapTo(1.5f)
        scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
    }
    val half = with(LocalDensity.current) { 36.dp.toPx() }
    Canvas(Modifier.offset { IntOffset((at.x - half).roundToInt(), (at.y - half).roundToInt()) }.size(72.dp)) {
        drawCircle(Accent, radius = size.minDimension / 2 * scale.value, style = Stroke(2.dp.toPx()))
        drawCircle(Accent, radius = 3.dp.toPx())
    }
}
