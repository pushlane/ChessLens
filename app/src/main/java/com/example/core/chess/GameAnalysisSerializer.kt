package com.example.core.chess

import org.json.JSONArray
import org.json.JSONObject

/**
 * Serializes evaluated main-line MoveNodes into a compact JSON array compatible with
 * Lichess's `analysis` schema while preserving ChessLens-computed depth, sourceLabel,
 * quality, cpLoss, and bestSan so engine evaluations persist permanently across app restarts.
 */
object GameAnalysisSerializer {

    const val SCHEMA_VERSION: Int = 2

    fun serializeMainLine(nodes: List<MoveNode>): String {
        if (nodes.size <= 1) return ""
        val nodeById = HashMap<Int, MoveNode>(nodes.size * 2)
        val mainLine = ArrayList<MoveNode>(nodes.size)
        var hasAnyEval = false
        for (i in nodes.indices) {
            val n = nodes[i]
            nodeById[n.id] = n
            if (!n.isVariation && n.ply > 0) {
                mainLine.add(n)
                if (!hasAnyEval && (n.evaluation != null || n.quality != MoveQuality.UNKNOWN)) {
                    hasAnyEval = true
                }
            }
        }
        if (mainLine.isEmpty() || !hasAnyEval) return ""
        // Only sort if out-of-order (nodes are typically already ordered by ply)
        var isSorted = true
        for (i in 1 until mainLine.size) {
            if (mainLine[i].ply < mainLine[i - 1].ply) {
                isSorted = false
                break
            }
        }
        if (!isSorted) mainLine.sortBy { it.ply }

        val arr = JSONArray()
        for (i in mainLine.indices) {
            val node = mainLine[i]
            val parent = node.parentId?.let { nodeById[it] }
            val obj = JSONObject()
            node.evaluation?.let { ev ->
                if (ev.cp != null) obj.put("eval", ev.cp)
                if (ev.mate != null) obj.put("mate", ev.mate)
                if (ev.depth > 0) obj.put("depth", ev.depth)
                if (ev.sourceLabel.isNotBlank()) obj.put("source", ev.sourceLabel)
            }
            if (node.quality != MoveQuality.UNKNOWN) {
                obj.put("quality", node.quality.name)
            }
            if (node.cpLoss > 0) {
                obj.put("cpLoss", node.cpLoss)
            }
            parent?.bestMoveUci?.takeIf { it.length >= 4 }?.let { obj.put("best", it) }
            parent?.bestMoveSan?.takeIf { it.isNotBlank() }?.let { obj.put("bestSan", it) }
            val bestLine = parent?.bestLineUci
            if (!bestLine.isNullOrEmpty()) {
                obj.put("variation", bestLine.joinToString(" "))
            }
            if (!node.lichessJudgment.isNullOrBlank() || !node.comment.isNullOrBlank()) {
                val j = JSONObject()
                if (!node.lichessJudgment.isNullOrBlank()) j.put("name", node.lichessJudgment)
                if (!node.comment.isNullOrBlank()) j.put("comment", node.comment)
                obj.put("judgment", j)
            }
            arr.put(obj)
        }
        return JSONObject()
            .put("schemaVersion", SCHEMA_VERSION)
            .put("moves", arr)
            .toString()
    }
}
