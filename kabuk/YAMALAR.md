# Kabuk kaydedicisi – yamalar

Kaynak: [JemRec](https://github.com/jemcik/JemRec) `shellserver/` (Apache 2.0), içinde scrcpy (Apache 2.0, `LICENSE-scrcpy`).
JemRec'in kendi yamaları: `PATCHES.md`.

Kanatix Kayıt için değiştirilenler:
- `Main.APP_PACKAGE` → `com.kanatix.kayit`
- `Wakes`: uyandırılan servis `com.kanatix.kayit/.arama.AramaServisi`, eylem adları `com.kanatix.kayit.*`
- `Listener.APP_LISTENER` → Kanatix paketi (kullanılmıyor)
- `Paths`: `/data/local/tmp/kanatix-kabuk.jar`, `.out`; kayıt dosyası öneki `kanatix_kayit_`
- `Checks`: dosya adı düzenleri yeni öneke göre
- `Calls`/`Main`: `KANATIX_VOIP_SOR=1` ile internet görüşmelerinde (WhatsApp vb.) önce sorulur; telefon görüşmeleri otomatik kalır
- `Voip.mic()`: önce VOICE_COMMUNICATION kaynağı (yankı giderici açık, WhatsApp'ın mikrofonu bozulmaz), olmazsa MIC; `KANATIX_MIK_ILETISIM=0` ile eski davranış
