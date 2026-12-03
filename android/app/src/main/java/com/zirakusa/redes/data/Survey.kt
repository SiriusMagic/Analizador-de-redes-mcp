package com.zirakusa.redes.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** One reading of an exploration: where (metres from the start, x east and y north) and the Wi‑Fi's signal there. */
data class SurveyPoint(val x: Float, val y: Float, val dbm: Int)

/** An exploration («Plano de planta»): a walk through the house with the Wi‑Fi's signal at each step. */
data class Survey(val id: Long, val name: String, val ssid: String, val at: Long, val points: List<SurveyPoint>) {
    /** Metres walked. */
    val distance get() = points.zipWithNext { a, b -> hypot(b.x - a.x, b.y - a.y) }.sum()
    val average get() = if (points.isEmpty()) null else points.map { it.dbm }.average().roundToInt()
    val best get() = points.maxOfOrNull { it.dbm }
    val worst get() = points.minOfOrNull { it.dbm }

    /** Points as [x·10, y·10, dBm] to keep the file small. */
    fun json(): JSONObject = JSONObject().put("id", id).put("name", name).put("ssid", ssid).put("at", at)
        .put("p", JSONArray(points.map { JSONArray().put((it.x * 10).roundToInt()).put((it.y * 10).roundToInt()).put(it.dbm) }))

    companion object {
        fun from(o: JSONObject): Survey {
            val a = o.optJSONArray("p") ?: JSONArray()
            val points = (0 until a.length()).mapNotNull { i -> a.optJSONArray(i)?.takeIf { it.length() == 3 }?.let {
                SurveyPoint(it.optInt(0) / 10f, it.optInt(1) / 10f, it.optInt(2)) } }
            return Survey(o.optLong("id"), o.optString("name"), o.optString("ssid"), o.optLong("at"), points.take(Walk.MAX_POINTS))
        }
    }
}

/**
 * Steps from the accelerometer, without any permission: a step is a peak of the acceleration's size above [HIGH] m/s²
 * after it fell under [LOW], at most one every [GAP_MS] (nobody walks faster). Pure.
 */
class StepDetector {
    private var armed = true
    private var last = Long.MIN_VALUE / 2

    /** [x], [y], [z] in m/s² at [at] ms; true when this reading is a step. */
    fun feed(x: Float, y: Float, z: Float, at: Long): Boolean = feed(sqrt(x * x + y * y + z * z), at)

    fun feed(magnitude: Float, at: Long): Boolean {
        if (magnitude < LOW) { armed = true; return false }
        if (magnitude > HIGH && armed && at - last >= GAP_MS) { armed = false; last = at; return true }
        return false
    }

    companion object { const val HIGH = 11.2f; const val LOW = 9.6f; const val GAP_MS = 280L }
}

/**
 * The walk of an exploration, without GPS or ARCore: each step moves [stepM] metres the way the phone faces
 * (pedestrian dead reckoning), and the Wi‑Fi's signal of that moment is noted there. Pure.
 */
class Walk(private val stepM: Float = STEP_M) {
    private val list = ArrayList<SurveyPoint>()
    private var x = 0f
    private var y = 0f
    val points: List<SurveyPoint> get() = list.toList()
    val steps get() = (list.size - 1).coerceAtLeast(0)

    /** Where it starts, with the signal there. */
    fun start(dbm: Int?) { list.clear(); x = 0f; y = 0f; dbm?.let { list += SurveyPoint(0f, 0f, it) } }

    /** One step towards [heading] (radians from north, clockwise); null when there is no signal to note or it is full. */
    fun step(heading: Float, dbm: Int?): SurveyPoint? {
        x += stepM * sin(heading); y += stepM * cos(heading)
        if (dbm == null || dbm !in -127..0 || list.size >= MAX_POINTS) return null
        return SurveyPoint(x, y, dbm).also { list += it }
    }

    companion object { const val STEP_M = 0.7f; const val MAX_POINTS = 3000 }
}

/** The colours of the heat map and how the walk fits a picture. Pure. */
object Heat {
    /** dBm → colour (ARGB): dark green at −30, green, yellow at −67 (where it stops being good), orange, red, dark red. */
    val stops = listOf(-30 to 0xFF1B8A3AL, -50 to 0xFF4CAF50L, -60 to 0xFF9CCC65L, -67 to 0xFFFFEB3BL, -75 to 0xFFFF9800L, -85 to 0xFFE53935L, -95 to 0xFF7F0000L)
    /** The legend under the camera: these values, strongest first. */
    val legend = listOf(-30, -50, -60, -70, -80, -90)

