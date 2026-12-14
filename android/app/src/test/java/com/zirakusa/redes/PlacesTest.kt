package com.zirakusa.redes

import com.zirakusa.redes.data.CellLog
import com.zirakusa.redes.data.CellTech
import com.zirakusa.redes.data.MapValues
import com.zirakusa.redes.data.Places
import com.zirakusa.redes.data.SignalLevel
import com.zirakusa.redes.data.Sim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** «Plano de planta» (the places measured), each SIM's quality and its signal over time. */
@RunWith(RobolectricTestRunner::class)
class PlacesTest {
    @Test fun placesStrongestFirstAndMeasuredAgain() {
        val kv = MapValues(); val places = Places(kv)
        assertEquals("Sala", places.add("  Sala ", Nets.home.copy(dbm = -48), 1)!!.name)
        places.add("Cocina", Nets.home.copy(dbm = -71), 2); places.add("Patio", Nets.home.copy(dbm = -86), 3)
        assertEquals(listOf("Sala", "Cocina", "Patio"), places.list().map { it.name })
        assertEquals("Casa", places.list()[0].ssid); assertEquals("2,4 GHz", places.list()[0].band)
        // Measuring a place again replaces it (any case); it survives a restart.
        places.add("cocina", Nets.home.copy(dbm = -45), 4)
        assertEquals(listOf("cocina", "Sala", "Patio"), Places(kv).list().map { it.name })
        assertEquals(SignalLevel.POOR, places.list().last().level)
        places.remove("PATIO"); assertEquals(2, places.list().size)
        // No name or no Wi‑Fi: nothing is kept.
        assertNull(places.add("   ", Nets.home, 5)); assertNull(places.add("Baño", null, 5)); assertEquals(2, places.list().size)
        assertEquals(Places.NAME_MAX, Places.clean("x".repeat(80))!!.length); assertEquals("Sala grande", Places.clean("Sala\n  grande"))
        // «Escribe un nombre…» under the box only once something was typed and no name is left.
        assertFalse(Places.blankName("")); assertTrue(Places.blankName("   ")); assertFalse(Places.blankName(" Sala "))
    }

    @Test fun atMostThirtyPlaces() {
        val places = Places(MapValues())
        repeat(Places.MAX + 5) { places.add("Lugar $it", Nets.home.copy(dbm = -40 - it), it.toLong()) }
        assertEquals(Places.MAX, places.list().size)
        assertTrue(places.list().none { it.name == "Lugar 0" })          // the oldest went
    }

    @Test fun simQualityMatchesTheWarning() {
        fun level(dbm: Int?, tech: CellTech = CellTech.G4) = Sim(1, "Claro", tech, dbm).level
        assertEquals(SignalLevel.EXCELLENT, level(-80)); assertEquals(SignalLevel.GOOD, level(-93))
        assertEquals(SignalLevel.FAIR, level(-97)); assertTrue(Sim(1, "Claro", CellTech.G4, -97).weak)   // «Regular» exactly when Velocidad warns
        assertEquals(SignalLevel.WEAK, level(-110)); assertEquals(SignalLevel.POOR, level(-120)); assertNull(level(null))
        assertEquals(SignalLevel.GOOD, level(-97, CellTech.G5))
    }

    @Test fun cellLogKeepsEachSim() {
        val log = CellLog(capacity = 4)
        log.add(1_000, listOf(Sim(1, "Claro", CellTech.G4, -97), Sim(2, "Movistar", CellTech.G4_PLUS, -93), Sim(3, "?", CellTech.UNKNOWN, null)))
        log.add(3_000, listOf(Sim(1, "Claro", CellTech.G4, 0)))                     // nonsense readings are left out
        assertEquals(listOf(1, 2), log.recent(3_000, 5_000).map { it.slot })
        assertEquals(emptyList<Int>(), log.recent(10_000, 5_000).map { it.slot })
    }
}
