/* Every outside link on the page lives here. A blank one shows "Coming soon" and is never
   followed, the same rule the app keeps. tools/polar-setup.py fills the checkout line on launch day. */
const LINKS = {
  checkout: { plus: { month: "", year: "" }, ultra: { month: "", year: "" } },
  android: "", iphone: "", windows: "", mac: "", linux: "", browser: "",
};
const $ = (s, r = document) => r.querySelector(s);
const $$ = (s, r = document) => [...r.querySelectorAll(s)];
const root = document.documentElement;
const full = () => root.dataset.motion === "full";

/* ---------- which device is this? Client Hints first, then the user agent. iPads report as a Mac. ---------- */
const OS_NAMES = { mac: "Mac", windows: "Windows", linux: "Linux", android: "Android", iphone: "iPhone" };
function detectOS() {
  const ua = navigator.userAgent || "";
  const hint = (navigator.userAgentData && navigator.userAgentData.platform) || "";
  if (/android/i.test(ua) || /android/i.test(hint)) return "android";
  if (/iPhone|iPod|iPad/.test(ua) || (/Macintosh/.test(ua) && navigator.maxTouchPoints > 1)) return "iphone";
  const p = hint || navigator.platform || ua;
  if (/win/i.test(p)) return "windows";
  if (/mac/i.test(p)) return "mac";
  if (/linux|cros|x11/i.test(p)) return "linux";
  return null;
}
const os = detectOS();
// iPhone isn't out yet: those visitors get the honest "Other platforms" path, not a dead button.
const yours = os && os !== "iphone" ? $('[data-dl="' + os + '"]') : null;
if (yours) {
  $$(".js-os use").forEach((u) => u.setAttribute("href", "#os-" + os));
  $$(".js-get-label").forEach((el) => (el.textContent = "Get Quado for " + OS_NAMES[os]));
  $$(".js-get-short").forEach((el) => (el.textContent = "Get for " + OS_NAMES[os]));
  yours.classList.add("yours"); yours.parentNode.prepend(yours);
} else $$(".js-os").forEach((el) => el.remove());
$$(".js-get, .js-get-plan").forEach((a) => {
  if (yours && LINKS[os]) { a.href = LINKS[os]; a.rel = "noopener"; return; }
  a.addEventListener("click", () => yours && setTimeout(() => { yours.classList.remove("flash"); void yours.offsetWidth; yours.classList.add("flash"); }, 650));
});

/* ---------- download cards and buy buttons ---------- */
function setLink(el, url, soon) {
  if (url) { el.href = url; el.removeAttribute("aria-disabled"); el.rel = "noopener"; const s = $("small", el); if (s) s.textContent = ""; return; }
  el.href = el.dataset.buy ? "#plans" : "#download"; el.setAttribute("aria-disabled", "true");
  const s = $("small", el); if (s && soon) s.textContent = soon;
}
$$(".js-dl").forEach((a) => setLink(a, LINKS[a.dataset.dl], "Coming soon"));
/* Not on sale yet: a little shake instead of a dead click. */
document.addEventListener("click", (e) => {
  const a = e.target.closest('a[aria-disabled="true"]'); if (!a) return;
  e.preventDefault(); a.classList.remove("nope"); void a.offsetWidth; a.classList.add("nope");
});

let period = "month";
function placeKnob() {
  const on = $(period === "month" ? "#bill-month" : "#bill-year"), k = $("#knob");
  if (!on || !k) return;
  k.style.left = on.offsetLeft + "px"; k.style.width = on.offsetWidth + "px";
}
function renderPlans() {
  $("#bill-month").setAttribute("aria-pressed", String(period === "month"));
  $("#bill-year").setAttribute("aria-pressed", String(period === "year"));
  placeKnob();
  $$(".price[data-month]").forEach((el) => {
    const b = $("b", el), per = $("span", el);
    const apply = () => { b.textContent = el.dataset[period]; per.textContent = period === "month" ? el.dataset.mper : el.dataset.yper; el.classList.remove("swap"); };
    if (full()) { el.classList.add("swap"); setTimeout(apply, 200); } else apply();
  });
  $$(".store[data-month]").forEach((el) => (el.textContent = el.dataset[period]));
  $$("[data-buy]").forEach((a) => setLink(a, LINKS.checkout[a.dataset.buy][period], "Coming soon"));
}
$("#bill-month").addEventListener("click", () => { period = "month"; renderPlans(); });
$("#bill-year").addEventListener("click", () => { period = "year"; renderPlans(); });
addEventListener("resize", placeKnob);
document.fonts && document.fonts.ready.then(placeKnob);
renderPlans();

