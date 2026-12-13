package com.quadrant.desktop

import com.quadrant.core.assist.Confirm
import com.quadrant.core.assist.Quado
import com.quadrant.core.assist.Suggestion
import com.quadrant.core.data.Content
import com.quadrant.core.data.Purpose
import org.json.JSONArray
import kotlinx.datetime.toInstant
import com.quadrant.core.time.now
import com.quadrant.core.time.plusDays
import org.json.JSONObject
import java.io.File

/**
 * The browser extension's side of the app (2026-11-23). The extension never reaches this app over
 * the network: the browser starts `Quado --native-host` ([NativeHost]), which passes each message
 * to the running app over [ClaudeLink]'s private link, as the "browser" caller, only while
 * Connections → Your browser is on.
 *
 * [quick] reads one line exactly the way Quado reads a request (day, time, reminder, box) and puts
 * it in, with an Undo token; deletes are never done from a browser. [install] tells each browser on
 * this computer where the host is (a small manifest per browser, and on Windows a registry key).
 */
object BrowserLink {
    /** The native messaging host's name; the extension asks for exactly this. */
    const val HOST = "com.quadoai.quado"
    /** Firefox knows the extension by this id (its manifest's browser_specific_settings). */
    const val FIREFOX_ID = "browser-extension@quadoai.com"
    /**
     * Chrome family ids allowed to talk to the host: the id from the extension's own key
     * (extension/manifest.json "key"; the store listings keep it), plus store ids once assigned
     * (Edge gives its own).
     */
    val CHROME_IDS = listOf(
        "kneejcdjimeeijijpkcojdmmgkkjhdba", // Chrome Web Store and every Chrome family browser (the key in the manifest)
        "filhnakldcliljolpeiocjncdmkfhlpm", // Edge Add-ons (assigned 2026-12-01; listing waits on Microsoft's company check)
    )

