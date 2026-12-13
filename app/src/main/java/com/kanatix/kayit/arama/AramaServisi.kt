package com.kanatix.kayit.arama

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.kanatix.kayit.KayitlarActivity
import com.kanatix.kayit.OynaticiActivity
import com.kanatix.kayit.R

/**
 * Kaydedici görüşme başlayınca ve bitince bu servisi uyandırır.
 * Görüşme bitince kaydı alır, .ogg yapar ve bildirim gösterir.
 */
class AramaServisi : Service() {

    companion object {
        const val KANAL = "arama"
        const val KANAL_BITTI = "arama_bitti"
        private const val ID = 91
        const val TOPLA = "com.kanatix.kayit.TOPLA"
        private const val BASLADI = "com.kanatix.kayit.CALL_STARTED"
        private const val BITTI = "com.kanatix.kayit.CALL_ENDED"

        fun kanallar(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(KANAL, "Görüşme kaydı sürüyor", NotificationManager.IMPORTANCE_LOW))
            nm.createNotificationChannel(NotificationChannel(KANAL_BITTI, "Görüşme kaydedildi", NotificationManager.IMPORTANCE_DEFAULT))
            nm.createNotificationChannel(NotificationChannel(Canlandirici.KANAL, "Arama kaydedici durumu", NotificationManager.IMPORTANCE_DEFAULT))
        }

        fun topla(ctx: Context) {
            ctx.startForegroundService(Intent(ctx, AramaServisi::class.java).setAction(TOPLA))
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun on(yazi: String): Notification = NotificationCompat.Builder(this, KANAL)
        .setSmallIcon(R.drawable.ic_bildirim)
        .setContentTitle(yazi)
        .setOngoing(true)
        .setSilent(true)
        .build()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        kanallar(this)
        val eylem = intent?.action
        val yazi = if (eylem == BASLADI) "Görüşme kaydediliyor" else "Görüşme kaydı hazırlanıyor"
        try {
            startForeground(ID, on(yazi), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } catch (_: Exception) {
            stopSelf(); return START_NOT_STICKY
        }

        // Kaydediciden gelen uyarılar belirteçle doğrulanır
        if (eylem != TOPLA && intent?.getStringExtra("token") != Kabuk.belirtec(this)) {
            bitir(); return START_NOT_STICKY
        }
        when (eylem) {
            BASLADI -> { /* bildirim görüşme bitene kadar kalır */ }
            BITTI, TOPLA -> Thread {
                Thread.sleep(800)
                val sonuclar = AramaKaydi.hepsiniAl(this)
                sonuclar.forEach { bittiBildirimi(it) }
                bitir()
            }.start()
            else -> bitir()
        }
        return START_NOT_STICKY
    }

    private fun bitir() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun bittiBildirimi(s: AramaKaydi.Sonuc) {
        val dinle = PendingIntent.getActivity(
            this, s.uri.hashCode(),
            Intent(this, OynaticiActivity::class.java).setData(s.uri)
                .putExtra(OynaticiActivity.EKSTRA_AD, s.ad)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE
        )
        val liste = PendingIntent.getActivity(
            this, 7,
            Intent(this, KayitlarActivity::class.java).putExtra(KayitlarActivity.EKSTRA_GORUSME, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(this, KANAL_BITTI)
            .setSmallIcon(R.drawable.ic_bildirim)
            .setContentTitle("Görüşme kaydedildi")
            .setContentText(s.ad)
            .setAutoCancel(true)
            .setContentIntent(dinle)
            .addAction(0, "Görüşmelerim", liste)
            .build()
        try { getSystemService(NotificationManager::class.java).notify(s.uri.hashCode(), n) } catch (_: SecurityException) { }
    }
}
