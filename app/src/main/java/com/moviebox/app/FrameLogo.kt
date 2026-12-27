package com.moviebox.app

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate

/**
 * New Frame logo without the black tile/background: white frame-F with the
 * red play triangle, drawn on transparency so it sits on any app surface.
 * Used wherever the app previously wrote FRAME / فریم as a logo.
 */
@Composable
fun FrameLogo(modifier: Modifier = Modifier, size: Dp = 36.dp) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        fun p(x: Float, y: Float) = Offset(x / 100f * w, y / 100f * h)
        val white = Path().apply {
            moveTo(p(8f, 0f).x, p(8f, 0f).y)
            lineTo(p(92f, 0f).x, p(92f, 0f).y)
            lineTo(p(92f, 26f).x, p(92f, 26f).y)
            lineTo(p(34f, 26f).x, p(34f, 26f).y)
            lineTo(p(34f, 100f).x, p(34f, 100f).y)
            lineTo(p(8f, 100f).x, p(8f, 100f).y)
            close()
        }
        drawPath(white, Color.White)
        val play = Path().apply {
            moveTo(p(43f, 48f).x, p(43f, 48f).y)
            lineTo(p(43f, 97f).x, p(43f, 97f).y)
            lineTo(p(92f, 72.5f).x, p(92f, 72.5f).y)
            close()
        }
        drawPath(play, Color(0xFFED1C24))
    }
}

/**
 * طرح ۱ اسپلش تأییدشده: قاب سفید کشیده می‌شود (اول نوار بالا، بعد ستون)،
 * مثلث پخش قرمز از چپ وارد می‌شود و در پایان FRAME زیر لوگو ظاهر می‌شود.
 * progress از ۰ تا ۱ است.
 */
@Composable
fun AnimatedFrameLogo(progress: Float, modifier: Modifier = Modifier, size: Dp = 150.dp) {
    val p = progress.coerceIn(0f, 1f)
    fun seg(from: Float, to: Float) = ((p - from) / (to - from)).coerceIn(0f, 1f)
    val topBar = seg(0.02f, 0.30f)
    val column = seg(0.24f, 0.52f)
    val playIn = seg(0.48f, 0.74f)
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        fun px(x: Float) = x / 100f * w
        fun py(y: Float) = y / 100f * h
        // نوار بالای قاب از چپ به راست کشیده می‌شود
        if (topBar > 0f) clipRect(right = px(8f + 84f * topBar)) {
            drawRect(Color.White, Offset(px(8f), py(0f)),
                androidx.compose.ui.geometry.Size(px(84f), py(26f)))
        }
        // ستون قاب از بالا به پایین کشیده می‌شود
        if (column > 0f) clipRect(bottom = py(100f * column)) {
            drawRect(Color.White, Offset(px(8f), py(0f)),
                androidx.compose.ui.geometry.Size(px(26f), py(100f)))
        }
        // مثلث پخش از چپ وارد و سر جایش می‌نشیند
        if (playIn > 0f) {
            val eased = 1f - (1f - playIn) * (1f - playIn)
            translate(left = -px(55f) * (1f - eased)) {
                val play = Path().apply {
                    moveTo(px(43f), py(48f))
                    lineTo(px(43f), py(97f))
                    lineTo(px(92f), py(72.5f))
                    close()
                }
                drawPath(play, Color(0xFFED1C24).copy(alpha = eased))
            }
        }
    }
}
