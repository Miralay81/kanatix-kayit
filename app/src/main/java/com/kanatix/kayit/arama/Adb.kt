package com.kanatix.kayit.arama

import android.content.Context
import android.os.Build
import android.util.Log
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.android.AdbMdns
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.ByteArrayInputStream
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.security.auth.x500.X500Principal

/**
 * Telefonun kendi "Kablosuz hata ayıklama"sına 127.0.0.1 üzerinden bağlanır.
 * Hiçbir şey telefon dışına çıkmaz. (Yöntem: JemRec, Apache 2.0)
 */
object Adb {
    private const val ETIKET = "KanatixAdb"
    const val YEREL = "127.0.0.1"
    private const val ANAHTAR = "adb_anahtar.der"
    private const val SERTIFIKA = "adb_sertifika.der"

    private class Kimlik(val anahtar: PrivateKey, val sertifika: Certificate)

    @Volatile private var kimlik: Kimlik? = null
    @Volatile private var yonetici: Yonetici? = null

    private class Yonetici(private val k: Kimlik) : AbsAdbConnectionManager() {
        init {
            api = Build.VERSION.SDK_INT
            setTimeout(10, TimeUnit.SECONDS)
        }
        override fun getPrivateKey(): PrivateKey = k.anahtar
        override fun getCertificate(): Certificate = k.sertifika
        override fun getDeviceName(): String = "Kanatix Kayıt"
    }

    fun eslesmisMi(ctx: Context) =
        File(ctx.filesDir, ANAHTAR).exists() && File(ctx.filesDir, SERTIFIKA).exists() &&
            ctx.getSharedPreferences("arama", Context.MODE_PRIVATE).getBoolean("eslesti", false)

    fun eslestiIsaretle(ctx: Context, deger: Boolean) {
        ctx.getSharedPreferences("arama", Context.MODE_PRIVATE).edit().putBoolean("eslesti", deger).apply()
    }

