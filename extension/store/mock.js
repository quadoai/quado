// Store screenshots only: stands in for background.js and the Quado app, so the real popup.html and
// panel.html can be drawn with believable answers. Never shipped (build.py packs src/ only).
(() => {
  const iso = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
  const day = (n) => { const d = new Date(); d.setDate(d.getDate() + n); return d; };
  const name = (n) => day(n).toLocaleDateString("en-US", { weekday: "long" });
  const short = (n) => day(n).toLocaleDateString("en-US", { weekday: "short", month: "short", day: "numeric" });
  const replies = JSON.parse(new URLSearchParams(location.search).get("r") || "{}");
  const answer = (msg) => {
    if (msg.op === "ping") return { ok: true };
    if (msg.op === "undo") return { ok: true, text: "Undone." };
    if (msg.op === "add") return { ok: true, undo: "u1", text: replies.add || `Added “${msg.text}”.` };
    if (msg.op === "call" && msg.tool === "list_tasks") return { ok: true, text: [
      `[ ] Submit the lab report (do_first, due ${iso(day(0))}, id a)`,
      `[ ] Pay the electric bill (do_first, due ${iso(day(1))}, id b)`,
      `[ ] Email Professor Lee about the extension (do_first, id c)`,
      `[ ] Book the dentist (do_first, due ${iso(day(3))}, id d)`,
    ].join("\n") };
    if (msg.op === "call" && msg.tool === "get_agenda") return { ok: true, text: [
      `## Today`, `- 9:00 AM Organic chemistry lecture`, `- 1:00 PM Lunch with Sam`, `- 4:30 PM Study group, library room 3`,
      `## ${short(1)}`, `- 10:00 AM Team standup`, `- 6:00 PM Gym`,
      `## ${short(3)}`, `- 3:00 PM Dentist`,
    ].join("\n") };
    if (msg.op === "call" && msg.tool === "add_note") return { ok: true, text: replies.note || "Made a reading list." };
    if (msg.op === "call" && msg.tool === "complete_task") return { ok: true, text: "Done." };
    return { ok: true, text: "" };
  };
  const api = {
    runtime: { sendMessage: (msg, cb) => setTimeout(() => cb && cb(answer(msg)), 60), lastError: null },
    tabs: { query: (_q, cb) => cb && cb(Array.from({ length: 7 }, (_, i) => ({ id: i, title: `Tab ${i + 1}`, url: `https://example.com/${i}` }))), remove: () => {} },
    permissions: { request: (_p, cb) => cb && cb(true), contains: (_p, cb) => cb && cb(true) },
    sidePanel: { open: () => Promise.resolve() },
    windows: { getCurrent: (cb) => cb && cb({ id: 1 }) },
    storage: { local: { get: (_k, cb) => cb && cb({}), set: () => {} } },
  };
  globalThis.chrome = api;
  globalThis.__quadoNames = { name, short };
})();
