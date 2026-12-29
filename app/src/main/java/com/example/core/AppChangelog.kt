package com.example.core

/**
 * ============================================================================
 * BAKIM PROTOKOLÜ — CHANGELOG GÜNCELLEME KURALI (AI STUDIO & GELİŞTİRİCİLER)
 * ============================================================================
 * 1. Her anlamlı yeni özellik, kullanıcıya yansıyan iyileştirme veya hata
 *    düzeltmesinden sonra [AppChangelog.entries] listesinin EN BAŞINA yeni bir
 *    [AppChangelogEntry] kaydı ekle.
 * 2. Sıralama her zaman EN YENİDEN EN ESKİYE doğru olmalıdır; [AppChangelog.CURRENT_VERSION]
 *    en üstteki kaydın sürüm numarasını otomatik kullanır.
 * 3. Yalnızca kod tabanında gerçekten tamamlanmış ve çalışan özellikleri yaz;
 *    planlanan veya henüz eklenmemiş maddeler ekleme.
 * 4. Teknik sınıf/dosya adı jargonu yerine son kullanıcının kolayca anlayacağı
 *    sade Türkçe ile her sürüm için 2–4 özlü madde kullan.
 * 5. Liste şişmesini önlemek için arayüz varsayılan olarak en güncel kayıtları
 *    ([AppChangelog.recentEntries]) gösterir; gereksiz mikro kayıtları birleştir.
 * ============================================================================
 */

enum class AppChangelogCategory(val labelTr: String) {
    NEW("Yeni"),
    IMPROVEMENT("İyileştirme"),
    FIX("Düzeltme")
}

data class AppChangelogEntry(
    val version: String,
    val date: String,
    val title: String,
    val category: AppChangelogCategory,
    val highlights: List<String>
)

object AppChangelog {
    const val MAX_VISIBLE_ENTRIES: Int = 10

