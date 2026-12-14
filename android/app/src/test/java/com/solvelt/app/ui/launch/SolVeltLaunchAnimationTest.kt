package com.solvelt.app.ui.launch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SolVeltLaunchAnimationTest {

    @Test
    fun initialRestFrameMatchesSystemSplash() {
        for (t in listOf(0L, 40L, LaunchAnimationSpec.SETTLE_END_MS)) {
            val frame = evaluateLaunchAnimationFrame(t)
            assertEquals(1.0f, frame.logoScale, 1e-4f)
            assertEquals(1.0f, frame.backdropAlpha, 1e-4f)
            assertEquals(1.0f, frame.obsidianFillAlpha, 1e-4f)
            assertEquals(1.0f, frame.innerDetailsAlpha, 1e-4f)
            assertEquals(1.0f, frame.borderAlpha, 1e-4f)
            assertEquals(0.0f, frame.rimGlowAlpha, 1e-4f)
            assertEquals(LaunchAnimationSpec.CONTENT_INITIAL_SCALE, frame.contentScale, 1e-4f)
            assertTrue(frame.blocksTouch)
            assertFalse(frame.isFinished)
        }
    }

    @Test
    fun anticipationPullBackDipsMonotonicallyAndBuildsRimGlow() {
        var previousScale = LaunchAnimationSpec.REST_SCALE
        var previousGlow = 0f

        for (t in (LaunchAnimationSpec.SETTLE_END_MS + 16L)..LaunchAnimationSpec.DIP_END_MS step 16L) {
            val frame = evaluateLaunchAnimationFrame(t)
            assertTrue("Expected logoScale to decrease at ${t}ms", frame.logoScale <= previousScale)
            assertTrue("Expected rimGlowAlpha to increase at ${t}ms", frame.rimGlowAlpha >= previousGlow)
            assertEquals(1.0f, frame.obsidianFillAlpha, 1e-4f)
            assertEquals(1.0f, frame.innerDetailsAlpha, 1e-4f)
            assertEquals(1.0f, frame.borderAlpha, 1e-4f)
            assertEquals(1.0f, frame.backdropAlpha, 1e-4f)
            previousScale = frame.logoScale
            previousGlow = frame.rimGlowAlpha
        }

        val dipEnd = evaluateLaunchAnimationFrame(LaunchAnimationSpec.DIP_END_MS)
        assertEquals(LaunchAnimationSpec.DIP_MIN_SCALE, dipEnd.logoScale, 1e-4f)
        assertEquals(LaunchAnimationSpec.RIM_GLOW_PEAK_ALPHA, dipEnd.rimGlowAlpha, 1e-4f)
    }

    @Test
    fun explosiveZoomThroughOpensPortalExponentiallyAndSettlesContent() {
        var previousLogoScale = LaunchAnimationSpec.DIP_MIN_SCALE
        var previousContentScale = LaunchAnimationSpec.CONTENT_INITIAL_SCALE

        for (t in (LaunchAnimationSpec.DIP_END_MS + 10L)..LaunchAnimationSpec.TOTAL_DURATION_MS step 10L) {
            val frame = evaluateLaunchAnimationFrame(t)
            assertTrue("Expected logoScale to increase at ${t}ms", frame.logoScale >= previousLogoScale)
            assertTrue("Expected contentScale to increase at ${t}ms", frame.contentScale >= previousContentScale)
            previousLogoScale = frame.logoScale
            previousContentScale = frame.contentScale
        }

        val startZoom = evaluateLaunchAnimationFrame(LaunchAnimationSpec.DIP_END_MS)
        val midZoomTime = (LaunchAnimationSpec.DIP_END_MS + LaunchAnimationSpec.TOTAL_DURATION_MS) / 2L
        val midZoom = evaluateLaunchAnimationFrame(midZoomTime)
        val endZoom = evaluateLaunchAnimationFrame(LaunchAnimationSpec.TOTAL_DURATION_MS)

        assertEquals(LaunchAnimationSpec.DIP_MIN_SCALE, startZoom.logoScale, 1e-4f)
        assertEquals(LaunchAnimationSpec.PORTAL_MAX_SCALE, endZoom.logoScale, 1e-4f)

        val firstHalfGrowth = midZoom.logoScale - startZoom.logoScale
        val secondHalfGrowth = endZoom.logoScale - midZoom.logoScale
        assertTrue(
            "Expected exponential acceleration (firstHalf=$firstHalfGrowth, secondHalf=$secondHalfGrowth)",
            secondHalfGrowth > firstHalfGrowth,
        )

        val portalOpen = evaluateLaunchAnimationFrame(340L)
        assertEquals(0.0f, portalOpen.obsidianFillAlpha, 1e-4f)

        val innerCleared = evaluateLaunchAnimationFrame(360L)
        assertEquals(0.0f, innerCleared.innerDetailsAlpha, 1e-4f)
        assertTrue("Border should remain visible after inner details clear", innerCleared.borderAlpha > 0.5f)
    }

    @Test
    fun interactionUnlocksBeforeBackdropClearsAndBoundsClampSafely() {
        assertTrue(evaluateLaunchAnimationFrame(LaunchAnimationSpec.INTERACTION_UNLOCK_MS - 1L).blocksTouch)
        assertFalse(evaluateLaunchAnimationFrame(LaunchAnimationSpec.INTERACTION_UNLOCK_MS).blocksTouch)

        val negativeClamped = evaluateLaunchAnimationFrame(-50L)
        assertEquals(evaluateLaunchAnimationFrame(0L), negativeClamped)
        assertFalse(negativeClamped.isFinished)

        val endFrame = evaluateLaunchAnimationFrame(LaunchAnimationSpec.TOTAL_DURATION_MS)
        assertEquals(0.0f, endFrame.backdropAlpha, 1e-4f)
        assertEquals(0.0f, endFrame.borderAlpha, 1e-4f)
        assertEquals(0.0f, endFrame.rimGlowAlpha, 1e-4f)
        assertEquals(1.0f, endFrame.contentScale, 1e-4f)
        assertFalse(endFrame.blocksTouch)
        assertTrue(endFrame.isFinished)

        val overClamped = evaluateLaunchAnimationFrame(LaunchAnimationSpec.TOTAL_DURATION_MS + 500L)
        assertEquals(endFrame, overClamped)
    }
}
