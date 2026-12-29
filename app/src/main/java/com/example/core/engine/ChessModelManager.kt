package com.example.core.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Manages mobile-optimized ONNX neural network chess weights stored privately in
 * `context.filesDir/chess_models/`:
 *  - 1-tap in-app download of Maia-3 (5M/23M) and Leela Chess Zero (T1-256x10 / Maia Lite)
 *  - Zero-permission device import via Android SAF (`OpenDocument`) for custom `.onnx` files
 *  - Atomic file staging, ONNX graph verification, cancellation, and cleanup.
 */
class ChessModelManager(
    private val context: Context,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
) {
    companion object {
        private val SAFE_FILENAME_REGEX = Regex("[^a-zA-Z0-9._-]")
    }

    private val modelsDir: File = File(context.filesDir, "chess_models").apply { mkdirs() }
    private val manifestFile: File = File(modelsDir, "models_manifest.json")

    private val _installedModels = MutableStateFlow<List<InstalledOnnxModel>>(emptyList())
    val installedModels: StateFlow<List<InstalledOnnxModel>> = _installedModels.asStateFlow()

    private val _downloadState = MutableStateFlow(ModelDownloadState())
    val downloadState: StateFlow<ModelDownloadState> = _downloadState.asStateFlow()

    @Volatile
    private var activeDownloadJob: Job? = null

    init {
        reloadInstalledModels()
    }

    fun reloadInstalledModels() {
        val loaded = readManifest().filter { File(it.filePath).exists() && File(it.filePath).length() > 1024L }
        _installedModels.value = loaded
    }

    fun getModelById(id: String): InstalledOnnxModel? =
        _installedModels.value.firstOrNull { it.id == id }

    fun findBestModelForFamily(family: LocalEngineType, preferredId: String): InstalledOnnxModel? {
        val list = _installedModels.value
        val byPreferred = list.firstOrNull {
            it.id == preferredId && (family == LocalEngineType.CUSTOM_ONNX && it.isCustomImported || it.engineFamily == family)
        }
        if (byPreferred != null) return byPreferred
        return when (family) {
            LocalEngineType.CUSTOM_ONNX -> list.firstOrNull { it.isCustomImported }
            else -> list.firstOrNull { it.engineFamily == family }
        }
    }

    fun cancelDownload() {
        activeDownloadJob?.cancel()
        activeDownloadJob = null
        _downloadState.value = ModelDownloadState()
    }

    suspend fun downloadCatalogModel(model: DownloadableEngineModel): Result<InstalledOnnxModel> =
        withContext(Dispatchers.IO) {
            activeDownloadJob = currentCoroutineContext()[Job]
            val targetFile = File(modelsDir, model.fileName)
            val partFile = File(modelsDir, "${model.fileName}.part")

            _downloadState.value = ModelDownloadState(
                modelId = model.id,
                isDownloading = true,
                progress = 0f,
                downloadedBytes = 0L,
                totalBytes = model.approxBytes,
                statusText = "${model.displayName} indiriliyor..."
            )

            try {
                val request = Request.Builder()
                    .url(model.downloadUrl)
                    .header("User-Agent", "ChessLens-Android/2.1")
                    .get()
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("Sunucu hatası (HTTP ${response.code}). İnternet bağlantını kontrol et.")
                    }
                    val body = response.body ?: throw IllegalStateException("Boş yanıt alındı.")
                    val total = body.contentLength().takeIf { it > 0L } ?: model.approxBytes

                    body.byteStream().use { input ->
                        FileOutputStream(partFile).use { output ->
                            val buffer = ByteArray(32 * 1024)
                            var downloaded = 0L
                            var lastEmit = 0L
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmit > 140L || downloaded >= total) {
                                    lastEmit = now
                                    val progress = (downloaded.toFloat() / total.coerceAtLeast(1L)).coerceIn(0f, 0.96f)
                                    _downloadState.value = ModelDownloadState(
                                        modelId = model.id,
                                        isDownloading = true,
                                        progress = progress,
                                        downloadedBytes = downloaded,
                                        totalBytes = total,
                                        statusText = "${formatMb(downloaded)} / ${formatMb(total)}"
                                    )
                                }
                            }
                            output.flush()
                        }
                    }
                }

                _downloadState.value = _downloadState.value.copy(
                    progress = 0.98f,
                    statusText = "ONNX modeli doğrulanıyor..."
                )

                val inspection = OnnxChessEngine.inspectModel(partFile).getOrElse { err ->
                    partFile.delete()
                    throw IllegalStateException("İndirilen dosya doğrulanamadı: ${err.localizedMessage ?: "Bilinmeyen hata"}")
                }

                if (targetFile.exists()) targetFile.delete()
                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }

                val installed = InstalledOnnxModel(
                    id = model.id,
                    displayName = model.displayName,
                    engineFamily = model.engineFamily,
                    filePath = targetFile.absolutePath,
                    sizeBytes = targetFile.length(),
                    detectedArchitecture = inspection.architectureBadge,
                    isCustomImported = false,
                    installedAt = System.currentTimeMillis()
                )
                upsertManifestModel(installed)
                _downloadState.value = ModelDownloadState()
                Result.success(installed)
            } catch (e: CancellationException) {
                partFile.delete()
                _downloadState.value = ModelDownloadState()
                throw e
            } catch (e: Exception) {
                partFile.delete()
                _downloadState.value = ModelDownloadState(
                    modelId = model.id,
                    isDownloading = false,
                    error = e.localizedMessage ?: "İndirme başarısız oldu."
                )
                Result.failure(e)
            } finally {
                activeDownloadJob = null
            }
        }

    /**
     * Imports a user-selected local `.onnx` model file via Android Storage Access Framework (SAF).
     * Zero storage permissions needed; validates the ONNX graph before activating.
     */
    suspend fun importLocalModelFromUri(uri: Uri): Result<InstalledOnnxModel> = withContext(Dispatchers.IO) {
        val rawFileName = resolveDisplayName(uri) ?: "ozel_motor_${System.currentTimeMillis()}.onnx"
        val lower = rawFileName.lowercase()

        if (lower.endsWith(".pb.gz") || lower.endsWith(".pb")) {
            return@withContext Result.failure(
                IllegalArgumentException(
                    "'.pb.gz' Leela ağırlık dosyası doğrudan ONNX değildir. Uygulama içinden hazır mobil Lc0 ONNX'i tek dokunuşla indirebilir veya 'leela2onnx' ile .onnx formatına çevirip seçebilirsin."
                )
            )
        }
        if (lower.endsWith(".exe") || lower.endsWith(".apk") || lower.endsWith(".so") || lower.endsWith(".bin")) {
            return@withContext Result.failure(
                IllegalArgumentException(
                    "Android 10+ güvenlik politikası harici çalıştırılabilir ikili dosyaların dışarıdan yüklenmesini engeller. Stockfish 18+ uygulamaya gömülü hazırdır; cihazdan yalnızca .onnx sinir ağı ağırlığı ekleyebilirsin."
                )
            )
        }
        if (!lower.endsWith(".onnx")) {
            return@withContext Result.failure(
                IllegalArgumentException("Lütfen '.onnx' uzantılı bir satranç sinir ağı dosyası seç (Maia-3, Maia veya Lc0 ONNX).")
            )
        }

        val id = "custom_${UUID.randomUUID().toString().take(8)}"
        val safeName = rawFileName.replace(SAFE_FILENAME_REGEX, "_")
        val destFile = File(modelsDir, "${id}_$safeName")

        try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("Seçilen dosya okunamadı.")
            stream.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                    output.flush()
                }
            }

            val inspection = OnnxChessEngine.inspectModel(destFile).getOrElse { err ->
                destFile.delete()
                throw IllegalArgumentException("ONNX modeli geçersiz veya desteklenmiyor: ${err.localizedMessage ?: "Bilinmeyen format"}")
            }

            val cleanTitle = rawFileName.removeSuffix(".onnx").replace('_', ' ').replace('-', ' ')
                .take(36).ifBlank { "Özel ONNX Motoru" }

            val installed = InstalledOnnxModel(
                id = id,
                displayName = cleanTitle,
                engineFamily = inspection.detectedFamily,
                filePath = destFile.absolutePath,
                sizeBytes = destFile.length(),
                detectedArchitecture = "${inspection.architectureBadge} • ${inspection.inputSummary}",
                isCustomImported = true,
                installedAt = System.currentTimeMillis()
            )
            upsertManifestModel(installed)
            Result.success(installed)
        } catch (e: CancellationException) {
            destFile.delete()
            throw e
        } catch (e: Exception) {
            destFile.delete()
            Result.failure(e)
        }
    }

    suspend fun deleteModel(modelId: String) = withContext(Dispatchers.IO) {
        val current = _installedModels.value
        val target = current.firstOrNull { it.id == modelId } ?: return@withContext
        OnnxChessEngine.releaseSession()
        runCatching { File(target.filePath).delete() }
        val updated = current.filterNot { it.id == modelId }
        writeManifest(updated)
        _installedModels.value = updated
    }

    fun clearDownloadError() {
        _downloadState.value = _downloadState.value.copy(error = null)
    }

    private fun upsertManifestModel(model: InstalledOnnxModel) {
        val updated = _installedModels.value.filterNot { it.id == model.id } + model
        writeManifest(updated)
        _installedModels.value = updated
    }

    private fun readManifest(): List<InstalledOnnxModel> {
        if (!manifestFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(manifestFile.readText())
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                InstalledOnnxModel(
                    id = o.optString("id"),
                    displayName = o.optString("displayName"),
                    engineFamily = LocalEngineType.fromNameOrDefault(o.optString("engineFamily")),
                    filePath = o.optString("filePath"),
                    sizeBytes = o.optLong("sizeBytes", 0L),
                    detectedArchitecture = o.optString("detectedArchitecture", "ONNX"),
                    isCustomImported = o.optBoolean("isCustomImported", false),
                    installedAt = o.optLong("installedAt", 0L)
                ).takeIf { it.id.isNotBlank() && it.filePath.isNotBlank() }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeManifest(list: List<InstalledOnnxModel>) {
        runCatching {
            val arr = JSONArray()
            list.forEach { m ->
                arr.put(
                    JSONObject().apply {
                        put("id", m.id)
                        put("displayName", m.displayName)
                        put("engineFamily", m.engineFamily.name)
                        put("filePath", m.filePath)
                        put("sizeBytes", m.sizeBytes)
                        put("detectedArchitecture", m.detectedArchitecture)
                        put("isCustomImported", m.isCustomImported)
                        put("installedAt", m.installedAt)
                    }
                )
            }
            manifestFile.writeText(arr.toString())
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun formatMb(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return "%.1f MB".format(java.util.Locale.US, mb)
    }
}
