package com.quadrant.core.data

import com.quadrant.core.assist.Quado
import com.quadrant.core.assist.Suggestion
import com.quadrant.core.ics.NotesFile
import com.quadrant.core.json.JSONArray
import com.quadrant.core.json.JSONObject
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import com.quadrant.core.time.*

/**
 * Bringing tasks and notes in from somewhere else — another app's export, a plain list, or
 * the text read off a photo of a list or a page.
 *
 * Both apps call the same readers, so a Todoist CSV or a photo of a paper list lands the same
 * way on the phone and the computer. Every line that becomes a task is read the way Quado
 * reads a request ([Quado.quick]), so "Dentist Friday 3pm" in someone's old list arrives with
 * its day and time, and "urgent" puts it in Do first. Nothing here touches the store: the
 * caller shows what was found, the person picks, and then it is added.
 */
object Importers {

    /** What a file or a picture held. A task's [Task.done] marks one that was already ticked off. */
    data class Found(val tasks: List<Task> = emptyList(), val notes: List<Note> = emptyList()) {
        val isEmpty: Boolean get() = tasks.isEmpty() && notes.isEmpty()
    }

    // ---- tasks ----

    /**
     * A file that isn't text — a PDF, a picture, an archive — read as if it were. Its "words"
     * would be megabytes of noise (a PDF imported as a note once froze the app), so the readers
     * refuse it and the caller offers the right door instead (a PDF becomes a note by reading
     * its pages; anything else can be kept as a file).
     */
    fun looksBinary(name: String, text: String): Boolean {
        val lower = name.lowercase()
        if (BINARY_EXTENSIONS.any { lower.endsWith(".$it") }) return true
        if (text.startsWith("%PDF") || text.startsWith("PK\u0003\u0004")) return true
        val head = text.take(4000)
        if (head.isEmpty()) return false
        val odd = head.count { it == '\u0000' || it == '\uFFFD' || (it < ' ' && it != '\n' && it != '\r' && it != '\t') }
        return odd * 50 > head.length
    }
    private val BINARY_EXTENSIONS = listOf("pdf", "png", "jpg", "jpeg", "gif", "webp", "heic", "bmp", "zip", "docx", "xlsx", "pptx", "doc", "xls", "mp3", "mp4", "mov", "apk")

    /** Tasks from any file someone is likely to have, chosen by its name and its contents. */
    fun tasksFromFile(name: String, text: String, today: LocalDate = LocalDate.now()): List<Task> {
        if (looksBinary(name, text)) return emptyList()
        val lower = name.lowercase()
        val trimmed = text.trimStart('﻿', ' ', '\n', '\r', '\t')
        return when {
            lower.endsWith(".csv") || lower.endsWith(".tsv") -> tasksFromCsv(trimmed, today)
            lower.endsWith(".json") || trimmed.startsWith("{") || trimmed.startsWith("[") -> tasksFromJson(trimmed, today)
            lower.endsWith(".ics") || trimmed.startsWith("BEGIN:VCALENDAR") -> tasksFromIcs(trimmed, today)
            else -> tasksFromLines(trimmed.lines(), today)
        }
    }

    /** A plain list — typed, pasted, a Markdown checklist, or the lines read off a photo. */
    fun tasksFromLines(lines: List<String>, today: LocalDate = LocalDate.now()): List<Task> {
        val cleaned = cleanLines(lines)
        return cleaned.mapNotNull { (line, done) -> taskFromWords(line, today)?.let { if (done) it.copy(done = true, completedAt = nowMillis()) else it } }
    }

    /** One line read as Quado would read it; never null for real words. */
    fun taskFromWords(words: String, today: LocalDate = LocalDate.now(), description: String = ""): Task? {
        val t = words.trim()
        if (t.length < 2) return null
        val made = Quado.quick(t, today, "task")?.suggestion
        val task = (made as? Suggestion.NewTask)?.task ?: Task(text = t.take(200), quadrant = com.quadrant.core.data.TODO_LIST)
        return task.copy(description = description.ifBlank { task.description })
    }

