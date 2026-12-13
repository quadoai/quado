// Google Play subscriptions (7.20.1). A copy installed from Play buys with Play's own checkout; the
// app hands us the purchase token and we ask Google what it is (Play Developer API, subscriptionsv2)
// before the plan goes on the account. Google signs in with a service account (secret GOOGLE_PLAY_SA,
// its JSON key). The token is all we keep: no name, no email, no Google account.
import { b64url, type Plan, type Term } from "./licence.ts";

export interface PlayEnv { GOOGLE_PLAY_SA?: string }

export const PACKAGE = "com.quado.app";
/** Play's product ids, one subscription per plan, with base plans "monthly" and "yearly". */
export const PRODUCTS: Record<string, Plan> = { quado_plus: "plus", quado_ultra: "ultra" };
const API = `https://androidpublisher.googleapis.com/androidpublisher/v3/applications/${PACKAGE}/purchases`;
/** States in which the person still has what they paid for (a cancelled plan runs to its end). */
const ENTITLED = new Set(["SUBSCRIPTION_STATE_ACTIVE", "SUBSCRIPTION_STATE_CANCELED", "SUBSCRIPTION_STATE_IN_GRACE_PERIOD"]);

export interface PlaySub {
  plan: Plan;
  term: Term;
  untilDay: number;
  entitled: boolean;
  /** The obfuscated account id the app set on the purchase: [playTag] of the account that bought it. */
  tag: string;
  acknowledged: boolean;
  /** The purchase this one replaced (an upgrade, downgrade or resubscribe), if any. */
  replaces: string | null;
  productId: string;
}

/**
 * What the app puts in Play's obfuscated account id: a hash of the account, so Google never holds the
 * id our server knows the account by. 43 characters (Play allows 64).
 */
export async function playTag(account: string): Promise<string> {
  return b64url(new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(`quado-play|${account}`))));
}

let cached: { token: string; until: number } | null = null;

function pemToDer(pem: string): Uint8Array {
  const b = atob(pem.replace(/-----[^-]+-----/g, "").replace(/\s+/g, ""));
  return Uint8Array.from(b, (c) => c.charCodeAt(0));
}

const enc = (o: unknown) => b64url(new TextEncoder().encode(JSON.stringify(o)));

/** An OAuth access token for the Play Developer API, from the service account's key (cached for its hour). */
async function accessToken(env: PlayEnv): Promise<string> {
  if (cached && cached.until > Date.now() + 60_000) return cached.token;
  if (!env.GOOGLE_PLAY_SA) throw new Error("GOOGLE_PLAY_SA is not set");
  const sa = JSON.parse(env.GOOGLE_PLAY_SA) as { client_email: string; private_key: string };
  const now = Math.floor(Date.now() / 1000);
  const unsigned = `${enc({ alg: "RS256", typ: "JWT" })}.${enc({
    iss: sa.client_email, scope: "https://www.googleapis.com/auth/androidpublisher",
    aud: "https://oauth2.googleapis.com/token", iat: now, exp: now + 3600,
  })}`;
  const key = await crypto.subtle.importKey("pkcs8", pemToDer(sa.private_key), { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
  const sig = new Uint8Array(await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(unsigned)));
  const r = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST", headers: { "content-type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion: `${unsigned}.${b64url(sig)}` }),
  });
  if (!r.ok) throw new Error(`google token ${r.status}`);
  const j = (await r.json()) as { access_token: string; expires_in: number };
  cached = { token: j.access_token, until: Date.now() + j.expires_in * 1000 };
  return j.access_token;
}

/** Reads Google's answer for a subscription purchase (a pure function, so the tests can feed it). */
export function readSub(j: any): PlaySub | null {
  const item = (j?.lineItems ?? []).find((l: any) => PRODUCTS[l?.productId]);
  if (!item) return null;
  const expiry = Date.parse(item.expiryTime ?? "");
  if (!Number.isFinite(expiry)) return null;
  return {
    plan: PRODUCTS[item.productId],
    term: String(item.offerDetails?.basePlanId ?? "").startsWith("year") ? "year" : "month",
    untilDay: Math.floor(expiry / 86_400_000),
    entitled: ENTITLED.has(j.subscriptionState) && expiry > Date.now(),
    tag: String(j.externalAccountIdentifiers?.obfuscatedExternalAccountId ?? ""),
    acknowledged: j.acknowledgementState === "ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED",
    replaces: typeof j.linkedPurchaseToken === "string" && j.linkedPurchaseToken ? j.linkedPurchaseToken : null,
    productId: item.productId,
  };
}

/** What Google says the purchase [token] is, or null when it isn't one of ours. Throws when Google can't be asked. */
export async function fetchSub(env: PlayEnv, token: string): Promise<PlaySub | null> {
  const r = await fetch(`${API}/subscriptionsv2/tokens/${encodeURIComponent(token)}`, { headers: { authorization: `Bearer ${await accessToken(env)}` } });
  if (r.status === 404 || r.status === 410 || r.status === 400) return null;
  if (!r.ok) throw new Error(`google subscriptionsv2 ${r.status}`);
  return readSub(await r.json());
}

/** Acknowledges the purchase; Play refunds one left unacknowledged for three days. */
export async function acknowledge(env: PlayEnv, productId: string, token: string): Promise<void> {
  const r = await fetch(`${API}/subscriptions/${productId}/tokens/${encodeURIComponent(token)}:acknowledge`, {
    method: "POST", headers: { authorization: `Bearer ${await accessToken(env)}`, "content-type": "application/json" }, body: "{}",
  });
  if (!r.ok && r.status !== 409) throw new Error(`google acknowledge ${r.status}`);
}
