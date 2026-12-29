package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.chess.MoveNode
import com.example.core.chess.MoveQuality
import com.example.core.chess.PieceColor
import com.example.ui.theme.ActionBlueAccent
import com.example.ui.theme.ActionBluePrimary
import com.example.ui.theme.EvalBlunderRed
import com.example.ui.theme.EvalBookGold
import com.example.ui.theme.EvalBrilliantBlue
import com.example.ui.theme.EvalBrilliantCyan
import com.example.ui.theme.EvalGoodGreen
import com.example.ui.theme.EvalInaccuracyAmber
import com.example.ui.theme.EvalMistakeOrange
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LichessBorder
import com.example.ui.theme.LichessSurfaceElevated
import com.example.ui.theme.LichessSurfaceHighest
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.WalnutGold

/**
 * Pure tree grouping helper for PGN variations (#13).
 * Maps each parent node ID to its ordered list of side-variation branches (each branch
 * being the linear chain of child variation nodes starting from a non-main-line child).
 */
data class VariationBranch(
    val branchRootId: Int,
    val anchorParentId: Int,
    val nodes: List<MoveNode>
)

object VariationTreeBuilder {

    fun extractBranchesByAnchor(nodes: List<MoveNode>): Map<Int, List<VariationBranch>> {
        if (nodes.isEmpty()) return emptyMap()
        val childrenByParent = HashMap<Int, MutableList<MoveNode>>()
        for (n in nodes) {
            val pid = n.parentId ?: continue
            childrenByParent.getOrPut(pid) { mutableListOf() }.add(n)
        }

        val result = linkedMapOf<Int, MutableList<VariationBranch>>()
        val visited = HashSet<Int>()

        for (node in nodes) {
            if (!node.isVariation) {
                val varStarts = childrenByParent[node.id]?.filter { it.isVariation }.orEmpty()
                for (start in varStarts) {
                    if (!visited.add(start.id)) continue
                    val chain = collectBranchChain(start, childrenByParent, visited)
                    result.getOrPut(node.id) { mutableListOf() }.add(
                        VariationBranch(
                            branchRootId = start.id,
                            anchorParentId = node.id,
                            nodes = chain
                        )
                    )
                }
            }
        }
        return result
    }

    private fun collectBranchChain(
        start: MoveNode,
        childrenByParent: Map<Int, List<MoveNode>>,
        visited: MutableSet<Int>
    ): List<MoveNode> {
        val out = mutableListOf(start)
        var cursor: MoveNode? = start
        while (cursor != null) {
            val next = childrenByParent[cursor.id]?.firstOrNull { it.isVariation && visited.add(it.id) }
            if (next != null) {
                out.add(next)
                cursor = next
            } else {
                cursor = null
            }
        }
        return out
    }
}

