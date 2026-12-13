package com.quadrant.core.data

import com.quadrant.core.json.JSONArray
import com.quadrant.core.json.JSONObject
import com.quadrant.core.time.nowMillis
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Private calendar links on this device ([LinkedCalendars]): the list in `calendar-links.json`, each
 * calendar's last copy in `linked/<key>.ics` so it still shows offline. Readable by this user only,
 * never synced and never in a backup (the address is a password to the calendar). The fetch goes from
 * this device straight to the calendar's own server; nothing passes through Quado's.
 */
class CalendarLinks(private val dir: File) {
    private val file get() = File(dir, "calendar-links.json")
    private val cache get() = File(dir, "linked")

    fun load(): List<LinkedCalendars.Link> = runCatching {
        val a = JSONArray(file.readText())
        (0 until a.length()).map { i -> a.getJSONObject(i).let { LinkedCalendars.Link(it.getString("url"), it.optString("name"), it.optLong("fetched"), it.optString("error")) } }
    }.getOrDefault(emptyList())

    private fun save(links: List<LinkedCalendars.Link>) {
        dir.mkdirs()
        val a = JSONArray()
        links.forEach { a.put(JSONObject().put("url", it.url).put("name", it.name).put("fetched", it.fetched).put("error", it.error)) }
        write(file, a.toString())
    }

    private fun write(f: File, text: String) {
        f.parentFile.mkdirs()
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(text)
        runCatching { tmp.setReadable(false, false); tmp.setReadable(true, true); tmp.setWritable(false, false); tmp.setWritable(true, true) }
        java.nio.file.Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }

    private fun key(url: String): String =
        com.quadrant.core.crypto.Crypto.sha256(url.encodeToByteArray()).take(8).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    /** Fetches a new link once before keeping it, so a wrong address is said at once. */
    fun add(raw: String): Result<LinkedCalendars.Link> = runCatching {
        val url = LinkedCalendars.normalize(raw) ?: error("That isn't a calendar link. It starts with https:// or webcal://.")
        val text = fetch(url)
        val link = LinkedCalendars.Link(url, LinkedCalendars.nameOf(text, url), nowMillis())
        synchronized(LOCK) {
            write(File(cache, key(url) + ".ics"), text)
            save(load().filterNot { it.url == url } + link)
        }
        link
    }

    fun remove(url: String) = synchronized(LOCK) {
        save(load().filterNot { it.url == url })
        runCatching { File(cache, key(url) + ".ics").delete() }
        Unit
    }

    /**
     * Fetches every link again; one that fails keeps its last copy and says why. The fetches run
     * outside the lock and land on the list as it is then, so a link added or removed meanwhile stays
     * that way. [Link.fetched] is the last try either way, so a broken link waits its turn too.
     */
    fun refresh(limit: Int = Int.MAX_VALUE) {
        val got = load().take(limit).associate { l -> l.url to runCatching { fetch(l.url) } }
        if (got.isEmpty()) return
        synchronized(LOCK) {
            save(load().map { l ->
                val r = got[l.url] ?: return@map l
                r.fold(
                    { text -> write(File(cache, key(l.url) + ".ics"), text); l.copy(name = LinkedCalendars.nameOf(text, l.url), fetched = nowMillis(), error = "") },
                    { e -> l.copy(fetched = nowMillis(), error = e.message ?: "Couldn't reach it") },
                )
            })
        }
    }

    /** Every linked calendar's events, from the copies on this device. */
    fun events(limit: Int = Int.MAX_VALUE): List<Event> = load().take(limit).flatMap { l ->
        val k = key(l.url)
        runCatching { LinkedCalendars.events(File(cache, "$k.ics").readText(), l.name, k) }.getOrDefault(emptyList())
    }

    private companion object { val LOCK = Any() }

    private fun fetch(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 30_000; c.instanceFollowRedirects = true
        c.setRequestProperty("Accept", "text/calendar, */*")
        try {
            val code = c.responseCode
            if (code == 401 || code == 403 || code == 404) error("The calendar refused the link. Copy the private address again.")
            if (code !in 200..299) error("The calendar answered $code.")
            val text = c.inputStream.bufferedReader().use { it.readText() }
            if (!text.contains("BEGIN:VCALENDAR", true)) error("That address isn't a calendar.")
            return text
        } finally { c.disconnect() }
    }
}
