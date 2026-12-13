const api = globalThis.browser ?? globalThis.chrome;
const $ = (id) => document.getElementById(id);
// Firefox's browser.* answers with a promise and refuses a callback; Chrome's chrome.* takes the callback.
const ask = (msg) => new Promise((res) => {
  if (globalThis.browser) api.runtime.sendMessage(msg).then(res, () => res({ ok: false }));
  else api.runtime.sendMessage(msg, res);
});
let undoToken = null;

function say(text, warn) {
  $("said").textContent = text;
  $("said").classList.toggle("warn", !!warn);
  $("said").classList.remove("hidden");
}

async function add(text, link, title) {
  if (!text.trim()) { $("line").focus(); return; }
  $("add").disabled = true;
  const r = await ask({ op: "add", text, link, title });
  $("add").disabled = false;
  say(r.text, !r.ok);
  undoToken = r.ok ? r.undo : null;
  $("after").classList.toggle("hidden", !undoToken);
  if (r.ok) { $("line").value = ""; setState(true); }
  else if (r.error === "missing" || r.error === "off") setState(false, r.text);
}

function setState(on, why) {
  $("dot").classList.toggle("on", on);
  $("state").textContent = on ? "Connected to Quado on this computer, privately" : (why || "Quado isn't reachable");
}

$("add").addEventListener("click", () => add($("line").value));
$("line").addEventListener("keydown", (e) => {
  if (e.key === "Enter" && !e.shiftKey) { e.preventDefault(); add($("line").value); }
});
$("page").addEventListener("click", async () => {
  const [tab] = await api.tabs.query({ active: true, currentWindow: true });
  add("Read " + (tab?.title || "this page"), tab?.url || "", tab?.title || "");
});
// Tabs to tasks (7.9.0): every open web page in this window becomes one checklist note in Quado,
// then they can be closed. Tab titles are only read after the person allows it, on this click.
let savedTabs = [];
$("tabs").addEventListener("click", async () => {
  let allowed = true;
  try { allowed = await api.permissions.request({ permissions: ["tabs"] }); } catch (e) { allowed = false; }
  if (!allowed) { say("Quado needs to see your tabs' titles and addresses to list them. Nothing leaves this computer.", true); return; }
  const tabs = (await api.tabs.query({ currentWindow: true })).filter((t) => /^https?:/.test(t.url || "") && !t.pinned);
  if (!tabs.length) { say("There are no open web pages in this window to list."); return; }
  const day = new Date().toLocaleDateString(undefined, { month: "short", day: "numeric" });
  const body = tabs.map((t) => `[ ] [${(t.title || t.url).replace(/[\[\]]/g, "")}](${t.url.replace(/\(/g, "%28").replace(/\)/g, "%29")})`).join("\n");
  const r = await ask({ op: "call", tool: "add_note", args: { title: `Reading list, ${day}`, body, tags: ["reading"] }, wake: true });
  if (!r.ok) { say(r.text, true); return; }
  savedTabs = tabs.map((t) => t.id);
  say(`Saved ${tabs.length} tab${tabs.length === 1 ? "" : "s"} to a note in Quado: Reading list, ${day}. Tick them off as you read.`);
  $("closeRow").classList.remove("hidden");
});
$("closeTabs").addEventListener("click", async () => {
  if (!savedTabs.length) return;
  const n = savedTabs.length;
  // Closing every tab would close the window too: keep one empty tab then.
  const all = await api.tabs.query({ currentWindow: true });
  if (all.every((t) => savedTabs.includes(t.id))) await api.tabs.create({ active: true });
  await api.tabs.remove(savedTabs);
  savedTabs = [];
  $("closeRow").classList.add("hidden");
  say(`Closed ${n} tab${n === 1 ? "" : "s"}. They're all in your reading list.`);
});

$("undo").addEventListener("click", async () => {
  if (!undoToken) return;
  const r = await ask({ op: "undo", token: undoToken });
  say(r.text, !r.ok);
  undoToken = null;
  $("after").classList.add("hidden");
});
$("panel").addEventListener("click", async () => {
  try {
    if (api.sidePanel?.open) {
      const win = await api.windows.getCurrent();
      await api.sidePanel.open({ windowId: win.id });
    } else if (api.sidebarAction?.open) {
      await api.sidebarAction.open();
    }
    window.close();
  } catch (e) { say("Open Quado's side panel from the browser's side panel menu."); }
});

(async () => {
  const r = await ask({ op: "ping" });
  if (r && r.ok) setState(true);
  else {
    const why = await ask({ op: "why", error: r?.error || "closed" });
    setState(false, r?.error === "closed" ? "Quado is closed. It opens when you add something." : why.text);
  }
})();
