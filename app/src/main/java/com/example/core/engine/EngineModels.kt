package com.example.core.engine

import androidx.compose.runtime.Immutable

/**
 * Execution mode clearly separating Cloud vs Local (on-device) analysis.
 */
enum class EngineExecutionMode(
    val titleTr: String,
    val subtitleTr: String,
    val shortBadge: String
) {
    AUTO(
        titleTr = "Otomatik (Bulut + Yerel)",
        subtitleTr = "Önce hızlı bulut analizi; çevrimdışında veya kayıt yoksa seçili yerel motor çalışır.",
        shortBadge = "Otomatik"
    ),
    CLOUD_ONLY(
        titleTr = "Yalnızca Bulut (Cloud)",
        subtitleTr = "Ücretsiz Lichess bulut değerlendirmelerini kullanır; kayıt yoksa yerel motora geçer.",
        shortBadge = "Bulut"
    ),
    LOCAL_ONLY(
        titleTr = "Yalnızca Yerel (Cihaz İçi)",
        subtitleTr = "Tamamen çevrimdışı çalışır. Seçtiğin Stockfish, Maia-3, Lc0 veya cihaz modelini kullanır.",
        shortBadge = "Yerel"
    );

    companion object {
        fun fromNameOrDefault(name: String?): EngineExecutionMode =
            entries.firstOrNull { it.name == name } ?: AUTO
    }
}

enum class LocalEngineType(
    val titleTr: String,
    val subtitleTr: String,
    val shortBadge: String
) {
    STOCKFISH_NATIVE(
        titleTr = "Stockfish 18+ Lite NNUE",
        subtitleTr = "Uygulamaya gömülü gerçek yerel Stockfish (mobil optimize, sıfır kurulum).",
        shortBadge = "Stockfish 18"
    ),
    MAIA3_ONNX(
        titleTr = "Maia-3 (İnsan Benzeri)",
        subtitleTr = "600–2600 Elo arası insan hamlelerini tahmin eden mobil ONNX sinir ağı.",
        shortBadge = "Maia-3"
    ),
    LC0_ONNX(
        titleTr = "Leela Chess Zero (Lc0)",
        subtitleTr = "Konumsal satranç oynayan mobil optimize Lc0 Transformer ONNX ağı.",
        shortBadge = "Leela Lc0"
    ),
    CUSTOM_ONNX(
        titleTr = "Cihazdan Özel Model (.onnx)",
        subtitleTr = "Telefonundan seçtiğin Maia-3, Maia veya Lc0 ONNX ağırlık dosyası.",
        shortBadge = "Özel ONNX"
    );

    companion object {
        fun fromNameOrDefault(name: String?): LocalEngineType =
            entries.firstOrNull { it.name == name } ?: STOCKFISH_NATIVE
    }
}

@Immutable
data class EngineSettings(
    val executionMode: EngineExecutionMode = EngineExecutionMode.AUTO,
    val localEngine: LocalEngineType = LocalEngineType.STOCKFISH_NATIVE,
    val activeModelId: String = "",
    val depth: Int = 14,
    val multiPv: Int = 3,
    val threads: Int = 2,
    val hashMb: Int = 32,
    val maiaElo: Int = 1500,
    val hybridNnueEnabled: Boolean = true,
    val parallelBatchEnabled: Boolean = true,
    val tablebaseEnabled: Boolean = true,
    val refereeCrossCheckEnabled: Boolean = true,
    val adaptiveBudgetEnabled: Boolean = true
) {
    val safeDepth: Int get() = depth.coerceIn(8, 20)
    val safeMultiPv: Int get() = multiPv.coerceIn(1, 3)
    val safeThreads: Int get() = threads.coerceIn(1, 4)
    val safeHashMb: Int get() = hashMb.coerceIn(16, 128)
    val safeMaiaElo: Int get() = maiaElo.coerceIn(600, 2600)
    val safeMaxParallelGames: Int get() = if (parallelBatchEnabled) 2 else 1

    fun activeSummaryLabel(installedModels: List<InstalledOnnxModel>): String {
        val localLabel = when (localEngine) {
            LocalEngineType.STOCKFISH_NATIVE -> "Stockfish 18 Lite"
            LocalEngineType.MAIA3_ONNX -> {
                val model = installedModels.firstOrNull { it.id == activeModelId && it.engineFamily == LocalEngineType.MAIA3_ONNX }
                    ?: installedModels.firstOrNull { it.engineFamily == LocalEngineType.MAIA3_ONNX }
                if (model != null) "${model.displayName} (${safeMaiaElo} Elo)" else "Maia-3 (İndirilmedi)"
            }
            LocalEngineType.LC0_ONNX -> {
                val model = installedModels.firstOrNull { it.id == activeModelId && it.engineFamily == LocalEngineType.LC0_ONNX }
                    ?: installedModels.firstOrNull { it.engineFamily == LocalEngineType.LC0_ONNX }
                model?.displayName ?: "Leela Lc0 (İndirilmedi)"
            }
            LocalEngineType.CUSTOM_ONNX -> {
                val model = installedModels.firstOrNull { it.id == activeModelId && it.isCustomImported }
                    ?: installedModels.firstOrNull { it.isCustomImported }
                model?.displayName ?: "Özel ONNX (Seçilmedi)"
            }
        }
        return when (executionMode) {
            EngineExecutionMode.CLOUD_ONLY -> "Bulut: Lichess"
            EngineExecutionMode.LOCAL_ONLY -> "Yerel: $localLabel"
            EngineExecutionMode.AUTO -> "Oto: Lichess → $localLabel"
        }
    }
}

