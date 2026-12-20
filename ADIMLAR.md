# Adım Günlüğü

## v1.5.5 – 2026-12-20
- Görüntülü görüşme: ses ile görüntü ortak tekdüze saatle hizalanır; görüntü yeniden kodlanmadan kopyalanır (Transformer kaldırıldı)
- Neden: ses dudaktan sonra geliyordu

## v1.5.4 – 2026-12-20
- Ekran kilidi kaydediciyi kapatıyordu (Varsayılan USB yapılandırması veri modu): uygulama kontrol eder, bildirimle tek dokunuşta düzeltir
- Hata ayıklama komutlarına ve bağlantıya süre sınırı ("Başlatılıyor…"da takılma)
- Görüşme dosya adı: Kişi-tarih_saat.m4a ("cakir" kalktı)
- Neden: telefonda kabloyla yapılan ölçümler (kilit, kablo, takılma)

## v1.5.3 – 2026-12-20
- Bilgisayar kablosu çıkınca kaydedici kapanıyordu (telefonda ölçüldü): kaydedicinin uyarısı artık dinleniyor, kaydedici kendiliğinden yeniden başlatılıyor
- Eşleştirme: bildirimler kapalıysa uyarı ve bildirim ayarına yönlendirme

## v1.5.2 – 2026-12-20
- Kaydedici başlayınca kablosuz hata ayıklama kapatılır, USB hata ayıklama açık kalır (JemRec yöntemi): Wi-Fi gidince kaydedici artık ölmez
- Wi-Fi bağlanınca Android haber verir, kaydedici kapalıysa hemen başlatılır
- USB hata ayıklama kendiliğinden kapanırsa geri açılır
- Eşleşmenin 7 gün sonra unutulması kapatılır
- Neden: Wi-Fi'den çıkınca kayıt duruyor, aynı Wi-Fi'ye dönünce başlamıyordu

## v1.5.1 – 2026-12-14
- Kaydedici mikrofonu görüşme kaynağıyla açar (telefonun yankı gidericisi devrede), destek yoksa eski kaynak
- Uygulamadaki sert yankı kesme kaldırıldı; sadece hafif gürültü azaltma + seviye eşitleme
- Görüntülü görüşmede ses ilk görüntü karesine hizalanır (ses önde/dudak geride hatası)
- Görüntülü görüşme kaydında ekran kaydı ayrıca mikrofon açmaz
- Neden: v1.5.0'da yankı/çift ses sürüyordu, sesiniz kesiliyordu, karşı taraf sizi kısık duyuyordu

## v1.5.0 – 2026-12-14
- Görüşme sesi temizleme: yankı bastırma (karşı tarafın temiz sesi referans), gürültü kapısı, seviye eşitleme, yumuşak sınırlayıcı
- Görüşme kayıtları .m4a; görüntülü görüşmede birleştirme başarılıysa ayrı ses dosyası silinir
- Neden: görüntülü görüşmede karşı taraf hoparlörden mikrofona tekrar giriyor, yankılı ve gürültülü duyuluyordu

## v1.4.2 – 2026-12-14
- Kaydedici başlamadan USB hata ayıklama açılır (Wi-Fi gidince Xiaomi kaydediciyi kapatmasın)
- Wi-Fi varken 15 dk'da bir kontrol, ölmüşse yeniden başlatma
- Başlatma: 12 sn bekleme + ikinci deneme
- Görüşme kaydı: Opus paketleri art arda dizilir (telefonda anlaşılmaz çalma düzeltildi); dosya adında "WhatsApp"
- Tanı raporu: önceki kaydedici günlüğü, hata ayıklama ayarları, sistem günlüğü

