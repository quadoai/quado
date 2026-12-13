// Quado accounts (7.9, 2026-11-27): Signal style, as private as an account can be.
//
// An account is the User ID and sync passcode every device already shares (core/sync/Identity.kt).
// Devices never send either: they send `account`, a hash of the two, and `auth`, a second hash
// that proves they hold them. We keep a hash of `auth`, so even our own database can't sign in.
// What we hold per account: that hash, a random id and last day seen per device, which plans it
// paid for and until when, the sealed sync file (R2, ciphertext only) and nothing else. No names,
// no emails (Polar keeps the receipt email as the seller), no IP addresses, no content.
//
//   POST /v1/lease          {account, auth, device}          → a signed pass (QD1, 14 days) or none
//   POST /v1/checkout       {account, auth, plan, term}      → a Polar checkout tied to the account
//   POST /v1/claim          {account, auth, key}             → attach a key bought on the website
//   POST /v1/rekey          {account, auth, to, toAuth}      → a new passcode keeps the plan
//   POST /v1/restore        {email}                          → a 6 digit code by email, if it bought
//   POST /v1/restore/confirm{email, code, account, auth}     → the purchases join this account
//   GET|PUT|DELETE /v1/sync/<name> x-quado-account/-auth/-if/-device → the sealed sync file (devices per plan)
//   POST /v1/trial          {account, auth, device}          → 14 days of Ultra, once per account and device
//   POST /v1/devices        {account, auth}                  → linked devices (hash, last day, sealed name)
//   POST /v1/devices/unlink {account, auth, device}          → that device gets no pass and can't sync
//   POST /v1/devices/relink {account, auth, device}          → a device linked again (QR or codes) syncs again
//   POST /v1/student        {email}                          → a code to a school address
//   POST /v1/student/confirm{email, code, account, auth}     → 40% off a year, for a year
//   POST|GET /v1/link/<c>/<hello|box>                        → the QR link mailbox (sealed, 15 min)
import { b64url, derToRaw, fromB64, importSigningKey, mint, randomId, TERM_DAYS, type Plan, type Term } from "./licence.ts";
import { layout, section } from "./mail.ts";
import { acknowledge, fetchSub, playTag, type PlayEnv } from "./play.ts";

export interface AccountEnv extends PlayEnv {
  DB: D1Database;
  SYNC?: R2Bucket;
  EMAIL: SendEmail;
  SIGNING_KEY: string;
  POLAR_TOKEN: string;
  MODE: string;
}

export const ACCOUNT_SCHEMA = [
  `CREATE TABLE IF NOT EXISTS accounts (id TEXT PRIMARY KEY, auth_hash TEXT NOT NULL, created_day INTEGER NOT NULL)`,
  `CREATE TABLE IF NOT EXISTS devices (account TEXT NOT NULL, device TEXT NOT NULL, last_day INTEGER NOT NULL, PRIMARY KEY (account, device))`,
  // One row per thing paid for: a Polar subscription, or "order:<id>" for a one time purchase.
  // account is null until the purchase is tied to one (website buyers, before they claim).
  `CREATE TABLE IF NOT EXISTS subs (id TEXT PRIMARY KEY, account TEXT, plan TEXT NOT NULL, term TEXT NOT NULL,
     until_day INTEGER NOT NULL, status TEXT NOT NULL, updated_at TEXT NOT NULL)`,
  `CREATE INDEX IF NOT EXISTS subs_account ON subs (account)`,
  `CREATE TABLE IF NOT EXISTS links (c TEXT NOT NULL, slot TEXT NOT NULL, body TEXT NOT NULL, created INTEGER NOT NULL, PRIMARY KEY (c, slot))`,
  `CREATE TABLE IF NOT EXISTS restores (email_hash TEXT PRIMARY KEY, code_hash TEXT NOT NULL, subs TEXT NOT NULL, tries INTEGER NOT NULL, created INTEGER NOT NULL)`,
  // One free trial per account and per device (2026-11-27): no card, no email, just these hashes.
  `CREATE TABLE IF NOT EXISTS trials (account TEXT PRIMARY KEY, device TEXT NOT NULL, day INTEGER NOT NULL)`,
  `CREATE INDEX IF NOT EXISTS trials_device ON trials (device)`,
  // Students: a code sent to a school address proves it; we keep only that the account is a student, and until when.
  `CREATE TABLE IF NOT EXISTS student_codes (email_hash TEXT PRIMARY KEY, code_hash TEXT NOT NULL, tries INTEGER NOT NULL, created INTEGER NOT NULL)`,
  `CREATE TABLE IF NOT EXISTS students (account TEXT PRIMARY KEY, until_day INTEGER NOT NULL)`,
  // Linked devices (2026-11-28): each device's name sealed with the account's secret (we can't read it),
  // and devices the owner unlinked, which get no pass and can't sync.
  `CREATE TABLE IF NOT EXISTS device_names (account TEXT NOT NULL, device TEXT NOT NULL, sealed TEXT NOT NULL, PRIMARY KEY (account, device))`,
  `CREATE TABLE IF NOT EXISTS unlinked (account TEXT NOT NULL, device TEXT NOT NULL, day INTEGER NOT NULL, PRIMARY KEY (account, device))`,
  // The sync file's current version per account (2026-11-29): the 5 second check reads this row, not R2,
  // so checking costs no R2 operations at all; R2 is touched only when something changed.
  `CREATE TABLE IF NOT EXISTS sync_versions (key TEXT PRIMARY KEY, etag TEXT NOT NULL)`,
  // Per address limits (2026-12-06 audit): a salted hash of the address and the hour, gone after two hours.
  `CREATE TABLE IF NOT EXISTS hits (k TEXT PRIMARY KEY, n INTEGER NOT NULL, hour INTEGER NOT NULL)`,
  // A school address verifies one account at a time (2026-12-06 audit): its hash, whose it is, until when.
  `CREATE TABLE IF NOT EXISTS student_emails (email_hash TEXT PRIMARY KEY, account TEXT NOT NULL, until_day INTEGER NOT NULL)`,
  // Deleted accounts (7.20.1): only the account's hash, for 45 days, so a device still linked can't make
  // it again a few seconds later and upload its sync file anew. Nothing else about it is kept.
  `CREATE TABLE IF NOT EXISTS gone (account TEXT PRIMARY KEY, day INTEGER NOT NULL)`,
];

/** True when this address has done [kind] more than [perHour] times this hour (account creation, trials, codes). */
async function tooMany(env: AccountEnv, req: Request, kind: string, perHour: number): Promise<boolean> {
  const ip = req.headers.get("cf-connecting-ip") ?? "";
  return ip ? limited(env, `${kind}|${ip}`, perHour) : false;
}

/** The same count for any key (an address hash, an email hash). */
async function limited(env: AccountEnv, what: string, perHour: number): Promise<boolean> {
  const hour = Math.floor(Date.now() / 3_600_000);
  const k = await sha(`${env.POLAR_WEBHOOK_SECRET ?? ""}|${what}|${hour}`);
  const row = await env.DB.prepare("INSERT INTO hits (k, n, hour) VALUES (?, 1, ?) ON CONFLICT (k) DO UPDATE SET n = n + 1 RETURNING n").bind(k, hour).first<{ n: number }>();
  if (Math.random() < 0.02) await env.DB.prepare("DELETE FROM hits WHERE hour < ?").bind(hour - 2).run();
  return (row?.n ?? 0) > perHour;
}

