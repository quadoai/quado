package com.quadrant.core.sync

/**
 * Somewhere a device can leave a file for its other devices to find.
 *
 * Two kinds: storage the person already has (a Nextcloud, a Synology, any WebDAV share,
 * [WebDavRemote]), or since 7.9 Quado's own server (`CloudRemote`), which only ever holds the
 * file sealed with the account's secret.
 */
interface Remote {
    /** The file's contents, or null when it isn't there yet. */
    fun read(name: String): String?

    /** Writes the file, creating the folder if it has to. */
    fun write(name: String, body: String)

    /** True when the server answers and the folder is usable. */
    fun check(): Result<Unit>
}