    private val undos = object : LinkedHashMap<String, List<Suggestion>>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Suggestion>>?) = size > 50
    }

    suspend fun quick(text: String, link: String, content: Content): JSONObject {
        val words = text.trim().take(2000)
        if (words.isBlank()) return JSONObject().put("text", "Type what you need first.").put("made", 0)
        val s = content.settingsNow()
        val answer = Quado.plan(
            brain = null, text = words,
            calendars = content.calendarsNow(), defaultReminder = s.defaultReminderMin,
            tasks = content.tasksNow(), events = content.eventsNow(), notes = content.notesNow(),
            profile = Quado.Profile(s.quadoProfile, Purpose.fromKey(s.purpose), s.userName),
            settings = s, habits = content.habitsNow(),
        )
        // The page it came from goes with it, so the task or note leads back there.
        val withLink = answer.items.map { p ->
            val sug = p.suggestion
            if (link.isBlank()) sug else when (sug) {
                is Suggestion.NewTask -> sug.copy(task = sug.task.copy(description = (sug.task.description + "\n" + link).trim()))
                is Suggestion.NewNote -> sug.copy(note = sug.note.copy(body = (sug.note.body + "\n\n" + link).trim()))
                is Suggestion.NewEvent -> sug.copy(event = sug.event.copy(notes = (sug.event.notes + "\n" + link).trim()))
                else -> sug
            }
        }
        val held = withLink.filter { it is Suggestion.DeleteTask || it is Suggestion.DeleteEvent || it is Suggestion.DeleteNote }
        val made = withLink - held.toSet()
        made.forEach { content.perform(it) }
        val out = JSONObject().put("made", made.size)
        val line = when {
            made.isNotEmpty() -> Confirm.of(made) ?: answer.reply.orEmpty()
            held.isNotEmpty() -> "Deleting is only done in Quado itself. Open it to remove that."
            else -> answer.reply?.takeIf { it.isNotBlank() } ?: "I couldn't read that one."
        }
        out.put("text", line)
        if (made.isNotEmpty()) {
            val token = java.util.UUID.randomUUID().toString()
            synchronized(undos) { undos[token] = made }
            out.put("undo", token)
        }
        if (answer.options.isNotEmpty()) out.put("options", JSONArray(answer.options))
        return out
    }

    suspend fun undo(token: String, content: Content): JSONObject {
        val made = synchronized(undos) { undos.remove(token) } ?: return JSONObject().put("text", "That can't be undone from here any more.")
        made.forEach { content.undo(it) }
        return JSONObject().put("text", "Undone: " + (Confirm.of(made)?.replaceFirstChar { it.lowercase() } ?: "that"))
    }

    /**
     * Reminders in the next 24 hours, for the extension to fire with the browser's own alarms when this
     * app is closed (7.9.0). Each: an id, the title, when it fires (epoch ms) and a short line.
     */
    suspend fun upcoming(content: Content): JSONObject {
        val zone = kotlinx.datetime.TimeZone.currentSystemDefault()
        val now = com.quadrant.core.time.nowMillis()
        val until = now + 24 * 3600_000L
        val today = kotlinx.datetime.LocalDate.now()
        fun at(date: String, time: String): Long? = runCatching {
            kotlinx.datetime.LocalDateTime(kotlinx.datetime.LocalDate.parse(date), kotlinx.datetime.LocalTime.parse(time)).toInstant(zone).toEpochMilliseconds()
        }.getOrNull()
        val out = JSONArray()
        content.tasksNow().filter { !it.done && !it.inTrash && it.dueDate.isNotBlank() && it.dueTime.isNotBlank() && it.reminderMin >= 0 }.forEach { t ->
            val due = at(t.dueDate, t.dueTime) ?: return@forEach
            val fire = due - t.reminderMin * 60_000L
            if (fire in now..until) out.put(JSONObject().put("id", "t:" + t.id).put("title", t.text).put("at", fire).put("due", due).put("line", "Due " + com.quadrant.core.time.Dates.time12(t.dueTime)))
        }
        val withReminders = content.eventsNow().filter { !it.inTrash && !it.isGenerated && !it.allDay && it.reminderMin >= 0 }
        // A reminder set days ahead fires within the 24 hours for an event further out: look as far as the longest one reaches.
        val reach = 1 + (withReminders.maxOfOrNull { it.reminderMin } ?: 0) / 1440
        com.quadrant.core.time.Dates.occurrencesBetween(withReminders, today, today.plusDays(reach)).forEach { e ->
            val start = at(e.date, e.time) ?: return@forEach
            val fire = start - e.reminderMin * 60_000L
            if (fire in now..until) out.put(JSONObject().put("id", "e:" + e.id + "@" + e.date).put("title", e.title).put("at", fire).put("due", start).put("line", com.quadrant.core.time.Dates.time12(e.time) + (if (e.location.isNotBlank()) " at " + e.location else "")))
        }
        return JSONObject().put("reminders", out)
    }

    // ---- telling the browsers ----

    private val os = System.getProperty("os.name").lowercase()
    private val home = System.getProperty("user.home")

    /** This installed Quado, or null when it is running from a build tool (nothing to point at). */
    private fun exe(): String? = System.getenv("QUADO_EXE")?.takeIf { File(it).canExecute() } ?: ClaudeLink.launcher()

    /** Writes the host manifests; a line saying which browsers were set up. */
    fun install(): String = runCatching {
        val exe = exe() ?: return "Open the installed Quado (not a test build) and try again."
        val dir = File(FileStore.defaultLocation().parentFile, "browser").apply { mkdirs() }
        val launcher = if (os.contains("win")) File(dir, "quado-host.bat").apply { writeText("@echo off\r\n\"$exe\" --native-host %*\r\n") }
        else File(dir, "quado-host.sh").apply { writeText("#!/bin/sh\nexec \"$exe\" --native-host \"$@\"\n"); setExecutable(true, true) }
        fun manifest(firefox: Boolean) = JSONObject()
            .put("name", HOST).put("description", "Quado on this computer").put("path", launcher.absolutePath).put("type", "stdio")
            .apply { if (firefox) put("allowed_extensions", JSONArray().put(FIREFOX_ID)) else put("allowed_origins", JSONArray(CHROME_IDS.map { "chrome-extension://$it/" })) }
            .toString(2)
        val done = mutableListOf<String>()
        if (os.contains("win")) {
            val chrome = File(dir, "$HOST.chrome.json").apply { writeText(manifest(false)) }
            val firefox = File(dir, "$HOST.firefox.json").apply { writeText(manifest(true)) }
            listOf(
                "Chrome" to "Software\\Google\\Chrome", "Edge" to "Software\\Microsoft\\Edge", "Brave" to "Software\\BraveSoftware\\Brave-Browser",
                "Vivaldi" to "Software\\Vivaldi", "Chromium" to "Software\\Chromium", "Opera" to "Software\\Opera Software",
            ).forEach { (name, key) -> if (reg("HKCU\\$key\\NativeMessagingHosts\\$HOST", chrome.absolutePath)) done += name }
            if (reg("HKCU\\Software\\Mozilla\\NativeMessagingHosts\\$HOST", firefox.absolutePath)) done += "Firefox"
        } else {
            val mac = os.contains("mac")
            val base = if (mac) "$home/Library/Application Support" else "$home/.config"
            val chromes = if (mac) listOf(
                "Chrome" to "Google/Chrome", "Chromium" to "Chromium", "Edge" to "Microsoft Edge", "Brave" to "BraveSoftware/Brave-Browser",
                "Vivaldi" to "Vivaldi", "Arc" to "Arc/User Data", "Opera" to "com.operasoftware.Opera",
            ) else listOf(
                "Chrome" to "google-chrome", "Chromium" to "chromium", "Edge" to "microsoft-edge", "Brave" to "BraveSoftware/Brave-Browser",
                "Vivaldi" to "vivaldi", "Opera" to "opera",
            )
            for ((name, sub) in chromes) {
                val root = File(base, sub)
                if (root.isDirectory) { File(root, "NativeMessagingHosts").apply { mkdirs() }.resolve("$HOST.json").writeText(manifest(false)); done += name }
            }
            // Brave from the Snap store keeps its own copy of the folder.
            File("$home/snap/brave/current/.config/BraveSoftware/Brave-Browser").takeIf { it.isDirectory }?.let {
                File(it, "NativeMessagingHosts").apply { mkdirs() }.resolve("$HOST.json").writeText(manifest(false)); if ("Brave" !in done) done += "Brave"
            }
            // Firefox only where it has run: its own folder, or the Snap and Flatpak copies of it.
            val firefoxes = if (mac) listOf(File("$home/Library/Application Support/Mozilla"))
            else listOf(File("$home/.mozilla"), File("$home/snap/firefox/common/.mozilla"), File("$home/.var/app/org.mozilla.firefox/.mozilla"))
            firefoxes.filter { it.isDirectory }.forEach { ff -> File(ff, if (mac) "NativeMessagingHosts" else "native-messaging-hosts").apply { mkdirs() }.resolve("$HOST.json").writeText(manifest(true)); done += "Firefox" }
        }
        if (done.isEmpty()) "No browsers found to set up. Install one, then press Set up my browsers again."
        else "Set up for " + done.distinct().let { if (it.size == 1) it[0] else it.dropLast(1).joinToString(", ") + " and " + it.last() } + ". Restart the browser if the extension was already open."
    }.getOrElse { "Couldn't set up the browsers: ${it.message}" }

    private fun reg(key: String, value: String): Boolean = runCatching {
        ProcessBuilder("reg", "add", key, "/ve", "/t", "REG_SZ", "/d", value, "/f").redirectErrorStream(true).start().waitFor() == 0
    }.getOrDefault(false)
}

