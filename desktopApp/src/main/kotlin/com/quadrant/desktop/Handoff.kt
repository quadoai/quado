package com.quadrant.desktop

import com.quadrant.ui.*

import kotlinx.coroutines.channels.Channel
import java.io.File
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * One Quado per person on this computer (7.1.0). Opening a calendar file, or Quado itself, while
 * it is already running hands the request to the running copy and quits, instead of starting a
 * second window that would write to the same file. Only this computer can reach it (loopback),
 * and both sides prove they hold this person's secret ([ClaudeLink.token], [LinkProof]) before any
 * request is sent, so two people signed in at once each keep their own.
 *
 * What arrives goes into [inbox]: `"raise"` to come forward, `"quick"` to open the quick add window
 * (`--quick-add`), or `"ics:<path>"` to bring a calendar file in.
 */
object Handoff {
    const val PORT = 47629
    private val hello = "QUADO2 " + System.getProperty("user.name").orEmpty()

    /** Requests for the running window, buffered until the window is up to read them. */
    val inbox = Channel<String>(Channel.UNLIMITED)

    /** True when a copy already running took [requests]; this one should then quit. */
    fun passOn(requests: List<String>): Boolean = runCatching {
        Socket().use { s ->
            s.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), PORT), 600)
            s.soTimeout = 1500
            val secret = ClaudeLink.token()
            val mine = LinkProof.nonce()
            val out = s.getOutputStream().bufferedWriter()
            val input = s.getInputStream().bufferedReader()
            out.write("$hello $mine\n"); out.flush()
            // The running copy proves it is this person's Quado before it is told anything.
            val (theirs, proof) = input.readLine().orEmpty().split(' ').takeIf { it.size == 2 } ?: return@use false
            if (!LinkProof.same(proof, LinkProof.mac(secret, "server", mine, theirs))) return@use false
            out.write(LinkProof.mac(secret, "client", mine, theirs) + "\n")
            (requests.ifEmpty { listOf("raise") }).forEach { out.write(it + "\n") }
            out.write("end\n")
            out.flush()
            input.readLine() == "ok"
        }
    }.getOrDefault(false)

    /** Becomes the copy others hand to. If the port is somebody else's, Quado simply runs alone. */
    fun listen() {
        val secret = runCatching { ClaudeLink.token() }.getOrNull() ?: return
        val server = runCatching { ServerSocket(PORT, 8, InetAddress.getLoopbackAddress()) }.getOrNull() ?: return
        Thread {
            while (true) {
                val s = runCatching { server.accept() }.getOrNull() ?: break
                runCatching {
                    s.use { c ->
                        c.soTimeout = 2000
                        val input = c.getInputStream().bufferedReader()
                        val out = c.getOutputStream()
                        val first = input.readLine().orEmpty()
                        val theirs = first.removePrefix("$hello ")
                        if (!first.startsWith("$hello ") || theirs.isEmpty() || ' ' in theirs) { out.write("no\n".toByteArray()); return@use }
                        val mine = LinkProof.nonce()
                        out.write((mine + " " + LinkProof.mac(secret, "server", theirs, mine) + "\n").toByteArray()); out.flush()
                        if (!LinkProof.same(input.readLine().orEmpty(), LinkProof.mac(secret, "client", theirs, mine))) { out.write("no\n".toByteArray()); return@use }
                        val lines = generateSequence { input.readLine() }.takeWhile { it != "end" }.take(32).toList()
                        lines.forEach { deliver(it) }
                        c.getOutputStream().write("ok\n".toByteArray())
                    }
                }
            }
        }.apply { isDaemon = true; name = "quado-handoff"; start() }
    }

    /** A request from this copy itself (its own command line, or macOS opening a file in it). */
    fun deliver(request: String) {
        val r = request.trim()
        when {
            r == "raise" || r == "quick" -> inbox.trySend(r)
            r.startsWith("ics:") -> File(r.removePrefix("ics:")).takeIf { it.isFile && it.length() < 4L * 1024 * 1024 }?.let { inbox.trySend("ics:" + it.absolutePath) }
        }
    }

    /** The calendar files on a command line, as requests. */
    fun requestsFrom(args: Array<String>): List<String> =
        args.filter { it.endsWith(".ics", ignoreCase = true) || it.endsWith(".ical", ignoreCase = true) || it.endsWith(".ifb", ignoreCase = true) }
            // Only a file:// address is percent encoded; a plain path is taken as it is ("50%off.ics", "C++ meetup.ics").
            .map { a -> if (a.startsWith("file://")) runCatching { java.io.File(java.net.URI(a)).path }.getOrDefault(a.removePrefix("file://")) else a }
            .filter { File(it).isFile }
            .map { "ics:" + File(it).absolutePath }
}
