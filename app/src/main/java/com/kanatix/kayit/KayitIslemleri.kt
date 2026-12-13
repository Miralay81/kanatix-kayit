package com.kanatix.kayit

import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.time.Instant
import java.time.format.DateTimeFormatter

data class Kayit(
    val uri: Uri,
    val ad: String,
    val tarihSn: Long,
    val sureMs: Long,
    val boyut: Long,
    val ses: Boolean = false,
) {
    fun ayrinti(): String {
        val tarih = Instant.ofEpochSecond(tarihSn).atZone(Zaman.TURKIYE)
            .format(DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm"))
        val mb = boyut / (1024.0 * 1024.0)
        val boyutYazi = if (mb >= 1024) String.format("%.2f GB", mb / 1024) else String.format("%.1f MB", mb)
        return "$tarih  •  ${Zaman.sure(sureMs)}  •  $boyutYazi"
    }
}

object KayitIslemleri {

    fun listele(ctx: Context, gorusme: Boolean = false): List<Kayit> {
        val sonuc = ArrayList<Kayit>()
        val koleksiyon = if (gorusme) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val klasor = if (gorusme) com.kanatix.kayit.arama.AramaKaydi.KLASOR else KLASOR
        val sutunlar = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
        )
        ctx.contentResolver.query(
            koleksiyon, sutunlar,
            "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?", arrayOf("$klasor%"),
            "${MediaStore.Video.Media.DATE_ADDED} DESC"
        )?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val iAd = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val iTarih = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
            val iSure = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val iBoyut = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                sonuc += Kayit(
                    ContentUris.withAppendedId(koleksiyon, id),
                    c.getString(iAd) ?: "",
                    c.getLong(iTarih),
                    c.getLong(iSure),
                    c.getLong(iBoyut),
                    gorusme,
                )
            }
        }
        return sonuc
    }

    fun paylas(ctx: Context, uri: Uri) {
        val i = Intent(Intent.ACTION_SEND)
            .setType(if (uri.toString().contains("/audio/")) "audio/ogg" else "video/mp4")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(i, "Kaydı paylaş"))
    }

    /**
     * Siler. Sistem onayı gerekiyorsa onay ekranının IntentSender'ını döndürür,
     * doğrudan silindiyse null döner.
     */
    fun sil(ctx: Context, uri: Uri): IntentSender? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return MediaStore.createDeleteRequest(ctx.contentResolver, listOf(uri)).intentSender
        }
        return try {
            ctx.contentResolver.delete(uri, null, null)
            null
        } catch (e: RecoverableSecurityException) {
            e.userAction.actionIntent.intentSender
        }
    }
}
