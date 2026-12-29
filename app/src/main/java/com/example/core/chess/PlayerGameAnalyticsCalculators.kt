package com.example.core.chess

import com.example.data.local.SavedMistakeRecordEntity
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Pure per-game and per-mistake specialized analytics calculators
 * (Queen Trade, Color Comparison, First Blunder, ACPL, Material Imbalance,
 * Pawn Promotion, Missed Wins, Exchange Quality, Nemesis, Square Heatmap,
 * and zero-regex evaluation array parsers) extracted from [PlayerInsightsEngine].
 */
internal object PlayerGameAnalyticsCalculators {

    private const val MAX_QUEEN_TRADE_CACHE = 1024
    private const val ACPL_CLAMP_CP = 1000
    private val PGN_EVAL_REGEX = Regex("""\[%eval\s+(#?[+-]?\d+(?:\.\d+)?)\]""")
    private val queenTradeCache = ConcurrentHashMap<String, Int>()

    // #4 (New): Vezir Değişimi Etkisi (Queen Trade Impact)
    fun computeQueenTradeInsight(games: List<GameSummaryItem>): QueenTradeInsight {
        if (games.isEmpty()) return QueenTradeInsight()
        if (queenTradeCache.size > MAX_QUEEN_TRADE_CACHE) queenTradeCache.clear()

        val labels = arrayOf("Erken (≤15)", "Orta (16–30)", "Geç (31+)", "Vezir Değişilmedi")
        val gamesCount = IntArray(4)
        val wins = IntArray(4)
        val draws = IntArray(4)
        val losses = IntArray(4)
        val accSums = IntArray(4)
        val accCounts = IntArray(4)
        var tradeMoveSum = 0
        var tradeMoveCount = 0
        var totalChecked = 0

        for (i in games.indices) {
            val g = games[i]
            val userColor = g.userColor ?: continue
            if (g.result != "1-0" && g.result != "0-1" && g.result != "1/2-1/2") continue
            if (g.pgn.isBlank()) continue

            val tradeMove = findQueenTradeMoveCached(g)
            // -2 means PGN failed to parse or didn't have standard queens; skip
            if (tradeMove == -2) continue
            totalChecked++

            val bucketIdx = when {
                tradeMove <= 0 -> 3 // never traded
                tradeMove <= 15 -> 0
                tradeMove <= 30 -> 1
                else -> 2
            }
            if (tradeMove > 0) {
                tradeMoveSum += tradeMove
                tradeMoveCount++
            }
            gamesCount[bucketIdx]++
            val isWhite = userColor == PieceColor.WHITE
            when {
                (isWhite && g.result == "1-0") || (!isWhite && g.result == "0-1") -> wins[bucketIdx]++
                g.result == "1/2-1/2" -> draws[bucketIdx]++
                else -> losses[bucketIdx]++
            }
            val acc = if (isWhite) g.whiteAccuracy else g.blackAccuracy
            if (acc != null) {
                accSums[bucketIdx] += acc
                accCounts[bucketIdx]++
            }
        }

        if (totalChecked == 0) return QueenTradeInsight()

        val buckets = ArrayList<QueenTradeBucket>(4)
        for (idx in 0 until 4) {
            val n = gamesCount[idx]
            if (n == 0) continue
            buckets.add(
                QueenTradeBucket(
                    labelTr = labels[idx],
                    gamesPlayed = n,
                    winPct = ((wins[idx] * 100f) / n).roundToInt(),
                    drawPct = ((draws[idx] * 100f) / n).roundToInt(),
                    lossPct = ((losses[idx] * 100f) / n).roundToInt(),
                    avgAccuracy = if (accCounts[idx] > 0) (accSums[idx].toFloat() / accCounts[idx]).roundToInt() else null
                )
            )
        }

        val comparable = buckets.filter { it.gamesPlayed >= 2 }
        val weakest = comparable.minByOrNull { it.winPct }
        val strongest = comparable.maxByOrNull { it.winPct }
        val advice = when {
            weakest != null && strongest != null && weakest.labelTr != strongest.labelTr && strongest.winPct - weakest.winPct >= 10 -> {
                when {
                    weakest.labelTr.startsWith("Erken") ->
                        "Vezirler erken değiştiğinde kazanma oranın düşüyor (%${weakest.winPct} vs %${strongest.winPct}). Oyun sonu şah merkezileştirme ve piyon yarışlarını çalış."
                    weakest.labelTr.startsWith("Vezir") || weakest.labelTr.startsWith("Geç") ->
                        "Vezirli oyunlarda daha çok zorlanıyorsun (%${weakest.winPct} vs %${strongest.winPct}). Vezir tahtadayken şah güvenliğini ve karşı şah çekişleri ilk sırada kontrol et."
                    else ->
                        "Orta oyundaki vezir değişimlerinde sonuçların düşüyor (%${weakest.winPct}). Değişim öncesi kimin taşlarının aktif kalacağını hesapla."
                }
            }
            buckets.isNotEmpty() ->
                "Vezir değişiminden önce sor: 'Vezirler çıkarsa şahım ve piyon yapım bu oyun sonuna hazır mı?'"
            else -> ""
        }

        return QueenTradeInsight(
            buckets = buckets,
            analyzedGamesCount = totalChecked,
            avgTradeMove = if (tradeMoveCount > 0) (tradeMoveSum.toFloat() / tradeMoveCount).roundToInt() else null,
            adviceTr = advice
        )
    }

