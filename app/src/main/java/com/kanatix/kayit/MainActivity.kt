package com.kanatix.kayit

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.RadioGroup
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    companion object {
        const val EKSTRA_HEMEN_BASLA = "hemenBasla"
    }

    private lateinit var ayar: Ayarlar
    private lateinit var kayitDugmesi: MaterialButton
    private lateinit var durumYazi: TextView
    private val ana = Handler(Looper.getMainLooper())

    private val izinIstegi = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        katmanIzniniKontrolEt()
    }

    private val ekranIzni = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { s ->
        val veri = s.data
        if (s.resultCode == Activity.RESULT_OK && veri != null) {
            kayitServisiniBaslat(s.resultCode, veri)
            durumYazi.text = "Kayıt başlıyor…"
            ana.postDelayed({ moveTaskToBack(true) }, 400)
        } else {
            durumYazi.text = "Ekran kaydı izni verilmedi"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        kenarBosluklari()
        ayar = Ayarlar(this)
        kayitDugmesi = findViewById(R.id.kayitDugmesi)
        durumYazi = findViewById(R.id.durumYazi)
        findViewById<TextView>(R.id.surumYazi).text = "v" + BuildConfig.VERSION_NAME

        ayarlariBagla()

        kayitDugmesi.setOnClickListener {
            if (KayitServisi.calisiyorMu) {
                startService(Intent(this, KayitServisi::class.java).setAction(KayitServisi.EYLEM_DURDUR))
                durumYazi.text = "Kayıt kaydediliyor…"
                ana.postDelayed({ durumuGuncelle() }, 1500)
            } else if (!ErisimServisi.acikMi(this) && !getSharedPreferences("ayarlar", MODE_PRIVATE).getBoolean("erisimSoruldu", false)) {
                getSharedPreferences("ayarlar", MODE_PRIVATE).edit().putBoolean("erisimSoruldu", true).apply()
                MaterialAlertDialogBuilder(this)
                    .setTitle("Görüşmede sesiniz kaydedilsin mi?")
                    .setMessage("Ekran kaydı sırasında WhatsApp veya telefon görüşmesi yaparsanız sesinizin kayda girmesi için bir kerelik izin gerekir.")
                    .setPositiveButton("Kur") { _, _ -> erisimRehberi() }
                    .setNegativeButton("Şimdi değil") { _, _ -> izinleriIste() }
                    .show()
            } else {
                izinleriIste()
            }
        }
        findViewById<MaterialButton>(R.id.aramaDugmesi).setOnClickListener {
            startActivity(Intent(this, com.kanatix.kayit.arama.AramaKurulumActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.kayitlarDugmesi).setOnClickListener {
            startActivity(Intent(this, KayitlarActivity::class.java))
        }

        Guncellemeler.planla(this)
        com.kanatix.kayit.arama.Canlandirici.planla(this)
        hemenBaslaKontrol(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        hemenBaslaKontrol(intent)
    }

    /** Kontrol merkezi kutucuğundan gelindiyse kaydı hemen başlatır. */
    private fun hemenBaslaKontrol(i: Intent?) {
        if (i?.getBooleanExtra(EKSTRA_HEMEN_BASLA, false) == true && !KayitServisi.calisiyorMu && !Guncellemeler.eskiMi(this)) {
            i.removeExtra(EKSTRA_HEMEN_BASLA)
            izinleriIste()
        }
    }

    override fun onResume() {
        super.onResume()
        if (Guncellemeler.engelle(this)) return
        Guncellemeler.arkadaKontrol(this)
        durumuGuncelle()
        aramaDurumu()
    }

    private fun aramaDurumu() {
        val yazi = findViewById<TextView>(R.id.aramaDurumYazi)
        Thread {
            val ctx = applicationContext
            var calisiyor = com.kanatix.kayit.arama.Kabuk.calisiyorMu() &&
                com.kanatix.kayit.arama.Kabuk.dogrulanmisMi(ctx)
            val eslesmis = com.kanatix.kayit.arama.Adb.eslesmisMi(ctx)
            if (!calisiyor && eslesmis) {
                runOnUiThread { yazi.text = "Arama kaydedici başlatılıyor…" }
                calisiyor = com.kanatix.kayit.arama.Canlandirici.dene(ctx, bildir = true) == null
            } else if (calisiyor) {
                try { com.kanatix.kayit.arama.AramaKaydi.hepsiniAl(ctx) } catch (_: Exception) { }
            }
            runOnUiThread {
                yazi.text = when {
                    calisiyor -> "Arama kaydedici: çalışıyor ✓"
                    eslesmis -> "⚠ Arama kaydedici KAPALI — görüşmeler kaydedilmiyor. Dokunun."
                    else -> "Arama kaydedici: kurulmadı"
                }
                yazi.setTextColor(androidx.core.content.ContextCompat.getColor(this,
                    if (calisiyor) R.color.soluk else if (eslesmis) R.color.kirmizi else R.color.soluk))
                yazi.setOnClickListener {
                    startActivity(Intent(this, com.kanatix.kayit.arama.AramaKurulumActivity::class.java))
                }
            }
        }.start()
    }

    private fun durumuGuncelle() {
        if (KayitServisi.calisiyorMu) {
            kayitDugmesi.text = "KAYDI DURDUR"
            kayitDugmesi.setIconResource(R.drawable.ic_durdur)
            durumYazi.text = "Kayıt sürüyor"
        } else {
            kayitDugmesi.text = "KAYDI BAŞLAT"
            kayitDugmesi.setIconResource(R.drawable.ic_kayit)
            durumYazi.text = "Hazır"
        }
    }

    private fun ayarlariBagla() {
        val coz = findViewById<RadioGroup>(R.id.cozunurlukGrup)
        coz.check(if (ayar.cozunurluk >= 1080) R.id.coz1080 else R.id.coz720)
        coz.setOnCheckedChangeListener { _, id -> ayar.cozunurluk = if (id == R.id.coz1080) 1080 else 720 }

        val fps = findViewById<RadioGroup>(R.id.fpsGrup)
        fps.check(if (ayar.fps >= 60) R.id.fps60 else R.id.fps30)
        fps.setOnCheckedChangeListener { _, id -> ayar.fps = if (id == R.id.fps60) 60 else 30 }

        val yon = findViewById<RadioGroup>(R.id.yonGrup)
        yon.check(if (ayar.yatay) R.id.yonYatay else R.id.yonDikey)
        yon.setOnCheckedChangeListener { _, id -> ayar.yatay = id == R.id.yonYatay }

        val kamera = findViewById<MaterialSwitch>(R.id.kameraAnahtar)
        kamera.isChecked = ayar.kamera
        kamera.setOnCheckedChangeListener { _, acik -> ayar.kamera = acik }
    }

    private fun erisimRehberi() {
        MaterialAlertDialogBuilder(this)
            .setTitle("Görüşme modu kurulumu (bir kere)")
            .setMessage(
                "Android, görüşme sırasında mikrofonu sadece erişilebilirlik izni olan uygulamalara verir.\n\n" +
                    "1) \"Uygulama ayarları\"na basın. Sağ üstteki ⋮ menüsünden \"Kısıtlı ayarlara izin ver\" seçeneğini seçin (yoksa bu adımı geçin).\n\n" +
                    "2) Geri dönüp \"Erişilebilirlik\"e basın. \"Yüklü uygulamalar\" (veya İndirilen uygulamalar) içinde " +
                    "\"Kanatix Kayıt – Görüşme modu\"nu açın.\n\n" +
                    "3) Uygulamaya dönüp KAYDI BAŞLAT'a basın.\n\n" +
                    "Not: Karşı tarafın sesi için görüşmede hoparlörü açın."
            )
            .setPositiveButton("Erişilebilirlik") { _, _ ->
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            .setNeutralButton("Uygulama ayarları") { _, _ ->
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun izinVar(izin: String) =
        ContextCompat.checkSelfPermission(this, izin) == PackageManager.PERMISSION_GRANTED

    private fun izinleriIste() {
        val liste = mutableListOf<String>()
        liste += Manifest.permission.RECORD_AUDIO
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) liste += Manifest.permission.POST_NOTIFICATIONS
        if (ayar.kamera) liste += Manifest.permission.CAMERA
        val eksik = liste.filter { !izinVar(it) }
        if (eksik.isEmpty()) katmanIzniniKontrolEt() else izinIstegi.launch(eksik.toTypedArray())
    }

    private fun katmanIzniniKontrolEt() {
        if (Settings.canDrawOverlays(this)) { ekranIzniIste(); return }
        MaterialAlertDialogBuilder(this)
            .setTitle("Yüzen düğme izni")
            .setMessage(
                "Kayıt sırasında ekranda duraklat/durdur düğmesi" +
                    (if (ayar.kamera) " ve ön kamera penceresi" else "") +
                    " göstermek için \"Diğer uygulamaların üzerinde göster\" iznini açın.\n\n" +
                    "İzni açtıktan sonra geri dönüp tekrar KAYDI BAŞLAT'a basın."
            )
            .setPositiveButton("İzin ver") { _, _ ->
                startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                )
            }
            .setNegativeButton("Düğmesiz devam et") { _, _ -> ekranIzniIste() }
            .show()
    }

    private fun ekranIzniIste() {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        ekranIzni.launch(mpm.createScreenCaptureIntent())
    }
}
