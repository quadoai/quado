const api = globalThis.browser ?? globalThis.chrome;
const $ = (id) => document.getElementById(id);
// Firefox's browser.* answers with a promise and refuses a callback; Chrome's chrome.* takes the callback.
const ask = (msg) => new Promise((res) => {
  if (globalThis.browser) api.runtime.sendMessage(msg).then(res, () => res({ ok: false }));
  else api.runtime.sendMessage(msg, res);
});
// Local days, not UTC: an evening in the Americas is already tomorrow in UTC.
const iso = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
const dayName = (s) => { const d = new Date(s + "T12:00:00"); return d.toLocaleDateString(undefined, { weekday: "short", month: "short", day: "numeric" }); };

/** Quado's list_tasks lines ("[ ] Title (do_first, due 2026-11-27, id …)") as {title, due}. */
function titles(text) {
  return String(text || "").split("\n").map((l) => l.trim().replace(/^[-•*]\s+/, ""))
    .filter((l) => /^\[[ x]\]/.test(l))
    .map((l) => {
      const m = l.match(/^\[[ x]\]\s*(.*?)\s*\(([^()]*)\)\s*$/);
      const title = (m ? m[1] : l.replace(/^\[[ x]\]\s*/, "")).trim();
      const due = m && (m[2].match(/due (\d{4}-\d\d-\d\d)/) || [])[1];
      const id = m && (m[2].match(/\bid (\S+)/) || [])[1];
      return { title, due, id };
    });
}

/** The agenda's light markup ("## Day", "- line") as headings and lines. */
function agendaNodes(text) {
  const frag = document.createDocumentFragment();
  for (const raw of String(text || "").split("\n")) {
    const l = raw.trim(); if (!l) continue;
    const el = document.createElement("div");
    if (l.startsWith("## ")) { el.textContent = l.slice(3); el.style.fontWeight = "600"; el.style.marginTop = "6px"; }
    else { el.textContent = l.replace(/^-\s*/, ""); el.style.color = "var(--ink-soft)"; }
    frag.append(el);
  }
  return frag;
}

async function load() {
  const today = new Date(); const week = new Date(Date.now() + 6 * 864e5);
  const [first, agenda] = await Promise.all([
    ask({ op: "call", tool: "list_tasks", args: { box: "do_first" } }),
    ask({ op: "call", tool: "get_agenda", args: { from: iso(today), to: iso(week) } }),
  ]);
  const on = first.ok || agenda.ok;
  $("dot").classList.toggle("on", on);
  $("state").textContent = on ? "Connected to Quado on this computer, privately" : (first.text || "Quado isn't reachable");
  const ul = $("first"); ul.textContent = "";
  const items = first.ok ? titles(first.text) : [];
  if (!items.length) { const li = document.createElement("li"); li.className = "empty"; li.textContent = first.ok ? "Nothing urgent and important. Nice." : first.text; ul.append(li); }
  for (const { title: t, due, id } of items.slice(0, 12)) {
    const li = document.createElement("li");
    const b = document.createElement("button"); b.className = "tick"; b.title = "Mark done"; b.setAttribute("aria-label", "Mark " + t + " done");
    b.addEventListener("click", async () => {
      const r = await ask({ op: "call", tool: "complete_task", args: { task: id || t } }); // by id: two tasks with one title tick the one tapped (2026-12-06 audit)
      if (r.ok) li.classList.add("done");
    });
    const s = document.createElement("span"); s.textContent = t;
    li.append(b, s);
    if (due) { const d = document.createElement("span"); d.className = "hint"; d.style.marginLeft = "auto"; d.textContent = dayName(due); li.append(d); }
    ul.append(li);
  }
  $("agenda").textContent = ""; $("agenda").append(agendaNodes(agenda.text || ""));
}

$("refresh").addEventListener("click", load);
$("line").addEventListener("keydown", async (e) => {
  if (e.key !== "Enter" || e.shiftKey) return;
  e.preventDefault();
  const text = $("line").value; if (!text.trim()) return;
  const r = await ask({ op: "add", text });
  $("said").textContent = r.text; $("said").classList.remove("hidden"); $("said").classList.toggle("warn", !r.ok);
  if (r.ok) { $("line").value = ""; load(); }
});
load();
