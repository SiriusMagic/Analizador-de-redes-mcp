package com.zirakusa.redes

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import com.zirakusa.redes.data.Heat
import com.zirakusa.redes.data.Survey
import java.io.File
import java.text.DateFormat
import java.util.Date

/** The provider that shares exploration pictures; its own class so it never clashes with another FileProvider. */
class SurveyFiles : FileProvider()

/**
 * «Compartir» an exploration: a picture of its heat map (with its name, network, date and legend) in the app's cache,
 * handed to the app the person picks. Nothing is sent by itself; the picture is replaced on the next share.
 */
object SurveyShare {
    fun share(context: Context, s: Survey) {
        val dir = File(context.cacheDir, "surveys").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val file = File(dir, "exploracion-${s.id}.png")
        file.outputStream().use { picture(context, s).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.surveys", file)
        val text = context.getString(R.string.survey_share_text, s.name, s.ssid.ifBlank { "—" }, "${s.average ?: 0}", "${s.best ?: 0}", "${s.worst ?: 0}", "${s.distance.toInt()}")
        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TEXT, text)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, context.getString(R.string.survey_share)))
    }

    /** 1080 px wide: title, network and date, the map (cells of 1 m and the route) and the dBm legend. */
    private fun picture(context: Context, s: Survey): Bitmap {
        val w = 1080; val map = 1000; val top = 200; val h = top + map + 220
        val bmp = createBitmap(w, h)
        val c = Canvas(bmp); c.drawColor(0xFFFFFFFF.toInt())
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF121A26.toInt(); textSize = 56f; isFakeBoldText = true }
        c.drawText(s.name, 40f, 90f, text)
        text.apply { textSize = 36f; isFakeBoldText = false; color = 0xFF66748A.toInt() }
        c.drawText("${s.ssid.ifBlank { "—" }} · ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(s.at))}", 40f, 150f, text)
        val left = (w - map) / 2f
        val box = Heat.box(s.points)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        val cell = map / box.side
        c.drawRect(RectF(left, top.toFloat(), left + map, top + map.toFloat()), Paint().apply { color = 0xFFF2F4F7.toInt() })
        Heat.grid(s.points).forEach { g ->
            fill.color = (Heat.color(g.dbm) and 0x00FFFFFF or 0xA0000000).toInt()
            val cx = left + box.fx(g.col + 0.5f) * map; val cy = top + box.fy(g.row + 0.5f) * map
            c.drawCircle(cx, cy, cell * 0.95f, fill)
        }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1976D2.toInt(); strokeWidth = 8f; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        s.points.zipWithNext { a, b -> c.drawLine(left + box.fx(a.x) * map, top + box.fy(a.y) * map, left + box.fx(b.x) * map, top + box.fy(b.y) * map, line) }
        s.points.firstOrNull()?.let { fill.color = 0xFF1976D2.toInt(); c.drawCircle(left + box.fx(it.x) * map, top + box.fy(it.y) * map, 18f, fill) }
        val legendY = top + map + 60f
        val step = (w - 80f) / Heat.legend.size
        text.apply { textSize = 30f; color = 0xFF121A26.toInt() }
        Heat.legend.forEachIndexed { i, d ->
            fill.color = Heat.color(d).toInt()
            c.drawRoundRect(RectF(40 + i * step, legendY, 40 + (i + 1) * step - 8, legendY + 36), 10f, 10f, fill)
            c.drawText("$d", 40 + i * step, legendY + 80, text)
        }
        c.drawText("dBm · ${context.getString(R.string.app_name)}", 40f, legendY + 140, text)
        return bmp
    }
}
