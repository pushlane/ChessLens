package com.example.core.chess

import com.example.data.local.SavedMistakeRecordEntity
import kotlin.math.roundToInt

/**
 * Deterministic 3-phase scorecard calculators (Opening, Middlegame, Endgame 0-100 sub-types)
 * and Lichess puzzle theme mapping extracted from [PlayerInsightsEngine].
 */
internal object PlayerPhaseScorecardEngine {

    fun mapCategoryToLichessTheme(cat: MistakeCategory): Pair<String, String> = when (cat) {
        MistakeCategory.HANGING_PIECE -> "hangingPiece" to "Boşta Taş"
        MistakeCategory.TACTICAL_FORK_PIN -> "fork" to "Çatal & Açmaz"
        MistakeCategory.MISSED_FREE_PIECE -> "capturingDefender" to "Taktik Fırsat"
        MistakeCategory.BAD_TRADE -> "advantage" to "Taş Değişimi"
        MistakeCategory.MATE_OVERSIGHT -> "mateIn2" to "Mat Kalıpları"
        MistakeCategory.KING_SAFETY -> "kingsideAttack" to "Şah Güvenliği"
        MistakeCategory.OPENING_DEVELOPMENT -> "opening" to "Açılış"
        MistakeCategory.PAWN_STRUCTURE -> "advancedPawn" to "Piyon Yapısı"
        MistakeCategory.ENDGAME_TECHNIQUE -> "endgame" to "Oyun Sonu"
        MistakeCategory.PASSIVE_POSITIONAL -> "quietMove" to "Konumsal Oyun"
        // 20 Specialized Categories
        MistakeCategory.BACK_RANK_WEAKNESS -> "backRankMate" to "Arka Sıra Matı"
        MistakeCategory.DISCOVERED_ATTACK_BLINDNESS -> "discoveredAttack" to "Açarak Saldırı"
        MistakeCategory.OVERLOADED_DEFLECTION -> "deflection" to "Saptırma"
        MistakeCategory.ZWISCHENZUG_MISSED -> "intermezzo" to "Ara Hamle"
        MistakeCategory.TRAPPED_PIECE -> "trappedPiece" to "Sıkışmış Taş"
        MistakeCategory.REMOVING_THE_DEFENDER -> "capturingDefender" to "Savunucuyu Yok Etme"
        MistakeCategory.OPENING_REPEAT_PIECE -> "opening" to "Açılış Gelişimi"
        MistakeCategory.EARLY_QUEEN_OUTING -> "opening" to "Açılış Disiplini"
        MistakeCategory.BAD_QUEEN_TRADE -> "middlegame" to "Oyun Ortası"
        MistakeCategory.CENTER_ABANDONMENT -> "opening" to "Merkez Kontrolü"
        MistakeCategory.BAD_BISHOP_LOCKED -> "quietMove" to "Konumsal Oyun"
        MistakeCategory.OPEN_FILE_SEVENTH_RANK -> "rookEndgame" to "Kale Aktivitesi"
        MistakeCategory.PASSED_PAWN_OVERSIGHT -> "advancedPawn" to "Geçer Piyon"
        MistakeCategory.PASSIVE_ENDGAME_KING -> "pawnEndgame" to "Piyon Oyun Sonu"
        MistakeCategory.STALEMATE_PERPETUAL_BLUNDER -> "endgame" to "Oyun Sonu Bitiriş"
        MistakeCategory.OVERPRESSING_WINNING_POS -> "crushing" to "Kazanç Çevirme"
        MistakeCategory.TUNNEL_VISION_OPPOSITE_WING -> "defensiveMove" to "Savunma Hamlesi"
        MistakeCategory.TIME_TROUBLE_REFLEX -> "short" to "Hızlı Taktik"
        MistakeCategory.GAVE_UP_BISHOP_PAIR -> "advantage" to "Üstünlük Koruma"
        MistakeCategory.KINGSIDE_PAWN_WEAKENING -> "kingsideAttack" to "Şah Kanadı Savunması"
    }

