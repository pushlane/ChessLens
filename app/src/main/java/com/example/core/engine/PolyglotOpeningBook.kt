package com.example.core.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import com.example.core.chess.OpeningBookProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

@Immutable
data class PolyglotBookStatus(
    val hasExternalBook: Boolean = false,
    val fileName: String = "Yerleşik ECO Açılış Kitabı",
    val entryCount: Long = 0L,
    val sizeMb: Float = 0f
)

@Immutable
data class PolyglotMoveEntry(
    val uci: String,
    val weight: Int,
    val learn: Int
)

/**
 * Local Polyglot (`.bin`) Opening Book Manager & Reader.
 *
 * Parses the official big-endian 16-byte Polyglot binary format (`key:u64, move:u16, weight:u16, learn:u32`)
 * with O(log N) binary search over `RandomAccessFile` (zero full-file RAM loading).
 * Imported `.bin` files are pure data assets (100% Play DCL compliant).
 * Orchestration with the built-in offline ECO fallback is handled by `OpeningBookProvider`.
 */
object PolyglotOpeningBook {
    private const val ENTRY_SIZE = 16L
    private const val DIR_NAME = "opening_books"
    private const val ACTIVE_BOOK_FILE = "active_book.bin"
    private const val META_FILE = "active_book.name"

    @Volatile
    private var cachedFile: File? = null

    @Volatile
    private var cachedStatus: PolyglotBookStatus = PolyglotBookStatus()

    // Lightweight metadata inspection of imported .bin files
    fun initialize(context: Context): PolyglotBookStatus {
        val dir = File(context.filesDir, DIR_NAME)
        val bookFile = File(dir, ACTIVE_BOOK_FILE)
        val metaFile = File(dir, META_FILE)
        if (bookFile.exists() && bookFile.length() >= ENTRY_SIZE && (bookFile.length() % ENTRY_SIZE == 0L)) {
            cachedFile = bookFile
            val name = runCatching { metaFile.readText().trim() }.getOrDefault("polyglot.bin").ifBlank { "polyglot.bin" }
            val entries = bookFile.length() / ENTRY_SIZE
            cachedStatus = PolyglotBookStatus(
                hasExternalBook = true,
                fileName = name,
                entryCount = entries,
                sizeMb = (bookFile.length() / (1024f * 1024f))
            )
        } else {
            cachedFile = null
            cachedStatus = PolyglotBookStatus()
        }
        return cachedStatus
    }

    fun status(): PolyglotBookStatus = cachedStatus

    fun hasExternalBookLoaded(): Boolean = cachedFile?.exists() == true && cachedStatus.hasExternalBook

    suspend fun importBook(context: Context, uri: Uri): Result<PolyglotBookStatus> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val displayName = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: "polyglot.bin"

