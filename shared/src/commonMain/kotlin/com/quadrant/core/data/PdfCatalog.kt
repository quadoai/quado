package com.quadrant.core.data

import com.quadrant.core.time.fixed

/**
 * Every PDF tool, in the order both apps show them, with the words each one is shown with.
 * The phone and the desktop draw this list; neither keeps its own.
 */
enum class PdfGroup(val title: String) {
    MAKE("Make a PDF"),
    ORGANISE("Organise"),
    OPTIMISE("Shrink and fix"),
    CONVERT("Convert"),
    EDIT("Edit"),
    SECURE("Security"),
}

enum class PdfTool(val title: String, val blurb: String, val group: PdfGroup, val desktopBlurb: String? = null) {
    SCAN("Scan", "Photograph pages, straightened and cleaned", PdfGroup.MAKE, "Straighten and clean photos of pages"),
    FROM_PICTURES("Pictures to PDF", "Photos or screenshots, one per page", PdfGroup.MAKE),

    MERGE("Merge", "Join several PDFs into one", PdfGroup.ORGANISE),
    SPLIT("Split", "Every page on its own, or a run of pages", PdfGroup.ORGANISE),
    ORGANISE("Organise pages", "Reorder, turn and remove pages", PdfGroup.ORGANISE),
    REMOVE("Remove pages", "Take out the pages you pick", PdfGroup.ORGANISE),
    EXTRACT("Extract pages", "Keep only the pages you pick", PdfGroup.ORGANISE),
    ROTATE("Rotate", "Turn pages the right way up", PdfGroup.ORGANISE),

    COMPRESS("Compress", "Make it smaller to send", PdfGroup.OPTIMISE),
    OCR("Make searchable", "Scanned pages become words you can find and copy", PdfGroup.OPTIMISE),
    REPAIR("Repair", "Rescue a PDF that won't open properly", PdfGroup.OPTIMISE),

    TO_PICTURES("PDF to pictures", "Every page as a JPG", PdfGroup.CONVERT),
    TO_NOTE("PDF to note", "Its words become a note you can edit", PdfGroup.CONVERT),

    SIGN("Sign", "Draw your signature and place it", PdfGroup.EDIT),
    FILL("Fill in a form", "Type into a form's fields", PdfGroup.EDIT),
    ADD_TEXT("Add text", "Type anywhere on a page", PdfGroup.EDIT),
    PAGE_NUMBERS("Page numbers", "Number every page", PdfGroup.EDIT),
    WATERMARK("Watermark", "Stamp words across every page", PdfGroup.EDIT),
    CROP("Crop", "Trim the margins", PdfGroup.EDIT),

    PROTECT("Protect", "Lock it with a password", PdfGroup.SECURE),
    UNLOCK("Unlock", "Remove a password you know", PdfGroup.SECURE),
    REDACT("Black out", "Hide words and pictures for good", PdfGroup.SECURE),
    ;

    /**
     * What a tool needs beyond Free (7.0.0): the scanner is [Feature.SCAN], the editing,
     * securing and optimising tools are [Feature.PDF_PRO]. Making, organising, converting,
     * repairing and unlocking stay free, so a PDF can always be opened and put in order.
     */
    val feature: Feature? get() = when (this) {
        SCAN -> Feature.SCAN
        COMPRESS, OCR, SIGN, FILL, ADD_TEXT, PAGE_NUMBERS, WATERMARK, CROP, PROTECT, REDACT -> Feature.PDF_PRO
        else -> null
    }

    /** True when the tool starts from a PDF the person picks (the rest start from pictures). */
    val takesPdf: Boolean get() = this != SCAN && this != FROM_PICTURES

    companion object {
        fun inGroup(group: PdfGroup) = entries.filter { it.group == group }
    }
}

/** Where page numbers go, read as the page is seen. */
enum class NumberSpot(val label: String, val fx: Float, val fy: Float) {
    BOTTOM_CENTRE("Bottom middle", 0.5f, 0.955f),
    BOTTOM_RIGHT("Bottom right", 0.92f, 0.955f),
    BOTTOM_LEFT("Bottom left", 0.08f, 0.955f),
    TOP_RIGHT("Top right", 0.92f, 0.045f),
}

/** How hard to squeeze: the longest side pictures are cut to, and the JPEG quality. */
enum class Squeeze(val label: String, val blurb: String, val maxEdge: Int, val quality: Float) {
    LIGHT("Light", "Barely changes how it looks", 2400, 0.85f),
    RECOMMENDED("Recommended", "Smaller, still sharp", 1600, 0.72f),
    STRONG("Strong", "Smallest, pictures get softer", 1100, 0.55f),
}

/** The words for a size in bytes: "840 KB", "2.4 MB". */
fun sizeWords(bytes: Long): String = when {
    bytes >= 1_000_000 -> "${(bytes / 1_000_000.0).fixed(1)} MB"
    bytes >= 1_000 -> "${bytes / 1_000} KB"
    else -> "$bytes bytes"
}
