// Store art for the Quado extension: screenshots, promo tiles, the Edge logo and a short demo video.
//   node extension/store/make.mjs            (writes extension/store/out/)
// The popup and side panel in the pictures are the real src/ pages, answered by mock.js.
// Playwright comes from ~/.local/share/shots (the site's screenshot kit); ffmpeg turns the video into mp4 and gif.
import { createRequire } from "node:module";
import { cpSync, mkdirSync, readFileSync, writeFileSync, rmSync, readdirSync, renameSync, existsSync } from "node:fs";
import { createServer } from "node:http";
import { execFileSync } from "node:child_process";
import { homedir } from "node:os";
import { join, dirname, extname } from "node:path";
import { fileURLToPath } from "node:url";

const require = createRequire(join(homedir(), ".local/share/shots/"));
const { chromium } = require("playwright");
const here = dirname(fileURLToPath(import.meta.url));
const src = join(here, "..", "src");
const build = join(here, "build");
const out = join(here, "out");

// 1. A copy of the extension with mock.js loaded before its own scripts.
rmSync(build, { recursive: true, force: true });
cpSync(src, build, { recursive: true });
cpSync(join(here, "mock.js"), join(build, "mock.js"));
for (const page of ["popup.html", "panel.html"]) {
  const p = join(build, page);
  writeFileSync(p, readFileSync(p, "utf8").replace(/<script src="(popup|panel)\.js"><\/script>/, '<script src="mock.js"></script>\n  <script src="$1.js"></script>'));
}
rmSync(out, { recursive: true, force: true });
mkdirSync(out, { recursive: true });

// Served over loopback: pages opened from files are each their own origin, so the stage couldn't drive the popup.
const types = { ".html": "text/html", ".js": "text/javascript", ".css": "text/css", ".png": "image/png", ".svg": "image/svg+xml", ".woff2": "font/woff2" };
const server = createServer((req, res) => {
  const path = join(here, decodeURIComponent(new URL(req.url, "http://x").pathname));
  if (!path.startsWith(here) || !existsSync(path)) { res.writeHead(404); res.end(); return; }
  res.writeHead(200, { "content-type": types[extname(path)] || "application/octet-stream" });
  res.end(readFileSync(path));
});
await new Promise((r) => server.listen(0, "127.0.0.1", r));
const stage = `http://127.0.0.1:${server.address().port}/stage.html`;
const browser = await chromium.launch();
async function shot(scene, w, h, file, wait = 1400) {
  const page = await browser.newPage({ viewport: { width: w, height: h }, deviceScaleFactor: 1 });
  await page.goto(`${stage}?s=${scene}`);
  await page.waitForTimeout(wait);
  await page.screenshot({ path: join(out, file) });
  await page.close();
  console.log("wrote", file);
}

// 2. Screenshots, 1280 x 800 (Chrome, Edge and Firefox all take this size).
await shot("1", 1280, 800, "1-say-it.png");
await shot("2", 1280, 800, "2-right-click.png");
await shot("3", 1280, 800, "3-side-panel.png");
await shot("4", 1280, 800, "4-reading-list.png");
await shot("5", 1280, 800, "5-private.png");
// 3. Promo art: Chrome's small tile (440 x 280) and marquee (1400 x 560).
await shot("tile", 440, 280, "promo-small-440x280.png");
await shot("marquee", 1400, 560, "promo-marquee-1400x560.png");

// 4. The demo video: typing a line, the answer, then the side panel. Recorded as webm, then mp4 and gif.
{
  const ctx = await browser.newContext({ viewport: { width: 1280, height: 800 }, recordVideo: { dir: out, size: { width: 1280, height: 800 } } });
  const page = await ctx.newPage();
  await page.goto(`${stage}?s=anim`);
  await page.waitForFunction(() => document.title === "done", null, { timeout: 30000 });
  await page.waitForTimeout(3500);
  await ctx.close();
  const webm = readdirSync(out).find((f) => f.endsWith(".webm"));
  renameSync(join(out, webm), join(out, "demo.webm"));
  execFileSync("ffmpeg", ["-y", "-loglevel", "error", "-i", join(out, "demo.webm"), "-c:v", "libx264", "-pix_fmt", "yuv420p", "-movflags", "+faststart", "-crf", "20", join(out, "demo.mp4")]);
  execFileSync("ffmpeg", ["-y", "-loglevel", "error", "-i", join(out, "demo.webm"), "-vf", "fps=15,scale=800:-1:flags=lanczos,split[a][b];[a]palettegen=max_colors=128[p];[b][p]paletteuse=dither=bayer", join(out, "demo.gif")]);
  rmSync(join(out, "demo.webm"));
  console.log("wrote demo.mp4, demo.gif");
}
await browser.close();
server.close();

// 5. The Edge logo (300 x 300) from the site's 512 px icon, which make-gem-logo.py draws.
execFileSync("ffmpeg", ["-y", "-loglevel", "error", "-i", join(here, "..", "..", "site", "icon-512.png"), "-vf", "scale=300:300:flags=lanczos", join(out, "logo-300.png")]);
console.log("wrote logo-300.png");
