package com.example.core.chess

import kotlin.math.abs

/**
 * Contextual board, evaluation, and clock snapshot passed to the 20 advanced mistake detectors.
 */
internal data class MistakeDetectionContext(
    val mover: PieceColor,
    val opp: PieceColor,
    val ply: Int,
    val moveSan: String,
    val bestSan: String?,
    val quality: MoveQuality,
    val cpLoss: Int,
    val phase: GamePhase,
    val evalBefore: Evaluation?,
    val evalAfter: Evaluation?,
    val beforeBoard: BoardState,
    val afterBoard: BoardState,
    val playedMove: ChessMove?,
    val fromSq: Square?,
    val destSq: Square?,
    val movedPiece: Piece?,
    val capturedPiece: Piece?,
    val bestMoveObj: ChessMove?,
    val oppBestReplyMove: ChessMove?,
    val oppReplySan: String?,
    val prevOppMove: ChessMove?,
    val priorMainMoves: List<MoveNode>,
    val remainingClockSec: Float?,
    val spentClockSec: Float?,
    val gameSpeed: String
)

internal data class AdvancedDetectionHit(
    val category: MistakeCategory,
    val detailReason: String
)

/**
 * Dedicated, board-verified detectors for the 20 specialized chess mistake categories
 * (Back-Rank Weakness, Discovered Attack, Overloaded/Deflection, Zwischenzug, Trapped Piece,
 * Removing the Defender, Opening Repeat Piece, Early Queen Outing, Bad Queen Trade, Center Abandonment,
 * Bad Bishop/Locked Piece, Open File/7th Rank, Passed Pawn Oversight, Passive Endgame King,
 * Stalemate/Perpetual Blunder, Overpressing Winning Pos, Tunnel Vision Opposite Wing,
 * Time Trouble Reflex, Gave Up Bishop Pair, Kingside Pawn Weakening).
 */
internal object AdvancedMistakeDetectors {

    private val CENTER_SQUARES = setOf(
        Square(3, 3), Square(4, 3), Square(3, 4), Square(4, 4) // d4, e4, d5, e5
    )

    private val EXTENDED_CENTER = setOf(
        Square(2, 2), Square(3, 2), Square(4, 2), Square(5, 2),
        Square(2, 3), Square(3, 3), Square(4, 3), Square(5, 3),
        Square(2, 4), Square(3, 4), Square(4, 4), Square(5, 4),
        Square(2, 5), Square(3, 5), Square(4, 5), Square(5, 5)
    )

    // 15. Stalemate / Perpetual Check Blunder (throwing a +2.5+ winning position straight into a draw)
    fun detectStalemateOrPerpetualBlunder(ctx: MistakeDetectionContext): AdvancedDetectionHit? {
        val moverEvalBeforeCp = moverCentipawns(ctx.evalBefore, ctx.mover)
        val hadOwnMateBefore = ctx.evalBefore?.mate != null &&
            ((ctx.mover == PieceColor.WHITE && ctx.evalBefore.mate > 0) ||
                (ctx.mover == PieceColor.BLACK && ctx.evalBefore.mate < 0))
        val wasClearlyWinning = hadOwnMateBefore || (moverEvalBeforeCp != null && moverEvalBeforeCp >= 250)
        if (!wasClearlyWinning) return null

        // Literal stalemate check on afterBoard
        val oppLegalMoves = ChessRulesEngine.generateLegalMoves(ctx.afterBoard)
        val oppKingSq = ChessRulesEngine.findKing(ctx.afterBoard, ctx.opp)
        val oppInCheck = oppKingSq != null && MistakeCategorizer.listAttackersPublic(ctx.afterBoard, oppKingSq, ctx.mover).isNotEmpty()
        if (oppLegalMoves.isEmpty() && !oppInCheck) {
            return AdvancedDetectionHit(
                MistakeCategory.STALEMATE_PERPETUAL_BLUNDER,
                "Açık kazanç konumda ${ctx.moveSan} ile rakibi pat durumuna düşürüp galibiyeti beraberliğe verdin."
            )
        }

        // Perpetual check / sudden drop to 0.00 draw from +2.5+ winning position
        val moverEvalAfterCp = moverCentipawns(ctx.evalAfter, ctx.mover)
        val droppedToDraw = ctx.evalAfter?.mate == null && moverEvalAfterCp != null && abs(moverEvalAfterCp) <= 45
        if (droppedToDraw && ctx.cpLoss >= 220) {
            if (ctx.oppReplySan?.contains("+") == true) {
                return AdvancedDetectionHit(
                    MistakeCategory.STALEMATE_PERPETUAL_BLUNDER,
                    "Kazanç konumda rakibe ${ctx.oppReplySan} ile sürekli şah / beraberlik kurtuluşu verdin."
                )
            }
            if (ctx.phase == GamePhase.ENDGAME) {
                return AdvancedDetectionHit(
                    MistakeCategory.STALEMATE_PERPETUAL_BLUNDER,
                    "Kazanç oyun sonunda ${ctx.moveSan} ile pat/beraberlik tuzağına düşüp üstünlüğü sıfırladın."
                )
            }
        }
        return null
    }