/** How long a pass lasts without checking in: offline this long, a device stays on its plan. */
export const LEASE_DAYS = 14;
/** Days after a paid period ends before the plan stops (a late renewal never switches anyone off). */
export const GRACE_DAYS = 3;
/** Devices seen in the last 45 days, like Signal's unlinking, per plan (Plan.devices in the app repeats these). */
export const DEVICES: Record<string, number> = { free: 2, plus: 5, ultra: 10 };
export const MAX_DEVICES = DEVICES.ultra;
/** The free trial: Ultra for this many days, once per account and device. */
export const TRIAL_DAYS = 14;
/** A verified student's discount lasts a year, then they show a school address again. */
const STUDENT_DAYS = 365;
const STUDENT_PERCENT = 40;
const ACTIVE_DAYS = 45;
const LINK_SECONDS = 15 * 60;
/** A restore code, and the throttle row of an address that asked, last this long. */
const RESTORE_SECONDS = 15 * 60;
const RESTORES_PER_MINUTE = 30;
/** One sealed sync file at most this big (a year of heavy use is a few megabytes). */
const MAX_SYNC_BYTES = 25_000_000;

const ID = /^[A-Za-z0-9_-]{22}$/;
const AUTH = /^[A-Za-z0-9_-]{43}$/;
const DEVICE = /^[A-Za-z0-9_-]{8,43}$/;
const TIER_RANK: Record<string, number> = { plus: 1, ultra: 2 };
const TIER: Record<Plan, string> = { plus: "student", ultra: "scholar" };

export const today = () => Math.floor(Date.now() / 86_400_000);

async function sha(text: string): Promise<string> {
  return b64url(new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text))));
}

function json(v: unknown, status = 200): Response {
  return new Response(JSON.stringify(v), { status, headers: { "content-type": "application/json", "cache-control": "no-store" } });
}
const no = (error: string, status = 400) => json({ error }, status);

async function body<T>(req: Request, max = 8192): Promise<T | null> {
  const text = await req.text();
  if (text.length > max) return null;
  try { return JSON.parse(text) as T; } catch { return null; }
}

/** Signs in, or makes the account the first time a device shows up with it. False on a wrong auth. */
async function signIn(env: AccountEnv, account: unknown, auth: unknown, create: boolean | Request = true): Promise<boolean> {
  if (typeof account !== "string" || typeof auth !== "string" || !ID.test(account) || !AUTH.test(auth)) return false;
  const h = await sha(auth);
  const row = await env.DB.prepare("SELECT auth_hash FROM accounts WHERE id = ?").bind(account).first<{ auth_hash: string }>();
  if (row) return row.auth_hash === h;
  if (!create) return false;
  // A deleted account stays deleted: its devices can't bring it back (7.20.1).
  if (await env.DB.prepare("SELECT 1 FROM gone WHERE account = ? AND day >= ?").bind(account, today() - ACTIVE_DAYS).first()) return false;
  // New accounts are free to make, so each address may make only a few an hour (2026-12-06 audit).
  if (create instanceof Request && (await tooMany(env, create, "account", 20))) return false;
  await env.DB.prepare("INSERT OR IGNORE INTO accounts (id, auth_hash, created_day) VALUES (?, ?, ?)").bind(account, h, today()).run();
  return true;
}

/** The best plan an account has paid for that is still running, or null. */
async function bestPlan(env: AccountEnv, account: string): Promise<{ plan: Plan; until: number; trial: boolean } | null> {
  const { results } = await env.DB.prepare("SELECT id, plan, until_day FROM subs WHERE account = ? AND status = 'active' AND until_day + ? >= ?")
    .bind(account, GRACE_DAYS, today()).all<{ id: string; plan: string; until_day: number }>();
  let best: { plan: Plan; until: number; trial: boolean } | null = null;
  for (const r of results) {
    if (!TIER_RANK[r.plan]) continue;
    const trial = r.id.startsWith("trial:");
    // A paid plan always beats the trial, even an Ultra trial over a Plus purchase's end date.
    if (!best || (best.trial && !trial) || (best.trial === trial && (TIER_RANK[r.plan] > TIER_RANK[best.plan] || (r.plan === best.plan && r.until_day > best.until))))
      best = { plan: r.plan as Plan, until: r.until_day, trial };
  }
  return best;
}

/** Seen today, if the plan has room for it (a device already on the account always has). */
async function seeDevice(env: AccountEnv, account: string, device: string, plan: string): Promise<{ ok: boolean; devices: number }> {
  const day = today();
  const count = async () => (await env.DB.prepare("SELECT COUNT(*) AS n FROM devices WHERE account = ? AND last_day >= ?").bind(account, day - ACTIVE_DAYS).first<{ n: number }>())?.n ?? 0;
  // One statement (2026-12-06 audit): a known device is refreshed, a new one goes in only while the
  // plan has room, so five devices checking in at once can't all squeeze past a count read earlier.
  const r = await env.DB.prepare(`INSERT INTO devices (account, device, last_day)
      SELECT ?1, ?2, ?3 WHERE EXISTS (SELECT 1 FROM devices WHERE account = ?1 AND device = ?2 AND last_day >= ?4)
        OR (SELECT COUNT(*) FROM devices WHERE account = ?1 AND last_day >= ?4) < ?5
      ON CONFLICT (account, device) DO UPDATE SET last_day = excluded.last_day`)
    .bind(account, device, day, day - ACTIVE_DAYS, DEVICES[plan] ?? DEVICES.free).run();
  return { ok: (r.meta.changes ?? 0) > 0, devices: await count() };
}

async function isUnlinked(env: AccountEnv, account: string, device: string): Promise<boolean> {
  return !!(await env.DB.prepare("SELECT 1 FROM unlinked WHERE account = ? AND device = ?").bind(account, device).first());
}

/** A device's name, sealed on the device with the account's secret: stored as it comes, never opened here. */
async function keepName(env: AccountEnv, account: string, device: string, sealed: unknown): Promise<void> {
  if (typeof sealed !== "string" || sealed.length > 600 || !/^[A-Za-z0-9_.:-]+$/.test(sealed)) return;
  await env.DB.prepare("INSERT INTO device_names (account, device, sealed) VALUES (?, ?, ?) ON CONFLICT (account, device) DO UPDATE SET sealed = excluded.sealed")
    .bind(account, device, sealed).run();
}

async function isStudent(env: AccountEnv, account: string): Promise<boolean> {
  return !!(await env.DB.prepare("SELECT 1 FROM students WHERE account = ? AND until_day >= ?").bind(account, today()).first());
}

