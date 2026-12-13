package com.quadrant.app.assist

import com.quadrant.ui.*

import android.content.Context
import com.quadrant.core.assist.QuadoChatStore
import com.quadrant.core.assist.QuadoChats
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** Quado's chats on this phone (7.6.6): the shared [QuadoChatStore] over a file in the app's own storage. */
object ChatStore {
    val chats: StateFlow<List<QuadoChats.Chat>> get() = QuadoChatStore.chats
    fun file(context: Context) = File(context.applicationContext.filesDir, "quado-chats.json")
    fun load(context: Context) = QuadoChatStore.attach(file(context))
    /** Every chat gone, from disk too (Delete everything). */
    fun clear(context: Context) = QuadoChatStore.clear(file(context))
    @Suppress("UNUSED_PARAMETER") fun save(context: Context, chat: QuadoChats.Chat) = QuadoChatStore.save(chat)
    @Suppress("UNUSED_PARAMETER") fun delete(context: Context, id: String) = QuadoChatStore.delete(id)
}
