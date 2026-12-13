package com.quadrant.core.data

/**
 * Folders inside folders (7.4.0, the user: drag folders onto each other, and notes and files into
 * folders). A folder is still a name on a note or file, now a path: "Work/Projects" is Projects
 * inside Work. Moving a folder renames it and everything under it in one go; deleting one moves
 * what was in it up a level, never into the trash.
 */
object Folders {
    const val SEP = "/"

    /** The folder's own name, its last part. */
    fun name(path: String): String = path.substringAfterLast(SEP)

    /** The folder it sits in, or "" at the top. */
    fun parent(path: String): String = if (SEP in path) path.substringBeforeLast(SEP) else ""

    /** True for [path] itself and anything inside it. */
    fun isUnder(path: String, folder: String): Boolean = folder.isNotEmpty() && (path == folder || path.startsWith(folder + SEP))

    /** Every folder in [paths], with the folders they're inside counted too. */
    fun expand(paths: Collection<String>): Set<String> = buildSet {
        paths.map { it.trim() }.filter { it.isNotEmpty() }.forEach { p ->
            var at = p
            while (at.isNotEmpty()) { add(at); at = parent(at) }
        }
    }

    /** The folders directly inside [parent] ("" for the top), by name. */
    fun children(all: Collection<String>, parent: String): List<String> =
        expand(all).filter { parent(it) == parent }.sortedBy { name(it).lowercase() }

    /** Where [folder] goes when dropped into [into] ("" for the top), or null when it can't go there. */
    fun moveInto(folder: String, into: String): String? {
        if (into == folder || isUnder(into, folder)) return null
        val to = if (into.isEmpty()) name(folder) else into + SEP + name(folder)
        return to.takeIf { it != folder }
    }

    /** [path] after the folder [from] became [to]: the folder itself and everything under it. */
    fun renamed(path: String, from: String, to: String): String = when {
        path == from -> to
        path.startsWith(from + SEP) -> {
            val rest = path.removePrefix(from + SEP)
            if (to.isEmpty()) rest else to + SEP + rest
        }
        else -> path
    }

    /** A name safe to be one folder: no separator, no blanks at the ends. */
    fun clean(name: String): String = name.replace(SEP, " ").trim()
}
