// node --test test/  — mints a key with the sandbox signing key and checks it the way the app does
// (openssl dgst -sha256 -verify is the same SHA256withECDSA over DER that Licence.verify uses).
import { test } from "node:test";
import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { writeFileSync, mkdtempSync, rmSync } from "node:fs";
import { tmpdir, homedir } from "node:os";
import { join } from "node:path";
import { fromB64, holderOf, importSigningKey, mint, payloadOf } from "../src/licence.ts";

const DIR = join(homedir(), ".quadrant/licence");

test("a minted key verifies against the public key, in the mint script's format", async () => {
  const pkcs8 = execFileSync("openssl", ["pkcs8", "-topk8", "-nocrypt", "-outform", "DER", "-in", join(DIR, "sandbox-signing-key.pem")]);
  const key = await importSigningKey(Buffer.from(pkcs8).toString("base64"));
  const payload = payloadOf("ultra", "year", holderOf("Ada; Lovelace", null), new Date("2026-11-22T12:00:00Z"), "ABC123");
  assert.equal(payload, "QD1;scholar;20779;21151;ABC123;Ada Lovelace");
  for (let i = 0; i < 25; i++) {
    const k = await mint(key, payload);
    const [tag, p, s] = k.split(".");
    assert.equal(tag, "QD1");
    assert.equal(new TextDecoder().decode(fromB64(p)), payload);
    const tmp = mkdtempSync(join(tmpdir(), "qk-"));
    writeFileSync(join(tmp, "p"), payload); writeFileSync(join(tmp, "s"), fromB64(s));
    const out = execFileSync("openssl", ["dgst", "-sha256", "-verify", join(DIR, "sandbox-public.pem"), "-signature", join(tmp, "s"), join(tmp, "p")]).toString();
    rmSync(tmp, { recursive: true });
    assert.match(out, /Verified OK/);
  }
});

test("holder names", () => {
  assert.equal(holderOf("", "sam.lee@example.com"), "sam.lee");
  assert.equal(holderOf(null, null), "Quado customer");
  assert.equal(holderOf("  Jo \n Park ", null), "Jo Park");
});
