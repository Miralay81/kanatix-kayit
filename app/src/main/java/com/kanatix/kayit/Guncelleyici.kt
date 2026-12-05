package com.kanatix.kayit

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Zorunlu otomatik güncelleme: GitHub'daki surum.json'a bakar,
 * yeni sürüm varsa APK'yı indirip kurulum ekranını açar ("sonra" seçeneği yok).
 */
class Guncelleyici(private val akt: AppCompatActivity) {

    companion object {
        private const val TABAN = "https://raw.githubusercontent.com/Miralay81/kanatix-kayit/main/"
    }

    private var pencere: AlertDialog? = null
    private var inenDosya: File? = null
    private var yeniSurum = ""

    fun kontrolEt() {
        Thread {
            try {
                val json = JSONObject(oku(TABAN + "surum.json?t=" + System.currentTimeMillis()))
                val kod = json.optInt("surumKodu", 0)
                if (kod > BuildConfig.VERSION_CODE) {
                    yeniSurum = json.optString("surum")
                    val dosya = json.optString("dosya", "indir/KanatixKayit.apk")
                    akt.runOnUiThread { indirmePenceresi() }
                    indir(TABAN + dosya + "?t=" + System.currentTimeMillis())
                }
            } catch (_: Exception) {
                // İnternet yoksa sessizce geç
            }
        }.start()
    }

    /** Kullanıcı ayarlardan döndüğünde kurulumu tekrar dener. */
    fun devamEt() {
        if (inenDosya != null) kur(otomatik = false)
    }

    private fun oku(adres: String): String {
        val b = URL(adres).openConnection() as HttpURLConnection
        b.connectTimeout = 8000; b.readTimeout = 8000
        b.useCaches = false
        return b.inputStream.bufferedReader().use { it.readText() }
    }

    private lateinit var cubuk: ProgressBar
    private lateinit var yazi: TextView

    private fun indirmePenceresi() {
        if (akt.isFinishing) return
        val d = (16 * akt.resources.displayMetrics.density).toInt()
        val kutu = LinearLayout(akt).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d * 2, d, d * 2, 0)
        }
        yazi = TextView(akt).apply { text = "İndiriliyor… %0" }
        cubuk = ProgressBar(akt, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        kutu.addView(yazi); kutu.addView(cubuk)
        pencere = MaterialAlertDialogBuilder(akt)
            .setTitle("Yeni sürüm: v$yeniSurum")
            .setMessage("Kanatix Kayıt güncelleniyor. Lütfen bekleyin.")
            .setView(kutu)
            .setCancelable(false)
            .show()
    }

    private fun indir(adres: String) {
        try {
            val b = URL(adres).openConnection() as HttpURLConnection
            b.connectTimeout = 15000; b.readTimeout = 30000
            val toplam = b.contentLength
            val hedef = File(akt.cacheDir, "KanatixKayit-guncelleme.apk")
            b.inputStream.use { giris ->
                hedef.outputStream().use { cikis ->
                    val tampon = ByteArray(64 * 1024)
                    var inen = 0L
                    var son = -1
                    while (true) {
                        val n = giris.read(tampon)
                        if (n < 0) break
                        cikis.write(tampon, 0, n)
                        inen += n
                        if (toplam > 0) {
                            val yuzde = (inen * 100 / toplam).toInt()
                            if (yuzde != son) {
                                son = yuzde
                                akt.runOnUiThread {
                                    if (::cubuk.isInitialized) { cubuk.progress = yuzde; yazi.text = "İndiriliyor… %$yuzde" }
                                }
                            }
                        }
                    }
                }
            }
            inenDosya = hedef
            akt.runOnUiThread { kur(otomatik = true) }
        } catch (e: Exception) {
            akt.runOnUiThread {
                pencere?.dismiss()
                MaterialAlertDialogBuilder(akt)
                    .setTitle("Güncelleme indirilemedi")
                    .setMessage("İnternet bağlantınızı kontrol edin.")
                    .setCancelable(false)
                    .setPositiveButton("Tekrar dene") { _, _ -> kontrolEt() }
                    .show()
            }
        }
    }

    private fun kur(otomatik: Boolean) {
        val dosya = inenDosya ?: return
        if (akt.isFinishing) return
        pencere?.dismiss()
        if (!akt.packageManager.canRequestPackageInstalls()) {
            pencere = MaterialAlertDialogBuilder(akt)
                .setTitle("Kurulum izni gerekli")
                .setMessage("Güncellemeyi kurmak için açılan ekranda \"Bu kaynaktan izin ver\" seçeneğini açın, sonra geri dönün.")
                .setCancelable(false)
                .setPositiveButton("Ayarları aç") { _, _ ->
                    akt.startActivity(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + akt.packageName))
                    )
                }
                .show()
            return
        }
        pencere = MaterialAlertDialogBuilder(akt)
            .setTitle("Güncelleme hazır: v$yeniSurum")
            .setMessage("Devam etmek için güncellemeyi kurun.")
            .setCancelable(false)
            .setPositiveButton("Kur") { _, _ -> kurulumuAc(dosya) }
            .show()
        if (otomatik) kurulumuAc(dosya)
    }

    private fun kurulumuAc(dosya: File) {
        val uri = FileProvider.getUriForFile(akt, akt.packageName + ".dosyalar", dosya)
        val i = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try { akt.startActivity(i) } catch (_: Exception) { }
    }
}
