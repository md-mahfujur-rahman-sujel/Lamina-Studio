package org.lamina.android.core.designsystem

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import org.lamina.android.core.model.AnimationConfig
import org.lamina.android.core.model.LaminaMotionProfile
import org.lamina.android.core.model.MotionCurveStyle
import org.lamina.android.core.model.MotionPresetId
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Shared Motion Physics Engine (Phase 2C) driving launcher pages, folders,
 * app drawer, dock, icon presses, widget movement, and preview physics.
 */
object LaminaMotionEngine {

    fun presetProfile(preset: MotionPresetId): LaminaMotionProfile = when (preset) {
        MotionPresetId.CUPERTINO_SMOOTH -> LaminaMotionProfile(
            preset = MotionPresetId.CUPERTINO_SMOOTH,
            stiffness = 340f,
            dampingRatio = 0.84f,
            durationMs = 280,
            velocityScale = 1.0f,
            curveStyle = MotionCurveStyle.SPRING,
            scaleIntensity = 0.06f,
            opacityTransition = true,
            blurIntensity = 0.72f,
            translationDp = 18f,
            rotationDegrees = 0f,
            reducedMotion = false,
        )
        MotionPresetId.SOFT_SPRING -> LaminaMotionProfile(
            preset = MotionPresetId.SOFT_SPRING,
            stiffness = 240f,
            dampingRatio = 0.66f,
            durationMs = 360,
            velocityScale = 0.92f,
            curveStyle = MotionCurveStyle.SPRING,
            scaleIntensity = 0.10f,
            opacityTransition = true,
            blurIntensity = 0.80f,
            translationDp = 24f,
            rotationDegrees = 1.5f,
            reducedMotion = false,
        )
        MotionPresetId.MINIMAL_FADE -> LaminaMotionProfile(
            preset = MotionPresetId.MINIMAL_FADE,
            stiffness = 460f,
            dampingRatio = 1.0f,
            durationMs = 190,
            velocityScale = 1.15f,
            curveStyle = MotionCurveStyle.EASE_OUT_CUBIC,
            scaleIntensity = 0.015f,
            opacityTransition = true,
            blurIntensity = 0.35f,
            translationDp = 6f,
            rotationDegrees = 0f,
            reducedMotion = false,
        )
        MotionPresetId.FLUID_MOTION -> LaminaMotionProfile(
            preset = MotionPresetId.FLUID_MOTION,
            stiffness = 290f,
            dampingRatio = 0.74f,
            durationMs = 340,
            velocityScale = 1.15f,
            curveStyle = MotionCurveStyle.SPRING,
            scaleIntensity = 0.12f,
            opacityTransition = true,
            blurIntensity = 0.95f,
            translationDp = 28f,
            rotationDegrees = 2.0f,
            reducedMotion = false,
        )
        MotionPresetId.FAST_RESPONSIVE -> LaminaMotionProfile(
            preset = MotionPresetId.FAST_RESPONSIVE,
            stiffness = 520f,
            dampingRatio = 0.90f,
            durationMs = 175,
            velocityScale = 1.35f,
            curveStyle = MotionCurveStyle.FAST_OUT_SLOW_IN,
            scaleIntensity = 0.04f,
            opacityTransition = true,
            blurIntensity = 0.55f,
            translationDp = 12f,
            rotationDegrees = 0f,
            reducedMotion = false,
        )
        MotionPresetId.REDUCED_MOTION -> LaminaMotionProfile(
            preset = MotionPresetId.REDUCED_MOTION,
            stiffness = Spring.StiffnessHigh,
            dampingRatio = Spring.DampingRatioNoBouncy,
            durationMs = 100,
            velocityScale = 1.0f,
            curveStyle = MotionCurveStyle.LINEAR_REDUCED,
            scaleIntensity = 0f,
            opacityTransition = true,
            blurIntensity = 0f,
            translationDp = 0f,
            rotationDegrees = 0f,
            reducedMotion = true,
        )
    }