async function lease(req: Request, env: AccountEnv): Promise<Response> {
  const b = await body<{ account?: string; auth?: string; device?: string; name?: string }>(req);
  if (!b || !(await signIn(env, b.account, b.auth, req))) return no("sign in failed", 401);
  const account = b.account!;
  const day = today();
  // Every pass is for a device the plan has room for (2026-12-06 audit: leaving it out skipped the count).
  if (typeof b.device !== "string" || !DEVICE.test(b.device)) return no("which device?");
  if (await isUnlinked(env, account, b.device))
    return json({ lease: null, plan: "free", devices: 0, reason: "unlinked" });
  await refreshPlay(env, account);
  const best = await bestPlan(env, account);
  const plan = best?.plan ?? "free";
  let devices = (await env.DB.prepare("SELECT COUNT(*) AS n FROM devices WHERE account = ? AND last_day >= ?").bind(account, day - ACTIVE_DAYS).first<{ n: number }>())?.n ?? 0;
  if (typeof b.device === "string" && DEVICE.test(b.device)) {
    const seen = await seeDevice(env, account, b.device, plan);
    devices = seen.devices;
    if (!seen.ok) return json({ lease: null, plan, devices, limit: DEVICES[plan], reason: "devices" });
    await keepName(env, account, b.device, b.name);
  }
  const student = await isStudent(env, account);
  const trialUsed = !!(await env.DB.prepare("SELECT 1 FROM trials WHERE account = ?").bind(account).first());
  if (!best) return json({ lease: null, plan: "free", devices, limit: DEVICES.free, student, trialUsed });
  const expires = Math.min(best.until + GRACE_DAYS, day + LEASE_DAYS);
  const payload = `QD1;${TIER[best.plan]};${day};${expires};${randomId()};Quado account`;
  const key = await mint(await importSigningKey(env.SIGNING_KEY), payload);
  return json({ lease: key, plan: best.plan, until: best.until, devices, limit: DEVICES[best.plan], student, trialUsed, trial: best.trial });
}

/* ---------- linked devices ---------- */

/** The account's devices seen in the last 45 days: the hash, the last day and the sealed name. */
async function devicesList(req: Request, env: AccountEnv): Promise<Response> {
  const b = await body<{ account?: string; auth?: string }>(req);
  if (!b || !(await signIn(env, b.account, b.auth, false))) return no("sign in failed", 401);
  const { results } = await env.DB.prepare(`SELECT d.device, d.last_day, n.sealed FROM devices d LEFT JOIN device_names n ON n.account = d.account AND n.device = d.device
      WHERE d.account = ? AND d.last_day >= ? ORDER BY d.last_day DESC`).bind(b.account, today() - ACTIVE_DAYS).all<{ device: string; last_day: number; sealed: string | null }>();
  return json({ devices: results.map((r) => ({ device: r.device, last: r.last_day, name: r.sealed ?? "" })) });
}

/** Unlinks a device: it gets no pass and can't sync, and drops off the list. Changing the passcode locks it out fully. */
async function unlink(req: Request, env: AccountEnv): Promise<Response> {
  const b = await body<{ account?: string; auth?: string; device?: string }>(req);
  if (!b || !(await signIn(env, b.account, b.auth, false))) return no("sign in failed", 401);
  if (typeof b.device !== "string" || !DEVICE.test(b.device)) return no("which device?");
  await env.DB.batch([
    env.DB.prepare("INSERT OR IGNORE INTO unlinked (account, device, day) VALUES (?, ?, ?)").bind(b.account, b.device, today()),
    env.DB.prepare("DELETE FROM devices WHERE account = ? AND device = ?").bind(b.account, b.device),
    env.DB.prepare("DELETE FROM device_names WHERE account = ? AND device = ?").bind(b.account, b.device),
  ]);
  return json({ unlinked: true });
}

/**
 * A device linked again (2026-11-28): the app calls this right after a QR code or typed codes bring
 * it onto the account, so an unlink isn't forever. Before, nothing took a device off the list, and
 * "link it again with a QR code" could never work (the user's computer stayed refused). Unlinking is
 * a request honest copies keep, not a lock: the codes are the lock, and a new passcode changes them.
 */
async function relink(req: Request, env: AccountEnv): Promise<Response> {
  const b = await body<{ account?: string; auth?: string; device?: string }>(req);
  if (!b || !(await signIn(env, b.account, b.auth, false))) return no("sign in failed", 401);
  if (typeof b.device !== "string" || !DEVICE.test(b.device)) return no("which device?");
  await env.DB.prepare("DELETE FROM unlinked WHERE account = ? AND device = ?").bind(b.account, b.device).run();
  return json({ relinked: true });
}

/* ---------- deleting the account (7.20.1, Play's account deletion rule) ---------- */

/**
 * Deletes everything the server keeps for an account: its devices and their sealed names, what it paid
 * for, its trial and student rows, and the sealed sync file. It answers the app (Settings, Sync) and the
 * page quadoai.com/delete, which works the same hashes out in the browser, so the codes never reach us.
 * Kept afterwards: the account's hash in `gone` for 45 days (linked devices can't remake it), and the
 * device hash of a used trial (one free trial per device). A plan bought through Polar or Google Play keeps
 * billing until it is cancelled there; the app and the page say so before the button.
 */
async function deleteAccount(req: Request, env: AccountEnv): Promise<Response> {
  const b = await body<{ account?: string; auth?: string }>(req);
  if (!b || !(await signIn(env, b.account, b.auth, false))) return no("sign in failed", 401);
  const a = b.account!;
  await env.DB.batch([
    env.DB.prepare("DELETE FROM devices WHERE account = ?").bind(a),
    env.DB.prepare("DELETE FROM device_names WHERE account = ?").bind(a),
    env.DB.prepare("DELETE FROM unlinked WHERE account = ?").bind(a),
    env.DB.prepare("DELETE FROM subs WHERE account = ?").bind(a),
    env.DB.prepare("DELETE FROM students WHERE account = ?").bind(a),
    env.DB.prepare("DELETE FROM student_emails WHERE account = ?").bind(a),
    // The trial row loses its account; its device hash stays so a trial can't restart on the same device.
    env.DB.prepare("UPDATE trials SET account = ? WHERE account = ?").bind(`gone:${randomId()}`, a),
    env.DB.prepare("DELETE FROM sync_versions WHERE substr(key, 1, ?) = ?").bind(a.length + 1, `${a}/`),
    env.DB.prepare("DELETE FROM accounts WHERE id = ?").bind(a),
    env.DB.prepare("INSERT OR REPLACE INTO gone (account, day) VALUES (?, ?)").bind(a, today()),
    env.DB.prepare("DELETE FROM gone WHERE day < ?").bind(today() - ACTIVE_DAYS),
  ]);
  if (env.SYNC) {
    const old = await env.SYNC.list({ prefix: `${a}/` });
    for (const o of old.objects) await env.SYNC.delete(o.key);
  }
  return json({ deleted: true });
}

/** The delete page on quadoai.com calls this from the browser: only that origin, only this route. */
function withCors(req: Request, r: Response | null): Response {
  const origin = req.headers.get("origin") ?? "";
  const allowed = origin === "https://quadoai.com" || origin === "https://www.quadoai.com";
  const out = r ?? (req.method === "OPTIONS" ? new Response(null, { status: 204 }) : no("method", 405));
  if (!allowed) return out;
  const h = new Headers(out.headers);
  h.set("access-control-allow-origin", origin);
  h.set("access-control-allow-methods", "POST, OPTIONS");
  h.set("access-control-allow-headers", "content-type");
  h.set("vary", "origin");
  return new Response(out.body, { status: out.status, headers: h });
}

/* ---------- Google Play (7.20.1): the copy from Play buys with Play's checkout ---------- */

const PLAY_TOKEN = /^[A-Za-z0-9._:-]{20,500}$/;