    /** Returns >0 move number when both queens left the board, 0 if never traded, -2 if unavailable. */
    private fun findQueenTradeMoveCached(game: GameSummaryItem): Int {
        val cacheKey = "${game.id}|${game.pgn.length}|${game.pgn.hashCode()}"
        queenTradeCache[cacheKey]?.let { return it }

        val computed = runCatching {
            val parsed = PgnParser.parseGame(game.pgn)
            val main = parsed.nodes.filter { !it.isVariation }
            if (main.size < 4) return@runCatching -2
            val startQueens = countQueensInFen(main[0].fen)
            if (startQueens < 2) return@runCatching -2
            var foundMove = 0
            for (i in 1 until main.size) {
                if (countQueensInFen(main[i].fen) == 0) {
                    foundMove = (main[i].ply + 1) / 2
                    break
                }
            }
            foundMove
        }.getOrDefault(-2)

        queenTradeCache[cacheKey] = computed
        return computed
    }

    private fun countQueensInFen(fen: String): Int {
        var count = 0
        for (i in fen.indices) {
            val c = fen[i]
            if (c == ' ') break
            if (c == 'q' || c == 'Q') count++
        }
        return count
    }

    // #8 (New): Beyaz vs Siyah Renk Karşılaştırması
    fun computeColorComparison(
        games: List<GameSummaryItem>,
        mistakesByGame: Map<String, List<SavedMistakeRecordEntity>>,
        cpEvalsByGame: Map<String, IntArray>
    ): ColorComparisonInsight {
        fun buildStat(color: PieceColor): ColorStat? {
            val list = games.filter { it.userColor == color && (it.result == "1-0" || it.result == "0-1" || it.result == "1/2-1/2") }
            if (list.isEmpty()) return null
            var wins = 0; var draws = 0; var losses = 0
            var accSum = 0; var accN = 0
            var acplSum = 0.0; var acplN = 0
            var totalMistakes = 0
            val catCounts = IntArray(MistakeCategory.entries.size)
            val isWhite = color == PieceColor.WHITE

            for (g in list) {
                when {
                    (isWhite && g.result == "1-0") || (!isWhite && g.result == "0-1") -> wins++
                    g.result == "1/2-1/2" -> draws++
                    else -> losses++
                }
                val acc = if (isWhite) g.whiteAccuracy else g.blackAccuracy
                if (acc != null) { accSum += acc; accN++ }
                val evals = cpEvalsByGame[g.id]
                if (evals != null) {
                    val gameAcpl = computeGameAcpl(evals, isWhite)
                    if (gameAcpl != null) { acplSum += gameAcpl; acplN++ }
                }
                mistakesByGame[g.id]?.forEach { m ->
                    totalMistakes++
                    catCounts[MistakeCategory.fromKey(m.categoryKey).ordinal]++
                }
            }

            var bestOrd = -1; var bestCnt = 0
            for (ord in catCounts.indices) {
                if (catCounts[ord] > bestCnt) { bestCnt = catCounts[ord]; bestOrd = ord }
            }
            val topCat = if (bestOrd >= 0) MistakeCategory.entries[bestOrd].turkishLabel else null
            val n = list.size.coerceAtLeast(1)

            return ColorStat(
                color = color,
                gamesPlayed = list.size,
                wins = wins,
                draws = draws,
                losses = losses,
                winPct = ((wins * 100f) / n).roundToInt(),
                avgAccuracy = if (accN > 0) (accSum.toFloat() / accN).roundToInt() else null,
                avgAcpl = if (acplN > 0) (acplSum / acplN).roundToInt() else null,
                mistakesPerGame = totalMistakes.toFloat() / n,
                topMistakeCategory = topCat
            )
        }

        val whiteStat = buildStat(PieceColor.WHITE)
        val blackStat = buildStat(PieceColor.BLACK)
        if (whiteStat == null && blackStat == null) return ColorComparisonInsight()

        val advice = when {
            whiteStat != null && blackStat != null && blackStat.winPct + 8 <= whiteStat.winPct -> {
                val catHint = blackStat.topMistakeCategory?.let { " En sık görülen hata: $it." } ?: ""
                "Siyahla kazanma oranın Beyaza göre %${whiteStat.winPct - blackStat.winPct} düşük.$catHint Siyah açılışlarda önce eşitlik ve şah güvenliğini hedefle."
            }
            whiteStat != null && blackStat != null && whiteStat.winPct + 8 <= blackStat.winPct -> {
                val catHint = whiteStat.topMistakeCategory?.let { " En sık görülen hata: $it." } ?: ""
                "Beyazla kazanma oranın Siyaha göre %${blackStat.winPct - whiteStat.winPct} düşük.$catHint Beyazla acele saldırı yerine taş gelişimini tamamla."
            }
            whiteStat != null && blackStat != null ->
                "İki renkte de sonuçların dengeli. Siyah ve beyazdaki en sık hata kategorine ayrı ayrı kısa tekrar ayır."
            else ->
                "Her iki renkle de daha fazla maç eklendiğinde renk farkın burada netleşir."
        }

        return ColorComparisonInsight(white = whiteStat, black = blackStat, adviceTr = advice)
    }

