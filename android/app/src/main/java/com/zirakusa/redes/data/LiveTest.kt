package com.zirakusa.redes.data

/**
 * The test while it runs, as the sheet shows it: the pings so far (then latency and jitter), the download's and the
 * upload's speed at each tick (the live chart) and, once the upload starts, the download's result. Pure and immutable:
 * [next] takes one progress event ([SpeedTest]'s phase, value and fraction) and gives the new picture.
 */
data class LiveTest(
    val phase: Phase? = null,
    val pings: List<Double> = emptyList(),
    val ping: Double? = null,
    val jitter: Double? = null,
    val downSamples: List<Double> = emptyList(),
    val upSamples: List<Double> = emptyList(),
    val down: Double? = null,
    val up: Double? = null,
) {
    /** The speed being measured now (Mbps), 0 before the first tick. */
    val now: Double get() = when (phase) {
        Phase.DOWNLOAD -> downSamples.lastOrNull() ?: 0.0
        Phase.UPLOAD -> upSamples.lastOrNull() ?: 0.0
        else -> 0.0
    }

    /** The chart of the phase running: its ticks so far. */
    val samples: List<Double> get() = if (phase == Phase.UPLOAD) upSamples else downSamples

    fun next(p: Phase, value: Double, f: Float): LiveTest = when (p) {
        // Each ping as it comes (f < 1); at f = 1 the median. The first ping also opens the connection: left out, as in the result.
        Phase.PING -> if (f < 1f) {
            if (f == 0f && value == 0.0) copy(phase = p) else copy(phase = p, pings = (pings + value).takeLast(MAX_PINGS))
        } else copy(phase = p, ping = round(value), jitter = round(SpeedMath.jitter(pings.drop(1))))
        Phase.DOWNLOAD -> copy(phase = p, downSamples = (downSamples + value).takeLast(MAX_SAMPLES))
        Phase.UPLOAD -> copy(phase = p, down = down ?: downSamples.lastOrNull(), upSamples = (upSamples + value).takeLast(MAX_SAMPLES))
        Phase.DONE -> copy(phase = null, down = down ?: value, up = upSamples.lastOrNull())
    }

    companion object {
        const val MAX_SAMPLES = 120
        const val MAX_PINGS = 20
        private fun round(v: Double) = Math.round(v * 10) / 10.0
    }
}
