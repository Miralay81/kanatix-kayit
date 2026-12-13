package com.kanatix.kayit

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Kontrol merkezindeki "Kanatix Kayıt" kutucuğu: başlat / durdur. */
class KayitKutucugu : TileService() {

    companion object {
        fun guncelle(ctx: Context) {
            try { requestListeningState(ctx, ComponentName(ctx, KayitKutucugu::class.java)) } catch (_: Exception) { }
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        val t = qsTile ?: return
        val kayitta = KayitServisi.calisiyorMu
        t.state = if (kayitta) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.label = "Kanatix Kayıt"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) t.subtitle = if (kayitta) "Durdur" else "Başlat"
        t.updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (KayitServisi.calisiyorMu) {
            startService(Intent(this, KayitServisi::class.java).setAction(KayitServisi.EYLEM_DURDUR))
            qsTile?.let { it.state = Tile.STATE_INACTIVE; it.subtitle = "Başlat"; it.updateTile() }
            return
        }
        // Ekran kaydı izni bir ekran ister: uygulamayı "hemen başlat" ile açar
        val niyet = Intent(this, MainActivity::class.java)
            .putExtra(MainActivity.EKSTRA_HEMEN_BASLA, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, niyet, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(niyet)
        }
    }
}