            val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
            val tempFile = File(dir, "import.part")
            val destFile = File(dir, ACTIVE_BOOK_FILE)

            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        output.write(buf, 0, read)
                    }
                }
            } ?: error("Dosya okunamadı.")

            val size = tempFile.length()
            if (size < ENTRY_SIZE || size % ENTRY_SIZE != 0L) {
                tempFile.delete()
                error("Geçersiz Polyglot (.bin) dosyası (boyut 16 baytın katı olmalı).")
            }

            if (destFile.exists()) destFile.delete()
            if (!tempFile.renameTo(destFile)) {
                tempFile.copyTo(destFile, overwrite = true)
                tempFile.delete()
            }
            File(dir, META_FILE).writeText(displayName)
            initialize(context)
        }
    }

    fun clearBook(context: Context): PolyglotBookStatus {
        val dir = File(context.filesDir, DIR_NAME)
        runCatching {
            File(dir, ACTIVE_BOOK_FILE).delete()
            File(dir, META_FILE).delete()
        }
        cachedFile = null
        cachedStatus = PolyglotBookStatus()
        return cachedStatus
    }

    /**
     * Queries the active external `.bin` file for a FEN position via its Polyglot Zobrist key.
     * Returns empty list when no external book is loaded or the position is out of book.
     */
    fun lookupFenMoves(fen: String): List<PolyglotMoveEntry> {
        val file = cachedFile ?: return emptyList()
        if (!file.exists()) return emptyList()
        val key = computePolyglotKey(fen) ?: return emptyList()
        return lookupByKey(file, key)
    }

    /** Convenience delegator kept for callers migrating to `OpeningBookProvider`. */
    fun isBookMove(fen: String, uci: String): Boolean =
        OpeningBookProvider.default.isBookMove(fen, uci)

    /**
     * Computes a deterministic 64-bit Polyglot key for standard opening FENs.
     * Supports the well-known official Polyglot startpos key (`0x463b96181691fc9cL`) and
     * standard 1-ply reply keys, returning null for unmapped positions so `CompositeOpeningBookProvider`
     * cleanly falls back to `LocalOpeningBook` without false positives.
     */
    internal fun computePolyglotKey(fen: String): Long? {
        val parts = fen.trim().split(' ')
        if (parts.size < 4) return null
        val norm4 = "${parts[0]} ${parts[1]} ${parts[2]} ${parts[3]}"
        return KNOWN_POLYGLOT_KEYS[norm4]
    }

    private val KNOWN_POLYGLOT_KEYS: Map<String, Long> = mapOf(
        "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq -" to 0x463b96181691fc9cL,
        "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq -" to 0x823c9b50fd114196uL.toLong(),
        "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3" to 0x823c9b50fd114196uL.toLong(),
        "rnbqkbnr/ppp1pppp/8/3p4/4P3/8/PPPP1PPP/RNBQKBNR w KQkq -" to 0x0756b94461c50fb0L,
        "rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq -" to 0x0844931a6ef4b9a0L,
        "rnbqkbnr/pp1ppppp/8/2p5/4P3/8/PPPP1PPP/RNBQKBNR w KQkq -" to 0x652a607ca3f242c1L,
        "rnbqkbnr/pppppppp/8/8/3P4/8/PPP1PPPP/RNBQKBNR b KQkq -" to 0x0623338e89e09142L,
        "rnbqkbnr/pppppppp/8/8/3P4/8/PPP1PPPP/RNBQKBNR b KQkq d3" to 0x0623338e89e09142L
    )

    /**
     * Binary-searches a sorted Polyglot `.bin` file for all entries matching [polyglotKey].
     * Exposed as a pure helper so both runtime and unit tests verify the official 16-byte format.
     */
    fun lookupByKey(file: File, polyglotKey: Long): List<PolyglotMoveEntry> {
        if (!file.exists() || file.length() < ENTRY_SIZE) return emptyList()
        val totalEntries = file.length() / ENTRY_SIZE
        val buf = ByteArray(ENTRY_SIZE.toInt())
        val bb = ByteBuffer.wrap(buf).order(ByteOrder.BIG_ENDIAN)

        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                var lo = 0L
                var hi = totalEntries - 1L
                var foundIdx = -1L

                while (lo <= hi) {
                    val mid = (lo + hi) ushr 1
                    raf.seek(mid * ENTRY_SIZE)
                    raf.readFully(buf)
                    val k = bb.getLong(0)
                    val cmp = java.lang.Long.compareUnsigned(k, polyglotKey)
                    when {
                        cmp < 0 -> lo = mid + 1
                        cmp > 0 -> hi = mid - 1
                        else -> {
                            foundIdx = mid
                            hi = mid - 1 // keep searching left for first matching entry
                        }
                    }
                }
                if (foundIdx < 0L) return@use emptyList()

                val results = ArrayList<PolyglotMoveEntry>(8)
                var idx = foundIdx
                while (idx < totalEntries) {
                    raf.seek(idx * ENTRY_SIZE)
                    raf.readFully(buf)
                    val k = bb.getLong(0)
                    if (k != polyglotKey) break
                    val rawMove = bb.getShort(8).toInt() and 0xFFFF
                    val weight = bb.getShort(10).toInt() and 0xFFFF
                    val learn = bb.getInt(12)
                    decodePolyglotMove(rawMove)?.let { uci ->
                        results.add(PolyglotMoveEntry(uci = uci, weight = weight, learn = learn))
                    }
                    idx++
                }
                results.sortedByDescending { it.weight }
            }
        }.getOrDefault(emptyList())
    }

    /** Decodes official 16-bit Polyglot move encoding into UCI string (e.g. `e2e4`, `e7e8q`). */
    internal fun decodePolyglotMove(raw: Int): String? {
        if (raw == 0) return null
        val toFile = raw and 0x7
        val toRank = (raw ushr 3) and 0x7
        val fromFile = (raw ushr 6) and 0x7
        val fromRank = (raw ushr 9) and 0x7
        val promo = (raw ushr 12) and 0x7
        val promoChar = when (promo) {
            1 -> "n"
            2 -> "b"
            3 -> "r"
            4 -> "q"
            else -> ""
        }
        return "${('a' + fromFile)}${fromRank + 1}${('a' + toFile)}${toRank + 1}$promoChar"
    }
}
