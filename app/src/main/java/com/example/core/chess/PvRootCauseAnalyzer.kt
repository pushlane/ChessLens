package com.example.core.chess

import androidx.compose.runtime.Immutable
import kotlin.math.abs

/**
 * Module 2: Refutation-PV Root Cause Diagnosis & Human Findability Filter.
 *
 * Instead of guessing mistake categories solely from static single-board heuristics,
 * this analyzer simulates the first **3–5 plies** of Stockfish's refutation PV on
 * `ChessRulesEngine` (plus 1–3 plies of the player's missed best PV) to verify:
 *  1. **Askıda Taş / Taş Bırakma (`HANGING_PIECE`)** — opponent wins undefended/under-defended piece in 1–2 plies.
 *  2. **Taktik Körlük (`TACTICAL_FORK_PIN` / `DISCOVERED_ATTACK_BLINDNESS` / `BACK_RANK_WEAKNESS` / `REMOVING_THE_DEFENDER`)** —
 *     opponent PV executes fork/double-attack, pin/skewer, discovered attack, back-rank mate/threat, or defender capture in 3–5 plies.
 *  3. **Şah Güvenliği İhlali (`KING_SAFETY` / `MATE_OVERSIGHT`)** — opponent PV shatters king pawn shield or chains checks/mate net.
 *  4. **Fırsat Kaçırma (`MISSED_FREE_PIECE`)** — player's own 1–3 ply best PV won material or forced mate.
 *  5. **Konumsal / Stratejik Hata (`PASSIVE_POSITIONAL` / `PAWN_STRUCTURE`)** — refutation PV wins 0 material yet dominates key squares/mobility.
 */
object PvRootCauseAnalyzer {

    @Immutable
    data class PvDiagnosisResult(
        val category: MistakeCategory,
        val subTypeLabelTr: String,
        val detailReasonTr: String,
        val pvPliesSimulated: Int,
        val netMaterialLostByMover: Int,
        val humanFindabilityScore: Int,
        val isEngineOnlyMiss: Boolean
    )

    private data class SimStep(
        val plyOffset: Int, // 1 = opponent reply, 2 = mover response, 3 = opponent follow-up...
        val move: ChessMove,
        val san: String,
        val moverColor: PieceColor,
        val boardBefore: BoardState,
        val boardAfter: BoardState,
        val movedPiece: Piece,
        val capturedPiece: Piece?,
        val isCheck: Boolean,
        val isCheckmate: Boolean
    )