/**
 * What the browser starts (`Quado --native-host`): native messaging over standard input and output
 * (each message is a four byte length in the machine's order, then that much JSON), one answer per
 * message, each passed to the running app ([ClaudeLink.ask], caller "browser").
 */
object NativeHost {
    fun run() {
        val input = java.io.DataInputStream(java.io.BufferedInputStream(System.`in`))
        val out = java.io.FileOutputStream(java.io.FileDescriptor.out)
        System.setOut(System.err) // only messages may reach the browser
        while (true) {
            val len = readLength(input) ?: break
            if (len <= 0 || len > 1_000_000) break
            val bytes = ByteArray(len)
            runCatching { input.readFully(bytes) }.getOrElse { break }
            val msg = runCatching { JSONObject(String(bytes, Charsets.UTF_8)) }.getOrNull() ?: continue
            val reply = runCatching { handle(msg) }.getOrElse { JSONObject().put("ok", false).put("error", "failed") }
            reply.put("id", msg.opt("id") ?: JSONObject.NULL)
            write(out, reply)
        }
    }

    private fun handle(msg: JSONObject): JSONObject {
        val req = when (msg.optString("op")) {
            "ping" -> JSONObject().put("op", "ping")
            "quick" -> JSONObject().put("op", "quick").put("text", msg.optString("text")).put("link", msg.optString("link"))
            "undo" -> JSONObject().put("op", "undo").put("token", msg.optString("token"))
            "upcoming" -> JSONObject().put("op", "upcoming")
            "call" -> JSONObject().put("op", "call").put("tool", msg.optString("tool")).put("args", msg.optJSONObject("args") ?: JSONObject())
            else -> return JSONObject().put("ok", false).put("error", "unknown")
        }
        var answer = ClaudeLink.ask(req, caller = "browser")
        // Asked by a person (not a background refresh) while Quado is closed: open it and wait a little.
        if (answer == null && msg.optBoolean("wake")) {
            val exe = ProcessHandle.current().info().command().orElse(null)
            if (exe != null) runCatching { ProcessBuilder(exe).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start() }
            repeat(24) { if (answer == null) { Thread.sleep(500); answer = ClaudeLink.ask(req, caller = "browser") } }
        }
        val a = answer ?: return JSONObject().put("ok", false).put("error", "closed")
        if (a.opt("error") is String && a.optString("error") == "not allowed") return JSONObject().put("ok", false).put("error", "off")
        return JSONObject(a.toString()).put("ok", true)
    }

    private fun readLength(input: java.io.DataInputStream): Int? {
        val b = ByteArray(4)
        return runCatching { input.readFully(b); java.nio.ByteBuffer.wrap(b).order(java.nio.ByteOrder.nativeOrder()).int }.getOrNull()
    }

    private fun write(out: java.io.OutputStream, o: JSONObject) {
        val bytes = o.toString().toByteArray(Charsets.UTF_8)
        out.write(java.nio.ByteBuffer.allocate(4).order(java.nio.ByteOrder.nativeOrder()).putInt(bytes.size).array())
        out.write(bytes); out.flush()
    }
}
