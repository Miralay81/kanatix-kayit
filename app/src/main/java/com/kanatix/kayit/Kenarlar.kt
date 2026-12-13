package com.kanatix.kayit

import android.app.Activity
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Android 15/16 ekranı kenardan kenara kullanır; içerik durum çubuğunun ve
 * gezinme tuşlarının altına girmesin diye o kadar boşluk bırakır.
 */
fun Activity.kenarBosluklari() {
    val icerik = findViewById<View>(android.R.id.content) ?: return
    ViewCompat.setOnApplyWindowInsetsListener(icerik) { v, ic ->
        val b = ic.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        v.setPadding(b.left, b.top, b.right, b.bottom)
        WindowInsetsCompat.CONSUMED
    }
    ViewCompat.requestApplyInsets(icerik)
}
