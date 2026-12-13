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
        private const val KAYDET = "com.kanatix.kayit.SORU_KAYDET"
        private const val HAYIR = "com.kanatix.kayit.SORU_HAYIR"
        const val KANAL_SORU = "arama_soru"
        private const val SORU_ID = 94

        fun kanallar(ctx: Context) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(KANAL, "Görüşme kaydı sürüyor", NotificationManager.IMPORTANCE_LOW))
            nm.createNotificationChannel(NotificationChannel(KANAL_BITTI, "Görüşme kaydedildi", NotificationManager.IMPORTANCE_DEFAULT))
            nm.createNotificationChannel(NotificationChannel(KANAL_SORU, "Görüşme kaydedilsin mi?", NotificationManager.IMPORTANCE_HIGH))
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
        if (eylem == KAYDET || eylem == HAYIR) {
            getSystemService(NotificationManager::class.java).cancel(SORU_ID)
            if (eylem == HAYIR) { bitir(); return START_NOT_STICKY }
            Thread {
                val ad = try { Kabuk.simdiKaydet(this) } catch (_: Exception) { "" }
                if (ad.isNotEmpty()) {
                    try { getSystemService(NotificationManager::class.java).notify(ID, on("Görüşme kaydediliyor")) } catch (_: Exception) { }
                } else {
                    bitir()
                }
            }.start()
            return START_NOT_STICKY
        }

        if (eylem != TOPLA && intent?.getStringExtra("token") != Kabuk.belirtec(this)) {
            bitir(); return START_NOT_STICKY
        }
        when (eylem) {
            BASLADI -> {
                // Boş kayıt adı: internet görüşmesi, önce kullanıcıya soruluyor
                if (intent?.getStringExtra("recfile").isNullOrEmpty()) {
                    soruGoster(intent?.getStringExtra("app"))
                    bitir()
                }
            }
            BITTI, TOPLA -> Thread {
                getSystemService(NotificationManager::class.java).cancel(SORU_ID)
                Thread.sleep(800)
                val sonuclar = AramaKaydi.hepsiniAl(this)
                sonuclar.forEach { bittiBildirimi(it) }
                bitir()
            }.start()
            else -> bitir()
        }
        return START_NOT_STICKY
    }

    private fun soruGoster(paket: String?) {
        val uygulama = paket?.let {
            try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(it, 0)).toString() } catch (_: Exception) { it }
        } ?: "İnternet"
        fun niyet(eylem: String, kod: Int) = PendingIntent.getForegroundService(
            this, kod, Intent(this, AramaServisi::class.java).setAction(eylem),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(this, KANAL_SORU)
            .setSmallIcon(R.drawable.ic_bildirim)
            .setContentTitle("$uygulama görüşmesi")
            .setContentText("Kaydetmek istiyor musun?")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setAutoCancel(true)
            .setTimeoutAfter(10 * 60 * 1000L)
            .addAction(0, "Kaydet", niyet(KAYDET, 21))
            .addAction(0, "Hayır", niyet(HAYIR, 22))
            .build()
        try { getSystemService(NotificationManager::class.java).notify(SORU_ID, n) } catch (_: SecurityException) { }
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
