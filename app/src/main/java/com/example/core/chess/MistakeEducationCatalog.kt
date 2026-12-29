package com.example.core.chess

import androidx.compose.runtime.Immutable

@Immutable
data class MistakeEducationTopic(
    val title: String,
    val badgeText: String? = null,
    val whatIsIt: String,
    val whyInYourGames: String,
    val howToImprove: String
)

/**
 * Single Source of Truth Turkish coaching & education catalog shared identically by:
 *  - In-app Mistake Education Popups (`MistakeEducationModal`)
 *  - Offline PDF Coaching Reports (`MistakeReportDataBuilder` / `MistakeProfilePdfGenerator`)
 *
 * Covers all 30 MistakeCategory values, Opening/Middlegame/Endgame sub-types,
 * Radar axes, KPI/stat cards, shared low-data notices, and concrete improvement steps.
 */
object MistakeEducationCatalog {

    const val INSUFFICIENT_DATA_TR: String =
        "Bu alt tür için henüz yeterli analiz edilmiş maç verisi bulunmuyor."

    const val MIN_RECOMMENDED_GAMES_FOR_STABILITY: Int = 5
    const val LOW_SAMPLE_MISTAKE_THRESHOLD: Int = 5
    const val LOW_SAMPLE_LABEL_TR: String = "Veri birikiyor"

    val TR_LOCALE: java.util.Locale = java.util.Locale.forLanguageTag("tr-TR")

    fun formatTr(pattern: String, vararg args: Any?): String =
        String.format(TR_LOCALE, pattern, *args)

    fun formatDecimalTr(value: Double, decimals: Int = 1): String {
        val safe = if (value.isFinite()) value else 0.0
        return String.format(TR_LOCALE, "%.${decimals.coerceIn(0, 4)}f", safe)
    }

    fun formatPercentTr(value: Double, decimals: Int = 0): String =
        "%${formatDecimalTr(value.coerceIn(0.0, 100.0), decimals)}"

    fun colorArgbFor(category: MistakeCategory): Long = category.accentColorArgb

    fun colorArgbForGroup(group: MistakeCategoryGroup): Long = when (group) {
        MistakeCategoryGroup.TACTICAL -> 0xFFE05252
        MistakeCategoryGroup.OPENING -> 0xFF2563EB
        MistakeCategoryGroup.POSITIONAL -> 0xFFD97706
        MistakeCategoryGroup.ENDGAME -> 0xFF0D9488
        MistakeCategoryGroup.PSYCHOLOGY_TIME -> 0xFF9333EA
    }

    fun lowDataNoticeFor(analyzedGamesCount: Int): String? =
        if (analyzedGamesCount in 1 until MIN_RECOMMENDED_GAMES_FOR_STABILITY) {
            "Not: Şu ana kadar yalnızca $analyzedGamesCount maç analiz edildi. " +
                "İstatistiksel güvenilirlik için en az $MIN_RECOMMENDED_GAMES_FOR_STABILITY–10 maç analiz etmeniz önerilir."
        } else {
            null
        }

    fun concreteImproveSteps(
        category: MistakeCategory,
        primaryPhase: String,
        psychologyInsight: String? = null
    ): List<String> {
        val steps = ArrayList<String>(3)
        steps.add(category.shortAdvice)
        steps.add("Hedefli Pratik: ${category.quickDrill} ($primaryPhase konumlarına öncelik ver).")
        val third = if (!psychologyInsight.isNullOrBlank()) {
            "Saat & Karar Disiplini: $psychologyInsight"
        } else {
            when (category.group) {
                MistakeCategoryGroup.TACTICAL ->
                    "Hamle Öncesi 3'lü Tarama: Her hamleden önce şah çekişler, taş alışlar ve rakibin karşı tehditlerini sırayla kontrol et."
                MistakeCategoryGroup.OPENING ->
                    "Açılış Disiplini: İlk 10 hamlede merkez kontrolü, tüm hafif taşların gelişimi ve erken rok kuralından sapma."
                MistakeCategoryGroup.POSITIONAL ->
                    "Konumsal Kontrol: En pasif taşını tespit et ve piyon sürmeden önce arkada bıraktığın zayıf kareleri tara."
                MistakeCategoryGroup.ENDGAME ->
                    "Oyun Sonu Refleksi: Vezirler değişilir değişilmez şahını merkeze yürüt ve geçer piyon yarışını her hamlede say."
                MistakeCategoryGroup.PSYCHOLOGY_TIME ->
                    "Tempo Yönetimi: Kritik anlarda ilk gördüğün refleks hamleyi 5 saniye durdurup rakibin en sert cevabını kontrol et."
            }
        }
        steps.add(third)
        return steps
    }

