package com.kanatix.kayit.arama

import android.content.ContentValues
import android.content.Context
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.kanatix.kayit.KLASOR
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Görüntülü görüşme: ekran kaydının görüntüsü + kaydedicinin iki taraflı sesi -> tek video. */
object Birlestirici {
    private const val ETIKET = "KanatixBirlestir"
    const val VIDEO_URI = "gorusmeVideoUri"
    const val VIDEO_BAS = "gorusmeVideoBas"
    const val VIDEO_AD = "gorusmeVideoAd"

    /** Birleştirilmiş videoyu Galeri'ye koyar. Olmazsa null (ayrı dosyalar kalır). */
    fun gorusmeVideosu(ctx: Context, ses: AramaKaydi.Sonuc): AramaKaydi.Sonuc? {
        val p = ctx.getSharedPreferences("arama", Context.MODE_PRIVATE)
        val videoUri = p.getString(VIDEO_URI, null)?.let { Uri.parse(it) } ?: return null
        val videoBas = p.getLong(VIDEO_BAS, 0L)
        val videoAd = p.getString(VIDEO_AD, "") ?: ""
        p.edit().remove(VIDEO_URI).apply()

        val cikis = File(ctx.cacheDir, "gorusme-birlesik.mp4").also { it.delete() }
        val kayma = (videoBas - ses.baslangic).coerceAtLeast(0L)
        val bitti = CountDownLatch(1)
        var basarili = false
        val is_ = HandlerThread("kanatix-birlestir").also { it.start() }
        Handler(is_.looper).post {
            try {
                val goruntu = EditedMediaItem.Builder(MediaItem.fromUri(videoUri)).setRemoveAudio(true).build()
                val sesOge = EditedMediaItem.Builder(
                    MediaItem.Builder().setUri(ses.uri)
                        .setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder().setStartPositionMs(kayma).build()
                        ).build()
                ).build()
                val kompozisyon = Composition.Builder(
                    listOf(EditedMediaItemSequence(listOf(goruntu)), EditedMediaItemSequence(listOf(sesOge)))
                ).build()
                Transformer.Builder(ctx)
                    .setLooper(is_.looper)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, sonuc: ExportResult) {
                            basarili = true; bitti.countDown()
                        }
                        override fun onError(composition: Composition, sonuc: ExportResult, hata: ExportException) {
                            Log.w(ETIKET, "Birleştirilemedi", hata); bitti.countDown()
                        }
                    })
                    .build()
                    .start(kompozisyon, cikis.absolutePath)
            } catch (e: Exception) {
                Log.w(ETIKET, "Birleştirme başlamadı", e); bitti.countDown()
            }
        }
        bitti.await(15, TimeUnit.MINUTES)
        is_.quitSafely()
        if (!basarili || !cikis.exists() || cikis.length() == 0L) return null

        val ad = ses.ad.removeSuffix(".m4a").removeSuffix(".ogg") + "-goruntulu.mp4"
        val cr = ctx.contentResolver
        val hedef = cr.insert(
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, ad)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, KLASOR)
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        ) ?: return null
        return try {
            cr.openOutputStream(hedef)!!.use { o -> cikis.inputStream().use { it.copyTo(o) } }
            cr.update(hedef, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            // Sessiz ekran kaydı artık gereksiz
            try { cr.delete(videoUri, null, null) } catch (_: Exception) { Log.i(ETIKET, "$videoAd silinemedi") }
            AramaKaydi.Sonuc(ad, hedef, ses.baslangic)
        } catch (e: Exception) {
            cr.delete(hedef, null, null); null
        } finally {
            cikis.delete()
        }
    }
}

/** Görüşme sırasında kamera açık mı (görüntülü görüşme)? */
object Kamera {
    fun kullaniliyorMu(ctx: Context): Boolean {
        return try {
            val cm = ctx.getSystemService(CameraManager::class.java)
            val kapali = java.util.Collections.synchronizedSet(HashSet<String>())
            val is_ = HandlerThread("kanatix-kamera").also { it.start() }
            val cb = object : CameraManager.AvailabilityCallback() {
                override fun onCameraUnavailable(cameraId: String) { kapali += cameraId }
                override fun onCameraAvailable(cameraId: String) { kapali -= cameraId }
            }
            cm.registerAvailabilityCallback(cb, Handler(is_.looper))
            Thread.sleep(500)
            cm.unregisterAvailabilityCallback(cb)
            is_.quitSafely()
            kapali.isNotEmpty()
        } catch (_: Exception) { false }
    }
}
