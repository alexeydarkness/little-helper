package ru.littlehelper.app.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

internal fun avatarFrameBrush(itemId: String): Brush? = when (itemId) {
    "frame_gold" -> Brush.sweepGradient(listOf(Color(0xFF915600), Color(0xFFFFDA68), Color(0xFF915600)))
    "frame_diamond" -> Brush.sweepGradient(listOf(
        Color(0xFF287B9A), Color(0xFFCEF9FF), Color(0xFF6E90D6), Color(0xFFEAFBFF), Color(0xFF287B9A),
    ))
    else -> null
}

internal fun scheduleBackground(itemId: String?): Color = when (itemId) {
    "bg_dark" -> Color(0xFF263238)
    "bg_ocean" -> Color(0xFF8FD4EA)
    "bg_forest" -> Color(0xFF75B989)
    "bg_sunset" -> Color(0xFFFFC5A3)
    else -> GreenPage
}
