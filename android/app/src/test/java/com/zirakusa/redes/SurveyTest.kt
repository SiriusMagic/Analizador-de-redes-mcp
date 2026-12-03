package com.zirakusa.redes

import com.zirakusa.redes.data.Heat
import com.zirakusa.redes.data.Light
import com.zirakusa.redes.data.StepDetector
import com.zirakusa.redes.data.Survey
import com.zirakusa.redes.data.SurveyPoint
import com.zirakusa.redes.data.SurveyStore
import com.zirakusa.redes.data.Walk
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.math.PI

/** Explorations: steps, the walk, the heat map's colours and grid, the dark-camera warning and keeping them. */
@RunWith(RobolectricTestRunner::class)
class SurveyTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun stepsArePeaksAfterARestAndNeverTooFast() {
        val d = StepDetector()
        assertFalse(d.feed(9.8f, 0))                 // standing still
        assertTrue(d.feed(12f, 100))                 // a peak
        assertFalse(d.feed(12.5f, 150))              // same peak, still high
        assertFalse(d.feed(9f, 200)); assertFalse(d.feed(12f, 250))   // too soon after the last step
        assertFalse(d.feed(9f, 500)); assertTrue(d.feed(12f, 600))    // the next one
        assertTrue(StepDetector().feed(0f, 0f, 12f, 0))               // from the three axes
    }

    @Test fun eachStepGoesTheWayThePhoneFaces() {
        val w = Walk(1f)
        w.start(-50)
        w.step(0f, -55)                              // north
        w.step((PI / 2).toFloat(), -60)              // east
        assertEquals(listOf(-50, -55, -60), w.points.map { it.dbm })
        assertEquals(0f, w.points[1].x, 0.01f); assertEquals(1f, w.points[1].y, 0.01f)
        assertEquals(1f, w.points[2].x, 0.01f); assertEquals(1f, w.points[2].y, 0.01f)
        assertEquals(2, w.steps)
        // Without signal the step still moves, but nothing is noted.
        assertNull(w.step(0f, null)); assertNull(w.step(0f, 5))
        assertEquals(3, w.points.size); assertEquals(2f, w.step(PI.toFloat(), -70)!!.y, 0.01f)
        w.start(null); assertTrue(w.points.isEmpty()); assertEquals(0, w.steps)
    }

    @Test fun colorsGoFromGreenToRedAndBlend() {
        assertEquals(0xFF1B8A3AL, Heat.color(-20))
        assertEquals(0xFF4CAF50L, Heat.color(-50))
        assertEquals(0xFFFFEB3BL, Heat.color(-67))
        assertEquals(0xFF7F0000L, Heat.color(-120))
        val mid = Heat.color(-40)                    // between −30 and −50
        assertEquals(0xFFL, mid shr 24)
        assertTrue(mid != Heat.color(-30) && mid != Heat.color(-50))
        assertEquals(Heat.legend.sortedDescending(), Heat.legend)
    }

    @Test fun theWalkFitsASquareAndAGridOfMetres() {
        val pts = listOf(SurveyPoint(0f, 0f, -40), SurveyPoint(0.4f, 0.4f, -60), SurveyPoint(6f, 2f, -80))
        val box = Heat.box(pts)
        assertEquals(8f, box.side, 0.01f)            // 6 m wide + 1 m each side
        assertEquals(0.5f, box.fx(3f), 0.01f); assertEquals(0.5f, box.fy(1f), 0.01f)
        assertTrue(box.fy(2f) < box.fy(0f))          // north up
        assertEquals(4f, Heat.box(emptyList()).side, 0.01f)
        assertEquals(4f, Heat.box(listOf(SurveyPoint(1f, 1f, -50))).side, 0.01f)
        val grid = Heat.grid(pts).associateBy { it.col to it.row }
        assertEquals(2, grid.size)
        assertEquals(-50, grid[0 to 0]!!.dbm)        // two readings averaged
        assertEquals(-80, grid[6 to 2]!!.dbm)
        assertEquals(33, Heat.weakPercent(pts)); assertEquals(0, Heat.weakPercent(emptyList()))
    }

    @Test fun darkCameraWarns() {
        assertEquals(-1, Light.average(ByteArray(0)))
        assertEquals(255, Light.average(ByteArray(64) { -1 }))
        assertEquals(10, Light.average(ByteArray(64) { 10 }))
        assertTrue(Light.isLow(10)); assertFalse(Light.isLow(Light.LOW)); assertFalse(Light.isLow(-1))
    }

    @Test fun surveysKeepTheirReadingsInJson() {
        val s = Survey(7, "Casa", "MiRed", 1_000, listOf(SurveyPoint(0f, 0f, -45), SurveyPoint(0.7f, 0f, -61), SurveyPoint(0.7f, 0.7f, -72)))
        val back = Survey.from(JSONObject(s.json().toString()))
        assertEquals(s, back)
        assertEquals(1.4f, s.distance, 0.01f)
        assertEquals(-59, s.average); assertEquals(-45, s.best); assertEquals(-72, s.worst)
        assertNull(Survey(1, "", "", 0, emptyList()).average)
        // A broken file gives what it can.
        assertEquals(1, Survey.from(JSONObject("""{"id":1,"p":[[1,2,-50],[3],"x"]}""")).points.size)
    }

    @Test fun storeKeepsTheNewestFirstAndAtMostTwenty() {
        for (dir in listOf(null, tmp.newFolder("surveys"))) {
            val store = SurveyStore(dir)
            repeat(SurveyStore.MAX + 2) { i -> store.save(Survey(i.toLong(), "E$i", "Red", i * 1_000L, listOf(SurveyPoint(0f, 0f, -50)))) }
            val list = store.list()
            assertEquals(SurveyStore.MAX, list.size)
            assertEquals("E21", list.first().name); assertEquals("E2", list.last().name)
            store.remove(21)
            assertEquals("E20", store.list().first().name)
            store.save(list.last().copy(name = "Otra"))           // the same id is replaced
            assertEquals(1, store.list().count { it.id == 2L }); assertEquals("Otra", store.list().last().name)
        }
        assertTrue(tmp.root.walkTopDown().none { it.name.endsWith(".part") })
    }
}
