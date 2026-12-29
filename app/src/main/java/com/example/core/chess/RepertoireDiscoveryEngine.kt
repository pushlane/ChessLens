package com.example.core.chess

import androidx.compose.runtime.Immutable
import com.example.data.remote.LichessApiClient
import kotlin.math.ln
import kotlin.math.roundToInt

enum class ExplorerSortMode(val turkishLabel: String) {
    BAYESIAN_WIN("En Çok Kazandıran"),
    TRAP_EDGE("Tuzak / Fark"),
    POPULARITY("Popülerlik")
}

@Immutable
data class RepertoirePathStep(
    val ply: Int,
    val uci: String,
    val san: String,
    val fenBefore: String,
    val fenAfter: String,
    val mover: PieceColor
)

@Immutable
data class RankedOpeningCandidate(
    val move: OpeningMoveStat,
    val totalGames: Long,
    val frequencyPct: Float,
    val ourWinPct: Float,
    val drawPct: Float,
    val oppWinPct: Float,
    val winEdgePct: Float,
    val bayesianScorePct: Float,
    val roleBadge: String,
    val isHighWinWeapon: Boolean,
    val isOpponentTurn: Boolean = false,
    val isRareOpponentBlunder: Boolean = false
)

@Immutable
data class HumanTrapDiscovery(
    val ourMoveUci: String,
    val ourMoveSan: String,
    val ourMoveTotalGames: Long,
    val mostCommonHumanReplySan: String,
    val mostCommonHumanReplyUci: String,
    val humanReplyFrequencyPct: Float,
    val ourWinPctAfterReply: Float,
    val ourWinEdgeAfterReply: Float,
    val replyGames: Long,
    val engineEvalText: String? = null,
    val trapHeadline: String,
    val trapExplanation: String,
    val trapScore: Double
)

/**
 * Pure Kotlin analytics engine powering Opening Discovery:
 * - Turn-aware Bayesian smoothed win-rate ranking (eliminates 1-game flukes & rare opponent blunders)
 * - 1-ply Human Blunder & Trap discovery using real Lichess Explorer reply frequencies
 */
object RepertoireDiscoveryEngine {

