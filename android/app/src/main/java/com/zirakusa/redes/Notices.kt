package com.zirakusa.redes

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.zirakusa.redes.data.ConnWatch
import com.zirakusa.redes.data.Notice
import com.zirakusa.redes.data.NoticeKind
import com.zirakusa.redes.data.NoticeLog
import com.zirakusa.redes.data.Settings
import com.zirakusa.redes.data.SharedValues

/**
 * «Avisos de conexión» (off by default): while Redes' process is alive (open or in the background, until Android
 * closes it), Android tells it when the Wi‑Fi connects, disconnects or changes access point; [ConnWatch] decides and a
 * notification says it. Nothing is sent anywhere; the last notices are kept on the phone ([NoticeLog]).
 */
object Notices {
    private const val CHANNEL = "connection"
    private var callback: ConnectivityManager.NetworkCallback? = null
    private val watch = ConnWatch()

    /** Starts or stops listening to Android as the setting says. */
    @Synchronized fun apply(context: Context) {
        val app = context.applicationContext
        val on = Settings(SharedValues(app)).notices
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return
        if (!on) { callback?.let { runCatching { cm.unregisterNetworkCallback(it) } }; callback = null; return }
        if (callback != null) return
        val phone = Phone(app)
        // Android 12+ hides the access point from callbacks unless asked to include it (still only with the location permission).
        val cb = if (Build.VERSION.SDK_INT >= 31) object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = check(app, phone)
            override fun onLost(network: Network) = check(app, phone)
        } else object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = check(app, phone)
            override fun onLost(network: Network) = check(app, phone)
        }
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        if (runCatching { cm.registerNetworkCallback(request, cb) }.isSuccess) { callback = cb; watch.step(phone.status().wifi, System.currentTimeMillis()) }
    }

    private fun check(app: Context, phone: Phone) {
        val n = watch.step(phone.status().wifi, System.currentTimeMillis()) ?: return
        NoticeLog(SharedValues(app)).add(n)
        show(app, n)
    }

    private fun show(app: Context, n: Notice) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, app.getString(R.string.notices), NotificationManager.IMPORTANCE_LOW))
        val name = n.ssid.ifBlank { app.getString(R.string.wifi) }
        val text = when (n.kind) {
            NoticeKind.CONNECTED -> app.getString(R.string.notice_connected, name)
            NoticeKind.DISCONNECTED -> app.getString(R.string.notice_disconnected, name)
            NoticeKind.ROAMED -> app.getString(R.string.notice_roamed, name, n.fromChannel, n.toChannel)
        }
        val open = PendingIntent.getActivity(app, 0, Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val note = NotificationCompat.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_monochrome).setContentTitle(app.getString(R.string.app_name))
            .setContentText(text).setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true).build()
        runCatching { NotificationManagerCompat.from(app).notify(NOTE_ID, note) }
    }

    private const val NOTE_ID = 7_301
}
