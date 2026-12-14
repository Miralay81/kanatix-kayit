package com.kanatix.kayit.arama

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.FileDescriptor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Kaydedicinin ham dosyasını (Opus paketleri; sol kanal = siz, sağ kanal = karşı taraf)
 * temizleyip tek kanallı .m4a (AAC) yapar:
 *  - Hoparlörden mikrofona geri dönen karşı taraf sesi (yankı) bastırılır
 *  - Mikrofondaki arka plan gürültüsü kısılır
 *  - İki taraf aynı ses seviyesine getirilip karıştırılır
 */
object Donusturucu {
    private const val BAYRAK_AYAR = 1L shl 62
    private const val HIZ = 48000
    private const val BLOK = 480 // 10 ms

    /** Opus paketinin süresi (µs), ilk baytından (TOC). */
    private fun paketSuresiUs(p: ByteArray): Long {
        if (p.isEmpty()) return 20_000
        val toc = p[0].toInt() and 0xff
        val ayar = toc shr 3
        val kare = when {
            ayar < 12 -> longArrayOf(10_000, 20_000, 40_000, 60_000)[ayar and 3]
            ayar < 16 -> longArrayOf(10_000, 20_000)[ayar and 1]
            else -> longArrayOf(2_500, 5_000, 10_000, 20_000)[ayar and 3]
        }
        val sayi = when (toc and 3) {
            0 -> 1
            1, 2 -> 2
            else -> if (p.size > 1) (p[1].toInt() and 0x3f).coerceAtLeast(1) else 1
        }
        return kare * sayi
    }

    private fun leLong(v: Long): ByteBuffer =
        ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(v).apply { flip() }

    /** Yankı bastırma + gürültü kapısı + karıştırma (blok blok, akış halinde). */
    private class Temizleyici(private val kanal: Int) {
        private var mikKazanc = 1f
        private var yankiOrani = 1.5f     // mikrofona dönen karşı taraf sesi / karşı taraf sesi
        private var gurultuTabani = 200f
        private var karsiSonAktif = -1000
        private var blokNo = 0
        private var mikSeviye = 3000f
        private var karsiSeviye = 3000f

        private fun rms(a: FloatArray, n: Int): Float {
            var t = 0.0; for (i in 0 until n) t += a[i] * a[i]
            return sqrt(t / max(1, n)).toFloat()
        }

        /** girdi: araya geçmeli 16 bit; çıktı: tek kanal 16 bit */
        fun isle(girdi: ShortArray, kare: Int, cikti: ShortArray) {
            val mik = FloatArray(kare); val karsi = FloatArray(kare)
            for (i in 0 until kare) {
                if (kanal >= 2) { mik[i] = girdi[i * kanal].toFloat(); karsi[i] = girdi[i * kanal + 1].toFloat() }
                else mik[i] = girdi[i].toFloat()
            }
            var konum = 0
            while (konum < kare) {
                val n = min(BLOK, kare - konum)
                val m = mik.copyOfRange(konum, konum + n); val k = karsi.copyOfRange(konum, konum + n)
                val mr = rms(m, n); val kr = rms(k, n)
                blokNo++

                // Gürültü tabanı: en sessiz anları yavaşça izle
                gurultuTabani = if (mr < gurultuTabani) gurultuTabani * 0.9f + mr * 0.1f else gurultuTabani * 1.0005f + 0.05f

                val karsiAktif = kanal >= 2 && kr > 250f
                if (karsiAktif) {
                    karsiSonAktif = blokNo
                    // Yalnız karşı taraf konuşurken mikrofon/karşı oranını öğren (yankı oranı)
                    val oran = mr / max(kr, 1f)
                    if (oran < yankiOrani * 1.5f) yankiOrani = (yankiOrani * 0.995f + oran * 0.005f).coerceIn(0.05f, 8f)
                }
                val yankiKuyrugu = blokNo - karsiSonAktif < 15 // 150 ms
                // Siz de konuşuyorsanız mikrofon, beklenen yankıdan belirgin yüksek olur
                val sizKonusuyorsunuz = mr > max(kr, 1f) * yankiOrani * 6f && mr > gurultuTabani * 3f
                val hedef = when {
                    sizKonusuyorsunuz -> 1f
                    karsiAktif || yankiKuyrugu -> 0.08f      // yankı: ~22 dB kıs
                    mr < gurultuTabani * 2.5f -> 0.25f        // sadece gürültü: ~12 dB kıs
                    else -> 1f
                }
                mikKazanc = if (hedef < mikKazanc) mikKazanc * 0.5f + hedef * 0.5f else mikKazanc * 0.85f + hedef * 0.15f

                // Seviye eşitleme (konuşma varken yavaşça izle)
                if (sizKonusuyorsunuz) mikSeviye = mikSeviye * 0.98f + mr * 0.02f
                if (karsiAktif) karsiSeviye = karsiSeviye * 0.98f + kr * 0.02f
                val mg = (5000f / max(mikSeviye, 300f)).coerceIn(0.5f, 3f)
                val kg = (5000f / max(karsiSeviye, 300f)).coerceIn(0.5f, 4f)

                for (i in 0 until n) {
                    val s = m[i] * mikKazanc * mg + k[i] * kg
                    val v = 32767f * tanh(s / 32767f) // yumuşak sınırlayıcı
                    cikti[konum + i] = v.toInt().coerceIn(-32768, 32767).toShort()
                }
                konum += n
            }
        }
    }

