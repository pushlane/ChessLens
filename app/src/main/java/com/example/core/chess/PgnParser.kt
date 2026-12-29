package com.example.core.chess

data class ParsedPgnGame(
    val headers: Map<String, String>,
    val startingFen: String,
    val nodes: List<MoveNode>,
    val result: String
)

object PgnParser {

    private val HEADER_REGEX = Regex("""\[([A-Za-z0-9_]+)\s+"([^"]*)"\]""")
    private val EVAL_REGEX = Regex("""\[%eval\s+(#?-?[0-9.]+)\]""")
    private val TAG_STRIP_REGEX = Regex("""\[%[^\]]*]""")

    private val RESULT_TOKENS = hashSetOf("1-0", "0-1", "1/2-1/2", "*")

    fun parseGame(
        pgn: String,
        embeddedEvals: List<Evaluation>? = null,
        analysisJson: String = ""
    ): ParsedPgnGame {
        val safePgn = pgn
        val headers = LinkedHashMap<String, String>(16)
        val bodyStartOffset = parseHeadersAndFindBodyStart(safePgn, headers)

        val serverAnalysis = parseLichessAnalysisArray(analysisJson)

        val startingFen = headers["FEN"]?.takeIf { ChessRulesEngine.isValidFen(it) } ?: STARTING_FEN
        val result = headers["Result"]?.takeIf { it in RESULT_TOKENS } ?: "*"
        val tokens = tokenizeBodySinglePass(safePgn, bodyStartOffset)

        val nodes = ArrayList<MoveNode>(tokens.size.coerceAtLeast(16))
        var state = runCatching { ChessRulesEngine.parseFen(startingFen) }
            .getOrElse { ChessRulesEngine.parseFen(STARTING_FEN) }
        val initialFen = state.toFen()
        val isStandardStart = initialFen == STARTING_FEN
        nodes.add(
            MoveNode(
                id = 0,
                parentId = null,
                ply = 0,
                fen = initialFen,
                san = "",
                uci = "",
                mover = state.sideToMove.opposite(),
                evaluation = if (isStandardStart) Evaluation(cp = Evaluation.LICHESS_INITIAL_CP, depth = 1, sourceLabel = "Başlangıç") else null
            )
        )

        var ply = 0
        var prevEval: Evaluation? = nodes[0].evaluation

        for (tIdx in tokens.indices) {
            val token = tokens[tIdx]
            if (token.length >= 2 && token[0] == '{' && token[token.lastIndex] == '}') {
                val content = token.substring(1, token.lastIndex).trim()
                val evalMatch = if (nodes.size > 1 && content.contains("[%eval")) EVAL_REGEX.find(content) else null
                if (evalMatch != null) {
                    val parsedEval = parseEvalToken(evalMatch.groupValues[1])
                    val lastIdx = nodes.lastIndex
                    val lastNode = nodes[lastIdx]
                    val cleanedComment = content.replace(EVAL_REGEX, "").trim().ifEmpty { null }
                    if (lastNode.evaluation == null) {
                        val (quality, loss) = Evaluation.classifyMove(
                            mover = lastNode.mover,
                            before = prevEval,
                            after = parsedEval,
                            lichessJudgment = lastNode.lichessJudgment
                        )
                        nodes[lastIdx] = lastNode.copy(
                            evaluation = parsedEval,
                            quality = quality,
                            cpLoss = loss,
                            comment = cleanedComment ?: lastNode.comment
                        )
                        prevEval = parsedEval
                    } else if (cleanedComment != null && lastNode.comment == null) {
                        nodes[lastIdx] = lastNode.copy(comment = cleanedComment)
                    }
                } else if (nodes.isNotEmpty() && content.isNotEmpty()) {
                    val cleanedComment = if (content.contains("[%")) content.replace(TAG_STRIP_REGEX, "").trim() else content
                    if (cleanedComment.isNotEmpty()) {
                        val lastIdx = nodes.lastIndex
                        nodes[lastIdx] = nodes[lastIdx].copy(comment = cleanedComment)
                    }
                }
                continue
            }

            if (token in RESULT_TOKENS) break
            if (token[0] == '$' || isMoveNumberToken(token)) continue

            val move = runCatching { ChessRulesEngine.parseSan(state, token) }.getOrNull() ?: continue
            val san = runCatching { ChessRulesEngine.toSan(state, move) }.getOrDefault(token)
            val mover = state.sideToMove
            val nextState = ChessRulesEngine.applyMoveUnchecked(state, move)
            ply++

            val srv = serverAnalysis.getOrNull(ply - 1)
            val providedEval = srv?.eval ?: embeddedEvals?.getOrNull(ply - 1)
            val uci = move.toUci()
            val (quality, loss) = when {
                // Always honor official Lichess server judgments (Blunder / Mistake / Inaccuracy)
                srv?.judgment != null -> {
                    Evaluation.classifyMove(
                        mover = mover,
                        before = prevEval,
                        after = providedEval,
                        matchesBestUci = (srv.bestUci != null && srv.bestUci == uci),
                        lichessJudgment = srv.judgment
                    )
                }
                // Preserve explicitly persisted BOOK tag when no better judgment overrides it
                srv?.persistedQuality == MoveQuality.BOOK && (prevEval == null || providedEval == null ||
                    (prevEval.moverWinPercent(mover) - providedEval.moverWinPercent(mover)) < 8.0) -> {
                    MoveQuality.BOOK to 0
                }
                // Recompute from official Lichess Advice.scala formula whenever both evals exist
                // so stale pre-fix locally persisted tags self-heal immediately on reopen.
                prevEval != null && providedEval != null -> {
                    Evaluation.classifyMove(
                        mover = mover,
                        before = prevEval,
                        after = providedEval,
                        matchesBestUci = (srv?.bestUci != null && srv.bestUci == uci)
                    )
                }
                srv?.persistedQuality != null -> srv.persistedQuality to srv.persistedCpLoss
                providedEval != null -> {
                    Evaluation.classifyMove(
                        mover = mover,
                        before = prevEval,
                        after = providedEval,
                        matchesBestUci = (srv?.bestUci != null && srv.bestUci == uci)
                    )
                }
                else -> MoveQuality.UNKNOWN to 0
            }
            if (providedEval != null) prevEval = providedEval

            val parentIdx = nodes.lastIndex
            val newId = nodes.size
            val parent = nodes[parentIdx]
            // Avoid re-parsing parent FEN: `state` is already the exact BoardState at `parent`!
            val resolvedBestSan = srv?.bestSan
                ?: srv?.bestUci?.let { ChessRulesEngine.uciMoveToSan(state, it) }
                ?: parent.bestMoveSan
            nodes[parentIdx] = parent.copy(
                children = parent.children + newId,
                bestMoveUci = srv?.bestUci ?: parent.bestMoveUci,
                bestMoveSan = resolvedBestSan,
                bestLineUci = srv?.variation?.takeIf { it.isNotEmpty() } ?: parent.bestLineUci
            )

            nodes.add(
                MoveNode(
                    id = newId,
                    parentId = parent.id,
                    ply = ply,
                    fen = nextState.toFen(),
                    san = san,
                    uci = uci,
                    mover = mover,
                    evaluation = providedEval,
                    quality = quality,
                    cpLoss = loss,
                    lichessJudgment = srv?.judgment,
                    comment = srv?.comment
                )
            )
            state = nextState
        }

        return ParsedPgnGame(
            headers = headers,
            startingFen = startingFen,
            nodes = nodes,
            result = result
        )
    }