    // #9 (New): İlk Büyük Hata Hamlesi (First Blunder Move)
    fun computeFirstBlunderInsight(
        games: List<GameSummaryItem>,
        savedMistakes: List<SavedMistakeRecordEntity>,
        mistakesByGame: Map<String, List<SavedMistakeRecordEntity>>
    ): FirstBlunderInsight {
        val analyzedIds = linkedSetOf<String>()
        for (g in games) if (g.hasServerEvals || g.analysisJson.isNotBlank()) analyzedIds.add(g.id)
        for (m in savedMistakes) analyzedIds.add(m.gameId)
        if (analyzedIds.isEmpty()) return FirstBlunderInsight()

        val firstMoves = ArrayList<Int>(analyzedIds.size)
        val bucketCounts = IntArray(4) // 1-10, 11-20, 21-30, 31+
        var cleanGames = 0

        for (id in analyzedIds) {
            val blunders = mistakesByGame[id]?.filter { it.quality == "BLUNDER" }.orEmpty()
            if (blunders.isEmpty()) {
                cleanGames++
                continue
            }
            val earliestPly = blunders.minOf { it.ply }
            val moveNum = ((earliestPly + 1) / 2).coerceAtLeast(1)
            firstMoves.add(moveNum)
            val bIdx = when {
                moveNum <= 10 -> 0
                moveNum <= 20 -> 1
                moveNum <= 30 -> 2
                else -> 3
            }
            bucketCounts[bIdx]++
        }

        val labels = arrayOf("1–10. hamle", "11–20. hamle", "21–30. hamle", "31+. hamle")
        val totalB = firstMoves.size
        val buckets = labels.indices.map { i ->
            FirstBlunderBucket(
                rangeLabel = labels[i],
                gameCount = bucketCounts[i],
                sharePct = if (totalB > 0) ((bucketCounts[i] * 100f) / totalB).roundToInt() else 0
            )
        }
        val avg = if (totalB > 0) firstMoves.average().roundToInt() else null
        val sorted = firstMoves.sorted()
        val median = if (sorted.isNotEmpty()) sorted[sorted.size / 2] else null

        val advice = when {
            avg == null ->
                "Analizli maçlarında büyük hata (??) kaydı yok — mevcut soğukkanlılığını koru!"
            avg <= 12 ->
                "İlk büyük hatan genelde açılışta (${avg}. hamle civarı) geliyor. İlk 12 hamlede hızlı oynama; gelişim ve rok bitmeden saldırıya kalkma."
            avg <= 24 ->
                "Kırılma anın oyun ortasında (${avg}. hamle civarı). Bu bölümde her hamleden önce 'rakip ne istiyor?' sorusunu sesli sor."
            else ->
                "Oyunu uzun süre temiz tutuyorsun (ilk ?? ort. ${avg}. hamle). Geç hataları azaltmak için oyun sonunda ve zaman sıkışmasında basit tehditleri atlama."
        }

        return FirstBlunderInsight(
            avgFirstBlunderMove = avg,
            medianFirstBlunderMove = median,
            gamesWithBlunder = totalB,
            cleanGames = cleanGames,
            buckets = buckets,
            adviceTr = advice
        )
    }