    /**
     * Simulates up to 5 plies of [refutationPvUci] starting from [afterBoard] (opponent to move)
     * and up to 3 plies of [missedBestPvUci] starting from [beforeBoard] (mover to move).
     * Returns `null` only when no PV is available so `MistakeCategorizer` falls back gracefully.
     */
    fun diagnoseFromPv(
        beforeBoard: BoardState,
        afterBoard: BoardState,
        mover: PieceColor,
        playedSan: String,
        bestSan: String?,
        refutationPvUci: List<String>,
        missedBestPvUci: List<String>,
        cpLoss: Int,
        winDropPct: Double,
        isOnlyMoveMiss: Boolean = false,
        isConceptualError: Boolean = false,
        onnxHumanFindabilityScore: Int? = null
    ): PvDiagnosisResult? {
        if (cpLoss < 40 && winDropPct < 4.5 && !isOnlyMoveMiss && !isConceptualError) return null
        val opp = mover.opposite()
        val refSteps = simulatePv(afterBoard, refutationPvUci, maxPlies = 5)
        val bestSteps = simulatePv(beforeBoard, missedBestPvUci, maxPlies = 3)
        if (refSteps.isEmpty() && bestSteps.isEmpty()) return null

        val matAfterMove = materialBalance(afterBoard, mover)
        val matEndOfRef = refSteps.lastOrNull()?.boardAfter?.let { materialBalance(it, mover) } ?: matAfterMove
        val netMatLostInRef = (matAfterMove - matEndOfRef).coerceAtLeast(0)

        val matBeforeMove = materialBalance(beforeBoard, mover)
        val matEndOfBest = bestSteps.lastOrNull()?.boardAfter?.let { materialBalance(it, mover) } ?: matBeforeMove
        val netMatGainedInBest = (matEndOfBest - matBeforeMove).coerceAtLeast(0)

        val pvSummarySan = refSteps.take(4).joinToString(" ") { it.san }
        val humanScore = computeFindability(
            onnxScore = onnxHumanFindabilityScore,
            refSteps = refSteps,
            bestSteps = bestSteps,
            netMatLostInRef = netMatLostInRef,
            netMatGainedInBest = netMatGainedInBest,
            isOnlyMoveMiss = isOnlyMoveMiss,
            isConceptualError = isConceptualError
        )
        val engineOnly = humanScore < 35

        // ── 1) Forced Checkmate / Back-Rank / King Safety Shatter in Refutation PV ──
        val oppCheckmateStep = refSteps.firstOrNull { it.moverColor == opp && it.isCheckmate }
        val oppCheckCount = refSteps.count { it.moverColor == opp && it.isCheck }
        val kingBefore = ChessRulesEngine.findKing(afterBoard, mover)
        val shieldBefore = kingBefore?.let { countKingShieldPawns(afterBoard, mover, it) } ?: 0
        val shieldAfter = refSteps.lastOrNull()?.boardAfter?.let { endB ->
            ChessRulesEngine.findKing(endB, mover)?.let { countKingShieldPawns(endB, mover, it) }
        } ?: shieldBefore
        val shieldBroken = shieldBefore >= 2 && shieldAfter < shieldBefore

        if (oppCheckmateStep != null) {
            val backRank = isBackRankMateStep(oppCheckmateStep, mover)
            return PvDiagnosisResult(
                category = if (backRank) MistakeCategory.BACK_RANK_WEAKNESS else MistakeCategory.MATE_OVERSIGHT,
                subTypeLabelTr = if (backRank) "Arka Sıra Mat Ağı" else "Zorunlu Mat Ağı",
                detailReasonTr = if (backRank) {
                    "Çürütme hattı ($pvSummarySan) arka sıra zafiyetinden mat ağı kuruyor."
                } else {
                    "Çürütme hattı ($pvSummarySan) şahına karşı zorunlu mat ağı oluşturuyor."
                },
                pvPliesSimulated = refSteps.size,
                netMaterialLostByMover = netMatLostInRef,
                humanFindabilityScore = maxOf(humanScore, 70),
                isEngineOnlyMiss = false
            )
        }

        if (oppCheckCount >= 2 || (oppCheckCount >= 1 && shieldBroken && cpLoss >= 120)) {
            return PvDiagnosisResult(
                category = MistakeCategory.KING_SAFETY,
                subTypeLabelTr = "Şah Güvenliği İhlali (PV)",
                detailReasonTr = "Rakibin çürütme hattı ($pvSummarySan) şah kanadı korumasını kırarak keskin şah saldırısı başlatıyor.",
                pvPliesSimulated = refSteps.size,
                netMaterialLostByMover = netMatLostInRef,
                humanFindabilityScore = humanScore,
                isEngineOnlyMiss = engineOnly
            )
        }

        // ── 2) Immediate Hanging Piece / En Prise in 1–2 plies of Refutation PV ──
        val firstOppStep = refSteps.firstOrNull { it.moverColor == opp }
        if (firstOppStep != null && firstOppStep.capturedPiece != null && netMatLostInRef >= 1) {
            val captured = firstOppStep.capturedPiece
            val defenders = countAttackers(firstOppStep.boardBefore, firstOppStep.move.to, mover)
            val isFreeOrUnderDefended = defenders == 0 ||
                captured.type.materialValue > firstOppStep.movedPiece.type.materialValue ||
                netMatLostInRef >= 3
            if (isFreeOrUnderDefended && (captured.type.materialValue >= 3 || netMatLostInRef >= 1)) {
                return PvDiagnosisResult(
                    category = MistakeCategory.HANGING_PIECE,
                    subTypeLabelTr = "Askıda Taş / Taş Bırakma (PV)",
                    detailReasonTr = "Çürütme hattında rakip ${firstOppStep.san} ile ${firstOppStep.move.to.toAlgebraic()} karesindeki ${captured.type.turkishName} taşını doğrudan kazanıyor ($pvSummarySan).",
                    pvPliesSimulated = refSteps.size,
                    netMaterialLostByMover = netMatLostInRef,
                    humanFindabilityScore = maxOf(humanScore, 80),
                    isEngineOnlyMiss = false
                )
            }
        }

        // ── 3) Tactical Blindness in 3–5 plies of Refutation PV (Fork / Pin / Skewer / Discovered / Defender Removal) ──
        if (refSteps.size >= 2 && (netMatLostInRef >= 2 || cpLoss >= 140)) {
            // 3a) Fork / Double attack by opponent on step 1 or step 3
            for (step in refSteps.filter { it.moverColor == opp }) {
                val forkedTargets = findAttackedValuableTargets(step.boardAfter, step.move.to, mover)
                if (forkedTargets.size >= 2) {
                    val targetNames = forkedTargets.take(2).joinToString(" ve ") { "${it.second.type.turkishName}(${it.first.toAlgebraic()})" }
                    return PvDiagnosisResult(
                        category = MistakeCategory.TACTICAL_FORK_PIN,
                        subTypeLabelTr = "Taktik Körlük • Çatal / Çifte Saldırı",
                        detailReasonTr = "Çürütme hattında ${step.san} hamlesi $targetNames taşlarına çifte saldırı (çatal) kuruyor ($pvSummarySan).",
                        pvPliesSimulated = refSteps.size,
                        netMaterialLostByMover = netMatLostInRef,
                        humanFindabilityScore = humanScore,
                        isEngineOnlyMiss = engineOnly
                    )
                }
                // 3b) Discovered attack / discovered check
                if (isDiscoveredAttackStep(step, mover)) {
                    return PvDiagnosisResult(
                        category = MistakeCategory.DISCOVERED_ATTACK_BLINDNESS,
                        subTypeLabelTr = "Taktik Körlük • Açarak Saldırı",
                        detailReasonTr = "Çürütme hattında ${step.san} hamlesi arkadaki uzun menzilli taşın hattını açarak materyal/tehdit kazanıyor ($pvSummarySan).",
                        pvPliesSimulated = refSteps.size,
                        netMaterialLostByMover = netMatLostInRef,
                        humanFindabilityScore = humanScore,
                        isEngineOnlyMiss = engineOnly
                    )
                }
                // 3c) Pin or Skewer created by sliding piece
                if (isPinOrSkewerStep(step, mover)) {
                    return PvDiagnosisResult(
                        category = MistakeCategory.TACTICAL_FORK_PIN,
                        subTypeLabelTr = "Taktik Körlük • Açmaz / Şiş",
                        detailReasonTr = "Çürütme hattında ${step.san} hamlesi değerli taşlarını aynı hat/çaprazda açmaza veya şişe alıyor ($pvSummarySan).",
                        pvPliesSimulated = refSteps.size,
                        netMaterialLostByMover = netMatLostInRef,
                        humanFindabilityScore = humanScore,
                        isEngineOnlyMiss = engineOnly
                    )
                }
            }

            // 3d) Removing the defender (step 1 removes defender, step 3 wins previously protected piece)
            val oppStep1 = refSteps.getOrNull(0)
            val oppStep3 = refSteps.getOrNull(2)
            if (oppStep1 != null && oppStep3 != null && oppStep1.moverColor == opp && oppStep3.moverColor == opp &&
                oppStep1.capturedPiece != null && oppStep3.capturedPiece != null && netMatLostInRef >= 2
            ) {
                return PvDiagnosisResult(
                    category = MistakeCategory.REMOVING_THE_DEFENDER,
                    subTypeLabelTr = "Taktik Körlük • Savunucuyu Yok Etme",
                    detailReasonTr = "Çürütme hattı (${oppStep1.san} ardından ${oppStep3.san}) savunucuyu temizleyerek net materyal kazanıyor ($pvSummarySan).",
                    pvPliesSimulated = refSteps.size,
                    netMaterialLostByMover = netMatLostInRef,
                    humanFindabilityScore = humanScore,
                    isEngineOnlyMiss = engineOnly
                )
            }
        }

        // ── 4) Missed Own 1–3 Ply Winning Tactic or Mate (Fırsat Kaçırma) ──
        val ownMateInBest = bestSteps.any { it.moverColor == mover && it.isCheckmate }
        if (ownMateInBest) {
            val bestPvStr = bestSteps.joinToString(" ") { it.san }
            return PvDiagnosisResult(
                category = MistakeCategory.MATE_OVERSIGHT,
                subTypeLabelTr = "Kaçırılan Mat Fırsatı (PV)",
                detailReasonTr = "$playedSan yerine $bestPvStr ile zorunlu mat fırsatını kaçırdın.",
                pvPliesSimulated = bestSteps.size,
                netMaterialLostByMover = 0,
                humanFindabilityScore = maxOf(humanScore, 75),
                isEngineOnlyMiss = false
            )
        }
        if (netMatGainedInBest >= 2 && netMatLostInRef == 0 && (cpLoss >= 110 || winDropPct >= 10.0)) {
            val bestPvStr = bestSteps.joinToString(" ") { it.san }
            return PvDiagnosisResult(
                category = MistakeCategory.MISSED_FREE_PIECE,
                subTypeLabelTr = "Fırsat Kaçırma (1–3 Hamlelik Kazanç)",
                detailReasonTr = "$playedSan yerine ${bestSan ?: bestPvStr} hattıyla ($bestPvStr) net materyal kazancını kaçırdın.",
                pvPliesSimulated = bestSteps.size,
                netMaterialLostByMover = 0,
                humanFindabilityScore = humanScore,
                isEngineOnlyMiss = engineOnly
            )
        }

        // ── 5) Positional / Strategic Error (PV wins NO material yet dominates key squares/mobility) ──
        if (netMatLostInRef == 0 && refSteps.size >= 2 && (cpLoss >= 75 || winDropPct >= 6.5)) {
            val endBoard = refSteps.last().boardAfter
            val mobilityBefore = ChessRulesEngine.generateLegalMoves(beforeBoard).size
            val endMoverBoard = if (endBoard.sideToMove == mover) endBoard else endBoard.copy(sideToMove = mover)
            val mobilityAfter = ChessRulesEngine.generateLegalMoves(endMoverBoard).size
            val mobilityDrop = mobilityBefore - mobilityAfter
            val oppCenterGain = countCenterControl(endBoard, opp) - countCenterControl(afterBoard, opp)

            val reason = when {
                mobilityDrop >= 6 ->
                    "Çürütme hattı ($pvSummarySan) doğrudan taş almasa da taşlarının hareket alanını ciddi biçimde daraltıp pasifize ediyor."
                oppCenterGain >= 1 ->
                    "Çürütme hattı ($pvSummarySan) materyal yerine kritik merkez karelerini ve açık hatları rakibe teslim ediyor."
                else ->
                    "Çürütme hattı ($pvSummarySan) taş kazanmıyor ancak konumsal baskı ve kare kontrolüyle üstünlüğü rakibe geçiriyor."
            }
            return PvDiagnosisResult(
                category = MistakeCategory.PASSIVE_POSITIONAL,
                subTypeLabelTr = "Konumsal / Stratejik Hata (PV)",
                detailReasonTr = reason,
                pvPliesSimulated = refSteps.size,
                netMaterialLostByMover = 0,
                humanFindabilityScore = humanScore,
                isEngineOnlyMiss = engineOnly
            )
        }

        return null
    }

