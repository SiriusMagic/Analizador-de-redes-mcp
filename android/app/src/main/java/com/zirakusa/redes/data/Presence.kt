package com.zirakusa.redes.data

import kotlin.math.abs
import kotlin.math.sqrt

/** What «Descubrir › Movimiento (beta)» says now. */
enum class Stir(val key: String) {
    /** The first seconds: learning how much the signal wobbles on its own. */
    CALIBRATING("calibrating"),
    /** The signal is as calm as when it was learned. */
    STILL("still"),
    /** A little more wobble than usual: maybe someone moved. */
    MAYBE("maybe"),
    /** Clearly more wobble than usual: something moved between the phone and the router. */
    MOTION("motion"),
    /** The phone itself moved: that changes the signal, so it learns again. */
    PHONE_MOVED("phone_moved"),
    /** Not on Wi‑Fi: there is no signal to watch. */
    NO_WIFI("no_wifi"),
}

/** One reading of the connected Wi‑Fi's signal. */
data class Rssi(val at: Long, val dbm: Int)

/** A stretch with movement: from [start] to [end] (still going while [end] is null), with its highest [peak] score. */
data class StirEvent(val start: Long, val end: Long?, val peak: Int)

/** What the sensor says at a moment: [score] 0–100, the usual wobble [noiseDb] and the wobble now [spreadDb]. */
data class StirReading(val stir: Stir, val score: Int, val noiseDb: Double, val spreadDb: Double, val baselineDbm: Double?)

/**
 * Motion sensor (beta) from the signal strength (RSSI) of the phone's own Wi‑Fi. A body that moves between the phone and
 * the router changes how the signal arrives, so the readings wobble more than when the room is still. It first learns the
 * usual wobble for [calibrateMs] with the phone lying still, then compares the last [windowMs] with it.
 *
 * It only says that the signal wobbled like it does when something moves: it does not see shapes, count people or tell
 * a person from an animal. Android gives the signal strength, not the channel state (CSI) that those systems need.
 */
class PresenceSensor(private val calibrateMs: Long = 10_000, private val windowMs: Long = 4_000, private val keepMs: Long = 60_000) {
    private val samples = ArrayDeque<Rssi>()
    private var learnFrom = -1L
    private var noise = 0.0
    private var baseline: Double? = null
    private var phoneMovedAt = -1L
    private val past = ArrayDeque<StirEvent>()
    private var open: StirEvent? = null
    var reading = StirReading(Stir.CALIBRATING, 0, 0.0, 0.0, null); private set

    /** The readings of the last minute, for the chart. */
    val history: List<Rssi> @Synchronized get() = samples.toList()
    /** Moments with movement, newest first (at most [MAX_EVENTS]). */
    val events: List<StirEvent> @Synchronized get() = listOfNotNull(open) + past

    /** Starts again from nothing (a new «Empezar»). */
    @Synchronized fun reset() { samples.clear(); past.clear(); open = null; learnFrom = -1; noise = 0.0; baseline = null; phoneMovedAt = -1
        reading = StirReading(Stir.CALIBRATING, 0, 0.0, 0.0, null) }

    /** The phone itself was moved: what was learned no longer holds, so it learns again. */
    @Synchronized fun phoneMoved(at: Long) { phoneMovedAt = at; learnFrom = -1; baseline = null; closeEvent(at)
        reading = StirReading(Stir.PHONE_MOVED, 0, noise, 0.0, null) }

    /** No Wi‑Fi now: nothing to compare. */
    @Synchronized fun noWifi(at: Long) { learnFrom = -1; baseline = null; closeEvent(at); reading = StirReading(Stir.NO_WIFI, 0, noise, 0.0, null) }

