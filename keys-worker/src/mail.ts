// Every email Quado sends shares one layout (2026-12-06, the user liked a dark, centred, illustrated
// newsletter format): Evergreen night page, a card with a picture on top, a bold heading, roomy body
// text, one big raised button, then a footer with the wordmark, the company and its address.
// Email clients drop web fonts and most CSS, so everything is inline on tables; the picture is the
// gem logo. Always dark, the
// same in every client. No dashes in any words people read (house rule). Receipts and invoices come
// from Polar, the merchant of record, in its own template.
import { dayToDate, type Plan, type Term } from "./licence.ts";

const C = {
  page: "#061718", card: "#0b2224", edge: "#16393b", well: "#123234",
  ink: "#f6f3ec", soft: "#d3e0df", muted: "#9fb4b4", brand: "#4bc6d9",
  boxes: ["#F99377", "#4BC6D9", "#FFCD9F", "#C6DFEC"],
  button: "#FF7A45", buttonTop: "#FF9B70", buttonEdge: "#B4502A",
};
/** Where Dubsar LLC receives mail: its registered agent's office (no personal address in any email). */
export const COMPANY = { name: "Dubsar LLC", address: "522 W Riverside Ave Ste N, Spokane, WA 99201" };
/** The social accounts, once they exist: [label, url]. Empty ones are left out of the footer. */
export const SOCIALS: [string, string][] = [];
const SANS = `'Space Grotesk','Grotesk','Helvetica Neue',Helvetica,Arial,sans-serif`;
const MONO = `'Space Mono',ui-monospace,Menlo,Consolas,monospace`;

// The same lines as Plan.highlights in the app (shared/.../data/Plan.kt). Keep them in step.
export const HIGHLIGHTS: Record<Plan, string[]> = {
  plus: ["Promises found in your notes", "Meeting memory and meeting notes", "Big tasks broken into steps", "Every calendar, the app lock and locked notes", "Every PDF tool, the scanner, 5 devices"],
  ultra: ["Plan my day around your events", "Deadlines worked back into steps", "A week check that says when a day is full", "Brain dump, the vault, 10 devices"],
};

export function esc(s: string): string {
  return s.replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]!);
}

/** The picture on top of every email: the gem logo (never the plain four square grid, a house rule), with words if images are off. */
function hero(): string {
  return `<img src="https://quadoai.com/icon-512.png" width="120" height="120" alt="Quado" style="display:block;margin:0 auto;border:0;border-radius:28px;font:700 22px/120px ${SANS};color:${C.ink};text-align:center">`;
}

/** One big raised button, like a key you can press. */
export function button(label: string, href: string): string {
  return `<table role="presentation" cellpadding="0" cellspacing="0" align="center" style="margin:30px auto 8px auto"><tr><td align="center" style="border-radius:999px;background:${C.button};background-image:linear-gradient(180deg,${C.buttonTop} 0%,${C.button} 55%);border-bottom:5px solid ${C.buttonEdge};box-shadow:0 6px 0 #000000">
<a href="${esc(href)}" style="display:inline-block;padding:18px 44px;font:700 20px/1 ${SANS};color:#ffffff;text-decoration:none;letter-spacing:-.01em">${esc(label)}</a></td></tr></table>`;
}

/** A heading and paragraphs inside the card. Paragraphs are already safe HTML (escape anything from outside). */
export function section(heading: string, paragraphs: string[]): string {
  return `<div style="font:700 26px/1.25 ${SANS};color:${C.ink};letter-spacing:-.015em;padding:30px 0 14px 0">${esc(heading)}</div>` +
    paragraphs.map((p) => `<div style="font:400 17px/1.65 ${SANS};color:${C.soft};padding-bottom:14px">${p}</div>`).join("");
}

/**
 * The page every email sits in. [promo] adds Unsubscribe (and View in browser when there is a copy online):
 * required for anything that isn't a receipt or a key.
 */
export function layout(o: { title: string; preheader: string; content: string; promo?: { unsubscribe: string; browser?: string } }): string {
  const socials = SOCIALS.map(([label, url]) => `<a href="${esc(url)}" style="color:${C.muted};text-decoration:none;font:600 13px/1 ${SANS};padding:0 8px">${esc(label)}</a>`).join("");
  const links = o.promo ? [`<a href="${esc(o.promo.unsubscribe)}" style="color:${C.brand};text-decoration:none">Unsubscribe</a>`, o.promo.browser ? `<a href="${esc(o.promo.browser)}" style="color:${C.brand};text-decoration:none">View in browser</a>` : ""].filter(Boolean).join("&nbsp;&nbsp;&nbsp;&nbsp;") : "";
  return `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="color-scheme" content="dark"><meta name="supported-color-schemes" content="dark"><title>${esc(o.title)}</title>
<style>@media (max-width:600px){.q-pad{padding:28px 22px 30px 22px !important}}</style></head>
<body style="margin:0;padding:0;background:${C.page}">
<div style="display:none;max-height:0;overflow:hidden">${esc(o.preheader)}</div>
<table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="background:${C.page}"><tr><td align="center" style="padding:28px 12px 40px 12px">
<table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="max-width:600px">
<tr><td class="q-pad" style="background:${C.card};border:1px solid ${C.edge};border-radius:4px;padding:40px 48px 40px 48px">
<div style="padding:8px 0 4px 0">${hero()}</div>
${o.content}
</td></tr>
<tr><td align="center" style="padding:40px 10px 0 10px">
<div style="font:700 30px/1 ${SANS};color:${C.brand};letter-spacing:-.03em">Quado</div>
${socials ? `<div style="padding-top:18px">${socials}</div>` : ""}
<div style="font:400 15px/1.7 ${SANS};color:${C.muted};padding-top:18px">${esc(COMPANY.name)}<br>${esc(COMPANY.address)}</div>
<div style="font:400 15px/1.7 ${SANS};color:${C.muted};padding-top:10px">Questions? Reply to this email or write to <a href="mailto:ask@quadoai.com" style="color:${C.brand};text-decoration:none">ask@quadoai.com</a></div>
${links ? `<div style="font:500 15px/1 ${SANS};padding-top:18px">${links}</div>` : ""}
</td></tr>
</table></td></tr></table></body></html>`;
}