/** Writes what Google said about a Play purchase onto its subs row (`play:<token>`). */
async function keepPlay(env: AccountEnv, account: string, token: string, s: { plan: string; term: string; untilDay: number; entitled: boolean; replaces: string | null }) {
  const now = new Date().toISOString();
  const stmts = [env.DB.prepare(`INSERT INTO subs (id, account, plan, term, until_day, status, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)
      ON CONFLICT (id) DO UPDATE SET plan = excluded.plan, term = excluded.term, until_day = excluded.until_day, status = excluded.status, updated_at = excluded.updated_at`)
    .bind(`play:${token}`, account, s.plan, s.term, s.untilDay, s.entitled ? "active" : "ended", now)];
  // An upgrade or downgrade replaces the old purchase: it stops counting at once.
  if (s.replaces) stmts.push(env.DB.prepare("UPDATE subs SET status = 'replaced', updated_at = ? WHERE id = ? AND account = ?").bind(now, `play:${s.replaces}`, account));
  await env.DB.batch(stmts);
}

/**
 * The app bought a plan through Google Play: we ask Google, check the purchase was made for this
 * account (Play carries [playTag] of it), keep it, and acknowledge it. Answers {plan, until} or why not.
 */
async function playBought(req: Request, env: AccountEnv): Promise<Response> {
  const b = await body<{ account?: string; auth?: string; token?: string }>(req);
  if (!b || !(await signIn(env, b.account, b.auth, req))) return no("sign in failed", 401);
  if (typeof b.token !== "string" || !PLAY_TOKEN.test(b.token)) return no("which purchase?");
  let s;
  try { s = await fetchSub(env, b.token); } catch (e) { console.error("play", String(e)); return no("google play didn't answer", 503); }
  if (!s) return no("not a Quado purchase", 404);
  if (s.tag !== (await playTag(b.account!))) return no("bought for another account", 403);
  // One purchase, one account: a token already kept for another account is never moved.
  const held = await env.DB.prepare("SELECT account FROM subs WHERE id = ?").bind(`play:${b.token}`).first<{ account: string }>();
  if (held && held.account !== b.account) return no("bought for another account", 403);
  await keepPlay(env, b.account!, b.token, s);
  if (!s.acknowledged && s.entitled) {
    try { await acknowledge(env, s.productId, b.token); } catch (e) { console.error("play ack", String(e)); }
  }
  return json({ plan: s.entitled ? s.plan : "free", until: s.untilDay });
}

/**
 * Renewals, cancellations and refunds of Play purchases: on a check in, a Play row near its end or not
 * asked about for three days is asked about again, so a renewal extends it and a refund ends it.
 * shortcut: a refund can take up to three days to stop the plan; add Play's real time notifications (Pub/Sub) when that matters.
 */
async function refreshPlay(env: AccountEnv, account: string): Promise<void> {
  if (!env.GOOGLE_PLAY_SA) return;
  const stale = new Date(Date.now() - 3 * 86_400_000).toISOString();
  const { results } = await env.DB.prepare(`SELECT id FROM subs WHERE account = ? AND substr(id, 1, 5) = 'play:' AND status = 'active'
      AND (until_day <= ? OR updated_at < ?)`).bind(account, today() + 1, stale).all<{ id: string }>();
  for (const r of results.slice(0, 3)) {
    const token = r.id.slice(5);
    try {
      const s = await fetchSub(env, token);
      if (s) await keepPlay(env, account, token, s);
      else await env.DB.prepare("UPDATE subs SET status = 'ended', updated_at = ? WHERE id = ?").bind(new Date().toISOString(), r.id).run();
    } catch (e) { console.error("play refresh", String(e)); }
  }
}

/* ---------- the free trial: 14 days of Ultra, no card, no email ---------- */

async function trial(req: Request, env: AccountEnv): Promise<Response> {
  const b = await body<{ account?: string; auth?: string; device?: string }>(req);
  if (!b || !(await signIn(env, b.account, b.auth, req))) return no("sign in failed", 401);
  if (typeof b.device !== "string" || !DEVICE.test(b.device)) return no("which device?");
  if (await bestPlan(env, b.account!)) return json({ started: false, reason: "paid" });
  // Ids are the client's, so an address may start only a couple an hour (2026-12-06 audit).
  if (await tooMany(env, req, "trial", 2)) return json({ started: false, reason: "used" });
  const day = today();
  // The pass adds GRACE_DAYS to a paid period's end; a trial ends on its fourteenth day exactly.
  const until = day + TRIAL_DAYS - GRACE_DAYS;
  // One statement decides (no check then write race): the row goes in only if neither the account nor the device had one.
  const got = await env.DB.prepare("INSERT INTO trials (account, device, day) SELECT ?1, ?2, ?3 WHERE NOT EXISTS (SELECT 1 FROM trials WHERE account = ?1 OR device = ?2)")
    .bind(b.account, b.device, day).run();
  if (!(got.meta.changes ?? 0)) return json({ started: false, reason: "used" });
  await env.DB.prepare("INSERT OR IGNORE INTO subs (id, account, plan, term, until_day, status, updated_at) VALUES (?, ?, 'ultra', 'month', ?, 'active', ?)")
    .bind(`trial:${b.account}`, b.account, until, new Date().toISOString()).run();
  return json({ started: true, days: TRIAL_DAYS });
}

/* ---------- students: a code sent to a school address ---------- */

/** School and university addresses: .edu, and the academic second levels many countries use (.ac.uk, .edu.au, .ac.jp …). */
const SCHOOL = /@(?:[a-z0-9-]+\.)*(?:edu|edu\.[a-z]{2,3}|ac\.[a-z]{2,3}|k12\.[a-z]{2}\.us)$/i;

async function studentStart(req: Request, env: AccountEnv): Promise<Response> {
  const b = await body<{ email?: string }>(req, 1024);
  const email = String(b?.email ?? "").trim().toLowerCase();
  if (!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email) || email.length > 200) return no("that isn't an email address");
  if (!SCHOOL.test(email)) return json({ sent: false, reason: "school" });
  if (await tooMany(env, req, "student", 6)) return json({ sent: false, reason: "busy" });
  const eh = await sha("quado-student|" + email);
  const now = Math.floor(Date.now() / 1000);
  await env.DB.prepare("DELETE FROM student_codes WHERE created < ?").bind(now - RESTORE_SECONDS).run();
  const recent = await env.DB.prepare("SELECT created FROM student_codes WHERE email_hash = ?").bind(eh).first<{ created: number }>();
  if (recent && now - recent.created < 60) return json({ sent: true });
  // At most four codes an hour for one address, so its five guesses a code can't be farmed (2026-12-06 audit).
  if (await limited(env, "student-email|" + eh, 4)) return json({ sent: true });
  const busy = await env.DB.prepare("SELECT COUNT(*) AS n FROM student_codes WHERE created > ?").bind(now - 60).first<{ n: number }>();
  if ((busy?.n ?? 0) >= RESTORES_PER_MINUTE) return json({ sent: false, reason: "busy" });
  const code = String(100000 + (crypto.getRandomValues(new Uint32Array(1))[0] % 900000));
  await env.DB.prepare("INSERT INTO student_codes (email_hash, code_hash, tries, created) VALUES (?, ?, 0, ?) ON CONFLICT (email_hash) DO UPDATE SET code_hash = excluded.code_hash, tries = 0, created = excluded.created")
    .bind(eh, await sha("quado-code|" + code), now).run();
  await env.EMAIL.send({
    from: { email: "keys@quadoai.com", name: "Quado" }, to: email, replyTo: "ask@quadoai.com",
    subject: `Your Quado student code: ${code}`,
    text: `Your code is ${code}\n\nType it in Quado to get ${STUDENT_PERCENT}% off a year of Plus or Ultra. It works for 15 minutes.\nWe don't keep this address.\n\nQuado`,
    html: layout({
      title: "Your Quado student code", preheader: `Your code is ${code}. It works for 15 minutes.`,
      content: section("Your student code", [`Type it in Quado to get ${STUDENT_PERCENT}% off a year of Plus or Ultra. It works for 15 minutes.`]) +
        `<div style="font:700 34px/1 ui-monospace,Menlo,monospace;letter-spacing:.2em;color:#f6f3ec;background:#123234;border-radius:14px;padding:20px;text-align:center">${code}</div>` +
        section("Didn't ask for this?", ["You can ignore this email. We don't keep this address."]),
    }),
  });
  return json({ sent: true });
}