    /**
     * Ranks candidate moves from Lichess Explorer for [sideToOptimize] while respecting [sideToMove].
     */
    fun rankMovesForSide(
        explorer: OpeningExplorerResult,
        sideToOptimize: PieceColor,
        sortMode: ExplorerSortMode = ExplorerSortMode.BAYESIAN_WIN,
        minGames: Long = 5L,
        priorWeight: Double = 35.0,
        sideToMove: PieceColor = sideToOptimize,
        hideRareOpponentBlunders: Boolean = true
    ): List<RankedOpeningCandidate> {
        if (explorer.moves.isEmpty()) return emptyList()
        var moveTotal = 0L
        for (m in explorer.moves) {
            moveTotal += m.whiteWins + m.draws + m.blackWins
        }
        val positionTotal = (explorer.totalWhite + explorer.totalDraws + explorer.totalBlack)
            .coerceAtLeast(moveTotal)
            .coerceAtLeast(1L)
        val isOpponentTurn = sideToMove != sideToOptimize
        val effectivePrior = if (positionTotal < 250L) priorWeight * 0.3 else priorWeight

        val candidates = ArrayList<RankedOpeningCandidate>(explorer.moves.size)
        for (stat in explorer.moves) {
            val n = stat.whiteWins + stat.draws + stat.blackWins
            if (n <= 0L) continue
            val ourWins = if (sideToOptimize == PieceColor.WHITE) stat.whiteWins else stat.blackWins
            val oppWins = if (sideToOptimize == PieceColor.WHITE) stat.blackWins else stat.whiteWins
            val draws = stat.draws

            val invN = 100.0 / n.toDouble()
            val ourWinPct = (ourWins.toDouble() * invN).toFloat()
            val drawPct = (draws.toDouble() * invN).toFloat()
            val oppWinPct = (oppWins.toDouble() * invN).toFloat()
            val winEdgePct = ourWinPct - oppWinPct
            val freqPct = (n.toDouble() / positionTotal.toDouble() * 100.0).toFloat()

            val rawScorePts = ourWins.toDouble() + 0.5 * draws.toDouble()
            val bayesPct = ((rawScorePts + 0.5 * effectivePrior) / (n.toDouble() + effectivePrior) * 100.0).toFloat()

            val isRareOppBlunder = isOpponentTurn && (
                (freqPct < 8.0f && (ourWinPct >= 66f || winEdgePct >= 28f)) ||
                    (freqPct < 15.0f && ourWinPct >= 75f && winEdgePct >= 44f)
                )

            val isHighWin = if (isOpponentTurn) {
                !isRareOppBlunder && n >= minGames && freqPct >= 12f && ourWinPct >= 55f && winEdgePct >= 14f
            } else {
                n >= minGames && freqPct >= 1.0f && (bayesPct >= 53.5f || (ourWinPct >= 55f && winEdgePct >= 14f))
            }

            val roleBadge = if (isOpponentTurn) {
                when {
                    isRareOppBlunder -> "Rakip Taş Uyuyor"
                    freqPct >= 30f -> "En Sık Cevap"
                    n >= minGames && freqPct >= 12f && ourWinPct >= 55f && winEdgePct >= 14f -> "Sık Rakip Hatası"
                    oppWinPct >= 46f && freqPct >= 8f -> "Rakip Ana Silahı"
                    freqPct >= 10f -> "Yaygın Cevap"
                    else -> "Nadir Cevap"
                }
            } else {
                when {
                    n >= minGames && ourWinPct >= 56f && winEdgePct >= 16f && freqPct in 1.5f..25f -> "Keskin Silah"
                    n >= minGames && bayesPct >= 55f && winEdgePct >= 12f -> "Yüksek Kazanma"
                    freqPct >= 30f -> "Ana Teori"
                    n >= minGames && winEdgePct >= 8f && freqPct in 1.0f..16f -> "Sürpriz Silah"
                    drawPct >= 38f -> "Sağlam"
                    else -> "Alternatif"
                }
            }

            candidates.add(
                RankedOpeningCandidate(
                    move = stat,
                    totalGames = n,
                    frequencyPct = freqPct,
                    ourWinPct = ourWinPct,
                    drawPct = drawPct,
                    oppWinPct = oppWinPct,
                    winEdgePct = winEdgePct,
                    bayesianScorePct = bayesPct,
                    roleBadge = roleBadge,
                    isHighWinWeapon = isHighWin,
                    isOpponentTurn = isOpponentTurn,
                    isRareOpponentBlunder = isRareOppBlunder
                )
            )
        }

        val sampleFiltered = candidates.filter { it.totalGames >= minGames }.ifEmpty { candidates }

        val filtered = if (isOpponentTurn && hideRareOpponentBlunders) {
            sampleFiltered
                .filter { !it.isRareOpponentBlunder && it.frequencyPct >= 1.5f }
                .ifEmpty { sampleFiltered.filter { !it.isRareOpponentBlunder } }
                .ifEmpty { sampleFiltered }
        } else if (!isOpponentTurn && sortMode != ExplorerSortMode.POPULARITY) {
            sampleFiltered.filter { it.frequencyPct >= 0.8f || it.totalGames >= 100L }.ifEmpty { sampleFiltered }
        } else {
            sampleFiltered
        }

        if (isOpponentTurn) {
            return when (sortMode) {
                ExplorerSortMode.BAYESIAN_WIN, ExplorerSortMode.POPULARITY -> filtered.sortedWith(
                    compareBy<RankedOpeningCandidate> { it.isRareOpponentBlunder }
                        .thenByDescending { it.totalGames }
                )
                ExplorerSortMode.TRAP_EDGE -> filtered.sortedWith(
                    compareBy<RankedOpeningCandidate> { it.isRareOpponentBlunder }
                        .thenByDescending { it.isHighWinWeapon }
                        .thenByDescending {
                            if (it.isHighWinWeapon) {
                                it.winEdgePct * (it.frequencyPct / 100.0)
                            } else {
                                it.frequencyPct.toDouble()
                            }
                        }
                        .thenByDescending { it.totalGames }
                )
            }
        }

        return when (sortMode) {
            ExplorerSortMode.BAYESIAN_WIN -> filtered.sortedWith(
                compareByDescending<RankedOpeningCandidate> { it.bayesianScorePct }
                    .thenByDescending { it.ourWinPct }
                    .thenByDescending { it.totalGames }
            )
            ExplorerSortMode.TRAP_EDGE -> filtered.sortedWith(
                compareByDescending<RankedOpeningCandidate> {
                    val reliability = ln((it.totalGames + 1).toDouble()).coerceAtMost(10.0) / 10.0
                    it.winEdgePct * (0.45 + 0.55 * reliability)
                }.thenByDescending { it.ourWinPct }
            )
            ExplorerSortMode.POPULARITY -> filtered.sortedByDescending { it.totalGames }
        }
    }