    fun forCategory(
        category: MistakeCategory,
        totalCount: Int,
        blunderCount: Int,
        avgCpLoss: Int,
        sharePct: Int,
        psychologySummary: CategoryPsychologySummary? = null,
        dominoTilt: DominoTiltSummary? = null,
        trendBadge: TrendBadge? = null,
        masteredRevengeCount: Int = 0
    ): MistakeEducationTopic {
        val whatIsIt = when (category) {
            MistakeCategory.HANGING_PIECE ->
                "Taş uyuma; savunmasız bir kareye taş bırakmak veya rakibin doğrudan bedava alabileceği bir taşı korumadan oyuna devam etmektir."
            MistakeCategory.MISSED_FREE_PIECE ->
                "Rakibin boşta bıraktığı veya basit bir taktikle alınabilecek taşını fark etmeyip başka bir hamleye yönelmektir."
            MistakeCategory.MATE_OVERSIGHT ->
                "Zorunlu mat serisini kaçırmak ya da rakibin şahına kurduğu mat ağını hamleden önce görememektir."
            MistakeCategory.TACTICAL_FORK_PIN ->
                "İki değerli taşın aynı anda tehdit edildiği çatal, hareket edemeyen taşın açmazda kalması veya şiş taktiklerine yakalanmaktır."
            MistakeCategory.BAD_TRADE ->
                "Aktif veya yapısal olarak daha değerli bir taşı, rakibe alan ya da inisiyatif kazandıran zayıf bir değişimle vermektir."
            MistakeCategory.KING_SAFETY ->
                "Merkez açıkken şahı ortada bırakmak, rok zamanlamasını kaçırmak veya şahın önündeki savunucuları erken uzaklaştırmaktır."
            MistakeCategory.OPENING_DEVELOPMENT ->
                "İlk 10 hamlede hafif taşları oyuna sokmak yerine tempo kaybettiren veya gelişimi geciktiren hamleler oynamaktır."
            MistakeCategory.PAWN_STRUCTURE ->
                "Geri alınamayan piyon sürüşleriyle zayıf kareler, izole/geri kalmış piyonlar veya delikli piyon zincirleri oluşturmaktır."
            MistakeCategory.ENDGAME_TECHNIQUE ->
                "Az taşlı konumlarda şah aktivitesi, opozisyon, geçer piyon yarışı veya temel kale/piyon tekniklerinde hata yapmaktır."
            MistakeCategory.PASSIVE_POSITIONAL ->
                "Taşlarını aktif kareler ve açık hatlar yerine pasif savunma karelerine çekerek inisiyatifi rakibe teslim etmektir."
            MistakeCategory.BACK_RANK_WEAKNESS ->
                "Şahın 1. veya 8. yatayda kendi piyonlarının arkasında sıkışık kalması nedeniyle kale/vezir koridor matına açık hale gelmesidir."
            MistakeCategory.DISCOVERED_ATTACK_BLINDNESS ->
                "Öndeki bir taş oynadığında arkasındaki fil, kale veya vezirin gizli hattının açılmasıyla doğan çifte saldırıyı görememektir."
            MistakeCategory.OVERLOADED_DEFLECTION ->
                "Aynı anda iki farklı kareyi veya taşı korumak zorunda kalan aşırı yüklenmiş savunucunun saptırılmasıyla oluşan kayıptır."
            MistakeCategory.ZWISCHENZUG_MISSED ->
                "Beklenen otomatik geri alma hamlesinden önce çok daha güçlü bir ara şah veya karşı tehdit hamlesini atlamaktır."
            MistakeCategory.TRAPPED_PIECE ->
                "Rakip bölgesine derinlemesine giren bir taşın piyonlar veya rakip taşlar tarafından kuşatılıp kaçış karesinin kalmamasıdır."
            MistakeCategory.REMOVING_THE_DEFENDER ->
                "Kritik bir kareyi veya taşı tutan tek savunucuyu ortadan kaldırarak anında materyal ya da mat kazanma fırsatını kaçırmaktır."
            MistakeCategory.OPENING_REPEAT_PIECE ->
                "Diğer at ve filler hâlâ başlangıç karesindeyken zorunlu bir neden olmadan aynı taşla üst üste oynamaktır."
            MistakeCategory.EARLY_QUEEN_OUTING ->
                "Veziri ilk 7 hamlede erken oyuna çıkarıp rakibin hafif taş geliştirirken vezirini tempo kazanarak kovalamasına izin vermektir."
            MistakeCategory.BAD_QUEEN_TRADE ->
                "Saldırı inisiyatifin varken rakibi rahatlatan veya rakibe üstün oyun sonu veren yanlış zamanlı vezir değişimidir."
            MistakeCategory.CENTER_ABANDONMENT ->
                "d4, d5, e4 ve e5 merkez kareleri için mücadele etmek yerine kenar hamleleriyle merkezi rakibe bırakmaktır."
            MistakeCategory.BAD_BISHOP_LOCKED ->
                "Merkez piyonlarını elindeki filin rengine kilitleyerek kendi filini uzun süre etkisiz bir büyük piyona dönüştürmektir."
            MistakeCategory.OPEN_FILE_SEVENTH_RANK ->
                "Açık dikey hatları ve 7./2. yatay girişlerini rakip kalelere bırakarak ağır taş baskısı yemektir."
            MistakeCategory.PASSED_PAWN_OVERSIGHT ->
                "Kendi geçer piyonunu zamanında itmemek veya rakibin geçer piyonunu taşla bloke etmekte geç kalmaktır."
            MistakeCategory.PASSIVE_ENDGAME_KING ->
                "Vezirler değişildikten sonra şahı kenarda saklayıp oyun sonunda kritik bir saldırı ve merkez taşı olarak kullanmamaktır."
            MistakeCategory.STALEMATE_PERPETUAL_BLUNDER ->
                "Açık kazanç konumda rakip şaha hamle bırakmayıp pat yapmak ya da rakibin sürekli şah kurtuluşunu açık bırakmaktır."
            MistakeCategory.OVERPRESSING_WINNING_POS ->
                "Zaten net kazanç konumdayken güvenli taş sadeleştirmesi yerine gereksiz riskli hücumlarla karşı şans vermektir."
            MistakeCategory.TUNNEL_VISION_OPPOSITE_WING ->
                "Tahtanın tek bir kanadına kilitlenip diğer kanattan gelen mat veya materyal tehdidini fark etmemektir."
            MistakeCategory.TIME_TROUBLE_REFLEX ->
                "Saat daraldığında temel boşta taş taramasını atlayıp panik/refleks hamleleriyle hızlı puan kaybetmektir."
            MistakeCategory.GAVE_UP_BISHOP_PAIR ->
                "Açık konumlarda uzun vadeli üstünlük sağlayan fil çiftini somut bir yapısal veya taktik kazanç olmadan ata değişmektir."
            MistakeCategory.KINGSIDE_PAWN_WEAKENING ->
                "Roklu şahın önündeki f/g/h piyon kalkanını gereksiz sürerek şah kanadında kalıcı çapraz ve kare zafiyeti açmaktır."
        }

        val whyInYourGames = buildString {
            append("Analiz edilen maçlarında bu kategoride toplam $totalCount hata")
            if (sharePct > 0) append(" (tüm hatalarının %$sharePct'i)")
            append(" kaydedildi")
            if (blunderCount > 0) append("; bunların $blunderCount tanesi büyük hata (??)")
            if (avgCpLoss > 0) append(" ve ortalama kaybın -${avgCpLoss} cp")
            append(". Genellikle hamle öncesi '${category.checkQuestion}' kontrolü atlandığında tekrar ediyor.")
            if (trendBadge != null && trendBadge.hasTrend && trendBadge.labelTr.isNotBlank()) {
                append("\n• Trend: ${trendBadge.labelTr}.")
            }
            if (psychologySummary != null && psychologySummary.insightSentenceTr.isNotBlank()) {
                append("\n• Saat & Psikoloji: ${psychologySummary.insightSentenceTr}")
            }
            if (dominoTilt != null && dominoTilt.gamesWithFirstMajorError >= 2) {
                append("\n• Domino / Tilt: İlk büyük hatadan sonraki 4 hamlede ikinci büyük hata oranın %${dominoTilt.dominoRatePct}.")
            }
            if (masteredRevengeCount > 0) {
                append("\n• Kapatılan Kör Nokta: Bu kategoride $masteredRevengeCount rövanş pozisyonunda 3 farklı günde ipuçsuz ustalaştın.")
            }
        }

        val howToImprove = "${category.shortAdvice} Pratik önerisi: ${category.quickDrill}"

        return MistakeEducationTopic(
            title = category.turkishLabel,
            badgeText = buildString {
                append("${category.group.labelTr} • $totalCount hata")
                if (masteredRevengeCount > 0) append(" • ✓ Kapatılan")
            },
            whatIsIt = whatIsIt,
            whyInYourGames = whyInYourGames,
            howToImprove = howToImprove
        )
    }

