package com.kanatix.kayit

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Zorunlu güncelleme. GitHub'daki surum.json'da daha yeni bir sürüm varsa
 * bu sürüm "eski" sayılır ve hiçbir özellik çalışmaz; tek seçenek güncellemek.
 */
object Guncellemeler {
    const val TABAN = "https://raw.githubusercontent.com/Miralay81/kanatix-kayit/main/"
    private const val IS_ID = 4402
    private const val BILDIRIM_ID = 95
    private const val KANAL = "guncelleme"

    private fun p(ctx: Context) = ctx.getSharedPreferences("guncelleme", Context.MODE_PRIVATE)

    /** Bu sürüm artık kullanılamaz mı? (en son kontrol edilen bilgiye göre) */
    fun eskiMi(ctx: Context) = p(ctx).getInt("yeniKod", 0) > BuildConfig.VERSION_CODE
    fun yeniSurum(ctx: Context) = p(ctx).getString("yeniAd", "") ?: ""
    fun dosya(ctx: Context) = p(ctx).getString("dosya", "indir/KanatixKayit.apk") ?: "indir/KanatixKayit.apk"

    /** İnternetten kontrol eder. Yeni sürüm varsa true. Ana iş parçacığında çağırmayın. */
    fun kontrolEt(ctx: Context): Boolean {
        return try {
            val b = URL(TABAN + "surum.json?t=" + System.currentTimeMillis()).openConnection() as HttpURLConnection
            b.connectTimeout = 8000; b.readTimeout = 8000; b.useCaches = false
            val json = JSONObject(b.inputStream.bufferedReader().use { it.readText() })
            val kod = json.optInt("surumKodu", 0)
            p(ctx).edit()
                .putInt("yeniKod", kod)
                .putString("yeniAd", json.optString("surum"))
                .putString("dosya", json.optString("dosya", "indir/KanatixKayit.apk"))
                .apply()
            val eski = kod > BuildConfig.VERSION_CODE
            if (eski) hepsiniDurdur(ctx)
            eski
        } catch (_: Exception) {
            eskiMi(ctx)
        }
    }

    /** Eski sürümde çalışan her şeyi durdurur. */
    private fun hepsiniDurdur(ctx: Context) {
        try {
            if (KayitServisi.calisiyorMu)
                ctx.startService(Intent(ctx, KayitServisi::class.java).setAction(KayitServisi.EYLEM_DURDUR))
        } catch (_: Exception) { }
        try { com.kanatix.kayit.arama.Kabuk.kapat(ctx) } catch (_: Exception) { }
    }

    /** Güncel sürümdeysek eski "güncelleme var" bildirimini kaldırır. */
    fun bildirimiKaldir(ctx: Context) {
        if (!eskiMi(ctx)) ctx.getSystemService(NotificationManager::class.java).cancel(BILDIRIM_ID)
    }

    /** Eskiyse güncelleme ekranını açar ve true döner. Ekranların onResume'unda çağrılır. */
    fun engelle(akt: Activity): Boolean {
        if (!eskiMi(akt)) { bildirimiKaldir(akt); return false }
        if (akt is GuncellemeActivity) return false
        akt.startActivity(Intent(akt, GuncellemeActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        akt.finish()
        return true
    }

    /** Arka planda kontrol edip eskiyse güncelleme ekranına geçer. */
    fun arkadaKontrol(akt: Activity) {
        Thread {
            if (kontrolEt(akt)) akt.runOnUiThread { if (!akt.isFinishing) engelle(akt) }
        }.start()
    }

    fun bildir(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(KANAL, "Güncelleme", NotificationManager.IMPORTANCE_HIGH))
        val ac = PendingIntent.getActivity(
            ctx, 11, Intent(ctx, GuncellemeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(ctx, KANAL)
            .setSmallIcon(R.drawable.ic_bildirim)
            .setContentTitle("Kanatix Kayıt: yeni sürüm v${yeniSurum(ctx)}")
            .setContentText("Bu sürüm artık kullanılamaz. Güncellemek için dokunun.")
            .setOngoing(true)
            .setContentIntent(ac)
            .build()
        try { nm.notify(BILDIRIM_ID, n) } catch (_: SecurityException) { }
    }

    /** Arka planda düzenli (yaklaşık 3 saatte bir) kontrol. */
    fun planla(ctx: Context) {
        val is_ = JobInfo.Builder(IS_ID, ComponentName(ctx, GuncellemeIsi::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPeriodic(3 * 60 * 60 * 1000L)
            .setPersisted(true)
            .build()
        ctx.getSystemService(JobScheduler::class.java).schedule(is_)
    }
}

class GuncellemeIsi : JobService() {
    override fun onStartJob(params: JobParameters?): Boolean {
        Thread {
            if (Guncellemeler.kontrolEt(this)) Guncellemeler.bildir(this)
            jobFinished(params, false)
        }.start()
        return true
    }
    override fun onStopJob(params: JobParameters?): Boolean = true
}
