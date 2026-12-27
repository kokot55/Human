package com.humanai.brainbridge

import android.content.Context
import android.net.Uri\nimport android.os.StatFs
import dev.ffmpegkit.llama.Llama
import dev.ffmpegkit.llama.LlamaConfig
import dev.ffmpegkit.llama.LlamaModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

fun interface LlmCallback {
    fun onResult(text: String?, error: String?)
}

/**
 * Small, strictly local llama.cpp bridge. Model weights are copied from the
 * user-selected SAF URI into app-private storage; no network access is used.
 */
object LlmBridge {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mutex = Mutex()
    private var loadedModel: LlamaModel? = null
    private var loadedUri: String? = null

    @JvmStatic
    fun generate(context: Context, modelUri: String?, prompt: String, callback: LlmCallback) {
        scope.launch {
            try {
                require(!modelUri.isNullOrBlank()) {
                    "Nejdřív vyber soubor GGUF v Nastavení."
                }
                require(prompt.isNotBlank()) { "Zpráva je prázdná." }

                val answer = mutex.withLock {
                    val app = context.applicationContext
                    if (loadedModel == null || loadedUri != modelUri || loadedModel?.isLoaded != true) {
                        loadedModel?.let { Llama.releaseModel(it) }
                        loadedModel = null
                        val modelFile = withContext(Dispatchers.IO) {
                            importModel(app, Uri.parse(modelUri))
                        }
                        loadedModel = Llama.loadModel(
                            modelFile.absolutePath,
                            LlamaConfig(
                                contextSize = 1024,
                                threads = 2,
                                gpuLayers = 0,
                                temperature = 0.7f,
                                topP = 0.9f,
                                topK = 40
                            )
                        )
                        loadedUri = modelUri
                    }
                    val result = Llama.complete(
                        loadedModel!!,
                        prompt = prompt,
                        systemPrompt = "Jsi HUMAN, lokální český hlasový asistent. Odpovídej česky, věcně a stručně.",
                        maxTokens = 160
                    )
                    result.text.trim()
                }
                callback.onResult(answer, null)
            } catch (t: Throwable) {
                callback.onResult(null, t.message ?: "Lokální inference selhala.")
            }
        }
    }

    @JvmStatic
    fun systemInfo(): String = try {
        Llama.getSystemInfo()
    } catch (t: Throwable) {
        "llama.cpp není dostupné: ${t.message}"
    }

    @JvmStatic
    fun release() {
        scope.launch {
            mutex.withLock {
                loadedModel?.let { Llama.releaseModel(it) }
                loadedModel = null
                loadedUri = null
            }
        }
    }

    private fun importModel(context: Context, uri: Uri): File {
        val dir = File(context.filesDir, "models")
        if (!dir.exists() && !dir.mkdirs()) {
            throw IllegalStateException("Nelze vytvořit úložiště modelů.")
        }
        val destination = File(dir, "active-model.gguf")
        val temp = File(dir, "active-model.gguf.part")
        val maxBytes = 800L * 1024L * 1024L
        try {
            context.contentResolver.openInputStream(uri)?.buffered()?.use { input ->
                val magic = ByteArray(4)
                if (input.read(magic) != 4 || String(magic, Charsets.US_ASCII) != "GGUF") {
                    throw IllegalArgumentException("Vybraný soubor nemá hlavičku GGUF.")
                }
                var copied = 4L
                val buffer = ByteArray(64 * 1024)
                FileOutputStream(temp).buffered().use { output ->
                    output.write(magic)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        copied += count
                        if (copied > maxBytes) {
                            throw IllegalArgumentException("Model je větší než bezpečný limit 800 MB pro tento telefon.")
                        }
                        val free = StatFs(context.filesDir.absolutePath).availableBytes
                        if (copied > free) {
                            throw IllegalStateException("V telefonu není dost volného místa pro import modelu.")
                        }
                        output.write(buffer, 0, count)
                    }
                }
            } ?: throw IllegalStateException("Android nedokázal otevřít vybraný soubor.")
            if (!temp.renameTo(destination)) {
                temp.copyTo(destination, overwrite = true)
                temp.delete()
            }
            return destination
        } catch (t: Throwable) {
            temp.delete()
            throw t
        }
    }ge com.humanai.brainbridge

