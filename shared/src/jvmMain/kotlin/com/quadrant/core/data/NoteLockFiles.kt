package com.quadrant.core.data

import java.io.File

// Locked notes' attachment files on the JVM (Android and the desktop). The sealing itself is
// shared ([NoteLock.sealBytes], [NoteLock.openBytes]); iOS gets its own file side in Phase C.

/** Seals every file in [dir] that isn't sealed yet, each written beside and moved over. */
fun NoteLock.sealDir(key: ByteArray, dir: File) {
    dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") }?.forEach { f ->
        val bytes = f.readBytes()
        if (!isSealed(bytes)) replace(f, sealBytes(key, bytes))
    }
}

/** Opens every file in [dir] back to its plain bytes (taking a lock off). */
fun NoteLock.openDir(key: ByteArray, dir: File) {
    dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") }?.forEach { f ->
        val bytes = f.readBytes()
        if (isSealed(bytes)) replace(f, openBytes(key, bytes))
    }
}

/** The plain files of [sealedDir], written into [openDir] for the time the note is open. */
fun NoteLock.copyOpen(key: ByteArray, sealedDir: File, openDir: File) {
    openDir.mkdirs()
    sealedDir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") }?.forEach { f ->
        runCatching { File(openDir, f.name).writeBytes(openBytes(key, f.readBytes())) }
    }
}

/** Seals what is in [openDir] back into [sealedDir]: anything new or changed while open. */
fun NoteLock.commit(key: ByteArray, openDir: File, sealedDir: File) {
    sealedDir.mkdirs()
    openDir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") }?.forEach { f ->
        val plain = f.readBytes()
        val target = File(sealedDir, f.name)
        val same = target.exists() && runCatching { openBytes(key, target.readBytes()).contentEquals(plain) }.getOrDefault(false)
        if (!same) replace(target, sealBytes(key, plain))
    }
}

private fun replace(target: File, bytes: ByteArray) {
    val part = File(target.parentFile, target.name + ".part")
    part.writeBytes(bytes)
    java.nio.file.Files.move(part.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE)
}
