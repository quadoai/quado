// Quado keys, made exactly the way tools/mint-licence.sh makes them, so the app's
// Licence.verify (SHA256withECDSA over the payload, DER signature) accepts them unchanged.
//
//   QD1.<base64url(payload)>.<base64url(DER signature)>
//   payload = "QD1;<tier>;<issued day>;<expires day or 0>;<6 hex id>;<holder>"
//
// The tier words inside a key are the old ones and must stay: Plus is "student", Ultra is
// "scholar" (CLAUDE.md 113). Days are whole days since 1970 in UTC. A month runs 33 days and a
// year 372, so a renewal that lands a day or two late never switches anything off.

export type Plan = "plus" | "ultra";
export type Term = "month" | "year";

export const TERM_DAYS: Record<Term, number> = { month: 33, year: 372 };
const TIER: Record<Plan, string> = { plus: "student", ultra: "scholar" };

export function b64url(bytes: Uint8Array): string {
  let s = "";
  for (const b of bytes) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

export function fromB64(text: string): Uint8Array {
  const bin = atob(text.replace(/-/g, "+").replace(/_/g, "/"));
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

/** WebCrypto signs ECDSA as raw r||s; Java's SHA256withECDSA (and openssl) want DER. */
export function rawToDer(raw: Uint8Array): Uint8Array {
  const half = raw.length / 2;
  const int = (b: Uint8Array) => {
    let i = 0;
    while (i < b.length - 1 && b[i] === 0) i++;
    let v = b.slice(i);
    if (v[0] & 0x80) v = Uint8Array.of(0, ...v);
    return Uint8Array.of(0x02, v.length, ...v);
  };
  const r = int(raw.slice(0, half));
  const s = int(raw.slice(half));
  return Uint8Array.of(0x30, r.length + s.length, ...r, ...s);
}

/** DER back to raw r||s, for checking a key's signature with WebCrypto. */
export function derToRaw(der: Uint8Array): Uint8Array {
  if (der[0] !== 0x30) throw new Error("not DER");
  let i = 2;
  const part = () => {
    if (der[i] !== 0x02) throw new Error("not DER");
    const len = der[i + 1];
    let v = der.slice(i + 2, i + 2 + len);
    i += 2 + len;
    while (v.length > 32 && v[0] === 0) v = v.slice(1);
    const out = new Uint8Array(32);
    out.set(v, 32 - v.length);
    return out;
  };
  const r = part();
  const s = part();
  return Uint8Array.of(...r, ...s);
}

/** The holder name as the key carries it: no semicolons (they separate the fields), tidy, short. */
export function holderOf(name: string | null | undefined, email: string | null | undefined): string {
  const fromEmail = (email ?? "").split("@")[0] ?? "";
  const raw = (name && name.trim()) || fromEmail || "Quado customer";
  return raw.replace(/;/g, " ").replace(/[\r\n\t]+/g, " ").replace(/\s+/g, " ").trim().slice(0, 60);
}

export function payloadOf(plan: Plan, term: Term, holder: string, now: Date, id: string): string {
  const issued = Math.floor(now.getTime() / 86_400_000);
  const expires = issued + TERM_DAYS[term];
  return `QD1;${TIER[plan]};${issued};${expires};${id};${holder}`;
}

export function randomId(): string {
  const b = crypto.getRandomValues(new Uint8Array(3));
  return Array.from(b, (x) => x.toString(16).padStart(2, "0")).join("").toUpperCase();
}

export async function importSigningKey(pkcs8Base64: string): Promise<CryptoKey> {
  return crypto.subtle.importKey(
    "pkcs8", fromB64(pkcs8Base64.trim()), { name: "ECDSA", namedCurve: "P-256" }, false, ["sign"],
  );
}

export async function mint(key: CryptoKey, payload: string): Promise<string> {
  const data = new TextEncoder().encode(payload);
  const raw = new Uint8Array(await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, key, data));
  return `QD1.${b64url(data)}.${b64url(rawToDer(raw))}`;
}

/** Days since 1970 back to a readable date, for the email and the thank you page. */
export function dayToDate(day: number): string {
  return new Date(day * 86_400_000).toLocaleDateString("en-US", { year: "numeric", month: "long", day: "numeric", timeZone: "UTC" });
}
