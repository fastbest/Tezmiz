# Gravity Manager — rakiplerle karşılaştırma ve yapılacaklar

Tarih: 5 Aralık 2026 · Uygulama sürümü: 8.1.1

## Kaynak notu

- Rakip bilgileri; uygulamaların Google Play / APKMirror açıklamalarından, sürüm notlarından,
  resmî sitelerinden ve F-Droid sayfalarından alındı (Aralık 2026). Rakipler telefonda tek tek
  denenmedi; bir özelliğin ücretli sürümde olup olmadığı her zaman belli değil.
- Gravity Manager sütunu kod tabanından yazıldı. Özelliklerin çoğu **gerçek telefonda test
  edilmedi** (yalnız derlendi; kasa ve FAT/exFAT/ext4 biçimlendirme otomatik testli).
- İşaretler: ✅ var · ◐ kısmen / zayıf · ❌ yok · ? bilinmiyor

Karşılaştırılan uygulamalar:

| Kısaltma | Uygulama | Not |
|---|---|---|
| GM | Gravity Manager (bu uygulama) | ücretsiz, reklamsız |
| XP | X-plore (Lonely Cat Games) | bazı özellikler bağış karşılığı |
| SE | Solid Explorer (NeatBytes) | ücretli, deneme süreli |
| MX | MiXplorer | XDA'da ücretsiz, Play'de ücretli |
| TC | Total Commander (Ghisler) | ücretsiz, eklentili |
| CX | Cx File Explorer | ücretsiz |
| FG | Files by Google | ücretsiz, temizlik odaklı |
| ED | EtchDroid | yalnız imaj yazma (karşılaştırma: kart araçları) |

---

## 1. Özet tablo

### 1.1 Gezinme ve arayüz