    /** One reading of the signal; returns what it says now. */
    @Synchronized fun feed(r: Rssi): StirReading {
        samples.addLast(r)
        while (samples.isNotEmpty() && r.at - samples.first().at > keepMs) samples.removeFirst()
        if (phoneMovedAt >= 0 && r.at - phoneMovedAt < SETTLE_MS) return reading
        if (learnFrom < 0) learnFrom = r.at
        val base = baseline
        if (base == null) {
            if (r.at - learnFrom < calibrateMs) { reading = StirReading(Stir.CALIBRATING, 0, 0.0, 0.0, null); return reading }
            val learned = samples.filter { it.at >= learnFrom }.map { it.dbm.toDouble() }
            noise = maxOf(spread(learned), MIN_NOISE_DB)
            baseline = learned.average()
        }
        val window = samples.filter { r.at - it.at in 0..windowMs }.map { it.dbm.toDouble() }
        val now = spread(window)
        val shift = abs(window.average() - baseline!!)
        // How many times the usual wobble: the spread now, or a lasting jump of the level (a body standing in the way).
        val ratio = maxOf(now / noise, shift / (SHIFT_FACTOR * noise))
        val stir = when { window.size < MIN_WINDOW -> Stir.STILL; ratio >= MOTION_RATIO -> Stir.MOTION; ratio >= MAYBE_RATIO -> Stir.MAYBE; else -> Stir.STILL }
        val score = if (window.size < MIN_WINDOW) 0 else (((ratio - 1) / (MOTION_RATIO - 1)) * 100).toInt().coerceIn(0, 100)
        // A calm room drifts slowly (temperature, the router's power): follow it only while nothing moves.
        if (stir == Stir.STILL) baseline = baseline!! * (1 - DRIFT) + r.dbm * DRIFT
        reading = StirReading(stir, score, noise, now, baseline)
        when {
            stir == Stir.MOTION -> open = open?.let { it.copy(peak = maxOf(it.peak, score)) } ?: StirEvent(r.at, null, score)
            stir == Stir.STILL -> closeEvent(r.at)
        }
        return reading
    }

    private fun closeEvent(at: Long) {
        val e = open ?: return
        open = null
        past.addFirst(e.copy(end = at))
        while (past.size > MAX_EVENTS) past.removeLast()
    }

    companion object {
        /** Android gives whole dB: below this the wobble is only rounding. */
        const val MIN_NOISE_DB = 0.7
        const val MAYBE_RATIO = 2.0
        const val MOTION_RATIO = 3.0
        const val SHIFT_FACTOR = 2.0
        const val MIN_WINDOW = 3
        const val DRIFT = 0.02
        /** After the phone moved, wait this long before learning again. */
        const val SETTLE_MS = 2_000L
        const val MAX_EVENTS = 20

        /** Standard deviation (0 for fewer than two values). */
        fun spread(v: List<Double>): Double {
            if (v.size < 2) return 0.0
            val m = v.average()
            return sqrt(v.sumOf { (it - m) * (it - m) } / (v.size - 1))
        }
    }
}

/** The chart of «Movimiento»: the last minute, on a tight dB axis so a wobble of a few dB shows. */
object StirChart {
    const val WINDOW_MS = 60_000L
    /** Whole dB around the readings, at least 10 dB tall, a line every 2 dB (5 dB when taller than 20). */
    fun range(values: List<Int>): ChartRange {
        if (values.isEmpty()) return ChartRange(-70.0, -60.0, 2.0)
        var lo = values.min() - 2.0; var hi = values.max() + 2.0
        while (hi - lo < 10) { lo -= 1; hi += 1 }
        val step = if (hi - lo > 20) 5.0 else 2.0
        lo = kotlin.math.floor(lo / step) * step; hi = kotlin.math.ceil(hi / step) * step
        return ChartRange(lo, hi, step)
    }
}

/**
 * Whether the phone itself is being moved, from the accelerometer: a still phone feels only gravity (about 9.8 m/s²).
 * Pure, so the threshold is tested; the app feeds it the sensor's x, y and z.
 */
class Stillness(private val limit: Float = 0.6f) {
    private var gravity = Float.NaN
    /** True when this reading is a movement of the phone. */
    fun moved(x: Float, y: Float, z: Float): Boolean {
        val g = sqrt(x * x + y * y + z * z)
        if (gravity.isNaN()) { gravity = g; return false }
        gravity = gravity * 0.9f + g * 0.1f
        return abs(g - gravity) > limit
    }
}
