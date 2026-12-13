package com.quadrant.desktop

import com.quadrant.ui.*

import com.quadrant.core.Log
import com.quadrant.core.assist.Brain
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Quado's model on the desktop. Rather than bundling half a gigabyte into the app, this
 * talks to whatever model server is already running on the machine — LM Studio, Ollama or
 * llama.cpp all speak the same OpenAI-shaped API on their own ports.
 *
 * If nothing is running, Quado carries on without a model: the reading of dates, times,
 * repeats and the rest is the same code either way, so most requests are unaffected.
 */
class LocalServerBrain : Brain {
    private companion object { const val BUNDLED = "bundled" }

    data class Server(val name: String, val base: String, val model: String)

    private val http = HttpClient(CIO)

    @Volatile var server: Server? = null
        private set

    override val ready: Boolean get() = server != null

    /** Looks for a server on the usual ports. Cheap, and safe to call again later. */
    suspend fun discover(): Server? = withContext(Dispatchers.IO) {
        val candidates = listOf(
            "LM Studio" to "http://127.0.0.1:1234",
            "llama.cpp" to "http://127.0.0.1:8080",
            "Jan" to "http://127.0.0.1:1337",
        )
        for ((name, base) in candidates) {
            val model = withTimeoutOrNull(1500) {
                runCatching {
                    val body = http.get("$base/v1/models").bodyAsText()
                    JSONObject(body).optJSONArray("data")?.optJSONObject(0)?.optString("id")
                }.getOrNull()
            }
            if (!model.isNullOrBlank()) {
                server = Server(name, base, model)
                Log.d("Brain", "using $name at $base with $model")
                return@withContext server
            }
        }
        // Ollama answers on a different path but takes the same chat requests.
        val ollama = withTimeoutOrNull(1500) {
            runCatching {
                val body = http.get("http://127.0.0.1:11434/api/tags").bodyAsText()
                JSONObject(body).optJSONArray("models")?.optJSONObject(0)?.optString("name")
            }.getOrNull()
        }
        if (!ollama.isNullOrBlank()) {
            server = Server("Ollama", "http://127.0.0.1:11434", ollama)
            return@withContext server
        }
        server = null
        null
    }

    // ---- Quado's own model, shipped inside the app (docs/quado-model-training.md, Stage F) ----

    /** The bundled GGUF: the packaged app's resources folder, or QUADO_MODEL for a run from the source tree. */
    private fun bundledFile(): File? =
        (System.getenv("QUADO_MODEL")?.let(::File) ?: System.getProperty("compose.application.resources.dir")?.let { File(it, "quado-core.gguf") })
            ?.takeIf { it.isFile }

    @Volatile private var bundled: de.kherud.llama.LlamaModel? = null
    private val thinking = kotlinx.coroutines.sync.Mutex()

    /**
     * Loads the model that ships with Quado, so every computer runs the same one as the phone. Null when it
     * isn't there or won't load; Quado then reads the words alone (or uses a server already running).
     */
    suspend fun startBundled(): Server? = withContext(Dispatchers.IO) {
        val f = bundledFile() ?: return@withContext null
        runCatching {
            if (bundled == null) {
                fun params() = de.kherud.llama.ModelParameters().setModel(f.path).setCtxSize(2048)
                    .setThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 8))
                // The GPU where there is one (Metal on a Mac); a Mac with no usable GPU (the build VM: "0 MiB free")
                // fails to load that way, and loads on the processor with no devices at all.
                bundled = runCatching { de.kherud.llama.LlamaModel(params()) }
                    .getOrElse { de.kherud.llama.LlamaModel(params().setGpuLayers(0).setDevices("none")) }
            }
            Server("Quado", BUNDLED, f.name).also { server = it; Log.d("Brain", "using Quado's own model") }
        }.onFailure { Log.w("Brain", "the bundled model did not load: ${it.message}") }.getOrNull()
    }

    /** One answer from the bundled model, the way the phone asks it (LocalModel): same wrapping, sampling and JSON stop. */
    private suspend fun bundledAnswer(prompt: String): String = thinking.withLock {
        val model = bundled ?: error("bundled model not loaded")
        val params = de.kherud.llama.InferenceParameters("<start_of_turn>user\n$prompt<end_of_turn>\n<start_of_turn>model\n")
            .setTemperature(0.1f).setTopK(40).setTopP(0.95f).setNPredict(512)
        val out = StringBuilder()
        val deadline = System.currentTimeMillis() + 90_000
        for (piece in model.generate(params)) {
            out.append(piece.text)
            if (com.quadrant.core.assist.jsonComplete(out) || System.currentTimeMillis() > deadline) break
        }
        out.toString()
    }

    override suspend fun answer(prompt: String): String = withContext(Dispatchers.IO) {
        val s = server ?: error("no model server")
        if (s.base == BUNDLED) return@withContext bundledAnswer(prompt)
        val payload = JSONObject()
            .put("model", s.model)
            .put("temperature", 0.1)
            .put("max_tokens", 400)
            .put("stream", false)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
        val url = if (s.name == "Ollama") "${s.base}/v1/chat/completions" else "${s.base}/v1/chat/completions"
        val text = http.post(url) {
            contentType(ContentType.Application.Json)
            setBody(payload.toString())
        }.bodyAsText()
        JSONObject(text).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
    }

    /**
     * Starts LM Studio's own server when it is installed but not running, and loads a model
     * into it. Nothing happens automatically — the person asks for this.
     */
    suspend fun startLmStudio(): Server? = withContext(Dispatchers.IO) {
        val windows = System.getProperty("os.name").orEmpty().startsWith("Windows")
        val lms = File(System.getProperty("user.home"), if (windows) ".lmstudio/bin/lms.exe" else ".lmstudio/bin/lms")
        if (!lms.canExecute()) return@withContext null
        runCatching {
            ProcessBuilder(lms.path, "server", "start").redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor()
            // Load something if the server came up empty; the smallest model is the right
            // default here, since Quado only ever asks it to classify a sentence.
            val listed = ProcessBuilder(lms.path, "ls").redirectErrorStream(true).start()
            val out = listed.inputStream.bufferedReader().readText(); listed.waitFor()
            val first = Regex("""^(\S+/\S+)""", RegexOption.MULTILINE).find(out)?.groupValues?.get(1)
            if (first != null) ProcessBuilder(lms.path, "load", first, "--yes").redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor()
        }.onFailure { Log.w("Brain", "could not start LM Studio: ${it.message}") }
        discover()
    }
}