    // #10 (New): ACPL (Ortalama Santipiyon Kaybı)
    fun computeAcplInsight(
        games: List<GameSummaryItem>,
        cpEvalsByGame: Map<String, IntArray>
    ): AcplInsight {
        data class Entry(val dateMillis: Long, val acpl: Double, val isWhite: Boolean)
        val entries = ArrayList<Entry>(games.size)

        for (g in games) {
            val userColor = g.userColor ?: continue
            val evals = cpEvalsByGame[g.id] ?: continue
            val isWhite = userColor == PieceColor.WHITE
            val gameAcpl = computeGameAcpl(evals, isWhite) ?: continue
            entries.add(Entry(g.dateMillis, gameAcpl, isWhite))
        }
        if (entries.isEmpty()) return AcplInsight()

        val overall = entries.map { it.acpl }.average().roundToInt()
        val whiteList = entries.filter { it.isWhite }
        val blackList = entries.filter { !it.isWhite }
        val whiteAcpl = if (whiteList.isNotEmpty()) whiteList.map { it.acpl }.average().roundToInt() else null
        val blackAcpl = if (blackList.isNotEmpty()) blackList.map { it.acpl }.average().roundToInt() else null

        var olderAcpl: Int? = null
        var recentAcpl: Int? = null
        if (entries.size >= 4) {
            val ordered = entries.sortedBy { it.dateMillis }
            val mid = ordered.size / 2
            olderAcpl = ordered.subList(0, mid).map { it.acpl }.average().roundToInt()
            recentAcpl = ordered.subList(mid, ordered.size).map { it.acpl }.average().roundToInt()
        }

        val tier = when {
            overall <= 25 -> "Usta Düzeyi"
            overall <= 45 -> "Çok Sağlam"
            overall <= 75 -> "Dengeli"
            overall <= 110 -> "Gelişime Açık"
            else -> "Kritik Kayıp"
        }

        val advice = when {
            olderAcpl != null && recentAcpl != null && olderAcpl - recentAcpl >= 8 ->
                "Son maçlarda ACPL değerin $olderAcpl → $recentAcpl düşmüş; doğruluk alışkanlığın iyi yönde gidiyor."
            overall >= 110 ->
                "Hamle başı ortalama kaybın yüksek ($overall cp). Önce taş uyuma ve tek hamlelik matları sıfırlamak ACPL'ini hızla yarıya indirir."
            overall >= 75 ->
                "Büyük hataları (??) azaltmaya odaklan: tek bir ağır hata tüm oyunun ACPL ortalamasını 20–30 puan yukarı çeker."
            overall >= 45 ->
                "Sağlam bir seviye ($overall cp). Bundan sonrası için küçük konumsal kayıpları (?!) ve kritik anlardaki hesap derinliğini geliştir."
            else ->
                "Çok temiz oynuyorsun (ort. $overall cp). Zorlayıcı rakiplere ve oyun sonu teknik bulmacalarına devam et."
        }

        return AcplInsight(
            overallAcpl = overall,
            whiteAcpl = whiteAcpl,
            blackAcpl = blackAcpl,
            olderAcpl = olderAcpl,
            recentAcpl = recentAcpl,
            gamesMeasured = entries.size,
            tierLabelTr = tier,
            adviceTr = advice
        )
    }

    /** Lichess-safe per-game ACPL clamped to [-1000, +1000] so mate transitions don't distort averages. */
    fun computeGameAcpl(evals: IntArray, isWhite: Boolean): Double? {
        if (evals.size < 2) return null
        var sum = 0.0
        var count = 0
        for (idx in 1 until evals.size) {
            val moverIsWhite = (idx % 2 == 0)
            if (moverIsWhite != isWhite) continue
            val prevWhite = evals[idx - 1].coerceIn(-ACPL_CLAMP_CP, ACPL_CLAMP_CP)
            val nextWhite = evals[idx].coerceIn(-ACPL_CLAMP_CP, ACPL_CLAMP_CP)
            val prevUser = if (isWhite) prevWhite else -prevWhite
            val nextUser = if (isWhite) nextWhite else -nextWhite
            val loss = (prevUser - nextUser).coerceAtLeast(0)
            sum += loss
            count++
        }
        return if (count > 0) sum / count else null
    }

    // #11 (New): Materyal Dengesizliği Karnesi
    fun computeMaterialImbalance(savedMistakes: List<SavedMistakeRecordEntity>): MaterialImbalanceInsight {
        if (savedMistakes.isEmpty()) return MaterialImbalanceInsight()
        val labels = arrayOf("Geride (≤-1)", "Eşit (0)", "Önde (≥+1)")
        val totals = IntArray(3)
        val blunders = IntArray(3)
        val cpSums = LongArray(3)
        var evaluated = 0

        for (i in savedMistakes.indices) {
            val rec = savedMistakes[i]
            if (rec.fenBefore.isBlank()) continue
            val diff = runCatching {
                val board = ChessRulesEngine.parseFen(rec.fenBefore)
                val mover = if (rec.moverColor.trim().uppercase(Locale.ROOT) == "BLACK") PieceColor.BLACK else PieceColor.WHITE
                ChessRulesEngine.materialTotal(board, mover) - ChessRulesEngine.materialTotal(board, mover.opposite())
            }.getOrNull() ?: continue

            val idx = when {
                diff <= -1 -> 0
                diff == 0 -> 1
                else -> 2
            }
            totals[idx]++
            if (rec.quality == "BLUNDER") blunders[idx]++
            cpSums[idx] += rec.cpLoss.coerceAtLeast(0)
            evaluated++
        }
        if (evaluated == 0) return MaterialImbalanceInsight()

        val rows = labels.indices.mapNotNull { idx ->
            val t = totals[idx]
            if (t == 0) return@mapNotNull null
            MaterialImbalanceRow(
                labelTr = labels[idx],
                mistakeCount = t,
                blunderCount = blunders[idx],
                avgCpLoss = (cpSums[idx].toDouble() / t).roundToInt(),
                sharePct = ((t * 100f) / evaluated).roundToInt()
            )
        }

        val worstRow = rows.maxByOrNull { it.blunderCount * 1000 + it.mistakeCount }
        val advice = when (worstRow?.labelTr) {
            "Önde (≥+1)" ->
                "Öndeyken rahatlayıp hata yapıyorsun. Üstünken riski azalt, şahını güvende tut ve basit taş değişimleriyle oyunu sadeleştir."
            "Geride (≤-1)" ->
                "Gerideyken aceleyle hamle yapma. Önce şah güvenliğini koru ve rakibin taktik hata yapacağı aktif savunma hamlelerini ara."
            else ->
                "Hataların en çok eşit materyalde geliyor. Sabırlı kal; zayıf kare açmadan önce rakibin son hamlesinin hedefini oku."
        }

        return MaterialImbalanceInsight(
            rows = rows,
            totalEvaluated = evaluated,
            adviceTr = advice
        )
    }