/* ---------- arrivals: each piece is written in once, when it scrolls into view ---------- */
root.classList.add("io");
$$(".why .wcard, .day .frame, .platforms .plat, .tiers .tier, .faq-list details").forEach((el, i, all) => { el.style.setProperty("--d", String(i % 3)); });
const arrive = new IntersectionObserver((es) => es.forEach((e) => {
  if (!e.isIntersecting) return;
  e.target.classList.add("in"); arrive.unobserve(e.target);
}), { rootMargin: "0px 0px -12% 0px", threshold: 0.12 });
$$(".reveal, .window, #statement, .wordmark").forEach((el) => arrive.observe(el));

/* ---------- the nav gets a hairline once the page moves ---------- */
const nav = $("#nav"), sentinel = document.createElement("div");
sentinel.style.cssText = "position:absolute;top:0;height:8px;width:1px";
document.body.prepend(sentinel);
new IntersectionObserver(([e]) => nav.classList.toggle("lifted", !e.isIntersecting)).observe(sentinel);

const wait = (ms) => new Promise((r) => setTimeout(r, ms));
/* A loop runs only while its piece is on screen, motion is on and the tab is in front. */
function watcher(el) {
  const s = { seen: false };
  if (el) new IntersectionObserver(([e]) => (s.seen = e.isIntersecting), { threshold: 0.15 }).observe(el);
  s.ok = () => s.seen && full() && !document.hidden;
  return s;
}
async function until(ok) { while (!ok()) await wait(400); }

