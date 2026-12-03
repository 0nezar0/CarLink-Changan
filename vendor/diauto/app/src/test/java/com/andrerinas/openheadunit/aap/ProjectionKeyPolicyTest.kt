package com.andrerinas.openheadunit.aap

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectionKeyPolicyTest {

    @Test
    fun `Back sends one down and one up through the shared projection path`() {
        assertEquals(
            listOf(KeyEvent.KEYCODE_BACK to true, KeyEvent.KEYCODE_BACK to false),
            ProjectionKeyPolicy.backKeyEvents(),
        )
    }

    @Test
    fun `unmapped back key keeps system back behavior`() {
        assertFalse(
            ProjectionKeyPolicy.shouldRouteBackKeyToProjection(
                actionToPhysicalKeyCode = emptyMap(),
                keyCode = KeyEvent.KEYCODE_BACK
            )
        )
    }

    @Test
    fun `mapped physical back key routes to projection`() {
        assertTrue(
            ProjectionKeyPolicy.shouldRouteBackKeyToProjection(
                actionToPhysicalKeyCode = mapOf(KeyEvent.KEYCODE_BACK to KeyEvent.KEYCODE_BACK),
                keyCode = KeyEvent.KEYCODE_BACK
            )
        )
    }

    @Test
    fun `physical back can be mapped to another Android Auto action`() {
        assertTrue(
            ProjectionKeyPolicy.shouldRouteBackKeyToProjection(
                actionToPhysicalKeyCode = mapOf(KeyEvent.KEYCODE_MEDIA_PREVIOUS to KeyEvent.KEYCODE_BACK),
                keyCode = KeyEvent.KEYCODE_BACK
            )
        )
    }

    @Test
    fun `non-back keys do not use the back override`() {
        assertFalse(
            ProjectionKeyPolicy.shouldRouteBackKeyToProjection(
                actionToPhysicalKeyCode = mapOf(KeyEvent.KEYCODE_BACK to KeyEvent.KEYCODE_BACK),
                keyCode = KeyEvent.KEYCODE_DPAD_CENTER
            )
        )
    }

    @Test
    fun `system back requires active transport and the existing learned mapping`() {
        assertFalse(ProjectionKeyPolicy.shouldRouteBackActionToProjection(true, emptyMap()))
        assertFalse(ProjectionKeyPolicy.shouldRouteBackActionToProjection(false,
            mapOf(KeyEvent.KEYCODE_BACK to KeyEvent.KEYCODE_BACK)))
        assertTrue(ProjectionKeyPolicy.shouldRouteBackActionToProjection(true,
            mapOf(KeyEvent.KEYCODE_BACK to KeyEvent.KEYCODE_BACK)))
    }

    @Test
    fun `back action outside Android Auto retains system behavior`() {
        assertFalse(ProjectionKeyPolicy.shouldRouteBackActionToProjection(false, emptyMap()))
        assertFalse(ProjectionKeyPolicy.shouldRouteBackActionToProjection(
            false, mapOf(KeyEvent.KEYCODE_BACK to KeyEvent.KEYCODE_BACK)
        ))
    }
}