    // #12 (New): Piyon Yapısı & Terfi Hataları
    fun computePawnPromotionInsight(savedMistakes: List<SavedMistakeRecordEntity>): PawnPromotionInsight {
        if (savedMistakes.isEmpty()) return PawnPromotionInsight()
        var pawnCount = 0
        var pawnBlunders = 0
        var promoCount = 0
        var cpSum = 0L
        val samples = linkedSetOf<String>()

        for (rec in savedMistakes) {
            val san = rec.moveSan.trim()
            val isPawnMove = san.isNotEmpty() && !san.startsWith("O-O") && san[0] in 'a'..'h'
            val isPromo = san.contains('=') || rec.bestMoveSan.contains('=')
            val isPawnCat = rec.categoryKey == MistakeCategory.PAWN_STRUCTURE.key ||
                rec.categoryKey == MistakeCategory.PASSED_PAWN_OVERSIGHT.key ||
                rec.categoryKey == MistakeCategory.KINGSIDE_PAWN_WEAKENING.key
            if (!isPawnMove && !isPromo && !isPawnCat) continue

            pawnCount++
            if (rec.quality == "BLUNDER") pawnBlunders++
            if (isPromo) promoCount++
            cpSum += rec.cpLoss.coerceAtLeast(0)
            if (samples.size < 4 && san.isNotBlank()) samples.add(san)
        }
        if (pawnCount == 0) return PawnPromotionInsight()

        val advice = if (promoCount > 0) {
            "Terfi anlarında $promoCount hata var. Vezir çıkmadan önce pat riskini, rakibin ara şah çekişini ve alt terfi (at/kale) ihtiyacını kontrol et."
        } else {
            "Piyon hamlesi geri alınamaz. Sürmeden önce 'bu piyonun bıraktığı boş kareye rakip taşı oturabilir mi?' diye bir kez sor."
        }

        return PawnPromotionInsight(
            pawnMistakes = pawnCount,
            pawnBlunders = pawnBlunders,
            promotionMistakes = promoCount,
            avgCpLoss = (cpSum.toDouble() / pawnCount).roundToInt(),
            sampleMoves = samples.toList(),
            adviceTr = advice
        )
    }

    // #13 (New): Fırsat Kaçırma (Missed Wins) Sayacı
    fun computeMissedWins(
        games: List<GameSummaryItem>,
        cpEvalsByGame: Map<String, IntArray>
    ): MissedWinInsight {
        var missedWins = 0
        var winningChances = 0
        var gamesAffected = 0
        var checkedGames = 0

        for (g in games) {
            val userColor = g.userColor ?: continue
            val evals = cpEvalsByGame[g.id] ?: continue
            if (evals.size < 6) continue
            checkedGames++
            val isWhite = userColor == PieceColor.WHITE
            var affectedThisGame = false

            for (idx in 2 until evals.size) {
                val moverIsWhite = (idx % 2 == 0)
                if (moverIsWhite != isWhite) continue

                val beforeOppWhite = evals[idx - 2].coerceIn(-ACPL_CLAMP_CP, ACPL_CLAMP_CP)
                val afterOppWhite = evals[idx - 1].coerceIn(-ACPL_CLAMP_CP, ACPL_CLAMP_CP)
                val afterUserWhite = evals[idx].coerceIn(-ACPL_CLAMP_CP, ACPL_CLAMP_CP)

                val beforeOppUser = if (isWhite) beforeOppWhite else -beforeOppWhite
                val afterOppUser = if (isWhite) afterOppWhite else -afterOppWhite
                val afterUser = if (isWhite) afterUserWhite else -afterUserWhite

                val oppGaveWin = afterOppUser >= 250 && (afterOppUser - beforeOppUser >= 180)
                if (oppGaveWin) {
                    winningChances++
                    val dropped = afterOppUser - afterUser
                    if (dropped >= 200 && afterUser <= 120) {
                        missedWins++
                        affectedThisGame = true
                    }
                }
            }
            if (affectedThisGame) gamesAffected++
        }

        if (checkedGames == 0) return MissedWinInsight()
        val rate = if (winningChances > 0) ((missedWins * 100f) / winningChances).roundToInt() else null
        val advice = when {
            missedWins == 0 ->
                "Rakibin büyük hata yaptığında fırsatları kaçırmıyorsun. Aynı soğukkanlılığa devam et!"
            else ->
                "Rakibin hata yaptığında refleksle oynama. 5 saniye dur; şah çekiş, korumasız taş ve zorlayıcı taktik hamlelerini ilk sırada tara."
        }

        return MissedWinInsight(
            missedWinCount = missedWins,
            winningChancesCount = winningChances,
            gamesAffected = gamesAffected,
            checkedGames = checkedGames,
            missedRatePct = rate,
            adviceTr = advice
        )
    }

