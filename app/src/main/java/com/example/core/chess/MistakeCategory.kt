package com.example.core.chess

import androidx.compose.runtime.Immutable

enum class MistakeCategoryGroup(val labelTr: String) {
    TACTICAL("Taktik"),
    OPENING("Açılış"),
    POSITIONAL("Konumsal"),
    ENDGAME("Oyun Sonu"),
    PSYCHOLOGY_TIME("Zaman & Karar")
}

/**
 * 30 concrete, self-analysis-oriented chess mistake categories (10 core + 20 specialized)
 * accumulated across games so players immediately recognize recurring tactical, opening,
 * positional, endgame, and time/decision habits.
 */
enum class MistakeCategory(
    val key: String,
    val turkishLabel: String,
    val checkQuestion: String,
    val shortAdvice: String,
    val quickDrill: String,
    val group: MistakeCategoryGroup,
    val severityWeight: Float,
    val accentColorArgb: Long
) {
    // ── Core 10 Categories ───────────────────────────────────────────────────
    HANGING_PIECE(
        key = "hanging_piece",
        turkishLabel = "Taş Uyuma (Boşta Taş Bırakma)",
        checkQuestion = "Bunu oynarsam rakip ne yapar?",
        shortAdvice = "Bunu oynarsam rakip ne yapar? Gideceğin karenin ve geride bıraktığın taşların korumasını hamleden önce tek tek say.",
        quickDrill = "Boşta taş ve taş koruma bulmacaları çöz.",
        group = MistakeCategoryGroup.TACTICAL,
        severityWeight = 1.4f,
        accentColorArgb = 0xFFE05252
    ),
    MISSED_FREE_PIECE(
        key = "missed_free_piece",
        turkishLabel = "Bedava Taş / Taktik Kaçırma",
        checkQuestion = "Rakibin boşta veya aşırı yüklenmiş taşı var mı?",
        shortAdvice = "Önce rakibin son hamlesi neyi savunmasız bıraktı ona bak. Şah çekiş, taş alma ve tehdit hamlelerini her tur ilk sırada tara.",
        quickDrill = "Savunucuyu yok etme ve taktik bulmacaları çöz.",
        group = MistakeCategoryGroup.TACTICAL,
        severityWeight = 1.3f,
        accentColorArgb = 0xFFE57352
    ),
    MATE_OVERSIGHT(
        key = "mate_oversight",
        turkishLabel = "Mat Gözden Kaçırma / Mat Yeme",
        checkQuestion = "Şah çekiş hamleleri ne getiriyor?",
        shortAdvice = "Şah çekiş hamlelerine her zaman ilk seferde bak — hem kendin hem rakip için. Kaçış karesi olmayan şahları hemen işaretle.",
        quickDrill = "1–2 hamlede mat bulmacaları çöz.",
        group = MistakeCategoryGroup.TACTICAL,
        severityWeight = 1.6f,
        accentColorArgb = 0xFFD93838
    ),
    TACTICAL_FORK_PIN(
        key = "tactical_fork_pin",
        turkishLabel = "Çatal, Açmaz ve Şiş Tuzağı",
        checkQuestion = "Değerli taşlarım aynı hat veya at menzilinde mi?",
        shortAdvice = "Şah, vezir ve kalelerini aynı hat ya da çaprazda bırakma. Oynadıktan sonra rakibin at çatalı veya açmaz atıp atamayacağını kontrol et.",
        quickDrill = "Çatal, açmaz ve şiş bulmacaları çöz.",
        group = MistakeCategoryGroup.TACTICAL,
        severityWeight = 1.35f,
        accentColorArgb = 0xFFEA580C
    ),
    BAD_TRADE(
        key = "bad_trade",
        turkishLabel = "Kötü Taş Değişimi / Kalite Kaybı",
        checkQuestion = "Değişim sonrası kimin taşı daha aktif kalıyor?",
        shortAdvice = "Taş değişmeden önce 'alırsa neyle alırım, sonra kim aktif kalır?' diye sor. İyi filini veya aktif taşını gereksizce verme.",
        quickDrill = "Üstünlüğü koruma ve sadeleştirme bulmacaları çöz.",
        group = MistakeCategoryGroup.POSITIONAL,
        severityWeight = 1.1f,
        accentColorArgb = 0xFFCA8A04
    ),
    KING_SAFETY(
        key = "king_safety",
        turkishLabel = "Şah Güvenliği & Rok İhlali",
        checkQuestion = "Şahım güvende mi, merkez kapalı mı?",
        shortAdvice = "Şahını erken rokla güvenceye al. Merkez açıkken şahı ortada tutma ve rok hakkını gereksizce bozma.",
        quickDrill = "Şah kanadı saldırısı ve savunma bulmacaları çöz.",
        group = MistakeCategoryGroup.POSITIONAL,
        severityWeight = 1.25f,
        accentColorArgb = 0xFFD97706
    ),
    OPENING_DEVELOPMENT(
        key = "opening_development",
        turkishLabel = "Açılış & Gelişim Hatası",
        checkQuestion = "Bu hamle yeni bir taş geliştiriyor mu?",
        shortAdvice = "İlk 10 hamlede her taşla bir kez oyna: merkez piyonu, atlar, filler ve rok. Kenar piyonlarıyla vakit kaybetme.",
        quickDrill = "En sık oynadığın 2 açılışın ilk 6 hamlesini tekrar et.",
        group = MistakeCategoryGroup.OPENING,
        severityWeight = 0.9f,
        accentColorArgb = 0xFF2563EB
    ),
    PAWN_STRUCTURE(
        key = "pawn_structure",
        turkishLabel = "Piyon Yapısı & Zayıf Kare",
        checkQuestion = "Bu piyon sürüşünün arkasında boş kare kalıyor mu?",
        shortAdvice = "Piyon hamlesi geri alınamaz; sürmeden önce geride kalan zayıf karelere ve duble/izole piyon oluşup oluşmadığına bak.",
        quickDrill = "Piyon yapısı ve ileri sürülmüş piyon bulmacaları çöz.",
        group = MistakeCategoryGroup.POSITIONAL,
        severityWeight = 0.85f,
        accentColorArgb = 0xFFB45309
    ),
    ENDGAME_TECHNIQUE(
        key = "endgame_technique",
        turkishLabel = "Oyun Sonu Tekniği & Piyon Yarışı",
        checkQuestion = "Şahım aktif mi, piyon yarışı kimin lehine?",
        shortAdvice = "Vezirler düşünce şahını merkeze yürüt. Piyon sürmeden önce kare kuralını ve opozisyonu say; kaleni aktif tut.",
        quickDrill = "Kale ve piyon oyun sonu bulmacaları çöz.",
        group = MistakeCategoryGroup.ENDGAME,
        severityWeight = 1.1f,
        accentColorArgb = 0xFF0D9488
    ),
    PASSIVE_POSITIONAL(
        key = "passive_positional",
        turkishLabel = "Pasif Hamle & Konumsal Hata",
        checkQuestion = "En pasif taşım hangisi, onu nasıl iyileştiririm?",
        shortAdvice = "Acil tehdit yoksa en pasif taşını merkez veya açık hatta taşı. Geri çekilmeden önce taşının aktif kalacağı ileri kareyi ara.",
        quickDrill = "Sessiz hamle ve konumsal bulmacalar çöz.",
        group = MistakeCategoryGroup.POSITIONAL,
        severityWeight = 0.8f,
        accentColorArgb = 0xFF64748B
    ),

    // ── 20 Specialized Categories ────────────────────────────────────────────
    BACK_RANK_WEAKNESS(
        key = "back_rank_weakness",
        turkishLabel = "Arka Sıra Zafiyeti / Matı",
        checkQuestion = "Şahımın arka sırada kaçacak hava deliği (luft) var mı?",
        shortAdvice = "Ağır taşları 1./8. yataydan uzaklaştırmadan önce şahına güvenli bir hava deliği aç ve koridor matı tehdidini kontrol et.",
        quickDrill = "Arka sıra matı (backRankMate) bulmacaları çöz.",
        group = MistakeCategoryGroup.TACTICAL,
        severityWeight = 1.5f,
        accentColorArgb = 0xFFDC2626
    ),
    DISCOVERED_ATTACK_BLINDNESS(
        key = "discovered_attack_blindness",
        turkishLabel = "Açarak Şah / Açarak Saldırı Körlüğü",
        checkQuestion = "Öndeki taş çekilirse arkasındaki uzun menzilli taş nereye bakıyor?",
        shortAdvice = "Aynı hat veya çaprazda duran kale, fil ve vezirlerin arkasındaki gizli açarak şah/saldırı yollarını her hamlede tara.",
        quickDrill = "Açarak saldırı (discoveredAttack) bulmacaları çöz.",
        group = MistakeCategoryGroup.TACTICAL,
        severityWeight = 1.3f,
        accentColorArgb = 0xFFEF4444
    ),
    OVERLOADED_DEFLECTION(
        key = "overloaded_deflection",
        turkishLabel = "Aşırı Yüklenmiş Taş & Saptırma",
        checkQuestion = "Aynı anda iki farklı tehdidi tutan tek bir taşım var mı?",
        shortAdvice = "İki görevi birden üstlenen taşı ekstra bir koruyucuyla rahatlat; rakipte böyle bir taş görünce saptırma hamlesini ara.",
        quickDrill = "Saptırma (deflection) bulmacaları çöz.",
        group = MistakeCategoryGroup.TACTICAL,
        severityWeight = 1.25f,
        accentColorArgb = 0xFFF97316
    ),
    ZWISCHENZUG_MISSED(
        key = "zwischenzug_missed",
        turkishLabel = "Ara Hamle (Zwischenzug) Atlaması",
        checkQuestion = "Otomatik geri almadan önce daha güçlü bir ara şah veya tehdit var mı?",
        shortAdvice = "Taş değişimlerinde refleksle hemen geri alma; önce ara şah çekişi veya daha değerli bir karşı tehdidi kontrol et.",
        quickDrill = "Ara hamle (intermezzo) bulmacaları çöz.",
        group = MistakeCategoryGroup.TACTICAL,
        severityWeight = 1.2f,
        accentColorArgb = 0xFFFB923C
    ),
    TRAPPED_PIECE(
        key = "trapped_piece",
        turkishLabel = "Sıkışmış Taş",
        checkQuestion = "Bu taşı ileri sürersem rakip piyonları geri dönüş yolunu kapatır mı?",
        shortAdvice = "Fil, at veya veziri rakip bölgesine sokmadan önce en az bir güvenli geri çekilme karesi bırak.",
        quickDrill = "Sıkışmış taş (trappedPiece) bulmacaları çöz.",
        group = MistakeCategoryGroup.TACTICAL,
        severityWeight = 1.25f,
        accentColorArgb = 0xFFE11D48
    ),
    REMOVING_THE_DEFENDER(
        key = "removing_the_defender",
        turkishLabel = "Savunucuyu Yok Etme",
        checkQuestion = "Önemli bir taşı koruyan tek savunucu ortadan kaldırılabilir mi?",
        shortAdvice = "Saldırdığın taşın koruyucusuna bak — savunucuyu temizlemek çoğu zaman doğrudan materyal veya mat kazandırır.",
        quickDrill = "Savunucuyu yok etme (capturingDefender) bulmacaları çöz.",
        group = MistakeCategoryGroup.TACTICAL,
        severityWeight = 1.25f,
        accentColorArgb = 0xFFF43F5E
    ),
    OPENING_REPEAT_PIECE(
        key = "opening_repeat_piece",
        turkishLabel = "Açılışta Aynı Taşla Tekrar Oynama",
        checkQuestion = "Diğer hafif taşlarım hâlâ başlangıç karesindeyken aynı taşı mı oynuyorum?",
        shortAdvice = "Zorunlu bir tehdit yoksa açılışta aynı at veya fille ikinci kez oynama; önce tüm hafif taşlarını geliştir ve rok at.",
        quickDrill = "Açılış gelişim bulmacaları çöz.",
        group = MistakeCategoryGroup.OPENING,
        severityWeight = 0.85f,
        accentColorArgb = 0xFF3B82F6
    ),
    EARLY_QUEEN_OUTING(
        key = "early_queen_outing",
        turkishLabel = "Erken Vezir Çıkışı & Tempo Verme",
        checkQuestion = "Veziri şimdi çıkarırsam rakip hafif taşlarla tempo kazanarak kovalayabilir mi?",
        shortAdvice = "İlk 7 hamlede net kazanç yoksa veziri erken çıkarma; rakip gelişirken vezirini kovalamasına izin verme.",
        quickDrill = "Açılış tuzağı ve gelişim bulmacaları çöz.",
        group = MistakeCategoryGroup.OPENING,
        severityWeight = 0.95f,
        accentColorArgb = 0xFF1D4ED8
    ),
    BAD_QUEEN_TRADE(
        key = "bad_queen_trade",
        turkishLabel = "Kötü Zamanlı Vezir Değişimi",
        checkQuestion = "Vezirler değişince oyun sonu benim mi yoksa rakibin mi işine yarar?",
        shortAdvice = "Saldırın varken rakibi rahatlatan vezir değişiminden kaçın; ağır baskı altındaysan veya materyal öndeysen vezir değişimini ara.",
        quickDrill = "Oyun ortası plan ve sadeleştirme bulmacaları çöz.",
        group = MistakeCategoryGroup.POSITIONAL,
        severityWeight = 1.0f,
        accentColorArgb = 0xFF9333EA
    ),
    CENTER_ABANDONMENT(
        key = "center_abandonment",
        turkishLabel = "Merkezi Terk Etme",
        checkQuestion = "Kenara oynarken d4/d5/e4/e5 merkez karelerini rakibe mi bırakıyorum?",
        shortAdvice = "Merkez sabitlenmeden kanat piyonlarıyla vakit kaybetme; d4-d5-e4-e5 kareleri üzerindeki kontrolünü koru.",
        quickDrill = "Açılış merkez kontrolü bulmacaları çöz.",
        group = MistakeCategoryGroup.OPENING,
        severityWeight = 0.9f,
        accentColorArgb = 0xFF0284C7
    ),
    BAD_BISHOP_LOCKED(
        key = "bad_bishop_locked",
        turkishLabel = "Kötü Fil / Kendi Piyonuna Kilitlenme",
        checkQuestion = "Piyonlarımı filimin rengine dizip kendi filimi hapsediyor muyum?",
        shortAdvice = "Piyonlarını elindeki filin ters rengine yerleştir ya da zinciri kilitlemeden önce filini piyonların önüne çıkar.",
        quickDrill = "Konumsal oyun ve sessiz hamle bulmacaları çöz.",
        group = MistakeCategoryGroup.POSITIONAL,
        severityWeight = 0.85f,
        accentColorArgb = 0xFF7C3AED
    ),
    OPEN_FILE_SEVENTH_RANK(
        key = "open_file_seventh_rank",
        turkishLabel = "Açık Hattı / 7. Yatayı Bırakma",
        checkQuestion = "Kalelerim açık hatta mı, rakibin 7. yatay girişini kapattım mı?",
        shortAdvice = "Açık hatları ve 7. yatayı rakibe kaptırma; kalelerini çiftleyip aktif hatlara ilk yerleşen taraf ol.",
        quickDrill = "Kale aktivitesi ve oyun ortası bulmacaları çöz.",
        group = MistakeCategoryGroup.POSITIONAL,
        severityWeight = 0.9f,
        accentColorArgb = 0xFF6366F1
    ),
    PASSED_PAWN_OVERSIGHT(
        key = "passed_pawn_oversight",
        turkishLabel = "Geçer Piyon İhmali",
        checkQuestion = "Geçer piyonumu sürmeli miyim yoksa rakibinkini hemen bloke etmeli miyim?",
        shortAdvice = "Geçer piyon itilmek ister; rakibin geçer piyonunu ise geç kalmadan taşla bloke et ve kaleni arkasına yerleştir.",
        quickDrill = "İleri sürülmüş piyon (advancedPawn) bulmacaları çöz.",
        group = MistakeCategoryGroup.ENDGAME,
        severityWeight = 1.15f,
        accentColorArgb = 0xFF14B8A6
    ),
    PASSIVE_ENDGAME_KING(
        key = "passive_endgame_king",
        turkishLabel = "Oyun Sonunda Pasif Şah",
        checkQuestion = "Vezirler düştü — şahımı merkeze ve aktif karelere yürüttüm mü?",
        shortAdvice = "Oyun sonunda şah bir saldırı taşıdır; kenarda saklamak yerine hemen merkeze ve rakip piyonlara doğru yürüt.",
        quickDrill = "Piyon oyun sonu (pawnEndgame) bulmacaları çöz.",
        group = MistakeCategoryGroup.ENDGAME,
        severityWeight = 1.05f,
        accentColorArgb = 0xFF0F766E
    ),
    STALEMATE_PERPETUAL_BLUNDER(
        key = "stalemate_perpetual_blunder",
        turkishLabel = "Pat / Sürekli Şah Tuzağı",
        checkQuestion = "Kazanç konumda rakip şahın hamlesi kalıyor mu veya sürekli şah çekebilir mi?",
        shortAdvice = "Açık kazanç konumda son hamleden önce pat ihtimalini ve rakip vezir/kale sürekli şah yollarını mutlaka kontrol et.",
        quickDrill = "Oyun sonu bitiricilik ve mat bulmacaları çöz.",
        group = MistakeCategoryGroup.ENDGAME,
        severityWeight = 1.45f,
        accentColorArgb = 0xFF059669
    ),
    OVERPRESSING_WINNING_POS(
        key = "overpressing_winning_pos",
        turkishLabel = "Kazanç Konumda Aşırı Risk / Sadeleştirmeme",
        checkQuestion = "Zaten net öndeyken taş değişip oyunu basitçe bitirebilir miyim?",
        shortAdvice = "Açık üstünlükte macera arama; aktif rakip taşlarını değişerek karşı şansları sıfırla ve temiz oyun sonuna geç.",
        quickDrill = "Üstünlüğü kazanca çevirme (crushing) bulmacaları çöz.",
        group = MistakeCategoryGroup.PSYCHOLOGY_TIME,
        severityWeight = 1.2f,
        accentColorArgb = 0xFF9333EA
    ),
    TUNNEL_VISION_OPPOSITE_WING(
        key = "tunnel_vision_opposite_wing",
        turkishLabel = "Tünel Görüşü (Karşı Kanat Körlüğü)",
        checkQuestion = "Bir kanada saldırırken tahtanın öbür ucundaki rakip tehdidini gördüm mü?",
        shortAdvice = "Hamleni oynamadan önce gözünü tahtanın tamamında (a'dan h'ye) gezdir; tek bir kanada kilitlenme.",
        quickDrill = "Savunma (defensiveMove) bulmacaları çöz.",
        group = MistakeCategoryGroup.PSYCHOLOGY_TIME,
        severityWeight = 1.2f,
        accentColorArgb = 0xFFA855F7
    ),
    TIME_TROUBLE_REFLEX(
        key = "time_trouble_reflex",
        turkishLabel = "Zaman Sıkışması Refleks Hatası",
        checkQuestion = "Saatim azaldığında bile 2 saniyelik hızlı 'boşta taş' kontrolü yapıyor muyum?",
        shortAdvice = "30 saniyenin altına inince karmaşık hesap yerine sağlam, tehdit bırakmayan basit hamleler seç; ilk 15 hamlede zaman biriktir.",
        quickDrill = "Kısa (short) hızlı taktik bulmacaları çöz.",
        group = MistakeCategoryGroup.PSYCHOLOGY_TIME,
        severityWeight = 1.1f,
        accentColorArgb = 0xFFEC4899
    ),
    GAVE_UP_BISHOP_PAIR(
        key = "gave_up_bishop_pair",
        turkishLabel = "Fil Çiftini Gereksiz Verme",
        checkQuestion = "Fil çiftimi atla değiştiğimde karşılığında net bir piyon/yapı kazancım var mı?",
        shortAdvice = "Açık konumlarda fil çifti güçlü bir silahtır; somut taktik veya yapısal kazanç olmadan filini ata değişme.",
        quickDrill = "Üstünlük koruma (advantage) bulmacaları çöz.",
        group = MistakeCategoryGroup.POSITIONAL,
        severityWeight = 0.85f,
        accentColorArgb = 0xFF8B5CF6
    ),
    KINGSIDE_PAWN_WEAKENING(
        key = "kingside_pawn_weakening",
        turkishLabel = "Şah Kanadı Piyonlarını Erken Sürme",
        checkQuestion = "f/g/h piyonunu sürünce şahımın önündeki çaprazlar ve kareler zayıflıyor mu?",
        shortAdvice = "Roklu şahın önündeki piyon kalkanına zorunlu olmadıkça dokunma; erken f/g/h sürüşleri kalıcı mat ağı açar.",
        quickDrill = "Şah kanadı savunma ve saldırı bulmacaları çöz.",
        group = MistakeCategoryGroup.POSITIONAL,
        severityWeight = 1.15f,
        accentColorArgb = 0xFFC2410C
    );

    /** Exhaustive severity tier label without an `else` branch so compiler enforces coverage. */
    fun severityLabelTr(): String = when (this) {
        MATE_OVERSIGHT,
        BACK_RANK_WEAKNESS,
        STALEMATE_PERPETUAL_BLUNDER,
        HANGING_PIECE -> "Kritik"
        TACTICAL_FORK_PIN,
        MISSED_FREE_PIECE,
        DISCOVERED_ATTACK_BLINDNESS,
        OVERLOADED_DEFLECTION,
        ZWISCHENZUG_MISSED,
        TRAPPED_PIECE,
        REMOVING_THE_DEFENDER,
        KING_SAFETY,
        OVERPRESSING_WINNING_POS,
        TUNNEL_VISION_OPPOSITE_WING -> "Yüksek"
        BAD_TRADE,
        ENDGAME_TECHNIQUE,
        PASSED_PAWN_OVERSIGHT,
        PASSIVE_ENDGAME_KING,
        TIME_TROUBLE_REFLEX,
        KINGSIDE_PAWN_WEAKENING,
        BAD_QUEEN_TRADE -> "Orta"
        OPENING_DEVELOPMENT,
        PAWN_STRUCTURE,
        PASSIVE_POSITIONAL,
        OPENING_REPEAT_PIECE,
        EARLY_QUEEN_OUTING,
        CENTER_ABANDONMENT,
        BAD_BISHOP_LOCKED,
        OPEN_FILE_SEVENTH_RANK,
        GAVE_UP_BISHOP_PAIR -> "Gelişim"
    }

    companion object {
        const val ANALYZER_VERSION: Int = 2

        private val KEY_MAP: Map<String, MistakeCategory> = buildMap(40) {
            for (cat in MistakeCategory.entries) put(cat.key.lowercase(java.util.Locale.ROOT), cat)
            // Backward compatibility with v1.5.0 keys
            put("tactical_blunder", TACTICAL_FORK_PIN)
            put("opening_error", OPENING_DEVELOPMENT)
            put("missed_win", MISSED_FREE_PIECE)
            put("positional_weakness", PASSIVE_POSITIONAL)
        }

        fun fromKey(key: String): MistakeCategory =
            KEY_MAP[key.trim().lowercase(java.util.Locale.ROOT)] ?: PASSIVE_POSITIONAL
    }
}

