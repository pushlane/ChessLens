package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.chess.Evaluation
import com.example.core.chess.GameAnalysisSerializer
import com.example.core.chess.MoveQuality
import com.example.core.chess.PgnParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppResourcesAndSerializationTest {

    @Test
    fun `application resources expose expected app name and config`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("ChessLens", appName)
        assertTrue(com.example.core.AppChangelog.CURRENT_VERSION.startsWith("v"))
    }

    @Test
    fun `permanent analysis json roundtrip preserves evals and qualities`() {
        val pgn = "1. e4 e5 2. Nf3 Nc6 3. Bb5 a6"
        val parsed = PgnParser.parseGame(pgn)
        val enriched = parsed.nodes.mapIndexed { idx, node ->
            when (idx) {
                0 -> node.copy(evaluation = Evaluation(cp = 20, depth = 12, sourceLabel = "Lichess"))
                1 -> node.copy(
                    evaluation = Evaluation(cp = 25, depth = 14, sourceLabel = "Lichess"),
                    quality = MoveQuality.BOOK,
                    cpLoss = 0,
                    bestMoveUci = "e2e4",
                    bestMoveSan = "e4"
                )
                3 -> node.copy(
                    evaluation = Evaluation(cp = -280, depth = 16, sourceLabel = "Yerel Motor"),
                    quality = MoveQuality.BLUNDER,
                    cpLoss = 305,
                    bestMoveUci = "d2d4",
                    bestMoveSan = "d4",
                    bestLineUci = listOf("d2d4", "e5d4")
                )
                else -> node
            }
        }

        val serialized = GameAnalysisSerializer.serializeMainLine(enriched)
        assertTrue(serialized.isNotBlank())

        val restored = PgnParser.parseGame(pgn, analysisJson = serialized)
        assertEquals(25, restored.nodes[1].evaluation?.cp)
        assertEquals(MoveQuality.BOOK, restored.nodes[1].quality)
        assertEquals(-280, restored.nodes[3].evaluation?.cp)
        assertEquals(MoveQuality.BLUNDER, restored.nodes[3].quality)
        assertEquals(305, restored.nodes[3].cpLoss)
        assertEquals("d4", restored.nodes[3].bestMoveSan)
        assertEquals("d2d4", restored.nodes[3].bestMoveUci)
    }
}