    fun tasksFromCsv(text: String, today: LocalDate = LocalDate.now()): List<Task> {
        val sep = if (text.lineSequence().firstOrNull()?.count { it == '\t' } ?: 0 > 0) '\t' else ','
        val rows = csv(text, sep)
        if (rows.isEmpty()) return emptyList()
        val header = rows.first().map { it.trim().lowercase() }
        fun col(vararg names: String): Int = header.indexOfFirst { h -> names.any { h == it } }.takeIf { it >= 0 }
            ?: header.indexOfFirst { h -> names.any { h.contains(it) } }
        val title = col("content", "title", "task", "task name", "name", "subject", "todo", "item", "summary")
        if (title < 0) return tasksFromLines(text.lines(), today) // not really a table
        val type = col("type")
        val due = col("due date", "due", "date", "deadline", "due_date", "duedate")
        val priority = col("priority")
        val done = col("completed", "is completed", "status", "done", "checked", "is checked")
        val notes = header.indexOfFirst { it in setOf("description", "notes", "note", "body", "details") }
        // Todoist numbers priority 4 for its highest; everyone else uses 1 for the highest.
        val todoist = type >= 0 && header.any { it == "indent" || it == "author" }
        return rows.drop(1).mapNotNull { row ->
            fun at(i: Int) = row.getOrNull(i)?.trim().orEmpty()
            if (type >= 0 && at(type).isNotBlank() && !at(type).equals("task", true)) return@mapNotNull null
            val words = at(title).ifBlank { return@mapNotNull null }
            val dueText = if (due >= 0) at(due) else ""
            var task = taskFromWords(words, today, at(notes)) ?: return@mapNotNull null
            parseDate(dueText, today)?.let { (d, time) ->
                task = task.copy(dueDate = d.toString(), dueTime = time ?: task.dueTime)
            }
            quadrantFor(at(priority), todoist)?.let { task = task.copy(quadrant = it.id) }
            val finished = done >= 0 && at(done).lowercase() in setOf("true", "yes", "1", "completed", "done", "x", "checked", "complete")
            if (finished) task.copy(done = true, completedAt = nowMillis()) else task
        }
    }

    /** Google Tasks (Takeout), Microsoft To Do and most "export as JSON" files: anything with titles. */
    fun tasksFromJson(text: String, today: LocalDate = LocalDate.now()): List<Task> {
        val out = mutableListOf<Task>()
        fun visit(node: Any?) {
            when (node) {
                is JSONArray -> for (i in 0 until node.length()) visit(node.opt(i))
                is JSONObject -> {
                    val title = node.optString("title").ifBlank { node.optString("content") }.ifBlank { node.optString("name") }.trim()
                    val looksTask = title.isNotBlank() && (node.has("status") || node.has("due") || node.has("dueDateTime") ||
                        node.has("completed") || node.has("isCompleted") || node.has("notes") || node.has("checked"))
                    // A list of lists ("My Tasks" holding items) is a container, not a task.
                    val children = node.optJSONArray("items") ?: node.optJSONArray("tasks")
                    if (looksTask && children == null) {
                        var task = taskFromWords(title, today, node.optString("notes").ifBlank { node.optString("body") }) ?: return
                        val dueRaw = node.optString("due").ifBlank { node.optJSONObject("dueDateTime")?.optString("dateTime").orEmpty() }
                        parseDate(dueRaw, today)?.let { (d, t) -> task = task.copy(dueDate = d.toString(), dueTime = t ?: task.dueTime) }
                        val done = node.optString("status").equals("completed", true) || node.optBoolean("completed") ||
                            node.optBoolean("isCompleted") || node.optBoolean("checked")
                        out += if (done) task.copy(done = true, completedAt = nowMillis()) else task
                    } else {
                        node.keys().forEach { k -> visit(node.opt(k)) }
                    }
                }
            }
        }
        runCatching { visit(if (text.trimStart().startsWith("[")) JSONArray(text) else JSONObject(text)) }
        return out
    }

    /** VTODO items from a calendar export (Apple Reminders, Thunderbird, most to-do apps). */
    fun tasksFromIcs(text: String, today: LocalDate = LocalDate.now()): List<Task> {
        val unfolded = text.replace(Regex("""\r?\n[ \t]"""), "")
        return Regex("""BEGIN:VTODO(.*?)END:VTODO""", RegexOption.DOT_MATCHES_ALL).findAll(unfolded).mapNotNull { m ->
            val block = m.groupValues[1]
            fun prop(key: String) = Regex("""(?m)^$key(?:;[^:\r\n]*)?:(.*)$""").find(block)?.groupValues?.get(1)?.trim().orEmpty()
                .replace("\\n", "\n").replace("\\,", ",").replace("\\;", ";")
            val summary = prop("SUMMARY").ifBlank { return@mapNotNull null }
            var task = taskFromWords(summary, today, prop("DESCRIPTION")) ?: return@mapNotNull null
            parseDate(prop("DUE"), today)?.let { (d, t) -> task = task.copy(dueDate = d.toString(), dueTime = t ?: task.dueTime) }
            // iCalendar priority: 1–4 high, 5 medium, 6–9 low, 0 none.
            prop("PRIORITY").toIntOrNull()?.let { p ->
                when (p) { in 1..4 -> Quadrant.DO; 5 -> Quadrant.SCHEDULE; in 6..9 -> Quadrant.DELEGATE; else -> null }
            }?.let { task = task.copy(quadrant = it.id) }
            if (prop("STATUS").equals("COMPLETED", true) || prop("COMPLETED").isNotBlank()) task.copy(done = true, completedAt = nowMillis()) else task
        }.toList()
    }