    // 1. Back-Rank Weakness / Mate (boxed-in king on 1st/8th rank)
    fun detectBackRankWeakness(ctx: MistakeDetectionContext): AdvancedDetectionHit? {
        val backRank = if (ctx.mover == PieceColor.WHITE) 0 else 7
        val shieldRank = if (ctx.mover == PieceColor.WHITE) 1 else 6
        val kingSq = ChessRulesEngine.findKing(ctx.afterBoard, ctx.mover) ?: return null
        if (kingSq.rank != backRank) return null

        // King must be boxed in on the back rank (all adjacent squares on shieldRank blocked by own pieces/pawns)
        var blockedCount = 0
        var checkedSlots = 0
        for (df in -1..1) {
            val f = kingSq.file + df
            if (f !in 0..7) continue
            checkedSlots++
            val p = ctx.afterBoard.pieceAt(f, shieldRank)
            if (p != null && p.color == ctx.mover) blockedCount++
        }
        if (checkedSlots == 0 || blockedCount < checkedSlots) return null

        // Check if opponent's reply or forced mate hits our back rank with Rook/Queen
        val oppReply = ctx.oppBestReplyMove
        val oppReplyPiece = oppReply?.let { ctx.afterBoard.pieceAt(it.from) }
        val replyHitsBackRank = oppReply != null &&
            oppReply.to.rank == backRank &&
            (oppReplyPiece?.type == PieceType.ROOK || oppReplyPiece?.type == PieceType.QUEEN) &&
            (ctx.oppReplySan?.contains("+") == true || ctx.oppReplySan?.endsWith("#") == true)

        val allowedOppMate = ctx.evalAfter?.mate != null &&
            ((ctx.mover == PieceColor.WHITE && ctx.evalAfter.mate < 0) ||
                (ctx.mover == PieceColor.BLACK && ctx.evalAfter.mate > 0))
        val oppHasHeavyPiece = hasHeavyPiece(ctx.afterBoard, ctx.opp)
        val vacatedBackRank = ctx.fromSq?.rank == backRank &&
            ctx.destSq?.rank != backRank &&
            (ctx.movedPiece?.type == PieceType.ROOK || ctx.movedPiece?.type == PieceType.QUEEN)

        if (replyHitsBackRank && (ctx.cpLoss >= 95 || allowedOppMate)) {
            val replyHint = ctx.oppReplySan?.let { " ($it)" } ?: ""
            return AdvancedDetectionHit(
                MistakeCategory.BACK_RANK_WEAKNESS,
                "Şahına hava deliği açmadan arka sırayı zayıf bıraktın; rakip$replyHint ile koridor tehdidi/matı kuruyor."
            )
        }
        if (vacatedBackRank && oppHasHeavyPiece && (allowedOppMate || ctx.cpLoss >= 150)) {
            return AdvancedDetectionHit(
                MistakeCategory.BACK_RANK_WEAKNESS,
                "${ctx.movedPiece?.type?.turkishName ?: "Ağır taş"} arka sırayı terk edince sıkışık şahın koridor matı tehdidine açık kaldı."
            )
        }
        return null
    }

    // 18. Time Trouble Reflex Blunder (real [%clk] < 30s or < 2.5s snap move)
    fun detectTimeTroubleReflex(ctx: MistakeDetectionContext): AdvancedDetectionHit? {
        val rem = ctx.remainingClockSec ?: return null
        val spent = ctx.spentClockSec
        if (ctx.ply <= 12) return null

        val isBullet = ctx.gameSpeed.lowercase(java.util.Locale.ROOT) == "bullet"
        val severeTimeScramble = (!isBullet && rem < 25f && ctx.cpLoss >= 140) ||
            (isBullet && rem < 10f && ctx.cpLoss >= 180)
        val snapReflexBlunder = !isBullet && spent != null && spent in 0.05f..2.2f &&
            ctx.quality == MoveQuality.BLUNDER && ctx.cpLoss >= 200

        if (severeTimeScramble) {
            val remSec = rem.toInt().coerceAtLeast(1)
            val spentNote = spent?.let { " (${MistakeEducationCatalog.formatDecimalTr(it.toDouble(), 1)} sn düşünerek)" } ?: ""
            return AdvancedDetectionHit(
                MistakeCategory.TIME_TROUBLE_REFLEX,
                "Saatte yalnızca $remSec sn kalmışken$spentNote zaman sıkışmasında acele refleks hatası yaptın (-${ctx.cpLoss} cp)."
            )
        }
        if (snapReflexBlunder && spent != null) {
            return AdvancedDetectionHit(
                MistakeCategory.TIME_TROUBLE_REFLEX,
                "Kritik konumda sadece ${MistakeEducationCatalog.formatDecimalTr(spent.toDouble(), 1)} sn düşünüp acele hamle (${ctx.moveSan}) oynadın (-${ctx.cpLoss} cp)."
            )
        }
        return null
    }

    // 9. Bad Queen Trade (mistimed queen exchange or refusing a winning/saving queen trade)
    fun detectBadQueenTrade(ctx: MistakeDetectionContext): AdvancedDetectionHit? {
        if (ctx.movedPiece?.type == PieceType.QUEEN && ctx.capturedPiece?.type == PieceType.QUEEN && ctx.cpLoss >= 75) {
            val hint = ctx.bestSan?.let { " ($it daha iyiydi)" } ?: ""
            return AdvancedDetectionHit(
                MistakeCategory.BAD_QUEEN_TRADE,
                "${ctx.destSq?.toAlgebraic() ?: ""} karesindeki vezir değişimi rakibin elini rahatlattı$hint."
            )
        }
        // Offered a queen trade that opponent eagerly accepts
        if (ctx.movedPiece?.type == PieceType.QUEEN && ctx.destSq != null && ctx.oppBestReplyMove != null && ctx.cpLoss >= 85) {
            val oppReplyPiece = ctx.afterBoard.pieceAt(ctx.oppBestReplyMove.from)
            if (oppReplyPiece?.type == PieceType.QUEEN && ctx.oppBestReplyMove.to == ctx.destSq) {
                return AdvancedDetectionHit(
                    MistakeCategory.BAD_QUEEN_TRADE,
                    "${ctx.moveSan} ile kötü zamanlı vezir değişimi teklif ettin; rakip vezirleri değişip üstünlük alıyor."
                )
            }
        }
        // Refused an engine-recommended queen trade
        val best = ctx.bestMoveObj
        if (best != null && ctx.cpLoss >= 85) {
            val bmPiece = ctx.beforeBoard.pieceAt(best.from)
            val bmTarget = ctx.beforeBoard.pieceAt(best.to)
            if (bmPiece?.type == PieceType.QUEEN && bmTarget?.type == PieceType.QUEEN && ctx.movedPiece?.type != PieceType.QUEEN) {
                val hint = ctx.bestSan ?: best.toUci()
                return AdvancedDetectionHit(
                    MistakeCategory.BAD_QUEEN_TRADE,
                    "Baskıyı azaltacak veya kazancı sabitleyecek $hint vezir değişimini reddettin."
                )
            }
        }
        return null
    }

