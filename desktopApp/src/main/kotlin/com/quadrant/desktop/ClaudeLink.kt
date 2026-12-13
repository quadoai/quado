package com.quadrant.desktop

import com.quadrant.ui.*

import com.quadrant.core.connect.QuadoTools
import com.quadrant.core.data.Content
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Quado's side of the Claude connection (7.7.7). While Connections → Claude is on, the running app
 * answers on a port only this computer can reach. Every request must open with this person's
 * name and a secret kept in Quado's folder ([tokenFile], readable by this user only), so another
 * program or person on the machine can't use it. One request per connection: a tool name and its
 * arguments as JSON, then one line back with the answer.
 *
 * `Quado --mcp` ([McpBridge]) is what Claude Desktop starts: it speaks the Model Context Protocol
 * over its standard input and output and passes each tool call here.
 */
object ClaudeLink {
    const val PORT = 47631
    private val user = System.getProperty("user.name").orEmpty()
    @Volatile private var server: ServerSocket? = null

    val tokenFile: File get() = File(FileStore.defaultLocation().parentFile, "connect.token")

    /** The secret, made once; owner only where the system allows it. */
    fun token(): String {
        val f = tokenFile
        if (f.isFile) f.readText().trim().takeIf { it.length >= 32 }?.let { return it }
        val bytes = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
        val t = bytes.joinToString("") { "%02x".format(it) }
        // Owner only from the moment it exists, in a folder only this user can open.
        writeAtomic(f, t.toByteArray())
        return t
    }

    val running: Boolean get() = server != null

    /** Which callers the person has allowed: "claude" (Connections, Claude) and "browser" (the extension). */
    @Volatile var allowed: (String) -> Boolean = { it == "claude" }

    /** What the browser extension may ask for, and the only tools it may call: nothing that reads notes back. */
    private val BROWSER_OPS = setOf("add", "call", "ping", "quick", "undo", "upcoming", "why")
    private val BROWSER_TOOLS = setOf("add_note", "complete_task", "get_agenda", "list_tasks")

