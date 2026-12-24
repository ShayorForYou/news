package com.shayor.meridian

import com.shayor.meridian.ui.Reel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TickerTest {
    private val frame = 1 / 120f
    private fun reel() = Reel(100f).apply { width = 1000f }

    @Test
    fun `starts gently and settles at an even speed`() {
        val reel = reel()
        reel.step(frame)
        assertTrue(reel.at < 0.1f)
        repeat(240) { reel.step(frame) }
        repeat(100) {
            val before = reel.at
            reel.step(frame)
            assertEquals(100f * frame, reel.at - before, 0.002f)
        }
    }

    @Test
    fun `runs on past its end and back past its start`() {
        val reel = reel()
        reel.move(990f); reel.move(20f)
        assertEquals(10f, reel.at, 0.01f)
        reel.move(-30f)
        assertEquals(980f, reel.at, 0.01f)
    }

    @Test
    fun `rests under a finger without a jerk`() {
        val reel = reel()
        repeat(240) { reel.step(frame) }
        reel.held = true
        var last = 100f * frame
        repeat(240) {
            val before = reel.at
            reel.step(frame)
            val step = reel.at - before
            assertTrue(step <= last + 0.001f && abs(last - step) < 0.08f)
            last = step
        }
        assertEquals(0f, last, 0.001f)
    }

    @Test
    fun `stays put before it is measured`() {
        val reel = Reel(100f)
        repeat(100) { reel.step(frame) }
        assertEquals(0f, reel.at, 0f)
    }
}
