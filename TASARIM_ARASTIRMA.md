# Gravity Manager — tasarım araştırması ve yapılacaklar

Konu: görünüm/estetik, geçiş efektleri, pencere açılışları, araç çubuğu sıralaması,
dosya açan araçlar (görüntüleyiciler).
Tarih: 5 Aralık 2026 · Sürüm: 8.1.1 · İlgili dosya: `RAKIP_KARSILASTIRMA.md` (özellik karşılaştırması)

## Kaynak notu

- Ölçüler ve hareket kuralları Material Design belgelerinden (material.io, m3.material.io,
  developer.android.com, Material Components Android `Motion.md`) alındı.
- Rakip bilgileri sürüm notlarından ve mağaza açıklamalarından; rakipler telefonda denenmedi.
- "Şu an" sütunları kod tabanından yazıldı; hiçbiri gerçek telefonda ölçülmedi.

---

## 1. Görünüm ve estetik

### 1.1 Genel yön

- Android 16 ile gelen **Material 3 Expressive** dili: daha kalın simgeler, daha belirgin
  renk blokları, "yaylı" (spring) animasyonlar. Files by Google bu tasarıma Ağustos 2025'te
  geçti (büyük küçük resimler, genişleyen FAB, hareketli geçişler).
- Bizim cam (glass) + lavanta varsayılanımız bu yöne uygun; eksik olan **tutarlılık**:
  her ekranın aynı ölçü, köşe, gölge ve hareket kurallarını kullanması.

### 1.2 Ölçü sistemi (önerilen sabitler → `Theme.java` içine)

| Öğe | Önerilen | Şu an | Not |
|---|---|---|---|
| Izgara | 4 dp katları | karışık (3, 5, 6, 7 dp) | tüm boşluklar 4/8/12/16/24 |
| Dokunma alanı | en az 48×48 dp | araç düğmeleri ✓, ✓ işareti 26 dp ✗, ok 16 dp ✗ | görsel küçük kalabilir, dokunma alanı büyütülür |
| Liste satırı | tek satır 48 dp, iki satır 64–72 dp | 40 dp (ayarlanabilir 34/40/50) | "Sıkı" 40 dp kalabilir ama dokunma alanı 48 |
| Satır simgesi | 24 dp (liste), 40 dp (küçük resim) | 18 dp simge / 30 dp kutu | küçük resimli dosyalarda 40 dp |
| Kenar boşluğu | 16 dp | 3–8 dp | panel dar olduğu için 8–12 dp makul |
| Üst çubuk | 56–64 dp | 52 dp | 56 dp |
| Köşe yarıçapı | küçük 8, orta 12, büyük 16, pencere 28 dp | 6–16 dp karışık | 4 sabit: `R_S, R_M, R_L, R_XL` |
| Yazı ölçeği | başlık 16, gövde 14, alt satır 12, etiket 11 sp | 14/11/9.5 sp | araç etiketleri 9.5 sp çok küçük → 11 sp |

### 1.3 Renk ve yüzey

- [ ] **Yüzey katmanları:** zemin → panel → satır → seçili satır → pencere; her biri tema
  renginden türetilmiş tonla (Material "surface container" mantığı). Şu an 4-5 ayrı elle
  seçilmiş renk var.
- [ ] **Cam stilde bulanıklık:** Android 12+ `RenderEffect.createBlurEffect` ile pencere ve
  alt çubuk arkasını bulanıklaştır; eski sürümlerde yarı saydam düz renk.
- [ ] **Dinamik renk (Material You):** Görünüm > Renk listesine "Duvar kâğıdından" seçeneği
  (Android 12+ `android.R.color.system_accent1_500`).
- [ ] **Durum renkleri sabit:** silme kırmızı, başarı yeşil, uyarı turuncu — tema renginden bağımsız.
- [ ] **Karanlık temada saf siyah seçeneği** (AMOLED): şarjı korur.

