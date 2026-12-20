# Kanatix Kayıt – Değişiklik Listesi

## Bekleyen (derlenmedi)

## Tamamlandı (v1.5.5 – 2026-12-20)
- [x] 2026-12-20 – HATA: görüntülü görüşme videosunda ses dudaktan sonra geliyor. Kök neden: ses ile görüntü duvar saati + dosya adındaki zamanla hizalanıyor, üstüne Transformer yeniden kodluyordu. Kaydedici ses paketlerini, ekran kaydı da kareleri aynı tekdüze saatle (System.nanoTime) damgalıyor: artık ses ilk kareye göre bu ortak saatle tam yerine konur, görüntü yeniden kodlanmadan kopyalanır (daha hızlı, kalite kaybı yok). Uygulama günlüğüne hizalama farkı yazılır

## Tamamlandı (v1.5.4 – 2026-12-20)
- [x] 2026-12-20 – Görüşme kaydı dosya adı: "cakir" kalktı, önce kişi sonra tarih-saat → Ahmet Yılmaz-2026-12-20_11-05.m4a (rehberde yoksa numara, o da yoksa "Bilinmeyen"; görüntülü: ...-goruntulu.mp4). Ekran kayıtları aynı kalır
- [x] 2026-12-20 – HATA (telefonda görüldü): "Yeniden başlat" "Başlatılıyor…"da takılı kalıyor. Hata ayıklama hizmeti komut sırasında yeniden başlayınca bağlantı sonsuza dek bekliyordu ve kilitli kalan başlatma diğer tüm denemeleri de engelliyordu. Komutlara ve bağlantıya süre sınırı kondu; süre dolunca bağlantı kesilip yeniden denenir
- [x] 2026-12-20 – HATA (telefonda ölçüldü): ekran kilidi kaydediciyi kapatıyor (şifreli kilit + "Varsayılan USB yapılandırması" veri modu). Uygulama ayarı okur; veri modundaysa bildirim gösterir, "Düzelt" ile "Veri aktarımı yok" yapar, kaydedici giderse geri getirir

## Tamamlandı (v1.5.3 – 2026-12-20)
- [x] 2026-12-20 – HATA (telefonda ölçüldü): bilgisayar USB kablosu çıkınca hata ayıklama hizmeti yeniden başlıyor, kaydedici gidiyor. Kaydedici ölmeden önce uygulamayı uyandırıyordu ama uygulama bu uyarıyı yok sayıyordu. Artık 8 sn izlenir, giderse kablosuz hata ayıklama kapatılıp açılır ve kaydedici kendiliğinden yeniden başlatılır (JemRec yöntemi)
- [x] 2026-12-20 – HATA: yeniden kurulumdan sonra eşleştirme bildirimi gelmiyor (telefon kaydında Kanatix Kayıt'ın hiç bildirimi yok; bildirim izni kapalı). "Eşleştirmeyi başlat" artık bildirimler kapalıysa uyarır ve bildirim ayarını açar

## Tamamlandı (v1.5.2 – 2026-12-20)
- [x] 2026-12-20 – HATA: Wi-Fi'den çıkınca arama kaydedici duruyor. Orijinal JemRec ile karşılaştırıldı: JemRec kaydedici başladıktan sonra kablosuz hata ayıklamayı kapatıyor (USB hata ayıklama açık kalıyor); kablosuz açık kalırsa Wi-Fi gidince Android onu kapatıp hata ayıklama hizmetini yeniden başlatıyor ve kaydedici de ölüyor. Bizde bu adım eksikti → eklendi (kapatınca kaydedici giderse iki denemeden sonra bu telefonda açık bırakılır)
- [x] 2026-12-20 – HATA: aynı Wi-Fi'ye dönünce kaydedici kendiliğinden başlamıyor (sadece 15 dakikalık kontrol vardı). Wi-Fi bağlanınca Android uygulamaya haber verir, kaydedici hemen kontrol edilip gerekirse başlatılır
- [x] 2026-12-20 – Xiaomi USB hata ayıklamayı kendiliğinden kapatırsa uygulama hemen geri açar
- [x] 2026-12-20 – Android'in eşleşmeyi 7 gün sonra unutması kapatılır (JemRec'teki "eşleşmeyi koru"); her başlatmadan sonra uygulanır

