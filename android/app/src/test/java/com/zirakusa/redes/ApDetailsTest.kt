package com.zirakusa.redes

import com.zirakusa.redes.data.AccessPoint
import com.zirakusa.redes.data.ApInfo
import com.zirakusa.redes.data.ApNames
import com.zirakusa.redes.data.Band
import com.zirakusa.redes.data.ChannelGrade
import com.zirakusa.redes.data.ChannelHealthList
import com.zirakusa.redes.data.Distance
import com.zirakusa.redes.data.Ie
import com.zirakusa.redes.data.MapValues
import com.zirakusa.redes.data.PhyRate
import com.zirakusa.redes.data.Security
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** «Escanear»: what a beacon says, the top PHY speed, the distance, the health of each channel and the names you give. */
@RunWith(RobolectricTestRunner::class)
class ApDetailsTest {
    private fun bytes(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }

    @Test fun beaconSaysGenerationStreamsClientsLoadAndPower() {
        // HT: 3 bytes before the MCS set, then three streams.
        val ht = Ie(ApInfo.HT_CAPS, bytes = bytes(0, 0, 0, 0xFF, 0xFF, 0xFF, 0, 0, 0, 0, 0, 0, 0))
        val load = Ie(ApInfo.BSS_LOAD, bytes = bytes(4, 0, 23, 0, 0))         // 4 clients, 23/255 ≈ 9 %
        val tpc = Ie(ApInfo.TPC_REPORT, bytes = bytes(20, 0))
        val n = ApInfo.parse(listOf(ht, load, tpc))
        assertEquals(ApInfo(4, 3, 4, 9, 20), n)
        assertEquals("Wi‑Fi 4 (802.11n)", n.generation); assertEquals("3x3 MIMO", n.mimo)
        // VHT map: two streams (0b...1111_1010 → streams 1 and 2 supported, the rest 3).
        val vht = Ie(ApInfo.VHT_CAPS, bytes = bytes(0, 0, 0, 0, 0xFA, 0xFF, 0, 0, 0, 0, 0, 0))
        assertEquals(2, ApInfo.parse(listOf(ht, vht)).streams); assertEquals(5, ApInfo.parse(listOf(ht, vht)).standard)
        // HE (extension 35): its map comes after 6 + 11 bytes.
        val he = Ie(ApInfo.EXTENSION, ApInfo.HE_CAPS, ByteArray(19).also { it[17] = 0xFE.toByte(); it[18] = 0xFF.toByte() })
        assertEquals(ApInfo(6, 1), ApInfo.parse(listOf(ht, vht, he)))
        assertEquals(7, ApInfo.parse(emptyList(), androidStandard = 8).standard)
        // Nothing, or broken, says nothing.
        assertEquals(ApInfo(), ApInfo.parse(listOf(Ie(ApInfo.BSS_LOAD, bytes = bytes(1)), Ie(ApInfo.TPC_REPORT, bytes = bytes(120)))))
        assertNull(ApInfo().generation); assertNull(ApInfo().mimo)
    }

    @Test fun topPhySpeedByGenerationWidthAndStreams() {
        assertEquals(217, PhyRate.max(4, 20, 3))     // Wi‑Fi 4, 20 MHz, 3x3
        assertEquals(867, PhyRate.max(5, 80, 2))
        assertEquals(1201, PhyRate.max(6, 80, 2))
        assertEquals(150, PhyRate.max(4, 80, 1))      // Wi‑Fi 4 tops at 40 MHz
        assertEquals(143, PhyRate.max(6, 20, null))   // one stream when it does not say
        assertNull(PhyRate.max(0, 20, 2))
    }

    @Test fun distanceIsRoughAndLabelled() {
        assertEquals(3.1, Distance.metres(-50, 2412), 0.1)
        assertTrue(Distance.metres(-70, 2412) > Distance.metres(-50, 2412))
        assertTrue(Distance.metres(-50, 5180) < Distance.metres(-50, 2412))
        assertEquals(1.0, Distance.metres(-10, 2412), 0.0)
        assertEquals("≈ 3,1 m", Distance.label(3.1)); assertEquals("≈ 35 m", Distance.label(35.2)); assertEquals("> 100 m", Distance.label(400.0))
    }

    @Test fun everyChannelGradedYoursAndTheAdvisedMarked() {
        val own = AccessPoint("Casa", "aa", 2437, -50, Security.WPA2)
        val aps = listOf(own, AccessPoint("V1", "b1", 2437, -45, Security.WPA2), AccessPoint("V2", "b2", 2437, -48, Security.WPA2),
            AccessPoint("V3", "b3", 2442, -60, Security.WPA2), AccessPoint("V5", "b5", 5180, -70, Security.WPA3))
        val list = ChannelHealthList.of(aps, Band.B24, own)
        assertEquals((1..13).toList(), list.map { it.channel })
        val six = list.first { it.channel == 6 }
        assertTrue(six.yours); assertEquals(3, six.networks); assertEquals(ChannelGrade.POOR, six.grade)
        assertEquals(listOf(1), list.filter { it.advised }.map { it.channel })
        assertEquals(ChannelGrade.EXCELLENT, list.first { it.channel == 13 }.grade)
        val five = ChannelHealthList.of(aps, Band.B5, own)
        assertTrue(five.none { it.yours }); assertEquals(1, five.first { it.channel == 36 }.networks); assertEquals(1, five.count { it.advised })
        assertEquals(ChannelGrade.GOOD, ChannelGrade.of(20)); assertEquals(ChannelGrade.FAIR, ChannelGrade.of(59))
    }

    @Test fun namesYouGiveStayOnThePhone() {
        val kv = MapValues(); val names = ApNames(kv)
        names.set("AA:BB", "  Router   del vecino ")
        assertEquals("Router del vecino", ApNames(kv).of("aa:bb"))
        names.set("aa:bb", ""); assertNull(names.of("AA:BB"))
        names.set("", "x"); assertNull(names.of(""))
        repeat(ApNames.MAX + 5) { names.set("m$it", "n$it") }
        assertNull(names.of("m0")); assertEquals("n104", names.of("m104"))
        assertEquals(ApNames.NAME_MAX, ApNames(kv).also { it.set("long", "x".repeat(99)) }.of("long")!!.length)
        assertFalse(kv.get(ApNames.KEY).isNullOrBlank())
    }
}
