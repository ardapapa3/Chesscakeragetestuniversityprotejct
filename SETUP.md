# RageChess — Kurulum

## Gereksinimler
- Android Studio / Android SDK
- Android 12+ cihaz, ARM64-v8a
- Gemini API key (taş şekillerini tanıma adımı için)

## Stockfish 19 ARM64 motoru (zorunlu)

Kaynak ZIP içinde motor ikilisi bulunmuyor. Resmî Stockfish 19 Android ARM64 paketini indirip
çıkan çalıştırılabilir dosyayı şu konuma `libstockfish.so` adıyla koy:

`app/src/main/jniLibs/arm64-v8a/libstockfish.so`

Resmî sürüm sayfası:
https://github.com/official-stockfish/Stockfish/releases/tag/sf_19

Stockfish'in Android ARM64 paketindeki `stockfish` dosyasını kopyalayıp adını
`libstockfish.so` yap. Bu dosya olmadan APK derlenebilir, ancak motor başlatılamaz.
Dağıtımda Stockfish GPL-3.0-or-later lisansını ve ilgili kaynak/teklif yükümlülüklerini
yerine getir.

## Build

```bash
./gradlew assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

## Kullanım

1. RageChess'i aç ve Gemini API key gir.
2. Başlat'a bas; istenen Android izinlerini ver.
3. Tahtayı tam görünür yap ve ilk kurulumda "Taşları öğren" ile kalibre et.
4. Analiz düğmesine bas. Uygulama tek adaylı (MultiPV=1) Stockfish araması yapar ve
   motorun `bestmove` çıktısını değiştirmeden gösterir.

## Analiz profili

- MultiPV: 1 (arama gücünü alternatif varyantlara bölmez)
- Threads: cihaz çekirdek sayısına göre 1–8
- Hash: 256 MB
- UCI_LimitStrength: false
- Varsayılan arama süresi: 5000 ms

Daha uzun arama genellikle daha güçlü karar verir, ancak sınırlı süre ve donanımda
%100 doğruluk veya matematiksel olarak en iyi hamle garantisi yoktur. "Milyarlarca
analiz" ifadesi uygulama süresi ve mobil işlemci kapasitesi açısından gerçekçi bir
hedef değildir. Derinlik/NPS cihaz üzerinde ölçülmelidir.

## Sorun giderme

**Stockfish başlatılamadı:** `app/src/main/jniLibs/arm64-v8a/libstockfish.so` dosyasını,
ARM64 uyumunu ve çalıştırılabilir izinlerini kontrol et.

**Tahta bulunamadı:** Tahtanın tamamını ekranda göster; kalibrasyonu yeniden yap.
