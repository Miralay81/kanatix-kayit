package com.kanatix.kayit

import android.app.Activity
import android.content.ContentValues
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.MediaItem
import androidx.media3.effect.Crop
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.RangeSlider
import java.io.File

/** Video düzenleme: baştan/sondan kesme ve görüntü kenarlarını kırpma. Sonuç yeni dosya. */
class DuzenleActivity : AppCompatActivity() {

    private lateinit var video: VideoView
    private lateinit var cerceve: KirpmaCercevesi
    private lateinit var aralik: RangeSlider
    private lateinit var sureYazi: TextView
    private lateinit var oynat: ImageButton
    private lateinit var uri: Uri
    private var ad = ""
    private var sureMs = 0L
    private val ana = Handler(Looper.getMainLooper())
    private var transformer: Transformer? = null

    private val izleyici = object : Runnable {
        override fun run() {
            if (video.isPlaying) {
                val son = (aralik.values[1] * 1000).toLong()
                if (video.currentPosition >= son) { video.pause(); oynatSimgesi() }
                ana.postDelayed(this, 100)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_duzenle)
        kenarBosluklari()
        uri = intent.data ?: run { finish(); return }
        ad = intent.getStringExtra(OynaticiActivity.EKSTRA_AD) ?: Zaman.dosyaAdi()

        video = findViewById(R.id.video)
        cerceve = findViewById(R.id.cerceve)
        aralik = findViewById(R.id.aralik)
        sureYazi = findViewById(R.id.sureYazi)
        oynat = findViewById(R.id.oynatDugme)

        findViewById<ImageButton>(R.id.geriDugme).setOnClickListener { finish() }
        findViewById<MaterialButton>(R.id.sifirlaDugme).setOnClickListener {
            cerceve.sifirla()
            if (sureMs > 0) aralik.values = listOf(0f, sureMs / 1000f)
            sureYazisi()
        }
        findViewById<MaterialButton>(R.id.kaydetDugme).setOnClickListener { kaydet() }
        oynat.setOnClickListener {
            if (video.isPlaying) { video.pause() } else {
                val bas = (aralik.values[0] * 1000).toInt()
                val son = (aralik.values[1] * 1000).toInt()
                if (video.currentPosition < bas || video.currentPosition >= son - 200) video.seekTo(bas)
                video.start(); ana.post(izleyici)
            }
            oynatSimgesi()
        }

        video.setVideoURI(uri)
        video.setOnPreparedListener { mp ->
            sureMs = mp.duration.toLong()
            val toplam = (sureMs / 1000f).coerceAtLeast(0.2f)
            aralik.valueFrom = 0f
            aralik.valueTo = toplam
            aralik.values = listOf(0f, toplam)
            aralik.setMinSeparationValue(minOf(0.5f, toplam / 2))
            sureYazisi()
            video.seekTo(1)
            video.post { cerceveyiHizala() }
        }
        video.setOnCompletionListener { oynatSimgesi() }
        video.setOnErrorListener { _, _, _ ->
            Toast.makeText(this, "Video açılamadı", Toast.LENGTH_LONG).show(); true
        }
        aralik.addOnChangeListener { _, deger, kullanici ->
            if (kullanici) {
                video.pause(); oynatSimgesi()
                video.seekTo((deger * 1000).toInt())
                sureYazisi()
            }
        }
    }

    private fun cerceveyiHizala() {
        cerceve.layoutParams = FrameLayout.LayoutParams(video.width, video.height, Gravity.CENTER)
        cerceve.requestLayout()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        video.post { cerceveyiHizala() }
    }

    private fun oynatSimgesi() {
        oynat.setImageResource(if (video.isPlaying) R.drawable.ic_duraklat else R.drawable.ic_devam)
    }

    private fun sureYazisi() {
        val bas = (aralik.values[0] * 1000).toLong()
        val son = (aralik.values[1] * 1000).toLong()
        sureYazi.text = "${Zaman.sure(bas)}  —  ${Zaman.sure(son)}    (süre ${Zaman.sure(son - bas)})"
    }

    override fun onResume() {
        super.onResume()
        Guncellemeler.engelle(this)
    }

    override fun onPause() {
        super.onPause()
        video.pause(); oynatSimgesi()
    }

    override fun onDestroy() {
        transformer?.cancel()
        super.onDestroy()
    }

    private fun kaydet() {
        if (sureMs <= 0) return
        video.pause(); oynatSimgesi()
        val bas = (aralik.values[0] * 1000).toLong()
        val son = (aralik.values[1] * 1000).toLong()
        val kesildi = bas > 50 || son < sureMs - 50
        if (!kesildi && !cerceve.kirpildiMi()) {
            Toast.makeText(this, "Hiçbir değişiklik yapılmadı", Toast.LENGTH_SHORT).show()
            return
        }

        val ogeYapici = MediaItem.Builder().setUri(uri)
        if (kesildi) {
            ogeYapici.setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(bas)
                    .setEndPositionMs(son)
                    .build()
            )
        }
        val duzenli = EditedMediaItem.Builder(ogeYapici.build())
        if (cerceve.kirpildiMi()) {
            // Görüntü koordinatı: -1 (sol/alt) .. 1 (sağ/üst)
            val kirp = Crop(
                cerceve.sol * 2 - 1, cerceve.sag * 2 - 1,
                1 - cerceve.alt * 2, 1 - cerceve.ust * 2
            )
            duzenli.setEffects(Effects(emptyList(), listOf(kirp)))
        }

        val gecici = File(cacheDir, "duzenleme.mp4").also { it.delete() }
        val pencere = ilerlemePenceresi()
        val t = Transformer.Builder(this)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, sonuc: ExportResult) {
                    Thread {
                        val yeniAd = galeriyeKaydet(gecici)
                        gecici.delete()
                        runOnUiThread {
                            pencere.dismiss()
                            if (yeniAd != null) {
                                Toast.makeText(this@DuzenleActivity, "Kaydedildi: $yeniAd", Toast.LENGTH_LONG).show()
                                setResult(Activity.RESULT_OK)
                                finish()
                            } else {
                                Toast.makeText(this@DuzenleActivity, "Kaydedilemedi", Toast.LENGTH_LONG).show()
                            }
                        }
                    }.start()
                }

