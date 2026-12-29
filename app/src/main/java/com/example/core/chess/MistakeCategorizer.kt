package com.example.core.chess

import com.example.data.local.SavedMistakeRecordEntity
import kotlin.math.abs

private data class ClassificationOutcome(
    val category: MistakeCategory,
    val detailReason: String,
    val phase: GamePhase = GamePhase.MIDDLEGAME,
    val humanFindabilityScore: Int? = null
)

/**
 * Deterministic 30-category mistake classifier.
 * Category taxonomy & models live in [MistakeCategory.kt];
 * board attack/fork/pin geometry lives in [MistakeBoardGeometry].
 */
object MistakeCategorizer {
    private val TIME_CONTROL_REGEX = Regex("""\[TimeControl\s+"(\d+)\+(\d+)"]""")

    /**
     * Classifies all `??` (BLUNDER), `?` (MISTAKE), and `?!` (INACCURACY — enabled by default)
     * made by the user (or both sides if userColor is unknown, e.g. imported PGN) into 30 concrete
     * categories with board-verified and clock-aware Turkish explanations for genuine self-reflection.
     */
    fun analyzeGameMistakes(
        game: GameSummaryItem,
        nodes: List<MoveNode>,
        includeInaccuracies: Boolean = true
    ): GameMistakeSummary {
        val nodeById = nodes.associateBy { it.id }
        val targetColor = game.userColor
        val opponentName = when (targetColor) {
            PieceColor.WHITE -> game.blackName
            PieceColor.BLACK -> game.whiteName
            null -> "${game.whiteName} - ${game.blackName}"
        }
        val opening = game.openingName?.takeIf { it.isNotBlank() } ?: "Genel Oyun"

        val mainLine = ArrayList<MoveNode>(nodes.size)
        for (i in nodes.indices) {
            val n = nodes[i]
            if (!n.isVariation && n.ply > 0) mainLine.add(n)
        }
        val mainLineByPly = HashMap<Int, MoveNode>(mainLine.size * 2)
        for (i in mainLine.indices) mainLineByPly[mainLine[i].ply] = mainLine[i]
        val whitePriorMoves = ArrayList<MoveNode>(mainLine.size / 2 + 1)
        val blackPriorMoves = ArrayList<MoveNode>(mainLine.size / 2 + 1)

        // Parse real [%clk] timestamps and TimeControl once per game for Module 3 Psychology + Time Trouble
        val clocksSec = ExtendedInsightsEngine.parseClocksSeconds(game.pgn)
        val tcThresholds = MistakePsychologyAnalyzer.parseTimeControl(game.pgn, game.speed)
        val incSec = tcThresholds.incrementSec
        val avgMoveTimeSec = run {
            var s = 0f
            var c = 0
            for (i in 2 until clocksSec.size) {
                s += (clocksSec[i - 2] - clocksSec[i] + incSec).coerceAtLeast(0.1f)
                c++
            }
            if (c > 0) s / c else null
        }

        val results = ArrayList<CategorizedMistake>(mainLine.size / 3 + 4)
        var garbageTimeExcluded = 0

        for (node in mainLine) {
            val moverPriorList = if (node.mover == PieceColor.WHITE) whitePriorMoves else blackPriorMoves
            val isTracked = (targetColor == null || node.mover == targetColor) && (
                node.quality == MoveQuality.BLUNDER ||
                    node.quality == MoveQuality.MISTAKE ||
                    (includeInaccuracies && node.quality == MoveQuality.INACCURACY)
                )
            if (!isTracked) {
                moverPriorList.add(node)
                continue
            }

            val parent = node.parentId?.let { nodeById[it] }
            if (parent == null) {
                moverPriorList.add(node)
                continue
            }

            val isGarbageTime = com.example.core.engine.AnalysisAccuracyHelper.isGarbageTimeEval(
                parent.evaluation, node.evaluation
            )
            if (isGarbageTime) {
                garbageTimeExcluded++
                moverPriorList.add(node)
                continue
            }

            val nextNode = mainLineByPly[node.ply + 1]
            val prevNode = mainLineByPly[node.ply - 1]
            val bestSan = parent.bestMoveSan ?: parent.bestMoveUci?.let { uci ->
                ChessRulesEngine.uciLineToSan(parent.fen, listOf(uci), 1).firstOrNull()
            }

            val clkIdx = node.ply - 1
            val remSec = clocksSec.getOrNull(clkIdx)
            val prevOwnClk = clocksSec.getOrNull(clkIdx - 2)
            val spentSec = if (remSec != null && prevOwnClk != null) {
                (prevOwnClk - remSec + incSec).coerceAtLeast(0.1f)
            } else null

            val psychologyTag = MistakePsychologyAnalyzer.classifyMovePsychology(
                remainingClockSec = remSec,
                spentClockSec = spentSec,
                thresholds = tcThresholds,
                avgMoveTimeSec = avgMoveTimeSec,
                isMajorError = node.quality == MoveQuality.BLUNDER || node.quality == MoveQuality.MISTAKE
            )

            val computedWinDrop = when {
                node.winDropPct > 0.0 && node.winDropPct.isFinite() -> node.winDropPct.coerceIn(0.0, 100.0)
                parent.evaluation != null && node.evaluation != null ->
                    com.example.core.engine.AnalysisAccuracyHelper.safeWinDropPct(parent.evaluation, node.evaluation, node.mover)
                else -> com.example.core.engine.AnalysisAccuracyHelper.estimateWinDropFromCpLoss(node.cpLoss).toDouble()
            }

            val outcome = classifyMistake(
                parent = parent,
                node = node,
                nextNode = nextNode,
                prevOppMove = prevNode?.uci?.let { ChessMove.fromUci(it) },
                bestSan = bestSan,
                priorMainMoves = moverPriorList,
                remainingClockSec = remSec,
                spentClockSec = spentSec,
                gameSpeed = game.speed,
                winDropPct = computedWinDrop
            )
            moverPriorList.add(node)

            val errorTypeTag = when {
                node.isOnlyMoveMiss -> "ONLY_MOVE_MISS"
                node.isConceptualError -> "CONCEPTUAL_ERROR"
                else -> "STANDARD"
            }

            results.add(
                CategorizedMistake(
                    id = "mk_${game.id}_${node.ply}",
                    gameId = game.id,
                    ply = node.ply,
                    moveSan = node.san,
                    bestMoveSan = bestSan,
                    bestMoveUci = parent.bestMoveUci,
                    quality = node.quality,
                    cpLoss = node.cpLoss.coerceAtLeast(0),
                    category = outcome.category,
                    detailReason = outcome.detailReason,
                    phase = outcome.phase,
                    openingName = opening,
                    fenBefore = parent.fen,
                    fenAfter = node.fen,
                    opponentName = opponentName,
                    moverColor = node.mover,
                    winDropPct = computedWinDrop,
                    psychologyTag = psychologyTag,
                    errorTypeTag = errorTypeTag,
                    humanFindabilityScore = outcome.humanFindabilityScore ?: node.humanFindabilityScore ?: 75,
                    refutationPvUci = node.refutationPvUci,
                    bestLinePvUci = parent.bestLineUci,
                    multiPvBestGapWinPct = com.example.core.engine.AnalysisAccuracyHelper.safeFinite(node.multiPvBestGapWinPct, 0.0),
                    playedMoveUci = node.uci,
                    isGarbageTime = false
                )
            )
        }

        var blunders = 0
        var mistakes = 0
        var inaccuracies = 0
        val countsByCat = HashMap<MistakeCategory, Int>(12)
        for (i in results.indices) {
            val m = results[i]
            when (m.quality) {
                MoveQuality.BLUNDER -> blunders++
                MoveQuality.MISTAKE -> mistakes++
                MoveQuality.INACCURACY -> inaccuracies++
                else -> Unit
            }
            countsByCat[m.category] = (countsByCat[m.category] ?: 0) + 1
        }

        return GameMistakeSummary(
            gameId = game.id,
            mistakes = results,
            blunderCount = blunders,
            mistakeCount = mistakes,
            inaccuracyCount = inaccuracies,
            countsByCategory = countsByCat,
            filteredToUserColor = targetColor,
            garbageTimeExcludedCount = garbageTimeExcluded
        )
    }

