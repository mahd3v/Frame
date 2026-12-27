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