    private fun computeFindability(
        onnxScore: Int?,
        refSteps: List<SimStep>,
        bestSteps: List<SimStep>,
        netMatLostInRef: Int,
        netMatGainedInBest: Int,
        isOnlyMoveMiss: Boolean,
        isConceptualError: Boolean
    ): Int {
        if (onnxScore != null) return onnxScore.coerceIn(5, 100)
        var score = when {
            isConceptualError -> 88
            isOnlyMoveMiss -> 42
            else -> 68
        }
        val firstRef = refSteps.firstOrNull()
        val firstBest = bestSteps.firstOrNull()
        val immediateTactic = (firstRef?.capturedPiece != null && netMatLostInRef >= 2) ||
            (firstBest?.capturedPiece != null && netMatGainedInBest >= 2) ||
            firstRef?.isCheck == true ||
            firstBest?.isCheck == true

        if (immediateTactic) {
            score += 18
        } else if (refSteps.size >= 4 && netMatLostInRef == 0 && isOnlyMoveMiss) {
            // Deep quiet 4-5+ ply computer-only refutation on an only-move position -> low human findability!
            score -= 22
        } else if (refSteps.size >= 5 && firstRef?.capturedPiece == null) {
            score -= 12
        }
        return score.coerceIn(5, 100)
    }

