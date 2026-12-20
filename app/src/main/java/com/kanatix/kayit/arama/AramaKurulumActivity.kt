package com.kanatix.kayit.arama

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.kanatix.kayit.KayitlarActivity
import com.kanatix.kayit.R
import com.kanatix.kayit.kenarBosluklari

/** Arama kaydedici kurulum ve durum ekranı. */
class AramaKurulumActivity : AppCompatActivity() {

    companion object { const val USB_DUZELT = "usb_duzelt" }

    private lateinit var durumYazi: TextView
    private lateinit var kok: LinearLayout

    private val izinIstegi = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        Toast.makeText(this, "Kişi adları bundan sonraki kayıtlara yazılacak", Toast.LENGTH_SHORT).show()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kok = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(24))
        }
        setContentView(ScrollView(this).apply { addView(kok) })
        kenarBosluklari()

        yazi("Arama Kaydedici", 24f, R.color.altin, kalin = true)
        yazi("Telefon ve WhatsApp görüşmelerini hoparlörsüz, iki tarafıyla otomatik kaydeder. " +
            "Kayıtlar Kayıtlarım › Görüşmeler'de ve Kayıtlar › Kanatix Kayıt › Görüşmeler klasöründe.", 14f, R.color.soluk)

        durumYazi = yazi("Durum: kontrol ediliyor…", 16f, R.color.yazi, kalin = true).apply { setPadding(0, dp(14), 0, dp(4)) }

        baslik("Kurulum (bir kere)")
        yazi("1) Telefon Wi-Fi'ye bağlı olsun.\n\n" +
            "2) Geliştirici seçenekleri açık değilse: Ayarlar › Telefon hakkında › \"İşletim sistemi sürümü\"ne 7 kere dokunun.\n\n" +
            "3) Geliştirici seçeneklerinde \"USB hata ayıklaması\" ve \"USB hata ayıklama (Güvenlik ayarları)\"nı açın. " +
            "(Xiaomi, Güvenlik ayarları için Mi hesabı ve SIM kart ister.)\n\n" +
            "4) Aşağıdaki \"Eşleştirmeyi başlat\"a basın.\n\n" +
            "5) Geliştirici seçeneklerinde \"Kablosuz hata ayıklama\"yı açın ve içine girin. " +
            "\"Bu ağda izin ver\" sorulursa \"Her zaman izin ver\" deyin. \"Eşleştirme kodu ile cihazı eşle\"ye basın, kod penceresini KAPATMAYIN.\n\n" +
            "6) Ekranı yukarıdan aşağı çekin. Kanatix bildiriminde \"Kodu gir\"e basıp 6 haneli kodu yazın.", 14f, R.color.yazi)

        dugme("Geliştirici seçeneklerini aç") {
            try { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
            catch (_: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
        dugme("Eşleştirmeyi başlat", ana = true) {
            // Kod bildirimden girilir: bildirim izni yoksa bildirim hiç görünmez (v1.5.2'de yaşandı)
            if (!androidx.core.app.NotificationManagerCompat.from(this).areNotificationsEnabled()) {
                MaterialAlertDialogBuilder(this)
                    .setTitle("Bildirim izni gerekli")
                    .setMessage("Eşleştirme kodu bildirimden girilir. Kanatix Kayıt'ın bildirimleri kapalı olduğu için bildirim görünmez. Açılan ekranda bildirimlere izin verin, sonra tekrar \"Eşleştirmeyi başlat\"a basın.")
                    .setPositiveButton("Bildirim ayarını aç") { _, _ ->
                        startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                    }
                    .setNegativeButton("Vazgeç", null).show()
                return@dugme
            }
            EslestirmeServisi.baslat(this)
            Toast.makeText(this, "Şimdi Kablosuz hata ayıklama › Eşleştirme kodu ile cihazı eşle", Toast.LENGTH_LONG).show()
            try { startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) } catch (_: Exception) { }
        }

        baslik("Kaydedicinin kapanmaması için (Xiaomi)")
        yazi("Uygulama bilgisi › \"Otomatik başlatma\"yı açın ve Pil tasarrufu › \"Kısıtlama yok\" seçin. " +
            "Telefon yeniden başlayınca kaydedici Wi-Fi gelince kendiliğinden açılır.", 14f, R.color.yazi)
        dugme("Uygulama bilgisini aç") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }

        baslik("İşlemler")
        dugme("Yeniden başlat") { arkada("Başlatılıyor…") { Canlandirici.dene(this, bildir = false) ?: "Arama kaydedici çalışıyor ✓" } }
        dugme("Bekleyen kayıtları şimdi al") {
            arkada("Alınıyor…") {
                val s = AramaKaydi.hepsiniAl(this)
                AramaKaydi.sonHata ?: if (s.isEmpty()) "Bekleyen kayıt yok" else "${s.size} görüşme kaydedildi"
            }
        }
        dugme("Tanı raporu (sorun olursa gönderin)") { taniRaporu() }
        dugme("Görüşmelerim") {
            startActivity(Intent(this, KayitlarActivity::class.java).putExtra(KayitlarActivity.EKSTRA_GORUSME, true))
        }
        dugme("Dosya adına kişi adı yazılsın (izin ver)") {
            izinIstegi.launch(arrayOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS))
        }
        dugme("Arama kaydediciyi kapat") {
            MaterialAlertDialogBuilder(this)
                .setTitle("Arama kaydedici kapatılsın mı?")
                .setMessage("Görüşmeler artık kaydedilmez. Güvenlik için sonra Geliştirici seçeneklerinde hata ayıklamayı kapatabilirsiniz.")
                .setPositiveButton("Kapat") { _, _ ->
                    arkada("Kapatılıyor…") {
                        Kabuk.kapat(this); Adb.kes(this); Adb.eslestiIsaretle(this, false)
                        "Arama kaydedici kapatıldı"
                    }
                }
                .setNegativeButton("Vazgeç", null).show()
        }

        if (intent?.getBooleanExtra(USB_DUZELT, false) == true) {
            arkada("USB ayarı düzeltiliyor…") { Canlandirici.usbDuzelt(this) }
        }

        yazi("\nGörüşme kaydı yöntemi açık kaynak JemRec uygulamasından alınmıştır (Apache 2.0 lisansı).", 11f, R.color.soluk)
    }

    override fun onResume() {
        super.onResume()
        if (com.kanatix.kayit.Guncellemeler.engelle(this)) return
        durumYenile()
    }

    private fun durumYenile() {
        Thread {
            val calisiyor = Kabuk.calisiyorMu() && Kabuk.dogrulanmisMi(this)
            val eslesmis = Adb.eslesmisMi(this)
            runOnUiThread {
                durumYazi.text = when {
                    calisiyor -> "Durum: Çalışıyor ✓ — görüşmeler kaydediliyor"
                    eslesmis -> "Durum: Kapalı — Wi-Fi açıkken \"Yeniden başlat\"a basın"
                    else -> "Durum: Kurulmadı — aşağıdaki adımları izleyin"
                }
                durumYazi.setTextColor(ContextCompat.getColor(this, if (calisiyor) R.color.altin else R.color.kirmizi))
            }
        }.start()
    }

    private fun taniRaporu() {
        durumYazi.text = "Rapor hazırlanıyor… (15 sn kadar sürebilir)"
        Thread {
            val ping = Kabuk.calisiyorMu()
            val dogru = ping && Kabuk.dogrulanmisMi(this)
            val izin = ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_SECURE_SETTINGS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            val wifiAdb = try { Settings.Global.getInt(contentResolver, "adb_wifi_enabled", -1) } catch (_: Exception) { -2 }
            val baglanti = try { Adb.baglan(this) } catch (_: Exception) { false }
            val rapor = buildString {
                appendLine("KANATIX KAYIT TANI RAPORU")
                appendLine("Sürüm: ${com.kanatix.kayit.BuildConfig.VERSION_NAME} (${com.kanatix.kayit.BuildConfig.VERSION_CODE})")
                appendLine("Android: ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT}), ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
                appendLine("Eşleşmiş: ${Adb.eslesmisMi(this@AramaKurulumActivity)}")
                appendLine("Kaydedici cevap veriyor: $ping, kimlik doğru: $dogru")
                appendLine("Ayar yazma izni: $izin, kablosuz hata ayıklama ayarı: $wifiAdb")
                appendLine("Hata ayıklama bağlantısı: $baglanti (${Adb.sonBaglantiOzeti})")
                appendLine()
                appendLine("--- Uygulama günlüğü ---")
                appendLine(Gunluk.hepsi())
                appendLine()
                appendLine("--- Kaydedici günlüğü ---")
                appendLine(if (baglanti) Kabuk.kayitciGunlugu(this@AramaKurulumActivity) else "(bağlantı yok)")
            }
            runOnUiThread {
                durumYenile()
                val pano = getSystemService(android.content.ClipboardManager::class.java)
                pano.setPrimaryClip(android.content.ClipData.newPlainText("Kanatix tanı raporu", rapor))
                Toast.makeText(this, "Rapor kopyalandı. Sohbete yapıştırabilir ya da paylaşabilirsiniz.", Toast.LENGTH_LONG).show()
                startActivity(Intent.createChooser(
                    Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, rapor),
                    "Tanı raporunu paylaş"
                ))
            }
        }.start()
    }

    private fun arkada(bekleme: String, is_: () -> String) {
        durumYazi.text = bekleme
        Thread {
            val sonuc = try { is_() } catch (e: Exception) { "Hata: ${e.message}" }
            runOnUiThread {
                Toast.makeText(this, sonuc, Toast.LENGTH_LONG).show()
                durumYenile()
            }
        }.start()
    }

    private fun yazi(metin: String, boyut: Float, renk: Int, kalin: Boolean = false): TextView =
        TextView(this).apply {
            text = metin; textSize = boyut
            setTextColor(ContextCompat.getColor(this@AramaKurulumActivity, renk))
            if (kalin) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(4))
            kok.addView(this)
        }

    private fun baslik(metin: String) {
        yazi(metin, 17f, R.color.altin, kalin = true).setPadding(0, dp(18), 0, dp(6))
    }

    private fun dugme(metin: String, ana: Boolean = false, tik: () -> Unit) {
        val d = if (ana) MaterialButton(this) else MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
        d.text = metin
        d.gravity = Gravity.CENTER
        d.setOnClickListener { tik() }
        if (ana) d.setBackgroundColor(ContextCompat.getColor(this, R.color.kirmizi))
        kok.addView(d, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(54)).apply { topMargin = dp(8) })
        d.visibility = View.VISIBLE
    }
}
