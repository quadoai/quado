# quadoai.com: why it looks and works the way it does

Every choice on the site, with the evidence behind it. Update this file when the site changes.
Sources were opened and checked on 2026-11-22.

| Decision | Evidence | Source |
|---|---|---|
| No frameworks, fonts served from quadoai.com, 69 KB page; measured LCP about 1.0 s and CLS 0 on throttled slow 4G with a 4x slower CPU | Google's "good" bars are LCP 2.5 s or less, INP 200 ms or less, CLS 0.1 or less. 0.1 s faster mobile pages lifted retail conversions 8.4% (55 and Deloitte for Google, 37 brands). Vodafone: 31% better LCP, 8% more sales. | web.dev/articles/vitals · web.dev/case-studies/milliseconds-make-millions · web.dev/articles/why-speed-matters |
| The main button names the visitor's device ("Get Quado for Mac" with its logo), that device's card moves first and is marked "Your device", every other device stays one tap away | Hick's law: more choices take longer to decide. In the jam study, 30% bought from 6 choices against 3% from 24. Detection uses Client Hints first (Chrome, Edge), the user agent second (Firefox, Safari), and treats a Mac with touch as an iPad, because iPad Safari reports itself as macOS. | nngroup.com/videos/hicks-law-long-menus · Iyengar and Lepper 2000 · developer.mozilla.org NavigatorUAData/platform · caniuse.com · webkit.org/blog/9674 |
| Show the app itself: a live "Try it" matrix, then a phone that changes screen as you scroll (Talk, Sort, Plan, Do), drawn from the real app's layout | 35% of SaaS sites fail to show their interface well enough. Abstract graphics tested worse than real interface pictures, and moving pictures did as well or better. Video convinces the few who watch it but is rarely watched. Baymard recommends at least 3 interface images on the home page. | baymard.com/blog/highlight-saas-ui |
| Movement is quick and purposeful: 150 to 400 ms for feedback, longer only for big moves; reveal on arrival, confetti only on actions; everything stops for people who ask their device for reduced motion | NN/g: about 100 ms for simple feedback, 200 to 300 ms for larger changes, "at 500 ms animations start to feel like a real drag", and animations that repeat become roadblocks. Material's tokens match. WCAG 2.3.3: motion from interaction must be possible to switch off (dizziness, nausea). `prefers-reduced-motion` works in every current browser. | nngroup.com/articles/animation-duration · nngroup.com/articles/animation-usability · Material motion tokens · w3.org WCAG 2.3.3 · MDN prefers-reduced-motion |
| Lead with privacy, with real numbers and their sources on the page | 81% of Americans worry how companies use their data, and 70% of those who have heard of AI have little or no trust in companies to use it well (Pew 2023, 5,101 adults). 49% of 25 to 34 year olds have switched providers over data policies (Cisco 2024, 12 countries). | pewresearch.org (2023 data privacy report) · newsroom.cisco.com (Consumer Privacy Survey 2024) |
| "Why Quado" is one short table: Quado against "most cloud AI planners", five rows, two columns on phones | NN/g: comparison is one of the most important things people do on the web. Keep tables to 5 items or fewer, show at most 2 at a time on mobile, and content matters more than design. Competitors are described as a category, not named, so every claim stays true. | nngroup.com/articles/comparison-tables |
| Plus is "Our pick" and sits in the middle, dark, between Free and Ultra | Ariely's Economist test: a middle option changed what people chose (16/0/84 with a decoy against 68/32 without). Secondary source; the original article is paywalled. | ribbonfarm.com review of Predictably Irrational |
| Yearly savings shown as a percentage ("save 8%", "save 9%") | The Rule of 100: under $100, a percentage reads bigger than the dollar amount ($3 or $8 here). Opinion from Jonah Berger's site, no study cited. | jonahberger.com |
| Designed phone first: every section checked at 390 px wide, no sideways scroll | 43% of web requests came from mobile devices in 2025, more than half in 117 countries. | blog.cloudflare.com/radar-2025-year-in-review |
| No testimonials, user counts or star ratings until real ones exist | People distrust testimonials on a company's own site. Purchase likelihood peaks at 4.0 to 4.7 stars. Since 21 Oct 2024 the FTC bans fake or AI written reviews and testimonials, with civil penalties. | nngroup.com/articles/trustworthy-design · Spiegel Research Center 2017 · 16 CFR 465 (Federal Register, 22 Aug 2024) |
| Own colour palette: tangerine, lilac, lime and bubblegum on warm paper with aubergine ink | The user found the first palette (red, blue, teal, grey) too close to Google's. The new four keep one colour per box of the matrix and work as fills under dark ink, in light and dark mode. | user request, 2026-11-22 |
| A cool counter tone, Midnight (#0e1730), for the device showcase and privacy bands | Warm and cool contrast makes the warm accents read stronger next to it (simultaneous contrast), and alternating light and dark bands gives the long page a rhythm, so each section reads as a new chapter. Text on Midnight measures 8.5 to 15.9 to 1. | user request, 2026-11-22; contrast measured |
| "Everywhere you are": one frame that turns into a computer window, a phone or a browser, each playing a scene of the app in use; tabs advance by themselves with a progress bar | Real interface beats abstract pictures, and looping animation works like a GIF, which tested as well as images or better (Baymard). The scenes reuse the app's own motion: drag between boxes with a drop outline (note 120), right click "Ask Quado" (185), a tick that waits 650 ms then folds away with Undo (127), the thinking orbit (60), new items that drop in and pulse a ring three times (116). The browser scene is marked "Coming soon" because the extension does not exist yet. | baymard.com/blog/highlight-saas-ui; CLAUDE.md notes |
| Paid plans wear the app's premium glow (four colours turning round the edge every 14 s, halo breathing every 3.2 s) | The same signal the app uses for paid features (note 178), so the site and the app speak one visual language | CLAUDE.md 178 |
| The hero demo's mark spins faster while you type and briefly "thinks" before filing | Mirrors the app's onboarding greeting (note 190): feedback within 100 ms of typing, and a short 380 ms think that stays under the 400 ms NN/g recommend | nngroup.com/articles/animation-duration |
| The rotating "for class / work / the club" word is a coloured sticker with dark text | The pale colours as text measured 2.5 to 1 against the paper; dark text on the colour measures 6.6 to 13 to 1 | WCAG 1.4.3, measured |

## Audit results (2026-11-22)

| | Performance | Accessibility | Best practices | SEO |
|---|---|---|---|---|
| Before, phone (Lighthouse) | 99 | 96 | 96 | 91 |
| After, phone | 98 | **100** | 96 | **100** |
| Before, computer | 100 | 96 | 96 | 91 |
| After, computer | 100 | **100** | 96 | **100** |

- Fixed: low contrast grey labels (3.97 to 1, now 5.3), dimmed story steps and the hero's pale word, links with no address ("On sale soon" now shakes instead), an empty table header, render blocking CSS (now written into the page and minified at build time), plus robots.txt, sitemap.xml, a canonical link and SoftwareApplication structured data.
- axe accessibility checker: 0 violations in light and dark mode (47 rules pass).
- The remaining Best practices point is the analytics script failing to load on the test machine, whose DNS blocks static.cloudflareinsights.com. Visitors on normal connections load it; visitors with tracker blockers simply are not counted.
- Phone LCP 1.9 s and computer 0.5 s against Google's 2.5 s "good" mark; CLS 0 to 0.02 against 0.1.


## How we measure real visitors

The app still sends nothing. The website counts visits with **Cloudflare Web Analytics** (site tag 49c12881d8194cca94e1c1accc6b7708): no cookies, nothing stored on the device, no cross site tracking. It reports page views, visits, referrers, countries, browsers, devices and real visitor Core Web Vitals. The Privacy page has a "This website" section saying exactly this. Dashboard: Cloudflare, Analytics and Logs, Web Analytics, quadoai.com.

- **Lab tests on every change:** `~/.local/share/shots/` has Playwright scripts. `shot.mjs` shoots desktop and phone pages in light and dark and reports script errors and sideways scroll. `view.mjs` shoots chosen sections. `perf.mjs` measures load speed and layout shift on a throttled slow phone.
- **Server side counts after launch:** Cloudflare's dashboard shows visits, countries and which pages are fetched, counted from its own request logs, with no script in the page. Watch Plans and Download visits against checkout starts in Polar.
- **Ask people:** five to ten testers using the site while thinking aloud find most problems (NN/g's usability testing guidance).