    val entries: List<AppChangelogEntry> = listOf(
        AppChangelogEntry(
            version = "v36.0",
            date = "28 Aralık 2026",
            title = "4 Sekmeli Sade Mimari, Açılış Doğruluk Yükseltmesi ve Derin Temizlik",
            category = AppChangelogCategory.IMPROVEMENT,
            highlights = listOf(
                "Uygulama 2 ana eksene odaklanan 4 sekmeli alt menüye (Oyunlar, Analiz, Kaşif, Profil) sadeleştirildi; Ayarlar her ekranın üst barındaki dişli ikonuyla açılır.",
                "Rakip analizi, koordinat çalıştırıcısı, Lichess bulmacaları, rövanş bulmacaları ve retro öğrenme modülleri güvenli veritabanı geçişiyle (v14) kaldırıldı; tüm maçların, hata profilin ve PDF raporların korundu.",
                "Açılış Özeti transpozisyon-güvenli gruplama, renk-bazlı Empirical Bayes, alt güven sınırı (LCB), kısa maç (<6 ply) filtresi, kitap dışı ilk hamle (ΔWin%), Kaşif'te İncele ve Örnek Maçı Aç butonlarıyla yükseltildi.",
                "UI ve PDF raporları aynı tekil açılış istatistik kaynağından beslenecek şekilde birleştirildi; PDF, zaman/tilt analizi, çift taş/ses setleri ve ONNX altyapısı eksiksiz korundu."
            )
        ),
        AppChangelogEntry(
            version = "v35.0",
            date = "28 Aralık 2026",
            title = "Analiz Kontrol Çubuğu, Değerlendirme Çubuğu ve Üst Menü Düzeltmesi",
            category = AppChangelogCategory.FIX,
            highlights = listOf(
                "Tahtanın altındaki kontrol ve sekme çubuğu (←, sekmeler, →) sabit 48 dp yüksekliğe kilitlendi; satırın ekranı kaplayarak altındaki motor varyantlarını ve içerik panelini gizlemesi giderildi.",
                "Motor aday satırları (MultiPV) sabit 28 dp yüksekliğe çekilerek başlangıç pozisyonunda ve tüm hamlelerde zıplama veya taşma olmadan temiz görünmesi sağlandı.",
                "Sağdaki değerlendirme çubuğu 22 dp genişlik ve 4 dp boşlukla yenilendi; skor metni (+0.3, 0.0, M2) artık net okunuyor.",
                "Üst bardaki kesilen \"Tam\" etiketi yerine sade ve geniş dokunma alanlı tam ekran/küçült ikonu eklendi."
            )
        ),
        AppChangelogEntry(
            version = "v34.0",
            date = "28 Aralık 2026",
            title = "500 Maç Toplu Analiz Hızlandırma ve Çapraz-Maç Önbellek",
            category = AppChangelogCategory.IMPROVEMENT,
            highlights = listOf(
                "Toplu analize 3 hız seçeneği (Hızlı 500 maç, Dengeli, Derin), sıra önceliği (En Yeni / Önce Kayıplar) ve isteğe bağlı \"Motorla Yeniden Tara\" anahtarı eklendi.",
                "Maçlar arası kalıcı konum önbelleği (yeni v13 tablosu), 5 katmanlı gereksiz arama filtresi (Lichess eval, kitap, tek hamle, oyun sonu tablosu, açıkça bitmiş konumlar), tersten tarama ve yalnızca oyuncunun kendi hatalarına derin çoklu varyant taramasıyla analiz ciddi biçimde hızlandırıldı.",
                "Veritabanı kayıtları 15 maçlık gruplar hâlinde birleştirildi, bildirimler ve ilerleme ekranı sakinleştirildi, analiz sırasında Hata Profili ağır hesaplamaları ertelendi ve canlı hız (maç/dk), kalan süre ile önbellek yüzdesi eklendi."
            )
        ),
        AppChangelogEntry(
            version = "v33.0",
            date = "28 Aralık 2026",
            title = "Ekran Sığdırma, Akıllı Tahta Boyutlandırma ve Alt Menü İyileştirmesi",
            category = AppChangelogCategory.FIX,
            highlights = listOf(
                "Alt menüdeki sekme adları sadeleştirildi (Oyunlar, Analiz, Keşfet, Bulmaca, Menü) ve orantılı yazı tipi kullanılarak dar ekranlarda sağdan kesilme sorunu giderildi.",
                "Koordinat Çalıştırıcısı tek ekrana rahat sığacak şekilde sıkılaştırıldı; altta yarı kesik görünen istatistik paneli temiz bir \"İstatistik\" alt penceresine taşındı.",
                "Analiz, Açılış Kâşifi ve tüm bulmaca ekranlarına ekran genişliği ile yüksekliğini birlikte hesaplayan ortak akıllı tahta boyutlandırıcısı eklendi; kısa/bölünmüş ekranlarda ve büyük yazı boyutlarında otomatik güvenli kaydırma devreye girer.",
                "Liste ekranlarında alt menü boşlukları artırıldı, buton ve satırlarda esnek yükseklik kullanılarak yazı kesilmeleri önlendi."
            )
        ),
        AppChangelogEntry(
            version = "v32.0",
            date = "28 Aralık 2026",
            title = "Hata Profili Yenilemesi, Hızlı Özet Tablosu ve PDF Güçlendirmesi",
            category = AppChangelogCategory.IMPROVEMENT,
            highlights = listOf(
                "Hata Profili ekranı sadeleştirilip etki sırasına (maç başına kazanma yüzdesi kaybına) göre yeniden düzenlendi; tek dokunuşla rövanş bulmacasına ve Repertuvar Stüdyosu'na geçiş eklendi.",
                "Az verili istatistiklerde yanıltıcı grafikler yerine \"Veri birikiyor\" uyarılı sade çubuklar gösterilir; nadir kategoriler tek açılır grupta toplanır ve gereksiz ağır hesaplamalar önlenir.",
                "Kalıcı maç hata özeti tablosu (v12 geçişi) ve iki katmanlı filtre önbelleği sayesinde Hata Profili filtre değişimleri hızlandırıldı.",
                "Türkçe yerel ayar/sayı güvenliği, bozuk maç kaydı yalıtımı, PDF bellek temizliği ile depolama hata bildirimleri güçlendirildi ve kapsamlı regresyon testleri eklendi."
            )
        ),
        AppChangelogEntry(
            version = "v31.0",
            date = "28 Aralık 2026",
            title = "Hızlı Artımlı Senkronizasyon, Güvenli Önbellek Temizliği ve Akıcılık",
            category = AppChangelogCategory.IMPROVEMENT,
            highlights = listOf(
                "Lichess maç eşitleme artık yalnızca en son kayıtlı maçtan sonraki yeni oyunları indirerek daha hızlı ve düşük veri tüketimli çalışır; gerektiğinde \"Tümünü Yeniden Kontrol Et\" seçeneği kullanılabilir.",
                "Ayarlar ekranındaki önbellek temizleme satırı geçici PDF ve önbellek boyutunu MB olarak gösterir; analiz edilen maçlara, bulmacalara veya kayıtlı hatalara dokunmadan yalnızca geçici dosyaları temizler.",
                "PDF raporu ve hata açıklamaları tek bir ortak Türkçe rehberde birleştirildi; boşta çalışan simge animasyonları sadeleştirilip ekran görünürlüğüne bağlanarak pil verimliliği artırıldı.",
                "Kullanılmayan motor/ekran kalıntıları temizlendi, bellek/iptal güvenliği güçlendirildi ve deterministik satranç doğruluk test paketi eklendi."
            )
        ),
        AppChangelogEntry(
            version = "v30.0",
            date = "28 Aralık 2026",
            title = "Analiz Ok Hiyerarşisi, Varyant Eşleşmesi ve Kod Sağlığı",
            category = AppChangelogCategory.IMPROVEMENT,
            highlights = listOf(
                "Analiz tahtasındaki çoklu motor okları tek mavi ton ailesinde kademeli kalınlık, opaklık ve çizim sırasıyla yenilendi; en iyi motor hamlesi her zaman en üstte görünür.",
                "Varyant listesindeki sıra rozetleri ve sol kenar şeritleri tahtadaki oklarla birebir renklendirildi; oka veya varyant rozetine dokunarak ilgili adayı geçici olarak öne çıkarabilirsin.",
                "Doğruluk/kazanma yüzdesi ve açılış kitabı hesapları tek kaynakta birleştirildi; büyük analiz ve arayüz modülleri bölünerek uygulama kararlılığı güçlendirildi."
            )
        ),
        AppChangelogEntry(
            version = "v29.0",
            date = "28 Aralık 2026",
            title = "Hata Profili Görsel PDF Koçluk Raporu",
            category = AppChangelogCategory.NEW,
            highlights = listOf(
                "Hata Profilindeki tüm istatistikler, 3'lü evre karneleri, grafikler ve gerçek maç tahtaları tamamen çevrimdışı PDF koçluk raporu olarak dışa aktarılabilir.",
                "Raporlar tam Türkçe karakter destekli yazı tipleriyle (Noto Sans ve Roboto Mono) çizilir; tek dokunuşla cihaza kaydedilebilir veya paylaşılabilir."
            )
        ),
        AppChangelogEntry(
            version = "v28.0",
            date = "28 Aralık 2026",
            title = "Donanım Hızlandırma ve Kesintisiz Arka Plan Analizi",
            category = AppChangelogCategory.IMPROVEMENT,
            highlights = listOf(
                "Bildirim çubuğundan canlı ilerleme gösteren ve iptal edilebilen arka plan servisi eklendi; ekran kilitlense veya uygulama değişse bile toplu maç analizi kesintisiz sürer.",
                "İşlemci profili, termal koruma, uyarlanabilir analiz bütçesi ve önbellekli tahta çizimiyle pil ve ısınma dengeli daha akıcı performans sağlandı."
            )
        ),
        AppChangelogEntry(
            version = "v27.0",
            date = "27 Aralık 2026",
            title = "Kişisel Satranç Koçluğu, Rövanş Bulmacaları ve 3'lü Karneler",
            category = AppChangelogCategory.NEW,
            highlights = listOf(
                "Kendi maçlarında yaptığın hataları aralıklı tekrar (SM-2) yöntemiyle çalıştıran Rövanş Bulmacaları ve kapanan hata rozetleri eklendi.",
                "Açılış, Oyun Ortası ve Oyun Sonu için dinamik 0–100 puanlı 3'lü Evre Karneleri, zaman baskısı/tilt analizi ve öğretici hata açıklama pencereleri eklendi."
            )
        ),
        AppChangelogEntry(
            version = "v26.0",
            date = "27 Aralık 2026",
            title = "Minimalist Lichess V2 Arayüzü, Sabit Tahta ve Açılış Kâşifi",
            category = AppChangelogCategory.NEW,
            highlights = listOf(
                "Analiz tahtası üst çubuğun altına sabitlenerek varyant güncellemelerinde tahtanın kayması giderildi; tahta olan tüm ekranlara Tam / Orta / Küçük boyut geçişi eklendi.",
                "Lichess Açılış Kâşifi, Rakip Açılış Tarayıcısı, Stockfish 18 + ONNX (Maia-3 / Leela Lc0) motor seçicisi ve 7 taşlı Syzygy oyunsonu tablosu sade arayüzde toplandı."
            )
        )
    )

    /** Always reflects the newest changelog entry version. */
    val CURRENT_VERSION: String
        get() = entries.firstOrNull()?.version ?: "v1.0"

    /** Returns the most recent changelog entries without bloating the UI sheet. */
    fun recentEntries(limit: Int = MAX_VISIBLE_ENTRIES): List<AppChangelogEntry> =
        entries.take(limit.coerceAtLeast(1))
}