    // #15 (New): Taş Değişimi Kalite Skoru
    fun computeExchangeQuality(savedMistakes: List<SavedMistakeRecordEntity>): ExchangeQualityInsight {
        if (savedMistakes.isEmpty()) return ExchangeQualityInsight()
        data class Bucket(val name: String, val symbol: String, var count: Int = 0, var blunders: Int = 0, var cpSum: Long = 0)
        val buckets = linkedMapOf<String, Bucket>()
        var total = 0
        var totalCp = 0L

        for (rec in savedMistakes) {
            val san = rec.moveSan.trim()
            val isExchange = san.contains('x') ||
                rec.categoryKey == MistakeCategory.BAD_TRADE.key ||
                rec.categoryKey == MistakeCategory.BAD_QUEEN_TRADE.key ||
                rec.categoryKey == MistakeCategory.GAVE_UP_BISHOP_PAIR.key
            if (!isExchange) continue
            val (name, symbol) = when {
                san.startsWith("Q") -> "Vezir" to "♕"
                san.startsWith("R") -> "Kale" to "♖"
                san.startsWith("B") -> "Fil" to "♗"
                san.startsWith("N") -> "At" to "♘"
                san.startsWith("K") || san.startsWith("O-O") -> "Şah" to "♔"
                else -> "Piyon" to "♙"
            }
            val b = buckets.getOrPut(name) { Bucket(name, symbol) }
            b.count++
            if (rec.quality == "BLUNDER") b.blunders++
            val loss = rec.cpLoss.coerceAtLeast(0)
            b.cpSum += loss
            total++
            totalCp += loss
        }
        if (total == 0) return ExchangeQualityInsight()

        val rows = buckets.values.map { b ->
            val avg = (b.cpSum.toDouble() / b.count).roundToInt()
            val label = when {
                avg >= 220 || b.blunders >= 2 -> "Kritik"
                avg >= 120 -> "Dikkat"
                else -> "Sınırlı"
            }
            ExchangeQualityRow(
                pieceNameTr = b.name,
                pieceSymbol = b.symbol,
                tradeMistakes = b.count,
                blunderCount = b.blunders,
                avgCpLoss = avg,
                qualityLabelTr = label
            )
        }.sortedByDescending { it.avgCpLoss * it.tradeMistakes }

        val worst = rows.firstOrNull()
        val advice = if (worst != null) {
            "En çok ${worst.pieceNameTr} değişimlerinde puan gidiyor (ort. -${worst.avgCpLoss} cp). Alış yapmadan önce 'alırsa neyle alırım, hangi taş aktif kalır?' diye sor."
        } else ""

        return ExchangeQualityInsight(
            rows = rows,
            totalTradeMistakes = total,
            avgCpLoss = (totalCp.toDouble() / total).roundToInt(),
            adviceTr = advice
        )
    }

