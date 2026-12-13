# Quado on the desktop: what note apps offer, and what Quado has

Written 2026-11-01 for 7.7.7. The aim, in the user's words: a desktop Quado "tailored to business
people, college students, avid note takers, journalists", with everything Obsidian and apps like it
offer, usable on a touch screen with a stylus, and connected to Claude.

## Who it's for, and what each of them reaches for

| People | What they rely on in their current apps |
| --- | --- |
| Students | Daily notes per lecture, linking ideas across courses, flashcards with spaced repetition (Anki, Obsidian Spaced Repetition), handwriting and PDF annotation (GoodNotes, Notability, OneNote), lecture recording, math, citations (Zotero) |
| Journalists | Sources and interview notes linked to stories, tags, quick capture, transcription, word counts and targets, a distraction free writing view, version history, export to Word or PDF |
| Business people | Meeting notes with action items, task boards (Notion, Trello), calendar beside notes, templates, sharing and export |
| Avid note takers | Markdown files they own, `[[links]]` and backlinks, a graph, tags, properties, a command palette and quick switcher, tabs and split panes, plugins, sync |

## Feature map

Built means it's in 7.7.7 on the desktop. Phone means the phone has it too.

| Feature | Seen in | Quado 7.7.7 |
| --- | --- | --- |
| Sidebar of pages and spaces, tabs, Home page | Notion, Obsidian | Built: Workspace layout |
| A Windows 11 look | Windows apps (Fluent) | Built: Windows layout |
| `[[Links]]`, link suggestions while typing | Obsidian, Logseq, Roam, Notion | Built |
| Backlinks and unlinked mentions | Obsidian, Logseq | Built, with a one click Link |
| Renaming keeps links | Obsidian | Built |
| Graph view | Obsidian, Logseq | Built (tags and unmade notes optional) |
| Tags, outline, word count | Obsidian core plugins | Built |
| Properties (frontmatter) | Obsidian, Notion | Built |
| Daily notes | Obsidian, Logseq, Reflect | Built (Ctrl D, day before and after) |
| Command palette, quick switcher | Obsidian, VS Code | Built (Ctrl P, Ctrl O) |
| Core plugins switched on and off | Obsidian | Built (Settings → Plugins & connections) |
| Templates | Obsidian, Notion | Already in Quado (both apps) |
| Task board (kanban) | Notion, Trello, Obsidian Kanban plugin | Built |
| Matrix, calendar, habits, focus timer | Notion (calendar), Todoist | Already in Quado (both apps) |
| Flashcards with spaced repetition | Anki, Obsidian Spaced Repetition | Built |
| Handwriting pages for pen, finger and mouse | OneNote, GoodNotes, Notability | Built: Ink pages with pen, highlighter, eraser, paper styles, zoom |
| Handwriting to text | OneNote, GoodNotes | Built: through the system's own text reader |
| Lecture and meeting notes from speech | Otter, Notability | Phone has it; the desktop organises pasted transcripts |
| PDF tools and scanning | Adobe, iLovePDF | Already in Quado (both apps) |
| AI assistant inside the app | Notion AI, Obsidian plugins | Quado (both apps) |
| Connection to an outside AI | MCP servers for Obsidian and others | Built: Claude through MCP |
| Touch friendly sizes | OneNote, Windows apps | Built: Touch mode |
| Locked notes, vault | Apple Notes, Standard Notes | Already in Quado |
| Local first, no account | Obsidian | Already in Quado |

## Plugins: why built in switches, not other people's code

Obsidian runs community plugins as JavaScript with full access to the vault and the network. Quado
promises in its Terms that nothing reaches anyone without the person asking, and it is closed source.
Running strangers' code inside it would break that promise and open a door for malware. So 7.7.7 does
what Obsidian calls *core plugins*: parts of the app that switch on and off. Outside programs get in
through the **Connections** door instead (MCP), where the person decides, the app decides what each tool
may touch, and nothing runs inside Quado. If a real plugin system is wanted later, the safe shape is a
sandbox that can only call the same tools Claude gets.

## Stylus and touch on the desktop

A Compose window on Windows receives pen and touch as pointer events, so the ink page draws with a pen,
a finger or a mouse. A plain Java window is not told the pen's pressure, so the line's width follows the
pen's speed instead, as ink does from a nib. True pressure would need a small native bridge to Windows
Ink (`WM_POINTER` messages); a library called compose-stylus claims to do this, but its source could not be
checked, so it was not used. Things to try on the touch laptop: drawing, scrolling with the wheel or
scrollbar, the eraser end of the pen, Touch mode.

## Not built yet, in the order worth building

1. Canvas: an endless board of note cards joined by arrows (Obsidian Canvas, Heptabase).
2. Hover preview of a linked note.
3. Split panes: two notes side by side.
4. Version history for a note (the trash covers deletes today).
5. A folder of Markdown files kept in step with the notes, so they can be opened in other apps.
6. Citations from Zotero or BibTeX for students.
7. Math (LaTeX) in notes.
8. Export a note to Word.
9. Real pen pressure on Windows through a native bridge.
10. Writing targets and a focus writing view for journalists.

## Sources

- Obsidian help, core plugins: https://obsidian.md/help/plugins
- Obsidian Bases and Canvas history: https://obsidian.md/help/Plugins/Core+plugins
- Claude Desktop local MCP servers and MCPB packages: https://support.claude.com/en/articles/10949351-getting-started-with-local-mcp-servers-on-claude-desktop , https://claude.com/docs/connectors/building/mcpb.md
- compose-stylus (unverified): https://klibs.io/project/MohamedRejeb/compose-stylus
- Windows 11 in GNOME Boxes with TPM: https://www.ctrl.blog/entry/how-to-win11-in-gnome-boxes/
- Codemagic free macOS minutes: https://docs.codemagic.io/billing/pricing/
- Azure Pipelines hosted agents pricing: https://devblogs.microsoft.com/devops/github-hosted-agents-with-pay-as-you-go-pricing-are-now-generally-available-in-azure-pipelines/
