package app.nava.sms.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** Two crossing silk-like folds. Paths are cached across list scrolling and recomposition. */
internal fun Modifier.inboxArtwork(theme: String): Modifier {
    if (theme !in listOf("modern", "gradient", "light")) return this
    return drawWithCache {
        val w = size.width
        val h = 164.dp.toPx()
        val light = theme == "light"
        val purple = theme == "gradient"
        val base = when (theme) {
            "gradient" -> Color(0xFF161521)
            "light" -> Color(0xFFF5F6FB)
            else -> Color(0xFF101218)
        }
        val sheen = when (theme) {
            "gradient" -> Color(0xFF8049B9)
            "light" -> Color(0xFFBEC9FF)
            else -> Color(0xFF214F95)
        }
        val crest = if (purple) .15f else .44f
        val tail = if (purple) .80f else if (light) .04f else .52f
        fun fold(offset: Float) = Path().apply {
            moveTo(0f, h * (.72f + offset))
            cubicTo(w*.23f, h*(.65f+offset), w*.43f, h*(crest+offset), w*.56f, h*(crest+offset))
            cubicTo(w*.74f, h*(crest+offset), w*.80f, h*(tail+offset), w, h*(tail+offset))
        }
        val upper = fold(0f).apply { lineTo(w,0f); lineTo(0f,0f); close() }
        val silk = Brush.radialGradient(listOf(sheen, sheen.copy(alpha=.40f), Color.Transparent),
            center=Offset(w*(if(purple || light) 1f else .65f),h*(if(purple) .06f else .50f)),radius=w*(if(purple || light) .82f else .34f))
        val threads = (0 until 26).map { fold(-it*.009f) }
        val gleam = Brush.horizontalGradient(listOf(Color.Transparent,sheen.copy(alpha=.02f),sheen.copy(alpha=.12f),Color.Transparent))
        val second = Path().apply {
            moveTo(w*.08f,h*.89f)
            cubicTo(w*.38f,h*.93f,w*.47f,h*.19f,w*.75f,h*.46f)
            cubicTo(w*.86f,h*.55f,w*.92f,h*.54f,w,h*.45f)
            cubicTo(w*.84f,h*.65f,w*.70f,h*.36f,w*.55f,h*.47f)
            cubicTo(w*.37f,h*.62f,w*.30f,h*.95f,w*.08f,h*.89f)
            close()
        }
        onDrawBehind {
            drawRect(base)
            drawPath(upper,silk)
            threads.forEach { drawPath(it,gleam,style=Stroke(.55.dp.toPx())) }
            if (!purple) drawPath(second,Brush.horizontalGradient(listOf(Color.Transparent,sheen.copy(alpha=.09f),Color.Transparent)))
        }
    }
}