@Immutable
data class DownloadableEngineModel(
    val id: String,
    val displayName: String,
    val versionTag: String,
    val engineFamily: LocalEngineType,
    val sizeLabel: String,
    val approxBytes: Long,
    val descriptionTr: String,
    val recommendedBadge: String? = null,
    val downloadUrl: String,
    val fileName: String
)

@Immutable
data class InstalledOnnxModel(
    val id: String,
    val displayName: String,
    val engineFamily: LocalEngineType,
    val filePath: String,
    val sizeBytes: Long,
    val detectedArchitecture: String,
    val isCustomImported: Boolean = false,
    val installedAt: Long = System.currentTimeMillis()
) {
    val sizeLabel: String
        get() {
            val mb = sizeBytes / (1024.0 * 1024.0)
            return if (mb >= 1.0) "%.1f MB".format(java.util.Locale.US, mb)
            else "${(sizeBytes / 1024L).coerceAtLeast(1L)} KB"
        }
}

@Immutable
data class ModelDownloadState(
    val modelId: String = "",
    val isDownloading: Boolean = false,
    val progress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val statusText: String = "",
    val error: String? = null
)

@Immutable
data class EngineTestResult(
    val isTesting: Boolean = false,
    val engineLabel: String = "",
    val bestMoveSan: String = "",
    val evalText: String = "",
    val depthInfo: String = "",
    val elapsedMs: Long = 0L,
    val isSuccess: Boolean = false,
    val error: String? = null
)

/**
 * Curated catalog of verified, mobile-optimized ONNX neural network weights
 * for Maia-3 and Leela Chess Zero (Lc0), downloadable directly inside ChessLens.
 */
object MobileEngineCatalog {
    val DOWNLOADABLE_MODELS: List<DownloadableEngineModel> = listOf(
        DownloadableEngineModel(
            id = "maia3_5m_fp16",
            displayName = "Maia-3 5M (Mobil FP16)",
            versionTag = "Maia-3 • 5M",
            engineFamily = LocalEngineType.MAIA3_ONNX,
            sizeLabel = "10.8 MB",
            approxBytes = 11_324_620L,
            descriptionTr = "Telefonlar için en hızlı Maia-3 Chessformer ağı. 600–2600 Elo arası insan hamlelerini anında tahmin eder.",
            recommendedBadge = "Mobil Önerilen",
            downloadUrl = "https://huggingface.co/bqrio/maia3-onnx/resolve/main/maia3-5m.fp16.onnx",
            fileName = "maia3-5m.fp16.onnx"
        ),
        DownloadableEngineModel(
            id = "maia3_23m_fp16",
            displayName = "Maia-3 23M (Dengeli FP16)",
            versionTag = "Maia-3 • 23M",
            engineFamily = LocalEngineType.MAIA3_ONNX,
            sizeLabel = "45.8 MB",
            approxBytes = 48_024_780L,
            descriptionTr = "Daha yüksek insan benzerliği sunan orta boy Maia-3 ağı. Orta ve üst segment telefonlar için ideal.",
            recommendedBadge = "Yüksek Hassasiyet",
            downloadUrl = "https://huggingface.co/bqrio/maia3-onnx/resolve/main/maia3-23m.fp16.onnx",
            fileName = "maia3-23m.fp16.onnx"
        ),
        DownloadableEngineModel(
            id = "lc0_t1_256x10",
            displayName = "Leela Chess Zero (T1-256x10)",
            versionTag = "Lc0 • T1 Mobil",
            engineFamily = LocalEngineType.LC0_ONNX,
            sizeLabel = "37.1 MB",
            approxBytes = 38_902_169L,
            descriptionTr = "Telefon CPU'su için optimize edilmiş damıtılmış Leela Transformer ağı. Konumsal ve stratejik fikirlerde çok güçlüdür.",
            recommendedBadge = "Mobil Lc0",
            downloadUrl = "https://huggingface.co/lczerolens/t1-256x10-distilled-swa-2432500/resolve/main/model.onnx",
            fileName = "lc0-t1-256x10.onnx"
        ),
        DownloadableEngineModel(
            id = "lc0_maia_1500_lite",
            displayName = "Maia 1500 Lite (Lc0 ONNX)",
            versionTag = "Lc0 • 3.5 MB",
            engineFamily = LocalEngineType.LC0_ONNX,
            sizeLabel = "3.5 MB",
            approxBytes = 3_670_016L,
            descriptionTr = "Ultra hafif Leela mimarili Maia-1500 ağı. Eski telefonlarda bile 20 ms altında çalışır.",
            recommendedBadge = "Ultra Hafif",
            downloadUrl = "https://huggingface.co/cstr/maia-chess-onnx-opset15/resolve/main/maia-1500-opset15.onnx",
            fileName = "maia-1500-opset15.onnx"
        ),
        DownloadableEngineModel(
            id = "lc0_maia_1900_lite",
            displayName = "Maia 1900 Lite (Lc0 ONNX)",
            versionTag = "Lc0 • 3.5 MB",
            engineFamily = LocalEngineType.LC0_ONNX,
            sizeLabel = "3.5 MB",
            approxBytes = 3_670_016L,
            descriptionTr = "Kulüp / 1900 Elo seviyesinde insan hamlelerini tahmin eden ultra hafif Lc0 ONNX ağı.",
            recommendedBadge = null,
            downloadUrl = "https://huggingface.co/cstr/maia-chess-onnx-opset15/resolve/main/maia-1900-opset15.onnx",
            fileName = "maia-1900-opset15.onnx"
        )
    )