    // 19. Gave Up Bishop Pair unnecessarily
    fun detectGaveUpBishopPair(ctx: MistakeDetectionContext): AdvancedDetectionHit? {
        if (ctx.movedPiece?.type != PieceType.BISHOP || ctx.capturedPiece?.type != PieceType.KNIGHT) return null
        val dest = ctx.destSq ?: return null
        if (ctx.cpLoss < 55) return null
        val hadPairBefore = hasBishopPair(ctx.beforeBoard, ctx.mover)
        val oppWillRecapture = MistakeCategorizer.listAttackersPublic(ctx.afterBoard, dest, ctx.opp).isNotEmpty()
        if (hadPairBefore && oppWillRecapture) {
            val hint = ctx.bestSan?.let { " ($it yerine)" } ?: ""
            return AdvancedDetectionHit(
                MistakeCategory.GAVE_UP_BISHOP_PAIR,
                "Somut kazanç olmadan fil çiftini ata değişerek uzun vadeli avantajını verdin$hint."
            )
        }
        return null
    }

    // 4. Zwischenzug (In-Between Move) Missed
    fun detectZwischenzugMissed(ctx: MistakeDetectionContext): AdvancedDetectionHit? {
        val best = ctx.bestMoveObj ?: return null
        val dest = ctx.destSq ?: return null
        if (ctx.capturedPiece == null || ctx.cpLoss < 90) return null
        // Player recaptured automatically (especially on the exact square opponent just moved to),
        // while engine's best move was a check or tactical capture on a DIFFERENT square!
        val recapturedPrevOppSquare = ctx.prevOppMove?.to == dest
        if (!recapturedPrevOppSquare && ctx.capturedPiece.type.materialValue < 3) return null
        if (best.to == dest) return null

        val bestIsCheck = ctx.bestSan?.contains("+") == true || ctx.bestSan?.contains("#") == true
        val bestTarget = ctx.beforeBoard.pieceAt(best.to)
        val bestIsHigherValueCounterCapture = bestTarget != null &&
            bestTarget.color == ctx.opp &&
            bestTarget.type.materialValue >= ctx.capturedPiece.type.materialValue

        if (bestIsCheck || bestIsHigherValueCounterCapture) {
            val hint = ctx.bestSan ?: best.toUci()
            return AdvancedDetectionHit(
                MistakeCategory.ZWISCHENZUG_MISSED,
                "Otomatik geri alış (${ctx.moveSan}) yerine ara hamle ($hint) oynama fırsatını kaçırdın."
            )
        }
        return null
    }

    // 5. Trapped Piece (minor/major piece left with 0 safe legal escape squares)
    fun detectTrappedPiece(ctx: MistakeDetectionContext): AdvancedDetectionHit? {
        if (ctx.cpLoss < 120) return null
        // Build a synthetic board with mover's turn to inspect escape squares of our own pieces on afterBoard
        val moverTurnAfter = ctx.afterBoard.copy(sideToMove = ctx.mover)
        val legalOwnMoves = ChessRulesEngine.generateLegalMoves(moverTurnAfter)
        val movesByFrom = legalOwnMoves.groupBy { it.from }

        // Prioritize the piece we just moved, then any other trapped valuable piece that got attacked
        val checkSquares = buildList {
            if (ctx.destSq != null && ctx.movedPiece != null && ctx.movedPiece.type.materialValue >= 3) {
                add(ctx.destSq to ctx.movedPiece)
            }
            for (r in 0..7) {
                for (f in 0..7) {
                    val sq = Square(f, r)
                    if (sq == ctx.destSq) continue
                    val p = ctx.afterBoard.pieceAt(sq) ?: continue
                    if (p.color == ctx.mover && p.type.materialValue >= 3) add(sq to p)
                }
            }
        }

        for ((sq, piece) in checkSquares) {
            val oppAttackersNow = MistakeCategorizer.listAttackersPublic(ctx.afterBoard, sq, ctx.opp)
            val threatenedByReply = ctx.oppBestReplyMove != null && run {
                val afterOpp = ChessRulesEngine.applyMove(ctx.afterBoard, ctx.oppBestReplyMove)
                afterOpp != null && MistakeCategorizer.listAttackersPublic(afterOpp, sq, ctx.opp).isNotEmpty()
            }
            if (oppAttackersNow.isEmpty() && !threatenedByReply) continue

            // Check if piece is already simply hanging for free on destSq (let HANGING_PIECE catch obvious drop onto undefended square)
            if (sq == ctx.destSq && oppAttackersNow.isNotEmpty() && MistakeCategorizer.listAttackersPublic(ctx.afterBoard, sq, ctx.mover).isEmpty()) {
                continue
            }

            val escapeMoves = movesByFrom[sq].orEmpty()
            val hasSafeEscape = escapeMoves.any { em ->
                val targetCap = ctx.afterBoard.pieceAt(em.to)
                if (targetCap != null && targetCap.type.materialValue >= piece.type.materialValue) return@any true
                val nextB = ChessRulesEngine.applyMove(moverTurnAfter, em) ?: return@any false
                val oppAtt = MistakeCategorizer.listAttackersPublic(nextB, em.to, ctx.opp)
                if (oppAtt.isEmpty()) return@any true
                val ownDef = MistakeCategorizer.listAttackersPublic(nextB, em.to, ctx.mover)
                val lowOpp = oppAtt.minOfOrNull { it.second.type.materialValue } ?: 99
                ownDef.isNotEmpty() && lowOpp >= piece.type.materialValue
            }

            if (!hasSafeEscape && escapeMoves.size <= 4) {
                return AdvancedDetectionHit(
                    MistakeCategory.TRAPPED_PIECE,
                    "${sq.toAlgebraic()} karesindeki ${piece.type.turkishName} taşının güvenli kaçış karesi kalmadı ve sıkıştı."
                )
            }
        }
        return null
    }