    private data class ServerAnalysisPly(
        val eval: Evaluation?,
        val bestUci: String?,
        val bestSan: String?,
        val variation: List<String>,
        val judgment: String?,
        val comment: String?,
        val persistedQuality: MoveQuality?,
        val persistedCpLoss: Int
    )

    private fun parseLichessAnalysisArray(rawJson: String): List<ServerAnalysisPly> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return emptyList()
        return runCatching {
            val arr = if (trimmed.startsWith("{")) {
                val root = org.json.JSONObject(trimmed)
                root.optJSONArray("moves") ?: root.optJSONArray("analysis") ?: return emptyList()
            } else {
                org.json.JSONArray(trimmed)
            }
            val out = ArrayList<ServerAnalysisPly>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i)
                if (obj == null) {
                    out.add(ServerAnalysisPly(null, null, null, emptyList(), null, null, null, 0))
                    continue
                }
                val cp = if (obj.has("eval") && !obj.isNull("eval")) obj.optInt("eval") else null
                val mate = if (obj.has("mate") && !obj.isNull("mate")) obj.optInt("mate") else null
                val depth = obj.optInt("depth", 0).coerceAtLeast(0)
                val source = obj.optString("source").takeIf { it.isNotBlank() } ?: "Lichess"
                val ev = if (cp != null || mate != null) {
                    Evaluation(cp = cp, mate = mate, depth = depth, sourceLabel = source)
                } else null
                val best = obj.optString("best").takeIf { it.length >= 4 }
                val bestSan = obj.optString("bestSan").takeIf { it.isNotBlank() }
                val rawVar = obj.optString("variation")
                val variation = if (rawVar.isNotBlank()) {
                    rawVar.split(' ').filter { it.length >= 4 }
                } else emptyList()
                val jObj = obj.optJSONObject("judgment")
                val qualityName = obj.optString("quality").trim().uppercase(java.util.Locale.ROOT)
                val persistedQuality = if (qualityName.isNotEmpty()) {
                    MoveQuality.entries.firstOrNull { it.name == qualityName }
                } else null
                val persistedCpLoss = obj.optInt("cpLoss", 0).coerceAtLeast(0)
                out.add(
                    ServerAnalysisPly(
                        eval = ev,
                        bestUci = best,
                        bestSan = bestSan,
                        variation = variation,
                        judgment = jObj?.optString("name")?.takeIf { it.isNotBlank() },
                        comment = jObj?.optString("comment")?.takeIf { it.isNotBlank() },
                        persistedQuality = persistedQuality,
                        persistedCpLoss = persistedCpLoss
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    fun parseEvalToken(raw: String): Evaluation {
        val clean = raw.trim()
        return if (clean.startsWith("#")) {
            val m = clean.drop(1).toIntOrNull() ?: 0
            Evaluation(mate = m, sourceLabel = "Lichess")
        } else {
            val pawns = clean.toDoubleOrNull() ?: 0.0
            Evaluation(cp = (pawns * 100.0).toInt(), sourceLabel = "Lichess")
        }
    }

    private fun isMoveNumberToken(tok: String): Boolean {
        for (i in tok.indices) {
            val c = tok[i]
            if ((c < '0' || c > '9') && c != '.') return false
        }
        return true
    }

    /** Scans only `[Key "Value"]` lines at the top of the PGN and returns the body offset. */
    private fun parseHeadersAndFindBodyStart(pgn: String, outHeaders: MutableMap<String, String>): Int {
        val len = pgn.length
        var i = 0
        var lastHeaderEnd = 0
        while (i < len) {
            while (i < len && (pgn[i] == ' ' || pgn[i] == '\t' || pgn[i] == '\r' || pgn[i] == '\n')) i++
            if (i >= len || pgn[i] != '[') break
            val lineEnd = pgn.indexOf('\n', i).let { if (it == -1) len else it }
            val line = pgn.substring(i, lineEnd)
            val m = HEADER_REGEX.find(line)
            if (m != null) {
                outHeaders[m.groupValues[1]] = m.groupValues[2]
                lastHeaderEnd = lineEnd
                i = lineEnd
            } else {
                break
            }
        }
        return lastHeaderEnd
    }

    /** Single-pass fused variation-stripper + tokenizer starting at [startOffset] (zero intermediate String copies). */
    private fun tokenizeBodySinglePass(text: String, startOffset: Int): List<String> {
        val len = text.length
        val out = ArrayList<String>((len - startOffset) / 4 + 8)
        var i = startOffset
        var varDepth = 0
        while (i < len) {
            val ch = text[i]
            if (ch <= ' ') {
                i++
                continue
            }
            if (varDepth == 0 && ch == '[' && (i == startOffset || text[i - 1] == '\n')) {
                val nl = text.indexOf('\n', i)
                i = if (nl == -1) len else nl + 1
                continue
            }
            if (ch == '{') {
                val end = text.indexOf('}', i + 1)
                if (end == -1) break
                if (varDepth == 0) out.add(text.substring(i, end + 1))
                i = end + 1
                continue
            }
            if (ch == '(') {
                varDepth++
                i++
                continue
            }
            if (ch == ')') {
                if (varDepth > 0) varDepth--
                i++
                continue
            }
            if (varDepth > 0) {
                i++
                continue
            }
            val start = i
            while (i < len) {
                val c = text[i]
                if (c <= ' ' || c == '{' || c == '(' || c == ')') break
                i++
            }
            var tokStart = start
            val dotIdx = text.lastIndexOf('.', i - 1)
            if (dotIdx >= start && dotIdx + 1 < i) {
                var allNum = true
                for (k in start until dotIdx) {
                    val c = text[k]
                    if ((c < '0' || c > '9') && c != '.') {
                        allNum = false
                        break
                    }
                }
                if (allNum) tokStart = dotIdx + 1
            }
            if (tokStart < i) out.add(text.substring(tokStart, i))
        }
        return out
    }

    fun exportToPgn(
        headers: Map<String, String>,
        nodes: List<MoveNode>,
        result: String = "*"
    ): String = buildString {
        headers.forEach { (k, v) ->
            val safeV = v.replace("\"", "'").replace("\n", " ").trim()
            appendLine("""[$k "$safeV"]""")
        }
        appendLine()
        val nodeById = nodes.associateBy { it.id }
        val visited = HashSet<Int>(nodes.size)
        val mainLine = ArrayList<MoveNode>(nodes.size)
        var current: MoveNode? = nodeById[0] ?: nodes.firstOrNull()
        while (current != null && visited.add(current.id)) {
            val nextId = current.children.firstOrNull { cid -> nodeById[cid]?.isVariation == false }
                ?: current.children.firstOrNull()
            val next = nextId?.let { nodeById[it] } ?: break
            mainLine.add(next)
            current = next
        }
        mainLine.forEach { node ->
            if (node.mover == PieceColor.WHITE) {
                append("${(node.ply + 1) / 2}. ")
            }
            append(node.san)
            val evalStr = node.evaluation?.let { ev ->
                when {
                    ev.mate != null -> "#${ev.mate}"
                    ev.cp != null -> String.format(java.util.Locale.US, "%.2f", ev.cp / 100.0)
                    else -> null
                }
            }
            val safeComment = node.comment?.replace("{", "(")?.replace("}", ")")?.trim().orEmpty()
            if (evalStr != null || safeComment.isNotEmpty()) {
                append(" {")
                if (evalStr != null) append("[%eval $evalStr]")
                if (evalStr != null && safeComment.isNotEmpty()) append(' ')
                if (safeComment.isNotEmpty()) append(safeComment)
                append('}')
            }
            append(' ')
        }
        append(result)
    }.trim()
}
