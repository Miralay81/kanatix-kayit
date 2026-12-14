package com.kanatix.kayit.arama

import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.FileDescriptor
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Kaydedicinin ham dosyasını (Opus paketleri) çalınabilir .ogg dosyasına çevirir.
 * Ham dosya: 4 bayt "opus", sonra tekrar eden [8 bayt zaman+bayrak][4 bayt uzunluk][veri].
 */
object Donusturucu {
    private const val BAYRAK_AYAR = 1L shl 62
    private const val BAYRAK_MASKE = 0x7L shl 61

    /** Opus paketinin süresi (µs), paketin ilk baytından (TOC). */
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

    /** Süreyi (ms) döndürür; dosya boşsa -1. */
    fun oggYap(ham: File, hedef: FileDescriptor): Long {
        DataInputStream(ham.inputStream().buffered()).use { g ->
            val kod = ByteArray(4); g.readFully(kod)
            if (String(kod, Charsets.US_ASCII) != "opus") throw IllegalStateException("Bilinmeyen ses biçimi")

            var muxer: MediaMuxer? = null
            var iz = -1
            var ilkPts = -1L
            var sonPts = 0L
            val bilgi = MediaCodec.BufferInfo()
            try {
                while (true) {
                    val zaman = try { g.readLong() } catch (_: EOFException) { break }
                    val uzunluk = try { g.readInt() } catch (_: EOFException) { break }
                    if (uzunluk < 0 || uzunluk > 1_000_000) break
                    val veri = ByteArray(uzunluk)
                    try { g.readFully(veri) } catch (_: EOFException) { break }

                    if (zaman and BAYRAK_AYAR != 0L) {
                        if (muxer != null) continue
                        var bas = veri
                        if (bas.size > 16 && String(bas, 0, 8, Charsets.US_ASCII) == "AOPUSHDR") bas = bas.copyOfRange(16, bas.size)
                        val kanal = if (bas.size > 9) bas[9].toInt() and 0xff else 2
                        val onAtlama = if (bas.size > 11) (bas[10].toInt() and 0xff) or ((bas[11].toInt() and 0xff) shl 8) else 312
                        val bicim = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, 48000, kanal)
                        bicim.setByteBuffer("csd-0", ByteBuffer.wrap(bas))
                        bicim.setByteBuffer("csd-1", ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
                            .putLong(onAtlama * 1_000_000_000L / 48000).apply { flip() })
                        bicim.setByteBuffer("csd-2", ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
                            .putLong(80_000_000L).apply { flip() })
                        val m = MediaMuxer(hedef, MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG)
                        iz = m.addTrack(bicim)
                        m.start()
                        muxer = m
                        continue
                    }
                    val m = muxer ?: continue
                    // Zaman damgaları yakalama sırasında düzensiz geliyor; telefonda oynatırken
                    // ses atlayıp anlaşılmaz oluyordu. Paketler art arda dizilir (her paketin süresi kendi başlığından).
                    if (ilkPts < 0) ilkPts = 0
                    bilgi.set(0, veri.size, sonPts, 0)
                    m.writeSampleData(iz, ByteBuffer.wrap(veri), bilgi)
                    sonPts += paketSuresiUs(veri)
                }
            } finally {
                try { muxer?.stop() } catch (_: Exception) { }
                try { muxer?.release() } catch (_: Exception) { }
            }
            return if (muxer == null) -1 else sonPts / 1000
        }
    }
}