    fun forOpeningSubType(stat: OpeningSubTypeStat, trendBadge: TrendBadge? = null): MistakeEducationTopic {
        val what = when (stat.key) {
            "center_control" -> "Merkez kontrolü, ilk 10 hamlede d4-d5-e4-e5 karelerini piyon ve hafif taşlarla denetim altında tutma becerisidir."
            "piece_development" -> "Taş gelişim hızı, at ve fillerini tempo kaybetmeden aktif karelere çıkarıp kalelerini birbirine bağlama disiplinidir."
            "king_safety_castling" -> "Şah güvenliği ve rok zamanlaması, merkez açılmadan önce şahı güvenli kanada alıp piyon kalkanını sağlam tutmaktır."
            "opening_theory_fit" -> "Açılış teorisi uyumu, oynadığın açılışların temel fikirlerini koruyup kitaptan çıktıktan sonraki ilk 5 hamlede hata yapmamaktır."
            else -> "Erken taktik dikkat, ilk 12 hamledeki açılış tuzaklarına, çatal ve boşta taş tehditlerine karşı uyanık kalma refleksidir."
        }
        val why = buildString {
            if (stat.score == null) {
                append(INSUFFICIENT_DATA_TR)
            } else {
                append("${stat.gamesEvaluated} analizli maçta bu alanda ${stat.mistakeCount} hata (ort. -${stat.avgCpLoss} cp) kaydedildi ve dinamik skorun ${stat.score}/100 olarak hesaplandı.")
            }
            if (trendBadge != null && trendBadge.hasTrend && trendBadge.labelTr.isNotBlank()) {
                append("\n• Trend: ${trendBadge.labelTr}.")
            }
        }
        return MistakeEducationTopic(
            title = stat.labelTr,
            badgeText = stat.score?.let { "Açılış Karnesi • $it/100" } ?: "Açılış Karnesi",
            whatIsIt = what,
            whyInYourGames = why,
            howToImprove = stat.adviceTr
        )
    }

