package com.kanatix.kayit

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.MediaController
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Uygulama içi video oynatıcı: izle, paylaş, sil. */
class OynaticiActivity : AppCompatActivity() {

    companion object {
        const val EKSTRA_AD = "ad"
    }

    private lateinit var video: VideoView
    private var konum = 0

    private val silmeOnayi = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { s ->
        if (s.resultCode == Activity.RESULT_OK) silindi()
    }

    private val duzenleyici = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { s ->
        if (s.resultCode == Activity.RESULT_OK) setResult(Activity.RESULT_OK)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_oynatici)
        kenarBosluklari()
        val uri = intent.data ?: run { finish(); return }
        val ad = intent.getStringExtra(EKSTRA_AD) ?: ""

        video = findViewById(R.id.video)
        val ustCubuk = findViewById<View>(R.id.ustCubuk)
        findViewById<TextView>(R.id.baslikYazi).text = ad
        findViewById<ImageButton>(R.id.geriDugme).setOnClickListener { finish() }
        findViewById<ImageButton>(R.id.paylasDugme).setOnClickListener { KayitIslemleri.paylas(this, uri) }
        val duzenle = findViewById<ImageButton>(R.id.duzenleDugme)
        if (uri.toString().contains("/audio/")) duzenle.visibility = View.GONE
        duzenle.setOnClickListener {
            video.pause()
            duzenleyici.launch(Intent(this, DuzenleActivity::class.java).setData(uri).putExtra(EKSTRA_AD, ad))
        }
        findViewById<ImageButton>(R.id.silDugme).setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) sil(uri)
            else MaterialAlertDialogBuilder(this)
                .setTitle("Kayıt silinsin mi?")
                .setMessage(ad)
                .setPositiveButton("Sil") { _, _ -> sil(uri) }
                .setNegativeButton("Vazgeç", null)
                .show()
        }

        val kontrol = MediaController(this)
        kontrol.setAnchorView(video)
        video.setMediaController(kontrol)
        video.setVideoURI(uri)
        video.setOnPreparedListener {
            if (konum > 0) video.seekTo(konum)
            video.start()
            kontrol.show(3000)
        }
        video.setOnErrorListener { _, _, _ ->
            Toast.makeText(this, "Video oynatılamadı", Toast.LENGTH_LONG).show()
            true
        }
        findViewById<View>(R.id.oynaticiKok).setOnClickListener {
            ustCubuk.visibility = if (ustCubuk.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            kontrol.show(3000)
        }
        savedInstanceState?.let { konum = it.getInt("konum", 0) }
    }

    override fun onResume() {
        super.onResume()
        Guncellemeler.engelle(this)
    }

    override fun onPause() {
        super.onPause()
        if (::video.isInitialized) { konum = video.currentPosition; video.pause() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("konum", konum)
    }

    private fun sil(uri: android.net.Uri) {
        try {
            val onay = KayitIslemleri.sil(this, uri)
            if (onay != null) silmeOnayi.launch(IntentSenderRequest.Builder(onay).build()) else silindi()
        } catch (e: Exception) {
            Toast.makeText(this, "Silinemedi: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun silindi() {
        Toast.makeText(this, "Kayıt silindi", Toast.LENGTH_SHORT).show()
        setResult(Activity.RESULT_OK)
        finish()
    }
}