async function studentConfirm(req: Request, env: AccountEnv): Promise<Response> {
  const b = await body<{ email?: string; code?: string; account?: string; auth?: string }>(req, 2048);
  if (!b || !(await signIn(env, b.account, b.auth, req))) return no("sign in failed", 401);
  const eh = await sha("quado-student|" + String(b.email ?? "").trim().toLowerCase());
  await env.DB.prepare("DELETE FROM student_codes WHERE created < ?").bind(Math.floor(Date.now() / 1000) - RESTORE_SECONDS).run();
  const row = await env.DB.prepare("SELECT code_hash, tries FROM student_codes WHERE email_hash = ?").bind(eh).first<{ code_hash: string; tries: number }>();
  if (!row || row.tries >= 5) return no("that code has run out, ask for a new one", 410);
  if (row.code_hash !== (await sha("quado-code|" + String(b.code ?? "").trim()))) {
    await env.DB.prepare("UPDATE student_codes SET tries = tries + 1 WHERE email_hash = ?").bind(eh).run();
    return no("that code isn't right", 403);
  }
  const until = today() + STUDENT_DAYS;
  // One account per school address while it lasts (2026-12-06 audit: one address verified any number).
  const owner = await env.DB.prepare("SELECT account FROM student_emails WHERE email_hash = ? AND until_day >= ?").bind(eh, today()).first<{ account: string }>();
  if (owner && owner.account !== b.account) return no("that school address is already in use", 409);
  await env.DB.batch([
    env.DB.prepare("DELETE FROM student_codes WHERE email_hash = ?").bind(eh),
    env.DB.prepare("INSERT INTO students (account, until_day) VALUES (?, ?) ON CONFLICT (account) DO UPDATE SET until_day = excluded.until_day").bind(b.account, until),
    env.DB.prepare("INSERT INTO student_emails (email_hash, account, until_day) VALUES (?, ?, ?) ON CONFLICT (email_hash) DO UPDATE SET account = excluded.account, until_day = excluded.until_day").bind(eh, b.account, until),
  ]);
  return json({ student: true, until });
}

/** The Polar discount named "Quado student" (made by tools/polar-setup.py), looked up once an hour. */
let studentDiscount: { at: number; id: string | null } | null = null;
async function studentDiscountId(env: AccountEnv): Promise<string | null> {
  if (!studentDiscount || Date.now() - studentDiscount.at > 3_600_000) {
    const d = await polar(env, "GET", "/discounts/?query=Quado%20student&limit=10").catch(() => null);
    // A failed lookup is tried again in a minute, not kept an hour at full price (2026-12-06 audit).
    if (!d) return studentDiscount?.id ?? null;
    studentDiscount = { at: Date.now(), id: (d.items ?? []).find((x: any) => x.name === "Quado student")?.id ?? null };
  }
  return studentDiscount.id;
}

/* ---------- buying inside the app ---------- */

async function polar(env: AccountEnv, method: string, path: string, payload?: unknown): Promise<any> {
  const r = await fetch("https://api.polar.sh/v1" + path, {
    method,
    headers: { authorization: "Bearer " + env.POLAR_TOKEN, "content-type": "application/json", accept: "application/json", "user-agent": "quado-keys" },
    body: payload === undefined ? undefined : JSON.stringify(payload),
  });
  if (!r.ok) throw new Error(`polar ${method} ${path} ${r.status} ${(await r.text()).slice(0, 200)}`);
  return r.json();
}

let productCache: { at: number; ids: Record<string, string> } | null = null;
async function productId(env: AccountEnv, plan: Plan, term: Term): Promise<string | null> {
  if (!productCache || Date.now() - productCache.at > 3_600_000) {
    const d = await polar(env, "GET", "/products/?is_archived=false&limit=100");
    const ids: Record<string, string> = {};
    for (const p of d.items ?? []) {
      const m = p.metadata ?? {};
      if (m.quado_plan && m.quado_term) ids[`${m.quado_plan}/${m.quado_term}`] = p.id;
    }
    productCache = { at: Date.now(), ids };
  }
  return productCache.ids[`${plan}/${term}`] ?? null;
}

async function checkout(req: Request, env: AccountEnv): Promise<Response> {
  const b = await body<{ account?: string; auth?: string; plan?: string; term?: string }>(req);
  if (!b || !(await signIn(env, b.account, b.auth, req))) return no("sign in failed", 401);
  if ((b.plan !== "plus" && b.plan !== "ultra") || (b.term !== "month" && b.term !== "year")) return no("which plan?");
  const pid = await productId(env, b.plan, b.term);
  if (!pid) return no("that plan isn't on sale", 404);
  const discount = b.term === "year" && (await isStudent(env, b.account!)) ? await studentDiscountId(env) : null;
  const c = await polar(env, "POST", "/checkouts/", {
    products: [pid],
    metadata: { quado_account: b.account },
    success_url: "https://keys.quadoai.com/thanks?checkout_id={CHECKOUT_ID}&app=1",
    allow_discount_codes: !discount,
    ...(discount ? { discount_id: discount } : {}),
  });
  return json({ url: c.url });
}

/** Called by the webhook for every paid order: the purchase's row, tied to an account when it came from the app. */
export async function recordPurchase(env: { DB: D1Database }, o: { id: string; subscription_id?: string | null; metadata?: Record<string, unknown> | null },
  plan: Plan, term: Term, expires: number): Promise<void> {
  const id = o.subscription_id ? o.subscription_id : `order:${o.id}`;
  const fromApp = typeof o.metadata?.quado_account === "string" && ID.test(o.metadata.quado_account as string) ? (o.metadata.quado_account as string) : null;
  await env.DB.prepare(`INSERT INTO subs (id, account, plan, term, until_day, status, updated_at) VALUES (?, ?, ?, ?, ?, 'active', ?)
      ON CONFLICT (id) DO UPDATE SET account = COALESCE(subs.account, excluded.account), plan = excluded.plan, term = excluded.term,
      until_day = MAX(subs.until_day, excluded.until_day), status = 'active', updated_at = excluded.updated_at`)
    .bind(id, fromApp, plan, term, expires, new Date().toISOString()).run();
}

/** Refunds, revoked subscriptions: the plan stops at the next check in. */
export async function revokePurchase(env: { DB: D1Database }, id: string): Promise<void> {
  await env.DB.prepare("UPDATE subs SET status = 'revoked', updated_at = ? WHERE id = ?").bind(new Date().toISOString(), id).run();
}

/* ---------- a key bought on the website joins the account ---------- */