| Özellik | GM | XP | SE | MX | TC | CX | FG |
|---|---|---|---|---|---|---|---|
| Çift panel | ✅ | ✅ | ✅ | ✅ | ✅ | ❌ | ❌ |
| Ağaç görünümü | ✅ | ✅ | ❌ | ❌ | ❌ | ❌ | ❌ |
| Paneller arası sürükle-bırak | ❌ | ? | ✅ | ? | ? | ❌ | ✅ |
| Sekmeler | ❌ | ❌ | ❌ | ✅ | ✅ | ❌ | ❌ |
| Liste / ızgara görünümü | ◐ yalnız liste | ◐ | ✅ | ✅ | ◐ | ✅ | ✅ |
| Klasör başına görünüm ayarı | ❌ | ? | ? | ✅ | ? | ❌ | ❌ |
| Kategoriler (Resim, Video, Müzik, Belge, APK, İndirilenler) | ❌ | ◐ | ✅ | ✅ | ❌ | ✅ | ✅ |
| Tema / renk seçimi | ✅ 3×2×9 | ◐ | ✅ | ✅ her renk | ◐ | ◐ | ◐ koyu tema |
| Simge paketleri | ❌ | ❌ | ✅ | ✅ | ❌ | ❌ | ❌ |
| Dil sayısı | 11 (7'si eksik) | çok | çok | çok | çok | çok | çok |
| Tablet / katlanabilir / klavye-fare kısayolları | ❌ | ? | ✅ | ? | ◐ | ? | ? |
| Ana ekrana klasör kısayolu | ❌ | ✅ | ? | ✅ | ✅ | ? | ❌ |
| Ana ekran widget'ı | ❌ | ? | ? | ? | ? | ? | ❌ |

### 1.2 Dosya işlemleri

| Özellik | GM | XP | SE | MX | TC | CX | FG |
|---|---|---|---|---|---|---|---|
| Kopyala / taşı / sil / ad değiştir | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| Toplu ad değiştirme (kalıp) | ✅ | ? | ✅ | ✅ | ✅ | ? | ❌ |
| Çöp kutusu | ✅ 30 gün | ? | ? | ✅ | ❌ | ✅ | ✅ |
| Arka planda işlem + bildirim (uygulama kapansa da sürer) | ❌ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| Kesilen aktarımı kaldığı yerden sürdürme | ❌ | ? | ✅ | ? | ? | ? | ❌ |
| Geri al (undo) | ❌ | ❌ | ❌ | ? | ❌ | ❌ | ❌ |
| Dizinli hızlı arama + filtre (boyut/tarih/tür) | ◐ ad ile, yavaş | ◐ | ✅ | ✅ | ✅ | ◐ | ✅ |
| Dosya içinde metin arama | ❌ | ? | ? | ✅ | ✅ | ❌ | ❌ |
| Sağlama toplamı (MD5/SHA) | ✅ | ✅ | ? | ✅ | ? | ❌ | ❌ |
| İki klasörü karşılaştır / eşitle | ❌ | ❌ | ❌ | ? | ✅ | ❌ | ❌ |
| Dosya böl / birleştir | ❌ | ❌ | ❌ | ✅ | ? | ❌ | ❌ |
| Android/data ve obb erişimi (Shizuku) | ❌ | ? | ✅ | ? | ? | ? | ❌ |
| Root erişimi | ❌ (bilerek) | ✅ | ✅ | ✅ | ✅ | ❌ | ❌ |
| Otomatik görevler | ❌ | ❌ | ❌ | ✅ | ❌ | ❌ | ❌ |

### 1.3 Arşivler ve güvenlik

| Özellik | GM | XP | SE | MX | TC | CX | FG |
|---|---|---|---|---|---|---|---|
| ZIP/RAR/7z içine klasör gibi girme | ✅ | ✅ | ✅ | ✅ | ✅ | ◐ | ◐ ZIP |
| RAR5, CAB, ARJ, LZH, ISO… açma | ✅ 7-Zip motoru | ◐ | ✅ | ✅ | ✅ | ◐ | ❌ |
| Parolalı arşiv açma | ✅ | ? | ✅ | ✅ | ? | ? | ❌ |
| Arşiv oluşturma | ✅ ZIP/7z/TAR.GZ | ◐ ZIP | ✅ | ✅ | ✅ ZIP | ✅ | ❌ |
| Arşiv içine dosya ekleme / silme | ◐ yalnız kasada | ✅ ZIP | ? | ✅ | ✅ | ? | ❌ |
| Şifreli kasa | ✅ AES-256 ZIP | ✅ (ücretli) | ✅ | ✅ | ❌ | ? | ✅ PIN |
| Kasayı parmak iziyle açma | ❌ | ✅ | ✅ | ? | ❌ | ? | ❌ |
| Uygulamadan çıkınca kasanın otomatik kilitlenmesi | ❌ | ? | ? | ? | ❌ | ? | ✅ |

### 1.4 Ağ, bulut, paylaşım

| Özellik | GM | XP | SE | MX | TC | CX | FG |
|---|---|---|---|---|---|---|---|
| FTP / SFTP istemcisi | ✅ | ✅ | ✅ | ✅ | ✅ eklenti | ✅ | ❌ |
| FTPS (TLS) | ❌ | ? | ✅ | ? | ✅ | ? | ❌ |
| SMB (LAN) | ✅ elle adres | ✅ | ✅ SMB3 | ✅ | ✅ eklenti | ✅ | ❌ |
| LAN'da paylaşımları otomatik bulma | ❌ | ✅ | ? | ? | ✅ | ✅ | ❌ |
| WebDAV | ✅ | ✅ | ✅ | ✅ | ✅ eklenti | ? | ❌ |
| Google Drive / OneDrive / Dropbox / Mega / Yandex | ❌ | ✅ | ✅ | ✅ | ◐ eklenti | ✅ | ◐ yalnız Drive yedeği |
| Telefonda FTP sunucusu | ✅ | ✅ | ✅ | ✅ | ? | ✅ | ❌ |
| Tarayıcıdan WiFi paylaşımı | ✅ | ✅ | ✅ | ✅ | ✅ eklenti | ✅ | ❌ |
| Telefonlar arası bul + bağlan | ✅ Tara | ✅ | ? | ? | ? | ? | ✅ |
| DLNA / UPnP medya sunucusu gezme | ❌ | ✅ | ? | ? | ? | ✅ | ❌ |
| Chromecast'e gönderme | ❌ | ? | ✅ | ? | ? | ? | ❌ |
| SSH terminal | ❌ | ✅ | ❌ | ? | ❌ | ❌ | ❌ |
| Bluetooth ile gönderme/gezme | ❌ | ❌ | ❌ | ✅ | ? | ❌ | ❌ |

### 1.5 Görüntüleyiciler

| Özellik | GM | XP | SE | MX | TC | CX | FG |
|---|---|---|---|---|---|---|---|
| Resim görüntüleyici | ◐ basit | ✅ | ✅ | ✅ | ◐ | ✅ | ✅ |
| HEIC / AVIF | ? cihaza bağlı | ? | ✅ | ? | ? | ? | ✅ |
| Müzik çalar | ◐ arka planda çalmaz | ✅ (ücretli) | ✅ | ✅ | ✅ | ✅ | ✅ |
| Video oynatıcı (altyazı, hareketler) | ◐ basit | ✅ (ücretli) | ? | ◐ | ✅ | ✅ | ✅ |
| Metin düzenleyici (bul/değiştir, sözdizimi rengi) | ◐ | ✅ | ✅ | ✅ | ✅ | ✅ | ❌ |
| PDF | ✅ | ? | ? | ✅ | ❌ | ? | ✅ |
| EPUB / e-kitap | ❌ | ? | ❌ | ✅ | ❌ | ❌ | ❌ |
| SQLite | ✅ | ✅ | ❌ | ? | ❌ | ❌ | ❌ |
| Hex | ✅ | ✅ | ❌ | ✅ | ❌ | ❌ | ❌ |
| APK ayrıntısı, bölünmüş APK (.apks) kurma/dışa aktarma | ◐ | ? | ✅ | ? | ❌ | ? | ❌ |

### 1.6 Depolama ve temizlik

| Özellik | GM | XP | SE | MX | TC | CX | FG |
|---|---|---|---|---|---|---|---|
| Disk analizi (görsel) | ✅ harita | ✅ | ✅ | ✅ | ◐ | ✅ | ✅ |
| En büyük dosyalar listesi | ◐ haritada | ? | ✅ | ? | ? | ✅ | ✅ |
| Gereksiz dosya / önbellek temizliği | ◐ kendi önbelleği | ❌ | ❌ | ? | ❌ | ✅ | ✅ |
| Kopya dosyaları bulma | ❌ | ❌ | ❌ | ? | ❌ | ? | ✅ |
| Eski ekran görüntüleri, büyük videolar önerisi | ❌ | ❌ | ❌ | ❌ | ❌ | ❌ | ✅ |
| Uygulama yöneticisi (yedekle, kaldır) | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ◐ |

### 1.7 USB kart araçları (rakip: EtchDroid, USB Tools türü uygulamalar)

| Özellik | GM | ED | XP/SE/MX |
|---|---|---|---|
| OTG kartı root'suz okuma/yazma (Android'in görmediği kartlar dahil) | ✅ kendi sürücüsü | ❌ | ◐ yalnız sistem bağlarsa |
| FAT32 / exFAT / NTFS / ext4 biçimlendirme | ✅ | ❌ | ❌ |
| Bölüm sihirbazı (MBR/GPT, 4 bölüm) | ✅ | ❌ | ❌ |
| Ham imaj yazma + doğrulama | ✅ | ✅ | ❌ |
| Yazma koparsa okuyucu çıkar-tak ile kaldığı yerden devam | ❌ | ✅ | ❌ |
| Arka planda yazma (uygulama kapansa da) | ❌ | ✅ | ❌ |
| Çok yuvalı okuyucuda kart takılı yuvayı seçme | ❌ | ✅ | ❌ |
| Resmî Windows ISO'sundan kurulum kartı | ✅ | ❌ | ❌ |
| FreeDOS / PS2 kartı | ✅ | ❌ | ❌ |
| Karttan yedek alma (sıkıştırılmış) | ✅ | ❌ | ❌ |
| Sahte kart / gerçek kapasite testi (H2testw benzeri) | ❌ | ❌ | ❌ |
| İnternetten indirirken doğrudan karta yazma | ❌ | ❌ (planlı) | ❌ |