    fun forMiddlegameSubType(stat: MiddlegameSubTypeStat, trendBadge: TrendBadge? = null): MistakeEducationTopic {
        val what = when (stat.key) {
            "tactical_conversion" -> "Taktik fırsat değerlendirme, oyun ortasında oluşan çatal, açmaz, ara hamle ve savunucuyu yok etme motiflerini zamanında görmektir."
            "piece_coordination" -> "Taş aktivitesi ve koordinasyon, kaleleri açık hatlara yerleştirip pasif taşları merkeze ve uyumlu karelere taşımaktır."
            "pawn_management" -> "Piyon yapısı yönetimi, gereksiz zayıf kare ve izole piyon üretmeden oyun sonuna sağlıklı bir piyon iskeleti taşımaktır."
            "attack_defense_balance" -> "Saldırı ve savunma dengesi, kendi hücumunu kurarken rakibin karşı kanat ve arka sıra tehditlerini eşzamanlı kesmektir."
            else -> "Taş değişim kalitesi, hangi taşların tahtada kalmasının lehine olduğunu ölçüp doğru zamanda sadeleştirme yapmaktır."
        }
        val why = buildString {
            if (stat.score == null) {
                append(INSUFFICIENT_DATA_TR)
            } else {
                append("${stat.gamesEvaluated} analizli maçta bu oyun ortası boyutunda ${stat.mistakeCount} hata (ort. -${stat.avgCpLoss} cp) ölçüldü ve skorun ${stat.score}/100.")
            }
            if (trendBadge != null && trendBadge.hasTrend && trendBadge.labelTr.isNotBlank()) {
                append("\n• Trend: ${trendBadge.labelTr}.")
            }
        }
        return MistakeEducationTopic(
            title = stat.labelTr,
            badgeText = stat.score?.let { "Oyun Ortası • $it/100" } ?: "Oyun Ortası",
            whatIsIt = what,
            whyInYourGames = why,
            howToImprove = stat.adviceTr
        )
    }

