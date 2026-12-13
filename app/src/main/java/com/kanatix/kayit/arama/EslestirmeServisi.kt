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
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import com.kanatix.kayit.R
import io.github.muntashirakon.adb.android.AdbMdns

/**
 * Eşleştirme: Android kodu ayarlardan çıkınca kapanan küçük bir pencerede
 * gösterdiği için kod, ayarlardan çıkmadan bildirimden yazılır.
 */
class EslestirmeServisi : Service() {

    companion object {
        private const val KANAL = "eslestirme"
        private const val ID = 93
        private const val BASLA = "basla"
        private const val KOD = "kod"
        private const val ANAHTAR_KOD = "eslestirme_kodu"

        @Volatile var durum: String = ""
            private set

        fun baslat(ctx: Context) {
            ctx.startForegroundService(Intent(ctx, EslestirmeServisi::class.java).setAction(BASLA))
        }
    }

    @Volatile private var port = -1
    @Volatile private var calisiyor = false
    private var arayici: AdbMdns? = null

    override fun onBind(intent: Intent?): IBinder? = null

    private fun bildirim(baslik: String, yazi: String, kodSor: Boolean): Notification {
        val b = NotificationCompat.Builder(this, KANAL)
            .setSmallIcon(R.drawable.ic_bildirim)
            .setContentTitle(baslik)
            .setContentText(yazi)
            .setStyle(NotificationCompat.BigTextStyle().bigText(yazi))
            .setOnlyAlertOnce(true)
            .setOngoing(kodSor)
        if (kodSor) {
            val giris = RemoteInput.Builder(ANAHTAR_KOD).setLabel("6 haneli kod").build()
            val pi = PendingIntent.getService(
                this, 1, Intent(this, EslestirmeServisi::class.java).setAction(KOD),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            b.addAction(
                NotificationCompat.Action.Builder(0, "Kodu gir", pi).addRemoteInput(giris).build()
            )
        }
        return b.build()
    }

    private fun goster(baslik: String, yazi: String, kodSor: Boolean) {
        durum = yazi
        try { getSystemService(NotificationManager::class.java).notify(ID, bildirim(baslik, yazi, kodSor)) } catch (_: SecurityException) { }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(KANAL, "Arama kaydedici eşleştirme", NotificationManager.IMPORTANCE_HIGH))
        when (intent?.action) {
            BASLA -> {
                val yazi = "Kablosuz hata ayıklama › \"Eşleştirme kodu ile cihazı eşle\"ye basın. Ekrandaki 6 haneli kodu buradaki \"Kodu gir\"e yazın."
                durum = yazi
                startForeground(ID, bildirim("Eşleştirme kodu bekleniyor", yazi, true), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                aramayaBasla()
            }
            KOD -> {
                val kod = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(ANAHTAR_KOD)?.toString()?.filter { it.isDigit() }
                if (kod.isNullOrEmpty() || kod.length != 6) {
                    goster("Kod hatalı", "6 haneli kodu tekrar \"Kodu gir\"e yazın.", true)
                } else if (!calisiyor) {
                    eslestir(kod)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun aramayaBasla() {
        if (arayici != null) return
        arayici = AdbMdns(applicationContext, AdbMdns.SERVICE_TYPE_TLS_PAIRING) { _, p -> if (p > 0) port = p }
            .also { it.start() }
    }

    private fun eslestir(kod: String) {
        calisiyor = true
        goster("Eşleştiriliyor…", "Kod gönderildi, bekleyin.", false)
        Thread {
            try {
                var p = port
                if (p <= 0) p = Adb.kapiBul(this, AdbMdns.SERVICE_TYPE_TLS_PAIRING, 6000)
                if (p <= 0) {
                    goster("Kod penceresi bulunamadı",
                        "Wi-Fi açık mı? \"Eşleştirme kodu ile cihazı eşle\" penceresi açıkken kodu tekrar girin.", true)
                    return@Thread
                }
                val tamam = try { Adb.eslestir(this, p, kod) } catch (e: Exception) {
                    Log.w("KanatixEslestirme", "Eşleştirme hatası", e); false
                }
                if (!tamam) {
                    goster("Eşleşmedi", "Kod yanlış ya da süresi dolmuş olabilir. Yeni kodu \"Kodu gir\"e yazın.", true)
                    return@Thread
                }
                Adb.eslestiIsaretle(this, true)
                goster("Eşleşti ✓", "Arama kaydedici başlatılıyor…", false)
                val hata = Canlandirici.dene(this, bildir = false)
                Canlandirici.planla(this)
                if (hata == null) {
                    goster("Arama kaydedici hazır ✓", "Bundan sonra görüşmeleriniz otomatik kaydedilecek. Uygulamaya dönebilirsiniz.", false)
                } else {
                    goster("Eşleşti ama başlatılamadı", "$hata. Uygulamadaki adımları kontrol edip \"Yeniden başlat\"a basın.", false)
                }
                bitir()
            } finally {
                calisiyor = false
            }
        }.start()
    }

    private fun bitir() {
        try { arayici?.stop() } catch (_: Exception) { }
        arayici = null
        stopForeground(STOP_FOREGROUND_DETACH)
        stopSelf()
    }

    override fun onDestroy() {
        try { arayici?.stop() } catch (_: Exception) { }
        super.onDestroy()
    }
}
