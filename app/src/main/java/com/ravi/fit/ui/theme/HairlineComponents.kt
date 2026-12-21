package com.ravi.fit.ui.theme

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Matrix
import android.graphics.SweepGradient
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Default corner radius (`16.dp`) shared by SimplyFit hairline cards and thinking borders. */
val HairlineCardCornerRadius: Dp = 16.dp

/** Default `1.dp` hairline border thickness separating cards without heavy shadows. */
val HairlineBorderWidth: Dp = 1.dp

/** Crisp inner border thickness (`1.5.dp`) drawn during active Gemini thinking glow. */
private val GlowBorderWidth: Dp = 1.5.dp

/** Soft outer ambient halo stroke width (`4.dp`) surrounding active Gemini thinking surfaces. */
private val GlowHaloStrokeWidth: Dp = 4.dp

/** Sky-cyan intermediate gradient stop bridging Cobalt and Emerald in the Gemini sweep. */
private val GeminiGlowSkyAccent = Color(0xFF38BDF8)

/** Default animation duration scale (`1.0f`) when system settings do not override animations. */
private const val DEFAULT_ANIMATOR_SCALE = 1.0f

/** Animator scale threshold at or below which reduced motion is active. */
private const val REDUCED_MOTION_SCALE_THRESHOLD = 0.0f

/** Full 360-degree sweep rotation cycle duration in milliseconds (`2400ms` at 60fps). */
private const val GLOW_ROTATION_DURATION_MS = 2_400

/** Ambient alpha halo pulse half-cycle duration in milliseconds (`1400ms`). */
private const val GLOW_PULSE_DURATION_MS = 1_400

/** Starting angle in degrees for the rotating Gemini sweep gradient. */
private const val GLOW_START_ANGLE_DEGREES = 0f

/** Full circle end angle in degrees for the rotating Gemini sweep gradient. */
private const val GLOW_END_ANGLE_DEGREES = 360f

/** Static fallback sweep angle in degrees when system reduced motion is enabled. */
private const val REDUCED_MOTION_STATIC_ANGLE_DEGREES = 45f

/** Minimum ambient halo alpha during animated Gemini thinking pulse. */
private const val GLOW_HALO_MIN_ALPHA = 0.18f

/** Maximum ambient halo alpha during animated Gemini thinking pulse. */
private const val GLOW_HALO_MAX_ALPHA = 0.34f

/** Static ambient halo alpha rendered when system reduced motion is enabled. */
private const val REDUCED_MOTION_STATIC_HALO_ALPHA = 0.24f

/** Gradient stop positions for Cobalt -> Sky -> Emerald -> Cobalt seamless wraparound. */
private val GLOW_GRADIENT_STOPS = floatArrayOf(0f, 0.33f, 0.66f, 1f)

/** Divisor (`2f`) used to compute the geometric center and half-stroke insets. */
private const val HALF_DIVISOR = 2f

/** Minimum positive pixel dimension required before constructing a [SweepGradient]. */
private const val MIN_DRAWABLE_SIZE_PX = 0f

/**
 * Reusable zero-elevation Material 3 hairline card with a crisp `1.dp` `outlineVariant` border
 * and clean dark/light surface coloring.
 *
 * When [onClick] is `null`, renders a non-interactive container so accessibility touch-target
 * audits never treat passive summary cards as clickable controls.
 *
 * @param modifier Optional [Modifier] applied to the outer card container.
 * @param shape Card corner shape, defaulting to [HairlineCardCornerRadius].
 * @param containerColor Surface fill color, defaulting to `MaterialTheme.colorScheme.surfaceContainer`.
 * @param borderColor Hairline border stroke color, defaulting to `MaterialTheme.colorScheme.outlineVariant`.
 * @param borderWidth Hairline border thickness, defaulting to [HairlineBorderWidth].
 * @param onClick Optional click handler turning the card into an interactive surface.
 * @param enabled Whether the card responds to [onClick] when interactive.
 * @param content Columnar content rendered inside the hairline card.
 */
@Composable
fun FitHairlineCard(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(HairlineCardCornerRadius),
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant,
    borderWidth: Dp = HairlineBorderWidth,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val border = BorderStroke(width = borderWidth, color = borderColor)
    val colors = CardDefaults.cardColors(containerColor = containerColor)
    val elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    if (onClick != null) {
        Card(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier,
            shape = shape,
            colors = colors,
            border = border,
            elevation = elevation,
            content = content,
        )
    } else {
        Card(
            modifier = modifier,
            shape = shape,
            colors = colors,
            border = border,
            elevation = elevation,
            content = content,
        )
    }
}

