// Quado for the browser: the background worker. It never talks to a server. Every request goes
// to Quado on this computer through native messaging (the browser starts `Quado --native-host`,
// which hands it to the running app over a private link), so nothing leaves the machine.
// Works as a Chrome service worker and as a Firefox event page (the same file).
const api = globalThis.browser ?? globalThis.chrome;
const HOST = "com.quadoai.quado";

/** One message to Quado. Resolves to {ok, text, undo, error}; error is "missing", "closed" or "off". */
function quado(msg) {
  return new Promise((resolve) => {
    try {
      const done = (reply) => {
        const err = api.runtime.lastError;
        if (err || !reply) {
          const m = String(err?.message || "");
          resolve({ ok: false, error: /not found|No such native application|isn't installed|Access to the specified native messaging host is forbidden/i.test(m) ? "missing" : "closed", detail: m });
        } else resolve(reply);
      };
      // Firefox answers with a promise and refuses a callback; Chrome takes the callback.
      if (globalThis.browser) api.runtime.sendNativeMessage(HOST, msg).then((r) => resolve(r), (e) => resolve({ ok: false, error: /No such native application|not found/i.test(String(e)) ? "missing" : "closed", detail: String(e) }));
      else api.runtime.sendNativeMessage(HOST, msg, done);
    } catch (e) {
      resolve({ ok: false, error: "missing", detail: String(e) });
    }
  });
}

const WHY = {
  missing: "Quado isn't set up in this browser yet. Install Quado on this computer, then turn on Settings, Connections, Your browser.",
  closed: "Quado didn't answer. Open Quado on this computer and try again.",
  off: "Turn on Settings, Connections, Your browser in Quado, then try again.",
};

async function addLine(text, link, title) {
  const r = await quado({ op: "quick", text, link: link || "", wake: true });
  if (!r.ok) return { ok: false, text: WHY[r.error] || WHY.closed, error: r.error };
  await api.storage.local.set({ last: { text: r.text, undo: r.undo || null, at: Date.now() } });
  return { ok: true, text: r.text, undo: r.undo || null };
}

function notify(text) {
  try {
    api.notifications.create({ type: "basic", iconUrl: api.runtime.getURL("icons/icon128.png"), title: "Quado", message: text });
  } catch (e) { /* notifications are a nicety */ }
}

// ---- right click ----
function menus() {
  const make = () => {
    api.contextMenus.create({ id: "quado-selection", title: "Add “%s” to Quado", contexts: ["selection"] });
    api.contextMenus.create({ id: "quado-page", title: "Add this page to Quado", contexts: ["page"] });
    api.contextMenus.create({ id: "quado-link", title: "Save this link to Quado", contexts: ["link"] });
  };
  const p = api.contextMenus.removeAll(globalThis.browser ? undefined : make);
  if (globalThis.browser && p && p.then) p.then(make);
}
api.runtime.onInstalled.addListener(menus);
api.runtime.onStartup?.addListener(menus);

api.contextMenus.onClicked.addListener(async (info, tab) => {
  let r;
  if (info.menuItemId === "quado-selection") r = await addLine(info.selectionText || "", tab?.url, tab?.title);
  else if (info.menuItemId === "quado-page") r = await addLine("Read " + (tab?.title || "this page"), tab?.url, tab?.title);
  else if (info.menuItemId === "quado-link") r = await addLine("note: " + (info.linkText || info.linkUrl || "Link"), info.linkUrl, tab?.title);
  if (r) notify(r.text);
});

// ---- the keyboard shortcut for words selected on the page ----
api.commands?.onCommand.addListener(async (command, tab) => {
  if (command !== "add-selection") return;
  try {
    const [res] = await api.scripting.executeScript({ target: { tabId: tab.id }, func: () => String(getSelection() || "") });
    const words = (res?.result || "").trim();
    if (!words) { notify("Select some words on the page first."); return; }
    const r = await addLine(words, tab.url, tab.title);
    notify(r.text);
  } catch (e) { notify("This page doesn't let extensions read it."); }
});

// ---- messages from the popup and the side panel ----
api.runtime.onMessage.addListener((msg, _sender, reply) => {
  (async () => {
    if (msg.op === "add") return addLine(msg.text, msg.link, msg.title);
    if (msg.op === "undo") {
      const r = await quado({ op: "undo", token: msg.token });
      return r.ok ? { ok: true, text: r.text } : { ok: false, text: WHY[r.error] || WHY.closed };
    }
    if (msg.op === "ping") return quado({ op: "ping" });
    if (msg.op === "call") {
      const r = await quado({ op: "call", tool: msg.tool, args: msg.args || {}, wake: !!msg.wake });
      return r.ok ? { ok: !r.error, text: r.text } : { ok: false, text: WHY[r.error] || WHY.closed, error: r.error };
    }
    if (msg.op === "why") return { text: WHY[msg.error] || WHY.closed };
    return { ok: false };
  })().then(reply);
  return true; // the answer comes later
});

// ---- reminders when Quado is closed (7.9.0) ----
// Every 15 minutes (and at start) the next 24 hours of reminders are copied from Quado into the
// browser's own alarms. When one fires, Quado is asked first: if it's running it shows the reminder
// itself, so the browser only speaks up when the app is closed. Nothing here talks to a server.
async function refreshReminders() {
  const r = await quado({ op: "upcoming" });
  if (!r.ok || !Array.isArray(r.reminders)) return; // Quado closed: keep what we copied last time
  const old = await api.alarms.getAll();
  await Promise.all(old.filter((a) => a.name.startsWith("rem:")).map((a) => api.alarms.clear(a.name)));
  const keep = {};
  for (const x of r.reminders) {
    if (x.at <= Date.now()) continue;
    keep[x.id] = x;
    api.alarms.create("rem:" + x.id, { when: x.at });
  }
  await api.storage.local.set({ reminders: keep });
}
// Only when missing: every service worker wake would otherwise reset the 15 minute timer (2026-12-06 audit).
api.alarms.get("quado-refresh").then((a) => { if (!a) api.alarms.create("quado-refresh", { periodInMinutes: 15, delayInMinutes: 0.1 }); });
api.alarms.onAlarm.addListener(async (alarm) => {
  if (alarm.name === "quado-refresh") return refreshReminders();
  if (!alarm.name.startsWith("rem:")) return;
  const id = alarm.name.slice(4);
  const { reminders = {} } = await api.storage.local.get("reminders");
  const x = reminders[id];
  if (!x) return;
  const running = await quado({ op: "ping" });
  if (running.ok) return; // the app shows its own reminder
  try {
    api.notifications.create("rem-" + id, { type: "basic", iconUrl: api.runtime.getURL("icons/icon128.png"), title: x.title, message: x.line || "Reminder from Quado", priority: 2 });
  } catch (e) { /* notifications are a nicety */ }
});
api.notifications.onClicked?.addListener((nid) => {
  if (nid.startsWith("rem-")) api.tabs.create({ url: "https://quadoai.com/" }).catch?.(() => {});
});

// Chrome: the toolbar button keeps its popup; the side panel opens from the popup or the browser's own menu.
api.sidePanel?.setPanelBehavior?.({ openPanelOnActionClick: false }).catch?.(() => {});
