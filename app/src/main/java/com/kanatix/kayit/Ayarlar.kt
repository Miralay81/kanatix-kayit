package com.kanatix.kayit

import android.content.Context
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Kullanıcı ayarları (telefonda saklanır). */
class Ayarlar(ctx: Context) {
    private val p = ctx.getSharedPreferences("ayarlar", Context.MODE_PRIVATE)

    var cozunurluk: Int
        get() = p.getInt("cozunurluk", 1080)
        set(v) = p.edit().putInt("cozunurluk", v).apply()

    var fps: Int
        get() = p.getInt("fps", 30)
        set(v) = p.edit().putInt("fps", v).apply()

    var yatay: Boolean
        get() = p.getBoolean("yatay", false)
        set(v) = p.edit().putBoolean("yatay", v).apply()

    /** cihaz, mikrofon, ikisi, sessiz, gorusme */
    var sesKaynagi: String
        get() = p.getString("sesKaynagi", "ikisi") ?: "ikisi"
        set(v) = p.edit().putString("sesKaynagi", v).apply()

    var kamera: Boolean
        get() = p.getBoolean("kamera", false)
        set(v) = p.edit().putBoolean("kamera", v).apply()
}

object Zaman {
    val TURKIYE: ZoneId = ZoneId.of("Europe/Istanbul")

    /** cakir-2026-12-05_18-13.mp4 */
    fun dosyaAdi(): String =
        "cakir-" + ZonedDateTime.now(TURKIYE).format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm")) + ".mp4"

    fun sure(ms: Long): String {
        val s = ms / 1000
        val sa = s / 3600
        val dk = (s % 3600) / 60
        val sn = s % 60
        return if (sa > 0) String.format("%d:%02d:%02d", sa, dk, sn) else String.format("%02d:%02d", dk, sn)
    }
}

const val KLASOR = "Movies/Kanatix Kayıt"
