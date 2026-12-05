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

    private lateinit var ayar: Ayarlar
    private lateinit var kayitDugmesi: MaterialButton
    private lateinit var durumYazi: TextView
    private val ana = Handler(Looper.getMainLooper())
    private lateinit var guncelleyici: Guncelleyici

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
            } else {
                izinleriIste()
            }
        }
        findViewById<MaterialButton>(R.id.kayitlarDugmesi).setOnClickListener {
            startActivity(Intent(this, KayitlarActivity::class.java))
        }

        guncelleyici = Guncelleyici(this)
        guncelleyici.kontrolEt()
    }

    override fun onResume() {
        super.onResume()
        durumuGuncelle()
        guncelleyici.devamEt()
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

    private fun izinVar(izin: String) =
        ContextCompat.checkSelfPermission(this, izin) == PackageManager.PERMISSION_GRANTED

    private fun izinleriIste() {
        val liste = mutableListOf(Manifest.permission.RECORD_AUDIO)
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