    // 2. Discovered Attack / Discovered Check Blindness
    fun detectDiscoveredAttack(ctx: MistakeDetectionContext): AdvancedDetectionHit? {
        // Case A: Opponent's best reply uncovers a slider attacking our King or valuable piece
        val oppReply = ctx.oppBestReplyMove
        if (oppReply != null && ctx.cpLoss >= 95) {
            val hit = checkDiscoveredLine(ctx.afterBoard, oppReply, attackerColor = ctx.opp, defenderColor = ctx.mover)
            if (hit != null) {
                val replyLabel = ctx.oppReplySan ?: oppReply.toUci()
                return AdvancedDetectionHit(
                    MistakeCategory.DISCOVERED_ATTACK_BLINDNESS,
                    "Rakibin $replyLabel hamlesiyle açılan ${hit.first} saldırısını (${hit.second}) gözden kaçırdın."
                )
            }
        }
        // Case B: Our missed engine bestMove would have delivered a discovered check/attack!
        val best = ctx.bestMoveObj
        if (best != null && ctx.cpLoss >= 100) {
            val hit = checkDiscoveredLine(ctx.beforeBoard, best, attackerColor = ctx.mover, defenderColor = ctx.opp)
            if (hit != null) {
                val bestLabel = ctx.bestSan ?: best.toUci()
                return AdvancedDetectionHit(
                    MistakeCategory.DISCOVERED_ATTACK_BLINDNESS,
                    "$bestLabel ile açarak ${hit.first} saldırısı (${hit.second}) yapma fırsatını kaçırdın."
                )
            }
        }
        return null
    }

    // 3. Overloaded Piece / Deflection
    fun detectOverloadedOrDeflection(ctx: MistakeDetectionContext): AdvancedDetectionHit? {
        // Case A: The piece we just moved was defending 2+ attacked friendly targets -> moving it overloaded/abandoned one
        if (ctx.fromSq != null && ctx.movedPiece != null && ctx.cpLoss >= 100) {
            val defendedBefore = findDefendedAttackedTargets(ctx.beforeBoard, ctx.fromSq, ctx.movedPiece, ctx.mover)
            if (defendedBefore.size >= 2) {
                val names = defendedBefore.take(2).joinToString(" ve ") { it.second.type.turkishName }
                return AdvancedDetectionHit(
                    MistakeCategory.OVERLOADED_DEFLECTION,
                    "${ctx.movedPiece.type.turkishName} taşın ($names) arasında aşırı yüklenmişti; yerinden oynayınca savunma çöktü."
                )
            }
        }
        // Case B: Our missed best move attacked/captured a piece that was overloaded defending 2+ opponent targets
        val best = ctx.bestMoveObj
        if (best != null && ctx.cpLoss >= 100) {
            val targetSq = best.to
            val oppPiece = ctx.beforeBoard.pieceAt(targetSq)
            if (oppPiece != null && oppPiece.color == ctx.opp) {
                val oppDefended = findDefendedAttackedTargets(ctx.beforeBoard, targetSq, oppPiece, ctx.opp)
                if (oppDefended.size >= 2) {
                    val hint = ctx.bestSan ?: best.toUci()
                    return AdvancedDetectionHit(
                        MistakeCategory.OVERLOADED_DEFLECTION,
                        "Rakibin aşırı yüklenmiş ${oppPiece.type.turkishName} taşını $hint ile saptırma fırsatını kaçırdın."
                    )
                }
            }
        }
        return null
    }

    // 6. Removing the Defender
    fun detectRemovingTheDefender(ctx: MistakeDetectionContext): AdvancedDetectionHit? {
        // Case A: Our missed bestMove captured an opponent defender guarding another attacked opponent piece
        val best = ctx.bestMoveObj
        if (best != null && ctx.cpLoss >= 95) {
            val capPiece = ctx.beforeBoard.pieceAt(best.to)
            if (capPiece != null && capPiece.color == ctx.opp && capPiece.type.materialValue >= 3) {
                val guarded = findDefendedAttackedTargets(ctx.beforeBoard, best.to, capPiece, ctx.opp)
                    .firstOrNull { it.second.type.materialValue >= 3 }
                if (guarded != null) {
                    val hint = ctx.bestSan ?: best.toUci()
                    return AdvancedDetectionHit(
                        MistakeCategory.REMOVING_THE_DEFENDER,
                        "${guarded.first.toAlgebraic()} karesindeki ${guarded.second.type.turkishName} taşını koruyan savunucuyu $hint ile yok etmeyi kaçırdın."
                    )
                }
            }
        }
        // Case B: Opponent's best reply captures our defender guarding another attacked friendly valuable piece
        val oppReply = ctx.oppBestReplyMove
        if (oppReply != null && ctx.cpLoss >= 100) {
            val ourCap = ctx.afterBoard.pieceAt(oppReply.to)
            if (ourCap != null && ourCap.color == ctx.mover && ourCap.type.materialValue >= 3) {
                val guarded = findDefendedAttackedTargets(ctx.afterBoard, oppReply.to, ourCap, ctx.mover)
                    .firstOrNull { it.second.type.materialValue >= 3 }
                if (guarded != null) {
                    val replyLabel = ctx.oppReplySan ?: oppReply.toUci()
                    return AdvancedDetectionHit(
                        MistakeCategory.REMOVING_THE_DEFENDER,
                        "Rakip $replyLabel ile ${guarded.first.toAlgebraic()} karesindeki ${guarded.second.type.turkishName} taşının koruyucusunu ortadan kaldırıyor."
                    )
                }
            }
        }
        return null
    }