    private fun simulatePv(startBoard: BoardState, pvUci: List<String>, maxPlies: Int): List<SimStep> {
        if (pvUci.isEmpty()) return emptyList()
        val steps = ArrayList<SimStep>(minOf(pvUci.size, maxPlies))
        var cur = startBoard
        for (i in 0 until minOf(pvUci.size, maxPlies)) {
            val uci = pvUci[i]
            val move = ChessMove.fromUci(uci) ?: break
            val movedPiece = cur.pieceAt(move.from) ?: break
            val captured = cur.pieceAt(move.to) ?: if (movedPiece.type == PieceType.PAWN && move.to == cur.enPassant) {
                Piece(cur.sideToMove.opposite(), PieceType.PAWN)
            } else null
            val san = runCatching { ChessRulesEngine.toSan(cur, move) }.getOrElse { uci }
            val next = ChessRulesEngine.applyMove(cur, move) ?: break
            val oppColor = cur.sideToMove.opposite()
            val inCheck = ChessRulesEngine.isInCheck(next, oppColor)
            val isMate = inCheck && ChessRulesEngine.generateLegalMoves(next).isEmpty()
            steps.add(
                SimStep(
                    plyOffset = i + 1,
                    move = move,
                    san = san,
                    moverColor = cur.sideToMove,
                    boardBefore = cur,
                    boardAfter = next,
                    movedPiece = movedPiece,
                    capturedPiece = captured,
                    isCheck = inCheck,
                    isCheckmate = isMate
                )
            )
            cur = next
        }
        return steps
    }