    // Phase Scorecard #1: Opening Sub-Type 0-100 Scorecard (5 deterministic sub-types)
    fun computeOpeningSubTypes(
        analyzedGames: Int,
        savedMistakes: List<SavedMistakeRecordEntity>,
        outOfBook: OutOfBookInsight
    ): List<OpeningSubTypeStat> {
        val openingMistakes = savedMistakes.filter {
            it.phase.equals("Açılış", ignoreCase = true) ||
                MistakeCategory.fromKey(it.categoryKey).group == MistakeCategoryGroup.OPENING
        }
        val denomGames = analyzedGames.coerceAtLeast(0)

        fun buildOpeningRow(
            key: String,
            label: String,
            matching: List<SavedMistakeRecordEntity>,
            adviceLow: String,
            adviceStrong: String,
            extraPenalty: Int = 0
        ): OpeningSubTypeStat {
            if (denomGames == 0 && matching.isEmpty()) {
                return OpeningSubTypeStat(
                    key = key,
                    labelTr = label,
                    score = null,
                    gamesEvaluated = 0,
                    mistakeCount = 0,
                    avgCpLoss = 0,
                    adviceTr = "Yeterli analiz edilmiş veri yok — maçlarını taradıkça puanın dinamik hesaplanır."
                )
            }
            val safeGames = denomGames.coerceAtLeast(1)
            val blunders = matching.count { it.quality == "BLUNDER" }
            val avgCp = if (matching.isEmpty()) 0 else com.example.core.engine.AnalysisAccuracyHelper.safeFinite(
                matching.map { it.cpLoss.coerceAtLeast(0) }.average(), 0.0
            ).roundToInt()
            val ratePerGame = matching.size.toDouble() / safeGames.toDouble()
            val blunderRate = blunders.toDouble() / safeGames.toDouble()
            val penalty = (ratePerGame * 34.0 + blunderRate * 26.0 + (avgCp / 24.0) + extraPenalty).roundToInt()
            val score = (96 - penalty).coerceIn(18, 98)
            return OpeningSubTypeStat(
                key = key,
                labelTr = label,
                score = score,
                gamesEvaluated = denomGames,
                mistakeCount = matching.size,
                avgCpLoss = avgCp,
                adviceTr = if (score < 70) adviceLow else adviceStrong,
                isLowSample = matching.size < MistakeEducationCatalog.LOW_SAMPLE_MISTAKE_THRESHOLD && denomGames < 5
            )
        }

        val centerMistakes = openingMistakes.filter {
            val c = MistakeCategory.fromKey(it.categoryKey)
            c == MistakeCategory.CENTER_ABANDONMENT || c == MistakeCategory.PAWN_STRUCTURE
        }
        val devMistakes = openingMistakes.filter {
            val c = MistakeCategory.fromKey(it.categoryKey)
            c == MistakeCategory.OPENING_DEVELOPMENT ||
                c == MistakeCategory.OPENING_REPEAT_PIECE ||
                c == MistakeCategory.EARLY_QUEEN_OUTING
        }
        val kingMistakes = openingMistakes.filter {
            val c = MistakeCategory.fromKey(it.categoryKey)
            c == MistakeCategory.KING_SAFETY ||
                c == MistakeCategory.KINGSIDE_PAWN_WEAKENING ||
                c == MistakeCategory.BACK_RANK_WEAKNESS
        }
        val theoryPenalty = when {
            outOfBook.gamesMeasured == 0 -> 0
            (outOfBook.avgDepartureMove ?: 8) <= 4 -> 18
            (outOfBook.avgDepartureMove ?: 8) <= 6 -> 10
            (outOfBook.avgNext5Acpl ?: 50) >= 95 -> 12
            else -> 0
        }
        val theoryMistakes = openingMistakes.filter {
            val c = MistakeCategory.fromKey(it.categoryKey)
            c == MistakeCategory.OPENING_DEVELOPMENT || c == MistakeCategory.PASSIVE_POSITIONAL || c == MistakeCategory.BAD_TRADE
        }
        val earlyTacticMistakes = openingMistakes.filter {
            val c = MistakeCategory.fromKey(it.categoryKey)
            c.group == MistakeCategoryGroup.TACTICAL
        }

        return listOf(
            buildOpeningRow(
                key = "center_control",
                label = "Merkez Kontrolü",
                matching = centerMistakes,
                adviceLow = "İlk 8 hamlede d4-d5-e4-e5 merkez karelerini kanat piyonlarından önce kontrol et.",
                adviceStrong = "Açılışta merkez piyon ve kare kontrolün dengeli ilerliyor."
            ),
            buildOpeningRow(
                key = "piece_development",
                label = "Taş Gelişim Hızı",
                matching = devMistakes,
                adviceLow = "Aynı taşla iki kez oynamadan ve veziri erken çıkarmadan önce tüm at ve fillerini geliştir.",
                adviceStrong = "Hafif taşlarını açılışta hızlı ve temposuz kayıpla geliştiriyorsun."
            ),
            buildOpeningRow(
                key = "king_safety_castling",
                label = "Şah Güvenliği & Rok Zamanlaması",
                matching = kingMistakes,
                adviceLow = "Merkez açılmadan önce rok at ve rok önündeki f/g/h piyon kalkanını gereksiz bozma.",
                adviceStrong = "Açılışta şah güvenliği ve rok zamanlaman sağlam görünüyor."
            ),
            buildOpeningRow(
                key = "opening_theory_fit",
                label = "Açılış Teorisi Uyumu",
                matching = theoryMistakes,
                adviceLow = "Teoriden koptuğun ilk 5 hamlede ACPL yükseliyor; en çok oynadığın 2 açılışın temel planlarını gözden geçir.",
                adviceStrong = "Açılış teorisi geçişlerinde konumsal dengeni iyi koruyorsun.",
                extraPenalty = theoryPenalty
            ),
            buildOpeningRow(
                key = "early_tactics",
                label = "Erken Taktik Dikkat",
                matching = earlyTacticMistakes,
                adviceLow = "İlk 12 hamlede boşta taş, çatal ve tuzaklara karşı her hamlede kısa tehdit taraması yap.",
                adviceStrong = "Açılış aşamasındaki erken taktik tuzaklara karşı uyanıksın."
            )
        )
    }

