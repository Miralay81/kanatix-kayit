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
 * Görüşme bitince kaydı alır, temizleyip .m4a yapar ve bildirim gösterir.
 */
class AramaServisi : Service() {

    companion object {
        const val KANAL = "arama"
        const val KANAL_BITTI = "arama_bitti"
        private const val ID = 91
        const val TOPLA = "com.kanatix.kayit.TOPLA"
        private const val BASLADI = "com.kanatix.kayit.CALL_STARTED"
        private const val BITTI = "com.kanatix.kayit.CALL_ENDED"
        private const val KABLO = "com.kanatix.kayit.CABLE"
        const val KAYDET = "com.kanatix.kayit.SORU_KAYDET"
        private const val HAYIR = "com.kanatix.kayit.SORU_HAYIR"
        /** Görüntülü: sesi kaydedici alır, görüntüyü ekran kaydı; görüşme bitince birleştirilir. */
        const val GORUNTU_BEKLIYOR = "goruntuBekliyor"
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

        // Bu sürüm eskiyse hiçbir şey kaydedilmez
        if (com.kanatix.kayit.Guncellemeler.eskiMi(this)) {
            getSystemService(NotificationManager::class.java).cancel(SORU_ID)
            com.kanatix.kayit.Guncellemeler.bildir(this)
            bitir(); return START_NOT_STICKY
        }

        // Kaydediciden gelen uyarılar belirteçle doğrulanır
        if (eylem == KAYDET || eylem == HAYIR) {
            getSystemService(NotificationManager::class.java).cancel(SORU_ID)
            if (eylem == HAYIR) { bitir(); return START_NOT_STICKY }
            if (intent?.getBooleanExtra(GORUNTU_BEKLIYOR, false) == true) {
                getSharedPreferences("arama", MODE_PRIVATE).edit().putBoolean(GORUNTU_BEKLIYOR, true).apply()
            }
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
                    val paket = intent?.getStringExtra("app")
                    getSharedPreferences("arama", MODE_PRIVATE).edit().putBoolean(GORUNTU_BEKLIYOR, false).apply()
                    Thread {
                        soruGoster(paket, Kamera.kullaniliyorMu(this))
                        bitir()
                    }.start()
                }
            }
            BITTI, TOPLA -> Thread {
                getSystemService(NotificationManager::class.java).cancel(SORU_ID)
                Thread.sleep(800)
                val goruntulu = getSharedPreferences("arama", MODE_PRIVATE).getBoolean(GORUNTU_BEKLIYOR, false)
                if (goruntulu) ekranKaydiniBitir()
                val sonuclar = AramaKaydi.hepsiniAl(this)
                if (goruntulu && sonuclar.isNotEmpty()) {
                    getSharedPreferences("arama", MODE_PRIVATE).edit().putBoolean(GORUNTU_BEKLIYOR, false).apply()
                    try { getSystemService(NotificationManager::class.java).notify(ID, on("Görüntü ve ses birleştiriliyor…")) } catch (_: Exception) { }
                    val ses = sonuclar.last()
                    val birlesik = Birlestirici.gorusmeVideosu(this, ses)
                    if (birlesik != null) {
                        bittiBildirimi(birlesik, video = true)
                        // Tek dosya kalsın: ses artık videonun içinde
                        try { contentResolver.delete(ses.uri, null, null) } catch (_: Exception) { }
                        sonuclar.forEach { if (it !== ses) bittiBildirimi(it) }
                        bitir(); return@Thread
                    }
                }
                sonuclar.forEach { bittiBildirimi(it) }
                bitir()
            }.start()
            KABLO -> Thread { kabloIzle(); bitir() }.start()
            else -> bitir()
        }
        return START_NOT_STICKY
    }

    /** Görüntülü görüşmede ekran kaydını durdurur ve bitmesini bekler. */
    private fun ekranKaydiniBitir() {
        if (com.kanatix.kayit.KayitServisi.calisiyorMu) {
            try {
                startService(Intent(this, com.kanatix.kayit.KayitServisi::class.java)
                    .setAction(com.kanatix.kayit.KayitServisi.EYLEM_DURDUR))
            } catch (_: Exception) { }
        }
        repeat(60) {
            if (!com.kanatix.kayit.KayitServisi.calisiyorMu &&
                getSharedPreferences("arama", MODE_PRIVATE).getString(Birlestirici.VIDEO_URI, null) != null) return
            Thread.sleep(250)
        }
    }

    private fun soruGoster(paket: String?, goruntulu: Boolean) {
        val uygulama = paket?.let {
            try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(it, 0)).toString() } catch (_: Exception) { it }
        } ?: "İnternet"
        fun niyet(eylem: String, kod: Int) = PendingIntent.getForegroundService(
            this, kod, Intent(this, AramaServisi::class.java).setAction(eylem),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        // "Ses + görüntü": önce sesi başlatır, sonra Android'in ekran kaydı onayını açar
        val goruntuNiyet = PendingIntent.getActivity(
            this, 23,
            Intent(this, com.kanatix.kayit.EkranIzniActivity::class.java)
                .putExtra(com.kanatix.kayit.EkranIzniActivity.EKSTRA_GORUSME, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(this, KANAL_SORU)
            .setSmallIcon(R.drawable.ic_bildirim)
            .setContentTitle(if (goruntulu) "$uygulama görüntülü görüşmesi" else "$uygulama görüşmesi")
            .setContentText("Görüşme kaydedilsin mi?")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setAutoCancel(true)
            .setTimeoutAfter(10 * 60 * 1000L)
            .addAction(0, "Ses + görüntü", goruntuNiyet)
            .addAction(0, if (goruntulu) "Sadece ses" else "Kaydet", niyet(KAYDET, 21))
            .addAction(0, "Hayır", niyet(HAYIR, 22))
            .build()
        try { getSystemService(NotificationManager::class.java).notify(SORU_ID, n) } catch (_: SecurityException) { }
    }

    /**
     * Bilgisayar kablosu çıkınca (Xiaomi'de 2026-12-20 ölçüldü: adbd yeniden başladı, kaydedici gitti)
     * kaydedici ölmeden ~3 sn önce uygulamayı uyandırır (JemRec CableWatch). 8 sn izlenir; giderse
     * kablosuz hata ayıklama kapatılıp açılır (Android adbd'yi yeniden başlatsın) ve kaydedici başlatılır.
     */
    private fun kabloIzle() {
        val pm = getSystemService(android.os.PowerManager::class.java)
        val kilit = pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "kanatix:kablo")
        kilit.acquire(90_000L)
        try {
            Gunluk.yaz("Kablo değişti, kaydedici izleniyor")
            var gitti = false
            for (i in 0 until 16) {
                Thread.sleep(500)
                if (!Kabuk.calisiyorMu()) { gitti = true; break }
            }
            if (!gitti) { Gunluk.yaz("Kablo: kaydedici yerinde"); return }
            Gunluk.yaz("Kablo: kaydedici gitti, yeniden başlatılıyor")
            try { android.provider.Settings.Global.putInt(contentResolver, "adb_wifi_enabled", 0) } catch (_: Exception) { }
            Thread.sleep(1000)
            for (deneme in 1..3) {
                val hata = Canlandirici.dene(this, bildir = deneme == 3)
                if (hata == null) { Gunluk.yaz("Kablo: kaydedici geri geldi"); return }
                Gunluk.yaz("Kablo: deneme $deneme olmadı: $hata")
                Thread.sleep(5000)
            }
        } finally {
            if (kilit.isHeld) kilit.release()
        }
    }

    private fun bitir() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun bittiBildirimi(s: AramaKaydi.Sonuc, video: Boolean = false) {
        val dinle = PendingIntent.getActivity(
            this, s.uri.hashCode(),
            Intent(this, OynaticiActivity::class.java).setData(s.uri)
                .putExtra(OynaticiActivity.EKSTRA_AD, s.ad)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE
        )
        val liste = PendingIntent.getActivity(
            this, 7,
            Intent(this, KayitlarActivity::class.java).putExtra(KayitlarActivity.EKSTRA_GORUSME, !video)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(this, KANAL_BITTI)
            .setSmallIcon(R.drawable.ic_bildirim)
            .setContentTitle(if (video) "Görüntülü görüşme kaydedildi" else "Görüşme kaydedildi")
            .setContentText(s.ad)
            .setAutoCancel(true)
            .setContentIntent(dinle)
            .addAction(0, if (video) "Kayıtlarım" else "Görüşmelerim", liste)
            .build()
        try { getSystemService(NotificationManager::class.java).notify(s.uri.hashCode(), n) } catch (_: SecurityException) { }
    }
}