async function claim(req: Request, env: AccountEnv): Promise<Response> {
  const b = await body<{ account?: string; auth?: string; key?: string }>(req);
  if (!b || !(await signIn(env, b.account, b.auth, req))) return no("sign in failed", 401);
  const key = String(b.key ?? "").replace(/\s+/g, "");
  if (!key.startsWith("QD1.")) return no("not a key");
  const row = await env.DB.prepare("SELECT order_id, subscription_id, plan, term, expires_day FROM keys WHERE key = ?").bind(key)
    .first<{ order_id: string; subscription_id: string | null; plan: Plan; term: Term; expires_day: number }>();
  // A key we never sold (a gift or a tester's) stays a plain key on the device.
  if (!row) return json({ claimed: false, reason: "unknown" });
  const id = row.subscription_id ?? `order:${row.order_id}`;
  const sub = await env.DB.prepare("SELECT account, status FROM subs WHERE id = ?").bind(id).first<{ account: string | null; status: string }>();
  if (sub?.status === "revoked") return json({ claimed: false, reason: "revoked" });
  if (sub?.account && sub.account !== b.account) return json({ claimed: false, reason: "elsewhere" });
  if (!sub) {
    const last = await env.DB.prepare("SELECT MAX(expires_day) AS e FROM keys WHERE COALESCE(subscription_id, 'order:' || order_id) = ?").bind(id).first<{ e: number }>();
    await env.DB.prepare("INSERT INTO subs (id, account, plan, term, until_day, status, updated_at) VALUES (?, ?, ?, ?, ?, 'active', ?)")
      .bind(id, b.account, row.plan, row.term, last?.e ?? row.expires_day, new Date().toISOString()).run();
  } else {
    // Only if still unclaimed or already ours (2026-12-06 audit: two claims at once both won).
    const won = await env.DB.prepare("UPDATE subs SET account = ?, updated_at = ? WHERE id = ? AND (account IS NULL OR account = ?)").bind(b.account, new Date().toISOString(), id, b.account).run();
    if (!(won.meta.changes ?? 0)) return json({ claimed: false, reason: "elsewhere" });
  }
  return json({ claimed: true });
}

/* ---------- a new passcode is a new account hash: the plan moves with it ---------- */

async function rekey(req: Request, env: AccountEnv): Promise<Response> {
  const b = await body<{ account?: string; auth?: string; to?: string; toAuth?: string; join?: boolean; device?: string }>(req);
  if (!b || !(await signIn(env, b.account, b.auth, false))) return no("sign in failed", 401);
  if (typeof b.to !== "string" || typeof b.toAuth !== "string" || !ID.test(b.to) || !AUTH.test(b.toAuth)) return no("bad new account");
  if (b.to === b.account) return json({ moved: true });
  // Joining (2026-11-28 review): when other devices still use the account this one leaves, its plan
  // and its file stay with them; only a passcode change, or the last device leaving, moves everything.
  if (b.join && typeof b.device === "string" && DEVICE.test(b.device)) {
    const others = (await env.DB.prepare("SELECT COUNT(*) AS n FROM devices WHERE account = ? AND device != ? AND last_day >= ?")
      .bind(b.account, b.device, today() - ACTIVE_DAYS).first<{ n: number }>())?.n ?? 0;
    if (others > 0) return json({ moved: false, shared: true });
  }
  // The target may exist already: another device's account this one is joining, or the new
  // passcode's account made by a check in that ran first. Only someone holding its codes may move into it.
  const toHash = await sha(b.toAuth);
  const target = await env.DB.prepare("SELECT auth_hash FROM accounts WHERE id = ?").bind(b.to).first<{ auth_hash: string }>();
  if (target && target.auth_hash !== toHash) return no("that account exists", 409);
  await env.DB.batch([
    env.DB.prepare("INSERT OR IGNORE INTO accounts (id, auth_hash, created_day) VALUES (?, ?, ?)").bind(b.to, toHash, today()),
    env.DB.prepare("UPDATE subs SET account = ? WHERE account = ?").bind(b.to, b.account),
    // A student discount and a used trial go with the plan (2026-12-06 audit).
    env.DB.prepare("UPDATE OR IGNORE students SET account = ? WHERE account = ?").bind(b.to, b.account),
    env.DB.prepare("UPDATE student_emails SET account = ? WHERE account = ?").bind(b.to, b.account),
    env.DB.prepare("UPDATE OR IGNORE trials SET account = ? WHERE account = ?").bind(b.to, b.account),
    env.DB.prepare("DELETE FROM devices WHERE account = ?").bind(b.account),
    env.DB.prepare("DELETE FROM device_names WHERE account = ?").bind(b.account),
    // The old account's unlinked list stays behind (2026-11-28): a device joining another account
    // used to carry it in and lock out devices that were never unlinked there.
    env.DB.prepare("DELETE FROM unlinked WHERE account = ?").bind(b.account),
    env.DB.prepare("DELETE FROM accounts WHERE id = ?").bind(b.account),
  ]);
  // The sealed sync file was sealed with the old passcode; the devices write a new one.
  if (env.SYNC) {
    const old = await env.SYNC.list({ prefix: `${b.account}/` });
    for (const o of old.objects) await env.SYNC.delete(o.key);
    // substr, not LIKE: "_" is a wildcard in LIKE and allowed in ids (2026-12-06 audit).
    await env.DB.prepare("DELETE FROM sync_versions WHERE substr(key, 1, ?) = ?").bind(b.account.length + 1, `${b.account}/`).run();
  }
  return json({ moved: true });
}

/* ---------- restore by the receipt's email (every device lost) ---------- */

async function restore(req: Request, env: AccountEnv): Promise<Response> {
  const b = await body<{ email?: string }>(req, 1024);
  const email = String(b?.email ?? "").trim().toLowerCase();
  const answer = json({ sent: true }); // the same answer either way: nobody can test whose email bought
  if (!/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email) || email.length > 200) return answer;
  const eh = await sha("quado-restore|" + email);
  const now = Math.floor(Date.now() / 1000);
  await env.DB.prepare("DELETE FROM restores WHERE created < ?").bind(now - RESTORE_SECONDS).run();
  const recent = await env.DB.prepare("SELECT created FROM restores WHERE email_hash = ?").bind(eh).first<{ created: number }>();
  if (recent && now - recent.created < 60) return answer;
  if ((await tooMany(env, req, "restore", 10)) || (await limited(env, "restore-email|" + eh, 4))) return answer;
  // Every address tried is throttled, bought or not, and the whole door has a cap, so nobody can
  // spend the payment company's rate limit. Rows go after 15 minutes (above).
  const busy = await env.DB.prepare("SELECT COUNT(*) AS n FROM restores WHERE created > ?").bind(now - 60).first<{ n: number }>();
  if ((busy?.n ?? 0) >= RESTORES_PER_MINUTE) return answer;
  await env.DB.prepare("INSERT INTO restores (email_hash, code_hash, subs, tries, created) VALUES (?, '', '[]', 5, ?) ON CONFLICT (email_hash) DO UPDATE SET code_hash = '', subs = '[]', tries = 5, created = excluded.created")
    .bind(eh, now).run();
  const customers = await polar(env, "GET", `/customers/?email=${encodeURIComponent(email)}&limit=10`);
  const ids: string[] = [];
  for (const c of customers.items ?? []) {
    const subs = await polar(env, "GET", `/subscriptions/?customer_id=${c.id}&active=true&limit=20`);
    for (const s of subs.items ?? []) ids.push(s.id);
  }
  if (!ids.length) return answer;
  const code = String(100000 + (crypto.getRandomValues(new Uint32Array(1))[0] % 900000));
  await env.DB.prepare("INSERT INTO restores (email_hash, code_hash, subs, tries, created) VALUES (?, ?, ?, 0, ?) ON CONFLICT (email_hash) DO UPDATE SET code_hash = excluded.code_hash, subs = excluded.subs, tries = 0, created = excluded.created")
    .bind(eh, await sha("quado-code|" + code), JSON.stringify(ids), Math.floor(Date.now() / 1000)).run();
  await env.EMAIL.send({
    from: { email: "keys@quadoai.com", name: "Quado" }, to: email, replyTo: "ask@quadoai.com",
    subject: `Your Quado restore code: ${code}`,
    text: `Your code is ${code}\n\nType it in Quado to bring your plan back. It works for 15 minutes.\nDidn't ask for this? You can ignore this email.\n\nQuado`,
    html: `<div style="font-family:'Space Grotesk',Helvetica,Arial,sans-serif;max-width:480px;margin:0 auto;padding:28px;color:#0a2021;background:#fefcf9;border:1px solid #ddd9d0;border-radius:24px">
<div style="font-size:13px;letter-spacing:.14em;text-transform:uppercase;color:#00696a">Quado</div>
<h1 style="font-size:26px;margin:12px 0">Your restore code</h1>
<div style="font:700 34px/1 ui-monospace,Menlo,monospace;letter-spacing:.2em;background:#f3efe8;border-radius:14px;padding:18px;text-align:center">${code}</div>
<p style="color:#2f4445">Type it in Quado to bring your plan back. It works for 15 minutes.</p>
<p style="color:#4e6061;font-size:13px">Didn't ask for this? You can ignore this email.</p></div>`,
  });
  return answer;
}

