package com.zirakusa.redes

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.zirakusa.redes.data.Ask
import com.zirakusa.redes.data.Asked
import com.zirakusa.redes.data.SharedValues
import com.zirakusa.redes.data.Requests

/**
 * When the AI asks for something, the phone shows a notification that only opens it in Redes, where the person reads it
 * whole and decides. It has no button that acts and carries only a number that means nothing outside: an app that reads
 * or presses notifications gets nowhere.
 */
object AskNotes {
    private const val CHANNEL = "requests"
    /** Apart from any other notification: a made-up request number can't take one of them away. */
    private const val TAG = "ask"

    fun allowed(context: Context) = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    /** Keeps [ask] in the app, then tells the person; what can't be told is not kept. */
    fun propose(context: Context, ask: Ask): Asked {
        val app = context.applicationContext
        if (!allowed(app)) return Asked.SILENT
        val requests = Requests(SharedValues(app))
        val kept = requests.add(ask) ?: return Asked.TOO_MANY
        if (post(app, kept)) return Asked.WAITING
        requests.take(kept.id)
        return Asked.SILENT
    }

    private fun post(app: Context, ask: Ask): Boolean {
        app.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, app.getString(R.string.requests_channel), NotificationManager.IMPORTANCE_HIGH))
        val title = app.getString(R.string.ask_title)
        val hint = app.getString(R.string.ask_hint)
        val id = ask.id.hashCode()
        val review = PendingIntent.getActivity(app, id, Intent(app, MainActivity::class.java).putExtra(MainActivity.ASK, ask.id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val note = NotificationCompat.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_stat_ask).setContentTitle(title)
            .setContentText(hint).setStyle(NotificationCompat.BigTextStyle().bigText(hint)).setOnlyAlertOnce(true).setTimeoutAfter(Requests.LIFE)
            .setCategory(NotificationCompat.CATEGORY_REMINDER).setContentIntent(review).build()
        return try { NotificationManagerCompat.from(app).notify(TAG, id, note); true } catch (_: SecurityException) { false }
    }

    fun cancel(context: Context, id: String) = NotificationManagerCompat.from(context).cancel(TAG, id.hashCode())
}
