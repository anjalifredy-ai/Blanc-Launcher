package net.kdt.pojavlaunch.aerix.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Small set of vector icons drawn in code (no emoji, no extra icon library). */
enum class Ico { PLAY, PAUSE, NEXT, PREV, CLOSE, DOWN, BACK, FULL, FULL_EXIT, TUNE }

@Composable
fun Ic(kind: Ico, size: Dp = 24.dp, tint: Color = Color.White, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val s = this.size.width / 24f
        val sw = Stroke(width = 2.2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun line(c: DrawScope, vararg p: Float) {
            val path = Path(); path.moveTo(p[0] * s, p[1] * s)
            var i = 2; while (i < p.size) { path.lineTo(p[i] * s, p[i + 1] * s); i += 2 }
            c.drawPath(path, tint, style = sw)
        }
        fun poly(vararg p: Float) {
            val path = Path(); path.moveTo(p[0] * s, p[1] * s)
            var i = 2; while (i < p.size) { path.lineTo(p[i] * s, p[i + 1] * s); i += 2 }
            path.close(); drawPath(path, tint, style = Fill)
        }
        when (kind) {
            Ico.PLAY -> poly(8f, 5f, 19f, 12f, 8f, 19f)
            Ico.PAUSE -> { drawRect(tint, Offset(6f * s, 5f * s), Size(4f * s, 14f * s)); drawRect(tint, Offset(14f * s, 5f * s), Size(4f * s, 14f * s)) }
            Ico.NEXT -> { poly(6f, 6f, 16f, 12f, 6f, 18f); drawRect(tint, Offset(16f * s, 6f * s), Size(2.5f * s, 12f * s)) }
            Ico.PREV -> { poly(18f, 6f, 8f, 12f, 18f, 18f); drawRect(tint, Offset(5.5f * s, 6f * s), Size(2.5f * s, 12f * s)) }
            Ico.CLOSE -> { line(this, 6f, 6f, 18f, 18f); line(this, 18f, 6f, 6f, 18f) }
            Ico.DOWN -> line(this, 6f, 9f, 12f, 15f, 18f, 9f)
            Ico.BACK -> line(this, 15f, 5f, 8f, 12f, 15f, 19f)
            Ico.FULL -> { line(this, 4f, 9f, 4f, 4f, 9f, 4f); line(this, 15f, 4f, 20f, 4f, 20f, 9f); line(this, 20f, 15f, 20f, 20f, 15f, 20f); line(this, 9f, 20f, 4f, 20f, 4f, 15f) }
            Ico.FULL_EXIT -> { line(this, 9f, 4f, 9f, 9f, 4f, 9f); line(this, 15f, 4f, 15f, 9f, 20f, 9f); line(this, 20f, 15f, 15f, 15f, 15f, 20f); line(this, 4f, 15f, 9f, 15f, 9f, 20f) }
            Ico.TUNE -> {
                line(this, 4f, 6f, 20f, 6f); line(this, 4f, 12f, 20f, 12f); line(this, 4f, 18f, 20f, 18f)
                drawCircle(tint, 2.6f * s, Offset(9f * s, 6f * s)); drawCircle(tint, 2.6f * s, Offset(15f * s, 12f * s)); drawCircle(tint, 2.6f * s, Offset(8f * s, 18f * s))
            }
        }
    }
}