async function restoreConfirm(req: Request, env: AccountEnv): Promise<Response> {
  const b = await body<{ email?: string; code?: string; account?: string; auth?: string }>(req, 2048);
  if (!b || !(await signIn(env, b.account, b.auth, req))) return no("sign in failed", 401);
  const eh = await sha("quado-restore|" + String(b.email ?? "").trim().toLowerCase());
  await env.DB.prepare("DELETE FROM restores WHERE created < ?").bind(Math.floor(Date.now() / 1000) - RESTORE_SECONDS).run();
  const row = await env.DB.prepare("SELECT code_hash, subs, tries, created FROM restores WHERE email_hash = ?").bind(eh).first<{ code_hash: string; subs: string; tries: number; created: number }>();
  if (!row || Date.now() / 1000 - row.created > 900 || row.tries >= 5) return no("that code has run out, ask for a new one", 410);
  if (row.code_hash !== (await sha("quado-code|" + String(b.code ?? "").trim()))) {
    await env.DB.prepare("UPDATE restores SET tries = tries + 1 WHERE email_hash = ?").bind(eh).run();
    return no("that code isn't right", 403);
  }
  await env.DB.prepare("DELETE FROM restores WHERE email_hash = ?").bind(eh).run();
  let n = 0;
  for (const id of JSON.parse(row.subs) as string[]) {
    const s = await polar(env, "GET", `/subscriptions/${id}`);
    const m = s.product?.metadata ?? {};
    if ((m.quado_plan !== "plus" && m.quado_plan !== "ultra") || (m.quado_term !== "month" && m.quado_term !== "year")) continue;
    const end = s.current_period_end ? Math.floor(Date.parse(s.current_period_end) / 86_400_000) : today() + TERM_DAYS[m.quado_term as Term];
    await env.DB.prepare(`INSERT INTO subs (id, account, plan, term, until_day, status, updated_at) VALUES (?, ?, ?, ?, ?, 'active', ?)
        ON CONFLICT (id) DO UPDATE SET account = excluded.account, until_day = MAX(subs.until_day, excluded.until_day), updated_at = excluded.updated_at`)
      .bind(id, b.account, m.quado_plan, m.quado_term, end, new Date().toISOString()).run();
    n++;
  }
  return json({ restored: n });
}

/* ---------- the sealed sync file ---------- */

/** The key's public half, worked out from SIGNING_KEY so sandbox and production each check their own keys. */
let verifyKey: Promise<CryptoKey> | null = null;
function publicKey(env: AccountEnv): Promise<CryptoKey> {
  verifyKey ??= (async () => {
    const priv = await crypto.subtle.importKey("pkcs8", fromB64(env.SIGNING_KEY.trim()), { name: "ECDSA", namedCurve: "P-256" }, true, ["sign"]);
    const jwk = await crypto.subtle.exportKey("jwk", priv) as JsonWebKey;
    return crypto.subtle.importKey("jwk", { kty: "EC", crv: "P-256", x: jwk.x, y: jwk.y }, { name: "ECDSA", namedCurve: "P-256" }, false, ["verify"]);
  })();
  return verifyKey;
}

/** True for a Plus or Ultra key we signed that hasn't run out: a gift, a tester's or an old website key. */
export async function keyIsPaid(env: AccountEnv, key: string | null): Promise<boolean> {
  return (await keyPlan(env, key)) !== null;
}

/** The plan of a running Plus or Ultra key we signed, or null. */
export async function keyPlan(env: AccountEnv, key: string | null, account?: string): Promise<Plan | null> {
  if (!key || key.length > 600) return null;
  const [tag, p, s] = key.trim().split(".");
  if (tag !== "QD1" || !p || !s) return null;
  try {
    const payload = fromB64(p);
    const ok = await crypto.subtle.verify({ name: "ECDSA", hash: "SHA-256" }, await publicKey(env), derToRaw(fromB64(s)), payload);
    if (!ok) return null;
    const f = new TextDecoder().decode(payload).split(";");
    const expires = Number(f[3]);
    if (!(f[0] === "QD1" && (f[1] === "student" || f[1] === "scholar") && (expires === 0 || expires + GRACE_DAYS >= today()))) return null;
    // A 14 day account pass is the account's own; borrowed on another account it opens nothing (2026-12-06 audit).
    if (account && f.slice(4).join(";").endsWith("Quado account")) return null;
    // A key we sold and then refunded or revoked opens nothing (a gift or tester's key has no row),
    // and one tied to another account opens nothing here.
    const row = await env.DB.prepare(`SELECT s.status, s.account FROM keys k JOIN subs s ON s.id = COALESCE(k.subscription_id, 'order:' || k.order_id)
        WHERE k.key = ?`).bind(key.trim()).first<{ status: string; account: string | null }>();
    if (row?.status === "revoked") return null;
    if (account && row?.account && row.account !== account) return null;
    return f[1] === "scholar" ? "ultra" : "plus";
  } catch { return null; }
}

/**
 * The sealed sync file (Plus and Ultra). The app seals it with the User ID and passcode before it
 * leaves (AES-GCM, core/data/BackupCrypto), so this is ciphertext we can't open. Versions stop two
 * devices writing at once from losing each other's edits: a write names the version it merged
 * with (`x-quado-if`, "none" for the first), and a 412 sends the device round again.
 */
