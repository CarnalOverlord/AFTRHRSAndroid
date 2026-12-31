package za.co.aftrhrs.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlin.math.cos
import kotlin.math.sin

/** Reusable electric blue and violet AFTRHRS loader. Its infinite transition is removed with the composable. */
@Composable
fun AFTRHRSNeonLoader(modifier: Modifier = Modifier, size: Dp = 64.dp) {
    val context = LocalContext.current
    val animationsEnabled = remember(context) { ValueAnimator.areAnimatorsEnabled() }

    if (animationsEnabled) {
        val transition = rememberInfiniteTransition(label = "aftrhrs-neon-loader")
        val rotation by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(1_200, easing = LinearEasing), RepeatMode.Restart),
            label = "loader-rotation"
        )
        val glow by transition.animateFloat(
            initialValue = 0.42f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(760, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "loader-glow"
        )
        val counterRotation by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(2_050, easing = LinearEasing), RepeatMode.Restart),
            label = "loader-counter-rotation",
        )
        NeonLoaderCanvas(modifier, size, rotation, counterRotation, glow)
    } else {
        NeonLoaderCanvas(modifier, size, rotation = 0f, counterRotation = 42f, glow = 0.65f)
    }
}

@Composable
private fun NeonLoaderCanvas(modifier: Modifier, size: Dp, rotation: Float, counterRotation: Float, glow: Float) {
    Canvas(
        modifier = modifier.size(size).semantics { contentDescription = "Loading" }
    ) {
        val dimension = this.size.minDimension
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val outerInset = dimension * .17f
        val outerTopLeft = Offset(outerInset, outerInset)
        val outerSize = Size(dimension - outerInset * 2f, dimension - outerInset * 2f)
        val gradient = Brush.sweepGradient(listOf(HotPink, Electric, Cyan, HotPink), center)
        val innerGradient = Brush.sweepGradient(listOf(Cyan, Electric, HotPink, Cyan), center)
        val start = -98f + rotation

        drawCircle(
            brush = Brush.radialGradient(
                listOf(Electric.copy(alpha = .2f * glow), HotPink.copy(alpha = .11f * glow), Color.Transparent),
                center = center,
                radius = dimension * .58f,
            ),
            radius = dimension * .58f,
            center = center,
        )
        drawArc(Color.White.copy(alpha = .12f), -90f, 360f, false, outerTopLeft, outerSize,
            style = Stroke(width = 1.6.dp.toPx()))

        // Broad translucent passes create a soft neon bloom without an offscreen blur.
        drawArc(gradient, start, 282f, false, outerTopLeft, outerSize,
            alpha = glow * .1f, style = Stroke(width = 12.dp.toPx(), cap = StrokeCap.Round))
        drawArc(gradient, start, 282f, false, outerTopLeft, outerSize,
            alpha = glow * .24f, style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round))
        drawArc(gradient, start, 282f, false, outerTopLeft, outerSize,
            alpha = .98f, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))

        val innerInset = dimension * .31f
        val innerTopLeft = Offset(innerInset, innerInset)
        val innerSize = Size(dimension - innerInset * 2f, dimension - innerInset * 2f)
        drawArc(innerGradient, 125f - counterRotation, 128f, false, innerTopLeft, innerSize,
            alpha = glow * .14f, style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round))
        drawArc(innerGradient, 125f - counterRotation, 128f, false, innerTopLeft, innerSize,
            alpha = .9f, style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round))

        val beadRadius = outerSize.width / 2f
        fun drawOrbitingLight(angle: Float, color: Color) {
            val radians = Math.toRadians(angle.toDouble())
            val point = Offset(
                center.x + cos(radians).toFloat() * beadRadius,
                center.y + sin(radians).toFloat() * beadRadius,
            )
            drawCircle(color.copy(alpha = .18f * glow), 8.dp.toPx(), point)
            drawCircle(color.copy(alpha = .34f * glow), 5.dp.toPx(), point)
            drawCircle(color, 2.2.dp.toPx(), point)
        }
        drawOrbitingLight(start + 282f, Cyan)
        drawOrbitingLight(start + 146f, HotPink)

        drawCircle(Color.White.copy(alpha = .18f), dimension * .095f, center,
            style = Stroke(width = 1.dp.toPx()))
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .95f), Cyan.copy(alpha = .8f), Electric.copy(alpha = .4f))),
            dimension * .035f, center)
    }
}
