package com.iduanju.jiebudiao.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignTokensTest {
    @Test
    fun spacingAndRadiiExposeApprovedDpScale() {
        assertEquals(4f, DesignTokens.Spacing.xs.value)
        assertEquals(8f, DesignTokens.Spacing.sm.value)
        assertEquals(12f, DesignTokens.Spacing.md.value)
        assertEquals(16f, DesignTokens.Spacing.lg.value)
        assertEquals(24f, DesignTokens.Spacing.xl.value)
        assertEquals(32f, DesignTokens.Spacing.xxl.value)
        assertEquals(48f, DesignTokens.Spacing.xxxl.value)
        assertEquals(64f, DesignTokens.Spacing.huge.value)

        assertEquals(8f, DesignTokens.Radii.sm.value)
        assertEquals(14f, DesignTokens.Radii.md.value)
        assertEquals(22f, DesignTokens.Radii.lg.value)
        assertEquals(999f, DesignTokens.Radii.pill.value)
    }

    @Test
    fun motionTokensHaveStableNamesAndSemanticDurations() {
        val motions = listOf(
            DesignTokens.Motion.pressMotion,
            DesignTokens.Motion.selectionMotion,
            DesignTokens.Motion.panelMotion,
            DesignTokens.Motion.heroExpandMotion,
            DesignTokens.Motion.stateMotion,
            DesignTokens.Motion.reducedMotion,
        )

        assertEquals(
            listOf("pressMotion", "selectionMotion", "panelMotion", "heroExpandMotion", "stateMotion", "reducedMotion"),
            motions.map { it.name },
        )
        assertTrue(motions.all { it.durationMillis > 0 })
        assertTrue(DesignTokens.Motion.reducedMotion.durationMillis <= 150)
        assertTrue(DesignTokens.Motion.pressMotion.durationMillis in 140..180)
        assertTrue(DesignTokens.Motion.selectionMotion.durationMillis in 280..360)
        assertTrue(DesignTokens.Motion.panelMotion.durationMillis in 380..450)
        assertTrue(DesignTokens.Motion.heroExpandMotion.durationMillis in 480..560)
        assertTrue(DesignTokens.Motion.stateMotion.durationMillis in 150..360)
        assertTrue(DesignTokens.Motion.heroExpandMotion.durationRange.contains(520))
    }

    @Test
    fun gridColumnsStepAtSharedBreakpoints() {
        assertEquals(960, DesignTokens.Breakpoints.MEDIUM)
        assertEquals(1280, DesignTokens.Breakpoints.EXPANDED)
        assertEquals(4, DesignTokens.Breakpoints.gridColumns(800f))
        assertEquals(5, DesignTokens.Breakpoints.gridColumns(960f))
        assertEquals(6, DesignTokens.Breakpoints.gridColumns(1280f))
        assertEquals(4, DesignTokens.Breakpoints.gridColumns(1000f, min = 3))
    }

    @Test
    fun mediaPresentationAndPlaybackTypesExposeApprovedStates() {
        assertEquals(
            listOf("compact", "focused", "immersive"),
            MediaPresentationMode.entries.map { it.name },
        )
        assertEquals(
            listOf("playing", "paused", "loading", "error", "noSource"),
            MediaPlaybackStatus.entries.map { it.name },
        )

        val mediaState = MediaState(
            presentationMode = MediaPresentationMode.focused,
            playbackStatus = MediaPlaybackStatus.playing,
        )
        assertEquals(MediaPresentationMode.focused, mediaState.presentationMode)
        assertEquals(MediaPlaybackStatus.playing, mediaState.playbackStatus)
    }
}