    /** True when something answers on [port] on this computer (a connection that isn't refused). */
    fun reachable(port: Int): Boolean = runCatching {
        Socket().use { it.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), port), 500) }; true
    }.getOrDefault(false)

    fun start(content: Content, onCall: (String) -> Unit = {}) {
        if (server != null) return
        val s = runCatching { ServerSocket(PORT, 8, InetAddress.getLoopbackAddress()) }.getOrNull() ?: return
        server = s
        val secret = token()
        Thread {
            while (true) {
                val c = runCatching { s.accept() }.getOrNull() ?: break
                Thread {
                    runCatching {
                        c.use { sock ->
                            sock.soTimeout = 30_000
                            val input = sock.getInputStream().bufferedReader()
                            val out = sock.getOutputStream().bufferedWriter()
                            val hello = input.readLine().orEmpty().split(' ')
                            // A fourth word says who is calling: the browser's bridge says "browser"; Claude's says nothing.
                            val caller = hello.getOrNull(3) ?: "claude"
                            fun refuse() { out.write(JSONObject().put("error", "not allowed").toString() + "\n"); out.flush() }
                            if (hello.size !in 3..4 || hello[0] != "QUADO-LINK2" || hello[1] != user || !allowed(caller)) { refuse(); return@use }
                            // Each side proves it holds the secret without sending it (D12); the caller checks this one first.
                            val mine = LinkProof.nonce()
                            out.write(mine + " " + LinkProof.mac(secret, "server", hello[2], mine) + "\n"); out.flush()
                            if (!LinkProof.same(input.readLine().orEmpty(), LinkProof.mac(secret, "client", hello[2], mine))) { refuse(); return@use }
                            val req = JSONObject(input.readLine().orEmpty())
                            val op = req.optString("op")
                            if (caller == "browser" && (op !in BROWSER_OPS || (op == "call" && req.optString("tool") !in BROWSER_TOOLS))) {
                                out.write(JSONObject().put("error", "refused").toString() + "\n"); out.flush(); return@use
                            }
                            val answer = when (op) {
                                "ping" -> JSONObject().put("ok", true)
                                "call" -> {
                                    val name = req.optString("tool")
                                    onCall(name)
                                    val r = runBlocking { QuadoTools.call(name, com.quadrant.core.json.JSONObject((req.optJSONObject("args") ?: JSONObject()).toString()), content) }
                                    JSONObject().put("text", r.text).put("error", r.error)
                                }
                                // The browser extension (BrowserLink): a line read the way Quado reads it, and its Undo.
                                "quick" -> { onCall("quick add"); runBlocking { BrowserLink.quick(req.optString("text"), req.optString("link"), content) } }
                                "undo" -> runBlocking { BrowserLink.undo(req.optString("token"), content) }
                                "upcoming" -> runBlocking { BrowserLink.upcoming(content) }
                                else -> JSONObject().put("error", "unknown")
                            }
                            out.write(answer.toString() + "\n"); out.flush()
                        }
                    }
                }.apply { isDaemon = true; start() }
            }
        }.apply { isDaemon = true; name = "quado-claude-link"; start() }
    }

    fun stop() { runCatching { server?.close() }; server = null }

    /** One request to the running app; null when it isn't there or turned the link off. */
    fun ask(req: JSONObject, timeoutMs: Int = 30_000, caller: String? = null): JSONObject? = runCatching {
        Socket().use { s ->
            s.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), PORT), 800)
            s.soTimeout = timeoutMs
            val secret = token()
            val mine = LinkProof.nonce()
            val out = s.getOutputStream().bufferedWriter()
            val input = s.getInputStream().bufferedReader()
            out.write("QUADO-LINK2 $user $mine" + (caller?.let { " $it" } ?: "") + "\n"); out.flush()
            val first = input.readLine().orEmpty()
            // Turned away before any proof; only the refusal is taken from an unproven answer.
            if (first.startsWith("{")) return@use JSONObject().put("error", "not allowed")
            val (theirs, proof) = first.split(' ').takeIf { it.size == 2 } ?: return@use null
            // Not our Quado (another user's program on this port): nothing is sent to it.
            if (!LinkProof.same(proof, LinkProof.mac(secret, "server", mine, theirs))) return@use null
            out.write(LinkProof.mac(secret, "client", mine, theirs) + "\n")
            out.write(req.toString() + "\n"); out.flush()
            JSONObject(input.readLine())
        }
    }.getOrNull()

    /** The program Claude starts: this installed Quado, with `--mcp`. Null when running from a build tool. */
    fun launcher(): String? {
        val cmd = ProcessHandle.current().info().command().orElse(null) ?: return null
        val name = File(cmd).name.lowercase()
        return cmd.takeIf { name.startsWith("quado") }
    }

    /** Where Claude Desktop keeps its settings on this computer. */
    fun claudeConfig(): File {
        val os = System.getProperty("os.name").lowercase()
        val home = System.getProperty("user.home")
        return when {
            os.contains("win") -> File(System.getenv("APPDATA") ?: "$home\\AppData\\Roaming", "Claude\\claude_desktop_config.json")
            os.contains("mac") -> File(home, "Library/Application Support/Claude/claude_desktop_config.json")
            else -> File(System.getenv("XDG_CONFIG_HOME") ?: "$home/.config", "Claude/claude_desktop_config.json")
        }
    }

    /**
     * Adds Quado to Claude Desktop's servers, keeping everything else in the file as it was.
     * Returns a sentence saying what happened.
     */
    fun addToClaudeDesktop(): String = runCatching {
        val exe = launcher() ?: return "Open the installed Quado to do this. This copy is running from a build tool."
        val f = claudeConfig()
        val root = if (f.isFile) runCatching { JSONObject(f.readText()) }.getOrNull() ?: return "Claude's settings file couldn't be read, so it was left alone: ${f.path}" else JSONObject()
        val servers = root.optJSONObject("mcpServers") ?: JSONObject().also { root.put("mcpServers", it) }
        servers.put("quado", JSONObject().put("command", exe).put("args", JSONArray(listOf("--mcp"))))
        f.parentFile.mkdirs()
        if (f.isFile) f.copyTo(File(f.parentFile, f.name + ".before-quado"), overwrite = true)
        f.writeText(root.toString(2))
        "Quado is in Claude Desktop's settings. Quit Claude Desktop fully and open it again to see Quado's tools."
    }.getOrElse { "That didn't work: ${it.message}" }

    /** The one line that adds Quado to Claude Code in a terminal. */
    fun claudeCodeLine(): String = "claude mcp add quado -- \"${launcher() ?: "path/to/Quado"}\" --mcp"
}