    fun forEndgameSubType(stat: EndgameSubTypeStat, trendBadge: TrendBadge? = null): MistakeEducationTopic {
        val what = when {
            stat.subTypeLabel.contains("Kazanca Çevirme", ignoreCase = true) ->
                "Elde ettiğin +2.0 ve üzeri net konumsal veya materyal üstünlüğü hata yapmadan tam puana dönüştürme becerisidir."
            stat.subTypeLabel.contains("Piyon", ignoreCase = true) ->
                "Tahtada yalnızca şahlar ve piyonların kaldığı; opozisyon, tempo ve kritik kare hesabının her hamlede belirleyici olduğu oyun sonudur."
            stat.subTypeLabel.contains("Kale", ignoreCase = true) ->
                "Satrançta en sık karşılaşılan, aktif kale yerleşimi ve 7. yatay/geçer piyon desteğinin sonucu belirlediği oyun sonu türüdür."
            stat.subTypeLabel.contains("Fil", ignoreCase = true) || stat.subTypeLabel.contains("At", ignoreCase = true) || stat.subTypeLabel.contains("Hafif", ignoreCase = true) ->
                "Fil veya atların piyon yapısıyla etkileştiği, doğru piyon rengi ve aktif şah yürüyüşünün fark yarattığı oyun sonudur."
            stat.subTypeLabel.contains("Vezir", ignoreCase = true) ->
                "Vezirlerin tahtada kaldığı, sürekli şah ve merkezleşmiş vezir kontrolünün geçer piyon yarışını belirlediği hassas oyun sonudur."
            else ->
                "Ağır ve hafif taşların birlikte kaldığı karma oyun sonu evresinde sadeleştirme ve şah aktivitesi yönetimidir."
        }
        val why = buildString {
            if (stat.subTypeLabel.contains("Kazanca Çevirme", ignoreCase = true)) {
                append("İncelenen ${stat.gamesOrMistakes} üstün konum fırsatında kazanca çevirme skorun ${stat.score ?: 0}/100 (kaçırılan fırsat: ${stat.blunderCount}).")
            } else if (stat.score == null && stat.gamesOrMistakes == 0) {
                append(INSUFFICIENT_DATA_TR)
            } else {
                append("Oyun sonu kayıtlarında bu alt türde ${stat.gamesOrMistakes} hata (${stat.blunderCount} ??) ve ortalama -${stat.avgCpLoss} cp kayıp kaydedildi; skorun ${stat.score ?: "—"}/100.")
            }
            if (trendBadge != null && trendBadge.hasTrend && trendBadge.labelTr.isNotBlank()) {
                append("\n• Trend: ${trendBadge.labelTr}.")
            }
        }
        return MistakeEducationTopic(
            title = stat.subTypeLabel,
            badgeText = stat.score?.let { "Oyun Sonu • $it/100" } ?: "Oyun Sonu",
            whatIsIt = what,
            whyInYourGames = why,
            howToImprove = stat.adviceTr.ifBlank { "Oyun sonunda şahını merkeze yürüt ve geçer piyonlarını destekle." }
        )
    }

    fun forRadarAxis(axis: RadarAxis): MistakeEducationTopic {
        val improve = when {
            axis.score >= 75 -> "Bu eksen senin güçlü yönlerinden biri (${axis.score}/100). Mevcut disiplinini koruyup daha zayıf eksenlere odaklan."
            axis.score >= 55 -> "Orta seviyede (${axis.score}/100). Haftada 2 kez bu eksene bağlı hata kayıtlarını tekrar çözerek 75+ bandına çıkabilirsin."
            else -> "Öncelikli gelişim alanı (${axis.score}/100). Maç sonrası analizde özellikle bu boyutta kaybettiğin ilk 3 pozisyonu tekrar incele."
        }
        return MistakeEducationTopic(
            title = "${axis.labelTr} Ekseni",
            badgeText = "Stil Radarı • ${axis.score}/100",
            whatIsIt = axis.descriptionTr.ifBlank { "${axis.labelTr}, analiz edilen maçlarından türetilen 0–100 oyun stili göstergesidir." },
            whyInYourGames = "Son analiz edilen Lichess maçlarındaki doğruluk, hata yoğunluğu ve evre dağılımına göre bu eksendeki güncel puanın ${axis.score}/100.",
            howToImprove = improve
        )
    }