    @Synchronized
    private fun kimlik(ctx: Context): Kimlik {
        kimlik?.let { return it }
        val af = File(ctx.filesDir, ANAHTAR)
        val sf = File(ctx.filesDir, SERTIFIKA)
        if (af.exists() && sf.exists()) {
            try {
                val a = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(af.readBytes()))
                val s = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(sf.readBytes()))
                return Kimlik(a, s).also { kimlik = it }
            } catch (e: Exception) {
                Log.w(ETIKET, "Kayıtlı anahtar okunamadı, yenisi oluşturuluyor", e)
            }
        }
        val uretici = KeyPairGenerator.getInstance("RSA")
        uretici.initialize(2048, SecureRandom())
        val cift = uretici.generateKeyPair()
        val simdi = System.currentTimeMillis()
        val ad = X500Name(X500Principal("CN=Kanatix Kayit, O=Kanatix, C=TR").name)
        val yapici = JcaX509v3CertificateBuilder(
            ad, BigInteger(64, SecureRandom()), Date(simdi - 86_400_000L),
            Date(simdi + 30L * 365 * 86_400_000L), ad, cift.public
        )
        val tutucu = yapici.build(JcaContentSignerBuilder("SHA256withRSA").build(cift.private))
        val s = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(tutucu.encoded))
        af.writeBytes(cift.private.encoded)
        sf.writeBytes(s.encoded)
        return Kimlik(cift.private, s).also { kimlik = it }
    }

    @Synchronized
    private fun yonetici(ctx: Context): Yonetici =
        yonetici ?: Yonetici(kimlik(ctx.applicationContext)).also { yonetici = it }

    /** mDNS ile telefonun kendi hata ayıklama kapısını bulur (eşleştirme ya da bağlantı). */
    fun kapiBul(ctx: Context, tur: String, zamanAsimiMs: Long): Int {
        val k = Kapi.mdns(ctx, tur, zamanAsimiMs)
        Gunluk.yaz("mDNS ($tur): " + (if (k.isEmpty()) "yok" else k.joinToString()))
        return k.lastOrNull() ?: -1
    }

    /** Eşleştirme kodunu telefona verir. */
    fun eslestir(ctx: Context, port: Int, kod: String): Boolean {
        val tamam = yonetici(ctx).pair(YEREL, port, kod.trim())
        Gunluk.yaz("Eşleştirme kapı $port: " + if (tamam) "tamam" else "olmadı")
        return tamam
    }

    private fun sonKapi(ctx: Context) = ctx.getSharedPreferences("arama", Context.MODE_PRIVATE).getInt("sonKapi", -1)
    private fun sonKapiYaz(ctx: Context, p: Int) =
        ctx.getSharedPreferences("arama", Context.MODE_PRIVATE).edit().putInt("sonKapi", p).apply()

    var sonBaglantiOzeti = ""
        private set

    /** Kablosuz hata ayıklamaya bağlanır: son kapı, mDNS, sonra yerel tarama. */
    @Synchronized
    fun baglan(ctx: Context): Boolean {
        val y = yonetici(ctx)
        if (y.isConnected) return true
        val denenen = LinkedHashSet<Int>()
        fun dene(p: Int, nereden: String): Boolean {
            if (p <= 0 || !denenen.add(p)) return false
            val cevap = Kapi.dene(p)
            Gunluk.yaz("Kapı $p ($nereden): $cevap")
            if (cevap != Kapi.Cevap.ADBD) return false
            return try {
                val is_ = isci.submit<Boolean> { y.connect(YEREL, p) }
                val tamam = try { is_.get(15, java.util.concurrent.TimeUnit.SECONDS) }
                    catch (e: java.util.concurrent.TimeoutException) { is_.cancel(true); kes(ctx); Gunluk.yaz("Kapı $p bağlantı zaman aşımı"); false }
                Gunluk.yaz("Kapı $p bağlantı: " + if (tamam) "tamam" else "reddedildi")
                if (tamam) sonKapiYaz(ctx, p)
                tamam
            } catch (e: Exception) {
                Gunluk.yaz("Kapı $p bağlantı hatası: ${e.javaClass.simpleName} ${e.message ?: ""}")
                false
            }
        }
        if (dene(sonKapi(ctx), "son kullanılan")) { sonBaglantiOzeti = "son kapı"; return true }
        val mdns = Kapi.mdns(ctx, AdbMdns.SERVICE_TYPE_TLS_CONNECT, 6000)
        Gunluk.yaz("mDNS kapıları: " + (if (mdns.isEmpty()) "yok" else mdns.joinToString()))
        for (p in mdns) if (dene(p, "mDNS")) { sonBaglantiOzeti = "mDNS $p"; return true }
        Gunluk.yaz("Yerel kapılar taranıyor…")
        val bulunan = Kapi.tara(denenen)
        Gunluk.yaz("Tarama sonucu: " + if (bulunan > 0) "$bulunan" else "bulunamadı")
        if (dene(bulunan, "tarama")) { sonBaglantiOzeti = "tarama $bulunan"; return true }
        sonBaglantiOzeti = "bağlanılamadı (mDNS: ${mdns.size} kapı, tarama: ${if (bulunan > 0) bulunan else "yok"})"
        return false
    }

    fun bagliMi(ctx: Context) = try { yonetici(ctx).isConnected } catch (_: Exception) { false }

    fun kes(ctx: Context) {
        try { yonetici(ctx).disconnect() } catch (_: Exception) { }
    }

    private val isci = java.util.concurrent.Executors.newCachedThreadPool { r -> Thread(r, "kanatix-adb").apply { isDaemon = true } }

    /**
     * Kabukta bir komut çalıştırır ve çıktısını döndürür. Süre sınırlı: hata ayıklama hizmeti
     * komut sırasında yeniden başlarsa (ekran kilidi/USB değişimi) okuma sonsuza dek bekliyordu ve
     * "Başlatılıyor…" takılı kalıyordu (2026-12-20 telefonda görüldü). Süre dolunca bağlantı kesilir.
     */
    fun calistir(ctx: Context, komut: String, sureMs: Long = 20_000): String {
        val is_ = isci.submit<String> { calistirIcten(ctx, komut) }
        return try {
            is_.get(sureMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (e: java.util.concurrent.TimeoutException) {
            is_.cancel(true)
            Gunluk.yaz("Hata ayıklama komutu yanıt vermedi (${sureMs / 1000} sn), bağlantı kesiliyor")
            kes(ctx)
            throw IllegalStateException("Hata ayıklama bağlantısı yanıt vermedi")
        } catch (e: java.util.concurrent.ExecutionException) {
            kes(ctx)
            throw (e.cause as? Exception) ?: e
        }
    }

    private fun calistirIcten(ctx: Context, komut: String): String {
        val akis = yonetici(ctx).openStream("shell:$komut")
        val cikti = StringBuilder()
        akis.openInputStream().use { giris ->
            val tampon = ByteArray(8192)
            while (true) {
                val n = try { giris.read(tampon) } catch (_: Exception) { -1 }
                if (n < 0) break
                cikti.append(String(tampon, 0, n, Charsets.UTF_8))
            }
        }
        try { akis.close() } catch (_: Exception) { }
        return cikti.toString()
    }
}