    // ---- notes ----

    /** Notes from a file: Markdown, plain text, Google Keep (JSON), Evernote (.enex). */
    fun notesFromFile(name: String, text: String): List<Note> {
        if (looksBinary(name, text)) return emptyList()
        val lower = name.lowercase()
        val trimmed = text.trimStart('﻿')
        val base = name.substringAfterLast('/').substringBeforeLast('.').ifBlank { "Imported note" }
        return when {
            lower.endsWith(".enex") || trimmed.contains("<en-export") -> notesFromEnex(trimmed)
            lower.endsWith(".json") || trimmed.trimStart().startsWith("{") || trimmed.trimStart().startsWith("[") -> notesFromJson(trimmed, base)
            lower.endsWith(".html") || lower.endsWith(".htm") -> listOf(Note(title = htmlTitle(trimmed) ?: base, body = htmlToText(trimmed))).filter { it.body.isNotBlank() }
            trimmed.lineSequence().any { it.startsWith("## ") } -> NotesFile.import(trimmed, base)
            else -> noteFromText(trimmed, base)?.let { listOf(it) }.orEmpty()
        }
    }

    /** One note from plain text — a file, or the words read off a photo of a page. */
    fun noteFromText(text: String, fallbackTitle: String = "Imported note"): Note? {
        val lines = text.lines().map { it.trimEnd() }.dropWhile { it.isBlank() }
        if (lines.isEmpty()) return null
        val first = lines.first().trim().removePrefix("#").trim()
        // A short first line is the title; a long one is the start of the body.
        val title = if (first.length in 1..60 && lines.size > 1) first else fallbackTitle
        val body = (if (title == first) lines.drop(1) else lines).joinToString("\n").trim()
        return Note(title = title, body = checklist(body))
    }

    /** Google Keep's Takeout: one JSON per note, with lists as listContent. */
    fun notesFromJson(text: String, fallbackTitle: String): List<Note> {
        val out = mutableListOf<Note>()
        fun visit(node: Any?) {
            when (node) {
                is JSONArray -> for (i in 0 until node.length()) visit(node.opt(i))
                is JSONObject -> {
                    if (node.optBoolean("isTrashed")) return
                    val list = node.optJSONArray("listContent")
                    val textContent = node.optString("textContent").ifBlank { node.optString("content") }.ifBlank { node.optString("body") }
                    if (list != null || textContent.isNotBlank()) {
                        val body = buildString {
                            if (textContent.isNotBlank()) append(textContent.trim())
                            if (list != null) for (i in 0 until list.length()) {
                                val item = list.optJSONObject(i) ?: continue
                                if (isNotEmpty()) append('\n')
                                append(if (item.optBoolean("isChecked")) "[x] " else "[ ] ").append(item.optString("text").trim())
                            }
                        }
                        val label = node.optJSONArray("labels")?.optJSONObject(0)?.optString("name").orEmpty()
                        out += Note(
                            title = node.optString("title").trim().ifBlank { body.lineSequence().firstOrNull().orEmpty().take(40).ifBlank { fallbackTitle } },
                            body = body, pinned = node.optBoolean("isPinned"), archived = node.optBoolean("isArchived"), folder = label,
                        )
                    } else node.keys().forEach { k -> visit(node.opt(k)) }
                }
            }
        }
        runCatching { visit(if (text.trimStart().startsWith("[")) JSONArray(text) else JSONObject(text)) }
        return out
    }