async function sync(req: Request, env: AccountEnv, name: string): Promise<Response> {
  if (!env.SYNC) return no("sync storage isn't on yet", 503);
  if (!/^[a-z0-9][a-z0-9.-]{0,39}$/.test(name)) return no("bad name");
  const account = req.headers.get("x-quado-account");
  const fresh = { "cache-control": "no-store" };
  if (!(await signIn(env, account, req.headers.get("x-quado-auth"), req.method === "PUT" ? req : false))) {
    // An account the server hasn't met yet simply has no file: the first device's first round reads before it writes.
    const known = ID.test(account ?? "") && (await env.DB.prepare("SELECT 1 FROM accounts WHERE id = ?").bind(account).first());
    if (!known && req.method === "GET") return new Response(null, { status: 404, headers: fresh });
    if (!known && req.method === "DELETE") return new Response(null, { status: 204 });
    return no("sign in failed", 401);
  }
  const key = `${account}/${name}`;
  // An unlinked device reads and removes nothing either (2026-11-28 review: only PUT checked).
  const asking = req.headers.get("x-quado-device");
  if (req.method !== "PUT" && asking && DEVICE.test(asking) && (await isUnlinked(env, account!, asking))) return no("unlinked", 403);
  if (req.method === "GET") {
    // The 30 second check (2026-11-28): the version this device last merged with, and 304 when the
    // file is still that one, so a quiet check costs a head, not a download, a decrypt and a merge.
    const since = req.headers.get("x-quado-since");
    if (since) {
      const row = await env.DB.prepare("SELECT etag FROM sync_versions WHERE key = ?").bind(key).first<{ etag: string }>();
      if (row?.etag === since) return new Response(null, { status: 304, headers: { ...fresh, "x-quado-version": since } });
      if (!row) {
        // A file written before the table: one head, then the row, so the next check is free.
        const h = await env.SYNC.head(key);
        if (h) await env.DB.prepare("INSERT OR REPLACE INTO sync_versions (key, etag) VALUES (?, ?)").bind(key, h.etag).run();
        if (h && h.etag === since) return new Response(null, { status: 304, headers: { ...fresh, "x-quado-version": h.etag } });
      }
    }
    const o = await env.SYNC.get(key);
    return o ? new Response(o.body, { headers: { ...fresh, "content-type": "application/octet-stream", "x-quado-version": o.etag } }) : new Response(null, { status: 404, headers: fresh });
  }
  if (req.method === "DELETE") {
    await env.SYNC.delete(key);
    await env.DB.prepare("DELETE FROM sync_versions WHERE key = ?").bind(key).run();
    return new Response(null, { status: 204 });
  }
  if (req.method === "PUT") {
    // Every plan syncs since 2026-11-27; the device has to fit the plan (Free 2, Plus 5, Ultra 10).
    // A copy from before 7.11 sends no device: it still needs a plan, as it did then.
    const device = req.headers.get("x-quado-device");
    const best = await bestPlan(env, account!);
    const plan = best?.plan ?? (await keyPlan(env, req.headers.get("x-quado-key"), account!)) ?? "free";
    // Every write names its device, so the device limit always counts (2026-12-06 audit).
    if (!device || !DEVICE.test(device)) return no("which device?", 400);
    if (await isUnlinked(env, account!, device)) return no("unlinked", 403);
    const seen = await seeDevice(env, account!, device, plan);
    if (!seen.ok) return no(`devices:${DEVICES[plan]}`, 403);
    if (Number(req.headers.get("content-length") ?? "0") > MAX_SYNC_BYTES) return no("too big", 413);
    const text = await req.text();
    // Bytes, not characters: a non ASCII body is up to three times its length in bytes.
    if (new TextEncoder().encode(text).length > MAX_SYNC_BYTES) return no("too big", 413);
    // Only sealed files are kept: the app always seals with the account's secret first.
    let sealed = false;
    try { sealed = JSON.parse(text)?.encrypted === true; } catch { /* not JSON */ }
    if (!sealed) return no("only sealed files", 422);
    const want = req.headers.get("x-quado-if");
    let put: R2Object | null;
    if (want === "none") {
      if (await env.SYNC.head(key)) return no("changed", 412);
      put = await env.SYNC.put(key, text);
    } else if (want) {
      put = await env.SYNC.put(key, text, { onlyIf: { etagMatches: want } });
    } else {
      put = await env.SYNC.put(key, text);
    }
    if (!put) return no("changed", 412);
    await env.DB.prepare("INSERT OR REPLACE INTO sync_versions (key, etag) VALUES (?, ?)").bind(key, put.etag).run();
    return new Response(null, { status: 204, headers: { "x-quado-version": put.etag } });
  }
  return no("method", 405);
}

/* ---------- the QR link mailbox ---------- */

async function link(req: Request, env: AccountEnv, c: string, slot: string): Promise<Response> {
  if (!ID.test(c) || (slot !== "hello" && slot !== "box")) return no("bad link");
  const now = Math.floor(Date.now() / 1000);
  await env.DB.prepare("DELETE FROM links WHERE created < ?").bind(now - LINK_SECONDS).run();
  if (req.method === "POST") {
    const text = await req.text();
    if (text.length > 4096) return no("too big", 413);
    const r = await env.DB.prepare("INSERT OR IGNORE INTO links (c, slot, body, created) VALUES (?, ?, ?, ?)").bind(c, slot, text, now).run();
    return r.meta.changes ? new Response(null, { status: 204 }) : no("already sent", 409);
  }
  if (req.method === "GET") {
    const row = await env.DB.prepare("SELECT body FROM links WHERE c = ? AND slot = ?").bind(c, slot).first<{ body: string }>();
    if (!row) return new Response(null, { status: 404, headers: { "cache-control": "no-store" } });
    // The sealed account is read once, then gone.
    if (slot === "box") await env.DB.prepare("DELETE FROM links WHERE c = ?").bind(c).run();
    return new Response(row.body, { headers: { "content-type": "application/json", "cache-control": "no-store" } });
  }
  return no("method", 405);
}

/** The /v1 routes, or null when the path isn't one. */
export async function accountRoute(req: Request, env: AccountEnv, path: string): Promise<Response | null> {
  if (req.method === "POST" && path === "/v1/lease") return lease(req, env);
  if (req.method === "POST" && path === "/v1/checkout") return checkout(req, env);
  if (req.method === "POST" && path === "/v1/claim") return claim(req, env);
  if (req.method === "POST" && path === "/v1/rekey") return rekey(req, env);
  if (req.method === "POST" && path === "/v1/restore") return restore(req, env);
  if (req.method === "POST" && path === "/v1/restore/confirm") return restoreConfirm(req, env);
  if (req.method === "POST" && path === "/v1/trial") return trial(req, env);
  if (req.method === "POST" && path === "/v1/devices") return devicesList(req, env);
  if (req.method === "POST" && path === "/v1/devices/unlink") return unlink(req, env);
  if (req.method === "POST" && path === "/v1/devices/relink") return relink(req, env);
  if (req.method === "POST" && path === "/v1/student") return studentStart(req, env);
  if (req.method === "POST" && path === "/v1/student/confirm") return studentConfirm(req, env);
  if (req.method === "POST" && path === "/v1/play") return playBought(req, env);
  if (path === "/v1/account/delete") return withCors(req, req.method === "POST" ? await deleteAccount(req, env) : null);
  let m = path.match(/^\/v1\/sync\/([^/]+)$/);
  if (m) return sync(req, env, m[1]);
  m = path.match(/^\/v1\/link\/([^/]+)\/([^/]+)$/);
  if (m) return link(req, env, m[1], m[2]);
  return null;
}