    // Phase Scorecard #2: Middlegame Sub-Type 0-100 Scorecard (5 deterministic sub-types)
    fun computeMiddlegameSubTypes(
        analyzedGames: Int,
        savedMistakes: List<SavedMistakeRecordEntity>,
        exchangeQuality: ExchangeQualityInsight
    ): List<MiddlegameSubTypeStat> {
        val midMistakes = savedMistakes.filter {
            it.phase.equals("Oyun Ortası", ignoreCase = true)
        }
        val denomGames = analyzedGames.coerceAtLeast(0)

        fun buildMidRow(
            key: String,
            label: String,
            matching: List<SavedMistakeRecordEntity>,
            adviceLow: String,
            adviceStrong: String,
            extraPenalty: Int = 0
        ): MiddlegameSubTypeStat {
            if (denomGames == 0 && matching.isEmpty()) {
                return MiddlegameSubTypeStat(
                    key = key,
                    labelTr = label,
                    score = null,
                    gamesEvaluated = 0,
                    mistakeCount = 0,
                    avgCpLoss = 0,
                    adviceTr = "Yeterli analiz edilmiş veri yok — maçlarını taradıkça puanın dinamik hesaplanır."
                )
            }
            val safeGames = denomGames.coerceAtLeast(1)
            val blunders = matching.count { it.quality == "BLUNDER" }
            val avgCp = if (matching.isEmpty()) 0 else com.example.core.engine.AnalysisAccuracyHelper.safeFinite(
                matching.map { it.cpLoss.coerceAtLeast(0) }.average(), 0.0
            ).roundToInt()
            val ratePerGame = matching.size.toDouble() / safeGames.toDouble()
            val blunderRate = blunders.toDouble() / safeGames.toDouble()
            val penalty = (ratePerGame * 22.0 + blunderRate * 20.0 + (avgCp / 26.0) + extraPenalty).roundToInt()
            val score = (96 - penalty).coerceIn(18, 98)
            return MiddlegameSubTypeStat(
                key = key,
                labelTr = label,
                score = score,
                gamesEvaluated = denomGames,
                mistakeCount = matching.size,
                avgCpLoss = avgCp,
                adviceTr = if (score < 70) adviceLow else adviceStrong,
                isLowSample = matching.size < MistakeEducationCatalog.LOW_SAMPLE_MISTAKE_THRESHOLD && denomGames < 5
            )
        }

        val tacticalMistakes = midMistakes.filter {
            val c = MistakeCategory.fromKey(it.categoryKey)
            c == MistakeCategory.MISSED_FREE_PIECE ||
                c == MistakeCategory.TACTICAL_FORK_PIN ||
                c == MistakeCategory.DISCOVERED_ATTACK_BLINDNESS ||
                c == MistakeCategory.OVERLOADED_DEFLECTION ||
                c == MistakeCategory.ZWISCHENZUG_MISSED ||
                c == MistakeCategory.REMOVING_THE_DEFENDER ||
                c == MistakeCategory.MATE_OVERSIGHT
        }
        val coordMistakes = midMistakes.filter {
            val c = MistakeCategory.fromKey(it.categoryKey)
            c == MistakeCategory.PASSIVE_POSITIONAL ||
                c == MistakeCategory.OPEN_FILE_SEVENTH_RANK ||
                c == MistakeCategory.BAD_BISHOP_LOCKED ||
                c == MistakeCategory.TRAPPED_PIECE ||
                c == MistakeCategory.HANGING_PIECE
        }
        val pawnMistakes = midMistakes.filter {
            val c = MistakeCategory.fromKey(it.categoryKey)
            c == MistakeCategory.PAWN_STRUCTURE ||
                c == MistakeCategory.KINGSIDE_PAWN_WEAKENING ||
                c == MistakeCategory.PASSED_PAWN_OVERSIGHT
        }
        val balanceMistakes = midMistakes.filter {
            val c = MistakeCategory.fromKey(it.categoryKey)
            c == MistakeCategory.KING_SAFETY ||
                c == MistakeCategory.BACK_RANK_WEAKNESS ||
                c == MistakeCategory.TUNNEL_VISION_OPPOSITE_WING ||
                c == MistakeCategory.OVERPRESSING_WINNING_POS
        }
        val tradeMistakes = midMistakes.filter {
            val c = MistakeCategory.fromKey(it.categoryKey)
            c == MistakeCategory.BAD_TRADE ||
                c == MistakeCategory.BAD_QUEEN_TRADE ||
                c == MistakeCategory.GAVE_UP_BISHOP_PAIR
        }
        val tradeExtra = if (exchangeQuality.totalTradeMistakes > 0 && exchangeQuality.avgCpLoss >= 180) 8 else 0

        return listOf(
            buildMidRow(
                key = "tactical_conversion",
                label = "Taktik Fırsat Değerlendirme",
                matching = tacticalMistakes,
                adviceLow = "Her oyun ortası hamlesinden önce Şah-Alış-Tehdit (ŞAT) sırasıyla zorlayıcı taktikleri kontrol et.",
                adviceStrong = "Oyun ortasındaki taktik fırsatları ve tehditleri isabetli yakalıyorsun."
            ),
            buildMidRow(
                key = "piece_coordination",
                label = "Taş Aktivitesi & Koordinasyon",
                matching = coordMistakes,
                adviceLow = "Açık hatları kalelerinle tut, en pasif taşını iyileştir ve korumasız taş bırakma.",
                adviceStrong = "Taşların oyun ortasında uyumlu ve aktif karelere yerleşiyor."
            ),
            buildMidRow(
                key = "pawn_management",
                label = "Piyon Yapısı Yönetimi",
                matching = pawnMistakes,
                adviceLow = "Piyon sürüşleri geri alınamaz; sürmeden önce zayıf kare, izole piyon ve şah kanadı boşluklarını tart.",
                adviceStrong = "Piyon yapını gereksiz zayıflatmadan dengeli yönetiyorsun."
            ),
            buildMidRow(
                key = "attack_defense_balance",
                label = "Saldırı / Savunma Dengesi",
                matching = balanceMistakes,
                adviceLow = "Tek kanada saldırırken karşı kanattaki ve arka sıradaki rakip karşı-oyununu ihmal etme.",
                adviceStrong = "Hücum ile savunma arasındaki dengeyi soğukkanlı biçimde kuruyorsun."
            ),
            buildMidRow(
                key = "exchange_quality",
                label = "Taş Değişim Kalitesi",
                matching = tradeMistakes,
                adviceLow = "Değişimden önce aktif taşını veya fil çiftini gereksiz vermediğinden ve rakibi rahatlatmadığından emin ol.",
                adviceStrong = "Taş ve vezir değişim zamanlaman genel olarak konumsal üstünlüğünü koruyor.",
                extraPenalty = tradeExtra
            )
        )
    }

