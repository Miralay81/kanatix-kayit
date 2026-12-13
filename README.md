# Kanatix Kayıt

Android ekran kaydedici: ekrandaki her şeyi **görüntü + ses** (telefonun kendi sesi + mikrofon) olarak kaydeder.

## İndir
- En güncel APK: [indir/KanatixKayit.apk](indir/KanatixKayit.apk)
- Uygulama açılışta kendini otomatik günceller.

## Özellikler
- 720p / 1080p, 30 / 60 kare, dikey / yatay kayıt
- Telefon sesi + mikrofon birlikte (telefon sesi Android 10 ve üstü)
- Sürüklenebilen yüzen panel: süre, duraklat / devam, durdur
- İsteğe bağlı ön kamera penceresi
- Kayıtlar: Galeri › Kanatix Kayıt (`cakir-YYYY-AA-GG_SS-DD.mp4`, Türkiye saati)
- Kayıtlarım ekranı: izle, paylaş, sil

## Derleme
GitHub Actions (`.github/workflows/derle.yml`) her gönderimde APK'yı derler, imzalar,
`indir/KanatixKayit.apk` ve `surum.json` dosyalarını günceller. Sürüm `gradle.properties` içindeki
`SURUM_KODU` / `SURUM_ADI` ile belirlenir. İmza anahtarı depoda değil, GitHub gizli ayarı `IMZA` içinde durur (değiştirilirse güncellemeler kurulmaz).

## Lisanslar
Görüşme kaydı yöntemi ve `kabuk/` kaydedicisi [JemRec](https://github.com/jemcik/JemRec) projesinden alınmıştır
(Apache 2.0, `LISANS-JemRec.txt`, `NOTICE-JemRec.md`). `libadb/`: libadb-android (Apache 2.0 / GPL-3.0, `libadb/COPYING`).
