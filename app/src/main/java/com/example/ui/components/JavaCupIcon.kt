package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/**
 * Authentic classic Java coffee cup icon (blue porcelain cup, handle, layered blue
 * saucer swooshes, and twin wavy red steam wisps), matching Nokia S40 C++20 row icons.
 */
@Composable
fun JavaCupIcon(
    modifier: Modifier = Modifier,
    showCardBackground: Boolean = false,
    contentDescriptionText: String = "Java app"
) {
    Canvas(
        modifier = modifier.semantics {
            contentDescription = contentDescriptionText
        }
    ) {
        val w = size.width
        val h = size.height
        val s = minOf(w, h)
        val ox = (w - s) * 0.5f
        val oy = (h - s) * 0.5f

        if (showCardBackground) {
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(Color.White, Color(0xFFE6F0FA))),
                topLeft = Offset(ox + s * 0.06f, oy + s * 0.06f),
                size = Size(s * 0.88f, s * 0.88f),
                cornerRadius = CornerRadius(s * 0.22f, s * 0.22f)
            )
            drawRoundRect(
                color = Color(0xFFB8CCE4),
                topLeft = Offset(ox + s * 0.06f, oy + s * 0.06f),
                size = Size(s * 0.88f, s * 0.88f),
                cornerRadius = CornerRadius(s * 0.22f, s * 0.22f),
                style = Stroke(width = s * 0.03f)
            )
        }

        // 1. Twin wavy red steam wisps
        val steam1 = Path().apply {
            moveTo(ox + s * 0.44f, oy + s * 0.45f)
            cubicTo(
                ox + s * 0.34f, oy + s * 0.34f,
                ox + s * 0.56f, oy + s * 0.27f,
                ox + s * 0.46f, oy + s * 0.14f
            )
        }
        val steam2 = Path().apply {
            moveTo(ox + s * 0.56f, oy + s * 0.43f)
            cubicTo(
                ox + s * 0.64f, oy + s * 0.34f,
                ox + s * 0.49f, oy + s * 0.29f,
                ox + s * 0.57f, oy + s * 0.21f
            )
        }
        drawPath(steam1, color = Color(0xFFE53935), style = Stroke(width = s * 0.055f, cap = StrokeCap.Round))
        drawPath(steam2, color = Color(0xFFF4511E), style = Stroke(width = s * 0.044f, cap = StrokeCap.Round))

        // 2. Layered blue saucer swooshes
        drawArc(
            color = Color(0xFF1565C0),
            startAngle = 15f,
            sweepAngle = 150f,
            useCenter = false,
            topLeft = Offset(ox + s * 0.22f, oy + s * 0.67f),
            size = Size(s * 0.54f, s * 0.13f),
            style = Stroke(width = s * 0.046f, cap = StrokeCap.Round)
        )
        drawArc(
            color = Color(0xFF0D47A1),
            startAngle = 12f,
            sweepAngle = 156f,
            useCenter = false,
            topLeft = Offset(ox + s * 0.16f, oy + s * 0.72f),
            size = Size(s * 0.66f, s * 0.14f),
            style = Stroke(width = s * 0.048f, cap = StrokeCap.Round)
        )

        // 3. Curved handle on the right
        drawArc(
            color = Color(0xFF1565C0),
            startAngle = -75f,
            sweepAngle = 165f,
            useCenter = false,
            topLeft = Offset(ox + s * 0.59f, oy + s * 0.49f),
            size = Size(s * 0.19f, s * 0.19f),
            style = Stroke(width = s * 0.055f, cap = StrokeCap.Round)
        )

        // 4. Porcelain blue cup body
        val cupPath = Path().apply {
            moveTo(ox + s * 0.29f, oy + s * 0.48f)
            lineTo(ox + s * 0.65f, oy + s * 0.48f)
            cubicTo(
                ox + s * 0.64f, oy + s * 0.69f,
                ox + s * 0.58f, oy + s * 0.73f,
                ox + s * 0.47f, oy + s * 0.73f
            )
            cubicTo(
                ox + s * 0.36f, oy + s * 0.73f,
                ox + s * 0.30f, oy + s * 0.69f,
                ox + s * 0.29f, oy + s * 0.48f
            )
            close()
        }
        drawPath(
            path = cupPath,
            brush = Brush.horizontalGradient(
                colors = listOf(Color(0xFF2B7DE9), Color(0xFF1565C0), Color(0xFF0D47A1)),
                startX = ox + s * 0.29f,
                endX = ox + s * 0.65f
            )
        )

        // 5. Specular highlight stripe on left curve
        drawLine(
            color = Color.White.copy(alpha = 0.48f),
            start = Offset(ox + s * 0.36f, oy + s * 0.52f),
            end = Offset(ox + s * 0.37f, oy + s * 0.67f),
            strokeWidth = s * 0.032f,
            cap = StrokeCap.Round
        )

        // 6. Top rim + coffee surface
        drawOval(
            color = Color(0xFF4F9CF9),
            topLeft = Offset(ox + s * 0.29f, oy + s * 0.445f),
            size = Size(s * 0.36f, s * 0.072f)
        )
        drawOval(
            color = Color(0xFF5D3A1A),
            topLeft = Offset(ox + s * 0.33f, oy + s * 0.46f),
            size = Size(s * 0.28f, s * 0.044f)
        )
    }
}
