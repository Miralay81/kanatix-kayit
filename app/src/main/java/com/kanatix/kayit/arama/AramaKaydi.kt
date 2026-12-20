package com.kanatix.kayit.arama

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.ContextCompat
import com.kanatix.kayit.Zaman
import java.io.File
import java.time.Instant
import java.time.format.DateTimeFormatter

/** Kaydedicideki bitmiş görüşmeleri alır, temizleyip .m4a yapar, Galeri/Kayıtlar'a koyar. */
object AramaKaydi {
    private const val ETIKET = "KanatixArama"
    const val KLASOR = "Recordings/Kanatix Kayıt/Görüşmeler"

    @Volatile var sonHata: String? = null
        private set

    data class Sonuc(val ad: String, val uri: Uri, val baslangic: Long, val monoUs: Long = 0L)

    @Synchronized
    fun hepsiniAl(ctx: Context): List<Sonuc> {
        val sonuclar = ArrayList<Sonuc>()
        sonHata = null
        val adlar = try { Kabuk.listele(ctx) } catch (e: Exception) {
            Log.w(ETIKET, "Liste alınamadı", e)
            sonHata = "Kaydediciye ulaşılamadı: ${e.message ?: e.javaClass.simpleName}"
            Gunluk.yaz(sonHata!!)
            return sonuclar
        }
        Gunluk.yaz("Bekleyen kayıt: ${adlar.size}")
        for (ad in adlar) {
            val gecici = File(ctx.cacheDir, ad)
            try {
                if (!Kabuk.getir(ctx, ad, gecici)) continue
                val s = kaydet(ctx, ad, gecici)
                if (s != null) sonuclar += s
                Kabuk.sil(ctx, ad)
            } catch (e: Exception) {
                Log.w(ETIKET, "$ad alınamadı", e)
            } finally {
                gecici.delete()
            }
        }
        return sonuclar
    }

    private fun kaydet(ctx: Context, ham: String, dosya: File): Sonuc? {
        val baslangic = Regex("^kanatix_kayit_(\\d+)").find(ham)?.groupValues?.get(1)?.toLongOrNull()
            ?: System.currentTimeMillis()
        val uygulama = Regex("_voip-([A-Za-z0-9_.]+)").find(ham.removeSuffix(".dat"))?.groupValues?.get(1)
        val kisi = (if (uygulama != null) uygulamaAdi(ctx, uygulama) else kisiBul(ctx, baslangic))
            ?.replace(Regex("[^\\p{L}\\p{N} ._-]"), "")?.trim()?.take(40)
        val tarih = Instant.ofEpochMilli(baslangic).atZone(Zaman.TURKIYE)
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm"))
        // Görüşme dosya adı: Kişi-YYYY-AA-GG_SS-DD (rehberde yoksa numara, o da yoksa "Bilinmeyen")
        val ad = (if (!kisi.isNullOrEmpty()) kisi else "Bilinmeyen") + "-$tarih.m4a"

        val cr = ctx.contentResolver
        val uri = cr.insert(
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, ad)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                put(MediaStore.Audio.Media.RELATIVE_PATH, KLASOR)
                put(MediaStore.Audio.Media.DATE_TAKEN, baslangic)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
        ) ?: return null
        val sure = try {
            cr.openFileDescriptor(uri, "rw")!!.use { Donusturucu.m4aYap(dosya, it.fileDescriptor) }
        } catch (e: Exception) {
            Log.w(ETIKET, "Dönüştürülemedi", e); -1L
        }
        if (sure < 0) {
            cr.delete(uri, null, null)
            return null
        }
        cr.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        return Sonuc(ad, uri, baslangic, Donusturucu.sonIlkMonoUs)
    }

    private fun uygulamaAdi(ctx: Context, paket: String): String = when (paket) {
        "com.whatsapp" -> "WhatsApp"
        "com.whatsapp.w4b" -> "WhatsApp Business"
        "org.telegram.messenger" -> "Telegram"
        "com.viber.voip" -> "Viber"
        else -> try {
            ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(paket, 0)).toString()
        } catch (_: Exception) { paket }
    }

    private fun izin(ctx: Context, i: String) =
        ContextCompat.checkSelfPermission(ctx, i) == PackageManager.PERMISSION_GRANTED

    /** Telefon görüşmesinde karşı tarafın adı (izin varsa). */
    private fun kisiBul(ctx: Context, baslangic: Long): String? {
        if (!izin(ctx, Manifest.permission.READ_CALL_LOG)) return null
        return try {
            ctx.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.DATE),
                "${CallLog.Calls.DATE} BETWEEN ? AND ?",
                arrayOf((baslangic - 120_000).toString(), (baslangic + 60_000).toString()),
                "${CallLog.Calls.DATE} DESC"
            )?.use { c ->
                if (!c.moveToFirst()) return null
                val numara = c.getString(0)
                val ad = c.getString(1)
                if (!ad.isNullOrBlank()) return ad
                if (numara != null && izin(ctx, Manifest.permission.READ_CONTACTS)) {
                    ctx.contentResolver.query(
                        Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(numara)),
                        arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null
                    )?.use { k -> if (k.moveToFirst()) return k.getString(0) }
                }
                numara
            }
        } catch (_: Exception) { null }
    }
}
