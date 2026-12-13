// The page Polar's checkout returns to, dressed like the app's unlock celebration: the mark in its
// ring, "Plus is yours", the key, then what the plan opens up in rows with the four box colours.
// Evergreen day and night, the site's own fonts (served from this Worker so they load same origin).
// No dashes in any words people read (house rule).
import { HIGHLIGHTS } from "./mail.ts";

const FONTS = new Set(["quadrant-regular.woff2", "quadrant-semibold.woff2", "quadrant-bold.woff2", "quadrant-mono.woff2"]);

/** /fonts/<name>: the site's fonts, fetched from quadoai.com and cached at the edge. */
export async function font(name: string): Promise<Response> {
  if (!FONTS.has(name)) return new Response("Not found", { status: 404 });
  const r = await fetch(`https://quadoai.com/fonts/${name}`, { cf: { cacheTtl: 86400, cacheEverything: true } });
  if (!r.ok) return new Response("Not found", { status: 404 });
  return new Response(r.body, { headers: { "content-type": "font/woff2", "cache-control": "public, max-age=604800, immutable" } });
}

export const THANKS = `<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Your Quado key</title><meta name="robots" content="noindex"><link rel="icon" href="https://quadoai.com/favicon.svg">
<meta name="color-scheme" content="light dark">
<link rel="preload" href="/fonts/quadrant-bold.woff2" as="font" type="font/woff2" crossorigin>
<style>
@font-face{font-family:"Grotesk";src:url(/fonts/quadrant-regular.woff2) format("woff2");font-weight:400;font-display:swap}
@font-face{font-family:"Grotesk";src:url(/fonts/quadrant-semibold.woff2) format("woff2");font-weight:600;font-display:swap}
@font-face{font-family:"Grotesk";src:url(/fonts/quadrant-bold.woff2) format("woff2");font-weight:700;font-display:swap}
@font-face{font-family:"Mono";src:url(/fonts/quadrant-mono.woff2) format("woff2");font-weight:400;font-display:swap}
:root{--bg:#f8f5ef;--paper:#fefcf9;--well:#f3efe8;--rule:#ddd9d0;--ink:#0a2021;--soft:#2f4445;--muted:#4e6061;--brand:#00696a;--on:#fff;
 --d1:#E0603F;--d2:#1A93A8;--d3:#C7772A;--d4:#6A8BA0;--danger:#B4412F;--glow:rgba(0,105,106,.18)}
@media (prefers-color-scheme:dark){:root{--bg:#00292b;--paper:#0c3638;--well:#134446;--rule:#1f4a4c;--ink:#f6f3ec;--soft:#d3dfdf;--muted:#c4d4d5;
 --brand:#4bc6d9;--on:#0a2021;--d1:#F99377;--d2:#4BC6D9;--d3:#FFCD9F;--d4:#C6DFEC;--danger:#F99377;--glow:rgba(75,198,217,.22)}}
*{box-sizing:border-box}
body{margin:0;background:var(--bg);color:var(--ink);font:400 16px/1.55 Grotesk,"Helvetica Neue",Arial,sans-serif;min-height:100vh;display:grid;place-items:center;padding:28px 16px}
main{width:min(520px,100%);background:var(--paper);border:1px solid var(--rule);border-radius:28px;padding:34px 30px 30px;text-align:center;
 box-shadow:0 1px 0 rgba(10,32,33,.05),0 24px 50px -28px rgba(10,32,33,.35)}
.mark{width:118px;height:118px;margin:0 auto 22px;border-radius:50%;display:grid;place-items:center;position:relative;
 background:radial-gradient(circle,var(--paper) 58%,transparent 60%),conic-gradient(var(--d1),var(--d2),var(--d3),var(--d4),var(--d1));
 box-shadow:0 0 0 8px var(--glow)}
.mark img{width:66px;height:66px}
.making .mark{animation:breathe 1.6s ease-in-out infinite}
@keyframes breathe{50%{box-shadow:0 0 0 16px transparent;transform:scale(.97)}}
.eyebrow{font:400 11px/1 Mono,ui-monospace,Menlo,monospace;letter-spacing:.14em;text-transform:uppercase;color:var(--brand);margin:0 0 12px}
h1{font-size:30px;line-height:1.1;letter-spacing:-.02em;margin:0 0 10px;font-weight:700}
p{color:var(--soft);margin:0 0 6px}
.key{font:13px/1.55 Mono,ui-monospace,Menlo,monospace;background:var(--well);border-left:3px solid var(--brand);border-radius:12px;padding:14px 16px;
 word-break:break-all;margin:20px 0 14px;text-align:left;color:var(--ink)}
button{font:600 16px Grotesk,"Helvetica Neue",Arial,sans-serif;border:0;border-radius:14px;padding:13px 22px;background:var(--brand);color:var(--on);
 cursor:pointer;width:100%;transition:transform .15s}
button:active{transform:scale(.98)}button:focus-visible{outline:3px solid var(--d2);outline-offset:2px}
.how{margin:18px 0 0;text-align:left}.how b{color:var(--ink)}
.rows{list-style:none;padding:0;margin:22px 0 0;display:grid;gap:8px;text-align:left}
.rows li{background:var(--well);border-radius:12px;padding:11px 14px;display:flex;align-items:center;gap:12px;font-size:14px;
 animation:rise .32s cubic-bezier(.2,.8,.2,1) both}
.rows li i{width:9px;height:9px;border-radius:3px;flex:none}
@keyframes rise{from{opacity:0;transform:translateY(12px)}}
.label{font:400 11px/1 Mono,ui-monospace,Menlo,monospace;letter-spacing:.14em;text-transform:uppercase;color:var(--muted);margin:24px 0 0;text-align:left}
.test{font-size:13px;color:var(--danger);margin-top:14px}
footer{margin-top:22px;font-size:12.5px;color:var(--muted)}footer a{color:var(--brand)}
@media (prefers-reduced-motion:reduce){*{animation:none!important}}
</style></head><body><main id="m" class="making">
<div class="mark"><img src="https://quadoai.com/favicon.svg" alt=""></div>
<p class="eyebrow" id="e">Payment received</p>
<h1 id="h">Making your key</h1>
<p id="p">Your key will appear here in a moment and arrive by email too.</p>
<div id="k" class="key" hidden></div>
<button id="c" hidden>Copy the key</button>
<p id="how" class="how" hidden>In Quado, open <b>Settings → Plan → Enter your key</b> and paste it. Do the same on each phone and computer you use.</p>
<p id="l" class="label" hidden></p>
<ul id="r" class="rows"></ul>
<p id="t" class="test" hidden>This was a test purchase. Test keys do not unlock the app.</p>
<footer>Questions? <a href="mailto:ask@quadoai.com">ask@quadoai.com</a></footer>
</main><script>
const HL=${JSON.stringify(HIGHLIGHTS)};
const $=(i)=>document.getElementById(i);
const id=new URLSearchParams(location.search).get("checkout_id");let tries=0;
async function look(){
  if(!id){$("p").textContent="This page needs the link from your checkout.";$("m").classList.remove("making");return}
  let r;try{r=await fetch("/api/key?checkout_id="+encodeURIComponent(id),{cache:"no-store"})}catch(e){r=null}
  if(r&&r.ok){const d=await r.json();const name=d.plan==="plus"?"Plus":"Ultra";
    $("m").classList.remove("making");
    $("e").textContent="Quado "+name;
    $("h").textContent=name+" is yours";
    $("p").textContent=new URLSearchParams(location.search).get("app")?"Quado unlocks on your devices by itself in a few seconds. You can go back to the app. Your key is below and in your email, just in case.":"It runs until "+d.until+". A copy is on its way to your email.";
    const k=$("k");k.textContent=d.key;k.hidden=false;
    const c=$("c");c.hidden=false;c.onclick=async()=>{try{await navigator.clipboard.writeText(d.key);c.textContent="Copied"}catch(e){getSelection().selectAllChildren(k);c.textContent="Selected, press copy"}};
    $("how").hidden=false;
    const l=$("l");l.textContent="What "+name+" opens up";l.hidden=false;
    (HL[d.plan]||[]).forEach((h,i)=>{const li=document.createElement("li");const dot=document.createElement("i");
      dot.style.background="var(--d"+(i%4+1)+")";li.append(dot,document.createTextNode(h));li.style.animationDelay=(.15+i*.14)+"s";$("r").append(li)});
    if(d.test)$("t").hidden=false;return}
  if(++tries<40)setTimeout(look,1500);else{$("m").classList.remove("making");$("p").textContent="This is taking longer than usual. Your key will arrive by email, or write to ask@quadoai.com."}
}
look();
</script></body></html>`;
