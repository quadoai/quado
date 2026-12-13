/* Ask Quado: the help bubble in the corner (2026-12-02, the user: "include Quado as a chat bot within the website to
   answer questions ... a hovering bubble that stays in a corner"). It answers from what this site says, matched here in
   the browser: nothing typed is sent anywhere, the same promise as the demo. Classes and ids are prefixed qa- (#265).
   Keep answers in step with index.html, privacy.html and the prices in Plan (WebPriceTest). No dashes in the words. */
(() => {
  const MAIL = '<a href="mailto:ask@quadoai.com">ask@quadoai.com</a>';
  // Each answer: the words that point to it (a phrase counts more than a word, "word:3" weighs a word), the reply, and follow ups.
  const KB = [
    { keys: ["what is quado", "what does quado do", "what is this", "about quado", "planner", "what is it", "explain", "overview"],
      a: "Quado is a planner with an assistant that runs on your own phone or computer. It brings tasks, a calendar, notes and a four box matrix together, and you add things by saying them the way you'd text a friend.",
      more: ["Is it private?", "How much is it?", "What can the assistant do?"] },
    { keys: ["private", "privacy", "data", "track:2", "tracking", "spy", "sell my data", "collect", "analytics", "cookies", "safe", "secure", "security", "who can see", "read my"],
      a: "Private by design. The app has no sign up, no analytics and no ads (this site keeps cookie free visit counts, nothing more), and the assistant thinks on your device, so your words never reach us. Use Quado on one device and it never contacts us. Buy a plan or link a second device and our server sees a scrambled code and what was paid for, never your name. Synced tasks and notes are sealed on your devices first, so we can't open them. <a href=\"/privacy\">Read the privacy policy</a>.",
      more: ["Is my data used to train AI?", "How does sync work?"] },
    { keys: ["train:3", "train on", "training", "trained on my", "learn from my", "use my data"],
      a: "No. Quado's model runs on your phone or computer and nothing you write or say is sent to us, so there is nothing to train on." },
    { keys: ["offline", "internet", "wifi", "connection", "airplane", "no signal", "online"],
      a: "Quado works with no internet at all, the assistant included. Only things you switch on yourself, like sync, ever go online." },
    { keys: ["price", "prices", "pricing", "cost", "how much", "plans", "plan", "pay", "subscription", "monthly", "yearly", "expensive", "cheap", "dollar", "$"],
      a: "Free is the whole planner, for good. On this site Plus is $5 a month or $40 a year, and Ultra $7 a month or $56 a year. In the App Store and Google Play they are $6 and $9 a month, because the stores take a cut. Ultra is free for 14 days with no card. <a href=\"#plans\">See the plans</a>.",
      more: ["What does Plus add?", "What does Ultra add?", "Is there a student discount?"] },
    { keys: ["free plan", "free version", "is it free", "free:2", "limit", "limits", "fills up", "quota", "150", "75"],
      a: "Free is the full planner with no limit on tasks, events or notes: the matrix, calendar with your calendar connected, to do list, notes, Search, reminders, widgets, backups and Quado on your device, with sync between your phone and your computer." },
    { keys: ["plus:3", "what does plus", "promise", "meeting memory", "app lock", "steps"],
      a: "Plus finds the promises in your notes and turns them into tasks, brings back what was left open at your last meeting, breaks big tasks into steps, writes up meetings, lectures and journal notes, adds every calendar, the app lock and locked notes, every PDF tool and the scanner, syncs up to 5 devices, lets Quado remember you and set the app up around you, learns your real pace from your focus time, and adds every typeface and encrypted backups. $5 a month here, $6 in the stores." },
    { keys: ["ultra:3", "what does ultra", "brain dump", "plan my day", "vault", "deadline", "week check"],
      a: "Ultra is everything in Plus, plus a brain dump (say it all, Quado files it), Plan my day (your tasks fitted around your events), deadlines worked back into steps, a week check that says when a day is full, the vault for locked documents, goals in your Brief and plans, a focus buddy that checks in while you focus, sync on up to 10 devices or a server you own, and lock screen widgets. $7 a month here, $9 in the stores, and free for 14 days." },
    { keys: ["goal:3", "goals:3", "objectives", "quarter", "okr"],
      a: "Set goals for the year, the quarter, the month or the week on any plan, and link tasks to them. On Ultra your Brief says when nothing this week moves a goal, and Plan my day puts goal tasks first." },
    { keys: ["behind:3", "overdue:3", "fall behind", "rough day", "bad day", "adhd", "guilt", "streak"],
      a: "Quado never shows a red overdue count. Once a day it asks whether to carry what's still open over to today. On a rough day, say \u201ctake it easy today\u201d: your Brief keeps to three things and habit streaks pause instead of breaking." },
    { keys: ["delete my account:3", "delete account:3", "remove my data", "erase", "gdpr"],
      a: "In the app: Settings, Sync, More options, Delete Quado account. Or on <a href=\"/delete\">quadoai.com/delete</a> with your User ID and passcode. Everything on your devices stays." },
    { keys: ["trial:3", "try ultra", "free trial", "14 days", "test it"],
      a: "Ultra is free for 14 days, no card needed. Start it inside the app." },
    { keys: ["student:3", "students", "school", "college", "university", "discount", "edu"],
      a: "Students get 40% off a year. Verify with your school email inside the app." },
    { keys: ["cancel:3", "cancellation", "unsubscribe", "stop paying", "refund:2", "money back"],
      a: "You can cancel any time. Your key keeps working to the end of the month or year you paid for, and nothing you made is deleted. For a refund question, write to " + MAIL + "." },
    { keys: ["key:2", "licence", "license", "activate", "qd1", "enter my key", "how does buying", "after i pay", "receipt"],
      a: "Buying here gives you a key on the spot and by email. It looks like QD1 followed by letters. Type it into Quado once (Settings, Plan, Enter your key) and your plan follows every device you link, with no sign up and no password. <a href=\"#faq\">How a key works</a>." },
    { keys: ["iphone:3", "ios:3", "ipad", "apple", "app store"],
      a: "Quado is coming to iPhone after launch, and one key will cover it along with your phone and your computer." },
    { keys: ["android:3", "google play", "pixel", "samsung", "phone"],
      a: "Quado is coming to Android through Google Play, the same app as on your computer, with widgets, quick settings tiles and quick capture." },
    { keys: ["windows:3", "mac:3", "macos:3", "linux:3", "computer", "desktop", "laptop", "pc", "fedora", "opensuse", "ubuntu"],
      a: "On computers Quado runs on Windows 10 and 11 (64 bit), macOS on Intel and Apple silicon, and Linux (Fedora and openSUSE, 64 bit). The download is about 700 MB, because Quado's own model comes with it." },
    { keys: ["platforms", "devices", "which devices", "works on", "supported", "where can i use"],
      a: "Android, Windows, macOS, Linux and a browser extension, with iPhone after launch. The same app on each, linked with a QR code. <a href=\"#download\">Downloads</a>." },
    { keys: ["download:3", "install", "get quado", "get it", "release", "launch", "available", "when", "out yet", "come out", "coming out"],
      a: "Quado isn't out just yet. The download buttons on this page go live on launch day, for Android, Windows, Mac and Linux, with iPhone after. <a href=\"#download\">Downloads</a>." },
    { keys: ["warning", "smartscreen", "protected your pc", "unidentified developer", "won't open", "wont open", "open anyway", "run anyway"],
      a: "On first launch Windows may say it protected your PC: choose More info, then Run anyway. On a Mac, if it won't open the first time, go to System Settings, Privacy and Security, and choose Open Anyway." },
    { keys: ["sync:3", "syncing", "link:2", "linked", "qr", "second device", "both devices", "webdav", "my own server", "nextcloud"],
      a: "Link your phone and computer with a QR code, no sign in. They keep each other up to date within seconds, sealed on your devices before anything leaves, so the copy we keep is one we can't read. Free syncs 2 devices, Plus 5, and Ultra 10 or a server you own." },
    { keys: ["assistant:3", "ai:3", "chatbot", "what can it do", "what can quado do", "talk to", "voice", "speak", "commands", "ask quado"],
      a: "Tell Quado what you need in your own words: “dentist Thursday at 4 for an hour”, “move the gym to Friday”, “plan my day”, “brief me on my week”, “turn this note into a checklist”. It files things, fixes clashes, answers questions about your schedule, and every change has Undo. <a href=\"#trysec\">Try it right here</a>.",
      more: ["Does it need the internet?", "Which AI does it use?"] },
    { keys: ["model:3", "which ai", "what ai", "llm", "gpt", "chatgpt", "openai", "gemini", "claude", "on device", "on-device"],
      a: "Quado thinks with its own model, trained on how people talk to a planner, running on your phone or computer. Nothing you type is sent to anyone else's AI." },
    { keys: ["matrix:3", "four boxes", "4 boxes", "eisenhower", "do first", "delegate", "eliminate", "priorit"],
      a: "Every task lands in one of four boxes: Do first (urgent and important), Schedule (important, not urgent), Delegate (hand it off) and Eliminate (let it go). A long list becomes a short one, so you always know the next thing." },
    { keys: ["calendar:3", "events", "invites", "invitation", "holidays", "agenda", "google calendar", "outlook", "ics"],
      a: "The calendar has month, week, day and agenda views, routines, holidays from over thirty calendars, and invitations opened straight from your email. Events and timed tasks share one calendar." },
    { keys: ["notes:3", "note", "checklist", "pdf", "scanner", "scan", "voice notes", "lecture", "meeting notes", "backlinks", "locked note"],
      a: "Notes have checklists, folders, pictures, linked notes, voice notes, a scanner and PDF tools, and you can lock a note with its own passcode. Hand a note to Quado and it makes the tasks, puts the dates on your calendar, or sums it up." },
    { keys: ["import:3", "switch from", "move from", "todoist", "notion", "ticktick", "things", "export", "migrate", "bring my"],
      a: "Quado can bring in calendar files (.ics), task lists and notes from files, and Schedule it takes a whole timetable pasted in at once. Your own backups are plain files you keep." },
    { keys: ["backup:3", "backups", "lose my data", "restore", "new phone"],
      a: "Backups are files you keep, on your device or wherever you put them, with optional encryption on Plus. A new phone can also just link to your computer with a QR code." },
    { keys: ["widget:3", "widgets", "tile", "lock screen", "quick capture", "shortcut"],
      a: "Home screen widgets, quick settings tiles and quick capture put Quado two taps away, even from the lock screen. Lock screen widgets come with Ultra." },
    { keys: ["focus:3", "habit:3", "habits", "pomodoro", "timer", "streak"],
      a: "There's a focus timer, habits with streaks, and Plan tomorrow to set up the next day before you log off." },
    { keys: ["browser:3", "extension", "chrome", "firefox", "edge", "safari", "brave", "right click"],
      a: "The browser extension arrives with Quado on launch day: select a date on any page, right click, Add to Quado. It works with Quado on your computer, so your things stay on your own devices. <a href=\"#download\">Downloads</a>." },
    { keys: ["group:3", "groups", "share:2", "shared", "team", "family", "roommates", "collaborate"],
      a: "Groups are planned: share tasks and plans with roommates, a study group or a team, privately. Tell us you want it at <a href=\"mailto:ask@quadoai.com\">ask@quadoai.com</a>." },
    { keys: ["who makes", "who made", "company", "developer", "dubsar", "behind quado", "who are you"],
      a: "Quado is made by an independent developer at Dubsar LLC, not a big tech company. A person reads every message to " + MAIL + "." },
    { keys: ["contact:3", "email", "support", "help me", "bug", "problem", "issue", "feedback", "feature request", "human", "person"],
      a: "Write to " + MAIL + ". A person reads every message, ideas and problems alike." },
    { keys: ["size:3", "storage", "space", "how big", "mb", "gb", "battery", "slow", "old phone", "requirements"],
      a: "Quado is about 700 MB, mostly its own model. It runs on modest phones and computers too: on lighter devices it starts with calmer motion and only loads the model when you ask." },
    { keys: ["language:3", "languages", "spanish", "french", "translate"],
      a: "Quado understands English today. Tell us which language you'd want next at " + MAIL + "." },
  ];
  const SMALL = [
    [/^(hi|hey|hello|yo|hiya|good (morning|afternoon|evening))\b/i, "Hi! Ask me anything about Quado: what it does, how private it is, the plans, or which devices it runs on."],
    [/^(thanks|thank you|thx|cheers|ty)\b/i, "Any time. Anything else about Quado?"],
    [/^(bye|goodbye|see you)\b/i, "Bye for now!"],
  ];
  const STOP = new Set("a an the is are am i me my you your it its do does did can could would will to of in on for and or with be this that what how much many quado about there".split(" "));
  const stem = w => w.length > 4 ? w.replace(/(ing|ed|es|s)$/, "") : w;
  const norm = t => t.toLowerCase().replace(/[’']/g, "").replace(/[^a-z0-9$% ]+/g, " ").replace(/\s+/g, " ").trim();

  function answer(text) {
    const t = norm(text);
    for (const [re, a] of SMALL) if (re.test(t)) return { a };
    // A line with a day or time and no question reads like something to plan: the demo files it right here.
    if (!/\?/.test(text) && /\b(today|tomorrow|tmrw|tonight|monday|tuesday|wednesday|thursday|friday|saturday|sunday|\d{1,2}(:\d\d)?\s?(am|pm))\b/i.test(text) && !/\b(price|plan|launch|release|out)\b/i.test(t))
      return { a: "That sounds like something for your planner! Type it into the demo and watch Quado file it, right here in your browser. <a href=\"#trysec\">Try it</a>." };
    const words = new Set(t.split(" ").filter(w => !STOP.has(w)).map(stem));
    let best = null, top = 0;
    for (const e of KB) {
      let s = 0;
      for (const k of e.keys) {
        const [key, wt] = k.split(":"); const w = Number(wt) || 1;
        if (key.includes(" ")) { if ((" " + t + " ").includes(" " + key + " ")) s += 2.5 * w; }
        else if (key === "$" ? t.includes("$") : words.has(stem(key)) || (key.length > 5 && t.includes(key))) s += w;
      }
      if (s > top) { top = s; best = e; }
    }
    if (best && (top >= 1.5 || (top >= 1 && words.size <= 4))) return best;
    return { a: "I don't know that one yet. I can tell you what Quado does, how private it is, the plans and prices, and which devices it runs on. For anything else, a person reads every message to " + MAIL + ".",
      more: ["What is Quado?", "Is it private?", "How much is it?"] };
  }
  // shortcut: a fixed list matched by words, no model; upgrade to the app's own parser compiled for the web if questions outgrow it.

  // ---------- the bubble ----------
  const root = document.createElement("div");
  root.className = "qa";
  root.innerHTML =
    '<div class="qa-panel" id="qa-panel" role="dialog" aria-modal="false" aria-labelledby="qa-title" hidden>' +
      '<header class="qa-head"><img src="/mark.svg" alt="" width="28" height="28"><div><b id="qa-title">Ask Quado</b><small>Answers about the app, in your browser</small></div>' +
      '<button class="qa-x" type="button" aria-label="Close">×</button></header>' +
      '<div class="qa-log" aria-live="polite"></div>' +
      '<div class="qa-chips"></div>' +
      '<form class="qa-form"><label class="qa-sr" for="qa-in">Your question</label>' +
        '<input id="qa-in" autocomplete="off" maxlength="300" placeholder="Ask about Quado…"><button type="submit" aria-label="Send">↑</button></form>' +
      '<p class="qa-foot">Nothing you type leaves this page.</p>' +
    '</div>' +
    '<button class="qa-bubble" type="button" aria-expanded="false" aria-controls="qa-panel"><img src="/mark.svg" alt="" width="30" height="30"><span>Ask Quado</span></button>';
  document.body.appendChild(root);
  const $ = s => root.querySelector(s);
  const panel = $(".qa-panel"), bubble = $(".qa-bubble"), log = $(".qa-log"), chips = $(".qa-chips"), input = $("#qa-in");

  function say(html, who) {
    const m = document.createElement("div");
    m.className = "qa-msg qa-" + who;
    if (who === "you") m.textContent = html; else m.innerHTML = html;
    log.appendChild(m);
    log.scrollTop = log.scrollHeight;
  }
  function offer(list) {
    chips.textContent = "";
    (list || []).forEach(q => { const b = document.createElement("button"); b.type = "button"; b.textContent = q; b.onclick = () => ask(q); chips.appendChild(b); });
  }
  function ask(q) {
    q = q.trim(); if (!q) return;
    say(q, "you");
    const r = answer(q);
    const typing = document.createElement("div"); typing.className = "qa-msg qa-bot qa-typing"; typing.innerHTML = "<i></i><i></i><i></i>";
    log.appendChild(typing); log.scrollTop = log.scrollHeight;
    offer([]);
    setTimeout(() => { typing.remove(); say(r.a, "bot"); offer(r.more); }, document.documentElement.dataset.motion === "gentle" ? 0 : 420);
  }
  let started = false;
  function open(on) {
    panel.hidden = !on;
    root.classList.toggle("qa-open", on);
    bubble.setAttribute("aria-expanded", String(on));
    if (on && !started) {
      started = true;
      say("Hi, I'm Quado. Ask me anything about the app: privacy, plans, devices, or what I can do.", "bot");
      offer(["Is it private?", "How much is it?", "Does it work offline?", "When can I get it?"]);
    }
    if (on) setTimeout(() => input.focus(), 50); else bubble.focus();
  }
  bubble.onclick = () => open(panel.hidden);
  $(".qa-x").onclick = () => open(false);
  $(".qa-form").onsubmit = e => { e.preventDefault(); ask(input.value); input.value = ""; };
  document.addEventListener("keydown", e => { if (e.key === "Escape" && !panel.hidden) open(false); });
  // Links inside answers that point on this page close the panel on small screens, so the section shows.
  log.addEventListener("click", e => { const a = e.target.closest("a"); if (a && a.getAttribute("href").startsWith("#") && matchMedia("(max-width: 640px)").matches) open(false); });

  // Self check, run with ?qa-test: each question must land on the answer that names its subject.
  if (location.search.includes("qa-test")) {
    const cases = [["is it private?", "Private by design"], ["how much does it cost", "Free is the whole planner, for good"], ["does it work offline", "no internet"],
      ["what does ultra add", "Ultra is everything"], ["student discount?", "40%"], ["can i cancel", "cancel any time"], ["does it run on linux", "Linux (Fedora"],
      ["when is it coming out", "isn't out just yet"], ["will you train on my notes", "nothing to train"], ["how do i sync my phone and laptop", "QR code"],
      ["which AI model is it", "its own model"], ["dentist friday at 3", "demo"], ["asdf qwerty", "don't know that one"], ["iphone?", "coming to iPhone"]];
    const bad = cases.filter(([q, want]) => !answer(q).a.includes(want));
    console[bad.length ? "error" : "log"]("qa-test", bad.length ? bad : "all " + cases.length + " pass");
  }
})();