    // Phase Scorecard #3: Endgame Sub-Type 0-100 Scorecard (Rook, Pawn, Minor, Queen, Mixed + Conversion)
    fun computeEndgameSubTypes(
        savedMistakes: List<SavedMistakeRecordEntity>,
        advantageMetrics: AdvantageMetrics = AdvantageMetrics(),
        analyzedGameCount: Int = 0
    ): List<EndgameSubTypeStat> {
        val endgameMistakes = savedMistakes.filter {
            it.phase.equals("Oyun Sonu", ignoreCase = true) ||
                MistakeCategory.fromKey(it.categoryKey).group == MistakeCategoryGroup.ENDGAME
        }
        val out = mutableListOf<EndgameSubTypeStat>()
        if (endgameMistakes.isNotEmpty()) {
            val grouped = linkedMapOf<String, MutableList<SavedMistakeRecordEntity>>()
            for (rec in endgameMistakes) {
                val subType = classifyEndgameSubTypeFromFen(rec.fenBefore)
                grouped.getOrPut(subType) { mutableListOf() }.add(rec)
            }
            val safeGames = analyzedGameCount.coerceAtLeast(1)
            for ((label, list) in grouped.entries) {
                val avgCp = com.example.core.engine.AnalysisAccuracyHelper.safeFinite(
                    list.map { it.cpLoss.coerceAtLeast(0) }.average(), 0.0
                ).roundToInt()
                val blunders = list.count { it.quality == "BLUNDER" }
                val ratePenalty = ((list.size.toDouble() / safeGames.toDouble()) * 26.0).roundToInt()
                val blunderPenalty = if (list.isNotEmpty()) ((blunders.toDouble() / list.size.toDouble()) * 24.0).roundToInt() else 0
                val cpPenalty = (avgCp / 14.0).roundToInt()
                val dynamicScore = (96 - ratePenalty - blunderPenalty - cpPenalty).coerceIn(16, 96)
                out.add(
                    EndgameSubTypeStat(
                        subTypeLabel = label,
                        gamesOrMistakes = list.size,
                        avgCpLoss = avgCp,
                        blunderCount = blunders,
                        score = dynamicScore,
                        adviceTr = endgameAdviceForSubType(label, dynamicScore),
                        isLowSample = list.size < MistakeEducationCatalog.LOW_SAMPLE_MISTAKE_THRESHOLD
                    )
                )
            }
            out.sortByDescending { it.gamesOrMistakes }
        }

        if (advantageMetrics.winningOpportunities > 0 && advantageMetrics.capitalizationPct != null) {
            val capPct = advantageMetrics.capitalizationPct.coerceIn(0, 100)
            out.add(
                EndgameSubTypeStat(
                    subTypeLabel = "Üstünlüğü Kazanca Çevirme",
                    gamesOrMistakes = advantageMetrics.winningOpportunities,
                    avgCpLoss = ((100 - capPct) * 3).coerceAtLeast(0),
                    blunderCount = (advantageMetrics.winningOpportunities - advantageMetrics.winningConverted).coerceAtLeast(0),
                    score = capPct,
                    adviceTr = if (capPct < 65) {
                        "+2.0 üstü kazanç konumlarda riskli hücum yerine taş sadeleştirip geçer piyon yarat."
                    } else {
                        "Elde ettiğin net üstünlükleri disiplinli biçimde tam puana dönüştürüyorsun."
                    }
                )
            )
        }
        return out
    }

