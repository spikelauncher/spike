package com.cactuslauncher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

@Composable
fun WinterBackground(modifier: Modifier = Modifier, dark: Boolean, animate: Boolean = true) {
    val tick = remember { mutableIntStateOf(0) }
    val updateInterval = when (LocalMotionQuality.current) {
        MotionQuality.Full -> 80.milliseconds
        MotionQuality.Balanced -> 120.milliseconds
        MotionQuality.Reduced -> 160.milliseconds
    }
    LaunchedEffect(animate, updateInterval) {
        if (!animate) return@LaunchedEffect
        val motionScale = currentCoroutineContext()[MotionDurationScale]
        snapshotFlow { motionScale?.scaleFactor ?: 1f }.collectLatest { scale ->
            if (scale <= 0f) {
                tick.intValue = 0
                return@collectLatest
            }
            val start = TimeSource.Monotonic.markNow()
            val initialTick = tick.intValue
            val tickInterval = 80.milliseconds
            while (currentCoroutineContext().isActive) {
                delay(updateInterval)
                val elapsedTicks = start.elapsedNow() / tickInterval / scale
                tick.intValue = ((initialTick + elapsedTicks) % WINTER_LOOP_TICKS).toInt()
            }
        }
    }
    val palette = remember(dark) {
        if (dark) listOf(
            Color(0xFF202A34), Color(0xFF303E4B), Color(0xFF1D2A2D),
            Color(0xFF25313A), Color(0xFF34434E), Color(0xFF1D292C), Color(0xFF233F50),
        ) else listOf(
            Color(0xFFE3EBF0), Color(0xFFF1F5F7), Color(0xFFCFDDE0),
            Color(0xFFEAF0F3), Color(0xFFF7F9FA), Color(0xFFC5D5D8), Color(0xFFD3E3ED),
        )
    }
    val snow = if (dark) Color(0x997D99AB) else Color(0x99788F9E)
    Canvas(modifier.drawWithCache {
        val pixel = 4.dp.toPx().roundToInt().coerceAtLeast(1).toFloat()
        val columns = ceil(size.width / pixel).toInt().coerceAtLeast(1)
        val rows = ceil(size.height / pixel).toInt().coerceAtLeast(1)
        val landscape = winterLandscape(columns, rows)
        val flakes = winterFlakes(columns, rows)
        val cell = Size(pixel, pixel)
        val snowFrame = derivedStateOf(structuralEqualityPolicy()) { winterSnowFrame(tick.intValue, rows) }
        onDrawBehind {
            for (block in landscape) {
                drawRect(
                    palette[block.ink],
                    Offset(block.x * pixel, block.y * pixel),
                    Size(block.width * pixel, block.height * pixel),
                )
            }
            val frame = snowFrame.value
            flakes.forEach { flake ->
                val x = frame.x(flake, columns) * pixel
                val y = frame.y(flake, rows) * pixel
                drawRect(snow, Offset(x, y), cell, alpha = if (flake.near) 0.75f else 0.4f)
            }
        }
    }) {}
}