### 1.8 Sistemle bütünleşme, hız ve küçük ayrıntılar

(25 Aralık 2026'da eklendi. İlk listede yoktu, çünkü o liste mağaza açıklamalarından çıkarıldı.
Bu tür şeyler açıklamalarda yazmaz, ancak uygulamayı kullanınca fark edilir.)

| Özellik | GM | XP |
|---|---|---|
X
| Chrome / başka uygulamadan gelen dosyayı anında açma (tüm yöneticiyi başlatmadan) | ✅ 8.33 | ✅ |
| Basılı tutunca ortada açılan, büyük renkli simgeli menü | ✅ 8.34 | ✅ |
| Solda sabit araç şeridi + "Düğmeleri ayarla" (WiFi, FTP, gizli, sıralama, ara, ayarlar) | ✅ 8.34 | ✅ |
| Seçim sayacı ("✓ N") | ✅ 8.29 | ✅ |
| Ayrıntılı sıralama penceresi (medya, klasörler önce, müzik etiketi) | ✅ 8.29 | ✅ |
| ZIP'i ağaçta yerinde açma | ✅ 8.29 | ✅ |
| Hash (MD5/SHA) | ✅ 8.29 | ✅ |
| Uygulama içi dosya seçici (sistem seçicisi yerine) | ✅ 8.29 | ✅ |
| Tara → bulunan telefona tek dokunuşla girme | ✅ 8.32 | ✅ |

