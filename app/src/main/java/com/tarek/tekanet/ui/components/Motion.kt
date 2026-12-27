package com.tarek.tekanet.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import java.util.Locale
import kotlinx.coroutines.delay

/** True when the system asks for reduced motion (Animator duration scale = 0). */
val LocalReduceMotion = staticCompositionLocalOf { false }

@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        )
        scale == 0f
    }
}

/** Hands out the 0,1,2... order for cards on one screen so their entry can stagger. */
class CardStaggerState {
    private var next = 0
    fun take(): Int = next++
}

val LocalCardStagger = staticCompositionLocalOf<CardStaggerState?> { null }

/**
 * Fade and lift a card in, 60 ms after the one above it. Under reduce-motion it simply
 * appears: no scale, no delay.
 */
@Composable
fun Modifier.cardEntrance(index: Int): Modifier {
    val reduce = LocalReduceMotion.current
    var entered by remember { mutableStateOf(false) }

    LaunchedEffect(index, reduce) {
        if (reduce) {
            entered = true
        } else {
            delay(index * 60L)
            entered = true
        }
    }

    val progress by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "cardEntrance",
    )

    return graphicsLayer {
        alpha = progress
        val scale = 0.96f + 0.04f * progress
        scaleX = scale
        scaleY = scale
    }
}

/** Press feedback: the surface shrinks a little and springs back. */
@Composable
fun Modifier.pressScale(
    interactionSource: InteractionSource,
    pressedScale: Float = 0.96f,
): Modifier {
    val reduce = LocalReduceMotion.current
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reduce) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 700f),
        label = "pressScale",
    )
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * A number that counts up when it changes, but snaps on the first value it ever shows so
 * opening a screen does not play a slot machine.
 */
@Composable
fun AnimatedNumber(
    value: Float,
    format: (Float) -> String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.displaySmall,
    color: Color = MaterialTheme.colorScheme.onSurface,
) {
    val reduce = LocalReduceMotion.current
    val animated = remember { Animatable(value) }
    var firstValue by remember { mutableStateOf(true) }

    LaunchedEffect(value, reduce) {
        when {
            firstValue -> {
                animated.snapTo(value)
                firstValue = false
            }
            reduce -> animated.snapTo(value)
            else -> animated.animateTo(value, tween(durationMillis = 400))
        }
    }

    Text(text = format(animated.value), modifier = modifier, style = style, color = color)
}

/** Locale-independent number text for the counters. */
fun oneDecimal(value: Float): String = String.format(Locale.US, "%.1f", value)
