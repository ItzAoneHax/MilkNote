package com.milknote.ink

import com.milknote.ink.input.StylusLift
import com.milknote.ink.model.InkPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StylusLiftTest {
    private fun point(x: Float, time: Long, pressure: Float = 0.5f) = InkPoint(x, 0f, pressure, 0f, 0f, time)

    @Test fun batchedContactSamplesGuideTheReleaseLikeSeparateMoves() {
        val down = point(0f, 0)
        val history = listOf(point(15f, 8), point(24f, 12, 0.3f))
        val release = point(30f, 16, 0f)
        val batched = StylusLift.keepRelease(listOf(down), history, release)
        assertEquals(StylusLift.keepRelease(listOf(down) + history, emptyList(), release), batched)
        assertTrue(batched)
    }

    @Test fun tapDriftAndReleaseAfterAStopKeepTheLastContact() {
        assertFalse(StylusLift.keepRelease(listOf(point(2f, 0)), emptyList(), point(3f, 5, 0f)))
        val stopped = listOf(point(0f, 0), point(20f, 8), point(20f, 50))
        assertFalse(StylusLift.keepRelease(stopped, emptyList(), point(20f, 55, 0f)))
    }

    @Test fun almostUnloadedSidewaysReleaseCannotAddAHook() {
        val confirmed = listOf(point(0f, 0), point(20f, 8))
        val sideways = point(23f, 12, 0.04f).copy(y = 12f)
        assertFalse(StylusLift.keepRelease(confirmed, emptyList(), sideways))
        assertTrue(StylusLift.keepRelease(confirmed, emptyList(), sideways.copy(pressure = 0.3f)))
    }
}
