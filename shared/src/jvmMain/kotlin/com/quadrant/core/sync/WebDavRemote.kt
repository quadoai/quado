package com.quadrant.core.sync

import com.quadrant.core.Log
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

/**
 * WebDAV, spoken with the plain verbs: HEAD to see the folder, GET and PUT for the file itself.
 * Written against HttpURLConnection so it works the same on the phone and on the desktop
 * without either of them gaining a dependency. HttpURLConnection refuses MKCOL, so the
 * person makes the folder once on their server and Quado says so when it is missing.
 */
class WebDavRemote(
    baseUrl: String,
    private val username: String,
    private val password: String,
    private val folder: String = "quadrant",
    private val timeoutSeconds: Int = 8,
) : Remote {

    private val root: String = baseUrl.trim().trimEnd('/')

    private fun folderUrl(): String = "$root/${folder.trim('/')}"
    private fun fileUrl(name: String): String = "${folderUrl()}/$name"

    private fun open(url: String, method: String): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = timeoutSeconds * 1000
        connection.readTimeout = timeoutSeconds * 1000
        connection.instanceFollowRedirects = true
        if (username.isNotBlank()) {
            val token = Base64.getEncoder().encodeToString("$username:$password".toByteArray(Charsets.UTF_8))
            connection.setRequestProperty("Authorization", "Basic $token")
        }
        connection.setRequestProperty("User-Agent", "Quado")
        return connection
    }

    override fun read(name: String): String? {
        val connection = open(fileUrl(name), "GET")
        return try {
            when (val code = connection.responseCode) {
                200 -> connection.inputStream.bufferedReader().use { it.readText() }
                404 -> null
                401, 403 -> throw IOException("The server refused those details ($code).")
                else -> throw IOException("The server answered $code.")
            }
        } finally {
            connection.disconnect()
        }
    }

    override fun write(name: String, body: String) {
        ensureFolder()
        val connection = open(fileUrl(name), "PUT")
        try {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code == 409 || code == 404) throw IOException(noFolder())
            if (code !in 200..204) throw IOException("The server wouldn't take the file ($code).")
        } finally {
            connection.disconnect()
        }
    }

    override fun check(): Result<Unit> = runCatching {
        if (root.isBlank()) throw IOException("No address yet.")
        ensureFolder()
        // A read that comes back empty is fine: it means nothing has been put there yet.
        read(Sync.FILE)
        Unit
    }.onFailure { Log.w("Sync", "server check failed: ${it.message}") }

    private fun noFolder() = "Make a folder named \"${folder.trim('/')}\" on your server first, then sync again."

    /** WebDAV will not create a file in a folder that doesn't exist, so the folder must be there. */
    private fun ensureFolder() {
        val probe = open(folderUrl(), "HEAD")
        // Only a clear "not found" means no folder; a refusal or a server that won't answer HEAD is left to the PUT to say.
        val exists = try {
            probe.responseCode != 404
        } finally {
            probe.disconnect()
        }
        if (!exists) throw IOException(noFolder())
    }
}
