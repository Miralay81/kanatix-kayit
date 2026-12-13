package com.kanatix.kayit

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.android.material.button.MaterialButton
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** "Bu sürüm artık kullanılamaz" tam ekranı. Tek çıkış yolu güncellemek. */
class GuncellemeActivity : AppCompatActivity() {

    private lateinit var yazi: TextView
    private lateinit var cubuk: ProgressBar
    private lateinit var dugme: MaterialButton
    private var inen: File? = null
    @Volatile private var indiriliyor = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val kok = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(28), dp(28), dp(28))
        }
        kok.addView(ImageView(this).apply { setImageResource(R.mipmap.ic_launcher) }, LinearLayout.LayoutParams(dp(96), dp(96)))
        kok.addView(TextView(this).apply {
            text = "Bu sürüm artık kullanılamaz"
            textSize = 24f; gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(this@GuncellemeActivity, R.color.altin))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, dp(20), 0, dp(10))
        })
        kok.addView(TextView(this).apply {
            text = "Kanatix Kayıt'ın yeni sürümü (v${Guncellemeler.yeniSurum(this@GuncellemeActivity)}) çıktı.\n" +
                "Lütfen yeni sürüme güncelleyin. Güncelleyene kadar ekran kaydı ve arama kaydedici çalışmaz.\n\n" +
                "Ayarlarınız ve kayıtlarınız silinmez.\n(Kullandığınız sürüm: v${BuildConfig.VERSION_NAME})"
            textSize = 15f; gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(this@GuncellemeActivity, R.color.yazi))
        })
        yazi = TextView(this).apply {
            textSize = 13f; gravity = Gravity.CENTER; visibility = View.GONE
            setTextColor(ContextCompat.getColor(this@GuncellemeActivity, R.color.soluk))
            setPadding(0, dp(18), 0, dp(4))
        }
        kok.addView(yazi)
        cubuk = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; visibility = View.GONE }
        kok.addView(cubuk, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(10)))
        dugme = MaterialButton(this).apply {
            text = "GÜNCELLE"; textSize = 18f
            setBackgroundColor(ContextCompat.getColor(this@GuncellemeActivity, R.color.kirmizi))
            setOnClickListener { guncelle() }
        }
        kok.addView(dugme, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(64)).apply { topMargin = dp(24) })
        setContentView(kok)
        kenarBosluklari()

        // Geri tuşu uygulamayı kapatır, eski sürüme dönülmez
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { finishAffinity() }
        })
    }

    override fun onResume() {
        super.onResume()
        // Güncel sürüm kurulduysa bu ekranın işi bitti
        if (!Guncellemeler.eskiMi(this)) {
            startActivity(Intent(this, MainActivity::class.java)); finish(); return
        }
        if (inen != null && packageManager.canRequestPackageInstalls()) kur()
    }

    private fun durum(m: String) { yazi.visibility = View.VISIBLE; yazi.text = m }

    private fun guncelle() {
        if (indiriliyor) return
        val dosya = inen
        if (dosya != null) { kur(); return }
        indiriliyor = true
        dugme.isEnabled = false
        cubuk.visibility = View.VISIBLE
        durum("İndiriliyor… %0")
        Thread {
            try {
                val b = URL(Guncellemeler.TABAN + Guncellemeler.dosya(this) + "?t=" + System.currentTimeMillis())
                    .openConnection() as HttpURLConnection
                b.connectTimeout = 15000; b.readTimeout = 30000
                val toplam = b.contentLengthLong
                val hedef = File(cacheDir, "KanatixKayit-guncelleme.apk")
                b.inputStream.use { g ->
                    hedef.outputStream().use { c ->
                        val t = ByteArray(64 * 1024); var inenBayt = 0L; var son = -1
                        while (true) {
                            val n = g.read(t); if (n < 0) break
                            c.write(t, 0, n); inenBayt += n
                            if (toplam > 0) {
                                val y = (inenBayt * 100 / toplam).toInt()
                                if (y != son) { son = y; runOnUiThread { cubuk.progress = y; durum("İndiriliyor… %$y") } }
                            }
                        }
                    }
                }
                inen = hedef
                runOnUiThread { dugme.isEnabled = true; dugme.text = "KUR"; kur() }
            } catch (e: Exception) {
                runOnUiThread {
                    durum("İndirilemedi. İnternet bağlantınızı kontrol edip tekrar deneyin.")
                    dugme.isEnabled = true
                }
            } finally {
                indiriliyor = false
            }
        }.start()
    }

    private fun kur() {
        val dosya = inen ?: return
        if (!packageManager.canRequestPackageInstalls()) {
            durum("Kurulum için izin gerekiyor: açılan ekranda \"Bu kaynaktan izin ver\"i açıp geri dönün.")
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return
        }
        durum("Kurulum ekranında \"Güncelle\"ye basın.")
        val uri = FileProvider.getUriForFile(this, "$packageName.dosyalar", dosya)
        try {
            startActivity(Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            durum("Kurulum ekranı açılamadı.")
        }
    }
}