                override fun onError(composition: Composition, sonuc: ExportResult, hata: ExportException) {
                    pencere.dismiss()
                    gecici.delete()
                    MaterialAlertDialogBuilder(this@DuzenleActivity)
                        .setTitle("Düzenleme yapılamadı")
                        .setMessage("Hata kodu: ${hata.errorCode}\n${hata.message ?: ""}")
                        .setPositiveButton("Tamam", null)
                        .show()
                }
            })
            .build()
        transformer = t
        t.start(duzenli.build(), gecici.absolutePath)

        val tutucu = ProgressHolder()
        ana.post(object : Runnable {
            override fun run() {
                if (!pencere.isShowing) return
                if (t.getProgress(tutucu) == Transformer.PROGRESS_STATE_AVAILABLE) {
                    pencere.findViewById<ProgressBar>(android.R.id.progress)?.progress = tutucu.progress
                    pencere.findViewById<TextView>(android.R.id.message)?.text = "Hazırlanıyor… %${tutucu.progress}"
                }
                ana.postDelayed(this, 300)
            }
        })
    }

    private fun ilerlemePenceresi(): AlertDialog {
        val d = (16 * resources.displayMetrics.density).toInt()
        val kutu = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(d * 2, d, d * 2, 0) }
        val yazi = TextView(this).apply { id = android.R.id.message; text = "Hazırlanıyor… %0" }
        val cubuk = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { id = android.R.id.progress; max = 100 }
        kutu.addView(yazi); kutu.addView(cubuk)
        return MaterialAlertDialogBuilder(this)
            .setTitle("Video kaydediliyor")
            .setView(kutu)
            .setCancelable(false)
            .setNegativeButton("Vazgeç") { _, _ -> transformer?.cancel() }
            .show()
    }

    private fun galeriyeKaydet(dosya: File): String? {
        if (!dosya.exists() || dosya.length() == 0L) return null
        val taban = ad.removeSuffix(".mp4").removeSuffix("-duzenlendi")
        val yeniAd = "$taban-duzenlendi.mp4"
        val cr = contentResolver
        val hedef = cr.insert(
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, yeniAd)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, KLASOR)
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        ) ?: return null
        return try {
            cr.openOutputStream(hedef)!!.use { o -> dosya.inputStream().use { it.copyTo(o) } }
            cr.update(hedef, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            yeniAd
        } catch (_: Exception) {
            cr.delete(hedef, null, null); null
        }
    }
}
