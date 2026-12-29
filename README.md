# ChessLens

Lichess odaklı, native Android (Kotlin & Jetpack Compose) satranç analiz, kişisel koçluk ve açılış hazırlık uygulaması.

## Öne Çıkan Modüller (4 Sekmeli Sade Mimari)
- **Oyunlar & Toplu Analiz:** Lichess eşitleme, bildirimli Foreground Service (`BatchAnalysisService`), 3 hız seçeneği, çapraz-maç önbellek ve termal koruma.
- **Analiz Tahtası & Motorlar:** Stockfish 18 (native), ONNX (Maia-3 / Leela Lc0), Lichess Bulut, 7 taşlı Syzygy oyunsonu tablosu ve `EngineArrowPalette` ile tek mavi ton ailesinde kademeli MultiPV ok/varyant senkronizasyonu.
- **Açılış Kâşifi:** Lichess Ustalar / Lichess açılış gezgini, tuzak tarayıcı ve Profil Açılış Özeti'nden tek dokunuşla devam yolu inceleme.
- **Profil (Hata Profili & PDF):** 30 kategorili hata tespiti, 3'lü Evre Karneleri, SRS hata tekrarı, saat/tilt psikolojisi, transpozisyon-güvenli Açılış Doğruluk Karnesi ve çevrimdışı görsel PDF koçluk raporu.

---

## Changelog Güncelleme Kuralı

Bu projede çalışan tüm geliştiriciler ve yapay zekâ asistanları aşağıdaki sürüm notu disiplinine uymalıdır:

1. **Her Anlamlı Değişiklikte Güncelle:** Yeni bir özellik, kullanıcıya yansıyan performans/arayüz iyileştirmesi veya önemli bir hata düzeltmesi tamamlandığında `app/src/main/java/com/example/core/AppChangelog.kt` dosyasındaki `AppChangelog.entries` listesinin **en başına** yeni bir `AppChangelogEntry` kaydı ekle.
2. **Sıralama ve Sürüm Uyumu:** Kayıtlar her zaman **en yeniden en eskiye** sıralı olmalıdır. `AppChangelog.CURRENT_VERSION` en üstteki kayıttan otomatik beslenir; sürüm numarasını `app/build.gradle.kts` (`versionName`) ile uyumlu tut.
3. **Sadece Gerçek ve Sade Türkçe:** Yalnızca kod tabanında gerçekten ekli ve çalışan değişiklikleri yaz. Teknik sınıf/dosya adları yerine kullanıcının doğrudan anlayacağı sade Türkçe 2–4 madde kullan ve doğru kategoriyi (`Yeni` / `İyileştirme` / `Düzeltme`) seç.
4. **Şişmeyi Önle:** Küçük dahili düzenlemeleri aynı sürüm maddesi altında topla; Ayarlar içindeki "Sürüm Notları" penceresi `AppChangelog.recentEntries()` ile son kayıtları akıcı biçimde gösterir.
