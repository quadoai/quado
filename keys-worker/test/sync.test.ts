// node --test test/ — the sync gate's key check: keys we signed pass, anything altered or run out fails.
import { test } from "node:test";
import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { homedir } from "node:os";
import { join } from "node:path";
import { derToRaw, fromB64, importSigningKey, mint, rawToDer } from "../src/licence.ts";
import { keyIsPaid, today } from "../src/account.ts";

const pkcs8 = Buffer.from(execFileSync("openssl", ["pkcs8", "-topk8", "-nocrypt", "-outform", "DER", "-in", join(homedir(), ".quadrant/licence/sandbox-signing-key.pem")])).toString("base64");
// A stand in for D1: the refunded key's row says revoked, every other key has no row (a gift or tester's).
let revokedKey = "";
const db = { prepare: () => ({ bind: (k: string) => ({ first: async () => (k === revokedKey ? { status: "revoked" } : null) }) }) };
const env = { SIGNING_KEY: pkcs8, DB: db } as any;

test("DER and raw signatures round trip", () => {
  for (let i = 0; i < 200; i++) {
    const raw = crypto.getRandomValues(new Uint8Array(64));
    if (i % 3 === 0) raw.fill(0, 0, 2);
    if (i % 5 === 0) raw[32] |= 0x80;
    assert.deepEqual(derToRaw(rawToDer(raw)), raw);
  }
});

test("only paid keys we signed that are still running open sync", async () => {
  const k = await importSigningKey(pkcs8);
  const d = today();
  assert.equal(await keyIsPaid(env, await mint(k, `QD1;student;${d};${d + 30};ABC123;Tester`)), true);
  assert.equal(await keyIsPaid(env, await mint(k, `QD1;scholar;${d};0;ABC124;Owner`)), true);
  assert.equal(await keyIsPaid(env, await mint(k, `QD1;scholar;${d - 60};${d - 10};ABC125;Old`)), false);
  assert.equal(await keyIsPaid(env, await mint(k, `QD1;free;${d};0;ABC126;Nobody`)), false);
  const good = await mint(k, `QD1;student;${d};${d + 30};ABC127;Tester`);
  const [t, p, s] = good.split(".");
  const forged = Buffer.from(new TextDecoder().decode(fromB64(p)).replace("student", "scholar")).toString("base64url");
  assert.equal(await keyIsPaid(env, `${t}.${forged}.${s}`), false);
  assert.equal(await keyIsPaid(env, null), false);
  revokedKey = good;
  assert.equal(await keyIsPaid(env, good), false, "a refunded key opens nothing");
  revokedKey = "";
  assert.equal(await keyIsPaid(env, "QD1.nonsense"), false);
});
