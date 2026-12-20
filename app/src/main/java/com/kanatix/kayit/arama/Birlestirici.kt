package com.kanatix.kayit.arama

import android.content.ContentValues
import android.content.Context
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.util.Log
import com.kanatix.kayit.KLASOR
import java.io.File

/** Görüntülü görüşme: ekran kaydının görüntüsü + kaydedicinin iki taraflı sesi -> tek video. */
object Birlestirici {
    private const val ETIKET = "KanatixBirlestir"
    const val VIDEO_URI = "gorusmeVideoUri"
    const val VIDEO_BAS = "gorusmeVideoBas"
    const val VIDEO_AD = "gorusmeVideoAd"

    const val VIDEO_MONO = "gorusmeVideoMono"

    /**
     * Birleştirilmiş videoyu Galeri'ye koyar. Olmazsa null (ayrı dosyalar kalır).
     *
     * Hiza: kaydedici ses paketlerini, ekran kaydı da kareleri aynı tekdüze saatle (System.nanoTime)
     * damgalar. Ses, ilk karenin zamanına göre tam o farkla yerleştirilir; duvar saati, dosya adındaki
     * zaman ve yeniden kodlama (Transformer) kullanılmaz: görüntü örnekleri olduğu gibi kopyalanır.
     * (2026-12-20: duvar saati + Transformer ile ses dudaktan sonra geliyordu.)
     */
    fun gorusmeVideosu(ctx: Context, ses: AramaKaydi.Sonuc): AramaKaydi.Sonuc? {
        val p = ctx.getSharedPreferences("arama", Context.MODE_PRIVATE)
        val videoUri = p.getString(VIDEO_URI, null)?.let { Uri.parse(it) } ?: return null
        val videoBas = p.getLong(VIDEO_BAS, 0L)
        val videoMono = p.getLong(VIDEO_MONO, 0L)
        val videoAd = p.getString(VIDEO_AD, "") ?: ""
        p.edit().remove(VIDEO_URI).remove(VIDEO_MONO).apply()

        // Sesin görüntüye göre konumu (µs): + ise ses ilk kareden sonra başlıyor
        val sesKonumUs = if (videoMono > 0 && ses.monoUs > 0) ses.monoUs - videoMono
            else (ses.baslangic - videoBas) * 1000
        Gunluk.yaz("Birleştirme: ses konumu ${sesKonumUs / 1000} ms (" +
            (if (videoMono > 0 && ses.monoUs > 0) "ortak saat" else "duvar saati") + ")")

        val cikis = File(ctx.cacheDir, "gorusme-birlesik.mp4").also { it.delete() }
        val basarili = try { yenidenPaketle(ctx, videoUri, ses.uri, sesKonumUs, cikis) } catch (e: Exception) {
            Log.w(ETIKET, "Birleştirilemedi", e); Gunluk.yaz("Birleştirilemedi: ${e.message}"); false
        }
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
    private fun yenidenPaketle(ctx: Context, videoUri: Uri, sesUri: Uri, sesKonumUs: Long, cikis: File): Boolean {
        val vx = android.media.MediaExtractor().apply { setDataSource(ctx, videoUri, null) }
        val ax = android.media.MediaExtractor().apply { setDataSource(ctx, sesUri, null) }
        var muxer: android.media.MediaMuxer? = null
        try {
            fun iz(x: android.media.MediaExtractor, tur: String): Int {
                for (i in 0 until x.trackCount) {
                    if (x.getTrackFormat(i).getString(android.media.MediaFormat.KEY_MIME)?.startsWith(tur) == true) return i
                }
                return -1
            }
            val vi = iz(vx, "video/"); val ai = iz(ax, "audio/")
            if (vi < 0 || ai < 0) return false
            vx.selectTrack(vi); ax.selectTrack(ai)
            val vf = vx.getTrackFormat(vi); val af = ax.getTrackFormat(ai)
            val m = android.media.MediaMuxer(cikis.absolutePath, android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = m
            if (vf.containsKey("rotation-degrees")) m.setOrientationHint(vf.getInteger("rotation-degrees"))
            val vIz = m.addTrack(vf); val aIz = m.addTrack(af)
            m.start()
            val tampon = java.nio.ByteBuffer.allocate(8 * 1024 * 1024)
            val bilgi = android.media.MediaCodec.BufferInfo()
            var v0 = -1L
            var vBitti = false; var aBitti = false
            var vZaman = vx.sampleTime; var aZaman = ax.sampleTime
            // Zamana göre sırayla (iç içe) yaz
            while (!vBitti || !aBitti) {
                if (vZaman < 0) vBitti = true
                if (aZaman < 0) aBitti = true
                if (vBitti && aBitti) break
                if (v0 < 0 && !vBitti) v0 = vZaman
                val vCikis = if (vBitti) Long.MAX_VALUE else vZaman - v0
                val aCikis = if (aBitti) Long.MAX_VALUE else aZaman + sesKonumUs
                val goruntuSirasi = vCikis <= aCikis
                val x = if (goruntuSirasi) vx else ax
                tampon.clear()
                val n = x.readSampleData(tampon, 0)
                if (n < 0) { if (goruntuSirasi) vBitti = true else aBitti = true; continue }
                val pts = if (goruntuSirasi) vCikis else aCikis
                var bayrak = 0
                if (x.sampleFlags and android.media.MediaExtractor.SAMPLE_FLAG_SYNC != 0) bayrak = bayrak or android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME
                if (pts >= 0) {
                    bilgi.set(0, n, pts, bayrak)
                    m.writeSampleData(if (goruntuSirasi) vIz else aIz, tampon, bilgi)
                }
                x.advance()
                if (goruntuSirasi) vZaman = vx.sampleTime else aZaman = ax.sampleTime
            }
            m.stop()
            return true
        } finally {
            try { muxer?.release() } catch (_: Exception) { }
            vx.release(); ax.release()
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