## Tamamlandı (v1.5.1 – 2026-12-14)
- [x] 2026-12-14 – Yankı/çift ses kalıcı çözüm: kaydedici mikrofonu WhatsApp'ın kullandığı "görüşme" kaynağıyla açar (telefonun yankı gidericisi devrede; WhatsApp'ın mikrofonu bozulmaz, karşı taraf sizi kısık duymaz). Uygulamadaki sert yankı kesme kaldırıldı (sesinizi kesiyordu)
- [x] 2026-12-14 – Görüntülü görüşmede ses önde/dudak geride: ses, ekran kaydının ilk karesinin gerçek zamanına göre hizalanır
- [x] 2026-12-14 – Görüntülü görüşme kaydında ekran kaydı ayrıca mikrofon açmaz (üçüncü mikrofon WhatsApp'ı bozuyordu)

## Tamamlandı (v1.5.0 – 2026-12-14)
- [x] 2026-12-14 – Görüntülü görüşmede karşı tarafın sesi kötü: hoparlörden mikrofona dönen yankı bastırılır (karşı tarafın temiz sesi referans alınır), mikrofon gürültüsü kısılır, iki taraf aynı seviyeye getirilip karıştırılır
- [x] 2026-12-14 – Görüşme kayıtları .m4a (AAC) olarak kaydedilir
- [x] 2026-12-14 – Görüntülü görüşme birleştirilince ayrı ses dosyası silinir (tek dosya)

## Tamamlandı (v1.4.2 – 2026-12-14)
- [x] 2026-12-14 – HATA (tanı raporu): Wi-Fi'den çıkınca kaydedici ölüyor (Xiaomi, kablosuz hata ayıklama kapanınca adbd başlattığı her şeyi kapatıyor). Düzeltme: başlatmadan önce USB hata ayıklama açık tutulur (adbd kapanmasın); kaydedici ölürse Wi-Fi gelince 15 dk'da bir kontrol edip otomatik yeniden başlatma
- [x] 2026-12-14 – Kaydedici bazen ilk denemede başlamıyor: bekleme 6 sn → 12 sn, olmazsa bir kez daha dene
- [x] 2026-12-14 – Tanı raporuna önceki kaydedici günlüğü (.out.1), sistem günlüğünden ilgili satırlar ve hata ayıklama ayarları eklensin
- [x] 2026-12-14 – HATA: görüşme kaydı telefonda anlaşılmıyor — paket zaman damgaları düzensiz; artık paketler art arda, süreleri Opus başlığından
- [x] 2026-12-14 – HATA: dosya adında "com.whatsapp.dat" yazıyor → "WhatsApp"

## Tamamlandı (v1.4.1 – 2026-12-14)
- [x] 2026-12-13 – HATA: uygulama silinip hemen yeniden kurulunca eski kaydedici eski belirteçle çalışmaya devam ediyor; "çalışıyor" görünüyor ama kayıtlar alınamıyor/uyarılar reddediliyor. Düzeltme: durum kontrolü kimlik doğrulamalı yapılsın, belirteç uyuşmazsa kaydedici otomatik yeniden başlatılsın; "Bekleyen kayıt yok" yerine gerçek hata yazılsın
- [x] 2026-12-13 – Arama Kaydedici ekranına "Tanı raporu" düğmesi: kaydedici günlüğü + bekleyen kayıtlar + durum, paylaş/kopyala (çalışıyor görünüp kaydetmeme sorununu bulmak için)
- [x] 2026-12-13 – Ekran kaydında mikrofon sesi kötü / arka plan gürültüsü: telefonun gürültü engelleme + otomatik seviye efektleri, yükseltme en fazla 3 kat, sessizlikte gürültü kapısı
- [x] 2026-12-13 – Arama kaydedici kapalı/kurulmamışsa ana ekranda kırmızı uyarı + bildirim (yeniden kurulumdan sonra eşleştirme gerektiği fark edilsin)
- [x] 2026-12-14 – HATA: eşleştirmeden sonra "Kablosuz hata ayıklamaya bağlanılamadı" (kapı mDNS ile bulunamıyordu). Düzeltme: son kapı → mDNS (her kapı doğrulanır) → 127.0.0.1 kapı taraması

## Tamamlandı (v1.4.0 – 2026-12-13)
- [x] 2026-12-13 – Zorunlu güncelleme sertleştirme: yeni sürüm çıkınca "Bu sürüm artık kullanılamaz, lütfen yeni sürüme güncelleyin" tam ekran uyarı; eski sürümde HİÇBİR özellik çalışmaz (ekran kaydı, kutucuk, düzenleme, arama kaydedici dahil — kaydedici durdurulur); arka planda düzenli kontrol + bildirim
- [x] 2026-12-13 – İnternet görüşmesi sorusunda "Ses + görüntü": bildirimden Android onayıyla ekran kaydı başlar, görüşme bitince görüntü + iki taraflı ses tek videoda birleşir (…-goruntulu.mp4); kamera açıksa başlık "görüntülü görüşmesi"

## Tamamlandı (v1.3.0 – 2026-12-13)
- [x] 2026-12-13 – Yüzen panel: kenara doğru küçülüp ok şeklinde sekmeye dönüşsün (kaybolmasın); oka basınca düğmeler açılsın
- [x] 2026-12-13 – Kontrol merkezine "Kanatix Kayıt" kutucuğu (başlat/durdur) + bildirimden kontrol
- [x] 2026-12-13 – Ekran taşması düzeltmesi: üst kısım durum çubuğunun, alt yazılar gezinme tuşlarının altında kalıyor (Android 16 kenardan kenara)
- [x] 2026-12-13 – Video düzenleme (oynatıcıda "Düzenle"): baştan/sondan süre kesme + görüntü kenarlarını kırpma; sonuç yeni dosya (orijinal kalır), ad: <orijinal>-duzenlendi.mp4
- [x] 2026-12-13 – İnternet görüşmelerinde (WhatsApp, Telegram, BiP, Messenger, Instagram, Signal, Viber, Meet, Teams, Zoom, Discord vb. sesli/görüntülü) önce "Kaydetmek istiyor musun?" sorulsun; telefon görüşmeleri otomatik kalsın

## Tamamlandı (v1.2.0 – 2026-12-13)
- [x] 2026-12-13 – Kalıcı imza anahtarı eklendi (GitHub gizli ayarı IMZA); v1.2.0 kalıcı anahtarla yeniden derlendi, bundan sonra güncellemeler eskisinin üzerine kurulur
- [x] 2026-12-13 – Ses kaynağı seçimi kaldırılsın: her kayıtta hepsi açık (cihaz sesi + mikrofon + görüşme modu); erişilebilirlik kapalıysa ilk açılışta rehber
- [x] 2026-12-13 – Mikrofon sesi kısık (WhatsApp'ta kendi sesi): otomatik ses yükseltme (kısık sesi yükseltir, bağırınca patlatmaz)
- [x] 2026-12-13 – Otomatik arama kaydedici (kablosuz hata ayıklama yöntemi, JemRec örneği): hoparlörsüz iki taraf; normal telefon + WhatsApp görüşmeleri
  - Ekran kaydından ayrı, sadece ses; her görüşme otomatik kaydedilir (cevaplanınca başlar)
  - Kayıt yeri: Kanatix Kayıt/Görüşmeler, ad: cakir-YYYY-AA-GG_SS-DD-KişiAdı.m4a (rehber izni ile; Türkiye saati)
  - Tek seferlik kurulum rehberi: Geliştirici seçenekleri + USB/Kablosuz hata ayıklama + eşleştirme kodu
  - Kullanıcı banka uygulamalarındaki olası hata ayıklama sorununu kabul etti
  - Kayıtlarım ekranında "Görüşmeler" sekmesi (dinle, paylaş, sil)
  - 2026-12-13: JemRec ile denendi, telefonda (Xiaomi, Android 16) hoparlörsüz iki taraf kaydedildi
  - Yol (kullanıcı seçimi: b): sade, kendi yazdığımız sürüm; JemRec'ten sadece ses alma/eşleştirme kısmı örnek alınır (Apache 2.0, lisans notu); tüm ekranlar ve bildirimler Türkçe

## Tamamlandı (v1.1.0 – 2026-12-13)
- [x] 2026-12-13 – Kayıttan önce ses kaynağı sorulsun: Cihaz sesi / Mikrofon / İkisi / Sessiz (son seçim hatırlansın)
- [x] 2026-12-13 – Görüşme kaydı 1 (erişilebilirlik hizmeti): WhatsApp/telefon görüşmesinde sizin sesiniz kaydedilir; karşı taraf hoparlör açıksa. Kurulum rehberi ekranı (kısıtlı ayarlara izin + hizmeti açma)
- [x] 2026-12-13 – Ses kaynağı seçimine "Görüşme modu" eklensin; görüşmede ses gelmiyorsa ekranda uyarı

## Tamamlandı (v1.0.0 – 2026-12-05)
- [x] 2026-12-05 – Ses: telefonun iç sesi + mikrofon birlikte kaydedilir (iç ses Android 10 ve üstünde)
- [x] 2026-12-05 – Kalite: ayarlardan seçilebilir – 720p / 1080p, 30 / 60 kare
- [x] 2026-12-05 – Kontrol: bildirim çubuğu + sürüklenebilen yüzen düğme (başlat, duraklat, durdur, süre)
- [x] 2026-12-05 – Ön kamera penceresi: isteğe bağlı (aç/kapa düğmesi, köşede küçük pencere)
- [x] 2026-12-05 – Kayıt yeri: Galeri > "Kanatix Kayıt" klasörü, dosya adı cakir-YYYY-AA-GG_SS-DD.mp4 (Türkiye saati)
- [x] 2026-12-05 – Kayıtlar ekranı: liste, uygulama içinde izleme (oynatıcı), uygulama içinden paylaşma, silme
- [x] 2026-12-05 – Ekstra yok (geri sayım, dokunuş gösterme, sallayınca durdurma eklenmeyecek)
- [x] 2026-12-05 – Kanatix logosu, Türkçe ekranlar, zorunlu otomatik güncelleme, GitHub üzerinden teslim
- [x] 2026-12-05 – Ek: Kayıt yönü ayarı (Dikey / Yatay-oyun)