export function keyEmail(o: { holder: string; plan: Plan; term: Term; key: string; expires: number; renewal: boolean; test: boolean }) {
  const name = o.plan === "plus" ? "Plus" : "Ultra";
  const until = dayToDate(o.expires);
  const first = o.holder.split(" ")[0] || "there";
  const subject = o.renewal ? `Your next Quado ${name} key` : `Your Quado ${name} key`;
  const lead = o.renewal ? `Your Quado ${name} renewed. Here is your key for the next ${o.term}.` : `Thank you for getting Quado ${name}. Here is your key.`;
  const testNote = "This is a test purchase. Test keys do not unlock the app.";

  const text = `Hi ${first},

${lead}

${o.key}

Paste it in Quado: Settings, Plan, Enter your key. Do the same on each phone and computer you use.
It runs until ${until}.${o.renewal ? "" : " When it renews, the next key arrives here by itself."}

${o.renewal ? "" : `What ${name} opens up:\n${HIGHLIGHTS[o.plan].map((h) => `  • ${h}`).join("\n")}\n\n`}Questions? Reply to this email or write to ask@quadoai.com.

Quado
${COMPANY.name}, ${COMPANY.address}${o.test ? `\n\n(${testNote})` : ""}`;

  const list = HIGHLIGHTS[o.plan].map((h, i) => `<tr><td width="22" style="padding:7px 0;vertical-align:top"><div style="width:10px;height:10px;margin-top:7px;border-radius:3px;background:${C.boxes[i % 4]};font-size:0;line-height:0">&nbsp;</div></td>
<td style="padding:7px 0;font:400 17px/1.55 ${SANS};color:${C.soft}">${esc(h)}</td></tr>`).join("");

  const content =
    section(o.renewal ? `Your next ${name} key` : `${name} is yours`, [`Hi ${esc(first)}, ${esc(lead.charAt(0).toLowerCase() + lead.slice(1))}`]) +
    `<div style="font:400 14px/1.6 ${MONO};color:${C.ink};background:${C.well};border-left:3px solid ${C.brand};border-radius:10px;padding:16px 18px;word-break:break-all">${esc(o.key)}</div>` +
    section("How to use it", [
      `Open Quado, then <b style="color:${C.ink}">Settings → Plan → Enter your key</b>. Do the same on each phone and computer you use.`,
      `It runs until <b style="color:${C.ink}">${until}</b>.${o.renewal ? "" : " When it renews, the next key arrives here by itself."} Keep this email: it holds your key.`,
    ]) +
    (o.renewal ? "" : section(`What ${name} opens up`, []) + `<table role="presentation" width="100%" cellpadding="0" cellspacing="0">${list}</table>`) +
    button("Get Quado on every device", "https://quadoai.com/#download") +
    (o.test ? `<div style="font:400 14px/1.5 ${SANS};color:#F99377;padding-top:16px;text-align:center">${testNote}</div>` : "");

  const html = layout({ title: subject, preheader: `Your key runs until ${until}. Paste it in Quado under Settings, Plan.`, content });
  return { subject, text, html };
}

/** A news or offer email in the same layout; always carries Unsubscribe. Nothing sends these yet. */
export function promoEmail(o: { subject: string; preheader: string; heading: string; paragraphs: string[]; button?: { label: string; href: string }; more?: { heading: string; paragraphs: string[] }[]; unsubscribe: string; browser?: string }) {
  const content = section(o.heading, o.paragraphs.map(esc)) +
    (o.more ?? []).map((m) => section(m.heading, m.paragraphs.map(esc))).join("") +
    (o.button ? button(o.button.label, o.button.href) : "");
  const text = [o.heading, ...o.paragraphs, ...(o.more ?? []).flatMap((m) => [m.heading, ...m.paragraphs]), o.button ? `${o.button.label}: ${o.button.href}` : "", `Unsubscribe: ${o.unsubscribe}`, `${COMPANY.name}, ${COMPANY.address}`].filter(Boolean).join("\n\n");
  return { subject: o.subject, text, html: layout({ title: o.subject, preheader: o.preheader, content, promo: { unsubscribe: o.unsubscribe, browser: o.browser } }) };
}