    fun color(dbm: Int): Long {
        if (dbm >= stops.first().first) return stops.first().second
        if (dbm <= stops.last().first) return stops.last().second
        val (hi, lo) = stops.zipWithNext().first { (a, b) -> dbm <= a.first && dbm >= b.first }
        val f = (hi.first - dbm).toFloat() / (hi.first - lo.first)
        fun ch(c: Long, shift: Int) = (c shr shift) and 0xFF
        fun mix(shift: Int) = (ch(hi.second, shift) + (ch(lo.second, shift) - ch(hi.second, shift)) * f).roundToInt().toLong()
        return (0xFFL shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }

    /** The square the walk fits in, with [pad] metres around and at least [min] metres a side. */
    data class Box(val x0: Float, val y0: Float, val side: Float) {
        /** 0–1 across ([fx]) and down ([fy], north up) for a point. */
        fun fx(x: Float) = (x - x0) / side
        fun fy(y: Float) = 1f - (y - y0) / side
    }

    fun box(points: List<SurveyPoint>, pad: Float = 1f, min: Float = 4f): Box {
        if (points.isEmpty()) return Box(-min / 2, -min / 2, min)
        val minX = points.minOf { it.x }; val maxX = points.maxOf { it.x }; val minY = points.minOf { it.y }; val maxY = points.maxOf { it.y }
        val side = max(max(maxX - minX, maxY - minY) + 2 * pad, min)
        return Box((minX + maxX) / 2 - side / 2, (minY + maxY) / 2 - side / 2, side)
    }

    /** One cell of the grid: its corner (in cells) and the average signal of the readings in it. */
    data class Cell(val col: Int, val row: Int, val dbm: Int)

    /** The readings averaged in squares of [cell] metres. */
    fun grid(points: List<SurveyPoint>, cell: Float = 1f): List<Cell> = points.groupBy { floor(it.x / cell).toInt() to floor(it.y / cell).toInt() }
        .map { (k, v) -> Cell(k.first, k.second, v.map { it.dbm }.average().roundToInt()) }

    /** Where the signal is weak (under −75 dBm): the share of the walk, 0–100. */
    fun weakPercent(points: List<SurveyPoint>) = if (points.isEmpty()) 0 else points.count { it.dbm < -75 } * 100 / points.size
}

/** Too dark for the camera to show where you walk. Pure. */
object Light {
    /** Average brightness (0–255) under which the camera warns. */
    const val LOW = 40

    fun isLow(average: Int) = average in 0 until LOW

    /** The average of the luminance bytes, reading one in [every] (the frame's first plane). */
    fun average(bytes: ByteArray, every: Int = 16): Int {
        if (bytes.isEmpty()) return -1
        var sum = 0L; var n = 0
        var i = 0
        while (i < bytes.size) { sum += bytes[i].toInt() and 0xFF; n++; i += every }
        return (sum / n).toInt()
    }
}

/**
 * The explorations kept, newest first: one small JSON file each in [dir] (inside the app, out of backups); in memory
 * when [dir] is null (tests). At most [MAX]; the oldest goes when there are more.
 */
class SurveyStore(private val dir: File?) {
    private val memory = ArrayList<Survey>()

    @Synchronized fun list(): List<Survey> = if (dir == null) memory.sortedByDescending { it.at } else
        (dir.listFiles { f -> f.name.startsWith("survey-") && f.name.endsWith(".json") } ?: emptyArray())
            .mapNotNull { f -> runCatching { Survey.from(JSONObject(f.readText())) }.getOrNull() }.sortedByDescending { it.at }

    @Synchronized fun save(s: Survey) {
        if (dir == null) { memory.removeAll { it.id == s.id }; memory += s } else {
            dir.mkdirs()
            val part = File(dir, "survey-${s.id}.json.part")
            part.writeText(s.json().toString()); part.renameTo(File(dir, "survey-${s.id}.json"))
        }
        list().drop(MAX).forEach { remove(it.id) }
    }

    @Synchronized fun remove(id: Long) { if (dir == null) memory.removeAll { it.id == id } else File(dir, "survey-$id.json").delete() }

    companion object {
        const val MAX = 20
        /** At least this many readings to keep an exploration. */
        const val MIN_POINTS = 2
    }
}
