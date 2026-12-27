package org.futo.inputmethod.latin.uix.actions.clipboard

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

private const val ModelUrl =
    "https://huggingface.co/Smashinfries/wd-convnext-tagger-v3-mobile/resolve/b835f21a156d9879ed38fa5d0b5e822bb0c58739/model.quant.preproc.onnx"
private const val ModelSha256 = "e504d4ed9499f58249ba6bafb5d862565e3725cb08f0133874b8a8c5a68c02a0"
private const val ModelBytes = 110_600_268L
private const val ProgressStepBytes = 1024L * 1024L
private const val TimeoutMillis = 15_000

internal sealed interface ClipboardImageTagModelState {
    data object Ready : ClipboardImageTagModelState
    data class Downloading(val completedBytes: Long, val totalBytes: Long) : ClipboardImageTagModelState
    data object WaitingForWifi : ClipboardImageTagModelState
    data object Offline : ClipboardImageTagModelState
    data object Failed : ClipboardImageTagModelState
}

/** [resumed] is false when the server ignored the requested offset and sent the whole file. */
internal class ClipboardModelResponse(val stream: InputStream, val resumed: Boolean)

/** The tagging model, kept in app storage so that app updates do not carry it. */
internal class ClipboardImageTagModel(
    private val directory: File,
    private val sha256: String = ModelSha256,
    val totalBytes: Long = ModelBytes,
    private val ensureAllowed: () -> Unit = ::ensureNetworkAllowed,
    private val open: (offset: Long) -> ClipboardModelResponse = ::openModel
) {
    val file = File(directory, "$sha256.onnx")
    private val partial = File(directory, "$sha256.part")

    val isInstalled: Boolean get() = file.length() == totalBytes

    /** Emits the bytes on disk. Completes once the verified model is installed; an interrupted download resumes. */
    fun download(): Flow<Long> = flow {
        if(isInstalled) return@flow
        if(!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create $directory")
        directory.listFiles()?.filter { it != partial }?.forEach { it.delete() }

        var completed = partial.length()
        if(completed < totalBytes) {
            ensureAllowed()
            emit(completed)
            val response = open(completed)
            response.stream.use { input ->
                if(!response.resumed) completed = 0L
                FileOutputStream(partial, response.resumed).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var reported = completed
                    while(true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if(read == -1) break
                        output.write(buffer, 0, read)
                        completed += read
                        if(completed > totalBytes) break
                        if(completed - reported >= ProgressStepBytes) {
                            ensureAllowed()
                            reported = completed
                            emit(completed)
                        }
                    }
                    output.fd.sync()
                }
            }
            if(completed < totalBytes) throw IOException("Model download ended at $completed of $totalBytes bytes")
        }

        if(completed != totalBytes || partial.sha256() != sha256) {
            partial.delete()
            throw IOException("Model download failed verification")
        }
        if(!partial.renameTo(file)) throw IOException("Cannot install the model")
        emit(totalBytes)
    }.conflate().flowOn(Dispatchers.IO)
}

private fun File.sha256(): String {
    val digest = MessageDigest.getInstance("SHA-256")
    inputStream().use { input ->
        val buffer = ByteArray(1024 * 1024)
        while(true) {
            val read = input.read(buffer)
            if(read == -1) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

private fun openModel(offset: Long): ClipboardModelResponse {
    val connection = URL(ModelUrl).openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = TimeoutMillis
        connection.readTimeout = TimeoutMillis
        connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Android)")
        connection.setRequestProperty("Accept-Encoding", "identity")
        if(offset > 0L) connection.setRequestProperty("Range", "bytes=$offset-")
        val status = connection.responseCode
        if(status != HttpURLConnection.HTTP_OK && status != HttpURLConnection.HTTP_PARTIAL) {
            throw IOException("Model download returned HTTP $status")
        }
        return ClipboardModelResponse(connection.inputStream, status == HttpURLConnection.HTTP_PARTIAL)
    } catch(e: Exception) {
        connection.disconnect()
        throw e
    }
}
