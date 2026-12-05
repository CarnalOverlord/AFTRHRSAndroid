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

/** Reusable neon-purple AFTRHRS loader. Its infinite transition is removed with the composable. */
@Composable
fun AFTRHRSNeonLoader(modifier: Modifier = Modifier, size: Dp = 48.dp) {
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
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "loader-glow"
        )
        NeonLoaderCanvas(modifier, size, rotation, glow)
    } else {
        NeonLoaderCanvas(modifier, size, rotation = 0f, glow = 0.6f)
    }
}

@Composable
private fun NeonLoaderCanvas(modifier: Modifier, size: Dp, rotation: Float, glow: Float) {
    val gradientColors = listOf(
        Color(0xFFA020F0),
        Color(0xFFFF00FF),
        Color(0xFFE9DEFF),
        Color(0xFFA020F0)
    )
    val track = Color(0xFF432356).copy(alpha = 0.68f)

    Canvas(
        modifier = modifier.size(size).semantics { contentDescription = "Loading" }
    ) {
        val stroke = 3.dp.toPx()
        val inset = stroke / 2f
        val arcTopLeft = Offset(inset, inset)
        val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val gradient = Brush.sweepGradient(gradientColors, center)
        val start = -90f + rotation

        drawArc(
            color = track,
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = arcTopLeft,
            size = arcSize,
            style = Stroke(width = 2.dp.toPx())
        )
        // Layered translucent arcs provide a soft halo without an offscreen blur pass.
        drawArc(gradient, start, 108f, false, arcTopLeft, arcSize,
            alpha = glow * 0.12f, style = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round))
        drawArc(gradient, start, 108f, false, arcTopLeft, arcSize,
            alpha = glow * 0.22f, style = Stroke(width = 5.5.dp.toPx(), cap = StrokeCap.Round))
        drawArc(gradient, start, 108f, false, arcTopLeft, arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Round))
    }
}
