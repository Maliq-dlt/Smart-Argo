package id.smartagro.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.*
import kotlin.math.*

/** The sun a Sinar is counted in, struck in metal. */
@Composable internal fun SinarFace(modifier: Modifier) {
    val sun = palette.sun
    Canvas(modifier
        .drawWithCache {
            val r = size.minDimension * .46f
            val c = Offset(size.width / 2f, size.height / 2f)
            val pale = lerp(sun, Color.White, .55f)
            val dark = lerp(sun, Color.Black, .42f)
            val rim = Brush.linearGradient(listOf(pale, sun, dark, pale, sun), Offset.Zero, Offset(size.width, size.height))
            val metal = Brush.linearGradient(listOf(sun, pale, sun, dark), Offset.Zero, Offset(size.width, size.height))
            val line = Stroke(r * .032f)
            val face = Path().apply { addOval(Rect(c, r * .96f)) }
            val gloss = Brush.linearGradient(listOf(pale.copy(alpha = 0f), pale.copy(alpha = .62f), pale.copy(alpha = 0f)),
                c - Offset(r * .48f, r * .14f), c + Offset(r * .48f, r * .14f))
            val shadow = Brush.radialGradient(listOf(dark.copy(alpha = .38f), dark.copy(alpha = 0f)), c, r * .82f)
            onDrawBehind {
                translate(0f, r) { scale(1f, .075f, c) { drawCircle(shadow, r) } }
                drawCircle(rim, r)
                drawCircle(dark, r * .89f, c)
                drawCircle(metal, r * .86f, c)
                drawCircle(pale, r * .82f, c, style = line)
                drawCircle(pale, r * .31f, c + Offset(0f, r * .032f))
                drawCircle(dark, r * .31f, c)
                drawCircle(sun, r * .265f)
                for (i in 0 until 12) {
                    val a = i * PI / 6
                    val d = Offset(cos(a).toFloat(), sin(a).toFloat()) * r
                    drawLine(dark, c + d * .41f, c + d * if (i % 2 == 0) .68f else .55f, r * .064f, StrokeCap.Round)
                }
                clipPath(face) { translate(-.18f * r) { drawRect(gloss, Offset(-r * 2, 0f), Size(r * 6, size.height)) } }
            }
        }) { }
}
