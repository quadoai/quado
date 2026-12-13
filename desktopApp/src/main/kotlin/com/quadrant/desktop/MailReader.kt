package com.quadrant.desktop

import com.quadrant.core.assist.Finder
import com.quadrant.core.data.Content
import org.json.JSONObject
import java.io.File

/**
 * Found for you, from the person's mail (2026-11-29, the user: Quado should "read it and schedule
 * tasks, events ... with users consent and permissions"). One account, over IMAP with an app password
 * (Gmail, Outlook, iCloud, Yahoo and Fastmail all offer them; Proton through its Bridge). The inbox is
 * opened read only, so nothing is marked read, moved or deleted; each new message goes through
 * [Finder] on this computer and only offers come out. The password lives in its own file, readable by
 * this user only, never synced and never in a backup.
 */
object MailReader {
    data class Account(val email: String, val password: String, val host: String, val port: Int, val starttls: Boolean, val lastUid: Long = 0L, val lastCheck: Long = 0L, val lastError: String = "", val uidValidity: Long = 0L)

    private val file: File get() = File(FileStore.defaultLocation().parentFile, "mail.json")

    fun load(): Account? = runCatching {
        val o = JSONObject(file.readText())
        Account(o.getString("email"), o.getString("password"), o.getString("host"), o.getInt("port"), o.optBoolean("starttls"), o.optLong("lastUid"), o.optLong("lastCheck"), o.optString("lastError"), o.optLong("uidValidity"))
    }.getOrNull()

    fun save(a: Account) {
        val f = file
        f.parentFile.mkdirs()
        val tmp = File(f.parentFile, "mail.json.tmp")
        tmp.writeText(JSONObject().put("email", a.email).put("password", a.password).put("host", a.host).put("port", a.port).put("starttls", a.starttls)
            .put("lastUid", a.lastUid).put("lastCheck", a.lastCheck).put("lastError", a.lastError).put("uidValidity", a.uidValidity).toString())
        runCatching { tmp.setReadable(false, false); tmp.setReadable(true, true); tmp.setWritable(false, false); tmp.setWritable(true, true) }
        java.nio.file.Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }

    fun forget() { runCatching { file.delete() } }

    /** The server for a mail address, when the provider is a known one: host, port, STARTTLS. */
    fun preset(email: String): Triple<String, Int, Boolean> = when (email.substringAfter('@').lowercase()) {
        "gmail.com", "googlemail.com" -> Triple("imap.gmail.com", 993, false)
        "outlook.com", "hotmail.com", "live.com", "msn.com" -> Triple("outlook.office365.com", 993, false)
        "icloud.com", "me.com", "mac.com" -> Triple("imap.mail.me.com", 993, false)
        "yahoo.com", "ymail.com" -> Triple("imap.mail.yahoo.com", 993, false)
        "fastmail.com", "fastmail.fm" -> Triple("imap.fastmail.com", 993, false)
        // Proton's Bridge runs on this computer and speaks plain IMAP with STARTTLS.
        "proton.me", "protonmail.com", "pm.me" -> Triple("127.0.0.1", 1143, true)
        else -> Triple("imap." + email.substringAfter('@').lowercase(), 993, false)
    }

    /** Where to make an app password, for the line under the box. */
    fun appPasswordHelp(email: String): String = when (email.substringAfter('@').lowercase()) {
        "gmail.com", "googlemail.com" -> "Gmail: Google Account, Security, 2 Step Verification, App passwords."
        "outlook.com", "hotmail.com", "live.com" -> "Outlook: Microsoft account, Security, Advanced security options, App passwords."
        "icloud.com", "me.com", "mac.com" -> "iCloud: account.apple.com, Sign In and Security, App Specific Passwords."
        "yahoo.com", "ymail.com" -> "Yahoo: Account security, Generate app password."
        "proton.me", "protonmail.com", "pm.me" -> "Proton: install Proton Mail Bridge, then use the password it shows."
        else -> "Your mail provider's security settings have an app password for mail apps."
    }

