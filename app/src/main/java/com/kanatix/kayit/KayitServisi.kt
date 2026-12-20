package com.kanatix.kayit

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Outline
import android.graphics.PixelFormat
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.lifecycle.LifecycleService
import com.kanatix.kayit.arama.Birlestirici
import kotlin.math.abs

class KayitServisi : LifecycleService() {

    companion object {
        const val EYLEM_BASLAT = "com.kanatix.kayit.BASLAT"
        const val EYLEM_DURAKLAT = "com.kanatix.kayit.DURAKLAT"
        const val EYLEM_DEVAM = "com.kanatix.kayit.DEVAM"
        const val EYLEM_DURDUR = "com.kanatix.kayit.DURDUR"
        const val EKSTRA_KOD = "kod"
        const val EKSTRA_VERI = "veri"
        const val EKSTRA_GORUSME = "gorusme"
        private const val KANAL = "kayit"
        private const val KANAL_BITTI = "kayit_bitti"
        private const val BILDIRIM_ID = 81
        private const val BILDIRIM_BITTI_ID = 82

        @Volatile var calisiyorMu = false
            private set
    }

    private val ana = Handler(Looper.getMainLooper())
    private var projeksiyon: MediaProjection? = null
    private var kaydedici: Kaydedici? = null
    private var dosyaUri: Uri? = null
    private var dosyaAdi = ""
    private var durduruluyor = false

    private var wm: WindowManager? = null
    private var panel: View? = null
    private var kameraKutusu: View? = null
    private var kameraSaglayici: ProcessCameraProvider? = null

    private val sayac = object : Runnable {
        override fun run() {
            val k = kaydedici ?: return
            val sure = Zaman.sure(k.gecenSureMs())
            panel?.findViewById<TextView>(R.id.sureYazi)?.text = sure
            panel?.findViewById<View>(R.id.sekmeNokta)?.alpha = if (k.duraklatildi) 0.3f else 1f
            panel?.findViewById<View>(R.id.kayitNokta)?.let { n ->
                n.alpha = if (k.duraklatildi) 0.3f else if (n.alpha < 1f) 1f else 0.35f
            }
            bildirimGuncelle(sure)
            gorusmeKontrol(k)
            ana.postDelayed(this, 500)
        }
    }

    private var gorusmeModu = false
    private var gorusmeUyarildi = false
    private var sessizlikUyarildi = false
    private var gorusmeBaslangic = 0L

    /** Görüşme sırasında ses alınamıyorsa kullanıcıyı bir kere uyarır. */
    private fun gorusmeKontrol(k: Kaydedici) {
        val am = getSystemService(android.media.AudioManager::class.java)
        val gorusmede = am.mode == android.media.AudioManager.MODE_IN_COMMUNICATION ||
            am.mode == android.media.AudioManager.MODE_IN_CALL
        if (!gorusmede) { gorusmeBaslangic = 0L; return }
        val simdi = System.currentTimeMillis()
        if (gorusmeBaslangic == 0L) gorusmeBaslangic = simdi
        if (!gorusmeModu && !gorusmeUyarildi) {
            gorusmeUyarildi = true
            panelUyari("Görüşme: sesiniz için erişilebilirlik izni gerekli")
            mesaj("Görüşme algılandı. Sesinizin kaydedilmesi için uygulamadaki Görüşme modu (erişilebilirlik) iznini açın.")
        } else if (gorusmeModu && !sessizlikUyarildi && simdi - gorusmeBaslangic > 6000 &&
            simdi - k.sonSesliAnMs > 6000) {
            sessizlikUyarildi = true
            panelUyari("Görüşmede ses alınamıyor")
            mesaj("Görüşmede ses alınamıyor. Erişilebilirlik ayarında Görüşme modunun açık olduğunu kontrol edin; karşı tarafın sesi için hoparlörü açın.")
        }
    }

    private fun panelUyari(yazi: String) {
        panelAc(true)
        panel?.findViewById<TextView>(R.id.uyariYazi)?.let {
            it.text = yazi
            it.visibility = View.VISIBLE
            ana.postDelayed({ it.visibility = View.GONE }, 8000)
        }
    }

