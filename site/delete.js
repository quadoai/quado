// quadoai.com/delete: works out the same two hashes the app sends (shared/.../core/account/Account.kt and
// core/sync/Identity.kt) and asks the keys Worker to delete the account. The codes never leave the page.
// AccountTest and keys-worker/test/account.test.ts check these against the same values.
export const normalise = (code) => code.toUpperCase().replace(/[^\p{L}\p{Nd}]/gu, "");

export function secret(user, pass, pin = "") {
  const u = normalise(user), p = normalise(pass), n = pin.trim();
  if (!u || !p) return "";
  return n ? `quado-sync|${u}|${p}|pin:${n}` : `quado-sync|${u}|${p}`;
}

const sha = async (text) => new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text)));
const b64 = (bytes) => btoa(String.fromCharCode(...bytes)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");

export async function hashes(user, pass, pin = "") {
  const s = secret(user, pass, pin);
  if (!s) return null;
  return { account: b64((await sha(`quado-account|${s}`)).slice(0, 16)), auth: b64(await sha(`quado-auth|${s}`)) };
}

if (typeof document !== "undefined") {
  const form = document.getElementById("del"), status = document.getElementById("status"), button = form.querySelector("button");
  const value = (id) => document.getElementById(id).value;
  form.addEventListener("submit", async (e) => {
    e.preventDefault();
    const h = await hashes(value("user"), value("pass"), value("pin"));
    if (!h) { status.textContent = "Type your User ID and passcode."; return; }
    if (!confirm("Delete your Quado account? This can't be undone.")) return;
    button.disabled = true;
    status.textContent = "Deleting…";
    try {
      const r = await fetch("https://keys.quadoai.com/v1/account/delete", { method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify(h) });
      status.textContent = r.ok ? "Done. Your account is deleted. Everything on your devices stays on them."
        : r.status === 401 ? "No account matches those codes. Check them, and the sync PIN if you set one."
        : "That didn't work. Try again in a minute, or write to ask@quadoai.com.";
      if (r.ok) form.reset();
    } catch {
      status.textContent = "Couldn't reach Quado's server. Check the internet and try again.";
    } finally { button.disabled = false; }
  });
}
