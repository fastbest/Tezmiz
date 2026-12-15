# Claude Köprüsü (Gravity Manager)

Claude, telefondaki dosyalara GitHub üzerinden ulaşır:

1. Claude, `kopru` dalına `komutlar/ID.json` dosyası yazar (ID: `20261209-153000-listele` gibi, sıralanabilir).
2. Gravity Manager (Ayarlar → Claude Köprüsü) bu klasörü 20 saniyede bir ya da "Şimdi eşitle" ile kontrol eder.
3. Komutu telefonda uygular, sonucu `sonuclar/ID.json` olarak yazar.
4. `sil` içeren komutlar telefonda **onaylanmadan** çalışmaz.

**Claude sadece `Dahili depolama/Claude` klasörüne erişir** (uygulamada sol listede "Claude" bölümü).
Yollar bu klasöre göredir (`proje.zip` = `/storage/emulated/0/Claude/proje.zip`); dışına çıkan yollar reddedilir.
Bir dosyada tek komut (nesne) ya da komut listesi (dizi) olabilir.

| islem | alanlar | ne yapar |
|---|---|---|
| `listele` | `yol` (vars. Claude klasörünün kökü), `derin`, `gizli` | dosya listesi: ad, tür, boyut, tarih |
| `ara` | `yol`, `desen` (`*.pdf` ya da parça) | ada göre arama |
| `bilgi` | `yol` | boyut, tarih, dosya sayısı, `bos_alan` |
| `ozet` | `yol`, `baslangic`?, `uzunluk`? | SHA-256 ve CRC32 (dosya ya da bayt aralığı) |
| `oku` | `yol` | metin dosyasının içeriğini döndürür (en çok 1 MB) |
| `yaz` | `yol`, `icerik`, `yedekle` (vars. true) | metin dosyası yazar/düzenler; eskisini `ad.yedek` olarak saklar |
| `adlandir` | `yol`, `yeni_ad` | ad değiştirir |
| `tasi` | `yol`, `hedef` (klasör ya da tam yol) | taşır |
| `kopyala` | `yol`, `hedef` | kopyalar |
| `klasor` | `yol` | klasör açar |
| `sil` | `yol` | **onaydan sonra** siler |
| `zip_sil` | `yol` | arşivi onaysız siler; **sadece** bu telefonda hatasız açılmış (`hatasiz: true`) ve sonra değişmemiş arşiv için |
| `zip_ac` | `yol`, `hedef`?, `sifre`?, `bozuk_atla`?, `sadece`? (zip içi ad listesi) | zip / 7z / tar / tar.gz açar; `bozuk_atla` ile CRC hatalı dosyaları atlayıp `atlanan` listesine yazar |
| `zipla` | `yol` ya da `yollar`, `hedef`?, `uzerine_yaz`? | zip yapar |
| `gonder` | `yol`, `ad`? | telefondaki dosyayı depoda `dosyalar/` içine yükler (en çok 25 MB) |
| `url_indir` | `url` (sadece github.com/…/releases/download/…), `hedef`?, `sha256`?, `boyut`? | GitHub sürümünden telefona indirir; kesilirse devam eder; SHA-256 tutmazsa siler |
| `indir` | `kaynak` (depo yolu), `hedef` (vars. kök) | depodaki dosyayı telefona yazar |

Örnek:

```json
[
  {"islem": "listele"},
  {"islem": "zip_ac", "yol": "proje.zip"},
  {"islem": "adlandir", "yol": "IMG_001.jpg", "yeni_ad": "fatura.jpg"}
]
```

Sonuç: `{"id", "zaman", "cihaz", "sonuclar": [{"islem", "durum": "tamam|hata|reddedildi", "mesaj"?, ...}]}`