    /**
     * Re-evaluates a previously saved mistake entity from its stored FENs, move SAN, best move UCI,
     * and optional game PGN clock/move context so legacy 10-category records immediately upgrade
     * into all 30 specialized categories without re-running Stockfish.
     */
    fun reclassifySavedRecord(
        record: SavedMistakeRecordEntity,
        gamePgn: String = "",
        gameSpeed: String = "blitz"
    ): SavedMistakeRecordEntity {
        if (record.fenBefore.isBlank() || record.fenAfter.isBlank()) return record
        val beforeBoard = runCatching { ChessRulesEngine.parseFen(record.fenBefore) }.getOrNull() ?: return record
        val mover = if (record.moverColor.trim().uppercase(java.util.Locale.ROOT) == "BLACK") PieceColor.BLACK else PieceColor.WHITE
        val playedMove = resolvePlayedMoveFromFens(beforeBoard, record.moveSan, record.fenAfter)
        val uci = playedMove?.toUci() ?: ""

        val clocksSec: FloatArray = if (gamePgn.isNotBlank()) ExtendedInsightsEngine.parseClocksSeconds(gamePgn) else FloatArray(0)
        val incSec = if (gamePgn.isNotBlank()) parseIncrementSeconds(gamePgn) else 0f
        val clkIdx = record.ply - 1
        val remSec = clocksSec.getOrNull(clkIdx)
        val prevOwnClk = clocksSec.getOrNull(clkIdx - 2)
        val spentSec = if (remSec != null && prevOwnClk != null) {
            (prevOwnClk - remSec + incSec).coerceAtLeast(0.1f)
        } else null

        val quality = when (record.quality) {
            "BLUNDER" -> MoveQuality.BLUNDER
            "MISTAKE" -> MoveQuality.MISTAKE
            else -> MoveQuality.INACCURACY
        }
        val parent = MoveNode(
            id = 0,
            parentId = null,
            ply = (record.ply - 1).coerceAtLeast(0),
            san = "",
            uci = "",
            fen = record.fenBefore,
            mover = mover.opposite(),
            bestMoveUci = record.bestMoveUci.takeIf { it.length >= 4 },
            bestMoveSan = record.bestMoveSan.takeIf { it.isNotBlank() }
        )
        val node = MoveNode(
            id = 1,
            parentId = 0,
            ply = record.ply,
            san = record.moveSan,
            uci = uci,
            fen = record.fenAfter,
            mover = mover,
            quality = quality,
            cpLoss = record.cpLoss
        )
        val outcome = classifyMistake(
            parent = parent,
            node = node,
            nextNode = null,
            prevOppMove = null,
            bestSan = record.bestMoveSan.takeIf { it.isNotBlank() },
            priorMainMoves = emptyList(),
            remainingClockSec = remSec,
            spentClockSec = spentSec,
            gameSpeed = gameSpeed
        )
        if (outcome.category.key == record.categoryKey && record.detailReason.isNotBlank()) return record
        return record.copy(
            categoryKey = outcome.category.key,
            categoryLabel = outcome.category.turkishLabel,
            detailReason = outcome.detailReason
        )
    }