    /** Ham kaydı temiz .m4a yapar. Süreyi (ms) döndürür; boşsa -1. */
    fun m4aYap(ham: File, hedef: FileDescriptor): Long {
        val paketler = ArrayList<ByteArray>()
        var opusBas: ByteArray? = null
        DataInputStream(ham.inputStream().buffered()).use { g ->
            val kod = ByteArray(4); g.readFully(kod)
            if (String(kod, Charsets.US_ASCII) != "opus") throw IllegalStateException("Bilinmeyen ses biçimi")
            while (true) {
                val zaman = try { g.readLong() } catch (_: EOFException) { break }
                val uzunluk = try { g.readInt() } catch (_: EOFException) { break }
                if (uzunluk < 0 || uzunluk > 1_000_000) break
                val veri = ByteArray(uzunluk)
                try { g.readFully(veri) } catch (_: EOFException) { break }
                if (zaman and BAYRAK_AYAR != 0L) {
                    if (opusBas == null) {
                        opusBas = if (veri.size > 16 && String(veri, 0, 8, Charsets.US_ASCII) == "AOPUSHDR")
                            veri.copyOfRange(16, veri.size) else veri
                    }
                } else paketler += veri
            }
        }
        val bas = opusBas ?: return -1
        if (paketler.isEmpty()) return -1
        val kanal = if (bas.size > 9) (bas[9].toInt() and 0xff).coerceIn(1, 2) else 2
        val onAtlama = if (bas.size > 11) (bas[10].toInt() and 0xff) or ((bas[11].toInt() and 0xff) shl 8) else 312

        val cf = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, HIZ, kanal).apply {
            setByteBuffer("csd-0", ByteBuffer.wrap(bas))
            setByteBuffer("csd-1", leLong(onAtlama * 1_000_000_000L / HIZ))
            setByteBuffer("csd-2", leLong(80_000_000L))
        }
        val cozucu = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
        cozucu.configure(cf, null, null, 0); cozucu.start()

