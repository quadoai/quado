// keys.quadoai.com
//   POST /polar/webhook   Polar's order.paid → mint a key, record it, email it (Standard Webhooks signature)
//   GET  /thanks          the page Polar's checkout returns to; shows the key as soon as it exists
//   GET  /api/key         ?checkout_id=… → the key for that checkout (JSON), 404 while it is being made
import { keyEmail } from "./mail";
import { ACCOUNT_SCHEMA, accountRoute, recordPurchase, revokePurchase } from "./account.ts";
import { font, THANKS } from "./thanks";
import { dayToDate, holderOf, importSigningKey, mint, payloadOf, randomId, TERM_DAYS, type Plan, type Term } from "./licence";

interface Env {
  DB: D1Database;
  EMAIL: SendEmail;
  SIGNING_KEY: string;
  POLAR_WEBHOOK_SECRET: string;
  POLAR_TOKEN: string;
  SYNC?: R2Bucket;
  MODE: string;
}

// The website's count endpoint (/e) was removed 2026-12-06: nothing sent to it and anyone could inflate it.

const SCHEMA = `CREATE TABLE IF NOT EXISTS keys (
  order_id TEXT PRIMARY KEY,
  checkout_id TEXT,
  subscription_id TEXT,
  billing_reason TEXT,
  email TEXT,
  holder TEXT,
  plan TEXT,
  term TEXT,
  issued_day INTEGER,
  expires_day INTEGER,
  amount_cents INTEGER,
  key TEXT NOT NULL,
  emailed_at TEXT,
  email_error TEXT,
  mode TEXT,
  created_at TEXT NOT NULL
)`;
const INDEX = "CREATE INDEX IF NOT EXISTS keys_checkout ON keys (checkout_id)";

let ready = false;
async function db(env: Env): Promise<D1Database> {
  if (!ready) { await env.DB.batch([SCHEMA, INDEX, ...ACCOUNT_SCHEMA].map((q) => env.DB.prepare(q))); ready = true; }
  return env.DB;
}

export default {
  async fetch(req: Request, env: Env): Promise<Response> {
    const url = new URL(req.url);
    try {
      if (req.method === "POST" && url.pathname === "/polar/webhook") return await webhook(req, env);
      if (req.method === "GET" && url.pathname === "/api/key") return await keyFor(url, env);
      if (url.pathname.startsWith("/v1/")) { await db(env); const r = await accountRoute(req, env, url.pathname); if (r) return r; }
      if (req.method === "GET" && url.pathname === "/thanks") return html(THANKS);
      if (req.method === "GET" && url.pathname.startsWith("/fonts/")) return await font(url.pathname.slice(7));
      if (url.pathname === "/") return Response.redirect("https://quadoai.com/", 302);
      return new Response("Not found", { status: 404 });
    } catch (e) {
      console.error("keys worker", String(e));
      return new Response("Something went wrong", { status: 500 });
    }
  },
} satisfies ExportedHandler<Env>;

/* ---------- Polar webhook (Standard Webhooks) ---------- */