    fun forStatCard(cardKey: String, contextSummary: String): MistakeEducationTopic = when (cardKey) {
        "kpi_accuracy" -> MistakeEducationTopic(
            title = "Genel Doğruluk & Sağlamlık",
            badgeText = "Ana Metrik",
            whatIsIt = "Lichess resmi kazanma yüzdesi formülüyle hesaplanan, hamlelerinin en iyi motor hamlesine ne kadar yakın olduğunu gösteren 0–100 skorudur.",
            whyInYourGames = contextSummary,
            howToImprove = "Büyük hataları (??) tek tek azaltmak doğruluğu en hızlı yükselten yöntemdir; her hamlede rakibin son hamlesinin tehdidini kontrol et."
        )
        "kpi_games" -> MistakeEducationTopic(
            title = "Analiz Edilen Maç Sayısı",
            badgeText = "Veri Kapsamı",
            whatIsIt = "Hata Profili, Açılış Matrisi ve 3 evre karnesinin üzerine kurulduğu gerçek analiz edilmiş Lichess maçı sayısıdır.",
            whyInYourGames = contextSummary,
            howToImprove = "Ne kadar çok maç taranırsa istatistiklerin gürültüden arınır; Ana Sayfa'daki toplu taramayla son 500 maçına kadar veri besleyebilirsin."
        )
        "kpi_total_mistakes" -> MistakeEducationTopic(
            title = "Toplam Kayıtlı Hata",
            badgeText = "Hata Havuzu",
            whatIsIt = "Analiz motorunun tespit ettiği büyük hata (??), hata (?) ve zayıf hamle (?!) kayıtlarının tekil toplamıdır.",
            whyInYourGames = contextSummary,
            howToImprove = "Tekrar sekmesindeki (SRS) kuyruğu kullanarak en sık yaptığın 2 hata kategorisini günde 5 dakika pratik et."
        )
        "kpi_avg_cp" -> MistakeEducationTopic(
            title = "Ortalama Santipiyon (cp) Kaybı",
            badgeText = "Hata Şiddeti",
            whatIsIt = "Hata yaptığın hamlelerde en iyi hamleye kıyasla kaybettiğin ortalama puan değeridir (100 cp ≈ 1 piyon).",
            whyInYourGames = contextSummary,
            howToImprove = "Ortalama kayıp 150 cp üzerindeyse büyük taktik hataları (boşta taş/mat) önceliklendir; 100 cp altındaysa konumsal ve oyun sonu detaylarına geç."
        )
        "phase_matrix" -> MistakeEducationTopic(
            title = "Şiddet × Oyun Evresi Matrisi",
            badgeText = "Evre Dağılımı",
            whatIsIt = "Hatalarının Açılış, Oyun Ortası ve Oyun Sonu evrelerine göre şiddet (??, ?, ?!) dağılımını gösteren 3×3 ısı matrisidir.",
            whyInYourGames = contextSummary,
            howToImprove = "En koyu hücreye sahip evre en hızlı Elo kazanacağın alandır; ilgili faz karnesini (Karneler sekmesi) açarak alt türünü hedefle."
        )
        "piece_scorecard" -> MistakeEducationTopic(
            title = "Taş Bazlı Hata Karnesi",
            badgeText = "Taş Analizi",
            whatIsIt = "Hangi taşla (Şah, Vezir, Kale, Fil, At, Piyon) oynarken ortalama kaç santipiyon kaybettiğini gösteren dökümdür.",
            whyInYourGames = contextSummary,
            howToImprove = "En yüksek kayıplı taşı oynatmadan önce gideceği karenin güvenliğini ve geride bıraktığı savunma görevini 1 kez daha doğrula."
        )
        "advantage_funnel" -> MistakeEducationTopic(
            title = "Üstünlük Çevirme & Savunma Direnci",
            badgeText = "Skor Dönüşümü",
            whatIsIt = "+2.0 üstüne çıktığın maçları kazanma oranın (Kazanç Çevirme) ile -2.0 altına düştüğün maçlardan puan kurtarma oranını (Savunma Direnci) ölçer.",
            whyInYourGames = contextSummary,
            howToImprove = "+2.0 üstünde taş sadeleştirerek rakip karşı-oyununu kes; -2.0 altında ise basit teslimiyet yerine aktif tehdit ve karmaşa yarat."
        )
        "blindness" -> MistakeEducationTopic(
            title = "Körlük Analizi",
            badgeText = "Karar Dengesi",
            whatIsIt = "Hatalarının rakibin sunduğu taktik fırsatı kaçırmaktan mı (Fırsat Kaçırma), yoksa kendi taşını/konumunu bozmaktan mı (Kendi Hatam) kaynaklandığını ayırır.",
            whyInYourGames = contextSummary,
            howToImprove = "Fırsat kaçırma yüksekse taktik bulmacaları artır; kendi hatan baskınsa 'rakip bir sonraki hamlede ne tehdit ediyor?' alışkanlığını güçlendir."
        )
        "tilt" -> MistakeEducationTopic(
            title = "Tilt & Maç Serisi Dedektörü",
            badgeText = "Psikoloji",
            whatIsIt = "Normal maçların ile üst üste 2 veya daha fazla yenilgi aldıktan hemen sonra oynadığın maçların kazanma ve hata oranlarını kıyaslar.",
            whyInYourGames = contextSummary,
            howToImprove = "Arka arkaya 2 yenilgi sonrası performans düşüyorsa 15 dakika mola kuralı koy veya puan kaybetmeden birkaç taktik bulmaca çöz."
        )
        "rating_bands" -> MistakeEducationTopic(
            title = "Rakip Puan Bandı Matrisi",
            badgeText = "Elo Eşleşmesi",
            whatIsIt = "Senden 200+ puan düşük rakiplerden 200+ puan yüksek rakiplere kadar 5 farklı Elo bandındaki skorunu ve en sık yaptığın hatayı gösterir.",
            whyInYourGames = contextSummary,
            howToImprove = "Alt bantlarda puan veriyorsan aşırı özgüven ve hızlı hamleleri azalt; üst bantlarda ise açılış ve zaman disiplinini koru."
        )
        "out_of_book" -> MistakeEducationTopic(
            title = "Açılıştan İlk Kopuş (Out-of-Book)",
            badgeText = "Teori Geçişi",
            whatIsIt = "Standart açılış kitabından ortalama kaçıncı hamlede çıktığını ve teoriden çıktıktan sonraki ilk 5 hamledeki santipiyon kaybı sıçramasını ölçer.",
            whyInYourGames = contextSummary,
            howToImprove = "Kitaptan çıktıktan hemen sonraki 5 hamlede ACPL sıçrıyorsa ezber hamle yerine o açılışın tipik oyun ortası planlarını öğren."
        )
        "trade_impact" -> MistakeEducationTopic(
            title = "Vezir & Taş Değişimi Etkisi",
            badgeText = "Sadeleştirme",
            whatIsIt = "Vezirleri erken, orta ya da geç değiştirdiğin maçlardaki kazanma yüzdelerini ve taş alışverişlerindeki ortalama puan kaybını analiz eder.",
            whyInYourGames = contextSummary,
            howToImprove = "En yüksek kazanma yüzdesi elde ettiğin vezir değişim dönemini hedefle; taş değişmeden önce geriye kalan yapıyı kıyasla."
        )
        "opening_matrix" -> MistakeEducationTopic(
            title = "500 Maçlık Açılış Matrisi",
            badgeText = "Repertuvar",
            whatIsIt = "Analiz edilen tüm Lichess maçlarındaki açılışları Beyaz/Siyah ve istatistiksel güven skoruyla (Bayesian) sıralayan performans tablosudur.",
            whyInYourGames = contextSummary,
            howToImprove = "Sık oynayıp düşük skor aldığın 1–2 açılışı Keşfet sekmesinde inceleyerek daha sağlam ve kazançlı bir varyantla değiştir."
        )
        else -> MistakeEducationTopic(
            title = "Aralıklı Tekrar (SRS) Kuyruğu",
            badgeText = "Anki Metodu",
            whatIsIt = "Kendi maçlarında yaptığın hataları 1, 3, 7 ve 14 günlük aralıklarla sana tekrar çözdürerek kalıcı desen hafızası oluşturan sistemdir.",
            whyInYourGames = contextSummary,
            howToImprove = "Her gün yalnızca 5 bekleyen hata kartını çözmek, aynı kör noktaya bir daha düşme olasılığını hızla azaltır."
        )
    }
}
