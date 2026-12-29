package com.example.core.chess

import androidx.compose.runtime.Immutable
import kotlin.math.abs

/**
 * Pure Kotlin helpers for Lichess-style analysis enhancements:
 * - #1 Threat detection FEN (safe null-move turn flip)
 * - #4 Game phase division markers on the evaluation curve
 * - #6 Adjacent mistake navigation (`?!`, `?`, `??`)
 * - #7 Immutable variation tree promote & delete operations
 * - #11 Transposition-aware opening deviation analysis
 */

/**
 * Builds a legal FEN where the opponent gets the move immediately ("what is the opponent threatening?").
 * Returns null if the side that just moved is already giving check (illegal to pass the turn).
 */
fun buildThreatFen(fen: String): String? {
    val state = runCatching { ChessRulesEngine.parseFen(fen) }.getOrNull() ?: return null
    val opponent = state.sideToMove.opposite()
    // If the side to move is currently in check, passing the turn leaves an illegal check on the board.
    if (ChessRulesEngine.isInCheck(state, state.sideToMove)) return null
    val flipped = state.copy(
        sideToMove = opponent,
        enPassant = null,
        halfMoveClock = state.halfMoveClock + 1,
        fullMoveNumber = if (state.sideToMove == PieceColor.BLACK) state.fullMoveNumber + 1 else state.fullMoveNumber
    )
    return flipped.toFen()
}

@Immutable
data class GamePhaseDivisions(
    val middlegameIndex: Int? = null,
    val endgameIndex: Int? = null
)

/**
 * Computes indices within a main-line node list (starting from ply 0) where the game
 * transitions from Opening -> Middlegame and Middlegame -> Endgame.
 */
fun computeGamePhaseDivisions(mainNodes: List<MoveNode>): GamePhaseDivisions {
    if (mainNodes.size < 4) return GamePhaseDivisions()
    var middlegameIdx: Int? = null
    var endgameIdx: Int? = null
    var enteredMiddlegame = false
    for (i in 1 until mainNodes.size) {
        val node = mainNodes[i]
        val phase = runCatching {
            ChessRulesEngine.detectPhase(ChessRulesEngine.parseFen(node.fen), node.ply)
        }.getOrDefault(GamePhase.MIDDLEGAME)
        if (!enteredMiddlegame && (phase == GamePhase.MIDDLEGAME || phase == GamePhase.ENDGAME)) {
            enteredMiddlegame = true
            if (phase == GamePhase.MIDDLEGAME && i >= 2) {
                middlegameIdx = i
            }
        }
        if (phase == GamePhase.ENDGAME && endgameIdx == null && i >= 3) {
            endgameIdx = i
            break
        }
    }
    return GamePhaseDivisions(
        middlegameIndex = middlegameIdx,
        endgameIndex = endgameIdx
    )
}

val MISTAKE_NAV_QUALITIES = setOf(
    MoveQuality.INACCURACY,
    MoveQuality.MISTAKE,
    MoveQuality.BLUNDER
)

/**
 * Returns the previous or next main-line mistake node ID (`?!`, `?`, `??`), wrapping safely.
 */
fun findAdjacentMistakeNodeId(
    nodes: List<MoveNode>,
    currentNodeId: Int,
    forward: Boolean,
    includeInaccuracies: Boolean = true
): Int? {
    val allowed = if (includeInaccuracies) MISTAKE_NAV_QUALITIES else setOf(MoveQuality.MISTAKE, MoveQuality.BLUNDER)
    val mainNodes = nodes.filter { !it.isVariation && it.ply > 0 }.sortedBy { it.ply }
    val mistakes = mainNodes.filter { it.quality in allowed }
    if (mistakes.isEmpty()) return null

    val currentNode = nodes.firstOrNull { it.id == currentNodeId }
    val currentPly = currentNode?.ply ?: 0

    return if (forward) {
        mistakes.firstOrNull { it.ply > currentPly }?.id ?: mistakes.first().id
    } else {
        mistakes.lastOrNull { it.ply < currentPly }?.id ?: mistakes.last().id
    }
}

/**
 * True when auto-play should pause to highlight a critical turning point.
 */
fun isCriticalAutoPlayMoment(
    node: MoveNode,
    parentEval: Evaluation?
): Boolean {
    if (node.quality in setOf(MoveQuality.BLUNDER, MoveQuality.MISTAKE, MoveQuality.BRILLIANT, MoveQuality.GREAT)) {
        return true
    }
    if (parentEval != null && node.evaluation != null) {
        val swing = abs(parentEval.whiteWinPercent() - node.evaluation.whiteWinPercent())
        if (swing >= 12.0) return true
    }
    return false
}

/**
 * Promotes the variation branch containing [variationNodeId] to become the main line
 * at its branching ancestor, demoting the previous main-line continuation into a variation.
 */
