package com.quadrant.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.unit.dp

/**
 * Quadrant's own icons.
 *
 * Every Android app that reaches for the stock set ends up looking like every other Android
 * app. These are drawn here instead, to one grammar: a 24-unit box, a 1.8 stroke with round
 * ends, generous corner rounding, and square forms wherever a square will do — the same
 * geometry as the mark and the same squared-off feel as the type. Nothing is filled except
 * the odd dot, so they sit at any size and take any colour.
 */
object QIcons {

    // ---- the grammar ----

    private fun icon(name: String, width: Float = 1.8f, build: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f,
        ).apply {
            addPath(
                pathData = androidx.compose.ui.graphics.vector.PathData(build),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()

    private fun solid(name: String, build: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f,
        ).apply {
            addPath(pathData = androidx.compose.ui.graphics.vector.PathData(build), fill = SolidColor(Color.Black))
        }.build()

    private fun PathBuilder.line(x1: Float, y1: Float, x2: Float, y2: Float) {
        moveTo(x1, y1); lineTo(x2, y2)
    }

    private fun PathBuilder.poly(vararg points: Float) {
        moveTo(points[0], points[1])
        var i = 2
        while (i < points.size) { lineTo(points[i], points[i + 1]); i += 2 }
    }

    /** A rounded rectangle, the shape the whole set is built out of. */
    private fun PathBuilder.box(x: Float, y: Float, w: Float, h: Float, r: Float = 3f) {
        moveTo(x + r, y)
        lineTo(x + w - r, y); quadTo(x + w, y, x + w, y + r)
        lineTo(x + w, y + h - r); quadTo(x + w, y + h, x + w - r, y + h)
        lineTo(x + r, y + h); quadTo(x, y + h, x, y + h - r)
        lineTo(x, y + r); quadTo(x, y, x + r, y)
        close()
    }

    private fun PathBuilder.dot(cx: Float, cy: Float, r: Float = 1f) {
        moveTo(cx - r, cy)
        arcTo(r, r, 0f, true, true, cx + r, cy)
        arcTo(r, r, 0f, true, true, cx - r, cy)
        close()
    }

    private fun PathBuilder.ring(cx: Float, cy: Float, r: Float) {
        moveTo(cx - r, cy)
        arcTo(r, r, 0f, true, true, cx + r, cy)
        arcTo(r, r, 0f, true, true, cx - r, cy)
    }

    // ---- the set ----

    /** The mark itself, at icon size: four cells, the first one leading. */
    val Matrix = icon("q_matrix") {
        box(3.5f, 3.5f, 7.5f, 7.5f, 2.2f)
        box(13f, 3.5f, 7.5f, 7.5f, 2.2f)
        box(3.5f, 13f, 7.5f, 7.5f, 2.2f)
        box(13f, 13f, 7.5f, 7.5f, 2.2f)
    }

    val Add = icon("q_add") { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
    val Close = icon("q_close") { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
    val Check = icon("q_check") { poly(5f, 12.5f, 10f, 17.5f, 19f, 6.5f) }
    val ChevronRight = icon("q_chevron_right") { poly(9.5f, 5f, 16.5f, 12f, 9.5f, 19f) }
    val ChevronLeft = icon("q_chevron_left") { poly(14.5f, 5f, 7.5f, 12f, 14.5f, 19f) }
    val ExpandMore = icon("q_expand_more") { poly(5f, 9.5f, 12f, 16.5f, 19f, 9.5f) }
    val ExpandLess = icon("q_expand_less") { poly(5f, 14.5f, 12f, 7.5f, 19f, 14.5f) }
    val ArrowBack = icon("q_arrow_back") { poly(10.5f, 5.5f, 4f, 12f, 10.5f, 18.5f); line(4f, 12f, 20f, 12f) }
    val ArrowUp = icon("q_arrow_up") { poly(5.5f, 10.5f, 12f, 4f, 18.5f, 10.5f); line(12f, 4f, 12f, 20f) }
    val Undo = icon("q_undo") {
        poly(9f, 5f, 4.5f, 9.5f, 9f, 14f)
        moveTo(4.5f, 9.5f); lineTo(14f, 9.5f)
        arcTo(5f, 5f, 0f, false, true, 14f, 19.5f)
        lineTo(10f, 19.5f)
    }
    val Repeat = icon("q_repeat") {
        moveTo(6.5f, 9f); lineTo(15f, 9f); arcTo(3.5f, 3.5f, 0f, false, true, 15f, 16f); lineTo(9f, 16f)
        poly(9.5f, 6f, 6.5f, 9f, 9.5f, 12f)
    }
    val SwapVert = icon("q_swap") {
        poly(6f, 9f, 9f, 5.5f, 12f, 9f); line(9f, 5.5f, 9f, 15f)
        poly(12f, 15f, 15f, 18.5f, 18f, 15f); line(15f, 18.5f, 15f, 9f)
    }

    val Calendar = icon("q_calendar") {
        box(3.5f, 5.5f, 17f, 15f, 3f)
        line(3.5f, 10f, 20.5f, 10f)
        line(8f, 3.5f, 8f, 7f); line(16f, 3.5f, 16f, 7f)
        dot(9f, 14f, 0.9f); dot(15f, 14f, 0.9f); dot(9f, 17.5f, 0.9f)
    }
    val Event = icon("q_event") {
        box(3.5f, 5.5f, 17f, 15f, 3f)
        line(3.5f, 10f, 20.5f, 10f)
        line(8f, 3.5f, 8f, 7f); line(16f, 3.5f, 16f, 7f)
        line(8f, 14.5f, 16f, 14.5f); line(8f, 17.5f, 13f, 17.5f)
    }
    val Clock = icon("q_clock") { ring(12f, 12f, 8f); poly(12f, 7.5f, 12f, 12f, 15.5f, 14f) }
    val Timer = icon("q_timer") { ring(12f, 13f, 7.5f); line(9.5f, 3.5f, 14.5f, 3.5f); line(12f, 3.5f, 12f, 5.5f); line(12f, 13f, 15.5f, 10.5f) }
    val History = icon("q_history") {
        moveTo(4.5f, 12f); arcTo(7.5f, 7.5f, 0f, true, true, 7f, 17.5f)
        poly(7.5f, 8.5f, 4.5f, 12f, 1.6f, 8.6f)
        poly(12f, 7.5f, 12f, 12f, 15.5f, 14f)
    }

    val Note = icon("q_note") {
        box(4.5f, 3.5f, 15f, 17f, 3f)
        line(8f, 8.5f, 16f, 8.5f); line(8f, 12f, 16f, 12f); line(8f, 15.5f, 13f, 15.5f)
    }
    val Notes = icon("q_notes") { line(4.5f, 7f, 19.5f, 7f); line(4.5f, 12f, 19.5f, 12f); line(4.5f, 17f, 14f, 17f) }
    val Checklist = icon("q_checklist") {
        box(3.5f, 4f, 6f, 6f, 2f); poly(5f, 7f, 6.5f, 8.5f, 8.5f, 5.5f)
        box(3.5f, 14f, 6f, 6f, 2f)
        line(12.5f, 7f, 20.5f, 7f); line(12.5f, 17f, 20.5f, 17f)
    }
    val ListBullets = icon("q_list") {
        dot(5f, 7f, 1.1f); dot(5f, 12f, 1.1f); dot(5f, 17f, 1.1f)
        line(9.5f, 7f, 19.5f, 7f); line(9.5f, 12f, 19.5f, 12f); line(9.5f, 17f, 19.5f, 17f)
    }
    val Agenda = icon("q_agenda") { box(3.5f, 4.5f, 17f, 6f, 2.4f); box(3.5f, 13.5f, 17f, 6f, 2.4f) }
    val Folder = icon("q_folder") {
        moveTo(3.5f, 7f); lineTo(9f, 7f); lineTo(11f, 9.5f); lineTo(20.5f, 9.5f)
        lineTo(20.5f, 18.5f); lineTo(3.5f, 18.5f); close()
    }
    /** Two of them, one behind the other: the shelf rather than a single folder. */
    val Folders = icon("q_folders") {
        moveTo(6.5f, 5f); lineTo(10.5f, 5f); lineTo(12f, 7f); lineTo(21f, 7f)
        moveTo(2.5f, 9f); lineTo(8f, 9f); lineTo(10f, 11.5f); lineTo(19.5f, 11.5f)
        lineTo(19.5f, 19.5f); lineTo(2.5f, 19.5f); close()
    }
    val Tag = icon("q_tag") { line(9f, 4.5f, 7f, 19.5f); line(16f, 4.5f, 14f, 19.5f); line(4.5f, 9f, 19.5f, 9f); line(4.5f, 15f, 19.5f, 15f) }
    val Search = icon("q_search") { ring(11f, 11f, 6.5f); line(15.8f, 15.8f, 20f, 20f) }
    val Pin = icon("q_pin") { line(12f, 13.5f, 12f, 20.5f); box(7.5f, 3.5f, 9f, 10f, 2.6f) }
    val Place = icon("q_place") {
        moveTo(12f, 20.5f); lineTo(6.5f, 13f); arcTo(6.8f, 6.8f, 0f, true, true, 17.5f, 13f); close()
        dot(12f, 9.5f, 1.4f)
    }
    val Archive = icon("q_archive") { box(3.5f, 4f, 17f, 4.5f, 1.8f); box(5f, 8.5f, 14f, 11.5f, 2.6f); line(10f, 13.5f, 14f, 13.5f) }
    val Unarchive = icon("q_unarchive") { box(3.5f, 4f, 17f, 4.5f, 1.8f); box(5f, 8.5f, 14f, 11.5f, 2.6f); poly(9.5f, 15f, 12f, 12f, 14.5f, 15f); line(12f, 12f, 12f, 17.5f) }
    val Trash = icon("q_trash") {
        line(4.5f, 6.5f, 19.5f, 6.5f)
        moveTo(9f, 6.5f); lineTo(9f, 4.2f); lineTo(15f, 4.2f); lineTo(15f, 6.5f)
        moveTo(6.5f, 6.5f); lineTo(7.6f, 20f); lineTo(16.4f, 20f); lineTo(17.5f, 6.5f)
        line(10.5f, 10f, 10.5f, 16.5f); line(13.5f, 10f, 13.5f, 16.5f)
    }
    val TrashSweep = icon("q_trash_sweep") {
        line(4.5f, 6.5f, 15.5f, 6.5f)
        moveTo(6.5f, 6.5f); lineTo(7.5f, 20f); lineTo(14.5f, 20f); lineTo(15.5f, 6.5f)
        line(18f, 10f, 21f, 10f); line(18f, 14f, 21f, 14f)
    }
    val Restore = icon("q_restore") {
        line(4.5f, 6.5f, 19.5f, 6.5f)
        moveTo(6.5f, 6.5f); lineTo(7.6f, 20f); lineTo(16.4f, 20f); lineTo(17.5f, 6.5f)
        poly(9.5f, 13f, 12f, 10f, 14.5f, 13f); line(12f, 10f, 12f, 16.5f)
    }
    val Edit = icon("q_edit") {
        moveTo(4.5f, 19.5f); lineTo(5.5f, 15.5f); lineTo(16f, 5f); lineTo(19f, 8f); lineTo(8.5f, 18.5f); close()
        line(14.5f, 6.5f, 17.5f, 9.5f)
    }
    val Draw = icon("q_draw") {
        moveTo(4.5f, 19.5f); lineTo(5.5f, 15.5f); lineTo(15f, 6f); lineTo(18f, 9f); lineTo(8.5f, 18.5f); close()
        moveTo(12f, 20.5f); arcTo(3f, 3f, 0f, false, false, 18f, 20.5f)
    }
    /** A printer: the paper going in at the top, the body, the page coming out. */
    val Print = icon("q_print") {
        moveTo(7f, 8f); lineTo(7f, 3.5f); lineTo(17f, 3.5f); lineTo(17f, 8f)
        box(3.5f, 8f, 17f, 8.5f, 2.4f)
        moveTo(7f, 14f); lineTo(7f, 20.5f); lineTo(17f, 20.5f); lineTo(17f, 14f); close()
    }
    /** Three dots, stood upright — "more". */
    val More = icon("q_more", width = 2.6f) { dot(12f, 5.5f, 0.6f); dot(12f, 12f, 0.6f); dot(12f, 18.5f, 0.6f) }
    val Copy = icon("q_copy") { box(8.5f, 3.5f, 12f, 12f, 2.6f); box(3.5f, 8.5f, 12f, 12f, 2.6f) }
    val Attach = icon("q_attach") {
        moveTo(16.5f, 7f); lineTo(8.5f, 15f); arcTo(3.2f, 3.2f, 0f, false, false, 13f, 19.5f)
        lineTo(19f, 13.5f); arcTo(5f, 5f, 0f, false, false, 12f, 6.5f); lineTo(6.5f, 12f)
    }
    /** A camera body with its bump and lens — taking a photo of a list or a page. */
    val Camera = icon("q_camera") {
        moveTo(3.5f, 9.5f); arcTo(2.5f, 2.5f, 0f, false, true, 6f, 7f); lineTo(8f, 7f); lineTo(9.5f, 4.8f); lineTo(14.5f, 4.8f); lineTo(16f, 7f); lineTo(18f, 7f)
        arcTo(2.5f, 2.5f, 0f, false, true, 20.5f, 9.5f); lineTo(20.5f, 17.5f); arcTo(2.5f, 2.5f, 0f, false, true, 18f, 20f); lineTo(6f, 20f)
        arcTo(2.5f, 2.5f, 0f, false, true, 3.5f, 17.5f); close()
        moveTo(15.6f, 13.2f); arcTo(3.6f, 3.6f, 0f, true, true, 8.4f, 13.2f); arcTo(3.6f, 3.6f, 0f, true, true, 15.6f, 13.2f)
    }
    val Image = icon("q_image") { box(3.5f, 5f, 17f, 14f, 3f); poly(5f, 16f, 10f, 11f, 13.5f, 14.5f, 16f, 12f, 19.5f, 15.5f); dot(9f, 9f, 1.1f) }
    val Pdf = icon("q_pdf") {
        moveTo(6f, 3.5f); lineTo(14f, 3.5f); lineTo(18.5f, 8f); lineTo(18.5f, 20.5f); lineTo(6f, 20.5f); close()
        poly(14f, 3.5f, 14f, 8f, 18.5f, 8f)
        line(9f, 13f, 15f, 13f); line(9f, 16.5f, 13f, 16.5f)
    }
    val Scanner = icon("q_scanner") {
        poly(4f, 8f, 4f, 4f, 8f, 4f); poly(16f, 4f, 20f, 4f, 20f, 8f)
        poly(20f, 16f, 20f, 20f, 16f, 20f); poly(8f, 20f, 4f, 20f, 4f, 16f)
        line(7f, 12f, 17f, 12f)
    }
    val Download = icon("q_download") { line(12f, 4f, 12f, 15f); poly(7.5f, 10.5f, 12f, 15f, 16.5f, 10.5f); line(5f, 19.5f, 19f, 19.5f) }
    /** An arrow rising out of an open tray: hand it to another app (7.7.6). */
    val Share = icon("q_share") { line(12f, 3.5f, 12f, 14f); poly(8f, 7.5f, 12f, 3.5f, 16f, 7.5f); poly(8f, 10.5f, 5.5f, 10.5f, 5.5f, 20f, 18.5f, 20f, 18.5f, 10.5f, 16f, 10.5f) }
    val Upload = icon("q_upload") { line(12f, 19f, 12f, 8f); poly(7.5f, 12.5f, 12f, 8f, 16.5f, 12.5f); line(5f, 4.5f, 19f, 4.5f) }
    val Backup = icon("q_backup") { box(3.5f, 4.5f, 17f, 15f, 3f); line(12f, 8f, 12f, 16f); poly(8.5f, 11.5f, 12f, 8f, 15.5f, 11.5f) }
    val Box = icon("q_box") { box(3.5f, 7f, 17f, 13f, 2.6f); line(3.5f, 11.5f, 20.5f, 11.5f); line(10f, 15.5f, 14f, 15.5f) }
    val Bell = icon("q_bell") {
        moveTo(6f, 17f); lineTo(6f, 11f); arcTo(6f, 6f, 0f, false, true, 18f, 11f); lineTo(18f, 17f); close()
        line(4.5f, 17f, 19.5f, 17f)
        moveTo(10f, 19.5f); arcTo(2.2f, 2.2f, 0f, false, false, 14f, 19.5f)
    }
    val Palette = icon("q_palette") {
        box(3.5f, 3.5f, 8f, 8f, 2.4f); box(12.5f, 3.5f, 8f, 8f, 2.4f)
        box(3.5f, 12.5f, 8f, 8f, 2.4f); ring(16.5f, 16.5f, 4f)
    }
    /** Faders rather than a cog: a cog at this size is indistinguishable from a sun. */
    val Settings = icon("q_settings") {
        line(3.5f, 7f, 20.5f, 7f); dot(15f, 7f, 2.1f)
        line(3.5f, 12f, 20.5f, 12f); dot(8.5f, 12f, 2.1f)
        line(3.5f, 17f, 20.5f, 17f); dot(16f, 17f, 2.1f)
    }
    val Person = icon("q_person") { ring(12f, 8.5f, 4f); moveTo(4.5f, 20.5f); arcTo(7.5f, 6.5f, 0f, false, true, 19.5f, 20.5f) }
    val Help = icon("q_help") {
        ring(12f, 12f, 8.2f)
        moveTo(9.4f, 9.6f); arcTo(2.8f, 2.8f, 0f, false, true, 12.8f, 13.4f); lineTo(12f, 14.6f)
        dot(12f, 17.2f, 0.95f)
    }
    /** A bulb: a tip (7.6.3). */
    val Tip = icon("q_tip") {
        moveTo(9.4f, 15f); arcTo(6f, 6f, 0f, true, true, 14.6f, 15f); lineTo(14.6f, 16.8f); lineTo(9.4f, 16.8f); close()
        line(9.8f, 19.2f, 14.2f, 19.2f)
        line(10.8f, 21.4f, 13.2f, 21.4f)
    }
    /** A speech bubble with a plus: a new chat (7.6.6). */
    val NewChat = icon("q_new_chat") {
        moveTo(7.5f, 18.5f); lineTo(4.5f, 20.8f); lineTo(4.5f, 7.5f)
        arcTo(3f, 3f, 0f, false, true, 7.5f, 4.5f); lineTo(16.5f, 4.5f)
        arcTo(3f, 3f, 0f, false, true, 19.5f, 7.5f); lineTo(19.5f, 15.5f)
        arcTo(3f, 3f, 0f, false, true, 16.5f, 18.5f); close()
        line(12f, 8.2f, 12f, 14.8f); line(8.7f, 11.5f, 15.3f, 11.5f)
    }
    val Eye = icon("q_eye") {
        moveTo(3f, 12f); quadTo(12f, 4.5f, 21f, 12f); quadTo(12f, 19.5f, 3f, 12f); close()
        ring(12f, 12f, 2.6f)
    }
    val Sun = icon("q_sun") {
        ring(12f, 12f, 4.2f)
        line(12f, 2.5f, 12f, 5f); line(12f, 19f, 12f, 21.5f)
        line(2.5f, 12f, 5f, 12f); line(19f, 12f, 21.5f, 12f)
        line(5.5f, 5.5f, 7.3f, 7.3f); line(16.7f, 16.7f, 18.5f, 18.5f)
        line(18.5f, 5.5f, 16.7f, 7.3f); line(7.3f, 16.7f, 5.5f, 18.5f)
    }
    val Bookmark = icon("q_bookmark") { poly(6.5f, 3.5f, 17.5f, 3.5f, 17.5f, 20.5f, 12f, 16.5f, 6.5f, 20.5f); close() }
    val SelectAll = icon("q_select_all") {
        box(3.5f, 3.5f, 17f, 17f, 3f)
        box(8f, 8f, 8f, 8f, 2f)
    }
    val Deselect = icon("q_deselect") {
        box(3.5f, 3.5f, 17f, 17f, 3f)
        line(8f, 8f, 16f, 16f)
    }
    /** Quado's own mark in icon form: the four cells, two of them lit. */
    val Quado = icon("q_quado") {
        box(3.5f, 3.5f, 7.5f, 7.5f, 2.2f)
        box(13f, 13f, 7.5f, 7.5f, 2.2f)
        dot(16.75f, 7.25f, 1.6f)
        dot(7.25f, 16.75f, 1.6f)
    }
    val Mic = icon("q_mic") {
        box(9f, 3f, 6f, 11f, 3f)
        moveTo(5.5f, 11.5f); arcTo(6.5f, 6.5f, 0f, false, false, 18.5f, 11.5f)
        line(12f, 18f, 12f, 21f); line(8.5f, 21f, 15.5f, 21f)
    }
    /** A flame, for habits and their streaks. */
    val Flame = icon("q_flame") {
        moveTo(12f, 3.5f)
        curveTo(13.5f, 7f, 18.5f, 9.5f, 18.5f, 14.5f)
        curveTo(18.5f, 18.2f, 15.6f, 20.5f, 12f, 20.5f)
        curveTo(8.4f, 20.5f, 5.5f, 18.2f, 5.5f, 14.5f)
        curveTo(5.5f, 11.5f, 7.5f, 9.8f, 8.5f, 8.5f)
        curveTo(8.8f, 10.5f, 9.8f, 11.5f, 11f, 12f)
        curveTo(10.5f, 9f, 11f, 6f, 12f, 3.5f)
        close()
    }
    val Lock = icon("q_lock") { box(5f, 10.5f, 14f, 10f, 2.6f); moveTo(8f, 10.5f); lineTo(8f, 7.5f); arcTo(4f, 4f, 0f, false, true, 16f, 7.5f); lineTo(16f, 10.5f); dot(12f, 15.5f, 0.8f) }
    /** Sound waves, for listening mode. */
    val Wave = icon("q_wave") { line(4f, 10f, 4f, 14f); line(8f, 7f, 8f, 17f); line(12f, 4f, 12f, 20f); line(16f, 7f, 16f, 17f); line(20f, 10f, 20f, 14f) }
    val Template = icon("q_template") { box(4f, 3.5f, 16f, 17f, 2.6f); line(8f, 8f, 16f, 8f); box(8f, 11.5f, 8f, 5f, 1.4f) }
    val Review = icon("q_review") { ring(12f, 12f, 8f); poly(12f, 7f, 12f, 12f, 16f, 14f); poly(3.5f, 5f, 4f, 9f, 8f, 8.5f) }
    val Steps = icon("q_steps") { box(3.5f, 4.5f, 4f, 4f, 1.2f); line(10f, 6.5f, 20f, 6.5f); box(3.5f, 10f, 4f, 4f, 1.2f); line(10f, 12f, 20f, 12f); box(3.5f, 15.5f, 4f, 4f, 1.2f); line(10f, 17.5f, 17f, 17.5f) }
    val Signature = icon("q_signature") { moveTo(3.5f, 16f); curveTo(6f, 8f, 9f, 6f, 9f, 10f); curveTo(9f, 14f, 6f, 18f, 8f, 18f); curveTo(10f, 18f, 12f, 12f, 14f, 13f); curveTo(15.5f, 13.7f, 15f, 16f, 17f, 16f); lineTo(20.5f, 16f); line(3.5f, 20f, 20.5f, 20f) }
    val Merge = icon("q_merge") { box(3.5f, 3.5f, 7f, 9f, 1.6f); box(13.5f, 3.5f, 7f, 9f, 1.6f); poly(7f, 12.5f, 12f, 16.5f, 17f, 12.5f); line(12f, 16.5f, 12f, 20.5f) }
    val Split = icon("q_split") { box(8.5f, 3.5f, 7f, 8f, 1.6f); line(12f, 11.5f, 12f, 14f); poly(12f, 14f, 6f, 17f); poly(12f, 14f, 18f, 17f); box(3f, 17f, 6f, 4f, 1.2f); box(15f, 17f, 6f, 4f, 1.2f) }
    val Form = icon("q_form") { box(4f, 3.5f, 16f, 17f, 2.6f); line(7.5f, 8f, 16.5f, 8f); box(7.5f, 11f, 9f, 3f, 1f); poly(7.5f, 17f, 9f, 18.5f, 11.5f, 15.5f) }


    // ---- PDF tools ----
    /** A page with a curved arrow around it. */
    val Rotate = icon("q_rotate") { box(7f, 8f, 10f, 12.5f, 1.8f); moveTo(5f, 9f); arcTo(8f, 8f, 0f, false, true, 18f, 4.5f); poly(17.5f, 1.8f, 18f, 4.6f, 15.2f, 5.2f) }
    /** Two arrows squeezing a page. */
    val Compress = icon("q_compress") { box(6f, 6.5f, 12f, 11f, 1.8f); poly(12f, 1.5f, 12f, 4.5f); poly(10f, 3f, 12f, 4.8f, 14f, 3f); poly(12f, 22.5f, 12f, 19.5f); poly(10f, 21f, 12f, 19.2f, 14f, 21f) }
    val Crop = icon("q_crop") { poly(6f, 2.5f, 6f, 18f, 21.5f, 18f); poly(2.5f, 6f, 18f, 6f, 18f, 21.5f) }
    /** A page with a number at its foot. */
    val PageNumber = icon("q_page_number") { box(4.5f, 2.5f, 15f, 19f, 2.4f); line(8f, 7f, 16f, 7f); line(8f, 10.5f, 16f, 10.5f); poly(11f, 15.5f, 12.5f, 14.5f, 12.5f, 18.5f) }
    /** A stamp. */
    val Stamp = icon("q_stamp") { moveTo(9.5f, 11f); lineTo(9f, 6.5f); arcTo(3f, 3f, 0f, false, true, 15f, 6.5f); lineTo(14.5f, 11f); box(4f, 11f, 16f, 5f, 1.6f); line(5f, 20f, 19f, 20f) }
    /** A capital T in a box. */
    val TextAdd = icon("q_text_add") { box(3.5f, 3.5f, 17f, 17f, 3f); line(8f, 8f, 16f, 8f); line(12f, 8f, 12f, 17f) }
    val Unlock = icon("q_unlock") { box(5f, 10.5f, 14f, 10f, 2.6f); moveTo(8f, 10.5f); lineTo(8f, 7.5f); arcTo(4f, 4f, 0f, false, true, 15.8f, 6.3f); dot(12f, 15.5f, 0.8f) }
    /** A page with a solid bar across it. */
    val Redact = icon("q_redact") { box(4.5f, 2.5f, 15f, 19f, 2.4f); line(8f, 7f, 16f, 7f); box(7.5f, 10f, 9f, 3.5f, 0.8f); line(8f, 17f, 13f, 17f) }
    /** Four small pages, for organising. */
    val Pages = icon("q_pages") { box(3.5f, 3.5f, 7.5f, 7.5f, 1.6f); box(13f, 3.5f, 7.5f, 7.5f, 1.6f); box(3.5f, 13f, 7.5f, 7.5f, 1.6f); box(13f, 13f, 7.5f, 7.5f, 1.6f) }
    /** A page with a minus. */
    val PageRemove = icon("q_page_remove") { box(4.5f, 2.5f, 15f, 19f, 2.4f); line(8.5f, 12f, 15.5f, 12f) }
    /** A page lifted out of another. */
    val Extract = icon("q_extract") { box(3.5f, 6f, 11f, 14.5f, 2f); box(9.5f, 3.5f, 11f, 14.5f, 2f); poly(13f, 10.5f, 17f, 10.5f); poly(15f, 8.5f, 17f, 10.5f, 15f, 12.5f) }
    /** A spanner. */
    val Repair = icon("q_repair") { moveTo(14.5f, 3.5f); arcTo(5f, 5f, 0f, false, false, 9.8f, 10.2f); lineTo(3.8f, 16.2f); arcTo(2.1f, 2.1f, 0f, false, false, 6.8f, 19.2f); lineTo(12.8f, 13.2f); arcTo(5f, 5f, 0f, false, false, 19.5f, 8.5f); lineTo(16.5f, 11.5f); lineTo(13.5f, 10.5f); lineTo(12.5f, 7.5f); close() }
    /** A page with a magnifier. */
    val FindText = icon("q_find_text") { poly(13f, 21.5f, 6.5f, 21.5f); moveTo(6.5f, 21.5f); arcTo(2f, 2f, 0f, false, true, 4.5f, 19.5f); lineTo(4.5f, 4.5f); arcTo(2f, 2f, 0f, false, true, 6.5f, 2.5f); lineTo(17.5f, 2.5f); arcTo(2f, 2f, 0f, false, true, 19.5f, 4.5f); lineTo(19.5f, 10f); line(8f, 7f, 16f, 7f); line(8f, 10.5f, 12f, 10.5f); ring(16f, 16f, 3f); line(18.2f, 18.2f, 21f, 21f) }
    /** Pictures stacked, for PDF to pictures. */
    val Pictures = icon("q_pictures") { box(6.5f, 3.5f, 14f, 12f, 2f); poly(3.5f, 8f, 3.5f, 18.5f, 15f, 18.5f); poly(8.5f, 13f, 12f, 9.5f, 14.5f, 12f, 16f, 10.5f, 18.5f, 13f) }

    // ---- the workspace (7.7.7) ----
    /** A house. */
    val Home = icon("q_home") { poly(3.5f, 11f, 12f, 4f, 20.5f, 11f); moveTo(6f, 9.5f); lineTo(6f, 18.5f); quadTo(6f, 20f, 7.5f, 20f); lineTo(16.5f, 20f); quadTo(18f, 20f, 18f, 18.5f); lineTo(18f, 9.5f); line(10f, 20f, 10f, 15f); line(14f, 20f, 14f, 15f); line(10f, 15f, 14f, 15f) }
    /** A tray. */
    val Inbox = icon("q_inbox") { box(3.5f, 4f, 17f, 16f, 3f); poly(3.5f, 13f, 8f, 13f, 9.5f, 15.5f, 14.5f, 15.5f, 16f, 13f, 20.5f, 13f) }
    /** Dots joined by lines. */
    val Graph = icon("q_graph") { ring(6f, 7f, 2.3f); ring(17.5f, 5.5f, 2.3f); ring(12f, 17.5f, 2.6f); ring(19f, 16f, 1.8f); line(8f, 8.2f, 10.8f, 15.2f); line(8.2f, 6.6f, 15.3f, 5.8f); line(16.6f, 7.6f, 13.3f, 15.2f); line(14.5f, 17f, 17.3f, 16.3f) }
    /** Two links of a chain. */
    val Link = icon("q_link") { moveTo(10f, 14f); lineTo(14f, 10f); moveTo(9f, 11f); lineTo(6.5f, 13.5f); arcTo(3.2f, 3.2f, 0f, false, false, 11f, 18f); lineTo(13f, 16f); moveTo(11f, 8f); lineTo(13.5f, 5.5f); arcTo(3.2f, 3.2f, 0f, false, true, 18f, 10f); lineTo(15.5f, 12.5f) }
    /** A window with its side panel. */
    val Sidebar = icon("q_sidebar") { box(3.5f, 4.5f, 17f, 15f, 3f); line(9.5f, 4.5f, 9.5f, 19.5f) }
    /** Three columns of cards. */
    val Board = icon("q_board") { box(3.5f, 4f, 4.8f, 12f, 1.4f); box(9.6f, 4f, 4.8f, 16f, 1.4f); box(15.7f, 4f, 4.8f, 8f, 1.4f) }
    /** A puzzle piece. */
    val Puzzle = icon("q_puzzle") { moveTo(5f, 8f); lineTo(9f, 8f); arcTo(2.2f, 2.2f, 0f, true, true, 13.4f, 8f); lineTo(17f, 8f); lineTo(17f, 11.5f); arcTo(2.2f, 2.2f, 0f, true, true, 17f, 15.9f); lineTo(17f, 19.5f); lineTo(5f, 19.5f); close() }
    /** Two cards, one over the other. */
    val Cards = icon("q_cards") { box(3.5f, 7f, 13f, 13f, 2.4f); poly(7.5f, 4f, 18f, 4f); moveTo(18f, 4f); quadTo(20.5f, 4f, 20.5f, 6.5f); lineTo(20.5f, 16f); line(7f, 12f, 13f, 12f); line(7f, 15.5f, 11f, 15.5f) }
    /** A board with cards joined up. */
    val Canvas = icon("q_canvas") { box(3f, 4f, 7f, 5f, 1.5f); box(14f, 4f, 7f, 5f, 1.5f); box(8.5f, 15f, 7f, 5f, 1.5f); poly(6.5f, 9f, 6.5f, 12f, 12f, 12f, 12f, 15f); poly(17.5f, 9f, 17.5f, 12f, 12f, 12f) }
    /** A pen nib. */
    val Pen = icon("q_pen") { poly(4f, 20f, 5.5f, 15f, 15.5f, 5f, 19f, 8.5f, 9f, 18.5f, 4f, 20f); line(13.5f, 7f, 17f, 10.5f) }
    /** A marker with a broad tip. */
    val Highlighter = icon("q_highlighter") { poly(9f, 17f, 6f, 14f, 14.5f, 5.5f, 18.5f, 9.5f, 10f, 18f); poly(6f, 14f, 3.5f, 20f, 9f, 17f); line(3.5f, 21f, 20.5f, 21f) }
    /** An eraser. */
    val Eraser = icon("q_eraser") { poly(8f, 20f, 3.8f, 15.8f, 14f, 5.6f, 19.8f, 11.4f, 11.2f, 20f, 8f, 20f); line(8.5f, 11f, 14.5f, 17f); line(11.2f, 20f, 20.5f, 20f) }
    /** A loop of rope. */
    val Lasso = icon("q_lasso") { moveTo(6f, 15f); arcTo(8f, 5.5f, 0f, true, true, 12f, 15.8f); moveTo(6f, 15f); quadTo(4f, 18f, 7f, 19f); quadTo(9.5f, 19.5f, 8.5f, 21.5f) }
    /** A plug. */
    val Plug = icon("q_plug") { line(9f, 3f, 9f, 7f); line(15f, 3f, 15f, 7f); moveTo(6f, 7f); lineTo(18f, 7f); lineTo(18f, 10f); arcTo(6f, 6f, 0f, false, true, 6f, 10f); close(); line(12f, 16f, 12f, 21f) }
    /** The browser (Connections, 2026-11-23): a globe, the outline, one meridian and the equator. */
    val Globe = icon("q_globe") { moveTo(12f, 3f); arcTo(9f, 9f, 0f, true, true, 11.99f, 3f); close(); moveTo(12f, 3f); arcTo(4f, 9f, 0f, true, true, 11.99f, 3f); close(); line(3f, 12f, 21f, 12f) }
    /** A key cap with the command loops. */
    val Command = icon("q_command") { box(3.5f, 3.5f, 17f, 17f, 4f); line(8.5f, 12f, 15.5f, 12f); poly(13f, 9f, 16f, 12f, 13f, 15f) }
    /** An arrow pointing right. */
    val ArrowForward = icon("q_arrow_forward") { poly(13.5f, 5.5f, 20f, 12f, 13.5f, 18.5f); line(20f, 12f, 4f, 12f) }
    /** Books on a shelf. */
    val Library = icon("q_library") { box(4f, 4f, 4f, 16f, 1.2f); box(9.5f, 4f, 4f, 16f, 1.2f); poly(15.3f, 5f, 19.2f, 4f, 21.5f, 19.2f, 17.6f, 20.2f, 15.3f, 5f) }
    /** A page with lines and a hand-drawn squiggle. */
    val Ink = icon("q_ink") { box(4.5f, 2.5f, 15f, 19f, 2.4f); moveTo(7.5f, 15f); quadTo(9.5f, 10f, 11f, 14f); quadTo(12.5f, 18f, 14.5f, 12f); quadTo(15.5f, 9.5f, 16.5f, 11f) }
    /** Move the page (2026-11-28, the endless ink page): four arrows out from the middle. */
    val Move = icon("q_move") { line(12f, 3f, 12f, 21f); line(3f, 12f, 21f, 12f); poly(9.5f, 5.5f, 12f, 3f, 14.5f, 5.5f); poly(9.5f, 18.5f, 12f, 21f, 14.5f, 18.5f); poly(5.5f, 9.5f, 3f, 12f, 5.5f, 14.5f); poly(18.5f, 9.5f, 21f, 12f, 18.5f, 14.5f) }
    /** An outline: lines indented under each other. */
    val Outline = icon("q_outline") { line(4f, 6f, 15f, 6f); line(8f, 10.5f, 19f, 10.5f); line(8f, 15f, 17f, 15f); line(4f, 19.5f, 13f, 19.5f) }
    /** A star. */
    val Star = icon("q_star") { poly(12f, 3.5f, 14.6f, 9f, 20.5f, 9.6f, 16f, 13.6f, 17.3f, 19.6f, 12f, 16.5f, 6.7f, 19.6f, 8f, 13.6f, 3.5f, 9.6f, 9.4f, 9f, 12f, 3.5f) }
}