    private fun resolvePlayedMoveFromFens(beforeBoard: BoardState, moveSan: String, fenAfter: String): ChessMove? {
        val cleanSan = moveSan.trimEnd('+', '#', '!', '?')
        val afterPlacement = fenAfter.substringBefore(' ')
        val legal = ChessRulesEngine.generateLegalMoves(beforeBoard)
        for (m in legal) {
            val san = runCatching { ChessRulesEngine.toSan(beforeBoard, m) }.getOrNull()?.trimEnd('+', '#')
            if (san == cleanSan) return m
        }
        for (m in legal) {
            val next = ChessRulesEngine.applyMove(beforeBoard, m) ?: continue
            if (next.toFen().substringBefore(' ') == afterPlacement) return m
        }
        return null
    }

    private fun parseIncrementSeconds(pgn: String): Float {
        val m = TIME_CONTROL_REGEX.find(pgn) ?: return 0f
        return m.groupValues[2].toFloatOrNull() ?: 0f
    }

    private fun classifyMistake(
        parent: MoveNode,
        node: MoveNode,
        nextNode: MoveNode?,
        prevOppMove: ChessMove?,
        bestSan: String?,
        priorMainMoves: List<MoveNode>,
        remainingClockSec: Float?,
        spentClockSec: Float?,
        gameSpeed: String,
        winDropPct: Double = node.winDropPct
    ): ClassificationOutcome {
        val mover = node.mover
        val opp = mover.opposite()
        val evalBefore = parent.evaluation
        val evalAfter = node.evaluation

        val beforeBoard = runCatching { ChessRulesEngine.parseFen(parent.fen) }.getOrNull()
        val afterBoard = runCatching { ChessRulesEngine.parseFen(node.fen) }.getOrNull()
        val phase = if (beforeBoard != null) {
            ChessRulesEngine.detectPhase(beforeBoard, node.ply)
        } else {
            GamePhase.MIDDLEGAME
        }
        fun hit(cat: MistakeCategory, reason: String, findability: Int? = null) =
            ClassificationOutcome(category = cat, detailReason = reason, phase = phase, humanFindabilityScore = findability)

        // Build shared context for the 20 specialized board/clock/eval detectors
        val playedMove = ChessMove.fromUci(node.uci)
        val fromSq = playedMove?.from
        val destSq = playedMove?.to
        val movedPiece = if (beforeBoard != null && fromSq != null) beforeBoard.pieceAt(fromSq) else null
        val capturedPiece = if (beforeBoard != null && destSq != null) {
            beforeBoard.pieceAt(destSq)
                ?: if (movedPiece?.type == PieceType.PAWN && destSq == beforeBoard.enPassant) {
                    Piece(opp, PieceType.PAWN)
                } else null
        } else null
        val bestMoveObj = parent.bestMoveUci?.let { ChessMove.fromUci(it) }
        val oppBestReplyUci = node.bestMoveUci ?: node.bestLineUci.firstOrNull() ?: nextNode?.uci
        val oppBestReplyMove = oppBestReplyUci?.let { ChessMove.fromUci(it) }
        val oppReplySan = if (afterBoard != null && oppBestReplyMove != null) {
            runCatching { ChessRulesEngine.toSan(afterBoard, oppBestReplyMove) }.getOrNull()
        } else null

        val advCtx = if (beforeBoard != null && afterBoard != null) {
            MistakeDetectionContext(
                mover = mover,
                opp = opp,
                ply = node.ply,
                moveSan = node.san,
                bestSan = bestSan,
                quality = node.quality,
                cpLoss = node.cpLoss,
                phase = phase,
                evalBefore = evalBefore,
                evalAfter = evalAfter,
                beforeBoard = beforeBoard,
                afterBoard = afterBoard,
                playedMove = playedMove,
                fromSq = fromSq,
                destSq = destSq,
                movedPiece = movedPiece,
                capturedPiece = capturedPiece,
                bestMoveObj = bestMoveObj,
                oppBestReplyMove = oppBestReplyMove,
                oppReplySan = oppReplySan,
                prevOppMove = prevOppMove,
                priorMainMoves = priorMainMoves,
                remainingClockSec = remainingClockSec,
                spentClockSec = spentClockSec,
                gameSpeed = gameSpeed
            )
        } else null

        // 0a. Stalemate / Perpetual Check Blunder (throwing +2.5+ win into literal stalemate or draw)
        advCtx?.let { ctx ->
            AdvancedMistakeDetectors.detectStalemateOrPerpetualBlunder(ctx)?.let {
                return hit(it.category, it.detailReason)
            }
        }

        // 0b. Module 2: Refutation-PV Root Cause Diagnosis (simulates 3–5 plies of Stockfish PV on ChessRulesEngine)
        if (beforeBoard != null && afterBoard != null) {
            val effectiveRefPv = node.refutationPvUci.ifEmpty { node.bestLineUci }
            val effectiveBestPv = parent.bestLineUci
            if (effectiveRefPv.size >= 2 || effectiveBestPv.size >= 2) {
                val pvDiag = PvRootCauseAnalyzer.diagnoseFromPv(
                    beforeBoard = beforeBoard,
                    afterBoard = afterBoard,
                    mover = mover,
                    playedSan = node.san,
                    bestSan = bestSan,
                    refutationPvUci = effectiveRefPv,
                    missedBestPvUci = effectiveBestPv,
                    cpLoss = node.cpLoss,
                    winDropPct = winDropPct,
                    isOnlyMoveMiss = node.isOnlyMoveMiss,
                    isConceptualError = node.isConceptualError,
                    onnxHumanFindabilityScore = node.humanFindabilityScore
                )
                if (pvDiag != null && pvDiag.category != MistakeCategory.PASSIVE_POSITIONAL) {
                    return hit(
                        cat = pvDiag.category,
                        reason = pvDiag.detailReasonTr,
                        findability = pvDiag.humanFindabilityScore
                    )
                }
            }
        }

        // 1a. Back-Rank Weakness / Mate (takes priority over generic Mate Oversight when king is boxed in)
        advCtx?.let { ctx ->
            AdvancedMistakeDetectors.detectBackRankWeakness(ctx)?.let {
                return hit(it.category, it.detailReason)
            }
        }

        // 1b. Forced mate missed or allowed
        val missedOwnMate = evalBefore?.mate != null &&
            ((mover == PieceColor.WHITE && evalBefore.mate > 0) ||
                (mover == PieceColor.BLACK && evalBefore.mate < 0)) &&
            (evalAfter?.mate == null ||
                (mover == PieceColor.WHITE && evalAfter.mate <= 0) ||
                (mover == PieceColor.BLACK && evalAfter.mate >= 0))

        val allowedOppMate = evalAfter?.mate != null &&
            ((mover == PieceColor.WHITE && evalAfter.mate < 0) ||
                (mover == PieceColor.BLACK && evalAfter.mate > 0)) &&
            (evalBefore?.mate == null ||
                (mover == PieceColor.WHITE && evalBefore.mate >= 0) ||
                (mover == PieceColor.BLACK && evalBefore.mate <= 0))

        if (missedOwnMate) {
            val mateIn = abs(evalBefore?.mate ?: 1)
            val bestHint = bestSan?.let { " ($it)" } ?: ""
            return hit(
                MistakeCategory.MATE_OVERSIGHT,
                "$mateIn hamlede zorunlu mat fırsatını$bestHint kaçırdın."
            )
        }
        if (allowedOppMate) {
            val mateIn = abs(evalAfter?.mate ?: 1)
            return hit(
                MistakeCategory.MATE_OVERSIGHT,
                "Rakibe $mateIn hamlede zorunlu mat yolu açtın."
            )
        }

        if (beforeBoard != null && afterBoard != null && advCtx != null) {
            if (oppReplySan != null && oppReplySan.endsWith("#")) {
                return hit(
                    MistakeCategory.MATE_OVERSIGHT,
                    "Rakibin 1 hamlede mat ($oppReplySan) yapmasına izin verdin."
                )
            }

            // 1c. Real Time-Trouble Reflex Blunder (<25s left or <2.2s snap blunder with [%clk])
            AdvancedMistakeDetectors.detectTimeTroubleReflex(advCtx)?.let {
                return hit(it.category, it.detailReason)
            }

            // 1d. Specific Trade Types: Bad Queen Trade & Gave Up Bishop Pair
            AdvancedMistakeDetectors.detectBadQueenTrade(advCtx)?.let {
                return hit(it.category, it.detailReason)
            }
            AdvancedMistakeDetectors.detectGaveUpBishopPair(advCtx)?.let {
                return hit(it.category, it.detailReason)
            }

            // 1e. Zwischenzug (In-Between Move) Missed
            AdvancedMistakeDetectors.detectZwischenzugMissed(advCtx)?.let {
                return hit(it.category, it.detailReason)
            }

            // 2. Concrete BAD_TRADE (capturing with a higher-value piece into a defended square -> exchange/piece loss)
            if (movedPiece != null && capturedPiece != null && destSq != null) {
                val movedVal = movedPiece.type.materialValue
                val capVal = capturedPiece.type.materialValue
                val oppDefendersOfDest = MistakeBoardGeometry.listAttackers(afterBoard, destSq, opp)
                if (movedVal > capVal && oppDefendersOfDest.isNotEmpty() && node.cpLoss >= 120) {
                    val lossKind = if (movedPiece.type == PieceType.ROOK && capVal == 3) "kalite" else "materyal"
                    return hit(
                        MistakeCategory.BAD_TRADE,
                        "${destSq.toAlgebraic()} karesinde ${capturedPiece.type.turkishName} için ${movedPiece.type.turkishName} vererek $lossKind kaybettin."
                    )
                }
            }

            // 2b. Trapped Piece, Discovered Attack, Overloaded/Deflection, Removing the Defender, Tunnel Vision
            AdvancedMistakeDetectors.detectTrappedPiece(advCtx)?.let {
                return hit(it.category, it.detailReason)
            }
            AdvancedMistakeDetectors.detectDiscoveredAttack(advCtx)?.let {
                return hit(it.category, it.detailReason)
            }
            AdvancedMistakeDetectors.detectOverloadedOrDeflection(advCtx)?.let {
                return hit(it.category, it.detailReason)
            }
            AdvancedMistakeDetectors.detectRemovingTheDefender(advCtx)?.let {
                return hit(it.category, it.detailReason)
            }
            AdvancedMistakeDetectors.detectTunnelVisionOppositeWing(advCtx)?.let {
                return hit(it.category, it.detailReason)
            }

            // 3. Concrete HANGING_PIECE ("Taş Uyuma") — moved piece en prise OR left another piece undefended/under-defended
            if (destSq != null && movedPiece != null && movedPiece.type != PieceType.KING) {
                val oppAttackers = MistakeBoardGeometry.listAttackers(afterBoard, destSq, opp)
                val ownDefenders = MistakeBoardGeometry.listAttackers(afterBoard, destSq, mover)
                val lowestOppVal = oppAttackers.minOfOrNull { it.second.type.materialValue } ?: 99
                val movedVal = movedPiece.type.materialValue

                if (oppAttackers.isNotEmpty() && movedVal >= 3) {
                    if (ownDefenders.isEmpty()) {
                        return hit(
                            MistakeCategory.HANGING_PIECE,
                            "${destSq.toAlgebraic()} karesine oynadığın ${movedPiece.type.turkishName} tamamen korumasız kaldı (taş uyuma)."
                        )
                    }
                    if (lowestOppVal < movedVal && node.cpLoss >= 110) {
                        val lowPieceName = oppAttackers.minByOrNull { it.second.type.materialValue }?.second?.type?.turkishName ?: "taş"
                        return hit(
                            MistakeCategory.HANGING_PIECE,
                            "${destSq.toAlgebraic()} karesindeki ${movedPiece.type.turkishName}, daha düşük değerli rakip $lowPieceName tehdidine girdi."
                        )
                    }
                    if (oppAttackers.size > ownDefenders.size && node.cpLoss >= 150) {
                        return hit(
                            MistakeCategory.HANGING_PIECE,
                            "${destSq.toAlgebraic()} karesindeki ${movedPiece.type.turkishName} yetersiz korumayla bırakıldı (${oppAttackers.size} saldırı vs ${ownDefenders.size} koruma)."
                        )
                    }
                }
            }

            // Check if another friendly valuable piece became newly hanging or en prise after our move
            val hangingBefore = MistakeBoardGeometry.findVulnerablePieces(beforeBoard, mover)
            val hangingAfter = MistakeBoardGeometry.findVulnerablePieces(afterBoard, mover)
            val newlyHung = hangingAfter
                .filter { (sq, p) -> sq != destSq && p.type.materialValue >= 3 && hangingBefore.none { it.first == sq } }
                .maxByOrNull { it.second.type.materialValue }
            if (newlyHung != null && node.cpLoss >= 110) {
                return hit(
                    MistakeCategory.HANGING_PIECE,
                    "Hamlen ${newlyHung.first.toAlgebraic()} karesindeki ${newlyHung.second.type.turkishName} taşının korumasını boşa düşürdü (taş uyuma)."
                )
            }

            // Check if an already-hanging valuable piece was ignored instead of saved!
            val ignoredHung = hangingAfter
                .filter { (sq, p) -> p.type.materialValue >= 3 && hangingBefore.any { it.first == sq } }
                .maxByOrNull { it.second.type.materialValue }
            if (ignoredHung != null && (oppBestReplyMove?.to == ignoredHung.first || node.cpLoss >= 200)) {
                return hit(
                    MistakeCategory.HANGING_PIECE,
                    "${ignoredHung.first.toAlgebraic()} karesinde tehdit altındaki ${ignoredHung.second.type.turkishName} taşını kurtarmayı unuttun."
                )
            }

            // Check if opponent's immediate reply cleanly captures our undefended pawn
            if (oppBestReplyMove != null && node.cpLoss >= 60) {
                val targetOnReply = afterBoard.pieceAt(oppBestReplyMove.to)
                if (targetOnReply != null && targetOnReply.color == mover && targetOnReply.type == PieceType.PAWN) {
                    val defenders = MistakeBoardGeometry.listAttackers(afterBoard, oppBestReplyMove.to, mover)
                    if (defenders.isEmpty()) {
                        return hit(
                            MistakeCategory.HANGING_PIECE,
                            "${oppBestReplyMove.to.toAlgebraic()} karesindeki piyonu korumasız bıraktın (${oppReplySan ?: "bedava piyon"})."
                        )
                    }
                }
            }

            // 4. Concrete TACTICAL_FORK_PIN — inspect opponent's best reply (or any immediate fork/pin on afterBoard)
            val forkDetection = MistakeBoardGeometry.detectOpponentFork(afterBoard, mover, oppBestReplyMove)
            if (forkDetection != null && node.cpLoss >= 95) {
                return hit(
                    MistakeCategory.TACTICAL_FORK_PIN,
                    forkDetection
                )
            }

            val pinDetection = MistakeBoardGeometry.detectNewPinOrSkewer(beforeBoard, afterBoard, mover)
            if (pinDetection != null && node.cpLoss >= 80) {
                return hit(
                    MistakeCategory.TACTICAL_FORK_PIN,
                    pinDetection
                )
            }

            // 5. Concrete MISSED_FREE_PIECE — engine's best move won a free/higher-value piece or strong tactic
            if (bestMoveObj != null) {
                val bestCapTarget = beforeBoard.pieceAt(bestMoveObj.to)
                val bestMoverPiece = beforeBoard.pieceAt(bestMoveObj.from)
                if (bestCapTarget != null && bestCapTarget.color == opp && bestMoverPiece != null) {
                    val oppDefOfBestTarget = MistakeBoardGeometry.listAttackers(beforeBoard, bestMoveObj.to, opp)
                    val freeOrWinning = oppDefOfBestTarget.isEmpty() ||
                        bestCapTarget.type.materialValue > bestMoverPiece.type.materialValue
                    if (freeOrWinning && node.cpLoss >= 90) {
                        val sanHint = bestSan?.let { " ($it)" } ?: ""
                        return hit(
                            MistakeCategory.MISSED_FREE_PIECE,
                            "${bestMoveObj.to.toAlgebraic()} karesindeki ${bestCapTarget.type.turkishName} taşını$sanHint bedavaya/kazançla almayı kaçırdın."
                        )
                    }
                }
                // Check if our engine's bestMove was a fork we missed!
                val missedFork = MistakeBoardGeometry.detectOwnMissedFork(beforeBoard, mover, bestMoveObj, bestSan)
                if (missedFork != null && node.cpLoss >= 100) {
                    return hit(
                        MistakeCategory.MISSED_FREE_PIECE,
                        missedFork
                    )
                }
            }

            val oppHungValuable = MistakeBoardGeometry.findVulnerablePieces(beforeBoard, opp)
                .filter { it.second.type.materialValue >= 3 }
                .maxByOrNull { it.second.type.materialValue }
            if (oppHungValuable != null && node.cpLoss >= 140) {
                return hit(
                    MistakeCategory.MISSED_FREE_PIECE,
                    "Rakibin ${oppHungValuable.first.toAlgebraic()} karesindeki korumasız ${oppHungValuable.second.type.turkishName} taşını kaçırdın."
                )
            }

            // 6a. Kingside Shield Pawn Weakening (f/g/h early push in front of king)
            AdvancedMistakeDetectors.detectKingsidePawnWeakening(advCtx)?.let {
                return hit(it.category, it.detailReason)
            }

            // 6b. Concrete KING_SAFETY violation (castling rights lost, king stuck in center, dangerous checks)
            val ownKingBefore = ChessRulesEngine.findKing(beforeBoard, mover)
            val ownKingAfter = ChessRulesEngine.findKing(afterBoard, mover)
            val isCastlingMove = movedPiece?.type == PieceType.KING && fromSq != null && destSq != null && abs(destSq.file - fromSq.file) == 2

            if (phase != GamePhase.ENDGAME && ownKingBefore != null && ownKingAfter != null) {
                val hadCastlingRight = if (mover == PieceColor.WHITE) {
                    beforeBoard.castling.contains('K') || beforeBoard.castling.contains('Q')
                } else {
                    beforeBoard.castling.contains('k') || beforeBoard.castling.contains('q')
                }
                if (movedPiece?.type == PieceType.KING && !isCastlingMove && hadCastlingRight && node.cpLoss >= 60) {
                    return hit(
                        MistakeCategory.KING_SAFETY,
                        "Rok hakkını bozarak şahını (${node.san}) savunmasız bıraktın."
                    )
                }

                val bestWasCastle = bestSan == "O-O" || bestSan == "O-O-O"
                val kingInCenter = ownKingAfter.file in 3..5 &&
                    ((mover == PieceColor.WHITE && ownKingAfter.rank <= 1) || (mover == PieceColor.BLACK && ownKingAfter.rank >= 6))
                if ((bestWasCastle && node.cpLoss >= 55) || (kingInCenter && oppReplySan?.contains("+") == true && node.cpLoss >= 90)) {
                    return hit(
                        MistakeCategory.KING_SAFETY,
                        "Şahın merkezde kaldı; ${bestSan ?: "rok atarak"} şah güvenliğini sağlamak öncelikliydi."
                    )
                }

                if (oppReplySan != null && oppReplySan.contains("+") && node.cpLoss >= 130) {
                    return hit(
                        MistakeCategory.KING_SAFETY,
                        "Şah kanadında açıklık bırakarak rakibin $oppReplySan şah saldırısına fırsat verdin."
                    )
                }
            }

            // 6c. Overpressing in a Clearly Winning Position (+2.5+ avoiding simplification)
            AdvancedMistakeDetectors.detectOverpressingWinningPos(advCtx)?.let {
                return hit(it.category, it.detailReason)
            }

            // 7. Equal-value BAD_TRADE (piece trade into worse structure/activity; exclude routine pawn exchanges)
            if (movedPiece != null && capturedPiece != null && destSq != null &&
                movedPiece.type.materialValue >= 3 && node.cpLoss >= 90
            ) {
                val hint = bestSan?.let { " ($it daha iyiydi)" } ?: ""
                return hit(
                    MistakeCategory.BAD_TRADE,
                    "${destSq.toAlgebraic()} karesindeki ${movedPiece.type.turkishName}x${capturedPiece.type.turkishName} değişimi rakibin konumunu rahatlattı$hint."
                )
            }

            // 8. Opening specialized & general mistakes (ply <= 18)
            if (phase == GamePhase.OPENING && node.ply <= 18 && movedPiece != null && fromSq != null && destSq != null) {
                AdvancedMistakeDetectors.detectEarlyQueenOuting(advCtx)?.let {
                    return hit(it.category, it.detailReason)
                }
                AdvancedMistakeDetectors.detectOpeningRepeatPiece(advCtx)?.let {
                    return hit(it.category, it.detailReason)
                }
                AdvancedMistakeDetectors.detectCenterAbandonment(advCtx)?.let {
                    return hit(it.category, it.detailReason)
                }
                val backRank = if (mover == PieceColor.WHITE) 0 else 7
                val undevelopedMinors = MistakeBoardGeometry.countUndevelopedMinors(beforeBoard, mover, backRank)
                if (movedPiece.type == PieceType.PAWN && (fromSq.file == 0 || fromSq.file == 7) && undevelopedMinors >= 2) {
                    return hit(
                        MistakeCategory.OPENING_DEVELOPMENT,
                        "Hafif taşlar gelişmeden kenar piyonu (${node.san}) sürerek gelişimde geri kaldın."
                    )
                }
                val bestHint = bestSan?.let { " ($it daha gelişim odaklıydı)" } ?: ""
                return hit(
                    MistakeCategory.OPENING_DEVELOPMENT,
                    "Açılışta merkez ve gelişim ilkelerinden sapan hamle$bestHint."
                )
            }

            // 9. Endgame specialized & general mistakes
            if (phase == GamePhase.ENDGAME) {
                AdvancedMistakeDetectors.detectPassedPawnOversight(advCtx)?.let {
                    return hit(it.category, it.detailReason)
                }
                AdvancedMistakeDetectors.detectPassiveEndgameKing(advCtx)?.let {
                    return hit(it.category, it.detailReason)
                }
                AdvancedMistakeDetectors.detectOpenFileOrSeventhRank(advCtx)?.let {
                    return hit(it.category, it.detailReason)
                }
                val bestHint = bestSan?.let { " ($it daha doğruydu)" } ?: ""
                val detail = when {
                    movedPiece?.type == PieceType.KING -> "Oyun sonunda şah/opozisyon tekniğinde hata$bestHint."
                    movedPiece?.type == PieceType.PAWN -> "Oyun sonunda kritik piyon sürüşü/yarışında zamanlama hatası$bestHint."
                    movedPiece?.type == PieceType.ROOK -> "Kale oyun sonunda pasif kale yerleşimi$bestHint."
                    else -> "Oyun sonu tekniğinde avantaj/denge kaybı$bestHint."
                }
                return hit(MistakeCategory.ENDGAME_TECHNIQUE, detail)
            }

            // 10. Middlegame Positional Specialists: Center Abandonment, Open File / 7th Rank, Bad Bishop, Passed Pawn
            AdvancedMistakeDetectors.detectCenterAbandonment(advCtx)?.let {
                return hit(it.category, it.detailReason)
            }
            AdvancedMistakeDetectors.detectOpenFileOrSeventhRank(advCtx)?.let {
                return hit(it.category, it.detailReason)
            }
            AdvancedMistakeDetectors.detectBadBishopLocked(advCtx)?.let {
                return hit(it.category, it.detailReason)
            }
            AdvancedMistakeDetectors.detectPassedPawnOversight(advCtx)?.let {
                return hit(it.category, it.detailReason)
            }

            // 10b. Concrete PAWN_STRUCTURE mistakes (middlegame pawn pushes creating weaknesses)
            if (movedPiece?.type == PieceType.PAWN && destSq != null) {
                val doubled = MistakeBoardGeometry.countPawnsOnFile(afterBoard, mover, destSq.file) >= 2 &&
                    MistakeBoardGeometry.countPawnsOnFile(beforeBoard, mover, destSq.file) < 2
                val bestHint = bestSan?.let { " ($it daha sağlamdı)" } ?: ""
                val detail = if (doubled) {
                    "${node.san} hamlesi ${'a' + destSq.file} hattında duble piyon zayıflığı oluşturdu$bestHint."
                } else {
                    "${node.san} piyon hamlesi merkez/kanat yapısında zayıf kareler bıraktı$bestHint."
                }
                return hit(MistakeCategory.PAWN_STRUCTURE, detail)
            }

            // 11. High cpLoss without explicit fork/pin — route by concrete board evidence, NEVER mislabel as fork/pin!
            if (node.quality == MoveQuality.BLUNDER || node.cpLoss >= 220) {
                val replyCaptureTarget = oppBestReplyMove?.let { afterBoard.pieceAt(it.to) }
                if (replyCaptureTarget != null && replyCaptureTarget.color == mover && replyCaptureTarget.type.materialValue >= 3) {
                    val replyHint = oppReplySan?.let { " ($it)" } ?: ""
                    return hit(
                        MistakeCategory.HANGING_PIECE,
                        "Rakibin${replyHint} hamlesiyle ${replyCaptureTarget.type.turkishName} kaybına yol açan hata (-${node.cpLoss} cp)."
                    )
                }
                if (oppReplySan?.contains("+") == true) {
                    return hit(
                        MistakeCategory.KING_SAFETY,
                        "Rakibin $oppReplySan şah saldırısına fırsat veren kritik hata (-${node.cpLoss} cp)."
                    )
                }
                val replyHint = oppReplySan?.let { "Rakibin $it yanıtı karşısında" } ?: "Bu hamleyle"
                val bestHint = bestSan?.let { " ($it daha sağlamdı)" } ?: ""
                return hit(
                    MistakeCategory.PASSIVE_POSITIONAL,
                    "$replyHint kritik üstünlük kaybı yaşandı$bestHint (-${node.cpLoss} cp)."
                )
            }

            // 12. Concrete PASSIVE_POSITIONAL (retreating/passive move or missed active plan)
            val isRetreat = movedPiece != null && fromSq != null && destSq != null &&
                ((mover == PieceColor.WHITE && destSq.rank < fromSq.rank) ||
                    (mover == PieceColor.BLACK && destSq.rank > fromSq.rank))
            val bestHint = bestSan?.let { " ($it daha aktifti)" } ?: ""
            val detail = if (isRetreat && movedPiece != null && destSq != null) {
                "${movedPiece.type.turkishName} taşını ${destSq.toAlgebraic()} karesine çekerek pasifleştirdin$bestHint."
            } else {
                "Taş aktivitesi ve kare kontrolünü zayıflatan konumsal hata$bestHint."
            }
            return hit(MistakeCategory.PASSIVE_POSITIONAL, detail)
        }

        // Fallback if FEN failed to parse
        return hit(
            MistakeCategory.PASSIVE_POSITIONAL,
            "Konumsal/taktik avantaj kaybı (-${node.cpLoss} cp)."
        )
    }

    internal fun attackedSquaresPublic(state: BoardState, fromSq: Square, piece: Piece): List<Square> =
        MistakeBoardGeometry.attackedSquaresBy(state, fromSq, piece)

    internal fun listAttackersPublic(state: BoardState, targetSq: Square, attackerColor: PieceColor): List<Pair<Square, Piece>> =
        MistakeBoardGeometry.listAttackers(state, targetSq, attackerColor)
}
