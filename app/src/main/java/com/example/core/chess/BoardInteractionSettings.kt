package com.example.core.chess

import com.example.core.audio.SoundPack

/**
 * Lichess-inspired board interaction & animation preferences (#30) + sound pack (#27).
 */
enum class BoardInputMode(val titleTr: String, val subtitleTr: String) {
    BOTH("Tıkla + Sürükle", "İki yöntemle de hamle yap"),
    TAP_ONLY("Yalnızca Tıkla", "Yanlış sürüklemeyi engeller"),
    DRAG_ONLY("Yalnızca Sürükle", "Hızlı taş sürükleme modu")
}

enum class PieceAnimationSpeed(val titleTr: String, val durationMs: Int) {
    OFF("Kapalı", 0),
    FAST("Hızlı", 90),
    NORMAL("Normal", 180),
    SLOW("Yavaş", 300)
}

data class BoardInteractionSettings(
    val soundPack: SoundPack = SoundPack.STANDARD,
    val inputMode: BoardInputMode = BoardInputMode.BOTH,
    val confirmMove: Boolean = false,
    val animationSpeed: PieceAnimationSpeed = PieceAnimationSpeed.NORMAL
)
