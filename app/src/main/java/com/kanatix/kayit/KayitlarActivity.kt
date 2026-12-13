package com.kanatix.kayit

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.util.LruCache
import android.util.Size
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.concurrent.Executors

class KayitlarActivity : AppCompatActivity() {

    companion object {
        const val EKSTRA_GORUSME = "gorusme"
    }

    private var gorusme = false

    private lateinit var liste: RecyclerView
    private lateinit var bosYazi: TextView
    private lateinit var sayiYazi: TextView
    private val uyarlayici = Uyarlayici()
    private val isci = Executors.newFixedThreadPool(2)
    private val onizlemeler = LruCache<String, Bitmap>(60)

    private val izinIstegi = registerForActivityResult(ActivityResultContracts.RequestPermission()) { yukle() }

    private val silmeOnayi = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { s ->
        if (s.resultCode == Activity.RESULT_OK) {
            Toast.makeText(this, "Kayıt silindi", Toast.LENGTH_SHORT).show()
        }
        yukle()
    }

    private val oynatici = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { yukle() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_kayitlar)
        kenarBosluklari()
        liste = findViewById(R.id.liste)
        bosYazi = findViewById(R.id.bosYazi)
        sayiYazi = findViewById(R.id.sayiYazi)
        findViewById<ImageButton>(R.id.geriDugme).setOnClickListener { finish() }
        liste.layoutManager = LinearLayoutManager(this)
        liste.adapter = uyarlayici

        gorusme = intent.getBooleanExtra(EKSTRA_GORUSME, false)
        val sekmeEkran = findViewById<com.google.android.material.button.MaterialButton>(R.id.sekmeEkran)
        val sekmeGorusme = findViewById<com.google.android.material.button.MaterialButton>(R.id.sekmeGorusme)
        val grup = findViewById<com.google.android.material.button.MaterialButtonToggleGroup>(R.id.sekmeler)
        grup.check(if (gorusme) R.id.sekmeGorusme else R.id.sekmeEkran)
        grup.addOnButtonCheckedListener { _, id, secili ->
            if (secili) {
                gorusme = id == R.id.sekmeGorusme
                onizlemeler.evictAll()
                yukle()
            }
        }
        sekmeEkran.text = "Ekran kayıtları"
        sekmeGorusme.text = "Görüşmeler"

        val izin = Manifest.permission.READ_MEDIA_VIDEO
        if (ContextCompat.checkSelfPermission(this, izin) != PackageManager.PERMISSION_GRANTED) {
            izinIstegi.launch(izin)
        } else yukle()
    }

    override fun onResume() {
        super.onResume()
        if (Guncellemeler.engelle(this)) return
        if (uyarlayici.itemCount > 0) yukle()
    }

    override fun onDestroy() {
        isci.shutdownNow()
        super.onDestroy()
    }

    private fun yukle() {
        isci.execute {
            val g = gorusme
            val kayitlar = try { KayitIslemleri.listele(this, g) } catch (_: Exception) { emptyList() }
            runOnUiThread {
                uyarlayici.ayarla(kayitlar)
                bosYazi.text = if (g) "Henüz görüşme kaydı yok\n(Ana ekran › Arama Kaydedici)" else "Henüz kayıt yok"
                bosYazi.visibility = if (kayitlar.isEmpty()) View.VISIBLE else View.GONE
                sayiYazi.text = if (kayitlar.isEmpty()) "" else "${kayitlar.size} kayıt"
            }
        }
    }

    private fun silSor(k: Kayit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // Android kendi onay penceresini gösterir
            sil(k); return
        }
        MaterialAlertDialogBuilder(this)
            .setTitle("Kayıt silinsin mi?")
            .setMessage(k.ad)
            .setPositiveButton("Sil") { _, _ -> sil(k) }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun sil(k: Kayit) {
        try {
            val onay = KayitIslemleri.sil(this, k.uri)
            if (onay != null) silmeOnayi.launch(IntentSenderRequest.Builder(onay).build())
            else { Toast.makeText(this, "Kayıt silindi", Toast.LENGTH_SHORT).show(); yukle() }
        } catch (e: Exception) {
            Toast.makeText(this, "Silinemedi: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private inner class Tutucu(v: View) : RecyclerView.ViewHolder(v) {
        val onizleme: ImageView = v.findViewById(R.id.onizleme)
        val ad: TextView = v.findViewById(R.id.adYazi)
        val ayrinti: TextView = v.findViewById(R.id.ayrintiYazi)
        val paylas: ImageButton = v.findViewById(R.id.paylasDugme)
        val sil: ImageButton = v.findViewById(R.id.silDugme)
    }

    private inner class Uyarlayici : RecyclerView.Adapter<Tutucu>() {
        private var ogeler: List<Kayit> = emptyList()

        fun ayarla(yeni: List<Kayit>) {
            ogeler = yeni
            notifyDataSetChanged()
        }

        override fun getItemCount() = ogeler.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Tutucu(LayoutInflater.from(parent.context).inflate(R.layout.satir_kayit, parent, false))

        override fun onBindViewHolder(t: Tutucu, pos: Int) {
            val k = ogeler[pos]
            t.ad.text = k.ad
            t.ayrinti.text = k.ayrinti()
            t.itemView.setOnClickListener {
                oynatici.launch(
                    Intent(this@KayitlarActivity, OynaticiActivity::class.java)
                        .setData(k.uri)
                        .putExtra(OynaticiActivity.EKSTRA_AD, k.ad)
                )
            }
            t.paylas.setOnClickListener { KayitIslemleri.paylas(this@KayitlarActivity, k.uri) }
            t.sil.setOnClickListener { silSor(k) }

            val anahtar = k.uri.toString()
            t.onizleme.tag = anahtar
            val hazir = onizlemeler.get(anahtar)
            if (hazir != null) { t.onizleme.setImageBitmap(hazir); return }
            t.onizleme.setImageDrawable(null)
            if (k.ses) {
                t.onizleme.setImageResource(R.drawable.ic_telefon)
                t.onizleme.scaleType = ImageView.ScaleType.CENTER_INSIDE
                return
            }
            t.onizleme.scaleType = ImageView.ScaleType.CENTER_CROP
            isci.execute {
                val bmp = try { contentResolver.loadThumbnail(k.uri, Size(320, 200), null) } catch (_: Exception) { null }
                if (bmp != null) {
                    onizlemeler.put(anahtar, bmp)
                    runOnUiThread { if (t.onizleme.tag == anahtar) t.onizleme.setImageBitmap(bmp) }
                }
            }
        }
    }
}