/**
 * `Quado --mcp`: a Model Context Protocol server on standard input and output, one JSON message
 * per line, started by Claude Desktop or Claude Code. It lists [QuadoTools] and passes each call
 * to the running Quado through [ClaudeLink], opening Quado first when it isn't running. Nothing
 * but protocol messages may be written to standard output; notes go to standard error.
 */
object McpBridge {
    private const val PROTOCOL = "2025-06-18"

    fun run() {
        val input = System.`in`.bufferedReader()
        val out = java.io.PrintStream(java.io.FileOutputStream(java.io.FileDescriptor.out), true, "UTF-8")
        System.setOut(System.err)
        fun send(o: JSONObject) { synchronized(out) { out.println(o.toString()) } }
        while (true) {
            val line = input.readLine() ?: break
            if (line.isBlank()) continue
            val msg = runCatching { JSONObject(line) }.getOrNull() ?: continue
            val id = msg.opt("id")
            val method = msg.optString("method")
            if (id == null) continue // notifications need no answer
            val result: JSONObject? = when (method) {
                "initialize" -> JSONObject()
                    .put("protocolVersion", msg.optJSONObject("params")?.optString("protocolVersion")?.takeIf { it.isNotBlank() } ?: PROTOCOL)
                    .put("capabilities", JSONObject().put("tools", JSONObject().put("listChanged", false)))
                    .put("serverInfo", JSONObject().put("name", "quado").put("title", "Quado").put("version", com.quadrant.core.data.WhatsNew.current))
                    .put("instructions", "Quado is the person's planner: an Eisenhower matrix of tasks, a calendar, and notes with [[links]] and #tags. Use these tools to put things into Quado when the person asks, and to read what is there. Confirm what you added in one line.")
                "ping" -> JSONObject()
                "tools/list" -> JSONObject().put("tools", JSONArray().apply {
                    QuadoTools.tools.forEach { t -> put(JSONObject().put("name", t.name).put("description", t.description).put("inputSchema", t.schema)) }
                })
                "tools/call" -> {
                    val p = msg.optJSONObject("params") ?: JSONObject()
                    val answer = callApp(p.optString("name"), p.optJSONObject("arguments") ?: JSONObject())
                    JSONObject().put("content", JSONArray().put(JSONObject().put("type", "text").put("text", answer.first))).put("isError", answer.second)
                }
                else -> null
            }
            if (result != null) send(JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", result))
            else send(JSONObject().put("jsonrpc", "2.0").put("id", id).put("error", JSONObject().put("code", -32601).put("message", "No such method: $method")))
        }
    }

    /** Quado was opened once already by this bridge: it isn't opened, and waited for, on every call. */
    @Volatile private var opened = false

    /** One tool call, through the running app; Quado is opened if nothing of it is running. */
    private fun callApp(tool: String, args: JSONObject): Pair<String, Boolean> {
        val req = JSONObject().put("op", "call").put("tool", tool).put("args", args)
        ClaudeLink.ask(req)?.let { return reply(it) }
        // Only when Quado isn't running at all (both its ports refuse), and only once: open it and wait a little.
        if (!opened && !ClaudeLink.reachable(ClaudeLink.PORT) && !ClaudeLink.reachable(Handoff.PORT)) {
            opened = true
            val exe = ProcessHandle.current().info().command().orElse(null)
            if (exe != null) runCatching { ProcessBuilder(exe).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start() }
            repeat(30) {
                Thread.sleep(500)
                ClaudeLink.ask(req)?.let { return reply(it) }
            }
        }
        return OFF to true
    }

    private const val OFF = "Quado didn't answer. Open Quado, turn on Settings, Connections, Let Claude use Quado, then try again."

    private fun reply(o: JSONObject): Pair<String, Boolean> =
        if (o.has("error") && o.opt("error") is String) OFF to true
        else o.optString("text") to o.optBoolean("error")
}

/**
 * Proof of the shared secret without sending it (D12): each side answers the other's fresh nonce with
 * an HMAC keyed by the token, so a program another user put on the port learns nothing it can reuse.
 */
internal object LinkProof {
    fun nonce(): String = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    fun mac(secret: String, role: String, a: String, b: String): String {
        val m = javax.crypto.Mac.getInstance("HmacSHA256")
        m.init(javax.crypto.spec.SecretKeySpec(secret.toByteArray(), "HmacSHA256"))
        return m.doFinal("$role $a $b".toByteArray()).joinToString("") { "%02x".format(it) }
    }

    fun same(a: String, b: String): Boolean = java.security.MessageDigest.isEqual(a.toByteArray(), b.toByteArray())
}
