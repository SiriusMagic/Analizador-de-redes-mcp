package com.zirakusa.redes

import com.zirakusa.redes.data.PresenceSensor
import com.zirakusa.redes.data.Rssi
import com.zirakusa.redes.data.Stillness
import com.zirakusa.redes.data.Stir
import com.zirakusa.redes.data.StirChart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** «Descubrir › Movimiento (beta)»: learning the calm, telling motion from it, the phone moving, losing Wi‑Fi. */
class PresenceTest {
    private var t = 0L
    private fun PresenceSensor.feedAll(vararg dbm: Int) = dbm.map { feed(Rssi(t, it)).also { t += 500 } }.last()
    private fun PresenceSensor.calm(seconds: Int) = feedAll(*IntArray(seconds * 2) { -55 - it % 2 })

    @Test fun learnsTheCalmFirst() {
        val s = PresenceSensor()
        assertEquals(Stir.CALIBRATING, s.feedAll(-55, -56, -55).stir)
        val r = s.calm(12)
        assertEquals(Stir.STILL, r.stir)
        assertEquals(PresenceSensor.MIN_NOISE_DB, r.noiseDb, 0.01)                // 1 dB of rounding is the floor
        assertTrue(s.events.isEmpty())
    }

    @Test fun someoneWalkingByIsMotionAndAMoment() {
        val s = PresenceSensor()
        s.calm(12)
        val r = s.feedAll(-55, -63, -50, -66, -52, -64, -49, -61)
        assertEquals(Stir.MOTION, r.stir); assertEquals(100, r.score)
        assertNull(s.events.single().end)                                          // still going
        s.calm(8)                                                                  // the room is still again
        assertEquals(Stir.STILL, s.reading.stir)
        val e = s.events.single()
        assertTrue(e.end!! > e.start); assertEquals(100, e.peak)
    }

    @Test fun aSmallWobbleIsOnlyMaybe() {
        val s = PresenceSensor()
        s.calm(12)
        assertEquals(Stir.MAYBE, s.feedAll(-54, -57, -54, -57, -54, -57, -54, -57).stir)
        assertTrue(s.events.isEmpty())
    }

    @Test fun aBodyInTheWayShiftsTheLevel() {
        val s = PresenceSensor()
        s.calm(12)
        assertEquals(Stir.MOTION, s.feedAll(*IntArray(8) { -62 }).stir)            // 7 dB lower and steady
    }

    @Test fun movingThePhoneLearnsAgain() {
        val s = PresenceSensor()
        s.calm(12)
        s.phoneMoved(t)
        assertEquals(Stir.PHONE_MOVED, s.reading.stir)
        s.feedAll(-70, -71, -70)                                                   // settling: still says the phone moved
        assertEquals(Stir.PHONE_MOVED, s.reading.stir)
        assertEquals(Stir.CALIBRATING, s.feedAll(-70, -71).stir)
        assertEquals(Stir.STILL, s.feedAll(*IntArray(24) { -70 - it % 2 }).stir)   // a new calm, at the new place
    }

    @Test fun losingWifiAndStartingAgain() {
        val s = PresenceSensor()
        s.calm(12); s.feedAll(-55, -63, -50, -66, -52, -64)
        s.noWifi(t)
        assertEquals(Stir.NO_WIFI, s.reading.stir); assertTrue(s.events.single().end != null)
        s.reset()
        assertTrue(s.events.isEmpty()); assertTrue(s.history.isEmpty()); assertEquals(Stir.CALIBRATING, s.reading.stir)
    }

    @Test fun keepsOnlyTheLastMinute() {
        val s = PresenceSensor()
        s.calm(90)
        assertTrue(s.history.first().at >= t - 500 - 60_000)
    }

    @Test fun stillnessFeelsThePhoneMoving() {
        val still = Stillness()
        assertFalse(still.moved(0f, 0f, 9.81f)); assertFalse(still.moved(0.02f, 0.01f, 9.80f))
        assertTrue(still.moved(2f, 1f, 11.5f))
    }

    @Test fun chartIsTight() {
        val r = StirChart.range(listOf(-55, -56, -54))
        assertTrue(r.lo <= -56 && r.hi >= -54); assertTrue(r.hi - r.lo in 10.0..14.0); assertEquals(2.0, r.step, 0.0)
        assertEquals(5.0, StirChart.range(listOf(-40, -70)).step, 0.0)
    }
}