    /** Evernote's export: every <note> with its title and its content as plain text. */
    fun notesFromEnex(text: String): List<Note> =
        Regex("""<note>(.*?)</note>""", RegexOption.DOT_MATCHES_ALL).findAll(text).mapNotNull { m ->
            val block = m.groupValues[1]
            val title = Regex("""<title>(.*?)</title>""", RegexOption.DOT_MATCHES_ALL).find(block)?.groupValues?.get(1)?.let(::unescapeXml)?.trim().orEmpty()
            val content = Regex("""<content>(.*?)</content>""", RegexOption.DOT_MATCHES_ALL).find(block)?.groupValues?.get(1).orEmpty()
                .replace("<![CDATA[", "").replace("]]>", "")
                .replace(Regex("""<en-todo\s+checked="true"\s*/?>""", RegexOption.IGNORE_CASE), "[x] ")
                .replace(Regex("""<en-todo[^>]*/?>""", RegexOption.IGNORE_CASE), "[ ] ")
            val body = htmlToText(content)
            if (title.isBlank() && body.isBlank()) null else Note(title = title.ifBlank { body.lineSequence().first().take(40) }, body = body)
        }.toList()

    // ---- the words off a photo ----

    /**
     * Lines read off a screenshot or a photo, made ready for a list: the phone's status bar,
     * app chrome ("Add a task", "Today") and stray glyphs go; the empty circle a checklist draws
     * before each item — which OCR reads as "O", "o" or "C" — is taken off when most lines
     * share it; a ticked box marks the item done.
     */
    fun cleanLines(lines: List<String>): List<Pair<String, Boolean>> {
        val raw = lines.map { it.trim() }.filter { it.isNotBlank() && !CHROME.matches(it) && it.count { c -> c.isLetter() } >= 2 }
        // A leading one-character token that most lines share is a checkbox, not a word: a
        // symbol, or the letters OCR turns an empty circle into.
        val top = raw.mapNotNull { Regex("""^(\S)\s+\S""").find(it)?.groupValues?.get(1) }
            .groupingBy { it }.eachCount().maxByOrNull { it.value }
        val lead = top
            ?.takeIf { !it.key[0].isLetterOrDigit() || it.key in setOf("O", "o", "C", "0") }
            ?.takeIf { it.value >= 2 && it.value * 2 >= raw.size }
            ?.key
        return raw.mapNotNull { line ->
            var t = line
            var done = false
            if (Regex("""^\s*(?:[-*+]\s*)?\[[xX✓✔]\]\s*""").containsMatchIn(t) || Regex("""^\s*[☑☒✓✔✅]\s*""").containsMatchIn(t)) done = true
            t = t.replace(Regex("""^\s*(?:[-*+•·▪◦>]+\s*)?(?:\[[ xX✓✔]?\]|[☐☑☒□■○◯●✓✔✅])?\s*"""), "")
            t = t.replace(Regex("""^\s*\d{1,3}[.)]\s+"""), "")
            // An empty circle read as "0" or "O" before a capitalised word is a checkbox, even alone.
            t = t.replace(Regex("""^[0Oo○◯]\s+(?=[A-Z])"""), "")
            if (lead != null) {
                // OCR reads the same empty circle as O on one line and C on the next.
                val circles = if (lead in CIRCLES) CIRCLES else setOf(lead)
                circles.firstOrNull { t.startsWith("$it ") }?.let { t = t.removePrefix("$it ").trim() }
            }
            t = t.trim().trimEnd('.', ',', ';')
            when {
                t.count { it.isLetter() } < 2 -> null
                CHROME.matches(t) -> null
                Regex("""^\d{1,2}[:.]\d{2}(\s*[AaPp][Mm])?$|^\d{1,3}\s*%$|^[\d\s:./%-]+$""").matches(t) -> null
                else -> t to done
            }
        }.distinctBy { it.first.lowercase() }
    }

    private val CIRCLES = setOf("O", "o", "C", "0")
    private val CHROME = Regex(
        """(?i)^(?:today|tomorrow|inbox|upcoming|scheduled|flagged|completed|all|my tasks|tasks|reminders|my day|important|planned|lists?|done|edit|cancel|search|back|menu|settings|\+?\s*(?:add|new)(?:\s+(?:a|an))?\s+(?:task|reminder|item|list|note)s?|show completed|hide completed|\d+\s+(?:items?|tasks?|completed|reminders?)|lte|5g|4g|wi-?fi)$""",
    )

    // ---- small readers ----