    fun findById(id: String): DownloadableEngineModel? =
        DOWNLOADABLE_MODELS.firstOrNull { it.id == id }
}

/**
 * Shared terminal/draw/unavailable fallback helper used when native Stockfish or ONNX
 * inference cannot run or encounters an immediate end-of-game position.
 */
object EngineFallbackHelper {
    const val UNAVAILABLE_LABEL: String = "Motor başlatılamadı"

    fun unavailableResult(
        fen: String,
        reason: String = UNAVAILABLE_LABEL
    ): com.example.core.chess.CloudEvalResult =
        com.example.core.chess.CloudEvalResult(
            fen = fen,
            depth = 0,
            knodes = 0,
            lines = emptyList(),
            sourceLabel = reason
        )

    fun terminalOrDrawResultOrNull(
        fen: String,
        state: com.example.core.chess.BoardState,
        legalMoves: List<com.example.core.chess.ChessMove>
    ): com.example.core.chess.CloudEvalResult? {
        if (legalMoves.isEmpty()) {
            val inCheck = com.example.core.chess.ChessRulesEngine.isInCheck(state, state.sideToMove)
            val eval = if (inCheck) {
                val winCp = if (state.sideToMove == com.example.core.chess.PieceColor.BLACK) 10_000 else -10_000
                com.example.core.chess.Evaluation(
                    cp = winCp,
                    mate = if (state.sideToMove == com.example.core.chess.PieceColor.BLACK) 1 else -1,
                    depth = 99,
                    sourceLabel = "Mat"
                )
            } else {
                com.example.core.chess.Evaluation(cp = 0, mate = null, depth = 99, sourceLabel = "Pat")
            }
            return com.example.core.chess.CloudEvalResult(
                fen = fen,
                depth = 99,
                knodes = 0,
                lines = listOf(
                    com.example.core.chess.EngineLine(
                        pvRank = 1,
                        uciMoves = emptyList(),
                        sanMoves = emptyList(),
                        evaluation = eval,
                        styleTag = if (inCheck) "Mat" else "Pat"
                    )
                ),
                sourceLabel = eval.sourceLabel
            )
        }
        val insufficient = com.example.core.chess.ChessRulesEngine.isInsufficientMaterial(state)
        val fiftyMove = com.example.core.chess.ChessRulesEngine.isFiftyMoveDraw(state)
        if (insufficient || fiftyMove) {
            val drawLabel = if (insufficient) "Yetersiz Materyal" else "50 Hamle Berabere"
            val firstMove = legalMoves.first()
            val firstSan = com.example.core.chess.ChessRulesEngine.toSan(state, firstMove)
            val eval = com.example.core.chess.Evaluation(cp = 0, mate = null, depth = 99, sourceLabel = drawLabel)
            return com.example.core.chess.CloudEvalResult(
                fen = fen,
                depth = 99,
                knodes = 0,
                lines = listOf(
                    com.example.core.chess.EngineLine(
                        pvRank = 1,
                        uciMoves = listOf(firstMove.toUci()),
                        sanMoves = listOf(firstSan),
                        evaluation = eval,
                        styleTag = drawLabel
                    )
                ),
                sourceLabel = drawLabel
            )
        }
        return null
    }
}