    private fun session(a: Account): jakarta.mail.Session {
        val p = java.util.Properties()
        if (a.starttls) {
            p["mail.store.protocol"] = "imap"; p["mail.imap.starttls.enable"] = "true"; p["mail.imap.starttls.required"] = "true"
            p["mail.imap.ssl.trust"] = a.host
        } else {
            p["mail.store.protocol"] = "imaps"; p["mail.imaps.ssl.checkserveridentity"] = "true"
        }
        listOf("imap", "imaps").forEach { pr -> p["mail.$pr.connectiontimeout"] = "15000"; p["mail.$pr.timeout"] = "20000"; p["mail.$pr.peek"] = "true" }
        return jakarta.mail.Session.getInstance(p)
    }

    private fun open(a: Account): jakarta.mail.Store =
        session(a).getStore(if (a.starttls) "imap" else "imaps").also { it.connect(a.host, a.port, a.email, a.password) }

    /** Signs in and looks at the inbox, nothing more: for the Connect button. */
    fun test(a: Account): Result<Int> = runCatching {
        open(a).use { st -> st.getFolder("INBOX").let { f -> f.open(jakarta.mail.Folder.READ_ONLY); val n = f.messageCount; f.close(false); n } }
    }

    /**
     * Reads what arrived since the last look (the first look: the last three days, at most 50 messages)
     * and keeps what [Finder] offers. Returns how many new offers there are.
     */
    suspend fun check(content: Content): Int {
        val a = load() ?: return 0
        var found = 0
        val outcome = runCatching {
            open(a).use { st ->
                val inbox = st.getFolder("INBOX") as org.eclipse.angus.mail.imap.IMAPFolder
                inbox.open(jakarta.mail.Folder.READ_ONLY)
                try {
                    // A new UIDVALIDITY means the server numbered the inbox afresh: the old mark means nothing, so look again from the start.
                    val validity = inbox.uidValidity
                    val lastUid = if (a.uidValidity != 0L && a.uidValidity != validity) 0L else a.lastUid
                    val msgs: Array<jakarta.mail.Message> = if (lastUid > 0) inbox.getMessagesByUID(lastUid + 1, jakarta.mail.UIDFolder.MAXUID)
                    else {
                        val since = java.util.Date(System.currentTimeMillis() - 3 * 86_400_000L)
                        inbox.search(jakarta.mail.search.ReceivedDateTerm(jakarta.mail.search.ComparisonTerm.GE, since))
                    }
                    var top = lastUid
                    val today = java.time.LocalDate.now().let { kotlinx.datetime.LocalDate(it.year, it.monthValue, it.dayOfMonth) }
                    msgs.filter { inbox.getUID(it) > lastUid }.takeLast(50).forEach { m ->
                        top = maxOf(top, inbox.getUID(m))
                        val from = (m.from?.firstOrNull() as? jakarta.mail.internet.InternetAddress)?.let { it.personal ?: it.address }.orEmpty()
                        val f = Finder.look("mail", a.email, from, m.subject.orEmpty(), textOf(m).take(4_000), m.receivedDate?.time ?: System.currentTimeMillis(), today)
                        if (f != null && content.addFind(f)) found++
                    }
                    // A first look with nothing found still moves the mark, so old mail is never read twice.
                    if (top == 0L && msgs.isNotEmpty()) top = inbox.getUID(msgs.last())
                    if (top == 0L) top = inbox.uidNext - 1
                    save(a.copy(lastUid = top, lastCheck = System.currentTimeMillis(), lastError = "", uidValidity = validity))
                } finally { inbox.close(false) }
            }
        }
        outcome.onFailure { save(a.copy(lastCheck = System.currentTimeMillis(), lastError = it.message?.take(160) ?: "The mail server didn't answer")) }
        return found
    }

    /** A message's words: the plain part when there is one, else the HTML part with its tags taken out. */
    private fun textOf(p: jakarta.mail.Part): String = runCatching {
        when {
            p.isMimeType("text/plain") -> p.content as String
            p.isMimeType("text/html") -> (p.content as String).replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ").replace(Regex("<[^>]+>"), " ")
                .replace("&nbsp;", " ").replace("&amp;", "&").replace(Regex("&#?\\w+;"), " ")
            p.isMimeType("multipart/*") -> {
                val mp = p.content as jakarta.mail.Multipart
                val parts = (0 until mp.count).map { mp.getBodyPart(it) }
                (parts.firstOrNull { it.isMimeType("text/plain") } ?: parts.firstOrNull { it.isMimeType("text/html") } ?: parts.firstOrNull { it.isMimeType("multipart/*") })?.let { textOf(it) }.orEmpty()
            }
            else -> ""
        }
    }.getOrDefault("")
}
