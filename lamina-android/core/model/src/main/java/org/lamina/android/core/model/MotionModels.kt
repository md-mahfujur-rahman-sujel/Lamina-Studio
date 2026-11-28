package org.lamina.android.core.model

import kotlinx.serialization.Serializable

enum class MotionPresetId(
    val wireId: String,
    val displayName: String,
    val description: String,
) {
    CUPERTINO_SMOOTH(
        wireId = "cupertino-smooth",
        displayName = "Cupertino Smooth",
        description = "Balanced critically damped spring with subtle depth scale.",
    ),
    SOFT_SPRING(
        wireId = "soft-spring",
        displayName = "Soft Spring",
        description = "Gentle elastic bounce for folders, dock, and sheet transitions.",
    ),
    MINIMAL_FADE(
        wireId = "minimal-fade",
        displayName = "Minimal Fade",
        description = "Crisp opacity crossfades with minimal spatial travel.",
    ),
    FLUID_MOTION(
        wireId = "fluid-motion",
        displayName = "Fluid Motion",
        description = "Expressive momentum, glide translation, and backdrop blur sweep.",
    ),
    FAST_RESPONSIVE(
        wireId = "fast-responsive",
        displayName = "Fast Responsive",
        description = "High-stiffness immediate feedback for power users.",
    ),
    REDUCED_MOTION(
        wireId = "reduced-motion",
        displayName = "Reduced Motion",
        description = "Accessibility-first minimal motion removing bounce, scale, and blur sweep.",
    );

    companion object {
        fun fromWireOrNull(raw: String?): MotionPresetId? {
            if (raw.isNullOrBlank()) return null
            val cleaned = raw.trim().lowercase()
            return entries.firstOrNull {
                it.wireId == cleaned || it.name.lowercase() == cleaned || it.displayName.lowercase() == cleaned
            }
        }
    }
}

enum class MotionCurveStyle(val label: String) {
    SPRING("Physical Spring"),
    EASE_OUT_CUBIC("Cubic Deceleration"),
    FAST_OUT_SLOW_IN("Standard Easing"),
    LINEAR_REDUCED("Minimal Linear Fade"),
}

@Serializable
data class LaminaMotionProfile(
    val preset: MotionPresetId = MotionPresetId.CUPERTINO_SMOOTH,
    val stiffness: Float = 340f,
    val dampingRatio: Float = 0.82f,
    val durationMs: Int = 280,
    val velocityScale: Float = 1.0f,
    val curveStyle: MotionCurveStyle = MotionCurveStyle.SPRING,
    val scaleIntensity: Float = 0.06f,
    val opacityTransition: Boolean = true,
    val blurIntensity: Float = 0.72f,
    val translationDp: Float = 18f,
    val rotationDegrees: Float = 0f,
    val reducedMotion: Boolean = false,
)