        val kf = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, HIZ, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
        }
        val kodlayici = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        kodlayici.configure(kf, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); kodlayici.start()

        val muxer = MediaMuxer(hedef, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var iz = -1
        var muxerAcik = false
        val temiz = Temizleyici(kanal)
        val cBilgi = MediaCodec.BufferInfo()
        val kBilgi = MediaCodec.BufferInfo()
        var paketNo = 0
        var paketPts = 0L
        var cozucuBitti = false
        var kodlayiciGirdiBitti = false
        var kodlayiciBitti = false
        var yazilanOrnek = 0L
        var sonCiktiPts = -1L
        val bekleyen = ArrayDeque<ShortArray>()

        fun kodlayiciyiBosalt() {
            while (true) {
                val o = kodlayici.dequeueOutputBuffer(kBilgi, 0)
                if (o == MediaCodec.INFO_TRY_AGAIN_LATER) return
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    iz = muxer.addTrack(kodlayici.outputFormat); muxer.start(); muxerAcik = true; continue
                }
                if (o < 0) continue
                val b = kodlayici.getOutputBuffer(o)!!
                val ayar = kBilgi.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                if (!ayar && kBilgi.size > 0 && muxerAcik && kBilgi.presentationTimeUs > sonCiktiPts) {
                    b.position(kBilgi.offset); b.limit(kBilgi.offset + kBilgi.size)
                    muxer.writeSampleData(iz, b, kBilgi); sonCiktiPts = kBilgi.presentationTimeUs
                }
                kodlayici.releaseOutputBuffer(o, false)
                if (kBilgi.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) { kodlayiciBitti = true; return }
            }
        }

        fun kodlayiciyaVer() {
            while (bekleyen.isNotEmpty()) {
                val i = kodlayici.dequeueInputBuffer(2_000)
                if (i < 0) return
                val parca = bekleyen.removeFirst()
                val b = kodlayici.getInputBuffer(i)!!
                b.clear()
                val sigan = min(parca.size, b.capacity() / 2)
                b.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(parca, 0, sigan)
                kodlayici.queueInputBuffer(i, 0, sigan * 2, yazilanOrnek * 1_000_000L / HIZ, 0)
                yazilanOrnek += sigan
                if (sigan < parca.size) bekleyen.addFirst(parca.copyOfRange(sigan, parca.size))
            }
        }

        try {
            val bitis = System.currentTimeMillis() + 10 * 60 * 1000L
            while (!kodlayiciBitti && System.currentTimeMillis() < bitis) {
                // 1) Çözücüye paket ver
                if (paketNo <= paketler.size) {
                    val i = cozucu.dequeueInputBuffer(2_000)
                    if (i >= 0) {
                        if (paketNo < paketler.size) {
                            val p = paketler[paketNo++]
                            val b = cozucu.getInputBuffer(i)!!; b.clear(); b.put(p)
                            cozucu.queueInputBuffer(i, 0, p.size, paketPts, 0)
                            paketPts += paketSuresiUs(p)
                        } else {
                            cozucu.queueInputBuffer(i, 0, 0, paketPts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            paketNo++
                        }
                    }
                }
                // 2) Çözücü çıktısını temizle
                while (!cozucuBitti) {
                    val o = cozucu.dequeueOutputBuffer(cBilgi, 2_000)
                    if (o < 0) break
                    if (cBilgi.size > 0) {
                        val b = cozucu.getOutputBuffer(o)!!
                        b.position(cBilgi.offset); b.limit(cBilgi.offset + cBilgi.size)
                        val sb = b.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val girdi = ShortArray(sb.remaining()); sb.get(girdi)
                        val kare = girdi.size / kanal
                        val cikti = ShortArray(kare)
                        temiz.isle(girdi, kare, cikti)
                        bekleyen.addLast(cikti)
                    }
                    cozucu.releaseOutputBuffer(o, false)
                    if (cBilgi.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) cozucuBitti = true
                }
                // 3) Kodlayıcıya ver ve boşalt
                kodlayiciyaVer()
                if (cozucuBitti && bekleyen.isEmpty() && !kodlayiciGirdiBitti) {
                    val i = kodlayici.dequeueInputBuffer(2_000)
                    if (i >= 0) {
                        kodlayici.queueInputBuffer(i, 0, 0, yazilanOrnek * 1_000_000L / HIZ, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        kodlayiciGirdiBitti = true
                    }
                }
                kodlayiciyiBosalt()
            }
        } finally {
            try { cozucu.stop() } catch (_: Exception) { }
            cozucu.release()
            try { kodlayici.stop() } catch (_: Exception) { }
            kodlayici.release()
            try { if (muxerAcik) muxer.stop() } catch (_: Exception) { }
            muxer.release()
        }
        return if (muxerAcik && sonCiktiPts > 0) sonCiktiPts / 1000 else -1
    }
}