/**
 * Applies an animated Gemini Thinking Glow border and subtle ambient alpha halo when [active] is
 * `true`, smoothly rotating a Cobalt -> Sky -> Emerald -> Cobalt sweep gradient at 60fps.
 *
 * Automatically honors Android reduced-motion accessibility settings (`animator_duration_scale == 0`
 * or disabled `ValueAnimator` animators) by falling back to a calm static gradient border + halo
 * without infinite motion. Returns `this` unmodified when [active] is `false`.
 *
 * @param active Whether the Gemini AI Coach is actively thinking or refining.
 * @param cornerRadius Corner radius matching the decorated card or surface, defaulting to [HairlineCardCornerRadius].
 */
fun Modifier.geminiThinkingGlow(
    active: Boolean,
    cornerRadius: Dp = HairlineCardCornerRadius,
): Modifier {
    if (!active) return this
    return composed {
        val context = LocalContext.current
        val semanticColors = FitThemeTokens.semanticColors
        val reducedMotion = remember(context) { isReducedMotionEnabled(context) }

        val sweepAngleDegrees: Float
        val haloAlpha: Float
        if (reducedMotion) {
            sweepAngleDegrees = REDUCED_MOTION_STATIC_ANGLE_DEGREES
            haloAlpha = REDUCED_MOTION_STATIC_HALO_ALPHA
        } else {
            val infiniteTransition = rememberInfiniteTransition(label = "gemini_thinking_glow")
            val animatedAngle by infiniteTransition.animateFloat(
                initialValue = GLOW_START_ANGLE_DEGREES,
                targetValue = GLOW_END_ANGLE_DEGREES,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = GLOW_ROTATION_DURATION_MS, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "gemini_glow_angle",
            )
            val animatedHaloAlpha by infiniteTransition.animateFloat(
                initialValue = GLOW_HALO_MIN_ALPHA,
                targetValue = GLOW_HALO_MAX_ALPHA,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = GLOW_PULSE_DURATION_MS, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "gemini_glow_halo_alpha",
            )
            sweepAngleDegrees = animatedAngle
            haloAlpha = animatedHaloAlpha
        }

        val cobaltArgb = semanticColors.coachAccent.toArgb()
        val skyArgb = GeminiGlowSkyAccent.toArgb()
        val emeraldArgb = semanticColors.zoneAccent.toArgb()
        val colorStopInts = remember(cobaltArgb, skyArgb, emeraldArgb) {
            intArrayOf(cobaltArgb, skyArgb, emeraldArgb, cobaltArgb)
        }
        val rotationMatrix = remember { Matrix() }

        drawWithContent {
            drawContent()
            if (size.width > MIN_DRAWABLE_SIZE_PX && size.height > MIN_DRAWABLE_SIZE_PX) {
                val centerX = size.width / HALF_DIVISOR
                val centerY = size.height / HALF_DIVISOR
                rotationMatrix.reset()
                rotationMatrix.setRotate(sweepAngleDegrees, centerX, centerY)
                val sweepShader = SweepGradient(
                    centerX,
                    centerY,
                    colorStopInts,
                    GLOW_GRADIENT_STOPS,
                ).apply {
                    setLocalMatrix(rotationMatrix)
                }
                val sweepBrush = ShaderBrush(sweepShader)
                val radiusPx = cornerRadius.toPx()
                val haloStrokePx = GlowHaloStrokeWidth.toPx()
                val borderStrokePx = GlowBorderWidth.toPx()
                val borderInsetPx = borderStrokePx / HALF_DIVISOR

                drawRoundRect(
                    brush = sweepBrush,
                    topLeft = Offset.Zero,
                    size = size,
                    cornerRadius = CornerRadius(radiusPx, radiusPx),
                    alpha = haloAlpha,
                    style = Stroke(width = haloStrokePx),
                )
                drawRoundRect(
                    brush = sweepBrush,
                    topLeft = Offset(borderInsetPx, borderInsetPx),
                    size = Size(
                        width = (size.width - borderStrokePx).coerceAtLeast(MIN_DRAWABLE_SIZE_PX),
                        height = (size.height - borderStrokePx).coerceAtLeast(MIN_DRAWABLE_SIZE_PX),
                    ),
                    cornerRadius = CornerRadius(
                        (radiusPx - borderInsetPx).coerceAtLeast(MIN_DRAWABLE_SIZE_PX),
                        (radiusPx - borderInsetPx).coerceAtLeast(MIN_DRAWABLE_SIZE_PX),
                    ),
                    style = Stroke(width = borderStrokePx),
                )
            }
        }
    }
}

/**
 * Checks whether system reduced-motion preferences or disabled animators are active.
 *
 * @param context Android [Context] supplying `ContentResolver` for global animator scale lookup.
 * @return `true` when animations should remain static.
 */
private fun isReducedMotionEnabled(context: Context): Boolean {
    val animatorScale = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            DEFAULT_ANIMATOR_SCALE,
        )
    }.getOrDefault(DEFAULT_ANIMATOR_SCALE)
    return animatorScale <= REDUCED_MOTION_SCALE_THRESHOLD || !ValueAnimator.areAnimatorsEnabled()
}