    private fun materialBalance(board: BoardState, perspective: PieceColor): Int {
        var total = 0
        for (idx in 0 until 64) {
            val p = board.pieceAt(Square.ofIndex(idx)) ?: continue
            if (p.type == PieceType.KING) continue
            val v = p.type.materialValue
            if (p.color == perspective) total += v else total -= v
        }
        return total
    }

    private fun countAttackers(board: BoardState, target: Square, attackerColor: PieceColor): Int =
        MistakeBoardGeometry.countAttackers(board, target, attackerColor)

    private fun findAttackedValuableTargets(
        board: BoardState,
        attackerSq: Square,
        defenderColor: PieceColor
    ): List<Pair<Square, Piece>> {
        val attacker = board.pieceAt(attackerSq) ?: return emptyList()
        val targets = mutableListOf<Pair<Square, Piece>>()
        for (idx in 0 until 64) {
            val sq = Square.ofIndex(idx)
            val p = board.pieceAt(sq) ?: continue
            if (p.color != defenderColor) continue
            if (p.type == PieceType.PAWN) continue
            if (!pieceAttacksSquare(board, attackerSq, attacker, sq)) continue
            val higherValue = p.type == PieceType.KING || p.type.materialValue > attacker.type.materialValue
            val undefended = countAttackers(board, sq, defenderColor) == 0
            if (higherValue || undefended) {
                targets.add(sq to p)
            }
        }
        return targets
    }

    private fun isDiscoveredAttackStep(step: SimStep, defenderColor: PieceColor): Boolean {
        val opp = step.moverColor
        val from = step.move.from
        val kingSq = ChessRulesEngine.findKing(step.boardAfter, defenderColor)
        val dfs = MistakeBoardGeometry.QUEEN_DF
        val drs = MistakeBoardGeometry.QUEEN_DR
        for (i in 0 until 8) {
            val df = dfs[i]
            val dr = drs[i]
            val isDiag = df != 0 && dr != 0
            // Look backwards from `from` for an opp sliding piece
            var f = from.file - df
            var r = from.rank - dr
            var sliderFound = false
            while (f in 0..7 && r in 0..7) {
                val p = step.boardAfter.pieceAt(f, r)
                if (p != null) {
                    if (p.color == opp && (p.type == PieceType.QUEEN || (isDiag && p.type == PieceType.BISHOP) || (!isDiag && p.type == PieceType.ROOK))) {
                        sliderFound = true
                    }
                    break
                }
                f -= df
                r -= dr
            }
            if (!sliderFound) continue

            // Look forwards from `from` for defender King or valuable piece
            f = from.file + df
            r = from.rank + dr
            while (f in 0..7 && r in 0..7) {
                val sq = Square(f, r)
                val p = step.boardAfter.pieceAt(f, r)
                if (p != null) {
                    if (p.color == defenderColor && (sq == kingSq || p.type.materialValue >= 3)) {
                        return true
                    }
                    break
                }
                f += df
                r += dr
            }
        }
        return false
    }