## v1.4.1 – 2026-12-14
- Hata ayıklama kapısı bulma: son kapı, doğrulanmış mDNS, olmazsa yerel kapı taraması (eşleşip bağlanamama hatası)
- Eski belirteçli kaydedici algılanıp yeniden başlatılır; "Bekleyen kayıt yok" yerine gerçek hata
- Tanı raporu düğmesi (uygulama + kaydedici günlüğü, kopyala/paylaş)
- Ana ekranda arama kaydedici kapalıysa kırmızı uyarı
- Mikrofon: gürültü engelleme + yankı giderme, yükseltme en fazla 3 kat, gürültü kapısı

## v1.4.0 – 2026-12-13
- Zorunlu güncelleme: yeni sürüm çıkınca "Bu sürüm artık kullanılamaz" tam ekranı; ekran kaydı, kutucuk, düzenleme ve arama kaydedici durur; arka planda ~3 saatte bir kontrol + bildirim
- Görüntülü görüşme: bildirimde "Ses + görüntü" → Android onayı → ekran kaydı; görüşme bitince görüntü ile iki taraflı ses birleşir
- Neden: kullanıcı eski sürümün kullanılmamasını ve görüntülü görüşmeleri uygulamayı açmadan kaydetmeyi istedi

## v1.3.0 – 2026-12-13
- Yüzen panel kenarda küçük oka dönüşür, oka basınca düğmeler açılır (4 sn sonra yine küçülür)
- Kontrol merkezine "Kanatix Kayıt" kutucuğu (başlat/durdur)
- Android 16'da ekranın durum çubuğu ve gezinme tuşları altına taşması düzeltildi
- Video düzenleme: baştan/sondan kesme + görüntü kenarlarını kırpma, yeni dosya (…-duzenlendi.mp4)
- İnternet görüşmelerinde (WhatsApp vb.) önce "Kaydetmek istiyor musun?" sorulur; telefon görüşmeleri otomatik
- İlk kalıcı imzalı sürümden sonraki ilk güncelleme: eskisinin üzerine kurulur

## v1.2.0 – 2026-12-13
- Arama kaydedici: telefon ve WhatsApp görüşmeleri hoparlörsüz, iki tarafıyla otomatik kaydedilir (kablosuz hata ayıklama + kabuk kaydedicisi, yöntem JemRec'ten, Apache 2.0)
- Türkçe kurulum ekranı, bildirimden eşleştirme kodu girme, telefon yeniden başlayınca Wi-Fi gelince otomatik açılma
- Kayıtlar: Recordings/Kanatix Kayıt/Görüşmeler, ad cakir-tarih-saat-Kişi.ogg; Kayıtlarım'da "Görüşmeler" sekmesi
- Ekran kaydı: ses kaynağı seçimi kaldırıldı (cihaz sesi + mikrofon hep açık), mikrofon otomatik yükseltme
- Neden: kullanıcı hoparlörsüz görüşme kaydı istedi; WhatsApp'ta kendi sesi kısıktı

## v1.1.0 – 2026-12-13
- Kayıttan önce ses kaynağı seçimi: Cihaz sesi / Mikrofon / İkisi / Sessiz / Görüşme modu (son seçim hatırlanır)
- Görüşme modu: erişilebilirlik hizmeti ile WhatsApp/telefon görüşmesinde mikrofon kaydı (karşı taraf hoparlörden), kurulum rehberi
- Görüşme algılanınca veya görüşmede ses gelmezse yüzen panelde ve ekranda uyarı
- Neden: v1.0.0'da WhatsApp görüşmesi sırasında ses kaydedilmiyordu

## v1.0.0 – 2026-12-05
- İlk sürüm: ekran + ses (telefon sesi + mikrofon) kaydı, 720p/1080p, 30/60 kare, dikey/yatay
- Yüzen panel (süre, duraklat/devam, durdur) ve bildirimden kontrol
- İsteğe bağlı ön kamera penceresi
- Kayıtlarım ekranı: uygulama içinde izle, paylaş, sil
- Kayıt yeri: Galeri › Kanatix Kayıt, dosya adı cakir-tarih-saat (Türkiye saati)
- Zorunlu otomatik güncelleme