    fun resolveMotionProfile(
        animationConfig: AnimationConfig?,
        userPresetOverride: String? = null,
        reducedMotionAccessibility: Boolean = false,
    ): LaminaMotionProfile {
        if (reducedMotionAccessibility || animationConfig?.reducedMotion == true) {
            return presetProfile(MotionPresetId.REDUCED_MOTION)
        }

        val overridePreset = if (!userPresetOverride.isNullOrBlank() && userPresetOverride != "theme-default") {
            MotionPresetId.fromWireOrNull(userPresetOverride)
        } else {
            null
        }
        if (overridePreset != null) {
            return presetProfile(overridePreset)
        }

        val themePreset = MotionPresetId.fromWireOrNull(animationConfig?.preset)
        if (animationConfig == null) {
            return presetProfile(themePreset ?: MotionPresetId.CUPERTINO_SMOOTH)
        }

        val base = presetProfile(themePreset ?: MotionPresetId.CUPERTINO_SMOOTH)
        val clampedStiffness = animationConfig.stiffness.coerceIn(120f, 800f)
        val computedRatio = (animationConfig.damping / (2f * sqrt(clampedStiffness)))
            .coerceIn(0.45f, 1.15f)
        val speedFactor = animationConfig.speedScale.coerceIn(0.5f, 1.8f)
        val estimatedDuration = (base.durationMs / speedFactor).roundToInt().coerceIn(110, 620)

        return base.copy(
            stiffness = clampedStiffness,
            dampingRatio = if (themePreset != null && animationConfig.preset != "cupertino-smooth") {
                base.dampingRatio
            } else {
                computedRatio
            },
            durationMs = estimatedDuration,
            velocityScale = animationConfig.velocityScale.coerceIn(0.5f, 2.0f),
            blurIntensity = animationConfig.blurIntensity.coerceIn(0f, 1f),
            translationDp = animationConfig.translationDp.coerceIn(0f, 44f),
            rotationDegrees = animationConfig.rotationDegrees.coerceIn(0f, 6f),
            reducedMotion = false,
        )
    }

    fun <T> physicsSpec(profile: LaminaMotionProfile): FiniteAnimationSpec<T> {
        if (profile.reducedMotion || profile.curveStyle == MotionCurveStyle.LINEAR_REDUCED) {
            return tween(durationMillis = profile.durationMs.coerceAtMost(120), easing = LinearOutSlowInEasing)
        }
        return when (profile.curveStyle) {
            MotionCurveStyle.SPRING -> spring(
                dampingRatio = profile.dampingRatio.coerceIn(0.42f, 1.2f),
                stiffness = profile.stiffness.coerceIn(120f, 800f),
            )
            MotionCurveStyle.EASE_OUT_CUBIC -> tween(
                durationMillis = profile.durationMs.coerceIn(120, 600),
                easing = CubicBezierEasing(0.16f, 0.96f, 0.32f, 1f),
            )
            MotionCurveStyle.FAST_OUT_SLOW_IN -> tween(
                durationMillis = profile.durationMs.coerceIn(110, 500),
                easing = FastOutSlowInEasing,
            )
            MotionCurveStyle.LINEAR_REDUCED -> tween(
                durationMillis = 100,
                easing = LinearOutSlowInEasing,
            )
        }
    }

    fun floatSpring(profile: LaminaMotionProfile): FiniteAnimationSpec<Float> = physicsSpec(profile)

    fun dpSpring(profile: LaminaMotionProfile): FiniteAnimationSpec<Dp> = physicsSpec(profile)
}

@Composable
fun rememberLaminaMotionProfile(
    animationConfig: AnimationConfig?,
    userPresetOverride: String? = null,
    reducedMotionAccessibility: Boolean = false,
): LaminaMotionProfile = remember(animationConfig, userPresetOverride, reducedMotionAccessibility) {
    LaminaMotionEngine.resolveMotionProfile(
        animationConfig = animationConfig,
        userPresetOverride = userPresetOverride,
        reducedMotionAccessibility = reducedMotionAccessibility,
    )
}

/**
 * Press feedback for tappable surfaces: the surface dips under the finger and springs back on
 * release. Reduced motion disables it entirely.
 */
@Composable
fun Modifier.laminaPressScale(
    pressed: Boolean,
    profile: LaminaMotionProfile,
    pressedScale: Float = 0.93f,
): Modifier {
    if (profile.reducedMotion) return this
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = if (pressed) Spring.DampingRatioNoBouncy else 0.62f,
            stiffness = if (pressed) 900f else 420f,
        ),
        label = "laminaPressScale",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
fun Modifier.laminaInteractiveScale(
    isSelectedOrPressed: Boolean,
    profile: LaminaMotionProfile,
): Modifier {
    val targetScale = when {
        profile.reducedMotion -> 1f
        isSelectedOrPressed -> 1f + profile.scaleIntensity.coerceIn(0f, 0.14f)
        else -> 1f
    }
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = LaminaMotionEngine.floatSpring(profile),
        label = "laminaInteractiveScale",
    )
    return if (profile.reducedMotion) {
        this
    } else {
        this.graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
    }
}