    // 17. Tunnel Vision (Opposite Wing Blindness)
    fun detectTunnelVisionOppositeWing(ctx: MistakeDetectionContext): AdvancedDetectionHit? {
        val dest = ctx.destSq ?: return null
        val oppReply = ctx.oppBestReplyMove ?: return null
        if (ctx.cpLoss < 130) return null

        val playedQueenside = dest.file <= 2
        val playedKingside = dest.file >= 5
        val oppHitsKingside = oppReply.to.file >= 5
        val oppHitsQueenside = oppReply.to.file <= 2
        val farApart = abs(dest.file - oppReply.to.file) >= 4

        if (farApart && ((playedQueenside && oppHitsKingside) || (playedKingside && oppHitsQueenside))) {
            val ourWing = if (playedQueenside) "vezir kanadına" else "şah kanadına"
            val oppWing = if (oppHitsKingside) "şah kanadındaki" else "vezir kanadındaki"
            val replyLabel = ctx.oppReplySan ?: oppReply.toUci()
            return AdvancedDetectionHit(
                MistakeCategory.TUNNEL_VISION_OPPOSITE_WING,
                "Tünel görüşü: $ourWing odaklanırken $oppWing $replyLabel tehdidini gözden kaçırdın."
            )
        }
        return null
    }

    // 20. Kingside Pawn Weakening (pushing f/g/h shield pawns in front of king)
    fun detectKingsidePawnWeakening(ctx: MistakeDetectionContext): AdvancedDetectionHit? {
        if (ctx.phase == GamePhase.ENDGAME || ctx.cpLoss < 55) return null
        if (ctx.movedPiece?.type != PieceType.PAWN || ctx.fromSq == null) return null
        val ownKing = ChessRulesEngine.findKing(ctx.beforeBoard, ctx.mover) ?: return null
        val shieldRank = if (ctx.mover == PieceColor.WHITE) 1 else 6
        if (ctx.fromSq.rank != shieldRank) return null

        val kingCastledKingside = (ctx.mover == PieceColor.WHITE && ownKing.rank == 0 && ownKing.file >= 5) ||
            (ctx.mover == PieceColor.BLACK && ownKing.rank == 7 && ownKing.file >= 5)
        val kingCastledQueenside = (ctx.mover == PieceColor.WHITE && ownKing.rank == 0 && ownKing.file <= 2) ||
            (ctx.mover == PieceColor.BLACK && ownKing.rank == 7 && ownKing.file <= 2)
        val uncastledKingsidePawn = ctx.fromSq.file in 5..7 &&
            ((ctx.mover == PieceColor.WHITE && ctx.beforeBoard.castling.contains('K')) ||
                (ctx.mover == PieceColor.BLACK && ctx.beforeBoard.castling.contains('k')))

        val weakenedShield = (kingCastledKingside && ctx.fromSq.file in 5..7) ||
            (kingCastledQueenside && ctx.fromSq.file in 0..2) ||
            (uncastledKingsidePawn && (ctx.fromSq.file == 5 || ctx.fromSq.file == 6))

        if (weakenedShield) {
            return AdvancedDetectionHit(
                MistakeCategory.KINGSIDE_PAWN_WEAKENING,
                "Şah kanadındaki ${ctx.fromSq.toAlgebraic()} piyonunu erken sürerek şahının önünde kalıcı zayıf kareler açtın."
            )
        }
        return null
    }

    // 16. Overpressing in Winning Position (avoiding clean simplification when +2.5+ ahead)
    fun detectOverpressingWinningPos(ctx: MistakeDetectionContext): AdvancedDetectionHit? {
        val moverEvalBeforeCp = moverCentipawns(ctx.evalBefore, ctx.mover) ?: return null
        if (moverEvalBeforeCp < 250 || ctx.cpLoss < 120) return null
        val best = ctx.bestMoveObj ?: return null
        val bestWasCapture = ctx.beforeBoard.pieceAt(best.to) != null
        val playedWasNonCapture = ctx.capturedPiece == null
        val evalAfterCp = moverCentipawns(ctx.evalAfter, ctx.mover) ?: return null

        // Threw away a huge chunk of a winning position without taking a clean simplification
        if (playedWasNonCapture && (bestWasCapture || evalAfterCp < moverEvalBeforeCp - 150)) {
            val hint = ctx.bestSan?.let { " ($it ile sadeleştirmek daha sağlamdı)" } ?: ""
            return AdvancedDetectionHit(
                MistakeCategory.OVERPRESSING_WINNING_POS,
                "Açık kazanç konumda (+${MistakeEducationCatalog.formatDecimalTr(moverEvalBeforeCp / 100.0, 1)}) gereksiz risk alarak rakibe karşı şans verdin$hint."
            )
        }
        return null
    }

