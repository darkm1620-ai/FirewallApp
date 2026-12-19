package com.firewall.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor

/**
 * جدار حماية محلي: يستخدم VpnService لالتقاط حركة الإنترنت الخاصة بالتطبيقات
 * المحظورة فقط، ثم يتجاهلها (لا يقرأ الحزم) فتنقطع عنها الشبكة.
 * بقية التطبيقات لا تمر عبر هذا النفق وتعمل بشكل طبيعي.
 * لا يتم إرسال أي بيانات إلى أي خادم.
 */
class FirewallService : VpnService() {

    private var tunnel: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopFirewall()
            return START_NOT_STICKY
        }
        startFirewall()
        return START_STICKY
    }

    private fun startFirewall() {
        val blocked = Prefs.getBlocked(this)
        if (blocked.isEmpty()) {
            Prefs.setRunning(this, false)
            stopSelf()
            return
        }

        startForegroundCompat()

        tunnel?.close()
        val builder = Builder()
            .setSession("جدار الحماية")
            .addAddress("10.0.0.2", 32)
            .addRoute("0.0.0.0", 0)
            .addAddress("fd00:1:fd00:1::2", 128)
            .addRoute("::", 0)
            .setBlocking(true)

        var added = 0
        for (pkg in blocked) {
            try {
                builder.addAllowedApplication(pkg)
                added++
            } catch (_: Exception) {
                // التطبيق لم يعد مثبتاً
            }
        }
        if (added == 0) {
            Prefs.setRunning(this, false)
            stopSelf()
            return
        }

        tunnel = builder.establish()
        Prefs.setRunning(this, tunnel != null)
        if (tunnel == null) stopSelf()
    }

    private fun stopFirewall() {
        tunnel?.close()
        tunnel = null
        Prefs.setRunning(this, false)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startForegroundCompat() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "جدار الحماية", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val notif = Notification.Builder(this, CHANNEL)
            .setContentTitle("جدار الحماية يعمل")
            .setContentText("يتم حظر الإنترنت عن ${Prefs.getBlocked(this).size} تطبيق")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(1, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notif)
        }
    }

    override fun onRevoke() {
        stopFirewall()
    }

    override fun onDestroy() {
        tunnel?.close()
        tunnel = null
        Prefs.setRunning(this, false)
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.firewall.app.STOP"
        private const val CHANNEL = "firewall"
    }
}