fun promoteVariationToMainLine(
    nodes: List<MoveNode>,
    variationNodeId: Int
): List<MoveNode> {
    val map = nodes.associateBy { it.id }
    val target = map[variationNodeId] ?: return nodes
    if (!target.isVariation) return nodes

    // Walk up until we find the variation root whose parent is on the main line
    var varRoot = target
    var guard = 0
    while (guard++ < 512) {
        val parent = varRoot.parentId?.let { map[it] } ?: break
        if (!parent.isVariation) break
        varRoot = parent
    }
    val branchParent = varRoot.parentId?.let { map[it] } ?: return nodes
    val oldMainChildId = branchParent.children.firstOrNull { cid -> map[cid]?.isVariation == false }
        ?: return nodes

    // Collect descendants of a node
    fun collectSubtree(startId: Int): Set<Int> {
        val visited = HashSet<Int>()
        val stack = ArrayDeque<Int>()
        stack.add(startId)
        while (stack.isNotEmpty()) {
            val id = stack.removeLast()
            if (!visited.add(id)) continue
            map[id]?.children?.forEach { stack.add(it) }
        }
        return visited
    }

    // Walk down the primary continuation of the promoted variation branch
    val promotedMainIds = HashSet<Int>()
    var cursor: MoveNode? = varRoot
    var downGuard = 0
    while (cursor != null && downGuard++ < 512) {
        promotedMainIds.add(cursor.id)
        cursor = cursor.children.firstOrNull()?.let { map[it] }
    }

    val demotedMainIds = collectSubtree(oldMainChildId)

    // Reorder branchParent.children so varRoot is first
    val reorderedChildren = listOf(varRoot.id) + branchParent.children.filter { it != varRoot.id }

    return nodes.map { node ->
        when {
            node.id == branchParent.id -> node.copy(children = reorderedChildren)
            node.id in promotedMainIds -> node.copy(isVariation = false)
            node.id in demotedMainIds -> node.copy(isVariation = true)
            else -> node
        }
    }
}

/**
 * Deletes the variation branch rooted at [variationNodeId] (or the nearest variation branch root
 * when called from a deeper node inside a single-path sub-branch).
 * Returns Pair(updatedNodes, safeNodeIdToSelect).
 */
fun deleteVariationBranch(
    nodes: List<MoveNode>,
    variationNodeId: Int
): Pair<List<MoveNode>, Int> {
    val map = nodes.associateBy { it.id }
    val target = map[variationNodeId] ?: return nodes to variationNodeId
    if (!target.isVariation) return nodes to variationNodeId

    // Find the root of the variation branch relative to a branching parent (>1 child or main line)
    var deleteRoot = target
    var guard = 0
    while (guard++ < 512) {
        val parent = deleteRoot.parentId?.let { map[it] } ?: break
        if (!parent.isVariation || parent.children.size > 1) break
        deleteRoot = parent
    }
    val safeParentId = deleteRoot.parentId ?: 0

    val toRemove = HashSet<Int>()
    val stack = ArrayDeque<Int>()
    stack.add(deleteRoot.id)
    while (stack.isNotEmpty()) {
        val id = stack.removeLast()
        if (!toRemove.add(id)) continue
        map[id]?.children?.forEach { stack.add(it) }
    }

    val updated = nodes
        .filterNot { it.id in toRemove }
        .map { node ->
            if (node.id == safeParentId) {
                node.copy(children = node.children.filterNot { it in toRemove })
            } else node
        }
    return updated to safeParentId
}

/**
 * Collects variation branches attached directly to main-line nodes for inline rendering.
 */
@Immutable
data class VariationPreviewStep(
    val fen: String,
    val from: Square?,
    val to: Square?,
    val san: String,
    val stepIndex: Int
)

/**
 * Builds legal board preview steps from [startFen] along an engine UCI line.
 */
fun buildLinePreviewSteps(
    startFen: String,
    uciMoves: List<String>,
    sanMoves: List<String>,
    maxPlies: Int = 10
): List<VariationPreviewStep> {
    var board = runCatching { ChessRulesEngine.parseFen(startFen) }.getOrNull() ?: return emptyList()
    val steps = ArrayList<VariationPreviewStep>(minOf(uciMoves.size, maxPlies))
    for (i in 0 until minOf(uciMoves.size, maxPlies)) {
        val uci = uciMoves[i]
        val move = ChessMove.fromUci(uci) ?: break
        val next = ChessRulesEngine.applyMove(board, move) ?: break
        val san = sanMoves.getOrNull(i) ?: ChessRulesEngine.toSan(board, move)
        steps.add(
            VariationPreviewStep(
                fen = next.toFen(),
                from = move.from,
                to = move.to,
                san = san,
                stepIndex = i
            )
        )
        board = next
    }
    return steps
}

/**
 * Smart corner placement for a move quality medallion on a destination square so it never
 * clips past board edges or collides with an arrow pointing into the same square.
 */
fun computeEdgeSafeBadgeOffset(
    col: Int,
    row: Int,
    incomingArrowFromCol: Int? = null,
    incomingArrowFromRow: Int? = null
): Pair<Float, Float> {
    // Candidate corners inside cell (fraction of cell width/height)
    val candidates = mutableListOf<Pair<Float, Float>>()
    val preferLeft = col >= 7
    val preferBottom = row <= 0

    val primaryX = if (preferLeft) 0.16f else 0.84f
    val primaryY = if (preferBottom) 0.84f else 0.16f
    candidates.add(primaryX to primaryY)
    candidates.add((if (preferLeft) 0.84f else 0.16f) to primaryY)
    candidates.add(primaryX to (if (preferBottom) 0.16f else 0.84f))
    candidates.add((if (preferLeft) 0.84f else 0.16f) to (if (preferBottom) 0.16f else 0.84f))

    if (incomingArrowFromCol != null && incomingArrowFromRow != null) {
        // Prefer corner farthest from the direction an arrow enters the square
        val vecX = (incomingArrowFromCol - col).toFloat()
        val vecY = (incomingArrowFromRow - row).toFloat()
        val len = kotlin.math.hypot(vecX.toDouble(), vecY.toDouble()).toFloat()
        if (len > 0.1f) {
            val dirX = vecX / len
            val dirY = vecY / len
            return candidates.maxByOrNull { (cx, cy) ->
                val dx = cx - 0.5f
                val dy = cy - 0.5f
                val dot = dx * dirX + dy * dirY
                val edgeBonus = if ((col >= 7 && cx < 0.5f) || (row <= 0 && cy > 0.5f)) 0.25f else 0f
                -dot + edgeBonus
            } ?: (primaryX to primaryY)
        }
    }
    return primaryX to primaryY
}