    // 8. Early Queen Outing (opening ply <= 14)
    fun detectEarlyQueenOuting(ctx: MistakeDetectionContext): AdvancedDetectionHit? {
        if (ctx.phase != GamePhase.OPENING || ctx.ply > 14) return null
        if (ctx.movedPiece?.type == PieceType.QUEEN && ctx.capturedPiece == null) {
            return AdvancedDetectionHit(
                MistakeCategory.EARLY_QUEEN_OUTING,
                "Açılışta veziri (${ctx.moveSan}) çok erken çıkarıp rakibe gelişim temposu verdin."
            )
        }
        // Or queen already out and opponent's reply chases it with a minor piece/pawn
        val oppReply = ctx.oppBestReplyMove
        if (oppReply != null && ctx.cpLoss >= 60) {
            val oppP = ctx.afterBoard.pieceAt(oppReply.from)
            if (oppP != null && oppP.type.materialValue <= 3) {
                val afterOpp = ChessRulesEngine.applyMove(ctx.afterBoard, oppReply)
                val ownQueenSq = findPieceSquare(ctx.afterBoard, ctx.mover, PieceType.QUEEN)
                if (afterOpp != null && ownQueenSq != null && ownQueenSq.rank != (if (ctx.mover == PieceColor.WHITE) 0 else 7)) {
                    val attackers = MistakeCategorizer.listAttackersPublic(afterOpp, ownQueenSq, ctx.opp)
                    if (attackers.any { it.first == oppReply.to }) {
                        return AdvancedDetectionHit(
                            MistakeCategory.EARLY_QUEEN_OUTING,
                            "Erken çıkan vezirin rakibin ${ctx.oppReplySan ?: oppReply.toUci()} hamlesiyle tempo kaybediyor."
                        )
                    }
                }
            }
        }
        return null
    }

    // 7. Opening Repeat Piece (moving the same minor twice before finishing development)
    fun detectOpeningRepeatPiece(ctx: MistakeDetectionContext): AdvancedDetectionHit? {
        if (ctx.phase != GamePhase.OPENING || ctx.ply > 18) return null
        val moved = ctx.movedPiece ?: return null
        val from = ctx.fromSq ?: return null
        if (moved.type != PieceType.KNIGHT && moved.type != PieceType.BISHOP) return null
        val backRank = if (ctx.mover == PieceColor.WHITE) 0 else 7
        if (from.rank == backRank) return null
        val undeveloped = countUndevelopedMinors(ctx.beforeBoard, ctx.mover, backRank)
        if (undeveloped < 2) return null

        // Make sure piece wasn't simply fleeing an immediate attack
        val attackedBefore = MistakeCategorizer.listAttackersPublic(ctx.beforeBoard, from, ctx.opp).isNotEmpty()
        if (attackedBefore) return null

        val movedBefore = ctx.priorMainMoves.isEmpty() ||
            ctx.priorMainMoves.any { it.uci.length >= 4 && it.uci.substring(2, 4) == from.toAlgebraic() }
        if (movedBefore) {
            return AdvancedDetectionHit(
                MistakeCategory.OPENING_REPEAT_PIECE,
                "Diğer hafif taşlar gelişmeden aynı ${moved.type.turkishName} taşını (${ctx.moveSan}) tekrar oynayarak tempo kaybettin."
            )
        }
        return null
    }

    // 10. Center Abandonment (neglecting d4/d5/e4/e5 control in opening/early middlegame)
    fun detectCenterAbandonment(ctx: MistakeDetectionContext): AdvancedDetectionHit? {
        if (ctx.phase == GamePhase.ENDGAME || ctx.ply > 24 || ctx.cpLoss < 55) return null
        val dest = ctx.destSq ?: return null
        val best = ctx.bestMoveObj ?: return null
        val bestTargetsCenter = best.to in CENTER_SQUARES
        val playedOnEdge = dest.file <= 1 || dest.file >= 6
        val retreatedFromCenter = ctx.fromSq != null && ctx.fromSq in EXTENDED_CENTER && dest !in EXTENDED_CENTER

        if (bestTargetsCenter && (playedOnEdge || retreatedFromCenter || (ctx.movedPiece?.type == PieceType.PAWN && dest.file !in 2..5))) {
            val hint = ctx.bestSan ?: best.toUci()
            return AdvancedDetectionHit(
                MistakeCategory.CENTER_ABANDONMENT,
                "Merkez mücadelesini ($hint) bırakıp kenara/pasif kareye (${ctx.moveSan}) yöneldin."
            )
        }
        return null
    }

    // 13. Passed Pawn Oversight (missing a passed-pawn push or failing to stop opponent's passed pawn)
    fun detectPassedPawnOversight(ctx: MistakeDetectionContext): AdvancedDetectionHit? {
        if (ctx.cpLoss < 65) return null
        val best = ctx.bestMoveObj
        if (best != null) {
            val bestPiece = ctx.beforeBoard.pieceAt(best.from)
            if (bestPiece?.type == PieceType.PAWN && isPassedPawn(ctx.beforeBoard, best.from, ctx.mover)) {
                val hint = ctx.bestSan ?: best.toUci()
                return AdvancedDetectionHit(
                    MistakeCategory.PASSED_PAWN_OVERSIGHT,
                    "Geçer piyonunu $hint ile ilerletme fırsatını geciktirdin."
                )
            }
        }
        val oppReply = ctx.oppBestReplyMove
        if (oppReply != null && ctx.cpLoss >= 75) {
            val oppPiece = ctx.afterBoard.pieceAt(oppReply.from)
            if (oppPiece?.type == PieceType.PAWN && isPassedPawn(ctx.afterBoard, oppReply.from, ctx.opp)) {
                val replyHint = ctx.oppReplySan ?: oppReply.toUci()
                return AdvancedDetectionHit(
                    MistakeCategory.PASSED_PAWN_OVERSIGHT,
                    "Rakibin geçer piyonunu durduramadın; $replyHint ile tehlikeli biçimde ilerliyor."
                )
            }
        }
        return null
    }

