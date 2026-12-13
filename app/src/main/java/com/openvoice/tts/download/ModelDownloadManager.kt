package com.openvoice.tts.download

import android.content.Context
import android.net.Uri
import android.util.Log
import com.openvoice.tts.data.TtsPreferencesRepository
import com.openvoice.tts.model.TtsLanguage
import com.openvoice.tts.model.TtsModelCatalog
import com.openvoice.tts.model.TtsModelSpec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

sealed interface ModelDownloadState {
    data object Idle : ModelDownloadState
    data class Downloading(val bytesDownloaded: Long, val totalBytes: Long) : ModelDownloadState {
        val progress: Float
            get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else -1f
    }
    data object Extracting : ModelDownloadState
    data class Error(val message: String) : ModelDownloadState
}

/**
 * Manages downloading, extracting (`.tar.bz2` / `.tar.gz`), verifying, and deleting
 * publicly available Sherpa-ONNX TTS voice models inside `context.filesDir/models/`.
 */
class ModelDownloadManager(
    private val context: Context,
    private val prefs: TtsPreferencesRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    val modelsRootDir: File
        get() = File(context.filesDir, "models").apply { mkdirs() }

    private val _downloadStates = MutableStateFlow<Map<String, ModelDownloadState>>(emptyMap())
    val downloadStates: StateFlow<Map<String, ModelDownloadState>> = _downloadStates.asStateFlow()

    private val _installedModelIds = MutableStateFlow<Set<String>>(emptySet())
    val installedModelIds: StateFlow<Set<String>> = _installedModelIds.asStateFlow()

    init {
        refreshInstalledModels()
    }

    fun getModelDir(modelId: String): File = File(modelsRootDir, modelId)

    fun isModelInstalled(modelId: String): Boolean {
        val dir = getModelDir(modelId)
        if (!dir.isDirectory) return false
        return File(dir, MARKER_FILE).isFile && hasOnnxFiles(dir)
    }

    fun refreshInstalledModels() {
        val installed = modelsRootDir.listFiles()
            ?.filter { it.isDirectory && isModelInstalled(it.name) }
            ?.map { it.name }
            ?.toSet()
            ?: emptySet()
        _installedModelIds.value = installed
    }

    fun getInstalledModels(customModels: List<TtsModelSpec>): List<TtsModelSpec> {
        val installed = _installedModelIds.value
        val all = TtsModelCatalog.builtInModels + customModels
        return all.filter { it.id in installed }
    }

    /**
     * Resolves the best installed model for [language], preferring the user's selected model
     * and falling back to any other installed model that supports [language].
     */
    fun resolveInstalledModelForLanguage(
        language: TtsLanguage,
        preferredModelId: String,
        customModels: List<TtsModelSpec>,
    ): TtsModelSpec? {
        val all = TtsModelCatalog.builtInModels + customModels
        val preferred = all.firstOrNull {
            it.id == preferredModelId && it.supports(language) && isModelInstalled(it.id)
        }
        if (preferred != null) return preferred
        return all.firstOrNull { it.supports(language) && isModelInstalled(it.id) }
    }

    fun getModelDiskUsageBytes(modelId: String): Long {
        val dir = getModelDir(modelId)
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun getTotalDiskUsageBytes(): Long {
        if (!modelsRootDir.exists()) return 0L
        return modelsRootDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun startDownload(spec: TtsModelSpec) {
        if (activeJobs[spec.id]?.isActive == true) return
        if (spec.downloadUrl.isBlank() && spec.downloadFiles.isEmpty()) {
            setState(spec.id, ModelDownloadState.Error("다운로드 URL이 비어 있습니다."))
            return
        }

        val job = scope.launch {
            val tempArchive = File(context.cacheDir, "${spec.id}.download")
            val stagingDir = File(modelsRootDir, "${spec.id}.staging")
            val finalDir = getModelDir(spec.id)

            try {
                setState(spec.id, ModelDownloadState.Downloading(0L, -1L))
                stagingDir.deleteRecursively()
                stagingDir.mkdirs()

                if (spec.downloadFiles.isNotEmpty()) {
                    downloadMultipleFiles(spec, stagingDir)
                } else {
                    downloadToFile(spec.id, spec.downloadUrl, tempArchive)
                    if (!isActive) throw CancellationException()

                    setState(spec.id, ModelDownloadState.Extracting)
                    FileInputStream(tempArchive).use { fis ->
                        extractArchive(
                            inputStream = fis,
                            fileNameHint = spec.downloadUrl,
                            destinationDir = stagingDir,
                        )
                    }
                }

                if (!isActive) throw CancellationException()

                if (!hasOnnxFiles(stagingDir)) {
                    throw IllegalStateException("다운로드된 파일에서 ONNX 모델을 찾을 수 없습니다.")
                }

                File(stagingDir, MARKER_FILE).writeText("ok")
                finalDir.deleteRecursively()
                if (!stagingDir.renameTo(finalDir)) {
                    stagingDir.copyRecursively(finalDir, overwrite = true)
                    stagingDir.deleteRecursively()
                }

                refreshInstalledModels()
                autoSelectIfFirstForLanguage(spec)
                setState(spec.id, ModelDownloadState.Idle)
            } catch (ce: CancellationException) {
                Log.i(TAG, "Download cancelled for ${spec.id}")
                setState(spec.id, ModelDownloadState.Idle)
                stagingDir.deleteRecursively()
            } catch (t: Throwable) {
                Log.e(TAG, "Download/extract failed for ${spec.id}", t)
                setState(spec.id, ModelDownloadState.Error(t.message ?: "다운로드 중 오류가 발생했습니다."))
                stagingDir.deleteRecursively()
            } finally {
                tempArchive.delete()
                activeJobs.remove(spec.id)
            }
        }

        activeJobs[spec.id] = job
    }

    fun importLocalArchive(spec: TtsModelSpec, uri: Uri) {
        if (activeJobs[spec.id]?.isActive == true) return

        val job = scope.launch {
            val stagingDir = File(modelsRootDir, "${spec.id}.staging")
            val finalDir = getModelDir(spec.id)
            try {
                setState(spec.id, ModelDownloadState.Extracting)
                stagingDir.deleteRecursively()
                stagingDir.mkdirs()

                val stream = context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("선택한 파일을 열 수 없습니다.")
                stream.use { input ->
                    extractArchive(
                        inputStream = input,
                        fileNameHint = uri.lastPathSegment ?: "model.tar.bz2",
                        destinationDir = stagingDir,
                    )
                }

                if (!hasOnnxFiles(stagingDir)) {
                    throw IllegalStateException("선택한 압축 파일에서 ONNX 모델을 찾을 수 없습니다.")
                }

                File(stagingDir, MARKER_FILE).writeText("ok")
                finalDir.deleteRecursively()
                if (!stagingDir.renameTo(finalDir)) {
                    stagingDir.copyRecursively(finalDir, overwrite = true)
                    stagingDir.deleteRecursively()
                }

                prefs.addCustomModel(spec)
                refreshInstalledModels()
                autoSelectIfFirstForLanguage(spec)
                setState(spec.id, ModelDownloadState.Idle)
            } catch (t: Throwable) {
                Log.e(TAG, "Local archive import failed for ${spec.id}", t)
                setState(spec.id, ModelDownloadState.Error(t.message ?: "파일 가져오기 실패"))
                stagingDir.deleteRecursively()
            } finally {
                activeJobs.remove(spec.id)
            }
        }
        activeJobs[spec.id] = job
    }

    fun cancelDownload(modelId: String) {
        activeJobs[modelId]?.cancel()
        activeJobs.remove(modelId)
        setState(modelId, ModelDownloadState.Idle)
    }

    suspend fun deleteModel(spec: TtsModelSpec) = withContext(Dispatchers.IO) {
        cancelDownload(spec.id)
        getModelDir(spec.id).deleteRecursively()
        if (spec.isCustom) {
            prefs.removeCustomModel(spec.id)
        }
        refreshInstalledModels()
        setState(spec.id, ModelDownloadState.Idle)
    }

    private suspend fun autoSelectIfFirstForLanguage(spec: TtsModelSpec) {
        val current = prefs.getSnapshot()
        for (lang in spec.languages) {
            val currentId = current.activeModelId(lang)
            if (!isModelInstalled(currentId)) {
                prefs.setActiveModel(lang, spec.id, 0)
            }
        }
    }

    private suspend fun downloadMultipleFiles(spec: TtsModelSpec, stagingDir: File) {
        val approxTotalBytes = if (spec.approxSizeMb > 0) spec.approxSizeMb.toLong() * 1024L * 1024L else -1L
        var accumulatedBytes = 0L

        for (asset in spec.downloadFiles) {
            val outFile = File(stagingDir, asset.fileName)
            outFile.parentFile?.mkdirs()
            val downloadedForFile = downloadToFile(
                modelId = spec.id,
                url = asset.url,
                target = outFile,
                baseDownloaded = accumulatedBytes,
                knownTotalBytes = approxTotalBytes,
            )
            accumulatedBytes += downloadedForFile
        }
    }

    private suspend fun downloadToFile(
        modelId: String,
        url: String,
        target: File,
        baseDownloaded: Long = 0L,
        knownTotalBytes: Long = -1L,
    ): Long {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "OpenVoiceTTS-Android/1.0")
            .build()

        okHttp.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code}: 모델 다운로드 실패 (${target.name})")
            }
            val body = response.body ?: throw IllegalStateException("서버 응답이 비어 있습니다.")
            val fileTotal = body.contentLength()
            val reportedTotal = if (knownTotalBytes > 0L) knownTotalBytes else fileTotal
            var downloaded = 0L
            var lastEmitTime = 0L

            body.byteStream().use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read

                        val now = System.currentTimeMillis()
                        if (now - lastEmitTime >= 120L || downloaded == fileTotal) {
                            lastEmitTime = now
                            setState(
                                modelId,
                                ModelDownloadState.Downloading(
                                    bytesDownloaded = baseDownloaded + downloaded,
                                    totalBytes = reportedTotal,
                                ),
                            )
                        }
                    }
                    output.flush()
                }
            }
            return downloaded
        }
    }

    private fun extractArchive(inputStream: InputStream, fileNameHint: String, destinationDir: File) {
        val buffered = BufferedInputStream(inputStream, 64 * 1024)
        val lower = fileNameHint.lowercase()
        val decompressed: InputStream = when {
            lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> GZIPInputStream(buffered)
            else -> BZip2CompressorInputStream(buffered, true)
        }

        val canonicalDest = destinationDir.canonicalPath
        TarArchiveInputStream(decompressed).use { tar ->
            while (true) {
                val entry = tar.nextEntry ?: break
                val outFile = File(destinationDir, entry.name)
                val canonicalOut = outFile.canonicalPath
                // Zip-Slip protection
                if (!canonicalOut.startsWith(canonicalDest + File.separator) && canonicalOut != canonicalDest) {
                    throw SecurityException("잘못된 압축 경로가 감지되었습니다: ${entry.name}")
                }

                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            val n = tar.read(buf)
                            if (n <= 0) break
                            fos.write(buf, 0, n)
                        }
                    }
                }
            }
        }
    }

    private fun hasOnnxFiles(dir: File): Boolean =
        dir.walkTopDown().any { it.isFile && it.name.endsWith(".onnx") }

    private fun setState(modelId: String, state: ModelDownloadState) {
        _downloadStates.update { current ->
            if (state is ModelDownloadState.Idle) current - modelId else current + (modelId to state)
        }
    }

    companion object {
        private const val TAG = "ModelDownloadManager"
        private const val MARKER_FILE = ".installed"
    }
}