/**
 * Lichess-style Full Variation Tree View (#13):
 * Displays the main-line moves cleanly with inline collapsible, indented side-variation
 * branches `( 5... Nf6 6. Nc3 )` anchored directly under the move where each branch splits!
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VariationTreeView(
    nodes: List<MoveNode>,
    currentNodeId: Int,
    onJumpToNode: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val mainLine = remember(nodes) { nodes.filter { !it.isVariation && it.ply > 0 } }
    val rootId = remember(nodes) { nodes.firstOrNull { it.ply == 0 }?.id ?: 0 }
    val branchesByAnchor = remember(nodes) { VariationTreeBuilder.extractBranchesByAnchor(nodes) }
    val collapsedBranches = remember { mutableStateMapOf<Int, Boolean>() }

    if (mainLine.isEmpty()) {
        Text(
            text = "Tahtada hamle yaparak ana hat ve yan varyasyon ağacı oluşturabilirsiniz.",
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
            modifier = modifier.padding(vertical = 8.dp)
        )
        return
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("variation_tree_view"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Optional root-level variations (before 1. move)
        branchesByAnchor[rootId]?.forEach { branch ->
            VariationBranchRow(
                branch = branch,
                currentNodeId = currentNodeId,
                collapsed = collapsedBranches[branch.branchRootId] == true,
                onToggleCollapse = {
                    collapsedBranches[branch.branchRootId] = !(collapsedBranches[branch.branchRootId] == true)
                },
                onJumpToNode = onJumpToNode
            )
        }

        // Group consecutive main-line moves into clean rows, splitting whenever a node has variations
        val segments = remember(mainLine, branchesByAnchor) {
            buildMainLineSegments(mainLine, branchesByAnchor)
        }

        segments.forEach { seg ->
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                seg.mainNodes.forEach { node ->
                    val moveNum = (node.ply + 1) / 2
                    val prefix = if (node.mover == PieceColor.WHITE) "$moveNum." else {
                        val isFirstInSeg = seg.mainNodes.firstOrNull()?.id == node.id && node.mover == PieceColor.BLACK
                        if (isFirstInSeg) "$moveNum…" else ""
                    }
                    VariationMoveChip(
                        node = node,
                        prefix = prefix,
                        selected = node.id == currentNodeId,
                        isVariation = false,
                        onClick = { onJumpToNode(node.id) }
                    )
                }
            }

            seg.attachedBranches.forEach { branch ->
                VariationBranchRow(
                    branch = branch,
                    currentNodeId = currentNodeId,
                    collapsed = collapsedBranches[branch.branchRootId] == true,
                    onToggleCollapse = {
                        collapsedBranches[branch.branchRootId] = !(collapsedBranches[branch.branchRootId] == true)
                    },
                    onJumpToNode = onJumpToNode
                )
            }
        }
    }
}

private data class MainLineSegment(
    val mainNodes: List<MoveNode>,
    val attachedBranches: List<VariationBranch>
)

private fun buildMainLineSegments(
    mainLine: List<MoveNode>,
    branchesByAnchor: Map<Int, List<VariationBranch>>
): List<MainLineSegment> {
    val segments = mutableListOf<MainLineSegment>()
    var buffer = mutableListOf<MoveNode>()

    for (node in mainLine) {
        buffer.add(node)
        val branches = branchesByAnchor[node.id].orEmpty()
        if (branches.isNotEmpty()) {
            segments.add(MainLineSegment(buffer, branches))
            buffer = mutableListOf()
        }
    }
    if (buffer.isNotEmpty()) {
        segments.add(MainLineSegment(buffer, emptyList()))
    }
    return segments
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VariationBranchRow(
    branch: VariationBranch,
    currentNodeId: Int,
    collapsed: Boolean,
    onToggleCollapse: () -> Unit,
    onJumpToNode: (Int) -> Unit
) {
    val containsActive = remember(branch, currentNodeId) {
        branch.nodes.any { it.id == currentNodeId }
    }
    val effectiveCollapsed = collapsed && !containsActive

    Surface(
        color = if (containsActive) ActionBluePrimary.copy(alpha = 0.10f) else LichessSurfaceElevated.copy(alpha = 0.72f),
        border = BorderStroke(
            width = if (containsActive) 1.dp else 0.7.dp,
            color = if (containsActive) ActionBlueAccent.copy(alpha = 0.55f) else LichessBorder
        ),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp)
            .testTag("variation_branch_${branch.branchRootId}")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val haptics = LocalHapticFeedback.current
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 36.dp)
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleCollapse()
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.AccountTree,
                        contentDescription = "Yan varyasyon",
                        tint = ActionBlueAccent,
                        modifier = Modifier.size(13.dp)
                    )
                    val first = branch.nodes.firstOrNull()
                    val label = if (first != null) {
                        val fMoveNum = (first.ply + 1) / 2
                        val pfx = if (first.mover == PieceColor.WHITE) "$fMoveNum." else "$fMoveNum…"
                        "Varyasyon ($pfx ${first.san} • ${branch.nodes.size} hamle)"
                    } else "Varyasyon"
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (containsActive) ActionBlueAccent else TextMuted
                    )
                }
                Icon(
                    imageVector = if (effectiveCollapsed) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                    contentDescription = if (effectiveCollapsed) "Varyasyonu aç" else "Varyasyonu gizle",
                    tint = TextMuted,
                    modifier = Modifier.size(16.dp)
                )
            }

            if (!effectiveCollapsed) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    branch.nodes.forEachIndexed { idx, node ->
                        val moveNum = (node.ply + 1) / 2
                        val pfx = when {
                            node.mover == PieceColor.WHITE -> "$moveNum."
                            idx == 0 -> "$moveNum…"
                            else -> ""
                        }
                        VariationMoveChip(
                            node = node,
                            prefix = pfx,
                            selected = node.id == currentNodeId,
                            isVariation = true,
                            onClick = { onJumpToNode(node.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VariationMoveChip(
    node: MoveNode,
    prefix: String,
    selected: Boolean,
    isVariation: Boolean,
    onClick: () -> Unit
) {
    val qualityTint = when (node.quality) {
        MoveQuality.BRILLIANT -> EvalBrilliantCyan
        MoveQuality.GREAT, MoveQuality.BEST -> EvalBrilliantBlue
        MoveQuality.BOOK -> EvalBookGold
        MoveQuality.INACCURACY -> EvalInaccuracyAmber
        MoveQuality.MISTAKE -> EvalMistakeOrange
        MoveQuality.BLUNDER -> EvalBlunderRed
        MoveQuality.GOOD -> EvalGoodGreen
        MoveQuality.UNKNOWN -> TextMuted
    }
    val bg = when {
        selected -> ActionBluePrimary
        isVariation -> LichessSurfaceHighest.copy(alpha = 0.7f)
        else -> LichessSurfaceElevated
    }
    val haptics = LocalHapticFeedback.current
    Surface(
        onClick = {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        color = bg,
        shape = RoundedCornerShape(7.dp),
        border = if (selected) null else BorderStroke(0.5.dp, LichessBorder.copy(alpha = 0.6f)),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .heightIn(min = 34.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (prefix.isNotEmpty()) {
                Text(
                    text = prefix,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 11.sp,
                    color = if (selected) Color.White.copy(alpha = 0.8f) else TextMuted
                )
            }
            Text(
                text = node.san,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 12.sp,
                fontWeight = if (selected || !isVariation) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) Color.White else TextPrimary
            )
            if (node.quality.symbol.isNotEmpty()) {
                Text(
                    text = node.quality.symbol,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (selected) Color.White else qualityTint
                )
            }
            if (!node.comment.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(if (selected) Color.White else WalnutGold)
                )
            }
        }
    }
}
