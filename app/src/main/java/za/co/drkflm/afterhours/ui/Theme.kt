package za.co.aftrhrs.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp

val Void = Color(0xFF050208)
val Panel = Color(0xFF130B1B)
val Raised = Color(0xFF1F1229)
val Electric = Color(0xFF168BFF)
val Cyan = Color(0xFF11D8FF)
val HotPink = Color(0xFFA94DFF)
val Lavender = Color(0xFFC4A6FF)
val Muted = Color.White.copy(alpha = .58f)
val Neon = Brush.linearGradient(
    colors = listOf(HotPink, Electric, Cyan),
    start = Offset.Zero,
    end = Offset.Infinite,
)
private val NeonEdge = Brush.linearGradient(
    colorStops = arrayOf(
        0f to HotPink.copy(alpha = .78f),
        .62f to HotPink.copy(alpha = .66f),
        .88f to Electric.copy(alpha = .8f),
        1f to Cyan.copy(alpha = .9f),
    ),
    start = Offset.Zero,
    end = Offset.Infinite,
)

private val scheme = darkColorScheme(primary = Electric, secondary = HotPink, tertiary = Cyan, background = Void, surface = Panel, surfaceVariant = Raised, onPrimary = Color.White, onBackground = Color.White, onSurface = Color.White)

@Composable fun AftrhrsTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)

fun Modifier.glassCard(padding: Int = 16) = this
    .background(
        Brush.linearGradient(
            colors = listOf(HotPink.copy(alpha = .08f), Raised.copy(alpha = .45f), Color.White.copy(alpha = .035f)),
            start = Offset.Zero,
            end = Offset.Infinite,
        ),
        RoundedCornerShape(24.dp),
    )
    .border(1.dp, NeonEdge, RoundedCornerShape(24.dp))
    .padding(padding.dp)

@Composable fun ElectricButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(50)
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.shadow(13.dp, shape, ambientColor = HotPink.copy(alpha = .52f), spotColor = Electric.copy(alpha = .9f)),
        shape = shape,
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, disabledContainerColor = Color.Transparent),
        contentPadding = PaddingValues(),
    ) {
        Row(
            Modifier.fillMaxWidth().background(if (enabled) Neon else Brush.linearGradient(listOf(Raised, Raised)), shape).padding(horizontal = 20.dp, vertical = 15.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

@Composable fun NeonButton(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    ElectricButton(onClick, Modifier.fillMaxWidth(), enabled) { Text(text, style = MaterialTheme.typography.titleMedium) }

@Composable fun NightBackground(content: @Composable BoxScope.() -> Unit) {
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(
            Modifier.fillMaxSize()
                .background(Void)
                .safeDrawingPadding()
                .background(
                    Brush.linearGradient(
                        colors = listOf(HotPink.copy(alpha = .09f), Color.Transparent, Electric.copy(alpha = .055f), Cyan.copy(alpha = .03f)),
                        start = Offset.Zero,
                        end = Offset.Infinite,
                    ),
                ),
        ) {
            CompositionLocalProvider(LocalContentColor provides Color.White) { content() }
        }
    }
}
