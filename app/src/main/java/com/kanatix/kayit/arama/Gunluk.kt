package com.kanatix.kayit.arama

import android.util.Log
import com.kanatix.kayit.Zaman
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Tanı raporu için son olayların kısa günlüğü (sadece telefonda tutulur). */
object Gunluk {
    private val satirlar = ArrayDeque<String>()
    private val bicim = DateTimeFormatter.ofPattern("HH:mm:ss")

    @Synchronized
    fun yaz(m: String) {
        Log.i("Kanatix", m)
        satirlar.addLast(ZonedDateTime.now(Zaman.TURKIYE).format(bicim) + "  " + m)
        while (satirlar.size > 150) satirlar.removeFirst()
    }

    @Synchronized
    fun hepsi(): String = satirlar.joinToString("\n")
}