    override fun onBind(intent: Intent): IBinder? {
        super.onBind(intent)
        return null
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            EYLEM_BASLAT -> baslat(intent)
            EYLEM_DURAKLAT -> { kaydedici?.duraklat(); panelDugmesiniGuncelle(); bildirimGuncelle(null) }
            EYLEM_DEVAM -> { kaydedici?.devam(); panelDugmesiniGuncelle(); bildirimGuncelle(null) }
            EYLEM_DURDUR -> durdur()
        }
        return START_NOT_STICKY
    }

    private fun izinVar(izin: String) =
        ContextCompat.checkSelfPermission(this, izin) == PackageManager.PERMISSION_GRANTED

    private var gorusmeKaydi = false
    private var baslangicMs = 0L

    private fun baslat(intent: Intent) {
        if (calisiyorMu) return
        if (Guncellemeler.eskiMi(this)) {
            mesaj("Bu sürüm artık kullanılamaz. Lütfen güncelleyin.")
            Guncellemeler.bildir(this)
            stopSelf(); return
        }
        gorusmeKaydi = intent.getBooleanExtra(EKSTRA_GORUSME, false)
        baslangicMs = System.currentTimeMillis()
        kanallariOlustur()
        val ayar = Ayarlar(this)
        val kameraAcik = ayar.kamera && izinVar(Manifest.permission.CAMERA) && Settings.canDrawOverlays(this)
        // Her kayıtta cihaz sesi + mikrofon açık; erişilebilirlik açıksa görüşmede de mikrofon alınır
        gorusmeModu = ErisimServisi.acikMi(this)
        val icSesIste = true
        val mikIste = true
        val sesIzni = izinVar(Manifest.permission.RECORD_AUDIO)

        var tur = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (sesIzni) tur = tur or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            if (kameraAcik) tur = tur or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
        }
        try {
            startForeground(BILDIRIM_ID, bildirimOlustur("00:00"), tur)
        } catch (e: Exception) {
            mesaj("Kayıt başlatılamadı: ${e.message}")
            stopSelf(); return
        }

        try {
            val kod = intent.getIntExtra(EKSTRA_KOD, Activity.RESULT_CANCELED)
            val veri = IntentCompat.getParcelableExtra(intent, EKSTRA_VERI, Intent::class.java)
                ?: throw IllegalStateException("Ekran izni alınamadı")
            val mpm = getSystemService(MediaProjectionManager::class.java)
            val p = mpm.getMediaProjection(kod, veri) ?: throw IllegalStateException("Ekran izni alınamadı")
            projeksiyon = p
            p.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { ana.post { durdur() } }
            }, ana)

            // Boyut
            val metrik = resources.displayMetrics
            val (ew, eh) = ekranBoyutu()
            val (w, h) = Kaydedici.boyutHesapla(ew, eh, ayar.cozunurluk, ayar.yatay)
            val temel = if (ayar.cozunurluk >= 1080) 10_000_000 else 6_000_000
            val bit = if (ayar.fps >= 60) temel * 3 / 2 else temel

            // Dosya
            dosyaAdi = Zaman.dosyaAdi()
            val degerler = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, dosyaAdi)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, KLASOR)
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), degerler
            ) ?: throw IllegalStateException("Dosya oluşturulamadı")
            dosyaUri = uri
            val pfd = contentResolver.openFileDescriptor(uri, "rw") ?: throw IllegalStateException("Dosya açılamadı")

            // Görüntülü görüşme kaydında ekran kaydı mikrofonu hiç açmaz: ses kaydediciden gelir,
            // fazladan açılan mikrofon WhatsApp'ın mikrofonunu da bozabiliyordu.
            val k = Kaydedici(p, w, h, metrik.densityDpi, ayar.fps, bit, pfd,
                sesIzni && !gorusmeKaydi, icSesIste, mikIste, gorusmeModu)
            kaydedici = k
            k.baslat()
            calisiyorMu = true
            KayitKutucugu.guncelle(this)

            if (Settings.canDrawOverlays(this)) panelGoster()
            if (kameraAcik) kameraGoster()
            ana.post(sayac)

            val sesBilgi = when {
                k.icSesVar && k.mikrofonVar -> "telefon sesi + mikrofon"
                k.icSesVar -> "sadece telefon sesi"
                k.mikrofonVar -> "sadece mikrofon"
                else -> "sessiz"
            }
            mesaj("Kayıt başladı ($sesBilgi)")
        } catch (e: Exception) {
            mesaj("Kayıt başlatılamadı: ${e.message}")
            temizle()
            dosyaUri?.let { try { contentResolver.delete(it, null, null) } catch (_: Exception) { } }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    @Suppress("DEPRECATION")
    private fun ekranBoyutu(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
            Pair(b.width(), b.height())
        } else {
            val nokta = android.graphics.Point()
            getSystemService(WindowManager::class.java).defaultDisplay.getRealSize(nokta)
            Pair(nokta.x, nokta.y)
        }
    }

    private fun durdur() {
        if (durduruluyor) return
        val k = kaydedici
        if (k == null) { stopSelf(); return }
        durduruluyor = true
        ana.removeCallbacks(sayac)
        katmanlariKaldir()
        Thread {
            val tamam = k.durdur()
            val uri = dosyaUri
            if (uri != null) {
                try {
                    if (tamam) {
                        contentResolver.update(uri, ContentValues().apply {
                            put(MediaStore.Video.Media.IS_PENDING, 0)
                        }, null, null)
                    } else {
                        contentResolver.delete(uri, null, null)
                    }
                } catch (_: Exception) { }
            }
            ana.post {
                if (tamam && gorusmeKaydi && uri != null) {
                    getSharedPreferences("arama", MODE_PRIVATE).edit()
                        .putString(Birlestirici.VIDEO_URI, uri.toString())
                        .putLong(Birlestirici.VIDEO_BAS, if (k.ilkKareDuvarMs > 0) k.ilkKareDuvarMs else baslangicMs)
                        .putLong(Birlestirici.VIDEO_MONO, k.ilkKareMonoUs)
                        .putString(Birlestirici.VIDEO_AD, dosyaAdi)
                        .apply()
                }
                if (tamam) {
                    mesaj("Kayıt kaydedildi: $dosyaAdi")
                    bittiBildirimi()
                } else {
                    mesaj("Kayıt kaydedilemedi" + (k.hata?.let { ": $it" } ?: ""))
                }
                kaydedici = null
                temizle()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }.start()
    }

    private fun temizle() {
        calisiyorMu = false
        KayitKutucugu.guncelle(this)
        ana.removeCallbacks(sayac)
        katmanlariKaldir()
        try { projeksiyon?.stop() } catch (_: Exception) { }
        projeksiyon = null
    }

    override fun onDestroy() {
        if (kaydedici != null && !durduruluyor) {
            // Servis beklenmedik kapanıyorsa kaydı yine de kapat
            val k = kaydedici
            try { k?.durdur() } catch (_: Exception) { }
        }
        temizle()
        super.onDestroy()
    }

    // ---------- Yüzen panel ----------

    private fun katmanParam(w: Int, h: Int) = WindowManager.LayoutParams(
        w, h,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    @SuppressLint("InflateParams")
    private fun panelGoster() {
        val pencere = getSystemService(WindowManager::class.java)
        wm = pencere
        val v = LayoutInflater.from(this).inflate(R.layout.yuzen_panel, null)
        val lp = katmanParam(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT)
            .apply { x = 0; y = dp(160) }
        panelLp = lp
        v.findViewById<ImageButton>(R.id.duraklatDugme).setOnClickListener {
            val k = kaydedici ?: return@setOnClickListener
            if (k.duraklatildi) k.devam() else k.duraklat()
            panelDugmesiniGuncelle(); bildirimGuncelle(null)
            kapanmayiErtele()
        }
        v.findViewById<ImageButton>(R.id.durdurDugme).setOnClickListener { durdur() }
        surukle(v.findViewById(R.id.tutamak), v, lp, sekmeMi = false)
        surukle(v.findViewById(R.id.sekme), v, lp, sekmeMi = true)
        try { pencere.addView(v, lp); panel = v } catch (_: Exception) { return }
        // İlk birkaç saniye açık kalır, sonra kenarda küçük oka dönüşür
        v.post { kenaraYapistir() }
        kapanmayiErtele()
    }

    private var panelLp: WindowManager.LayoutParams? = null
    private var sagda = false
    private val kapat = Runnable { panelAc(false) }

    private fun kapanmayiErtele() {
        ana.removeCallbacks(kapat)
        ana.postDelayed(kapat, 4000)
    }

    /** true: düğmeler görünür, false: kenarda ok. */
    private fun panelAc(ac: Boolean) {
        val v = panel ?: return
        v.findViewById<View>(R.id.acikPanel).visibility = if (ac) View.VISIBLE else View.GONE
        v.findViewById<View>(R.id.sekme).visibility = if (ac) View.GONE else View.VISIBLE
        v.findViewById<android.widget.ImageView>(R.id.sekmeOk)
            .setImageResource(if (sagda) R.drawable.ic_ok_sol else R.drawable.ic_ok_sag)
        if (ac) kapanmayiErtele() else ana.removeCallbacks(kapat)
        v.post { kenaraYapistir() }
    }

    private fun kenaraYapistir() {
        val v = panel ?: return
        val lp = panelLp ?: return
        val ekranW = resources.displayMetrics.widthPixels
        lp.x = if (sagda) (ekranW - v.width).coerceAtLeast(0) else 0
        try { wm?.updateViewLayout(v, lp) } catch (_: Exception) { }
    }

    private fun panelDugmesiniGuncelle() {
        val k = kaydedici ?: return
        panel?.findViewById<ImageButton>(R.id.duraklatDugme)
            ?.setImageResource(if (k.duraklatildi) R.drawable.ic_devam else R.drawable.ic_duraklat)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun surukle(tutamak: View, kok: View, lp: WindowManager.LayoutParams, sekmeMi: Boolean) {
        var bx = 0; var by = 0; var tx = 0f; var ty = 0f; var oynadi = false
        tutamak.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { bx = lp.x; by = lp.y; tx = e.rawX; ty = e.rawY; oynadi = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - tx; val dy = e.rawY - ty
                    if (oynadi || abs(dx) > dp(6) || abs(dy) > dp(6)) {
                        oynadi = true
                        lp.x = bx + dx.toInt(); lp.y = by + dy.toInt()
                        try { wm?.updateViewLayout(kok, lp) } catch (_: Exception) { }
                        ana.removeCallbacks(kapat)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (oynadi) {
                        sagda = e.rawX > resources.displayMetrics.widthPixels / 2f
                        if (sekmeMi) panelAc(false) else { kenaraYapistir(); kapanmayiErtele() }
                    } else if (sekmeMi) {
                        panelAc(true)
                    } else {
                        panelAc(false)
                    }
                    true
                }
                else -> true
            }
        }
    }

    // ---------- Ön kamera penceresi ----------

    private fun kameraGoster() {
        val pencere = getSystemService(WindowManager::class.java)
        wm = pencere
        val kutu = FrameLayout(this).apply {
            setBackgroundResource(R.drawable.kamera_arka)
            setPadding(dp(2), dp(2), dp(2), dp(2))
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(20).toFloat())
                }
            }
            clipToOutline = true
        }
        val onizleme = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
        kutu.addView(onizleme, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        val ekran = resources.displayMetrics
        val lp = katmanParam(dp(120), dp(160)).apply {
            x = ekran.widthPixels - dp(132); y = dp(140)
        }
        kameraSurukle(kutu, lp)
        try { pencere.addView(kutu, lp); kameraKutusu = kutu } catch (_: Exception) { return }

        val gelecek = ProcessCameraProvider.getInstance(this)
        gelecek.addListener({
            try {
                val s = gelecek.get()
                kameraSaglayici = s
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(onizleme.surfaceProvider) }
                s.unbindAll()
                s.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, preview)
            } catch (e: Exception) {
                mesaj("Ön kamera açılamadı")
            }
        }, ContextCompat.getMainExecutor(this))
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun kameraSurukle(kok: View, lp: WindowManager.LayoutParams) {
        var bx = 0; var by = 0; var tx = 0f; var ty = 0f
        kok.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { bx = lp.x; by = lp.y; tx = e.rawX; ty = e.rawY }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = bx + (e.rawX - tx).toInt(); lp.y = by + (e.rawY - ty).toInt()
                    try { wm?.updateViewLayout(kok, lp) } catch (_: Exception) { }
                }
            }
            true
        }
    }

    private fun katmanlariKaldir() {
        ana.removeCallbacks(kapat)
        try { kameraSaglayici?.unbindAll() } catch (_: Exception) { }
        kameraSaglayici = null
        panel?.let { try { wm?.removeView(it) } catch (_: Exception) { } }
        kameraKutusu?.let { try { wm?.removeView(it) } catch (_: Exception) { } }
        panel = null; kameraKutusu = null
    }

    // ---------- Bildirimler ----------

    private fun kanallariOlustur() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(KANAL, "Kayıt sürüyor", NotificationManager.IMPORTANCE_LOW).apply {
            setShowBadge(false)
        })
        nm.createNotificationChannel(NotificationChannel(KANAL_BITTI, "Kayıt tamamlandı", NotificationManager.IMPORTANCE_DEFAULT))
    }

    private fun servisNiyeti(eylem: String, istek: Int) = PendingIntent.getService(
        this, istek, Intent(this, KayitServisi::class.java).setAction(eylem),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private var sonSure = "00:00"

    private fun bildirimOlustur(sure: String): Notification {
        val duraklatildi = kaydedici?.duraklatildi == true
        val ac = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val b = NotificationCompat.Builder(this, KANAL)
            .setSmallIcon(R.drawable.ic_bildirim)
            .setContentTitle(if (duraklatildi) "Kayıt duraklatıldı" else "Ekran kaydediliyor")
            .setContentText("Süre: $sure")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(ac)
            .setColor(0xFFE53935.toInt())
        if (duraklatildi) b.addAction(R.drawable.ic_devam, "Devam et", servisNiyeti(EYLEM_DEVAM, 2))
        else b.addAction(R.drawable.ic_duraklat, "Duraklat", servisNiyeti(EYLEM_DURAKLAT, 1))
        b.addAction(R.drawable.ic_durdur, "Durdur", servisNiyeti(EYLEM_DURDUR, 3))
        return b.build()
    }

    private fun bildirimGuncelle(sure: String?) {
        if (sure != null) {
            if (sure == sonSure) return
            sonSure = sure
        }
        if (!calisiyorMu) return
        try {
            getSystemService(NotificationManager::class.java).notify(BILDIRIM_ID, bildirimOlustur(sonSure))
        } catch (_: Exception) { }
    }

    private fun bittiBildirimi() {
        val ac = PendingIntent.getActivity(
            this, 5, Intent(this, KayitlarActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(this, KANAL_BITTI)
            .setSmallIcon(R.drawable.ic_bildirim)
            .setContentTitle("Kayıt kaydedildi")
            .setContentText("$dosyaAdi • izlemek için dokunun")
            .setAutoCancel(true)
            .setContentIntent(ac)
            .build()
        try { getSystemService(NotificationManager::class.java).notify(BILDIRIM_BITTI_ID, n) } catch (_: SecurityException) { }
    }

    private fun mesaj(m: String) {
        ana.post { Toast.makeText(applicationContext, m, Toast.LENGTH_LONG).show() }
    }
}

fun Context.kayitServisiniBaslat(kod: Int, veri: Intent, gorusme: Boolean = false) {
    val i = Intent(this, KayitServisi::class.java)
        .setAction(KayitServisi.EYLEM_BASLAT)
        .putExtra(KayitServisi.EKSTRA_GORUSME, gorusme)
        .putExtra(KayitServisi.EKSTRA_KOD, kod)
        .putExtra(KayitServisi.EKSTRA_VERI, veri)
    ContextCompat.startForegroundService(this, i)
}
