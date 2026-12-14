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
            kapaliBildirimiKaldir(ctx)
            try { AramaKaydi.hepsiniAl(ctx) } catch (_: Exception) { }
        } else if (bildir) {
            kapaliBildirimi(ctx, hata)
        }
        return hata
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
        ctx.getSystemService(JobScheduler::class.java).schedule(is_)
    }
}

class CanlandirmaIsi : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        Thread {
            Canlandirici.dene(this, bildir = true)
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
