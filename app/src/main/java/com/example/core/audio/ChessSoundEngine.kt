package com.example.core.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.example.R
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Official Lichess sound packs bundled verbatim from lichess-org/lila (standard & lisp).
 * Enum names (STANDARD, WOOD, SILENT) are preserved for seamless DataStore compatibility.
 */
enum class SoundPack(val titleTr: String, val subtitleTr: String) {
    STANDARD("Lichess Standart", "Resmi Lichess standart taş sesleri (birebir)"),
    WOOD("Lichess Lisp", "Resmi Lichess Lisp ahşap taş sesleri"),
    SILENT("Sessiz", "Tüm tahta ve bulmaca sesleri kapalı")
}

enum class ChessSoundEvent {
    MOVE,
    CAPTURE,
    CASTLE,
    CHECK,
    PROMOTE,
    CORRECT,
    WRONG,
    GAME_END
}

/**
 * Ultra-low-latency SoundPool playback engine using the authentic official Lichess MP3 files
 * (`res/raw/lichess_std_*.mp3` and `res/raw/lichess_lisp_*.mp3`).
 *
 * Eliminates AudioTrack thread blocking (`Thread.sleep`), native AudioTrack exhaustion on fast
 * move scrubbing, and artificial sine-wave tones.
 */
object ChessSoundEngine {

    private const val MIN_PLAY_INTERVAL_NS = 32_000_000L // 32ms scrub rate-limiter

    @Volatile
    var activePack: SoundPack = SoundPack.STANDARD

    @Volatile
    private var soundPool: SoundPool? = null

    private val initialized = AtomicBoolean(false)
    private val lastPlayedNs = AtomicLong(0L)
    private val soundIds = ConcurrentHashMap<Int, Int>() // resId -> soundPool sampleId
    private val loadedSamples = ConcurrentHashMap<Int, Boolean>() // sampleId -> ready

    fun init(context: Context) {
        if (!initialized.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val pool = SoundPool.Builder()
                .setMaxStreams(4)
                .setAudioAttributes(attrs)
                .build()
            pool.setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0) {
                    loadedSamples[sampleId] = true
                }
            }
            soundPool = pool

            val rawResources = intArrayOf(
                R.raw.lichess_std_move,
                R.raw.lichess_std_capture,
                R.raw.lichess_std_genericnotify,
                R.raw.lichess_std_confirmation,
                R.raw.lichess_std_error,
                R.raw.lichess_lisp_move,
                R.raw.lichess_lisp_capture,
                R.raw.lichess_lisp_check,
                R.raw.lichess_lisp_genericnotify,
                R.raw.lichess_lisp_victory,
                R.raw.lichess_lisp_error
            )
            for (resId in rawResources) {
                val sid = pool.load(appContext, resId, 1)
                if (sid != 0) {
                    soundIds[resId] = sid
                }
            }
        }
    }

    /**
     * Plays the exact authentic Lichess sound for a SAN move (used for move list scrubbing,
     * auto-play, and board moves).
     */
    fun playForSan(san: String, pack: SoundPack = activePack) {
        if (pack == SoundPack.SILENT || san.isBlank()) return
        val isCapture = san.indexOf('x') >= 0
        val isMate = san.endsWith('#')
        val isCheck = !isMate && san.endsWith('+')
        val isCastle = san.startsWith("O-O")
        val isPromote = san.indexOf('=') >= 0

        val event = when {
            isMate -> ChessSoundEvent.GAME_END
            isCheck -> if (pack == SoundPack.STANDARD && isCapture) ChessSoundEvent.CAPTURE else ChessSoundEvent.CHECK
            isCapture -> ChessSoundEvent.CAPTURE
            isCastle -> ChessSoundEvent.CASTLE
            isPromote -> ChessSoundEvent.PROMOTE
            else -> ChessSoundEvent.MOVE
        }
        play(event, pack)
    }

    fun play(event: ChessSoundEvent, pack: SoundPack = activePack) {
        if (pack == SoundPack.SILENT) return
        val pool = soundPool ?: return

        val nowNs = System.nanoTime()
        val prevNs = lastPlayedNs.get()
        val isPriorityEvent = event == ChessSoundEvent.CORRECT ||
            event == ChessSoundEvent.WRONG ||
            event == ChessSoundEvent.GAME_END
        if (!isPriorityEvent && (nowNs - prevNs) < MIN_PLAY_INTERVAL_NS) {
            return
        }
        lastPlayedNs.set(nowNs)

        val resId = resolveRawResource(event, pack)
        val sampleId = soundIds[resId] ?: return
        if (loadedSamples[sampleId] != true) return

        val volume = when (event) {
            ChessSoundEvent.MOVE, ChessSoundEvent.CASTLE -> 0.92f
            ChessSoundEvent.CAPTURE, ChessSoundEvent.CHECK, ChessSoundEvent.PROMOTE -> 0.98f
            ChessSoundEvent.CORRECT, ChessSoundEvent.WRONG, ChessSoundEvent.GAME_END -> 0.88f
        }
        runCatching {
            pool.play(sampleId, volume, volume, 1, 0, 1.0f)
        }
    }

    internal fun resolveRawResource(event: ChessSoundEvent, pack: SoundPack): Int = when (pack) {
        SoundPack.STANDARD -> when (event) {
            ChessSoundEvent.MOVE, ChessSoundEvent.CASTLE -> R.raw.lichess_std_move
            ChessSoundEvent.CAPTURE, ChessSoundEvent.PROMOTE -> R.raw.lichess_std_capture
            // In Lichess Standard, Check.mp3 is intentionally silent and falls back to the move sound
            ChessSoundEvent.CHECK -> R.raw.lichess_std_move
            ChessSoundEvent.CORRECT -> R.raw.lichess_std_confirmation
            ChessSoundEvent.WRONG -> R.raw.lichess_std_error
            ChessSoundEvent.GAME_END -> R.raw.lichess_std_genericnotify
        }
        SoundPack.WOOD -> when (event) {
            ChessSoundEvent.MOVE, ChessSoundEvent.CASTLE -> R.raw.lichess_lisp_move
            ChessSoundEvent.CAPTURE, ChessSoundEvent.PROMOTE -> R.raw.lichess_lisp_capture
            ChessSoundEvent.CHECK -> R.raw.lichess_lisp_check
            ChessSoundEvent.CORRECT -> R.raw.lichess_lisp_victory
            ChessSoundEvent.WRONG -> R.raw.lichess_lisp_error
            ChessSoundEvent.GAME_END -> R.raw.lichess_lisp_genericnotify
        }
        SoundPack.SILENT -> 0
    }
}