import android.content.Context
import android.net.Uri\nimport android.os.StatFs
import dev.ffmpegkit.llama.Llama
import dev.ffmpegkit.llama.LlamaConfig
import dev.ffmpegkit.llama.LlamaModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

fun interface LlmCallback {
    fun onResult(text: String?, error: String?)
}

/**
 * Small, strictly local llama.cpp bridge. Model weights are copied from the
 * user-selected SAF URI into app-private storage; no network access is used.
 */
object LlmBridge {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mutex = Mutex()
    private var loadedModel: LlamaModel? = null
    private var loadedUri: String? = null

    @JvmStatic
    fun generate(context: Context, modelUri: String?, prompt: String, callback: LlmCallback) {
        scope.launch {
            try {
                require(!modelUri.isNullOrBlank()) {
                    "Nejdřív vyber soubor GGUF v Nastavení."
                }
                require(prompt.isNotBlank()) { "Zpráva je prázdná." }

                val answer = mutex.withLock {
                    val app = context.applicationContext
                    if (loadedModel == null || loadedUri != modelUri || loadedModel?.isLoaded != true) {
                        loadedModel?.let { Llama.releaseModel(it) }
                        loadedModel = null
                        val modelFile = withContext(Dispatchers.IO) {
                            importModel(app, Uri.parse(modelUri))
                        }
                        loadedModel = Llama.loadModel(
                            modelFile.absolutePath,
                            LlamaConfig(
                                contextSize = 1024,
                                threads = 2,
                                gpuLayers = 0,
                                temperature = 0.7f,
                                topP = 0.9f,
                                topK = 40
                            )
                        )
                        loadedUri = modelUri
                    }
                    val result = Llama.complete(
                        loadedModel!!,
                        prompt = prompt,
                        systemPrompt = "Jsi HUMAN, lokální český hlasový asistent. Odpovídej česky, věcně a stručně.",
                        maxTokens = 160
                    )
                    result.text.trim()
                }
                callback.onResult(answer, null)
            } catch (t: Throwable) {
                callback.onResult(null, t.message ?: "Lokální inference selhala.")
            }
        }
    }

    @JvmStatic
    fun systemInfo(): String = try {
        Llama.getSystemInfo()
    } catch (t: Throwable) {
        "llama.cpp není dostupné: ${t.message}"
    }

    @JvmStatic
    fun release() {
        scope.launch {
            mutex.withLock {
                loadedModel?.let { Llama.releaseModel(it) }
                loadedModel = null
                loadedUri = null
            }
        }
    }

    private fun importModel(context: Context, uri: Uri): File {
        val dir = File(context.filesDir, "models")
        if (!dir.exists() && !dir.mkdirs()) {
            throw IllegalStateException("Nelze vytvořit úložiště modelů.")
        }
        val destination = File(dir, "active-model.gguf")
        val temp = File(dir, "active-model.gguf.part")
        context.contentResolver.openInputStream(uri)?.buffered()?.use { input ->
            val magic = ByteArray(4)
            if (input.read(magic) != 4 || String(magic, Charsets.US_ASCII) != "GGUF") {
                throw IllegalArgumentException("Vybraný soubor nemá hlavičku GGUF.")
            }
            FileOutputStream(temp).buffered().use { output ->
                output.write(magic)
                input.copyTo(output, 64 * 1024)
            }
        } ?: throw IllegalStateException("Android nedokázal otevřít vybraný soubor.")
        if (!temp.renameTo(destination)) {
            temp.copyTo(destination, overwrite = true)
            temp.delete()
        }
        return destination
    }
}