@Immutable
data class CategorizedMistake(
    val id: String,
    val gameId: String,
    val ply: Int,
    val moveSan: String,
    val bestMoveSan: String?,
    val bestMoveUci: String?,
    val quality: MoveQuality,
    val cpLoss: Int,
    val category: MistakeCategory,
    val detailReason: String,
    val phase: GamePhase,
    val openingName: String,
    val fenBefore: String,
    val fenAfter: String,
    val opponentName: String,
    val moverColor: PieceColor,
    // Module 1, 2, 3 & 5 closed-loop coaching metadata (all defaulted for full compatibility)
    val winDropPct: Double = 0.0,
    val psychologyTag: MistakePsychologyTag = MistakePsychologyTag.NORMAL,
    val errorTypeTag: String = "STANDARD",
    val humanFindabilityScore: Int = 75,
    val refutationPvUci: List<String> = emptyList(),
    val bestLinePvUci: List<String> = emptyList(),
    val multiPvBestGapWinPct: Double = 0.0,
    val playedMoveUci: String = "",
    val isGarbageTime: Boolean = false
)

@Immutable
data class GameMistakeSummary(
    val gameId: String,
    val mistakes: List<CategorizedMistake>,
    val blunderCount: Int,
    val mistakeCount: Int,
    val inaccuracyCount: Int,
    val countsByCategory: Map<MistakeCategory, Int>,
    val filteredToUserColor: PieceColor?,
    val garbageTimeExcludedCount: Int = 0
)