    // #18 (New): Otomatik Tekrar Rakipleri / Açılışlar (Nemesis)
    fun computeNemesisInsight(
        games: List<GameSummaryItem>,
        mistakesByGame: Map<String, List<SavedMistakeRecordEntity>>
    ): NemesisInsight {
        if (games.isEmpty()) return NemesisInsight()

        val byOpponent = linkedMapOf<String, MutableList<GameSummaryItem>>()
        val byOpening = linkedMapOf<String, MutableList<GameSummaryItem>>()

        for (g in games) {
            val userColor = g.userColor ?: continue
            if (g.result != "1-0" && g.result != "0-1" && g.result != "1/2-1/2") continue
            val oppName = if (userColor == PieceColor.WHITE) g.blackName else g.whiteName
            val normOpp = oppName.trim().lowercase(Locale.ROOT)
            if (normOpp.isNotBlank() && normOpp != "anon" && normOpp != "anonymous") {
                byOpponent.getOrPut(normOpp) { ArrayList(3) }.add(g)
            }
            val baseOpening = g.openingName?.substringBefore(":")?.trim()?.takeIf { it.isNotBlank() }
            if (baseOpening != null) {
                byOpening.getOrPut(baseOpening.lowercase(Locale.ROOT)) { ArrayList(3) }.add(g)
            }
        }

        fun topMistakeFor(list: List<GameSummaryItem>): String? {
            val catCounts = IntArray(MistakeCategory.entries.size)
            for (g in list) {
                mistakesByGame[g.id]?.forEach { m ->
                    catCounts[MistakeCategory.fromKey(m.categoryKey).ordinal]++
                }
            }
            var bestOrd = -1; var bestCnt = 0
            for (ord in catCounts.indices) {
                if (catCounts[ord] > bestCnt) { bestCnt = catCounts[ord]; bestOrd = ord }
            }
            return if (bestOrd >= 0) MistakeCategory.entries[bestOrd].turkishLabel else null
        }

        val opponents = byOpponent.entries.mapNotNull { (_, list) ->
            if (list.size < 2) return@mapNotNull null
            var w = 0; var d = 0; var l = 0
            for (g in list) {
                val isWhite = g.userColor == PieceColor.WHITE
                when {
                    (isWhite && g.result == "1-0") || (!isWhite && g.result == "0-1") -> w++
                    g.result == "1/2-1/2" -> d++
                    else -> l++
                }
            }
            if (l == 0) return@mapNotNull null
            val display = if (list[0].userColor == PieceColor.WHITE) list[0].blackName else list[0].whiteName
            val scorePct = (((w + d * 0.5f) * 100f) / list.size).roundToInt()
            NemesisOpponentRow(
                name = display,
                gamesPlayed = list.size,
                wins = w,
                draws = d,
                losses = l,
                scorePct = scorePct,
                topMistakeCategory = topMistakeFor(list)
            )
        }.sortedWith(compareByDescending<NemesisOpponentRow> { it.losses }.thenBy { it.scorePct }.thenByDescending { it.gamesPlayed })
            .take(5)

        val openings = byOpening.entries.mapNotNull { (_, list) ->
            if (list.size < 2) return@mapNotNull null
            var w = 0; var d = 0; var l = 0
            for (g in list) {
                val isWhite = g.userColor == PieceColor.WHITE
                when {
                    (isWhite && g.result == "1-0") || (!isWhite && g.result == "0-1") -> w++
                    g.result == "1/2-1/2" -> d++
                    else -> l++
                }
            }
            if (l == 0) return@mapNotNull null
            val display = list.firstNotNullOfOrNull { it.openingName?.substringBefore(":")?.trim()?.takeIf { s -> s.isNotBlank() } } ?: return@mapNotNull null
            val eco = list.firstNotNullOfOrNull { it.eco?.trim()?.takeIf { e -> e.isNotBlank() } }.orEmpty()
            val scorePct = (((w + d * 0.5f) * 100f) / list.size).roundToInt()
            NemesisOpeningRow(
                eco = eco,
                openingName = display,
                gamesPlayed = list.size,
                wins = w,
                draws = d,
                losses = l,
                scorePct = scorePct,
                topMistakeCategory = topMistakeFor(list)
            )
        }.sortedWith(compareByDescending<NemesisOpeningRow> { it.losses }.thenBy { it.scorePct }.thenByDescending { it.gamesPlayed })
            .take(5)

        val advice = when {
            openings.isNotEmpty() -> {
                val top = openings.first()
                "En çok puan bıraktığın açılış: ${top.openingName} (${top.losses} yenilgi, %${top.scorePct} skor). Bu açılışın ilk 6 hamlesini ve ana fikrini tekrar et."
            }
            opponents.isNotEmpty() -> {
                val top = opponents.first()
                "${top.name} karşısında ${top.losses} kez kaybettin. Ortak hata tipine (${top.topMistakeCategory ?: "taktik dikkat"}) odaklan."
            }
            else -> ""
        }

        return NemesisInsight(
            toughestOpponents = opponents,
            toughestOpenings = openings,
            adviceTr = advice
        )
    }

    // #19 (New): 8x8 Hata Isı Haritası (Tahta Koordinatı)
    fun computeSquareHeatmap(savedMistakes: List<SavedMistakeRecordEntity>): SquareHeatmapInsight {
        if (savedMistakes.isEmpty()) return SquareHeatmapInsight()
        val counts = IntArray(64)
        val blunders = IntArray(64)
        var mapped = 0
        var queenside = 0
        var center = 0
        var kingside = 0

        for (rec in savedMistakes) {
            val sqIdx = extractDestSquareIndex(rec.moveSan, rec.moverColor) ?: continue
            counts[sqIdx]++
            if (rec.quality == "BLUNDER") blunders[sqIdx]++
            mapped++
            val file = sqIdx % 8
            when {
                file <= 2 -> queenside++
                file <= 4 -> center++
                else -> kingside++
            }
        }
        if (mapped == 0) return SquareHeatmapInsight()

        var maxC = 0
        val cells = ArrayList<SquareHeatCell>(16)
        for (idx in 0 until 64) {
            val c = counts[idx]
            if (c > 0) {
                if (c > maxC) maxC = c
                val f = ('a' + (idx % 8))
                val r = (idx / 8) + 1
                cells.add(SquareHeatCell(squareLabel = "$f$r", count = c, blunderCount = blunders[idx]))
            }
        }
        cells.sortWith(compareByDescending<SquareHeatCell> { it.count }.thenByDescending { it.blunderCount })
        val topSquares = cells.take(5)

        val hottestWing = when {
            kingside >= center && kingside >= queenside -> "Şah kanadında (f–h)"
            queenside >= center && queenside >= kingside -> "Vezir kanadında (a–c)"
            else -> "Merkezde (d–e)"
        }
        val topListStr = topSquares.take(3).joinToString(", ") { it.squareLabel }
        val advice = when {
            hottestWing.startsWith("Şah") ->
                "Hataların $hottestWing yoğunlaşıyor (en sıcak: $topListStr). Şah güvenliği ve çapraz saldırıları her hamle kontrol et."
            hottestWing.startsWith("Vezir") ->
                "Hataların $hottestWing yoğunlaşıyor (en sıcak: $topListStr). Ana planı yürütürken tahtanın diğer kanadını da tara (tünel görüşü tuzağı)."
            else ->
                "Hataların $hottestWing yoğunlaşıyor (en sıcak: $topListStr). Merkezdeki taş değişimlerini ve piyon sürüşlerini oynatmadan önce iki kez say."
        }

        return SquareHeatmapInsight(
            squareCounts = counts,
            blunderCounts = blunders,
            totalMapped = mapped,
            maxCount = maxC,
            queensideCount = queenside,
            centerCount = center,
            kingsideCount = kingside,
            hottestSquares = topSquares,
            adviceTr = advice
        )
    }

