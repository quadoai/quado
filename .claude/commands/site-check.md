---
description: Check quadoai.com (local or live) in light, dark, phone and desktop, with motion on and off
argument-hint: [live]
---
Check the website the way a visitor sees it, and fix what looks wrong before reporting.

1. Serve `site/` with `python3 -m http.server 8765` (or use https://quadoai.com when the argument is `live`).
2. `cd ~/.local/share/shots && node shot.mjs <url> <scratchpad dir>`: desktop and phone, light and dark, motion off.
   Every page must say scrollWidth equal to the viewport and no errors (the analytics CORS line is fine locally).
3. Capture motion on with a short Playwright script (reducedMotion "no-preference"): the hero after 3 s, the stage
   after 9 s, the receipt at three scroll points, the try it box after typing, the Ask Quado panel on a phone.
4. Read every screenshot. Look for overlap, clipped text, empty states, contrast, and anything that contradicts the
   app (iPhone is later, "source available" never "open source", no dashes, no supplier names).
5. Stop the server by its port (never `pkill -f` a pattern that is in your own command), delete the screenshots,
   then deploy with `scripts/deploy.sh --site` only after everything passes.