    private fun endgameAdviceForSubType(label: String, score: Int): String {
        if (score >= 76) return "$label tekniğin sağlam; şah aktivitesi ve piyon yapını koruyorsun."
        return when {
            label.contains("Piyon", ignoreCase = true) ->
                "Piyon oyun sonlarında opozisyon, kritik kareler ve kare kuralını hamleden önce hesapla."
            label.contains("Kale", ignoreCase = true) ->
                "Kale oyun sonlarında kaleni geçer piyonun arkasına koy; Lucena ve Philidor tekniklerini pekiştir."
            label.contains("Fil", ignoreCase = true) || label.contains("At", ignoreCase = true) || label.contains("Hafif", ignoreCase = true) ->
                "Hafif taş oyun sonlarında piyonlarını filinin ters rengine yerleştir ve şahını merkezden aktive et."
            label.contains("Vezir", ignoreCase = true) ->
                "Vezir oyun sonlarında sürekli şah tehditlerini önceden kes ve geçer piyonunu şah desteğiyle sür."
            else ->
                "Oyun sonunda şahını merkeze yürüt, pat ve sürekli şah tuzaklarına karşı son adımı dikkatle say."
        }
    }

    fun classifyEndgameSubTypeFromFen(fen: String): String {
        val placement = fen.substringBefore(' ')
        if (placement.isBlank()) return "Karma Oyun Sonu"
        var queens = 0
        var rooks = 0
        var bishops = 0
        var knights = 0
        for (ch in placement) {
            when (ch.lowercaseChar()) {
                'q' -> queens++
                'r' -> rooks++
                'b' -> bishops++
                'n' -> knights++
            }
        }
        val minors = bishops + knights
        return when {
            queens == 0 && rooks == 0 && minors == 0 -> "Piyon Oyun Sonu"
            queens == 0 && rooks > 0 && minors == 0 -> "Kale Oyun Sonu"
            queens == 0 && rooks == 0 && minors > 0 -> {
                when {
                    bishops > 0 && knights == 0 -> "Fil Oyun Sonu"
                    knights > 0 && bishops == 0 -> "At Oyun Sonu"
                    else -> "Hafif Taş (Fil / At) Oyun Sonu"
                }
            }
            queens > 0 && rooks == 0 && minors == 0 -> "Vezir Oyun Sonu"
            queens == 0 && rooks > 0 && minors > 0 -> "Kale + Hafif Taş Oyun Sonu"
            else -> "Ağır Taş / Karma Oyun Sonu"
        }
    }
}
