package com.quadrant.core.data

import kotlinx.coroutines.flow.Flow

/**
 * Where a platform keeps things. Android has DataStore, the desktop has a file; the shared
 * code only ever needs to read a named string and write one back, so that is all this is.
 *
 * Values are the same JSON the models already encode themselves to, which keeps a backup
 * from one platform readable on another.
 */
interface Store {
    /** Emits the current value for [key] and again whenever it changes. Null when unset. */
    fun watch(key: String): Flow<String?>

    suspend fun read(key: String): String?

    suspend fun write(key: String, value: String?)

    /** Reads, transforms and writes in one go, so two writers can't lose each other's work. */
    suspend fun update(key: String, block: (String?) -> String?)

    companion object Keys {
        const val TASKS = "tasks"
        const val EVENTS = "events"
        const val NOTES = "notes"
        const val CALENDARS = "calendars"
        /** Files kept in folders on their own, not inside a note. */
        const val FILES = "files"
        const val STATS = "stats"
        const val SETTINGS = "settings"
        const val LOCK = "lock"
        /** Ids of things deleted for good, with when — so a delete travels between devices. */
        const val GRAVES = "graves"
        /** Ids kept on this device only (2026-11-28, linking: "keep what's here on this device"): never sent by sync. */
        const val LOCAL_ONLY = "local_only"
        /** What the last sync did, and when, so the next one knows where it left off. */
        const val SYNC_STATE = "sync_state"
        /** Goals for the year, quarter, month and week (7.21.0); synced and backed up like habits. */
        const val GOALS = "goals"
        /** Habits and their ticks. */
        const val HABITS = "habits"
        /** Notes and task sets used again and again. */
        const val TEMPLATES = "templates"
        /** What is in the vault (names only; the documents are encrypted files). Never synced. */
        const val VAULT = "vault"
        /** What Quado found in mail and notifications (2026-11-29): this device only, never synced or backed up. */
        const val FINDS = "finds"
    }
}
