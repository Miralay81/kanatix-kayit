package com.kanatix.kayit

import android.annotation.SuppressLint
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.Surface
import java.nio.ByteOrder
import kotlin.math.max

/**
 * Ekran görüntüsü (H.264) + iç ses ve mikrofonun karışımı (AAC) -> MP4.
 * Duraklatma desteklidir: duraklatılan aralıklar videodan çıkarılır.
 */
class Kaydedici(
    private val projeksiyon: MediaProjection,
    private val genislik: Int,
    private val yukseklik: Int,
    private val dpi: Int,
    private val fps: Int,
    private val bitHizi: Int,
    private val pfd: ParcelFileDescriptor,
    sesIzni: Boolean,
    private val icSesIste: Boolean,
    private val mikIste: Boolean,
    private val gorusmeModu: Boolean,
) {
    companion object {
        private const val ETIKET = "KanatixKaydedici"
        const val ORNEK_HIZI = 44100
        private const val CERCEVE = 1024

        /** Ekran boyutundan, seçilen çözünürlüğe ve yöne göre kayıt boyutu hesaplar. */
        fun boyutHesapla(ekranW: Int, ekranH: Int, kisaKenar: Int, yatay: Boolean): Pair<Int, Int> {
            val uzun = max(ekranW, ekranH).toDouble()
            val kisa = minOf(ekranW, ekranH).toDouble()
            val hedefKisa = minOf(kisaKenar.toDouble(), kisa)
            var k = hizala(hedefKisa)
            var u = hizala(hedefKisa * uzun / kisa)
            // Kodlayıcı desteklemezse küçült
            try {
                val kod = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                val yet = kod.codecInfo.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC).videoCapabilities
                kod.release()
                var deneme = 0
                while (deneme < 12) {
                    val w = if (yatay) u else k
                    val h = if (yatay) k else u
                    if (yet.isSizeSupported(w, h)) break
                    k = hizala(k * 0.9); u = hizala(u * 0.9); deneme++
                }
            } catch (e: Exception) {
                Log.w(ETIKET, "Boyut kontrolü yapılamadı", e)
            }
            return if (yatay) Pair(u, k) else Pair(k, u)
        }

        private fun hizala(v: Double): Int = max(16, (v.toInt() / 16) * 16)
    }

    private val muxer = MediaMuxer(pfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private val kilit = Object()
    private var videoIz = -1
    private var sesIz = -1
    private var muxerBasladi = false

    private lateinit var videoKod: MediaCodec
    private var girdiYuzeyi: Surface? = null
    private var sanalEkran: VirtualDisplay? = null

    private var sesKod: MediaCodec? = null
    private var icKayit: AudioRecord? = null
    private var mikKayit: AudioRecord? = null
    private val sesVar: Boolean

    @Volatile private var calisiyor = false
    @Volatile var duraklatildi = false
        private set

    private var baslangicUs = 0L
    private val araliklar = ArrayList<LongArray>() // duraklama aralıkları [başlangıç, bitiş] (µs, nanoTime tabanı)
    private var acikDuraklama = -1L

    @Volatile private var ilkAnahtarKareBekle = true
    private var sonVideoPts = -1L
    private var sonSesPts = -1L
    /** İlk yazılan görüntü karesinin duvar saati (ms); görüntülü görüşmede sesi tam hizalamak için. */
    @Volatile var ilkKareDuvarMs = 0L
    /** İlk yazılan karenin tekdüze saat (System.nanoTime/1000) zamanı: görüşme sesiyle aynı saat. */
    @Volatile var ilkKareMonoUs = 0L
        private set
    @Volatile var yazilanKare = 0
        private set

    private var videoThread: Thread? = null
    private var sesThread: Thread? = null
    var hata: String? = null
        private set

    /** Son sesli (gürültü üstü) örneğin zamanı, ms. Görüşmede sessizlik uyarısı için. */
    @Volatile var sonSesliAnMs = System.currentTimeMillis()
        private set

    init {
        sesVar = sesIzni && (icSesIste || mikIste) && sesKaynaklariniHazirla()
    }

    private fun simdiUs() = System.nanoTime() / 1000

    @SuppressLint("MissingPermission")
    private fun sesKaynaklariniHazirla(): Boolean {
        val minBuf = AudioRecord.getMinBufferSize(ORNEK_HIZI, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val tampon = max(minBuf, CERCEVE * 4) * 4
        // Telefonun iç sesi (Android 10+)
        if (icSesIste) try {
            val yap = AudioPlaybackCaptureConfiguration.Builder(projeksiyon)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build()
            val r = AudioRecord.Builder()
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(ORNEK_HIZI)
                        .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
                        .build()
                )
                .setBufferSizeInBytes(tampon)
                .setAudioPlaybackCaptureConfig(yap)
                .build()
            if (r.state == AudioRecord.STATE_INITIALIZED) icKayit = r else r.release()
        } catch (e: Exception) {
            Log.w(ETIKET, "İç ses açılamadı", e)
        }
        // Mikrofon (Görüşme modunda: erişilebilirlik hizmeti açıkken görüşme sırasında da çalışan ses tanıma kaynağı)
        if (mikIste) try {
            val mMin = AudioRecord.getMinBufferSize(ORNEK_HIZI, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val kaynak = if (gorusmeModu) MediaRecorder.AudioSource.VOICE_RECOGNITION else MediaRecorder.AudioSource.MIC
            val r = AudioRecord(
                kaynak, ORNEK_HIZI, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, max(mMin, CERCEVE * 2) * 4
            )
            if (r.state == AudioRecord.STATE_INITIALIZED) {
                mikKayit = r
                // Telefonun kendi gürültü engelleme ve yankı giderme özellikleri (varsa)
                try { if (android.media.audiofx.NoiseSuppressor.isAvailable()) android.media.audiofx.NoiseSuppressor.create(r.audioSessionId)?.enabled = true } catch (_: Exception) { }
                try { if (android.media.audiofx.AcousticEchoCanceler.isAvailable()) android.media.audiofx.AcousticEchoCanceler.create(r.audioSessionId)?.enabled = true } catch (_: Exception) { }
            } else r.release()
        } catch (e: Exception) {
            Log.w(ETIKET, "Mikrofon açılamadı", e)
        }
        return icKayit != null || mikKayit != null
    }

    val icSesVar get() = icKayit != null
    val mikrofonVar get() = mikKayit != null

    fun baslat() {
        // Video kodlayıcı
        val vf = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, genislik, yukseklik).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitHizi)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            setLong(MediaFormat.KEY_REPEAT_PREVIOUS_FRAME_AFTER, 1_000_000L / fps)
        }
        videoKod = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        videoKod.configure(vf, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        girdiYuzeyi = videoKod.createInputSurface()
        videoKod.start()

        // Ses kodlayıcı
        if (sesVar) {
            val af = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, ORNEK_HIZI, 2).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 160_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            sesKod = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).also {
                it.configure(af, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                it.start()
            }
            icKayit?.startRecording()
            mikKayit?.startRecording()
        }

        baslangicUs = simdiUs()
        calisiyor = true

        sanalEkran = projeksiyon.createVirtualDisplay(
            "KanatixKayit", genislik, yukseklik, dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, girdiYuzeyi, null, null
        )

        videoThread = Thread({ guvenli { videoDongusu() } }, "kanatix-video").also { it.start() }
        if (sesVar) sesThread = Thread({ guvenli { sesDongusu() } }, "kanatix-ses").also { it.start() }
    }

    private inline fun guvenli(blok: () -> Unit) {
        try { blok() } catch (e: Throwable) {
            Log.e(ETIKET, "Kayıt hatası", e)
            hata = e.message ?: e.javaClass.simpleName
        }
    }

    fun duraklat() {
        synchronized(araliklar) {
            if (acikDuraklama < 0) acikDuraklama = simdiUs()
        }
        duraklatildi = true
    }

    fun devam() {
        synchronized(araliklar) {
            if (acikDuraklama >= 0) {
                araliklar.add(longArrayOf(acikDuraklama, simdiUs()))
                acikDuraklama = -1
            }
        }
        ilkAnahtarKareBekle = true
        duraklatildi = false
        anahtarKareIste()
    }

    /** Duraklamalar hariç geçen süre (ms) */
    fun gecenSureMs(): Long {
        if (baslangicUs == 0L) return 0
        val simdi = simdiUs()
        var dur = 0L
        synchronized(araliklar) {
            for (a in araliklar) dur += a[1] - a[0]
            if (acikDuraklama >= 0) dur += simdi - acikDuraklama
        }
        return (simdi - baslangicUs - dur) / 1000
    }

    /** Ham zaman damgasını kayıt zamanına çevirir; duraklama içindeyse -1. */
    private fun duzeltPts(ham: Long): Long {
        if (ham < baslangicUs) return -1
        var kayma = 0L
        synchronized(araliklar) {
            for (a in araliklar) {
                if (ham >= a[0] && ham < a[1]) return -1
                if (ham >= a[1]) kayma += a[1] - a[0]
            }
            if (acikDuraklama in 0..ham) return -1
        }
        return ham - baslangicUs - kayma
    }

    private fun anahtarKareIste() {
        try {
            videoKod.setParameters(Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) })
        } catch (_: Exception) { }
    }

    private fun muxerBaslatGerekirse() {
        if (!muxerBasladi && videoIz >= 0 && (!sesVar || sesIz >= 0)) {
            muxer.start()
            muxerBasladi = true
            ilkAnahtarKareBekle = true
            anahtarKareIste()
        }
    }

    private fun yaz(iz: Int, buf: java.nio.ByteBuffer, info: MediaCodec.BufferInfo): Boolean {
        synchronized(kilit) {
            if (!muxerBasladi) return false
            muxer.writeSampleData(iz, buf, info)
            return true
        }
    }

    private fun videoDongusu() {
        val info = MediaCodec.BufferInfo()
        var bitti = false
        var bosBekleme = 0L
        while (!bitti) {
            val idx = videoKod.dequeueOutputBuffer(info, 10_000)
            when {
                idx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!calisiyor) {
                        if (bosBekleme == 0L) bosBekleme = System.currentTimeMillis()
                        else if (System.currentTimeMillis() - bosBekleme > 2500) bitti = true
                    }
                }
                idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> synchronized(kilit) {
                    if (videoIz < 0) {
                        videoIz = muxer.addTrack(videoKod.outputFormat)
                        muxerBaslatGerekirse()
                    }
                }
                idx >= 0 -> {
                    val buf = videoKod.getOutputBuffer(idx)
                    val yapilandirma = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (!yapilandirma && info.size > 0 && buf != null) {
                        val pts = duzeltPts(info.presentationTimeUs)
                        val anahtar = info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0
                        if (pts >= 0 && pts > sonVideoPts && !duraklatildi) {
                            if (ilkAnahtarKareBekle && !anahtar) {
                                // muxer açıldıktan sonraki ilk kare anahtar kare olmalı
                                if (muxerBasladi) anahtarKareIste()
                            } else {
                                buf.position(info.offset)
                                buf.limit(info.offset + info.size)
                                val yeni = MediaCodec.BufferInfo().apply { set(0, info.size, pts, info.flags) }
                                val dilim = buf.slice()
                                if (yaz(videoIz, dilim, yeni)) {
                                    sonVideoPts = pts
                                    if (yazilanKare == 0) {
                                        ilkKareDuvarMs = System.currentTimeMillis() - (simdiUs() - info.presentationTimeUs) / 1000
                                        ilkKareMonoUs = info.presentationTimeUs
                                    }
                                    yazilanKare++
                                    ilkAnahtarKareBekle = false
                                }
                            }
                        }
                    }
                    videoKod.releaseOutputBuffer(idx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) bitti = true
                }
            }
        }
    }

    private fun sesDongusu() {
        val kod = sesKod ?: return
        val ic = icKayit
        val mik = mikKayit
        val mikBuf = ShortArray(CERCEVE)
        val icBuf = ShortArray(CERCEVE * 2)
        val karisik = ShortArray(CERCEVE * 2)
        var toplamOrnek = 0L
        val info = MediaCodec.BufferInfo()
        var eosGonderildi = false
        var bitti = false
        var eosZamani = 0L
        // Otomatik mikrofon yükseltme: kısık sesi yükseltir, yüksek seste kısar
        var zarf = 0f
        var kazanc = 1.5f
        var kapi = 1f

        while (!bitti) {
            if (!eosGonderildi) {
                var n: Int
                var icOkunan = 0
                if (mik != null) {
                    n = max(mik.read(mikBuf, 0, CERCEVE), 0)
                    if (ic != null && n > 0) icOkunan = max(ic.read(icBuf, 0, n * 2, AudioRecord.READ_NON_BLOCKING), 0)
                } else {
                    icOkunan = max(ic!!.read(icBuf, 0, CERCEVE * 2), 0)
                    n = icOkunan / 2
                }

                if (!calisiyor) {
                    val g = kod.dequeueInputBuffer(10_000)
                    if (g >= 0) {
                        kod.queueInputBuffer(g, 0, 0, toplamOrnek * 1_000_000L / ORNEK_HIZI, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        eosGonderildi = true
                        eosZamani = System.currentTimeMillis()
                    }
                } else if (n > 0 && !duraklatildi) {
                    if (mik != null) {
                        var mikTepe = 0
                        for (i in 0 until n) { val a = kotlin.math.abs(mikBuf[i].toInt()); if (a > mikTepe) mikTepe = a }
                        zarf = if (mikTepe > zarf) mikTepe.toFloat() else zarf * 0.97f + mikTepe * 0.03f
                        val hedef = if (zarf < 400f) kazanc else (10000f / zarf).coerceIn(1f, 3f)
                        kazanc = if (hedef < kazanc) hedef else kazanc + (hedef - kazanc) * 0.03f
                        // Gürültü kapısı: konuşma yokken arka plan sesini kıs
                        kapi = if (mikTepe < 350) (kapi * 0.85f).coerceAtLeast(0.2f) else (kapi + 0.3f).coerceAtMost(1f)
                    }
                    var tepe = 0
                    for (i in 0 until n) {
                        val m = if (mik != null) (mikBuf[i] * kazanc * kapi).toInt() else 0
                        val l = if (i * 2 < icOkunan) icBuf[i * 2].toInt() else 0
                        val r = if (i * 2 + 1 < icOkunan) icBuf[i * 2 + 1].toInt() else 0
                        karisik[i * 2] = kirp(l + m)
                        karisik[i * 2 + 1] = kirp(r + m)
                        val a = kotlin.math.abs(l + m)
                        if (a > tepe) tepe = a
                    }
                    if (tepe > 600) sonSesliAnMs = System.currentTimeMillis()
                    val g = kod.dequeueInputBuffer(10_000)
                    if (g >= 0) {
                        val gb = kod.getInputBuffer(g)!!
                        gb.clear()
                        gb.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(karisik, 0, n * 2)
                        kod.queueInputBuffer(g, 0, n * 4, toplamOrnek * 1_000_000L / ORNEK_HIZI, 0)
                        toplamOrnek += n
                    }
                }
            }

            // Çıkışları boşalt
            while (true) {
                val idx = kod.dequeueOutputBuffer(info, if (eosGonderildi) 10_000 else 0)
                if (idx == MediaCodec.INFO_TRY_AGAIN_LATER) break
                if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    synchronized(kilit) {
                        if (sesIz < 0) {
                            sesIz = muxer.addTrack(kod.outputFormat)
                            muxerBaslatGerekirse()
                        }
                    }
                    continue
                }
                if (idx < 0) continue
                val buf = kod.getOutputBuffer(idx)
                val yapilandirma = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                if (!yapilandirma && info.size > 0 && buf != null && info.presentationTimeUs > sonSesPts) {
                    buf.position(info.offset)
                    buf.limit(info.offset + info.size)
                    val yeni = MediaCodec.BufferInfo().apply { set(0, info.size, info.presentationTimeUs, info.flags) }
                    if (yaz(sesIz, buf.slice(), yeni)) sonSesPts = info.presentationTimeUs
                }
                kod.releaseOutputBuffer(idx, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) { bitti = true; break }
            }
            if (eosGonderildi && System.currentTimeMillis() - eosZamani > 2500) bitti = true
        }
    }

    private fun kirp(v: Int): Short = v.coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()

    /** Kaydı bitirir. Dosyada en az bir görüntü varsa true döner. Uzun sürebilir; ana iş parçacığında çağırmayın. */
    fun durdur(): Boolean {
        if (duraklatildi) devam()
        calisiyor = false
        try { videoKod.signalEndOfInputStream() } catch (_: Exception) { }
        try { videoThread?.join(4000) } catch (_: Exception) { }
        try { sesThread?.join(4000) } catch (_: Exception) { }
        try { sanalEkran?.release() } catch (_: Exception) { }
        try { girdiYuzeyi?.release() } catch (_: Exception) { }
        try { videoKod.stop(); videoKod.release() } catch (_: Exception) { }
        try { sesKod?.stop(); sesKod?.release() } catch (_: Exception) { }
        try { icKayit?.stop(); icKayit?.release() } catch (_: Exception) { }
        try { mikKayit?.stop(); mikKayit?.release() } catch (_: Exception) { }
        var tamam = false
        synchronized(kilit) {
            try {
                if (muxerBasladi) { muxer.stop(); tamam = yazilanKare > 0 }
            } catch (e: Exception) {
                Log.e(ETIKET, "Dosya kapatılamadı", e)
            }
            try { muxer.release() } catch (_: Exception) { }
        }
        try { pfd.close() } catch (_: Exception) { }
        return tamam
    }
}
