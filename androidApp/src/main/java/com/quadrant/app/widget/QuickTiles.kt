package com.quadrant.app.widget

import com.quadrant.ui.*

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.quadrant.app.MainActivity
import com.quadrant.app.R
import com.quadrant.core.data.TileLook

/**
 * Quado in Quick Settings (7.0.5, the user: "a tile for Quado that can be accessed quickly, a
 * tile for the matrix, for Quado to quick listen, a tile for Calendar, for notes").
 *
 * Back to the way they first were (7.5.0, the user: "revert the tiles to how they originally
 * were … it's very slow for a tile to open up"): the doing tiles open the widgets' own small
 * sheets over whatever is on screen, which come up at once, instead of starting the whole app
 * (7.0.9 to 7.4.0). Ask Quado and Quado listens open Quado's sheet, Add a task, Add an event and
 * New note their sheets, Quick capture and Quick scan theirs. Matrix, Calendar and Notes open the
 * app at that tab, as they always did. None of them is ever "on".
 *
 * Added by the person in the shade's Edit tiles. Opening anything from the lock screen asks for
 * the phone to be unlocked first, so nothing of theirs shows on a locked phone.
 */
abstract class QuickTile : TileService() {

    /** What the tile opens. */
    abstract fun intent(context: Context): Intent

    /** Each tile's own request code, so their pending intents never replace one another. */
    abstract val code: Int

    /** The line under the tile's name: which app it belongs to, or what it does. */
    open val subtitle: String = "Quado"

    /** Opens over the lock screen without asking to unlock (only Quick capture, which shows nothing saved). */
    open val overLock: Boolean = false

    /** The tile's sign in each look ([TileLook]). */
    abstract val quadoIcon: Int
    abstract val simpleIcon: Int

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            icon = Icon.createWithResource(this@QuickTile, if (look(this@QuickTile) == TileLook.SIMPLE) simpleIcon else quadoIcon)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) subtitle = this@QuickTile.subtitle
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (isLocked && !overLock) unlockAndRun { open() } else open()
    }

    private fun open() {
        val intent = intent(this).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            val pending = PendingIntent.getActivity(this, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            startActivityAndCollapse(pending)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        private const val PREFS = "tiles"

        /** Every tile, for redrawing them all when the look changes. */
        private val ALL = listOf(
            AskQuadoTile::class.java, ListenTile::class.java, CaptureTile::class.java, ScanTile::class.java,
        )

        /**
         * The look, read without waiting: a tile answers the moment the shade opens, so the setting
         * is copied here from the store whenever it changes ([setLook]).
         */
        fun look(context: Context): TileLook =
            TileLook.fromKey(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("look", null))

        /** Keeps the copy in step with Settings and asks every tile in the shade to redraw. */
        fun setLook(context: Context, look: TileLook) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (prefs.getString("look", null) == look.key) return
            prefs.edit().putString("look", look.key).apply()
            ALL.forEach { runCatching { TileService.requestListeningState(context, ComponentName(context, it)) } }
        }
    }
}

/** Quado's sheet over whatever is on screen, as the Quado widget opens it. */
class AskQuadoTile : QuickTile() {
    override val code = 7101
    override val subtitle = "Type or speak"
    override val quadoIcon = R.drawable.ic_tile_q_quado
    override val simpleIcon = R.drawable.ic_tile_quado
    override fun intent(context: Context) = quickAssistIntent(context, null)
}

/** Quado's sheet with the microphone already listening. */
class ListenTile : QuickTile() {
    override val code = 7102
    override val subtitle = "Speak now"
    override val quadoIcon = R.drawable.ic_tile_q_listen
    override val simpleIcon = R.drawable.ic_tile_listen
    override fun intent(context: Context) = quickAssistIntent(context, null).putExtra(QuickAssistActivity.EXTRA_LISTEN, true)
}

// Four tiles (2026-11-27, the user: "keep the 4 best tiles"): Ask Quado, Quado listens, Quick capture
// and Quick scan. The tab tiles and the three single adds went: the app icon opens a tab, and Quick
// capture already takes a task, an event or a note in one sheet.

/**
 * Quick capture (7.2.0): a line typed or spoken and saved, without the app opening. Works from
 * the lock screen too, since the sheet only writes and shows nothing that was saved before.
 */
class CaptureTile : QuickTile() {
    override val code = 7109
    override val subtitle = "Save a thought"
    override val overLock = true
    override val quadoIcon = R.drawable.ic_tile_q_capture
    override val simpleIcon = R.drawable.ic_tile_capture
    override fun intent(context: Context) = Intent(context, QuickCaptureActivity::class.java)
}

/**
 * Quick scan (7.5.0): the camera straight away, the page found and straightened, saved as a PDF
 * to Files without the app opening. Asks to unlock first, like every tile but Quick capture:
 * the sheet ends by showing the scan.
 */
class ScanTile : QuickTile() {
    override val code = 7110
    override val subtitle = "Scan a page"
    override val quadoIcon = R.drawable.ic_tile_q_scan
    override val simpleIcon = R.drawable.ic_tile_scan
    override fun intent(context: Context) = Intent(context, QuickScanActivity::class.java)
}