    private fun isPinOrSkewerStep(step: SimStep, defenderColor: PieceColor): Boolean {
        val slider = step.movedPiece
        if (slider.type != PieceType.BISHOP && slider.type != PieceType.ROOK && slider.type != PieceType.QUEEN) return false
        val origin = step.move.to
        val dfs = when (slider.type) {
            PieceType.BISHOP -> MistakeBoardGeometry.BISHOP_DF
            PieceType.ROOK -> MistakeBoardGeometry.ROOK_DF
            else -> MistakeBoardGeometry.QUEEN_DF
        }
        val drs = when (slider.type) {
            PieceType.BISHOP -> MistakeBoardGeometry.BISHOP_DR
            PieceType.ROOK -> MistakeBoardGeometry.ROOK_DR
            else -> MistakeBoardGeometry.QUEEN_DR
        }
        for (i in dfs.indices) {
            val df = dfs[i]
            val dr = drs[i]
            var f = origin.file + df
            var r = origin.rank + dr
            var firstDef: Piece? = null
            while (f in 0..7 && r in 0..7) {
                val p = step.boardAfter.pieceAt(Square(f, r))
                if (p != null) {
                    if (p.color != defenderColor) break
                    if (firstDef == null) {
                        firstDef = p
                    } else {
                        val isPin = firstDef.type != PieceType.PAWN && (p.type == PieceType.KING || p.type.materialValue > firstDef.type.materialValue)
                        val isSkewer = (firstDef.type == PieceType.KING || firstDef.type == PieceType.QUEEN) && p.type.materialValue >= 3
                        if (isPin || isSkewer) return true
                        break
                    }
                }
                f += df
                r += dr
            }
        }
        return false
    }

    private fun isBackRankMateStep(step: SimStep, defenderColor: PieceColor): Boolean {
        val kingSq = ChessRulesEngine.findKing(step.boardAfter, defenderColor) ?: return false
        val backRank = if (defenderColor == PieceColor.WHITE) 0 else 7
        if (kingSq.rank != backRank) return false
        val frontRank = if (defenderColor == PieceColor.WHITE) 1 else 6
        var blockers = 0
        for (df in -1..1) {
            val f = kingSq.file + df
            if (f in 0..7) {
                val p = step.boardAfter.pieceAt(Square(f, frontRank))
                if (p != null && p.color == defenderColor && p.type == PieceType.PAWN) blockers++
            }
        }
        return blockers >= 2
    }

    private fun countKingShieldPawns(board: BoardState, color: PieceColor, kingSq: Square): Int {
        val shieldRank = if (color == PieceColor.WHITE) kingSq.rank + 1 else kingSq.rank - 1
        if (shieldRank !in 0..7) return 0
        var count = 0
        for (df in -1..1) {
            val f = kingSq.file + df
            if (f in 0..7) {
                val p = board.pieceAt(Square(f, shieldRank))
                if (p != null && p.color == color && p.type == PieceType.PAWN) count++
            }
        }
        return count
    }

    private fun countCenterControl(board: BoardState, color: PieceColor): Int {
        val centerSquares = listOf(Square(3, 3), Square(4, 3), Square(3, 4), Square(4, 4))
        return centerSquares.count { sq ->
            val p = board.pieceAt(sq)
            (p != null && p.color == color) || countAttackers(board, sq, color) > 0
        }
    }

    private fun pieceAttacksSquare(board: BoardState, from: Square, piece: Piece, target: Square): Boolean =
        MistakeBoardGeometry.pieceAttacksSquare(board, from, piece, target)
}
