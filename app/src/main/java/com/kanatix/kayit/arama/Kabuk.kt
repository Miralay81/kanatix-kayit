package com.kanatix.kayit.arama

import android.content.Context
import android.util.Log
import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Görüşme sesini alan kabuk kaydedicisi (kabuk/ klasöründeki program,
 * JemRec'in ses alma kısmı) ile konuşur. Kaydedici "shell" kullanıcısı olarak
 * çalışır, görüşmeleri kendisi /data/local/tmp içine yazar; uygulama sonra alır.
 */
object Kabuk {
    private const val ETIKET = "KanatixKabuk"
    const val PORT = 28481
    private const val VARLIK = "kanatix-kabuk.jar"
    private const val CIHAZ_YOLU = "/data/local/tmp/kanatix-kabuk.jar"
    private const val GUNLUK = "/data/local/tmp/kanatix-kabuk.out"
    private const val ANA_SINIF = "com.jemcik.jemrec.shell.Main"

    /** Görüşmesi kaydedilecek internet uygulamaları (Android 14+). */
    const val UYGULAMALAR = "com.whatsapp,com.whatsapp.w4b,org.telegram.messenger,org.thunderdog.challegram," +
        "com.turkcell.bip,com.facebook.orca,com.facebook.mlite,com.instagram.android,com.viber.voip," +
        "org.thoughtcrime.securesms,com.google.android.apps.tachyon,com.google.android.apps.meetings," +
        "com.skype.raider,com.microsoft.teams,us.zoom.videomeetings,com.discord,jp.naver.line.android," +
        "com.imo.android.imoim,com.snapchat.android"

    fun belirtec(ctx: Context): String {
        val p = ctx.getSharedPreferences("arama", Context.MODE_PRIVATE)
        p.getString("belirtec", null)?.let { return it }
        val b = ByteArray(24).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        p.edit().putString("belirtec", b).apply()
        return b
    }

    private fun soket(zamanAsimi: Int = 4000): Socket {
        val s = Socket()
        s.connect(InetSocketAddress("127.0.0.1", PORT), 2000)
        s.soTimeout = zamanAsimi
        return s
    }

    /** Kaydedici çalışıyor mu? */
    fun calisiyorMu(): Boolean = try {
        soket(2000).use { s ->
            s.getOutputStream().apply { write('P'.code); flush() }
            val satir = s.getInputStream().bufferedReader().readLine() ?: ""
            satir.startsWith("PONG")
        }
    } catch (_: Exception) { false }

    /** Kaydedici çalışıyor VE bizim belirtecimizi tanıyor mu? */
    fun dogrulanmisMi(ctx: Context): Boolean = try {
        komut(ctx, 'L'.code, 4000) { it.getInputStream().bufferedReader().readLines() }; true
    } catch (e: Exception) {
        Gunluk.yaz("Kaydedici kimlik kontrolü olmadı: ${e.message ?: e.javaClass.simpleName}"); false
    }

    /** Kaydedicinin kendi günlüğünün son satırları (bağlıysa). */
    fun kayitciGunlugu(ctx: Context, satir: Int = 60): String = try {
        if (!Adb.bagliMi(ctx) && !Adb.baglan(ctx)) "(hata ayıklamaya bağlanılamadı)"
        else Adb.calistir(ctx,
            "echo '[şimdiki]'; tail -n $satir $GUNLUK 2>&1; echo; echo '[önceki]'; tail -n $satir $GUNLUK.1 2>&1; " +
            "echo; echo '[ayarlar]'; echo usb=$(settings get global adb_enabled) kablosuz=$(settings get global adb_wifi_enabled); " +
            "ls -la /data/local/tmp 2>&1 | grep -i kanatix; " +
            "echo; echo '[sistem günlüğü]'; logcat -d -t 2000 2>/dev/null | grep -iE 'kanatix|jemrec|app_process|adbd' | tail -n 60")
    } catch (e: Exception) { "(okunamadı: ${e.message})" }

    /** Hata ayıklama bağlantısı üzerinden kaydediciyi başlatır. */
    fun baslat(ctx: Context): String? {
        Gunluk.yaz("Kaydedici başlatılıyor")
        if (!Adb.bagliMi(ctx) && !Adb.baglan(ctx)) return "Kablosuz hata ayıklamaya bağlanılamadı — ${Adb.sonBaglantiOzeti}"
        // Eski kopyayı kapat
        try { komut(ctx, 'Q'.code) { } } catch (_: Exception) { }
        Adb.calistir(ctx, "pkill -f $ANA_SINIF; true")

        val dizin = ctx.getExternalFilesDir(null) ?: return "Dosya klasörü yok"
        val hazir = File(dizin, VARLIK)
        ctx.assets.open(VARLIK).use { g -> hazir.outputStream().use { g.copyTo(it) } }
        val kopya = Adb.calistir(ctx, "cp '${hazir.absolutePath}' $CIHAZ_YOLU && chmod 600 $CIHAZ_YOLU && echo tamam")
        if (!kopya.contains("tamam")) { Gunluk.yaz("Kopyalama: $kopya"); return "Kaydedici kopyalanamadı: $kopya" }

        // Ayar yazma izni: uygulama hata ayıklamayı kendisi açık tutabilsin
        Adb.calistir(ctx, "pm grant ${ctx.packageName} android.permission.WRITE_SECURE_SETTINGS 2>&1; true")
        // USB hata ayıklama açık kalsın: Wi-Fi gidip kablosuz hata ayıklama kapanınca
        // hata ayıklama hizmeti (ve onun başlattığı kaydedici) kapanmasın. (JemRec'in bulgusu)
        Adb.calistir(ctx, "settings put global adb_enabled 1; true")

        for (deneme in 1..2) {
            // pkill ayrı komut: aynı satırda olsa kendi kabuğunu da öldürür
            Adb.calistir(ctx, "pkill -f $ANA_SINIF; true")
            Adb.calistir(
                ctx,
                "mv -f $GUNLUK $GUNLUK.1 2>/dev/null; " +
                    "JEMREC_TOKEN=${belirtec(ctx)} JEMREC_MODE=1 KANATIX_VOIP_SOR=1 JEMREC_VOIP=$UYGULAMALAR JEMREC_TRACK=0 " +
                    "CLASSPATH=$CIHAZ_YOLU setsid nohup app_process / $ANA_SINIF $PORT " +
                    "< /dev/null > $GUNLUK 2>&1 &"
            )
            repeat(48) {
                Thread.sleep(250)
                if (calisiyorMu()) { Gunluk.yaz("Kaydedici başladı (deneme $deneme, ${(it + 1) * 250} ms)"); return null }
            }
            val gunluk = try { Adb.calistir(ctx, "tail -n 15 $GUNLUK") } catch (_: Exception) { "" }
            Log.w(ETIKET, "Kaydedici başlamadı: $gunluk")
            Gunluk.yaz("Kaydedici başlamadı (deneme $deneme):\n$gunluk")
        }
        return "Kaydedici başlamadı"
    }

    // ---------- Kimlik doğrulamalı komutlar ----------

    private fun mac(anahtar: ByteArray, etiket: String, a: ByteArray, b: ByteArray): ByteArray {
        val m = Mac.getInstance("HmacSHA256")
        m.init(SecretKeySpec(anahtar, "HmacSHA256"))
        m.update(etiket.toByteArray(Charsets.UTF_8)); m.update(a); m.update(b)
        return m.doFinal()
    }

    private fun <T> komut(ctx: Context, kod: Int, zamanAsimi: Int = 8000, blok: (Socket) -> T): T {
        soket(zamanAsimi).use { s ->
            val cikis = s.getOutputStream()
            val giris = DataInputStream(s.getInputStream())
            val anahtar = belirtec(ctx).toByteArray(Charsets.UTF_8)
            val benim = ByteArray(16).also { SecureRandom().nextBytes(it) }
            cikis.write('A'.code); cikis.write(benim); cikis.flush()
            val onun = ByteArray(16); giris.readFully(onun)
            val kanit = ByteArray(32); giris.readFully(kanit)
            if (!java.security.MessageDigest.isEqual(kanit, mac(anahtar, "jemrec-daemon", benim, onun)))
                throw IllegalStateException("Kaydedici kimliği doğrulanamadı")
            cikis.write(mac(anahtar, "jemrec-client", benim, onun))
            cikis.write(kod); cikis.flush()
            return blok(s)
        }
    }

    private fun adYaz(cikis: OutputStream, ad: String) {
        val b = ad.toByteArray(Charsets.UTF_8)
        cikis.write(b.size shr 8 and 0xff); cikis.write(b.size and 0xff); cikis.write(b); cikis.flush()
    }

    /** Bitmiş kayıtların adları. */
    fun listele(ctx: Context): List<String> = komut(ctx, 'L'.code) { s ->
        s.getInputStream().bufferedReader().readLines()
            .filter { it.startsWith("kanatix_kayit_") && it.endsWith(".dat") }
    }

    /** Bir kaydı dosyaya indirir. Yoksa false. */
    fun getir(ctx: Context, ad: String, hedef: File): Boolean = komut(ctx, 'F'.code, 60_000) { s ->
        adYaz(s.getOutputStream(), ad)
        val g = DataInputStream(s.getInputStream())
        val bas = ByteArray(8); g.readFully(bas, 0, 4)
        if (String(bas, 0, 4, Charsets.US_ASCII) == "gone") return@komut false
        g.readFully(bas, 4, 4)
        var kalan = java.nio.ByteBuffer.wrap(bas).long
        hedef.outputStream().use { o ->
            val t = ByteArray(64 * 1024)
            while (kalan > 0) {
                val n = g.read(t, 0, minOf(t.size.toLong(), kalan).toInt())
                if (n < 0) throw java.io.EOFException("Kayıt yarım geldi")
                o.write(t, 0, n); kalan -= n
            }
        }
        true
    }

    fun sil(ctx: Context, ad: String) = komut(ctx, 'D'.code) { s ->
        adYaz(s.getOutputStream(), ad)
        s.getInputStream().bufferedReader().readLine()
    }

    /** Sorulan görüşmede "Kaydet" denince kaydı başlatır. Kayıt adı ya da boş döner. */
    fun simdiKaydet(ctx: Context): String = komut(ctx, 'S'.code) { it.getInputStream().bufferedReader().readLine() ?: "" }

    /** Kaydediciyi kapatır. */
    /** Başlatmadan sonra kablosuz hata ayıklamayı kaydedicinin kendisine kapattırır (JemRec "I" komutu).
     *  USB hata ayıklama açıkken kapatmak kaydediciyi öldürmez; Wi-Fi gidince hata ayıklama hizmeti
     *  yeniden başlamaz, kaydedici de yaşamaya devam eder. Cevap: "WIRELESS off", "WIRELESS usb-off" vb. */
    fun kablosuzuKapat(ctx: Context): String = komut(ctx, 'I'.code) { it.getInputStream().bufferedReader().readLine() ?: "" }

    /** Android'in eşleşmeyi 7 gün sonra unutmasını kapattırır (JemRec "J" komutu, "Keep paired"). */
    fun eslesmeyiKoru(ctx: Context): String = komut(ctx, 'J'.code) { s ->
        s.getOutputStream().apply { write(1); flush() }
        s.getInputStream().bufferedReader().readLine() ?: ""
    }

    /** JemRec "U" komutu: 0 = Varsayılan USB yapılandırmasını oku, 1 = "Veri aktarımı yok" yap.
     *  Cevap: "USB default N" (0 = veri yok), "USB setting" (yazılacak), "USB busy", "USB unreadable". */
    fun usbVarsayilan(ctx: Context, deger: Int): String = komut(ctx, 'U'.code) { s ->
        s.getOutputStream().apply { write(deger); flush() }
        s.getInputStream().bufferedReader().readLine() ?: ""
    }

    fun kapat(ctx: Context) = try { komut(ctx, 'Q'.code) { it.getInputStream().bufferedReader().readLine() } } catch (_: Exception) { null }

    fun okuHepsi(g: InputStream) = g.readBytes()
}