    /**
     * Evaluates whether playing [ourMove] creates a practical human trap based on real reply frequencies.
     */
    fun detectTrapOpportunity(
        ourMove: RankedOpeningCandidate,
        afterOurMoveExplorer: OpeningExplorerResult,
        ourColor: PieceColor,
        engineEvalText: String? = null
    ): HumanTrapDiscovery? {
        if (ourMove.isOpponentTurn || ourMove.isRareOpponentBlunder) return null
        if (ourMove.frequencyPct < 1.5f && ourMove.totalGames < 50L) return null

        val totalReplies = afterOurMoveExplorer.moves.sumOf { it.whiteWins + it.draws + it.blackWins }
            .coerceAtLeast(1L)

        var bestTrap: HumanTrapDiscovery? = null
        afterOurMoveExplorer.moves.take(4).forEach { reply ->
            val n = reply.whiteWins + reply.draws + reply.blackWins
            if (n < 15L) return@forEach
            val replyFreqPct = (n.toDouble() / totalReplies * 100.0).toFloat()
            if (replyFreqPct < 12f) return@forEach

            val ourWins = if (ourColor == PieceColor.WHITE) reply.whiteWins else reply.blackWins
            val oppWins = if (ourColor == PieceColor.WHITE) reply.blackWins else reply.whiteWins
            val ourWinPct = (ourWins.toDouble() / n * 100.0).toFloat()
            val oppWinPct = (oppWins.toDouble() / n * 100.0).toFloat()
            val winEdge = ourWinPct - oppWinPct

            if (ourWinPct >= 54f && winEdge >= 12f) {
                val score = (winEdge * 1.35) + (replyFreqPct * 0.55) + ln(n.toDouble()) * 2.5
                val currentBest = bestTrap
                if (currentBest == null || score > currentBest.trapScore) {
                    val headline = "${ourMove.move.san} sonrası rakiplerin %${replyFreqPct.roundToInt()}'i ${reply.san} ile hataya düşüyor"
                    val explanation = "Rakip ${reply.san} oynadığında kazanma oranın %${ourWinPct.roundToInt()} " +
                        "(net fark +${winEdge.roundToInt()}%, $n maç). Tahtada inceleyip SF18 ile doğrulayabilirsin."
                    bestTrap = HumanTrapDiscovery(
                        ourMoveUci = ourMove.move.uci,
                        ourMoveSan = ourMove.move.san,
                        ourMoveTotalGames = ourMove.totalGames,
                        mostCommonHumanReplySan = reply.san,
                        mostCommonHumanReplyUci = reply.uci,
                        humanReplyFrequencyPct = replyFreqPct,
                        ourWinPctAfterReply = ourWinPct,
                        ourWinEdgeAfterReply = winEdge,
                        replyGames = n,
                        engineEvalText = engineEvalText,
                        trapHeadline = headline,
                        trapExplanation = explanation,
                        trapScore = score
                    )
                }
            }
        }
        return bestTrap
    }
}
