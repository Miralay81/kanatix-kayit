package com.kanatix.kayit.arama

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.kanatix.kayit.R

/** Telefon yeniden başlayınca vb. kaydediciyi tekrar çalıştırır. */
object Canlandirici {
    const val KANAL = "arama_durum"
    private const val ID = 92
    private const val IS_ID = 4401

    /** Kaydedici çalışmıyorsa başlatmayı dener. Hata metni ya da null döner. Ana iş parçacığında çağırmayın. */
    @Synchronized
    fun dene(ctx: Context, bildir: Boolean): String? {
        if (com.kanatix.kayit.Guncellemeler.eskiMi(ctx)) {
            try { Kabuk.kapat(ctx) } catch (_: Exception) { }
            return "Bu sürüm artık kullanılamaz, lütfen güncelleyin"
        }
        if (Kabuk.calisiyorMu()) {
            if (Kabuk.dogrulanmisMi(ctx)) { kapaliBildirimiKaldir(ctx); return null }
            Gunluk.yaz("Eski belirteçli kaydedici bulundu, yeniden başlatılıyor")
        }
        if (!Adb.eslesmisMi(ctx)) return "Arama kaydedici henüz kurulmadı"
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED) {
            try {
                Settings.Global.putInt(ctx.contentResolver, Settings.Global.ADB_ENABLED, 1)
                Settings.Global.putInt(ctx.contentResolver, "adb_wifi_enabled", 1)
                Thread.sleep(1500)
            } catch (_: Exception) { }
        }
        val hata = try { Kabuk.baslat(ctx) } catch (e: Exception) { e.message ?: "Bilinmeyen hata" }
        if (hata == null) {
            if (!kablosuzuKapatVeDogrula(ctx)) {
                // Bu telefonda kablosuz kapatmak kaydediciyi götürdü: bir kez daha, kapatmadan başlat
                Gunluk.yaz("Kaydedici kablosuz hata ayıklama kapanınca gitti; açık bırakılarak yeniden başlatılıyor")
                return dene(ctx, bildir)
            }
            try { Gunluk.yaz("Eşleşmeyi koru: ${Kabuk.eslesmeyiKoru(ctx)}") } catch (_: Exception) { }
            kapaliBildirimiKaldir(ctx)
            try { AramaKaydi.hepsiniAl(ctx) } catch (_: Exception) { }
        } else if (bildir) {
            kapaliBildirimi(ctx, hata)
        }
        return hata
    }

    private fun ayar(ctx: Context) = ctx.getSharedPreferences("arama", Context.MODE_PRIVATE)

    /**
     * JemRec'teki asıl Wi-Fi çözümü: kaydedici başladıktan sonra kablosuz hata ayıklama kapatılır,
     * USB hata ayıklama açık kalır. Kablosuz açık kalırsa Wi-Fi gidince Android onu kendisi kapatır,
     * hata ayıklama hizmeti yeniden başlar ve başlattığı her şeyi (kaydediciyi de) öldürür.
     * Kapatınca kaydedici giderse (görülmedi ama olabilir) sayılır; iki kez olursa bu telefonda
     * kablosuz açık bırakılır. false: kaydedici gitti, yeniden başlatılmalı.
     */
    private fun kablosuzuKapatVeDogrula(ctx: Context): Boolean {
        val a = ayar(ctx)
        if (a.getBoolean("kablosuzAcikKalsin", false)) return true
        try { Adb.kes(ctx) } catch (_: Exception) { }  // önce hata ayıklama oturumu kapansın
        Thread.sleep(500)
        val cevap = try { Kabuk.kablosuzuKapat(ctx) } catch (e: Exception) { "hata: ${e.message}" }
        Gunluk.yaz("Kablosuz hata ayıklama kapatma: $cevap")
        if (!cevap.startsWith("WIRELESS off") && !cevap.startsWith("WIRELESS unread")) return true
        Thread.sleep(2000)
        if (Kabuk.calisiyorMu()) { a.edit().putInt("kablosuzKayip", 0).apply(); return true }
        val kayip = a.getInt("kablosuzKayip", 0) + 1
        a.edit().putInt("kablosuzKayip", kayip).putBoolean("kablosuzAcikKalsin", kayip >= 2).apply()
        return false  // yeniden başlatılır; iki kez üst üste olursa kablosuz açık bırakılır
    }

    private fun kapaliBildirimi(ctx: Context, hata: String) {
        AramaServisi.kanallar(ctx)
        val ac = PendingIntent.getActivity(
            ctx, 9, Intent(ctx, AramaKurulumActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(ctx, KANAL)
            .setSmallIcon(R.drawable.ic_bildirim)
            .setContentTitle("Arama kaydedici kapalı")
            .setContentText("Görüşmeler kaydedilmiyor. Açmak için dokunun. ($hata)")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Görüşmeler kaydedilmiyor. Wi-Fi açıkken açmak için dokunun.\nNeden: $hata"))
            .setContentIntent(ac)
            .setAutoCancel(true)
            .build()
        try { ctx.getSystemService(NotificationManager::class.java).notify(ID, n) } catch (_: SecurityException) { }
    }

    private fun kapaliBildirimiKaldir(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java).cancel(ID)
    }

    /** Wi-Fi varken yaklaşık 15 dakikada bir kaydediciyi kontrol edip gerekirse yeniden başlatır. */
    fun planla(ctx: Context) {
        if (!Adb.eslesmisMi(ctx)) return
        val is_ = JobInfo.Builder(IS_ID, ComponentName(ctx, CanlandirmaIsi::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
            .setPeriodic(15 * 60 * 1000L)
            .setPersisted(true)
            .build()
        val js = ctx.getSystemService(JobScheduler::class.java)
        js.schedule(is_)
        usbIzle(ctx)
        wifiIzle(ctx)
    }

    const val WIFI_IS_ID = 4402
    const val USB_IS_ID = 4403

    /** Wi-Fi gelince (uygulama kapalı olsa bile) Android haber verir → kaydedici hemen kontrol edilir. */
    fun wifiIzle(ctx: Context) {
        try {
            val pi = PendingIntent.getBroadcast(
                ctx, 31, Intent(ctx, WifiAlici::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            val istek = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
            ctx.getSystemService(ConnectivityManager::class.java).registerNetworkCallback(istek, pi)
        } catch (e: Exception) { Gunluk.yaz("Wi-Fi izleme kurulamadı: ${e.message}") }
    }

    /** Wi-Fi'ye bağlanınca hemen çalışan tek seferlik canlandırma işi. */
    fun hemenDene(ctx: Context) {
        val js = ctx.getSystemService(JobScheduler::class.java)
        fun is_(hizli: Boolean) = JobInfo.Builder(WIFI_IS_ID, ComponentName(ctx, CanlandirmaIsi::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
            .apply { if (hizli) setExpedited(true) }
            .build()
        try { js.schedule(is_(true)) } catch (_: Exception) { try { js.schedule(is_(false)) } catch (_: Exception) { } }
    }

    /** Xiaomi ayarlar ekranı USB hata ayıklamayı kendiliğinden kapatabiliyor: değişince geri aç. */
    fun usbIzle(ctx: Context) {
        try {
            val is_ = JobInfo.Builder(USB_IS_ID, ComponentName(ctx, CanlandirmaIsi::class.java))
                .addTriggerContentUri(JobInfo.TriggerContentUri(Settings.Global.getUriFor(Settings.Global.ADB_ENABLED), 0))
                .setTriggerContentMaxDelay(500)
                .build()
            ctx.getSystemService(JobScheduler::class.java).schedule(is_)
        } catch (e: Exception) { Gunluk.yaz("USB hata ayıklama izleme kurulamadı: ${e.message}") }
    }

    /** USB hata ayıklama kapandıysa yeniden açar. Açtıysa true. */
    fun usbAcikTut(ctx: Context): Boolean {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED) return false
        return try {
            if (Settings.Global.getInt(ctx.contentResolver, Settings.Global.ADB_ENABLED, 0) != 1) {
                Settings.Global.putInt(ctx.contentResolver, Settings.Global.ADB_ENABLED, 1)
                Gunluk.yaz("USB hata ayıklama kapanmıştı, yeniden açıldı")
                true
            } else false
        } catch (_: Exception) { false }
    }
}

class WifiAlici : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (Adb.eslesmisMi(ctx)) Canlandirici.hemenDene(ctx)
    }
}

class CanlandirmaIsi : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        Thread {
            if (params?.jobId == Canlandirici.USB_IS_ID) {
                Canlandirici.usbAcikTut(this)
                Canlandirici.usbIzle(this)  // içerik tetikleyicili iş tek seferlik: yeniden kur
                if (!Kabuk.calisiyorMu()) Canlandirici.hemenDene(this)
            } else {
                Canlandirici.dene(this, bildir = true)
            }
            jobFinished(params, false)
        }.start()
        return true
    }
    override fun onStopJob(params: JobParameters?): Boolean = true
}

class BaslangicAlici : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            Canlandirici.planla(ctx)
            com.kanatix.kayit.Guncellemeler.planla(ctx)
        }
    }
}
