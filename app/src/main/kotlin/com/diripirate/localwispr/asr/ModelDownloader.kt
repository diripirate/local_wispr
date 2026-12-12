package com.diripirate.localwispr.asr

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

sealed class DownloadState {
    data object Idle : DownloadState()
    data class Downloading(val progress: Float, val downloadedMb: Int, val totalMb: Int) : DownloadState()
    data object Extracting : DownloadState()
    data object Installed : DownloadState()
    data class Error(val message: String) : DownloadState()
}

object ModelDownloader {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val activeCalls = ConcurrentHashMap<String, Call>()
    private val _states = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val states: StateFlow<Map<String, DownloadState>> = _states.asStateFlow()

    fun modelsRoot(ctx: Context): File = File(ctx.applicationContext.filesDir, "models")

    fun modelDir(ctx: Context, model: LocalAsrModel): File = File(modelsRoot(ctx), model.archive)

    fun isInstalled(ctx: Context, model: LocalAsrModel): Boolean {
        val dir = modelDir(ctx, model)
        if (!dir.exists() || !dir.isDirectory) return false
        return dir.listFiles()?.any { it.name.endsWith("tokens.txt") } == true
    }

    fun installedModels(ctx: Context): List<LocalAsrModel> =
        ModelCatalog.models.filter { isInstalled(ctx, it) }

    fun refreshStates(ctx: Context) {
        val current = _states.value.toMutableMap()
        for (model in ModelCatalog.models) {
            val prev = current[model.id]
            if (prev is DownloadState.Downloading || prev is DownloadState.Extracting) continue
            current[model.id] = if (isInstalled(ctx, model)) DownloadState.Installed else DownloadState.Idle
        }
        _states.value = current
    }

    fun startDownload(
        ctx: Context,
        model: LocalAsrModel,
        onFinished: ((Boolean) -> Unit)? = null,
    ) {
        val appCtx = ctx.applicationContext
        if (activeCalls.containsKey(model.id)) return
        updateState(model.id, DownloadState.Downloading(0f, 0, model.sizeMb))

        val tmpArchive = File(appCtx.cacheDir, "${model.archive}.tar.bz2.part")
        val tmpExtractDir = File(appCtx.cacheDir, "extract_${model.archive}")
        val targetDir = modelDir(appCtx, model)

        val request = Request.Builder().url(model.downloadUrl).build()
        val call = client.newCall(request)
        activeCalls[model.id] = call

        Thread({
            try {
                downloadToFile(call, tmpArchive, model)
                updateState(model.id, DownloadState.Extracting)

                tmpExtractDir.deleteRecursively()
                extractTarBz2(tmpArchive, tmpExtractDir)

                val extractedSubdir = File(tmpExtractDir, model.archive)
                val sourceDir = if (extractedSubdir.isDirectory) extractedSubdir else tmpExtractDir

                modelsRoot(appCtx).mkdirs()
                targetDir.deleteRecursively()
                if (!sourceDir.renameTo(targetDir)) {
                    sourceDir.copyRecursively(targetDir, overwrite = true)
                }

                updateState(model.id, DownloadState.Installed)
                onFinished?.invoke(true)
            } catch (e: Exception) {
                if (call.isCanceled()) {
                    updateState(model.id, DownloadState.Idle)
                } else {
                    updateState(model.id, DownloadState.Error(e.message ?: "Error al descargar"))
                }
                onFinished?.invoke(false)
            } finally {
                activeCalls.remove(model.id)
                tmpArchive.delete()
                tmpExtractDir.deleteRecursively()
            }
        }, "model-dl-${model.id}").start()
    }

    fun cancelDownload(modelId: String) {
        activeCalls.remove(modelId)?.cancel()
        updateState(modelId, DownloadState.Idle)
    }

    fun deleteModel(ctx: Context, model: LocalAsrModel): Boolean {
        cancelDownload(model.id)
        val ok = modelDir(ctx, model).deleteRecursively()
        updateState(model.id, DownloadState.Idle)
        return ok
    }

    private fun downloadToFile(call: Call, dest: File, model: LocalAsrModel) {
        val response = call.execute()
        response.use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val body = resp.body ?: throw IOException("Respuesta vacía")
            val totalBytes = body.contentLength()
            val totalMb = if (totalBytes > 0) (totalBytes / (1024 * 1024)).toInt().coerceAtLeast(1) else model.sizeMb

            var downloaded = 0L
            var lastEmitMs = 0L

            body.byteStream().use { src ->
                FileOutputStream(dest).use { dst ->
                    val buf = ByteArray(32 * 1024)
                    var read: Int
                    while (src.read(buf).also { read = it } != -1) {
                        if (call.isCanceled()) throw IOException("Cancelado")
                        dst.write(buf, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmitMs >= 120L) {
                            lastEmitMs = now
                            val progress = if (totalBytes > 0) (downloaded.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
                            val dlMb = (downloaded / (1024 * 1024)).toInt()
                            updateState(model.id, DownloadState.Downloading(progress, dlMb, totalMb))
                        }
                    }
                }
            }
        }
    }

    /** Safely extract a .tar.bz2 archive into outDir with canonical path-traversal validation. */
    fun extractTarBz2(archive: File, outDir: File) {
        outDir.mkdirs()
        val canonicalOut = outDir.canonicalPath + File.separator
        BZip2CompressorInputStream(BufferedInputStream(FileInputStream(archive))).use { bzIn ->
            TarArchiveInputStream(bzIn).use { tar ->
                var entry = tar.nextEntry
                while (entry != null) {
                    val dest = File(outDir, entry.name)
                    val canonicalDest = dest.canonicalPath
                    require(canonicalDest == outDir.canonicalPath || canonicalDest.startsWith(canonicalOut)) {
                        "Ruta inválida en archivo: ${entry.name}"
                    }
                    if (entry.isDirectory) {
                        dest.mkdirs()
                    } else {
                        dest.parentFile?.mkdirs()
                        FileOutputStream(dest).use { out -> tar.copyTo(out) }
                    }
                    entry = tar.nextEntry
                }
            }
        }
    }

    private fun updateState(modelId: String, state: DownloadState) {
        val next = _states.value.toMutableMap()
        next[modelId] = state
        _states.value = next
    }
}