    /** Extracts destination square index (rank * 8 + file) from SAN safely with zero regex. */
    private fun extractDestSquareIndex(moveSan: String, moverColor: String): Int? {
        val s = moveSan.trim()
        if (s.isEmpty()) return null
        val isBlack = moverColor.trim().uppercase(Locale.ROOT) == "BLACK"
        if (s.startsWith("O-O-O") || s.startsWith("0-0-0")) {
            val rank = if (isBlack) 7 else 0
            return rank * 8 + 2 // c1 / c8
        }
        if (s.startsWith("O-O") || s.startsWith("0-0")) {
            val rank = if (isBlack) 7 else 0
            return rank * 8 + 6 // g1 / g8
        }
        var end = s.length
        while (end > 0 && (s[end - 1] == '+' || s[end - 1] == '#' || s[end - 1] == '!' || s[end - 1] == '?')) {
            end--
        }
        if (end >= 2 && s[end - 2] == '=') {
            end -= 2
        }
        if (end < 2) return null
        val fileCh = s[end - 2]
        val rankCh = s[end - 1]
        if (fileCh !in 'a'..'h' || rankCh !in '1'..'8') return null
        val file = fileCh - 'a'
        val rank = rankCh - '1'
        return rank * 8 + file
    }

    /**
     * Zero-regex, zero-substring integer scanner for `"eval"` and `"mate"` values inside
     * Lichess/ChessLens `analysisJson` arrays (~10x faster than Regex + substring per ply).
     */
    fun parseCpArrayFromAnalysisJson(json: String): IntArray {
        val n = json.length
        if (n == 0) return IntArray(0)
        var firstNonWs = 0
        while (firstNonWs < n && json[firstNonWs].isWhitespace()) firstNonWs++
        if (firstNonWs >= n) return IntArray(0)
        val firstCh = json[firstNonWs]
        if (firstCh != '[' && firstCh != '{') {
            throw IllegalArgumentException("Malformed analysisJson start char: $firstCh")
        }
        var out = IntArray(64)
        var outSize = 0
        var i = firstNonWs
        var sawUnclosedObject = false
        while (i < n) {
            val open = json.indexOf('{', i)
            if (open < 0) break
            var depth = 0
            var close = -1
            var j = open
            while (j < n) {
                val c = json[j]
                if (c == '{') depth++
                else if (c == '}') {
                    depth--
                    if (depth == 0) {
                        close = j
                        break
                    }
                }
                j++
            }
            if (close < 0) {
                sawUnclosedObject = true
                break
            }

            val mateVal = findJsonIntField(json, open, close, "\"mate\"")
            val cpVal = if (mateVal != Int.MIN_VALUE) {
                if (mateVal >= 0) 1000 else -1000
            } else {
                findJsonIntField(json, open, close, "\"eval\"")
            }
            if (cpVal != Int.MIN_VALUE) {
                if (outSize == out.size) out = out.copyOf(out.size * 2)
                out[outSize++] = cpVal
            }
            i = close + 1
        }
        if (sawUnclosedObject && outSize == 0) {
            throw IllegalArgumentException("Truncated analysisJson object")
        }
        return if (outSize == out.size) out else out.copyOf(outSize)
    }

    private fun findJsonIntField(json: String, start: Int, end: Int, key: String): Int {
        val idx = json.indexOf(key, start)
        if (idx < 0 || idx >= end) return Int.MIN_VALUE
        var p = idx + key.length
        while (p < end && (json[p] == ' ' || json[p] == ':' || json[p] == '\t')) p++
        if (p >= end) return Int.MIN_VALUE
        var neg = false
        if (json[p] == '-') {
            neg = true
            p++
        }
        if (p >= end || json[p] !in '0'..'9') return Int.MIN_VALUE
        var num = 0
        while (p < end) {
            val d = json[p] - '0'
            if (d !in 0..9) break
            num = num * 10 + d
            p++
        }
        return if (neg) -num else num
    }

    /** Fallback parser extracting centipawn evaluations from PGN `{[%eval 0.25]}` comments when analysisJson is empty. */
    fun parseCpArrayFromPgnEvals(pgn: String): IntArray {
        val out = ArrayList<Int>(48)
        for (m in PGN_EVAL_REGEX.findAll(pgn)) {
            val raw = m.groupValues[1].trim()
            val cp = if (raw.startsWith("#")) {
                if (raw.contains('-')) -1000 else 1000
            } else {
                val pawns = raw.toDoubleOrNull() ?: continue
                (pawns * 100.0).roundToInt().coerceIn(-1000, 1000)
            }
            out.add(cp)
        }
        return out.toIntArray()
    }
}