**X-plore 4.56.00 APK'sının içinden (manifest + metinler, 25 Aralık 2026):**

Ayrı açıcıların yapılışı: X-plore her açıcıya kendi adını ve simgesini, intent-filter'ın
`label`/`icon` alanına yazıyor. Görüntüleyiciler ayrı etkinlik ve ayrı `taskAffinity` ile
açılıyor (Text viewer, Text editor, PDF, Video, Music, Image, Hex). Yani başka uygulamadan
açılan dosya, ana dosya yöneticisini hiç başlatmadan kendi küçük penceresinde açılıyor.
Hızın sebebi bu. Açıcılar: Zip (zip, jar), Rar, 7Zip, Database (.db), Text viewer (text/*),
Text editor (EDIT), Image, PDF, Video (https .mp4/.mkv/.webm bağlantıları dahil), Music, Hex.

| Özellik (X-plore'da var) | GM |
|---|---|
| Paylaş menüsünde "Kopyala…" (SEND: başka uygulamadan gelen dosyayı seçilen klasöre kaydet) | ❌ |
| Hızlı ayarlar kutucuğu: WiFi paylaşımı ve FTP sunucusu aç/kapa | ❌ |
| WiFi'a bağlanınca WiFi paylaşımı / FTP sunucusunu kendiliğinden başlat | ❌ |
| Eşitleme görevleri (zamanlı; iki yönlü / tek yönlü / taşı; yalnız WiFi'da, yalnız şarjda; hariç tut/dahil et kalıbı; deneme kipi) | ❌ (madde 32) |
| AnyShare: kodla iki telefon arasında gönderme (aynı ağda olmasa da) | ◐ yalnız aynı ağ |
| Belge tarama ve resimden metin okuma (ML Kit) | ❌ |
| Arşivlerin içinde arama, joker karakter (* ?) | ❌ |
| Pano çubuğu (işaretleyince otomatik çıkar), "aralık işaretle" | ❌ |
| Uygulamaya giriş parolası / parmak izi (yalnız kasa değil, tüm uygulama) | ❌ (yalnız kasa) |
| Ayarları dışa / içe aktar | ❌ |
| APK'yı ZIP olarak aç, "ZIP'i yeniden APK yap" | ? |
| İşlem bitince titreşim | ❌ |
| Ana ekrana kısayol ekleme (CREATE_SHORTCUT, sistem menüsünden) | ◐ uygulama içinden |
| SSH terminal | ❌ (madde 24) |
| Izgara görünümü | ❌ (madde 17) |

---

## 2. Bizim öne çıktığımız yerler

1. **Kart araçları:** Rakip dosya yöneticilerinin hiçbirinde root'suz biçimlendirme, bölümleme,
   Windows/FreeDOS/PS2 kartı yok. EtchDroid resmî Windows ISO'larını yazamıyor; biz yazıyoruz.
2. **Ağaç + çift panel + kaydırarak panel değiştirme** (X-plore dışında kimsede ağaç yok).
3. **Kasa = standart AES-256 ZIP:** bilgisayarda 7-Zip/WinRAR ile açılabiliyor; uygulamaya bağımlı değil.
4. **Ücretsiz ve reklamsız:** X-plore'un müzik/video/kasa gibi bağışla açılan özellikleri bizde serbest.
5. **Disk haritası** yakınlaştırmalı sütun grafiği.
6. **Telefonlar arası Tara + onayla bağlan** (kod yazmadan).

---

## 3. Yapılacaklar

Öncelik: **Ö1** = kullanıcı hemen fark eder / rakiplerde standart · **Ö2** = önemli fark ·
**Ö3** = güzel olur. Her madde ayrı sürüm olarak çıkarılmalı.

### Ö0 — Önce sağlamlık (yeni özellikten önce)

- [x] **Gerçek telefon testi listesi:** her bölüm için 5-10 adımlık deneme listesi ✅ 8.12 — TEST.md
  (`TEST.md`); kullanıcı ekran görüntüsüyle sonucu bildirir. Özellikle: 7-Zip motoru, kasa,
  SMB/SFTP/WebDAV, telefonlar arası Tara, FTP sunucusu, biçimlendirme.
- [x] **Çökme kaydı:** yakalanmayan hataları `Download/GravityManager/hata.txt` dosyasına yaz, ✅ 8.12
  bir sonraki açılışta "Hata raporunu paylaş" öner (internet gerekmez, gizlilik korunur).
- [ ] **İmza anahtarı:** `app/kartformat.jks` açık depoda. Play Store'a çıkılacaksa yeni bir
  anahtar üretip GitHub Secrets'ta saklamak gerekir (mevcut kullanıcılar bir kez yeniden kurar).
- [x] **Çeviriler:** 7 dilde (ar, es, pt, fr, de, zh, hi) son eklenen metinler eksik; İngilizceye düşüyor. ✅ 8.12

### Ö1

1. [x] **Arka plan işlemleri + bildirim** (SE, XP, MX, TC, CX, FG'de var) ✅ 8.6
   - `ForegroundService` (`OpService`): kopyalama, taşıma, arşiv, imaj yazma, biçimlendirme
     uygulama kapansa da sürer; bildirimde ilerleme çubuğu ve "İptal".
   - `runOp` işi servise devreder; ekran açıkken mevcut durum çubuğu servisi dinler.
   - İzinler: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `POST_NOTIFICATIONS`.
2. [x] **Müzik arka planda çalsın** (rakiplerin hepsinde) ✅ 8.5
   - `MediaSessionService` + bildirim denetimleri (önceki/oynat/sonraki), kulaklık tuşları,
     ekran kilitliyken çalma. Myplayer'daki kod örnek alınabilir.
3. [x] **Kategoriler** (SE, MX, CX, FG) ✅ 8.13
   - Kök listeye "Resimler, Videolar, Müzik, Belgeler, APK'lar, İndirilenler".
   - `MediaStore` sorgusu ile hızlı listeleme (tüm diski taramadan), tarihe göre gruplu.
4. [x] **Hızlı arama + filtreler** (SE "indexed search") ✅ 8.13
   - `MediaStore.Files` ile ad araması anında; ek filtre: tür, boyut (> 100 MB…), tarih.
   - Arama kutusu üst çubukta açılsın, sonuçlar canlı güncellensin.
5. [x] **Kasa: parmak izi + otomatik kilit** (SE, XP, FG) ✅ 8.14
   - `BiometricPrompt`; parola `AndroidKeyStore` anahtarıyla şifrelenip saklanır.
   - Uygulama arka plana geçince (veya X dakika sonra) açık kasalar kilitlenir (ayar).
6. [x] **Resim görüntüleyici:** iki parmakla yakınlaştırma, çift dokunma, kaydırarak geçiş, ✅ 8.7
   döndürme, EXIF bilgisi, paylaş/sil düğmeleri; HEIC/AVIF için `ImageDecoder` (Android 9+).
7. [x] **Ana ekrana kısayol** (XP, MX, TC): basılı tutma menüsüne "Ana ekrana ekle"; ✅ 8.14
   `ShortcutManager.requestPinShortcut` → uygulama o klasörü açar.

### Ö2

8. [ ] **Bulut depolama** (XP, SE, MX, CX)
   - Önce **Google Drive** (REST v3) ve **Dropbox** (HTTP API v2); sonra OneDrive (Graph), Mega.
   - Her biri için geliştirici hesabında uygulama kaydı (istemci kimliği) gerekir — kullanıcının
     kendi Google/Dropbox geliştirici hesabıyla yapılmalı; bu adım kullanıcıya sorulmadan başlanmaz.
   - `Vfs` arayüzü hazır: `GDriveFs`, `DropboxFs` sınıfları; giriş için OAuth (PKCE) + tarayıcı.
9. [ ] **Shizuku ile Android/data ve obb** (SE): Shizuku kuruluysa izin iste, `ShizukuFs`
   ile bu klasörleri listele/kopyala. Root gerekmez.
10. [x] **LAN'da otomatik bulma** (XP, TC, CX): Tara düğmesi SMB (445 portu) ve FTP (21) açık ✅ 8.17
    cihazları alt ağda paralel tarayıp listelesin; NetBIOS adlarıyla.
11. [ ] **Paneller arası sürükle-bırak** (SE): satıra basılı tutup diğer panele sürükleyince
    "Kopyala / Taşı" sorusu. `View.startDragAndDrop` + `OnDragListener`.
12. [ ] **Kart araçları — EtchDroid seviyesine çıkma**
    - Yazma koparsa: konumu kaydet, "okuyucuyu çıkarıp yeniden takın" de, kaldığı bloktan sürdür.
    - Çok yuvalı okuyucu: LUN'ları tek tek sorgula, kart takılı olanı seç (şu an LUN 0).
    - 1. maddedeki servisle arka planda yazma.
13. [x] **Sahte kart testi (gerçek kapasite)** — telefon dükkânı için çok işe yarar: ✅ 8.15
    kartın tamamına iz bırakan veri yaz, geri oku, "gerçek kapasite X GB" raporu (H2testw mantığı).
    Kart araçlarına "Kapasite testi".
14. [x] **Temizlik** (FG, CX): uygulama önbellekleri (izin elverdiğince), boş klasörler, ✅ 8.16
    büyük dosyalar, eski indirilenler, ekran görüntüleri, **kopya dosyalar** (önce boyut, sonra
    SHA-1 ile eşleşme). Kök listede "Temizlik" bölümü.
15. [ ] **Arşiv içine ekleme/silme** (XP, MX, TC): normal (parolasız) ZIP'lerde de; zip4j
    zaten var, `ZipFs` yerine yazılabilir bir `Zip4jFs` kipi kullanılabilir.
16. [x] **Video oynatıcı:** ExoPlayer (Media3) ile; `.srt` altyazı, kaydırarak ses/parlaklık/ileri ✅ 8.10 (ExoPlayer yerine yerleşik oynatıcı)
    sarma, hız, kaldığı yerden devam. (APK boyutu ~2 MB artar.)
17. [ ] **Izgara görünümü** + klasör başına görünüm (MX): resim/video klasörlerinde küçük
    resim ızgarası; ayar klasör yoluna göre saklanır.
18. [x] **APK araçları** (SE): `.apks/.xapk` kurma (`PackageInstaller` oturumu), yüklü ✅ 8.9 + 8.20
    uygulamanın tüm parçalarını `.apks` olarak dışa aktarma, APK izinleri/sürüm bilgisi.

### Ö3

19. [ ] **Sekmeler** (MX, TC): her panelde birden çok sekme, üstte küçük şerit.
20. [x] **Metin düzenleyici:** bul/değiştir, satır numarası, sözdizimi renklendirme ✅ 8.8
    (JSON, XML, HTML, Java, Python), kodlama seçimi (UTF-8, Windows-1251/1254).
21. [x] **EPUB okuyucu** (MX): EPUB zaten ZIP; bölümleri WebView'de göster. ✅ 8.19
22. [ ] **DLNA/UPnP gezme** (XP, CX) ve **Chromecast** (SE).
23. [ ] **FTPS (TLS)** istemci ve sunucu (commons-net `FTPSClient` mevcut).
24. [ ] **SSH terminal** (XP): JSch zaten var; basit terminal ekranı.
25. [x] **İki klasörü karşılaştır / eşitle** (TC): ad+boyut+tarih farkları, tek yönlü eşitleme. ✅ 8.18 (karşılaştırma; eşitleme yok)
26. [x] **Dosya bölme/birleştirme** (MX): büyük dosyayı FAT32 için 4 GB parçalara bölme ✅ 8.18
    (kart araçlarıyla uyumlu).
27. [x] **Geri al:** son taşıma/ad değiştirme/çöpe atma için 10 saniyelik "Geri al" çubuğu. ✅ 8.4
28. [x] **Bluetooth ile gönder** (MX): sistem paylaşımına yönlendirme yeterli. ✅ Paylaş menüsünde zaten var
29. [x] **Simge paketi ve serbest renk seçimi** (MX): Görünüm ekranına "Özel renk" (renk tekerleği). ✅ 8.18 (Material You renkleri; simge paketi yok)
30. [ ] **Tablet / katlanabilir düzen ve klavye kısayolları** (SE): Ctrl+C/V/X, Del, F2,
    ok tuşları, fare sağ tık menüsü.
31. [ ] **Widget:** depolama doluluğu + sık kullanılan klasörler.
32. [ ] **Otomatik görevler** (MX): "her gece DCIM'i USB'ye/SMB'ye yedekle" gibi zamanlanmış
    işler (`WorkManager`).

---

## 4. Önerilen sıra

1. Ö0 (test listesi, çökme kaydı, çeviriler)
2. Arka plan servisi (1) → müzik arka planda (2) → kart yazma kurtarma (12)
3. Kategoriler (3) + hızlı arama (4)
4. Kasa parmak izi (5), resim görüntüleyici (6), kısayol (7)
5. Sahte kart testi (13), temizlik (14), Shizuku (9), LAN tarama (10)
6. Bulut (8) — kullanıcı geliştirici hesabı açınca
7. Kalan Ö2 ve Ö3 maddeleri

## 5. Bilerek yapılmayacaklar

- **Root özellikleri:** uygulama root'suz kalacak (Shizuku bunun yerine).
- **RAR oluşturma:** RAR biçimi lisansı yalnız WinRAR'a ait; 7z/ZIP oluşturuluyor.
- **Reklam / abonelik:** yok.