    /** A date (and maybe a time) from whatever an export wrote: ISO, ISO with time, US or EU slashes, or words. */
    fun parseDate(raw: String, today: LocalDate): Pair<LocalDate, String?>? {
        val s = raw.trim()
        if (s.isBlank()) return null
        if (Regex("""^\d{4}-\d{2}-\d{2}$""").matches(s)) runCatching { return LocalDate.parse(s) to null }
        runCatching { val t = kotlinx.datetime.format.DateTimeComponents.Formats.ISO_DATE_TIME_OFFSET.parse(s).toLocalDateTime(); return t.date to t.time.toString().take(5).takeIf { it != "00:00" } }
        runCatching { val t = LocalDateTime.parse(s.replace(' ', 'T')); return t.toLocalDate() to t.toLocalTime().toString().take(5).takeIf { it != "00:00" } }
        Regex("""^(\d{8})(?:T(\d{2})(\d{2}))?""").find(s)?.let { m ->
            runCatching {
                val d = LocalDate.parse(m.groupValues[1], "yyyyMMdd")
                return d to m.groupValues[2].takeIf { it.isNotBlank() }?.let { "$it:${m.groupValues[3]}" }
            }
        }
        listOf("M/d/yyyy", "d/M/yyyy", "M/d/yy", "d.M.yyyy", "MMM d, yyyy", "d MMM yyyy").forEach { f ->
            runCatching { return LocalDate.parse(s.substringBefore(' ').takeIf { f.none { it == ' ' } } ?: s, f) to null }
        }
        // "every day", "Oct 12", "next friday": read as Quado would.
        val t = (Quado.quick("x $s", today, "task")?.suggestion as? Suggestion.NewTask)?.task ?: return null
        return com.quadrant.core.time.Dates.parseIso(t.dueDate)?.let { it to t.dueTime.ifBlank { null } }
    }

    private fun quadrantFor(raw: String, todoist: Boolean): Quadrant? {
        val p = raw.trim().lowercase()
        if (p.isBlank()) return null
        val n = p.removePrefix("p").toIntOrNull()
        return when {
            p in setOf("high", "urgent", "highest", "important", "!!!") -> Quadrant.DO
            p in setOf("medium", "normal", "!!") -> Quadrant.SCHEDULE
            p in setOf("low", "lowest", "!") -> Quadrant.DELEGATE
            n != null && todoist -> when (n) { 4 -> Quadrant.DO; 3 -> Quadrant.SCHEDULE; 2 -> Quadrant.DELEGATE; else -> null }
            n != null -> when (n) { 1 -> Quadrant.DO; 2 -> Quadrant.SCHEDULE; 3 -> Quadrant.DELEGATE; else -> null }
            else -> null
        }
    }

    /** Checklist lines kept as the app's own checklist so they stay tappable. */
    private fun checklist(body: String): String = body.lines().joinToString("\n") { line ->
        val l = line.trimStart()
        when {
            Regex("""^[-*]\s*\[[xX]\]\s*""").containsMatchIn(l) || Regex("""^[☑☒✓✔✅]\s*""").containsMatchIn(l) -> "[x] " + l.replace(Regex("""^[-*]?\s*(?:\[[xX]\]|[☑☒✓✔✅])\s*"""), "")
            Regex("""^[-*]\s*\[\s?\]\s*""").containsMatchIn(l) || Regex("""^[☐□○◯]\s*""").containsMatchIn(l) -> "[ ] " + l.replace(Regex("""^[-*]?\s*(?:\[\s?\]|[☐□○◯])\s*"""), "")
            else -> line
        }
    }

    private fun htmlTitle(html: String): String? =
        Regex("""<title>(.*?)</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(html)?.groupValues?.get(1)?.let(::unescapeXml)?.trim()?.ifBlank { null }

    private fun htmlToText(html: String): String = unescapeXml(
        html.replace(Regex("""(?is)<(script|style|head)[^>]*>.*?</\1>"""), "")
            .replace(Regex("""(?i)<br\s*/?>|</(?:p|div|li|h\d|tr)>"""), "\n")
            .replace(Regex("""(?i)<li[^>]*>"""), "- ")
            .replace(Regex("""<[^>]+>"""), ""),
    ).lines().joinToString("\n") { it.trimEnd() }.replace(Regex("""\n{3,}"""), "\n\n").trim()

    private fun unescapeXml(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
        .replace("&#39;", "'").replace("&apos;", "'").replace("&nbsp;", " ").replace("&amp;", "&")

    /** A small, forgiving CSV reader: quotes, doubled quotes, separators and newlines inside quotes. */
    private fun csv(text: String, sep: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                c == '"' -> quoted = !quoted
                !quoted && c == sep -> { row += cell.toString(); cell.clear() }
                !quoted && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && text.getOrNull(i + 1) == '\n') i++
                    row += cell.toString(); cell.clear()
                    if (row.any { it.isNotBlank() }) rows += row
                    row = mutableListOf()
                }
                else -> cell.append(c)
            }
            i++
        }
        row += cell.toString()
        if (row.any { it.isNotBlank() }) rows += row
        return rows
    }
}