### 1.4 Simgeler

- Şu an: dosya türü simgeleri çok renkli ve dolu; araç çubuğu simgeleri de dolu. Üst çubuk simgeleri tek renk.
- [ ] Araç çubuğu ve menü simgelerini **tek renkli, 24 dp, 2 dp çizgili** bir sete çevir
  (tema rengine boyanır); renkli simgeler yalnız dosya türlerinde kalsın. Rakiplerden
  MiXplorer ve Solid Explorer simge paketi seçeneği sunuyor.
- [ ] Klasör simgesi tema rengine boyansın (seçilebilir: "Klasörler tema renginde").

### 1.5 Boş, yükleniyor ve hata durumları

- [ ] **Boş klasör:** ortada büyük soluk klasör çizimi + "Bu klasör boş" + "Yeni klasör" düğmesi.
- [ ] **Yükleniyor:** 350 ms'den uzun sürerse satır yerine **iskelet** (gri yanıp sönen
  çubuklar), dönen çember değil.
- [ ] **Hata:** kırmızı ince şerit + "Tekrar dene".
- [ ] **İzin yok:** tam ekran kart, tek düğme "İzin ver".

---

## 2. Geçiş efektleri

### 2.1 Kurallar (Material hareket sistemi)

Material'in dört geçiş kalıbı: **container transform** (bir öğe başka bir öğeye dönüşür),
**shared axis** (yan yana / ileri-geri adımlar), **fade through** (ilgisiz ekranlar),
**fade** (pencere, menü, bildirim çubuğu gibi ekranda beliren öğeler).

Süre ve eğri:

| Durum | Süre | Eğri (cubic-bezier) |
|---|---|---|
| Küçük durum değişimi (✓, anahtar, basma) | 100–150 ms | standart `0.2, 0, 0, 1` |
| Satır ekleme/çıkarma | 150–250 ms | standart |
| Pencere / menü açılış | 200–300 ms | vurgulu yavaşlayan `0.05, 0.7, 0.1, 1` |
| Pencere / menü kapanış | açılışın ~%60'ı (120–200 ms) | vurgulu hızlanan `0.3, 0, 0.8, 0.15` |
| Ekran geçişi | 300–450 ms | vurgulu |

Temel ilke: **giriş yavaşlayarak, çıkış hızlanarak; kapanış açılıştan kısa.**
Ayrıca Android'in "Animasyonları kaldır" erişilebilirlik ayarı açıksa
(`Settings.Global.ANIMATOR_DURATION_SCALE == 0`) tüm süreler 0 olmalı.

### 2.2 Şu an ve hedef

| Yer | Şu an | Hedef |
|---|---|---|
| Panel değiştirme | parmağı izleyen kayma, `DecelerateInterpolator`, 90–260 ms | ✓ iyi; eğriyi vurgulu yavaşlayana çevir, bırakınca hıza göre **yay** (spring) |
| Klasör açma/kapama | RecyclerView ekle/çıkar 120/100 ms | çocuk satırlar yukarıdan 8 dp kayarak + solarak, **sıralı** (her satır 15 ms gecikmeli, en çok 8 satır); ok 90° döner (şu an anında değişiyor) |
| Seçim çerçevesi | 160 ms solma | çerçeve eski satırdan yenisine **kayarak** gitsin (konum + yükseklik animasyonu) |
| ✓ işaretleme | anında renk | 120 ms ölçek 0.8→1 + renk |
| Yol çubuğu | anında yenilenir | yeni parça sağdan kayarak girer, silinen parça solarak çıkar |
| Ekran açma (görüntüleyiciler) | sistem `fade_in/fade_out` | **container transform**: dokunulan satırdan büyüyerek açılış (resim için küçük resimden tam ekrana) |
| Araçlar ekranı | fade | shared axis Z (hafif büyüyerek giriş) |
| Disk haritası yakınlaşma | 380 ms log-ölçekli | ✓ iyi |
| Liste kaydırma sonrası "en üste getirme" | `LinearSmoothScroller` | ✓ iyi; süreyi mesafeye göre sınırla (en çok 350 ms) |
| Silme | satır kaybolur | satır sola kayıp solar + alt satırlar yukarı kayar; altta "Geri al" çubuğu |
| Kopyalama bitti | durum çubuğunda yazı | ilerleme çubuğu dolunca kısa ✓ animasyonu |

