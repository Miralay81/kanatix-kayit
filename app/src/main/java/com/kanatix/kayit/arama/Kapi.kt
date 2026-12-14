package com.kanatix.kayit.arama

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * Telefonun kendi hata ayıklama kapısını (adbd) bulur: önce mDNS ile duyurulan
 * kapılar denenir, bulunamazsa 127.0.0.1 üzerindeki kapılar taranır.
 * (Yöntem: JemRec AdbdFinder/LoopbackProbe, Apache 2.0)
 */
object Kapi {
    private const val CNXN = 0x4e584e43
    private const val STLS = 0x534c5453

    enum class Cevap { ADBD, BASKA, KAPALI, ZAMAN_ASIMI }

    private fun baglantiMesaji(): ByteArray {
        val kimlik = "host::\u0000".toByteArray(Charsets.US_ASCII)
        val toplam = kimlik.sumOf { it.toInt() and 0xff }
        return ByteBuffer.allocate(24 + kimlik.size).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(CNXN).putInt(0x01000001).putInt(4096).putInt(kimlik.size)
            .putInt(toplam).putInt(CNXN.inv()).put(kimlik).array()
    }

    /** Bu kapıda hata ayıklama (TLS isteyen adbd) mı dinliyor? */
    fun dene(port: Int, baglanMs: Int = 200, cevapMs: Int = 300): Cevap {
        val s = Socket()
        try {
            s.connect(InetSocketAddress("127.0.0.1", port), baglanMs)
        } catch (_: SocketTimeoutException) { s.close(); return Cevap.ZAMAN_ASIMI
        } catch (_: IOException) { s.close(); return Cevap.KAPALI }
        s.use {
            return try {
                it.soTimeout = cevapMs
                it.getOutputStream().apply { write(baglantiMesaji()); flush() }
                val bas = ByteArray(24)
                var okunan = 0
                val g = it.getInputStream()
                while (okunan < 24) { val n = g.read(bas, okunan, 24 - okunan); if (n < 0) break; okunan += n }
                val b = ByteBuffer.wrap(bas).order(ByteOrder.LITTLE_ENDIAN)
                if (okunan == 24 && b.getInt(0) == STLS && b.getInt(20) == STLS.inv()) Cevap.ADBD else Cevap.BASKA
            } catch (_: IOException) { Cevap.BASKA }
        }
    }

    /** mDNS ile duyurulan kapılar (tür: _adb-tls-connect._tcp ya da _adb-tls-pairing._tcp). */
    fun mdns(ctx: Context, tur: String, sureMs: Long): List<Int> {
        val nsd = ctx.applicationContext.getSystemService(NsdManager::class.java) ?: return emptyList()
        val kapilar = LinkedBlockingQueue<Int>()
        val bekleyen = ArrayDeque<NsdServiceInfo>()
        var cozuluyor = false
        val kilit = Any()
        lateinit var sonraki: () -> Unit
        sonraki = {
            val hizmet = synchronized(kilit) {
                if (cozuluyor) null else bekleyen.removeFirstOrNull()?.also { cozuluyor = true }
            }
            if (hizmet != null) {
                try {
                    @Suppress("DEPRECATION")
                    nsd.resolveService(hizmet, object : NsdManager.ResolveListener {
                        override fun onServiceResolved(h: NsdServiceInfo) {
                            if (h.port > 0) kapilar.offer(h.port)
                            synchronized(kilit) { cozuluyor = false }; sonraki()
                        }
                        override fun onResolveFailed(h: NsdServiceInfo, kod: Int) {
                            synchronized(kilit) { cozuluyor = false }
                            if (kod == NsdManager.FAILURE_ALREADY_ACTIVE) synchronized(kilit) { bekleyen.addFirst(hizmet) }
                            Thread.sleep(150); sonraki()
                        }
                    })
                } catch (_: Exception) { synchronized(kilit) { cozuluyor = false } }
            }
        }
        val dinleyici = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(t: String) {}
            override fun onDiscoveryStopped(t: String) {}
            override fun onStartDiscoveryFailed(t: String, k: Int) { Gunluk.yaz("mDNS başlamadı ($k)") }
            override fun onStopDiscoveryFailed(t: String, k: Int) {}
            override fun onServiceLost(h: NsdServiceInfo) {}
            override fun onServiceFound(h: NsdServiceInfo) { synchronized(kilit) { bekleyen.addLast(h) }; sonraki() }
        }
        try { nsd.discoverServices(tur, NsdManager.PROTOCOL_DNS_SD, dinleyici) } catch (_: Exception) { return emptyList() }
        val sonuc = LinkedHashSet<Int>()
        val bitis = System.currentTimeMillis() + sureMs
        while (System.currentTimeMillis() < bitis) {
            val p = kapilar.poll(bitis - System.currentTimeMillis(), TimeUnit.MILLISECONDS) ?: break
            sonuc += p
            if (tur.contains("connect") && dene(p) == Cevap.ADBD) break
        }
        try { nsd.stopServiceDiscovery(dinleyici) } catch (_: Exception) { }
        sonuc += kapilar
        return sonuc.toList()
    }

    /** 127.0.0.1 üzerindeki geçici kapıları tarayıp adbd'yi bulur. */
    fun tara(haric: Set<Int> = emptySet(), butceMs: Long = 12_000): Int {
        if (dene(1) == Cevap.ZAMAN_ASIMI) { Gunluk.yaz("Tarama yapılamadı (yerel bağlantı engelli)"); return -1 }
        val sira = AtomicInteger(32768)
        val bulunan = AtomicInteger(0)
        val bitis = System.currentTimeMillis() + butceMs
        val iscilar = (1..32).map {
            thread(isDaemon = true) {
                while (bulunan.get() == 0 && System.currentTimeMillis() < bitis) {
                    val p = sira.getAndIncrement()
                    if (p > 60999) break
                    if (p in haric) continue
                    if (dene(p) == Cevap.ADBD) bulunan.compareAndSet(0, p)
                }
            }
        }
        iscilar.forEach { it.join(butceMs + 1000) }
        return bulunan.get().takeIf { it > 0 } ?: -1
    }
}