    // 14. Passive Endgame King
    fun detectPassiveEndgameKing(ctx: MistakeDetectionContext): AdvancedDetectionHit? {
        if (ctx.phase != GamePhase.ENDGAME || ctx.cpLoss < 55) return null
        val best = ctx.bestMoveObj
        if (ctx.movedPiece?.type == PieceType.KING && ctx.fromSq != null && ctx.destSq != null) {
            val distBefore = abs(ctx.fromSq.file - 3.5) + abs(ctx.fromSq.rank - 3.5)
            val distAfter = abs(ctx.destSq.file - 3.5) + abs(ctx.destSq.rank - 3.5)
            if (distAfter > distBefore + 0.4) {
                val hint = ctx.bestSan?.let { " ($it daha aktifti)" } ?: ""
                return AdvancedDetectionHit(
                    MistakeCategory.PASSIVE_ENDGAME_KING,
                    "Oyun sonunda şahını merkezden uzaklaştırıp pasif bıraktın$hint."
                )
            }
        }
        if (best != null) {
            val bestPiece = ctx.beforeBoard.pieceAt(best.from)
            val kingSq = ChessRulesEngine.findKing(ctx.beforeBoard, ctx.mover)
            if (bestPiece?.type == PieceType.KING && kingSq != null && ctx.movedPiece?.type != PieceType.KING) {
                val distBefore = abs(kingSq.file - 3.5) + abs(kingSq.rank - 3.5)
                val distBest = abs(best.to.file - 3.5) + abs(best.to.rank - 3.5)
                if (distBest < distBefore - 0.4) {
                    val hint = ctx.bestSan ?: best.toUci()
                    return AdvancedDetectionHit(
                        MistakeCategory.PASSIVE_ENDGAME_KING,
                        "Oyun sonunda şahını $hint ile merkeze yürütmek yerine pasif bıraktın."
                    )
                }
            }
        }
        return null
    }

    // 12. Open File / 7th Rank Neglect
    fun detectOpenFileOrSeventhRank(ctx: MistakeDetectionContext): AdvancedDetectionHit? {
        if (ctx.phase == GamePhase.OPENING || ctx.cpLoss < 60) return null
        val seventhRankForUs = if (ctx.mover == PieceColor.WHITE) 6 else 1
        val seventhRankForOpp = if (ctx.mover == PieceColor.WHITE) 1 else 6

        val best = ctx.bestMoveObj
        if (best != null) {
            val bestPiece = ctx.beforeBoard.pieceAt(best.from)
            if (bestPiece?.type == PieceType.ROOK) {
                val bestEntersSeventh = best.to.rank == seventhRankForUs
                val bestTakesOpenFile = isOpenOrHalfOpenFile(ctx.beforeBoard, best.to.file, ctx.mover) &&
                    !isOpenOrHalfOpenFile(ctx.beforeBoard, best.from.file, ctx.mover)
                if (bestEntersSeventh || bestTakesOpenFile) {
                    val hint = ctx.bestSan ?: best.toUci()
                    val reason = if (bestEntersSeventh) "7. yataya ($hint) sızma" else "açık hattı ($hint) ele geçirme"
                    return AdvancedDetectionHit(
                        MistakeCategory.OPEN_FILE_SEVENTH_RANK,
                        "Kalenle $reason fırsatını kaçırdın."
                    )
                }
            }
        }
        val oppReply = ctx.oppBestReplyMove
        if (oppReply != null && ctx.cpLoss >= 80) {
            val oppP = ctx.afterBoard.pieceAt(oppReply.from)
            if (oppP?.type == PieceType.ROOK && oppReply.to.rank == seventhRankForOpp) {
                val replyHint = ctx.oppReplySan ?: oppReply.toUci()
                return AdvancedDetectionHit(
                    MistakeCategory.OPEN_FILE_SEVENTH_RANK,
                    "Rakip kalenin $replyHint ile 7. yatayına/2. yatayına girmesine izin verdin."
                )
            }
        }
        return null
    }

    // 11. Bad Bishop / Locked Piece
    fun detectBadBishopLocked(ctx: MistakeDetectionContext): AdvancedDetectionHit? {
        if (ctx.phase == GamePhase.OPENING || ctx.cpLoss < 55) return null
        val relevantMove = ctx.movedPiece?.type == PieceType.PAWN || ctx.movedPiece?.type == PieceType.BISHOP
        if (!relevantMove) return null
        val moverTurnAfter = ctx.afterBoard.copy(sideToMove = ctx.mover)
        val legalOwnMoves = ChessRulesEngine.generateLegalMoves(moverTurnAfter)

        for (r in 0..7) {
            for (f in 0..7) {
                val bSq = Square(f, r)
                val p = ctx.afterBoard.pieceAt(f, r) ?: continue
                if (p.color != ctx.mover || p.type != PieceType.BISHOP) continue
                val bishopColorLight = (f + r) % 2 == 1
                var sameColorOwnPawns = 0
                for (pr in 0..7) {
                    for (pf in 0..7) {
                        val pawn = ctx.afterBoard.pieceAt(pf, pr)
                        if (pawn != null && pawn.color == ctx.mover && pawn.type == PieceType.PAWN) {
                            if (((pf + pr) % 2 == 1) == bishopColorLight) sameColorOwnPawns++
                        }
                    }
                }
                val bishopMoves = legalOwnMoves.count { it.from == bSq }
                if (sameColorOwnPawns >= 4 && bishopMoves <= 2) {
                    return AdvancedDetectionHit(
                        MistakeCategory.BAD_BISHOP_LOCKED,
                        "${bSq.toAlgebraic()} karesindeki filin kendi piyon zincirine kilitlendi (sadece $bishopMoves kare)."
                    )
                }
            }
        }
        return null
    }

