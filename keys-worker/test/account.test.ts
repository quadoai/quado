// node --test test/ — deleting an account and Google Play purchases, against a real SQLite standing in for D1.
import { test } from "node:test";
import assert from "node:assert/strict";
import { DatabaseSync } from "node:sqlite";
import { execFileSync } from "node:child_process";
import { homedir } from "node:os";
import { join } from "node:path";
import { ACCOUNT_SCHEMA, accountRoute } from "../src/account.ts";
import { playTag, readSub } from "../src/play.ts";

function d1() {
  const db = new DatabaseSync(":memory:");
  const stmt = (sql: string, args: unknown[] = []): any => ({
    bind: (...a: unknown[]) => stmt(sql, a),
    first: async () => db.prepare(sql).get(...(args as any[])) ?? null,
    all: async () => ({ results: db.prepare(sql).all(...(args as any[])) }),
    run: async () => ({ meta: { changes: Number(db.prepare(sql).run(...(args as any[])).changes) } }),
  });
  return { prepare: (sql: string) => stmt(sql), batch: async (list: any[]) => { for (const s of list) await s.run(); }, raw: db };
}

const pkcs8 = Buffer.from(execFileSync("openssl", ["pkcs8", "-topk8", "-nocrypt", "-outform", "DER", "-in", join(homedir(), ".quadrant/licence/sandbox-signing-key.pem")])).toString("base64");

async function fresh() {
  const DB = d1();
  for (const q of ACCOUNT_SCHEMA) await DB.prepare(q).run();
  const objects = new Map<string, string>();
  const SYNC = {
    list: async ({ prefix }: { prefix: string }) => ({ objects: [...objects.keys()].filter((k) => k.startsWith(prefix)).map((key) => ({ key })) }),
    delete: async (k: string) => { objects.delete(k); },
  };
  return { env: { DB, SYNC, SIGNING_KEY: pkcs8, GOOGLE_PLAY_SA: "set" } as any, objects };
}

const A = "AAAAAAAAAAAAAAAAAAAAAA", AUTH = "B".repeat(43), DEV = "devicedevicedevice";
const call = (env: any, path: string, body: unknown, headers: Record<string, string> = {}) =>
  accountRoute(new Request(`https://keys.quadoai.com${path}`, { method: "POST", body: JSON.stringify(body), headers: { "cf-connecting-ip": "1.2.3.4", ...headers } }), env, path);

test("deleting an account removes its rows and sync file, and its devices can't make it again", async () => {
  const { env, objects } = await fresh();
  assert.equal((await call(env, "/v1/lease", { account: A, auth: AUTH, device: DEV }))!.status, 200);
  await env.DB.prepare("INSERT INTO subs (id, account, plan, term, until_day, status, updated_at) VALUES ('x', ?, 'plus', 'month', 99999, 'active', 'now')").bind(A).run();
  await env.DB.prepare("INSERT INTO trials (account, device, day) VALUES (?, ?, 1)").bind(A, DEV).run();
  await env.DB.prepare("INSERT INTO sync_versions (key, etag) VALUES (?, 'e'), ('A_AAAAAAAAAAAAAAAAAAAA/quadrant-sync.json', 'other')").bind(`${A}/quadrant-sync.json`).run();
  objects.set(`${A}/quadrant-sync.json`, "sealed");
  objects.set("someoneelse/quadrant-sync.json", "sealed");

  assert.equal((await call(env, "/v1/account/delete", { account: A, auth: "C".repeat(43) }))!.status, 401, "the wrong auth deletes nothing");
  const r = await call(env, "/v1/account/delete", { account: A, auth: AUTH });
  assert.equal(r!.status, 200);
  for (const t of ["accounts WHERE id", "devices WHERE account", "subs WHERE account", "trials WHERE account"])
    assert.equal((await env.DB.prepare(`SELECT COUNT(*) AS n FROM ${t} = ?`).bind(A).first()).n, 0, t);
  assert.equal((await env.DB.prepare("SELECT COUNT(*) AS n FROM trials WHERE device = ?").bind(DEV).first()).n, 1, "the trial's device hash stays");
  assert.equal((await env.DB.prepare("SELECT COUNT(*) AS n FROM sync_versions").first()).n, 1, "only the other account's version is left");
  assert.deepEqual([...objects.keys()], ["someoneelse/quadrant-sync.json"]);
  assert.equal((await call(env, "/v1/lease", { account: A, auth: AUTH, device: DEV }))!.status, 401, "a linked device can't remake it");
});

test("the delete route answers the website's preflight, and only for quadoai.com", async () => {
  const { env } = await fresh();
  const pre = await accountRoute(new Request("https://keys.quadoai.com/v1/account/delete", { method: "OPTIONS", headers: { origin: "https://quadoai.com" } }), env, "/v1/account/delete");
  assert.equal(pre!.status, 204);
  assert.equal(pre!.headers.get("access-control-allow-origin"), "https://quadoai.com");
  const other = await call(env, "/v1/account/delete", { account: A, auth: AUTH }, { origin: "https://evil.example" });
  assert.equal(other!.headers.get("access-control-allow-origin"), null);
});