async function verified(req: Request, body: string, secret: string): Promise<boolean> {
  const id = req.headers.get("webhook-id");
  const ts = req.headers.get("webhook-timestamp");
  const sigs = req.headers.get("webhook-signature");
  if (!id || !ts || !sigs) return false;
  if (Math.abs(Date.now() / 1000 - Number(ts)) > 300) return false;
  // Polar hands the secret over as text; its bytes are the HMAC key.
  const raw = secret.startsWith("whsec_") ? Uint8Array.from(atob(secret.slice(6)), (c) => c.charCodeAt(0)) : new TextEncoder().encode(secret);
  const key = await crypto.subtle.importKey("raw", raw, { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const mac = new Uint8Array(await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(`${id}.${ts}.${body}`)));
  const want = btoa(String.fromCharCode(...mac));
  return sigs.split(" ").some((s) => {
    const [v, sig] = s.split(",");
    return v === "v1" && sig !== undefined && timingSafeEqual(sig, want);
  });
}

function timingSafeEqual(a: string, b: string): boolean {
  if (a.length !== b.length) return false;
  let d = 0;
  for (let i = 0; i < a.length; i++) d |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return d === 0;
}

interface PolarOrder {
  id: string;
  checkout_id?: string | null;
  subscription_id?: string | null;
  billing_reason?: string;
  billing_name?: string | null;
  total_amount?: number;
  customer?: { email?: string | null; name?: string | null };
  product?: { name?: string; metadata?: Record<string, string> };
  metadata?: Record<string, unknown> | null;
  status?: string;
  refunded_amount?: number;
}

async function webhook(req: Request, env: Env): Promise<Response> {
  const body = await req.text();
  if (!(await verified(req, body, env.POLAR_WEBHOOK_SECRET))) return new Response("Bad signature", { status: 401 });
  const event = JSON.parse(body) as { type: string; data: PolarOrder };
  // A refund or a revoked subscription stops the plan at each device's next check in (7.9).
  if (event.type === "order.refunded") {
    const o = event.data;
    if (o.status === "refunded" || (o.total_amount !== undefined && (o.refunded_amount ?? 0) >= o.total_amount)) {
      await db(env);
      await revokePurchase(env, o.subscription_id ? o.subscription_id : `order:${o.id}`);
      return new Response("Revoked", { status: 200 });
    }
    return new Response("Partial refund, kept", { status: 200 });
  }
  if (event.type === "subscription.revoked") {
    await db(env);
    await revokePurchase(env, (event.data as unknown as { id: string }).id);
    return new Response("Revoked", { status: 200 });
  }
  if (event.type !== "order.paid") return new Response("Ignored", { status: 202 });
  const o = event.data;
  const plan = o.product?.metadata?.quado_plan as Plan | undefined;
  const term = o.product?.metadata?.quado_term as Term | undefined;
  if ((plan !== "plus" && plan !== "ultra") || (term !== "month" && term !== "year")) {
    console.error("order without a Quado plan", o.id, o.product?.name);
    return new Response("Not a Quado plan", { status: 202 });
  }
  const d = await db(env);
  // An address kept for a resend is never kept past a week (2026-12-06 audit; the terms say we delete it).
  await d.prepare("UPDATE keys SET email = NULL WHERE email IS NOT NULL AND created_at < ?").bind(new Date(Date.now() - 7 * 86_400_000).toISOString()).run();
  const seen = await d.prepare("SELECT key, email, emailed_at, plan, term, expires_day FROM keys WHERE order_id = ?").bind(o.id)
    .first<{ key: string; email: string | null; emailed_at: string | null; plan: Plan; term: Term; expires_day: number }>();
  if (seen) {
    // A delivery that stopped after keeping the key but before the email: Polar's retry sends it now.
    if (seen.email && !seen.emailed_at) await emailOnce(env, d, o.id, seen.email, holderOf(null, seen.email), seen.plan, seen.term, seen.key, seen.expires_day, o.billing_reason === "subscription_cycle");
    return new Response("Already done", { status: 200 });
  }
  const day = Math.floor(Date.now() / 86_400_000);
  await recordPurchase(env, o, plan, term, day + TERM_DAYS[term]);

  const email = o.customer?.email ?? null;
  // The key carries no name (7.9 privacy): every website key says "Quado customer". The buyer's
  // name only greets them in the email and is never stored.
  const greeting = holderOf(o.customer?.name ?? o.billing_name, email);
  const holder = "Quado customer";
  const now = new Date();
  const payload = payloadOf(plan, term, holder, now, randomId());
  const key = await mint(await importSigningKey(env.SIGNING_KEY), payload);
  const issued = Math.floor(now.getTime() / 86_400_000);
  const expires = issued + TERM_DAYS[term];
  const kept = await d.prepare(`INSERT OR IGNORE INTO keys (order_id, checkout_id, subscription_id, billing_reason, email, holder, plan, term,
      issued_day, expires_day, amount_cents, key, mode, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`)
    .bind(o.id, o.checkout_id ?? null, o.subscription_id ?? null, o.billing_reason ?? null, email, holder, plan, term,
      issued, expires, o.total_amount ?? null, key, env.MODE, now.toISOString())
    .run();
  // Two deliveries at once (2026-12-06 audit): only the one whose row went in emails, so a buyer never
  // gets a second key that has no row (it couldn't be claimed or revoked).
  if (!(kept.meta.changes ?? 0)) return new Response("Already done", { status: 200 });
  if (email) await emailOnce(env, d, o.id, email, greeting, plan, term, key, expires, o.billing_reason === "subscription_cycle");
  return new Response("Key made", { status: 200 });
}

/** Sends the key and forgets the address; a failed send keeps it (at most a week) to try again. */
async function emailOnce(env: Env, d: D1Database, orderId: string, email: string, greeting: string, plan: Plan, term: Term, key: string, expires: number, renewal: boolean) {
  try {
    await sendKey(env, email, greeting, plan, term, key, expires, renewal);
    await d.prepare("UPDATE keys SET emailed_at = ?, email = NULL WHERE order_id = ?").bind(new Date().toISOString(), orderId).run();
  } catch (e) {
    await d.prepare("UPDATE keys SET email_error = ? WHERE order_id = ?").bind(String(e).slice(0, 300), orderId).run();
    console.error("email failed", orderId, String(e));
  }
}

/* ---------- email ---------- */

async function sendKey(env: Env, to: string, holder: string, plan: Plan, term: Term, key: string, expires: number, renewal: boolean) {
  const { subject, text, html } = keyEmail({ holder, plan, term, key, expires, renewal, test: env.MODE === "sandbox" });
  await env.EMAIL.send({ from: { email: "keys@quadoai.com", name: "Quado" }, to, replyTo: "ask@quadoai.com", subject, text, html });
}

/* ---------- the thank you page ---------- */

async function keyFor(url: URL, env: Env): Promise<Response> {
  const id = url.searchParams.get("checkout_id") ?? "";
  if (!/^[0-9a-f-]{36}$/i.test(id)) return json({ error: "bad checkout id" }, 400);
  const row = await (await db(env)).prepare("SELECT key, plan, term, expires_day, holder, mode FROM keys WHERE checkout_id = ? ORDER BY created_at LIMIT 1")
    .bind(id).first<{ key: string; plan: string; term: string; expires_day: number; holder: string; mode: string }>();
  if (!row) return json({ pending: true }, 404);
  return json({ key: row.key, plan: row.plan, term: row.term, until: dayToDate(row.expires_day), holder: row.holder, test: row.mode === "sandbox" });
}

function json(v: unknown, status = 200): Response {
  return new Response(JSON.stringify(v), { status, headers: { "content-type": "application/json", "cache-control": "no-store" } });
}
function html(s: string): Response {
  return new Response(s, { headers: { "content-type": "text/html; charset=utf-8", "cache-control": "no-store", "referrer-policy": "no-referrer" } });
}