    // ─────────────────────────── Helper Utilities ───────────────────────────

    private fun moverCentipawns(eval: Evaluation?, mover: PieceColor): Int? {
        val cp = eval?.cp ?: return null
        return if (mover == PieceColor.WHITE) cp else -cp
    }

    private fun hasHeavyPiece(board: BoardState, color: PieceColor): Boolean {
        for (r in 0..7) {
            for (f in 0..7) {
                val p = board.pieceAt(f, r) ?: continue
                if (p.color == color && (p.type == PieceType.ROOK || p.type == PieceType.QUEEN)) return true
            }
        }
        return false
    }

    private fun hasBishopPair(board: BoardState, color: PieceColor): Boolean {
        var light = false
        var dark = false
        for (r in 0..7) {
            for (f in 0..7) {
                val p = board.pieceAt(f, r) ?: continue
                if (p.color == color && p.type == PieceType.BISHOP) {
                    if ((f + r) % 2 == 1) light = true else dark = true
                }
            }
        }
        return light && dark
    }

    private fun findPieceSquare(board: BoardState, color: PieceColor, type: PieceType): Square? {
        for (r in 0..7) {
            for (f in 0..7) {
                val p = board.pieceAt(f, r)
                if (p != null && p.color == color && p.type == type) return Square(f, r)
            }
        }
        return null
    }

    private fun countUndevelopedMinors(board: BoardState, color: PieceColor, backRank: Int): Int =
        MistakeBoardGeometry.countUndevelopedMinors(board, color, backRank)

    private fun isPassedPawn(board: BoardState, sq: Square, color: PieceColor): Boolean {
        val opp = color.opposite()
        val aheadRange = if (color == PieceColor.WHITE) (sq.rank + 1)..7 else 0 until sq.rank
        for (f in (sq.file - 1).coerceAtLeast(0)..(sq.file + 1).coerceAtMost(7)) {
            for (r in aheadRange) {
                val p = board.pieceAt(f, r)
                if (p != null && p.color == opp && p.type == PieceType.PAWN) return false
            }
        }
        return true
    }

    private fun isOpenOrHalfOpenFile(board: BoardState, file: Int, color: PieceColor): Boolean {
        for (r in 0..7) {
            val p = board.pieceAt(file, r)
            if (p != null && p.color == color && p.type == PieceType.PAWN) return false
        }
        return true
    }

    /**
     * Checks if applying [move] by [attackerColor] uncovers an existing friendly slider (Rook/Bishop/Queen
     * behind [move.from]) so it now newly attacks [defenderColor]'s King or a valuable/undefended piece.
     */
    private fun checkDiscoveredLine(
        boardBefore: BoardState,
        move: ChessMove,
        attackerColor: PieceColor,
        defenderColor: PieceColor
    ): Pair<String, String>? {
        val boardAfter = ChessRulesEngine.applyMove(boardBefore, move) ?: return null
        val dfs = MistakeBoardGeometry.QUEEN_DF
        val drs = MistakeBoardGeometry.QUEEN_DR
        val from = move.from

        for (i in 0 until 8) {
            val df = dfs[i]
            val dr = drs[i]
            val isDiag = df != 0 && dr != 0
            // Walk backward from `move.from` to see if an existing friendly slider sits behind it
            var bf = from.file - df
            var br = from.rank - dr
            var sliderPiece: Piece? = null
            while (bf in 0..7 && br in 0..7) {
                val p = boardBefore.pieceAt(bf, br)
                if (p != null) {
                    val matches = p.color == attackerColor && (
                        p.type == PieceType.QUEEN ||
                            (isDiag && p.type == PieceType.BISHOP) ||
                            (!isDiag && p.type == PieceType.ROOK)
                        )
                    if (matches) sliderPiece = p
                    break
                }
                bf -= df
                br -= dr
            }
            if (sliderPiece == null) continue

            // Now walk forward from `move.from` on `boardAfter` to see what the uncovered slider hits!
            var ff = from.file + df
            var fr = from.rank + dr
            while (ff in 0..7 && fr in 0..7) {
                val sq = Square(ff, fr)
                val target = boardAfter.pieceAt(sq)
                if (target != null) {
                    if (target.color == defenderColor) {
                        if (target.type == PieceType.KING) {
                            return sliderPiece.type.turkishName to "açarak şah"
                        }
                        if (target.type.materialValue >= 3) {
                            val defenders = MistakeCategorizer.listAttackersPublic(boardAfter, sq, defenderColor)
                            if (defenders.isEmpty() || target.type.materialValue > sliderPiece.type.materialValue) {
                                return sliderPiece.type.turkishName to "${sq.toAlgebraic()} ${target.type.turkishName}"
                            }
                        }
                    }
                    break
                }
                ff += df
                fr += dr
            }
        }
        return null
    }

    /**
     * Lists friendly pieces on [board] that [defenderPiece] at [defenderSq] is defending
     * while those pieces are actively attacked by the opponent.
     */
    private fun findDefendedAttackedTargets(
        board: BoardState,
        defenderSq: Square,
        defenderPiece: Piece,
        color: PieceColor
    ): List<Pair<Square, Piece>> {
        val opp = color.opposite()
        val attacked = MistakeCategorizer.attackedSquaresPublic(board, defenderSq, defenderPiece)
        val out = ArrayList<Pair<Square, Piece>>(3)
        for (sq in attacked) {
            val target = board.pieceAt(sq) ?: continue
            if (target.color != color || target.type == PieceType.KING) continue
            val oppAtt = MistakeCategorizer.listAttackersPublic(board, sq, opp)
            if (oppAtt.isNotEmpty()) {
                out.add(sq to target)
            }
        }
        return out
    }
}
