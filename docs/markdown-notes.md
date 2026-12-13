# Notes as Markdown files (design)

Written 2026-11-15 for the Quado Promises Playbook ("Notes saved as Markdown files, open an Obsidian
vault as is"). Built on Nov 21, after Phase B. This is the plan to build against; change it here first.

## Goal

A person can point Quado at a folder (a new one, or an Obsidian vault they already have). Every note
then lives as a plain `.md` file in that folder. Obsidian, a text editor or a sync app can open and
edit the files, and Quado picks up those edits. Nobody has to export anything, and leaving Quado
loses nothing.

## What stays the same

- **The store stays the source of truth inside the app.** `Store.NOTES` (JSON) is still what every
  screen, widget, Quado and sync reads. The folder is a mirror, kept in step both ways. That way none
  of the existing code paths change (the `NoteLock.guard`, trash, sync merge, undo, quota).
- **Off by default.** Settings → Notes → "Keep notes as files". Nothing is written until a folder is chosen.

## The file

```
<folder>/<note folder>/<title>.md
```

- **File name:** the title (or the first line, as in lists), with `/ \ : * ? " < > |` removed, cut
  at 100 characters. A second note with the same name gets " 2", " 3".
- **Folder:** Quado's `Note.folder` becomes a real subfolder. Notes without one sit at the top.
- **Frontmatter**, written only when a value differs from the default, so plain notes stay plain:

```yaml
---
quado: 1f0c…        # Note.id, so a rename in Obsidian keeps it the same note
pinned: true
color: blue
archived: true
---
```

- **Body:** the note's words. Two translations, both ways:
  - Checklists: Quado stores `[ ] ` / `[x] `; Markdown and Obsidian use `- [ ] ` / `- [x] `.
  - Attachments: written as Obsidian embeds at the end, `![[attachments/<id>/<name>]]`, and the
    files are copied to `<folder>/attachments/<note id>/`. When a file is read back, those lines are
    taken off the words and matched to the note's attachments.
- `[[links]]` and `#tags` are already in Quado's own syntax (`NoteLinks`, 7.7.7), and Obsidian
  links by file name, which is the title. Renaming a note in Quado rewrites `[[Old]]` to `[[New]]`
  in the files that link to it, as Obsidian does.

## What never becomes a file

- **Locked notes.** Their words are sealed (`NoteLock`). A file would put them on disk in the clear,
  so they are left out completely. Turning a lock on removes the file; taking it off writes it.
- **Vault items.**
- **The trash** goes to `<folder>/.trash/`, the folder Obsidian itself uses. Emptying the trash deletes those files.

## Keeping the two in step

Quado keeps an index in the store (`Store.VAULT_INDEX`): note id → relative path, file size,
modified time, and a hash of what was last written.

- **Quado to files:** after each notes write (debounced 1 s), write every note whose JSON changed.
  Each file is written beside the target (`.part`) and then moved over it. No file is touched
  unless its content actually differs.
- **Files to Quado:** on start, when the app comes back to the front, and (desktop) from a folder
  watcher. A file whose size, time or hash differs from the index is read back:
  - a file with no `quado:` id is a new note (an existing vault being opened). Its id lives in the
    index. **Quado never writes into a file it hasn't changed**, so opening a vault leaves it untouched.
  - a missing file means a delete in Obsidian, so the note goes to Quado's trash (it can be restored).
  - a moved file keeps its note: matched by `quado:` id, or by hash when there is none.
- **Both changed since the last step** (the note's `updatedAt` and the file's time are both newer
  than the index): keep Quado's version and write the file's as "<title> (from files).md", then
  tell the person. Nothing is ever lost silently.
- The free allowance (`Quota`) does not count notes that arrive from the folder. Opening a vault of
  2,000 notes must not lock the person out.

## The file layer (common code)

The Markdown logic is common code (`core.vault`, written once). It talks to the disk only through:

```kotlin
interface VaultFiles {
    suspend fun list(): List<Entry>                      // every .md and attachment, recursively
    suspend fun read(path: String): ByteArray?
    suspend fun write(path: String, bytes: ByteArray)    // atomic: .part then move
    suspend fun move(from: String, to: String)
    suspend fun delete(path: String)
    data class Entry(val path: String, val size: Long, val modified: Long)
}
```

| Platform | How the folder is reached |
|---|---|
| Desktop | `java.nio.file` in jvmMain, plus `WatchService` for live changes |
| Android | the Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`, persisted permission, `DocumentFile`). The app has no broad storage permission and won't ask for one |
| iPhone | `NSFileManager` in iosMain. By default it uses Quado's own Documents folder, which shows in the Files app under "On My iPhone". Another folder (iCloud Drive, an Obsidian vault) goes through a document picker and a security scoped bookmark |

The same interface also serves Quado chats and locked note files on the iPhone in Phase C
(`QuadoChatStore` and `NoteLockFiles` are JVM only today).

## Tests to write with it

- Round trip: every note in a sample world → files → read back → identical (checklists,
  attachments, frontmatter defaults).
- Opening a copy of a real Obsidian vault: every file becomes a note, and no file's bytes change.
- An edit, rename, move and delete made in the folder each arrive correctly. An edit on both
  sides makes the "(from files)" copy.
- A locked note never appears in the folder, before or after locking.