/* ---------- reading: the same small reader drives the live window, the try it boxes and the calendar ---------- */
const DAYS = ["sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday"];
const SHORT = { mon: 1, tue: 2, tues: 2, wed: 3, thu: 4, thur: 4, thurs: 4, fri: 5, sat: 6, sun: 0 };
const cap3 = (d) => d[0].toUpperCase() + d.slice(1, 3);
/** Days from today the text points at (0 today, 1 tomorrow…), or null; and the hour (24h) or null. */
function read(t) {
  const w = t.toLowerCase(), today = new Date().getDay();
  let days = null;
  if (/\b(today|tonight|asap|now|this evening|this morning)\b/.test(w)) days = 0;
  else if (/\b(tomorrow|tmrw)\b/.test(w)) days = 1;
  else if (/\bnext week\b/.test(w)) days = 7;
  else {
    let d = DAYS.findIndex((x) => w.includes(x));
    if (d < 0) for (const k in SHORT) if (new RegExp("\\b" + k + "\\b").test(w)) { d = SHORT[k]; break; }
    if (d >= 0) days = (d - today + 7) % 7 || 7;
  }
  const m = w.match(/\b(\d{1,2})(?::(\d{2}))?\s*(am|pm)\b|\bat\s+(\d{1,2})(?::(\d{2}))?\b/);
  let hour = null, label = "";
  if (m) {
    let h = parseInt(m[1] || m[4], 10); const min = m[2] || m[5] || "00"; let ap = m[3];
    if (!ap) ap = h >= 7 && h <= 11 ? "am" : "pm";
    hour = (h % 12) + (ap === "pm" ? 12 : 0);
    label = (h > 12 ? h - 12 : h) + (min !== "00" ? ":" + min : "") + " " + ap.toUpperCase();
  } else if (/\btonight|this evening\b/.test(w)) { hour = 19; label = "7 PM"; }
  return { days, hour, label };
}
function whenWords(r) {
  const day = r.days === null ? "" : r.days === 0 ? "Today" : r.days === 1 ? "Tomorrow" : r.days === 7 ? "Next week" : cap3(DAYS[(new Date().getDay() + r.days) % 7]);
  return [day, r.label].filter(Boolean).join(" · ");
}
/** The box: urgent is soon or said to be; important unless it says it isn't; handing off needs someone else. */
function sortInto(t) {
  const w = " " + t.toLowerCase() + " ", r = read(t);
  if (/\b(ask|get|have|tell|text|email|remind)\s+(?!me\b)(?:my\s+|the\s+)?[a-z]+\s+(to|about)\b|\bdelegate\b|\bsomeone\b|\bhire\b|\boutsource\b/.test(w)) return "de";
  const trivial = /\b(maybe|someday|some day|one day|eventually|whenever|if i have time|scroll|binge|netflix|youtube|tiktok|browse|reorgani[sz]e|declutter|game|games)\b/.test(w);
  const urgent = (r.days !== null && r.days <= 2) || /\b(due|deadline|exam|test|interview|asap|urgent|overdue|submit|bill|rent|homework|assignment|flight|appointment)\b/.test(w);
  if (trivial) return urgent ? "de" : "el";
  return urgent ? "do" : "sc";
}
function titleOf(t) {
  let s = t.trim().replace(/\s+/g, " ").replace(/[.!?]+$/, "");
  s = s.replace(/^(i need to|i have to|i gotta|remind me to|don't let me forget to|i should|maybe)\s+/i, "");
  s = s.replace(/\s+(today|tonight|tomorrow|tmrw|next week|this (morning|evening)|on\s+\w+day|\w+day|at\s+\d{1,2}(:\d{2})?\s*(am|pm)?|\d{1,2}(:\d{2})?\s*(am|pm)|someday|some day|eventually)\b/gi, "");
  s = s.replace(/\s+(by|on|at)$/i, "").trim();
  return s.charAt(0).toUpperCase() + s.slice(1);
}
const NAMES = { do: "Do first", sc: "Schedule", de: "Delegate", el: "Eliminate" };

/* ---------- the live window: requests type themselves and land in their box ---------- */
(function liveWindow() {
  const mx = $("#liveMx"), ask = $("#liveAsk"); if (!mx) return;
  const w = watcher(mx);
  const SAY = ["Essay due tomorrow at 9am", "Call mom Sunday at 6", "Have the landlord fix the sink", "Book flights for the trip", "Maybe reorganize old photos", "Pay the phone bill today", "Plan the team offsite"];
  (async () => {
    for (let i = 0; ; i = (i + 1) % SAY.length) {
      await until(w.ok); await wait(900);
      const s = SAY[i];
      for (let k = 1; k <= s.length; k++) { if (!full()) break; ask.textContent = s.slice(0, k); await wait(42); }
      await wait(450);
      const q = sortInto(s), box = $('[data-q="' + q + '"]', mx);
      const p = document.createElement("p"); p.className = "t new";
      p.append(titleOf(s)); const when = whenWords(read(s)); if (when) { const sm = document.createElement("small"); sm.textContent = when; p.append(sm); }
      box.insertBefore(p, box.children[1] || null); box.classList.add("glow"); setTimeout(() => box.classList.remove("glow"), 700);
      ask.textContent = "";
      const items = $$(".t", box);
      if (items.length > 2) { const old = items[items.length - 1]; old.classList.add("out"); setTimeout(() => old.remove(), 350); }
      $("em", box).textContent = String(Math.min(items.length, 2));
      await wait(1500);
      // Now and then something gets done.
      if (i % 3 === 2) { const t = $(".mq .t:not(.done)", mx); if (t) { t.classList.add("done"); await wait(900); t.classList.add("out"); setTimeout(() => t.remove(), 350); } }
    }
  })();
})();

/* ---------- the phone: a short conversation, then the next ---------- */
(function phone() {
  const chat = $("#phoneChat"), ask = $("#phoneAsk"); if (!chat) return;
  const w = watcher(chat);
  const SCENES = [
    ["dentist thursday at 4", "That's in. Dentist is Thursday from 4:00 to 5:00 PM. I'll remind you 15 minutes before.", ["Dentist", "Thu · 4:00 to 5:00 PM"]],
    ["plan my day", "Here's today: essay draft 9 to 11, lunch at 12, call the bank at 2, and a free hour at 4.", null],
    ["what's due this week?", "Three things: the essay tomorrow, rent on Friday and the problem set on Thursday.", null],
    ["move the gym to friday", "Moved. The gym is Friday at 7:00 AM, same time as before.", ["Gym", "Fri · 7:00 AM"]],
  ];
  const line = (cls, text, sub) => { const p = document.createElement("p"); p.className = cls; p.append(text); if (sub) { const s = document.createElement("small"); s.textContent = sub; p.append(s); } chat.append(p); while (chat.children.length > 5) chat.firstChild.remove(); };
  (async () => {
    for (let i = 1; ; i = (i + 1) % SCENES.length) {
      await until(w.ok); await wait(1800);
      const [me, it, card] = SCENES[i];
      ask.className = "typing";
      for (let k = 1; k <= me.length; k++) { if (!full()) break; ask.textContent = me.slice(0, k); await wait(55); }
      await wait(400); ask.className = ""; ask.textContent = "Ask Quado";
      line("me", me); await wait(800);
      line("it", it); if (card) { await wait(600); line("card", card[0], card[1]); }
      await wait(3200);
    }
  })();
})();

/* ---------- the matrix story: the box for the step you're reading lights up, and a task lands in it ---------- */
(function story() {
  const steps = $$(".steps li"), boxes = $$(".bq");
  if (!steps.length) return;
  const LAND = [["Submit the form, today", "Call back the client"], ["Start the novel", "Book a checkup"], ["Forward the invoice", "Order the printer ink"], ["Unsubscribe from the newsletter", "Rewatch the old season"]];
  const landed = [0, 0, 0, 0];
  const light = (k) => {
    boxes.forEach((b, i) => { b.classList.toggle("lit", i <= k); b.classList.toggle("now", i === k); });
    if (!full() || landed[k] >= LAND[k].length) return;
    const p = document.createElement("p"); p.className = "new"; p.textContent = LAND[k][landed[k]++];
    boxes[k].insertBefore(p, boxes[k].children[1]);
  };
  const so = new IntersectionObserver((es) => es.forEach((e) => { if (e.isIntersecting) light(steps.indexOf(e.target)); }), { rootMargin: "-45% 0px -45% 0px" });
  steps.forEach((s) => so.observe(s));
})();

/* ---------- try it: the matrix or the calendar, entirely in this page ---------- */
(function tryIt() {
  const said = $("#said"), demo = $("#demo"), input = $("#askText"), week = $("#pane-cal"), cells = $("#pane-mx");
  if (!demo) return;
  let tab = "mx";
  // The calendar: this week from today, 8 AM to 8 PM.
  const t0 = new Date().getDay();
  week.innerHTML = "<span class='wh'></span>" + [0, 1, 2, 3, 4, 5, 6].map((i) => "<span class='wh'>" + cap3(DAYS[(t0 + i) % 7]) + "<small>" + (i === 0 ? "today" : "") + "</small></span>").join("") +
    "<div class='allday'><span>all day</span>" + [0, 1, 2, 3, 4, 5, 6].map((i) => "<div data-ad='" + i + "'></div>").join("") + "</div>" +
    "<div class='times'>" + [8, 10, 12, 14, 16, 18].map((h) => "<span style='top:" + ((h - 8) * 26) + "px'>" + ((h % 12) || 12) + (h < 12 ? "a" : "p") + "</span>").join("") + "</div>" +
    [0, 1, 2, 3, 4, 5, 6].map((i) => "<div class='col' data-day='" + i + "'></div>").join("");
  function show(which) {
    tab = which;
    $("#tab-mx").setAttribute("aria-selected", String(which === "mx")); $("#tab-cal").setAttribute("aria-selected", String(which === "cal"));
    cells.hidden = which !== "mx"; week.hidden = which !== "cal";
    input.placeholder = which === "mx" ? "Type anything you need to do" : "Try “dinner with Jo Saturday at 7”";
  }
  $("#tab-mx").addEventListener("click", () => show("mx")); $("#tab-cal").addEventListener("click", () => show("cal"));
  function toMatrix(text, quiet) {
    const q = sortInto(text), cell = $('.cell[data-q="' + q + '"]', cells);
    const item = document.createElement("div"); item.className = "item";
    const name = document.createElement("span"); name.textContent = titleOf(text).slice(0, 60); item.append(name);
    const when = whenWords(read(text));
    if (when) { const em = document.createElement("em"); em.textContent = when; item.append(em); }
    cell.insertBefore(item, cell.children[1] || null);
    cell.classList.remove("bump"); void cell.offsetWidth; cell.classList.add("bump");
    const items = $$(".item", cell);
    if (items.length > 3) { const old = items[items.length - 1]; old.classList.add("leaving"); setTimeout(() => old.remove(), 320); }
    if (quiet) return;
    said.textContent = ""; const b = document.createElement("b"); b.textContent = NAMES[q];
    said.append("Filed under ", b, when ? ", " + when + "." : ".");
  }
  function toCalendar(text) {
    const r = read(text), day = r.days === null ? 0 : Math.min(r.days, 6), name = titleOf(text).slice(0, 40);
    if (r.hour === null) {
      const ad = document.createElement("div"); ad.className = "ad"; ad.textContent = name;
      $('[data-ad="' + day + '"]', week).append(ad);
    } else {
      const col = $('[data-day="' + day + '"]', week), b = document.createElement("div"); b.className = "blk";
      b.style.top = Math.max(0, Math.min(11, r.hour - 8)) * 26 + "px";
      b.append(name); const s = document.createElement("small"); s.textContent = r.label; b.append(s); col.append(b);
    }
    said.textContent = ""; const b = document.createElement("b"); b.textContent = whenWords(r) || "Today, all day";
    said.append("On your calendar: ", b, r.days !== null && r.days > 6 ? " (next week)." : ".");
  }
  function add(text) {
    const clean = text.trim(); if (!clean) return;
    const go = () => (tab === "mx" ? toMatrix(clean) : toCalendar(clean));
    if (full()) { demo.classList.add("thinking"); setTimeout(() => { demo.classList.remove("thinking"); go(); }, 320); } else go();
  }
  $("#ask").addEventListener("submit", (e) => { e.preventDefault(); add(input.value); input.value = ""; });
  $$("#tries button").forEach((b) => b.addEventListener("click", () => add(b.textContent)));
  ["Finish the report today", "Book a checkup next week", "Ask Sam to send the notes", "Maybe sort old photos someday"].forEach((s) => toMatrix(s, true));
  ["Physics Monday at 10am", "Dinner Friday at 7pm"].forEach((s) => { const keep = tab; tab = "cal"; toCalendar(s); tab = keep; });
  said.textContent = "";
})();

/* ---------- the question band: a question types itself, the answer follows; tap one to ask it ---------- */
(function askBand() {
  const q = $("#askQ"), a = $("#askA"); if (!q) return;
  const chips = $$("#chips button"), w = watcher(q);
  let busy = 0, touched = false;
  async function ask(b) {
    const run = ++busy;
    chips.forEach((x) => x.setAttribute("aria-pressed", String(x === b)));
    a.textContent = "";
    const text = b.textContent.charAt(0).toUpperCase() + b.textContent.slice(1) + (b.textContent.endsWith("?") ? "" : "");
    if (!full()) { q.textContent = text; a.textContent = b.dataset.a; return; }
    q.textContent = "";
    for (let i = 1; i <= text.length; i++) { if (run !== busy) return; q.textContent = text.slice(0, i); await wait(48); }
    await wait(500); if (run !== busy) return;
    a.textContent = b.dataset.a;
  }
  chips.forEach((b) => b.addEventListener("click", () => { touched = true; ask(b); }));
  ask(chips[0]);
  (async () => {
    for (let i = 1; !touched; i = (i + 1) % chips.length) {
      await wait(4200); await until(() => w.ok() || touched); if (touched) break;
      await ask(chips[i]);
    }
  })();
})();

/* ---------- a day: the tabs advance with their progress line; a tap picks one ---------- */
(function dayTabs() {
  const tabs = $$(".day-tabs button"), cards = $$(".dc"), text = $("#dayText"); if (!tabs.length) return;
  const WORDS = [
    "Write everything down in one go. Quado splits it up, reads every date and time, and puts each thing in the right box. A short brief tells you where to start.",
    "Events and timed tasks share one calendar. Ask Quado to plan your day and it fits your tasks into the gaps around your classes and calls.",
    "Hand any note to Quado and it makes the tasks, puts the dates on your calendar, or sums it up in a few lines.",
  ];
  const pick = (k) => {
    tabs.forEach((t, i) => t.setAttribute("aria-selected", String(i === k)));
    cards.forEach((c, i) => c.classList.toggle("on", i === k));
    text.textContent = WORDS[k];
  };
  tabs.forEach((t, i) => {
    t.addEventListener("click", () => pick(i));
    $("i", t).addEventListener("animationend", () => pick((i + 1) % tabs.length));
  });
  pick(0);
})();

/* ---------- notes: the note types itself, its dates light up, then tasks and a summary lift out ---------- */
(function notesDemo() {
  const box = $("#noteDemo"); if (!box) return;
  const lines = $$(".nline", box), pills = $$(".npill", box), side = $(".nside"), w = watcher(box);
  const html = (t) => t.replace(/\|([^|]+)\|/g, "<mark>$1</mark>");
  const plain = (t) => t.replace(/\|/g, "");
  function finished() {
    lines.forEach((l) => { l.innerHTML = html(l.dataset.t); });
    $$("mark", box).forEach((m) => m.classList.add("lit"));
    pills.forEach((p) => p.classList.add("on")); side.classList.add("show", "sum");
  }
  if (!full()) { finished(); return; }
  (async () => {
    for (;;) {
      await until(() => w.ok());
      lines.forEach((l) => { l.textContent = ""; }); pills.forEach((p) => p.classList.remove("on")); side.classList.remove("show", "sum");
      for (const l of lines) {
        const t = plain(l.dataset.t);
        for (let i = 1; i <= t.length; i++) { l.textContent = t.slice(0, i); await wait(26); }
        l.innerHTML = html(l.dataset.t); await wait(180);
      }
      await wait(400); $$("mark", box).forEach((m) => m.classList.add("lit"));
      await wait(900); pills[0].classList.add("on"); side.classList.add("show");
      await wait(1300); pills[1].classList.add("on"); side.classList.add("sum");
      await wait(4200);
      if (!full()) { finished(); return; }
    }
  })();
})();

/* ---------- smooth scrolling, only with motion on and a mouse or trackpad ---------- */
(function smooth() {
  if (!window.Lenis || !matchMedia("(pointer: fine)").matches) return;
  let lenis = null, raf = 0;
  const loop = (t) => { lenis && lenis.raf(t); raf = requestAnimationFrame(loop); };
  function sync() {
    if (full() && !lenis) { lenis = new Lenis({ lerp: 0.085, smoothWheel: true }); raf = requestAnimationFrame(loop); }
    else if (!full() && lenis) { cancelAnimationFrame(raf); lenis.destroy(); lenis = null; }
  }
  document.addEventListener("click", (e) => {
    const a = e.target.closest('a[href^="#"]'); if (!a || !lenis) return;
    const el = document.querySelector(a.getAttribute("href")); if (!el) return;
    e.preventDefault(); lenis.scrollTo(el, { offset: -80, duration: 1.4 });
  });
  new MutationObserver(sync).observe(root, { attributes: true, attributeFilter: ["data-motion"] });
  sync();
})();

/* ---------- the receipt prints as you scroll down to it, line by line; at the end the stamp lands ---------- */
(function receipt() {
  const r = $("#receipt"); if (!r) return;
  const rows = $$("p", r), track = r.parentElement, wide = matchMedia("(min-width: 960px)");
  let shown = 0, raf = 0;
  r.classList.add("grow");
  function showTo(k) {
    k = Math.max(0, Math.min(rows.length, k));
    while (shown < k) rows[shown++].classList.add("on");
    if (shown === rows.length) r.classList.add("stamped");
  }
  function onScroll() {
    raf = 0;
    const box = track.getBoundingClientRect(), span = Math.max(1, box.height - innerHeight * 0.5);
    showTo(Math.ceil(((innerHeight * 0.75 - box.top) / span) * rows.length));
  }
  new IntersectionObserver(([e]) => {
    if (!e.isIntersecting) return;
    if (!full()) { showTo(rows.length); return; }
    if (!wide.matches) {
      // Phones: no long track, so it prints by itself once it's in view.
      (async () => { while (shown < rows.length) { showTo(shown + 1); await wait(170); } })();
    }
  }, { threshold: 0.2 }).observe(r);
  addEventListener("scroll", () => { if (wide.matches && full() && !raf && shown < rows.length) raf = requestAnimationFrame(onScroll); }, { passive: true });
})();
