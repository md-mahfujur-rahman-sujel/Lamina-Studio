package org.lamina.android.core.designsystem

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.lamina.android.core.model.AnimationConfig
import org.lamina.android.core.model.MotionCurveStyle
import org.lamina.android.core.model.MotionPresetId

class MotionPhysicsEngineTest {

    @Test
    fun `all six Phase 2C animation presets resolve with distinct valid physics bounds`() {
        val presets = MotionPresetId.entries
        assertEquals(6, presets.size)

        presets.forEach { preset ->
            val profile = LaminaMotionEngine.presetProfile(preset)
            assertEquals(preset, profile.preset)
            assertTrue(profile.stiffness > 0f)
            assertTrue(profile.dampingRatio > 0f)
            assertTrue(profile.durationMs in 80..650)
            assertTrue(profile.blurIntensity in 0f..1f)
            assertTrue(profile.scaleIntensity in 0f..0.2f)
        }
    }

    @Test
    fun `reduced motion accessibility overrides theme spring parameters and eliminates travel`() {
        val expressiveConfig = AnimationConfig(
            preset = "fluid-motion",
            stiffness = 280f,
            damping = 18f,
            speedScale = 0.8f,
            translationDp = 32f,
            rotationDegrees = 4f,
            blurIntensity = 0.9f,
            reducedMotion = false,
        )

        val reduced = LaminaMotionEngine.resolveMotionProfile(
            animationConfig = expressiveConfig,
            userPresetOverride = null,
            reducedMotionAccessibility = true,
        )

        assertTrue(reduced.reducedMotion)
        assertEquals(MotionPresetId.REDUCED_MOTION, reduced.preset)
        assertEquals(MotionCurveStyle.LINEAR_REDUCED, reduced.curveStyle)
        assertEquals(0f, reduced.scaleIntensity, 0.001f)
        assertEquals(0f, reduced.translationDp, 0.001f)
        assertEquals(0f, reduced.rotationDegrees, 0.001f)
        assertEquals(0f, reduced.blurIntensity, 0.001f)
    }

    @Test
    fun `user preset override takes precedence over theme config unless set to theme-default`() {
        val themeConfig = AnimationConfig(preset = "cupertino-smooth", stiffness = 340f, damping = 28f)

        val overridden = LaminaMotionEngine.resolveMotionProfile(
            animationConfig = themeConfig,
            userPresetOverride = "fast-responsive",
            reducedMotionAccessibility = false,
        )
        assertEquals(MotionPresetId.FAST_RESPONSIVE, overridden.preset)
        assertEquals(520f, overridden.stiffness, 0.1f)

        val defaultFollow = LaminaMotionEngine.resolveMotionProfile(
            animationConfig = themeConfig,
            userPresetOverride = "theme-default",
            reducedMotionAccessibility = false,
        )
        assertEquals(MotionPresetId.CUPERTINO_SMOOTH, defaultFollow.preset)
        assertFalse(defaultFollow.reducedMotion)
    }
}
