package com.kanatix.kayit

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.kanatix.kayit.arama.AramaServisi
import com.kanatix.kayit.arama.Birlestirici

/**
 * Ekranda görünmeyen ara ekran: bildirimden "Ses + görüntü" denince
 * görüşme sesini başlatır ve Android'in ekran kaydı onayını açar.
 */
class EkranIzniActivity : AppCompatActivity() {

    companion object {
        const val EKSTRA_GORUSME = "gorusme"
    }

    private val onay = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { s ->
        val veri = s.data
        if (s.resultCode == Activity.RESULT_OK && veri != null) {
            kayitServisiniBaslat(s.resultCode, veri, gorusme = true)
        } else {
            Toast.makeText(this, "Ekran kaydı başlatılmadı, sadece ses kaydediliyor", Toast.LENGTH_LONG).show()
        }
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Guncellemeler.engelle(this)) return
        // Önce görüşme sesi (kaydedici), sonra görüntü
        try {
            startForegroundService(
                Intent(this, AramaServisi::class.java).setAction(AramaServisi.KAYDET)
                    .putExtra(AramaServisi.GORUNTU_BEKLIYOR, true)
            )
        } catch (_: Exception) { }
        getSharedPreferences("arama", MODE_PRIVATE).edit().remove(Birlestirici.VIDEO_URI).apply()
        if (savedInstanceState == null) {
            onay.launch(getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
        }
    }
}