const sub = (over: any = {}) => ({
  subscriptionState: "SUBSCRIPTION_STATE_ACTIVE", acknowledgementState: "ACKNOWLEDGEMENT_STATE_PENDING",
  lineItems: [{ productId: "quado_ultra", expiryTime: new Date(Date.now() + 30 * 86_400_000).toISOString(), offerDetails: { basePlanId: "monthly" } }],
  ...over,
});

test("Google's answer reads into a plan, a term and an end day", () => {
  const s = readSub(sub({ externalAccountIdentifiers: { obfuscatedExternalAccountId: "tag" } }))!;
  assert.equal(s.plan, "ultra"); assert.equal(s.term, "month"); assert.equal(s.entitled, true); assert.equal(s.tag, "tag");
  assert.equal(readSub(sub({ subscriptionState: "SUBSCRIPTION_STATE_EXPIRED" }))!.entitled, false);
  assert.equal(readSub(sub({ subscriptionState: "SUBSCRIPTION_STATE_CANCELED" }))!.entitled, true, "a cancelled plan runs to its end");
  assert.equal(readSub(sub({ lineItems: [{ productId: "someone_elses", expiryTime: "2030-01-01T00:00:00Z" }] })), null);
  assert.equal(readSub(sub({ lineItems: [{ productId: "quado_plus", expiryTime: "2030-01-01T00:00:00Z", offerDetails: { basePlanId: "yearly" } }] }))!.term, "year");
});

test("a Play purchase lands on the account that bought it, is acknowledged, and gives a pass", async () => {
  const { env } = await fresh();
  const tag = await playTag(A);
  const token = "tok.".padEnd(60, "x");
  let acked = 0;
  const real = globalThis.fetch;
  globalThis.fetch = (async (url: string, init?: RequestInit) => {
    const u = String(url);
    if (u.includes("oauth2")) return Response.json({ access_token: "t", expires_in: 3600 });
    if (u.endsWith(":acknowledge")) { acked++; return new Response("{}"); }
    if (u.includes("subscriptionsv2")) return Response.json(sub({ externalAccountIdentifiers: { obfuscatedExternalAccountId: tag } }));
    return new Response("", { status: 404 });
  }) as any;
  // accessToken signs a JWT with the service account's key: give it a real throwaway RSA key.
  const pair = await crypto.subtle.generateKey({ name: "RSASSA-PKCS1-v1_5", modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: "SHA-256" }, true, ["sign"]);
  const pem = `-----BEGIN PRIVATE KEY-----\n${Buffer.from(await crypto.subtle.exportKey("pkcs8", pair.privateKey)).toString("base64")}\n-----END PRIVATE KEY-----`;
  env.GOOGLE_PLAY_SA = JSON.stringify({ client_email: "q@x.iam.gserviceaccount.com", private_key: pem });
  try {
    assert.equal((await call(env, "/v1/play", { account: "Z".repeat(22), auth: AUTH, token }))!.status, 403, "another account can't take it");
    const r = await call(env, "/v1/play", { account: A, auth: AUTH, token });
    assert.equal(r!.status, 200);
    assert.equal((await r!.json()).plan, "ultra");
    assert.equal(acked, 1);
    const lease = await (await call(env, "/v1/lease", { account: A, auth: AUTH, device: DEV }))!.json();
    assert.equal(lease.plan, "ultra");
    assert.ok(lease.lease, "a pass for the plan");
  } finally { globalThis.fetch = real; }
});

test("playTag matches the app's Account.playTag (AccountTest shares this value)", async () => {
  assert.equal(await playTag("GaBE-8Xwy6UUnAU0G13U9g"), "sWOVB_G3P9_jJ18aaBmBhx7pkvx3Go_itP-o2T0wApM");
});

test("the delete page works out the app's hashes (AccountTest shares these values)", async () => {
  const { hashes } = await import("../../site/delete.js");
  assert.deepEqual(await hashes("7kxm 2qpa 9rte", "ABCD EFGH 2345"), { account: "GaBE-8Xwy6UUnAU0G13U9g", auth: "vDZ65y9GqGmo3MVaM2V5iFj9FVv1gdx9m83WKqgXq5s" });
  assert.deepEqual(await hashes("7KXM2QPA9RTE", "ABCDEFGH2345", " 4821 "), { account: "ez2X-cpsQpVkhlUA10Ct5A", auth: "XsdHxHcRVNkaOOr86kpq8k0_vPEjkn_uF8Ju4iUu_UY" });
  assert.equal(await hashes("", "x"), null);
});