### 2.3 Uygulama notları

- Ortak sınıf `Motion.java`: `EMPH_DECEL`, `EMPH_ACCEL`, `STANDARD` interpolatörleri
  (`PathInterpolator`), süre sabitleri, `scale()` (sistem animasyon ölçeğini uygular).
- Yay animasyonu için `androidx.dynamicanimation:dynamicanimation` (`SpringAnimation`,
  sönüm 0.8, sertlik orta); küçük bir kütüphane.
- RecyclerView için özel `ItemAnimator` (DefaultItemAnimator'dan türet, `animateAdd` içinde
  translationY + alpha + gecikme).
- Ekranlar arası container transform: `ActivityOptions.makeScaleUpAnimation(view, ...)`
  (kütüphanesiz, satırın konumundan büyüyerek açılır) — ilk adım için yeterli.

---

## 3. Pencere açılışları

### 3.1 Şu an

- Onay/giriş pencereleri: sistem `AlertDialog` (tema uyumlu, köşeleri sistemden).
- Basılı tutma menüsü: ortada `AlertDialog` içinde simgeli liste (ekranın %66'sı).
- Ayarlar: pencere içinde kaydırılan liste; Görünüm ayrı ekran.

### 3.2 Hedef

| Pencere türü | Önerilen biçim | Neden |
|---|---|---|
| Basılı tutma menüsü | **alttan açılan sayfa (bottom sheet)**; uzun listede yarım açılır, yukarı çekince tam | tek elle kullanım, başparmak erişimi; Material liste sayfası: satır 48 dp, simge 24 dp, kenar 16 dp |
| Onay (Sil?) | küçük ortada pencere, tehlikeli düğme kırmızı ve sağda | Material onay penceresi |
| Ad değiştir / yeni klasör | ortada pencere, yazı kutusu **otomatik odak + klavye açık**, ad uzantısız seçili | şu an klavye elle açılıyor |
| Sıralama | üst çubuktaki düğmenin altından açılan **açılır menü** (popup) | anlık seçim, sayfa açmaya gerek yok |
| Ayarlar | tam ekran sayfa, gruplu (Görünüm, Davranış, Ağ, Kasa, Hakkında) | pencere içinde uzun liste okunaksız |
| İlerleme (kopyalama vb.) | alttan küçük yüzen kart (ilerleme + iptal), ekranı kilitlemez | şu an durum çubuğu iyi; kart daha görünür |
| Bildirim/geri al | alttan **snackbar** (4 sn), "Geri al" düğmesi | toast yerine |

Açılış hareketi (hepsi için `Motion` sınıfından):
- Ortada pencere: alfa 0→1 + ölçek 0.92→1, 250 ms vurgulu yavaşlayan; kapanış 150 ms.
- Alt sayfa: alttan yukarı kayma 300 ms; arka plan karartması 0→%32.
- Açılır menü: çıktığı düğmeden büyüme (pivot düğme köşesi), 200 ms.

### 3.3 Yapılacaklar

- [ ] `Sheet.java`: kendi alt sayfa sınıfımız (Dialog + alta yaslı pencere + sürükleme
  tutamacı + kaydırarak kapatma). Basılı tutma menüsü, "Yeni…", paylaşım seçenekleri bunu kullanır.
- [ ] `L.Builder` ile açılan tüm pencerelere ortak pencere animasyonu (`windowAnimations` stili).
- [ ] Yazı kutulu pencerelerde otomatik klavye ve akıllı seçim (dosya adında uzantı hariç).
- [ ] Toast'ları snackbar'a çevir (`Snack.java`): silme, taşıma, ad değiştirme için "Geri al".
- [ ] Ayarları tam ekran sayfaya taşı (AppearanceActivity gibi), simgeli gruplar.

---

## 4. Araç çubuğu sıralaması

### 4.1 Şu an

Sağ sütunda sabit 15 düğme, bu sırayla: Üst klasör, Yeni klasör, Ad değiştir, Kopyala,
Taşı, Sil, ZIP yap, Arşivi aç, Paylaş, Şununla aç, Özellikler, Tümünü seç, Disk analizi,
Sık kullanılanlar, Yenile. Kullanılamayanlar soluk (alfa 0.42). Ekrana sığmayanlar kaydırılarak görülüyor.

X-plore'un ekran görüntülerindeki sıra (kullanıcının gönderdiği): Yenilikler, Üst klasör,
Disk analizi, Yeniden adlandır, Kopyala, Panoya kopyala, ZIP oluştur, Sil, Yeni klasör,
WiFi sunucusu — yani **yöne göre değil, sık kullanıma göre**, ve azaltılmış.

### 4.2 Öneri: bağlama göre değişen sıra

Kural: o an yapılabilecek işler önde, yapılamayanlar **gizli** (soluk değil). Sabit
olanlar: en üstte "Üst klasör", en altta "Diğer…" (kalanların listesi).

| Seçili olan | Sıra |
|---|---|
| Hiçbir şey / klasör içi | Üst klasör · Yeni klasör · Yapıştır (pano doluysa) · Tümünü seç · Sırala · Disk analizi · Diğer… |
| Tek dosya | Üst klasör · Kopyala · Taşı · Ad değiştir · Sil · Paylaş · Şununla aç · Özellikler · Diğer… |
| Tek klasör | Üst klasör · Kopyala · Taşı · Ad değiştir · Sil · ZIP yap · Sık kullanılanlara ekle · Özellikler · Diğer… |
| Birden çok öğe | Üst klasör · Kopyala · Taşı · Sil · ZIP yap · Paylaş · Toplu ad değiştir · Diğer… |
| Arşiv dosyası | Üst klasör · Arşivi aç · İçine bak · Kopyala · Sil · Paylaş · Diğer… |
| Arşiv / salt okunur konum içi | Üst klasör · Dışarı kopyala · Tümünü seç · Özellikler · Diğer… |

- Düğme sayısı en çok 8 → kaydırma gerekmez; etiketler 11 sp'ye büyüyebilir.
- Düğmeler değişirken 120 ms solma + kayma (fade through).

### 4.3 Kullanıcı ayarı

- [ ] Ayarlar > Araç çubuğu: düğmeleri sürükleyerek sırala, göster/gizle, "Varsayılana dön".
  Değerler `prefs` → `toolbarOrder` (virgüllü liste).
- [ ] "Bağlama göre değişsin" anahtarı (kapalıysa sabit kullanıcı sırası).
- [ ] Yatay ekranda araç çubuğu altta yatay şerit seçeneği.

### 4.4 Üst çubuk

- Şu an: Ara, Sırala, ⋮.
- [ ] Ara düğmesi üst çubuğu **arama kutusuna dönüştürsün** (shared axis), açılır menü değil.
- [ ] Görünüm (liste/ızgara) düğmesi eklensin.

---

## 5. Dosya açan araçlar (görüntüleyiciler)

### 5.1 Karşılaştırma

| Tür | GM şu an | Rakiplerde | Hedef |
|---|---|---|---|
| Resim | kaydırarak geçiş, basit | MiXplorer: GIF, büyük resimler, EXIF/XMP düzenleme, saydam arka plan dama deseni; Solid: HEIC yönü, hızlı görüntüleyici | iki parmak yakınlaştırma (en çok 8×), çift dokunma 2×, kaydırarak geçiş + **aşağı çekince kapanma**, döndür, EXIF paneli, GIF/WebP animasyon, HEIC/AVIF (`ImageDecoder`), saydam resimde dama deseni, alt şeritte küçük resimler, paylaş/sil/ad değiştir/döndür |
| Video | `VideoView` + `MediaController` | MiXplorer: altyazı, M3U8, ortaya çift dokunma oynat/duraklat, Chromecast/DLNA; X-plore: ücretli oynatıcı | ExoPlayer (Media3): sağda kaydırma ses, solda parlaklık, yatay kaydırma ileri/geri, çift dokunma ±10 sn, hız 0.5–2×, `.srt/.vtt` altyazı, kaldığı yerden devam, ekranı kilitle, resim içinde resim |
| Müzik | ekran oynatıcı, arka planda durur | MiXplorer: "arka planda çal" seçeneği, etiket düzenleyici; TC: kulaklık tuşları | `MediaSession` + bildirim, kilit ekranı denetimi, kulaklık tuşları, karışık/tekrar, sıra listesi, klasörü çal, uyku zamanlayıcısı, kapaktan renk alan arka plan |
| Metin | düz düzenleyici | MiXplorer: kod düzenleyici, büyük dosyalarda arama, satır sonu seçenekleri, 4 boşluk sekme | bul/değiştir, satır numarası, sözdizimi rengi (json, xml, html, js, java, py, md), kodlama seç (UTF-8, Windows-1251/1254, UTF-16), satır sonu (LF/CRLF), salt okuma kipi, büyük dosyada sayfa sayfa yükleme, yazı boyutu kıstırarak |
| PDF | sayfa sayfa kaydırma | MiXplorer: PDF, EPUB, XPS, CBZ, çok sayfalı TIFF okuyucu | yakınlaştırma, sayfaya git, gece kipi (renk ters), son sayfayı hatırla, küçük resim şeridi |
| E-kitap | yok | MiXplorer: EPUB, FB2, MOBI | EPUB (WebView, bölüm listesi, yazı boyutu) |
| Çizgi roman | arşiv olarak açılır | MiXplorer: CBZ/CBR resim görüntüleyicide | CBZ/CBR/CB7 → resim görüntüleyici sayfa kipi |
| HTML / Markdown | metin olarak | MiXplorer: MHT, Markdown, CHM görüntüleyici | WebView ile görüntüle (yerel, internet kapalı) |
| APK | uygulama simgesi + sistem kurucu | Solid: APK görüntüleyici, .apks kurma; MiXplorer: sertifika bilgisi | APK ayrıntı sayfası: ad, sürüm, paket, izinler, imza, boyut; Kur / Çıkar / Paylaş; .apks/.xapk kurma |
| Arşiv | klasör gibi | hepsi | ✓ iyi; açılırken üstte arşiv adı + "Çıkar" düğmesi sabit dursun |
| SQLite | tablo listesi + 200 satır | X-plore: SQLite gezgini; MiXplorer: düzenleyici | sayfalama, sütuna göre sıralama, arama, SQL sorgusu çalıştırma (salt okunur) |
| Hex | ilk 4 MB salt okunur | MiXplorer: hex düzenleyici | tüm dosyada gezinme (adrese git), bayt arama |
| Yazı tipi (ttf/otf) | yok | MiXplorer: font görüntüleyici | örnek metinle önizleme |
| Ses kaydı / zil | yok | TC: zil sesi seçici | "Zil sesi yap" eylemi |

### 5.2 Ortak kurallar

- [ ] Tüm görüntüleyiciler: üst çubuk + içerik; dokununca çubuklar **saklanır/gösterilir**
  (tam ekran okuma), 200 ms solma.
- [ ] Ortak eylem seti: Paylaş · Şununla aç · Sil · Ad değiştir · Özellikler.
- [ ] Klasördeki diğer dosyalara kaydırarak geçiş (resim, video, PDF, müzik).
- [ ] Uzak dosyalarda (FTP/SMB/USB) önce önbelleğe alırken ilerleme göster; videoyu akış olarak oynat.
- [ ] "Şununla aç" penceresi: yerleşik görüntüleyici en üstte + "Her zaman bununla aç" seçeneği.
- [ ] Ayarlar > Dosya açma: tür başına "Yerleşik / Sistem uygulaması" seçimi (X-plore'da var).

---

## 6. Öncelikli yapılacaklar listesi

Her madde ayrı sürüm; her sürümden sonra kullanıcıdan ekran görüntüsü istenir.

**Ö1 — görünür fark, az risk**
1. [x] `Motion.java` + sistem animasyon ölçeği; tüm mevcut animasyonlar buna geçer. ✅ 8.2
2. [x] Ölçü sabitleri (4 dp ızgara, köşeler, 48 dp dokunma alanları); ✓ ve ok dokunma alanı. ✅ 8.2 (dokunma alanları)
3. [x] Bağlama göre araç çubuğu (en çok 8 düğme, gizle/göster, geçiş animasyonu). ✅ 8.3
4. [x] Basılı tutma menüsünü alt sayfaya çevir. ✅ 8.4
5. [x] Klasör açmada ok dönmesi + sıralı satır girişi; seçim çerçevesinin kayması. ✅ 8.2 (çerçeve kayması yok)
6. [x] Boş klasör / iskelet yükleme / hata durumları. ✅ 8.4 (iskelet yok)
7. [x] Snackbar + "Geri al" (sil, taşı, ad değiştir). ✅ 8.4

**Ö2 — görüntüleyiciler**
8. [x] Resim görüntüleyici (yakınlaştırma, aşağı çekip kapatma, EXIF, GIF, HEIC). ✅ 8.7
9. [x] Müzik arka planda + bildirim (Myplayer kodu örnek). ✅ 8.5
10. [x] Video: ExoPlayer, hareketler, altyazı, kaldığı yerden devam. ✅ 8.10 (yerleşik oynatıcıyla)
11. [x] Metin: bul/değiştir, satır no, kodlama, sözdizimi rengi. ✅ 8.8
12. [x] APK ayrıntı sayfası. ✅ 8.9
13. [x] PDF: yakınlaştırma, gece kipi, sayfaya git. ✅ 8.11

**Ö3 — cilalama**
14. [ ] Ayarlar tam ekran ve gruplu; araç çubuğu düzenleyici.
15. [x] Ekran açılışlarında satırdan büyüme (container transform). ✅ 8.2 (ekranlar büyüyerek açılıyor; satırdan değil)
16. [ ] Arama üst çubukta yerinde açılsın; liste/ızgara düğmesi.
17. [x] Cam stilde bulanıklık (Android 12+), dinamik renk, AMOLED siyah. ✅ 8.18 (bulanıklık yok)
18. [ ] Tek renkli araç simgesi seti; klasörler tema renginde seçeneği.
19. [x] EPUB, CBZ, HTML/Markdown, yazı tipi görüntüleyicileri; SQLite sorgu; hex adrese git. ✅ 8.19 (yazı tipi, SQLite sorgu, hex yok)

## 7. Kontrol listesi (her sürümde)

- [ ] Açık / koyu / cam temalarda üç ekran görüntüsü.
- [ ] "Animasyonları kaldır" açıkken uygulama donmadan çalışıyor mu.
- [ ] En büyük yazı boyutunda yazılar kesiliyor mu.
- [ ] Küçük ekran (5") ve yatay ekranda araç çubuğu sığıyor mu.
- [ ] Dokunma alanları 48 dp (Android Studio olmadan: geliştirici seçenekleri > "Düzen sınırlarını göster").
