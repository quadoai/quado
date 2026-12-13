#!/usr/bin/env python3
"""Sets up Quado's shop on Polar: the four plans, the order.paid webhook to the key Worker, and one
checkout link per plan. Safe to run again: anything already there (matched by its quado_plan and
quado_term metadata, or the webhook URL) is reused, never duplicated.

    python3 tools/polar-setup.py              # production: ~/.config/quado/polar-production.env
    python3 tools/polar-setup.py --sandbox    # sandbox:    ~/.config/quado/polar-sandbox.env
    add --check to only report what exists and what would be made

The env file holds POLAR_TOKEN=... (an organization access token). Nothing secret is printed. In
production the webhook's signing secret is written into ~/.config/quado/keys-worker-production.json
(mode 600) for `cf deploy --secrets-file`, and site/site.js gets the checkout links."""
import json, os, re, sys, urllib.error, urllib.request

SANDBOX = "--sandbox" in sys.argv
CHECK = "--check" in sys.argv
API = "https://sandbox-api.polar.sh/v1" if SANDBOX else "https://api.polar.sh/v1"
ENV = os.path.expanduser("~/.config/quado/polar-sandbox.env" if SANDBOX else "~/.config/quado/polar-production.env")
SECRETS = os.path.expanduser("~/.config/quado/keys-worker-production.json")
HOOK = "https://keys.quadoai.com/polar/webhook"
THANKS = "https://keys.quadoai.com/thanks?checkout_id={CHECKOUT_ID}"
SITE_JS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "site", "site.js")

# Website prices (Plan.webMonthlyCents / webYearlyCents). Names say Plus and Ultra, never "Quado Plus".
PLANS = [
    # The plans of 2026-11-27: website prices, whole dollars, a third off a year (Plan.kt has the same numbers).
    ("plus", "month", "Plus (monthly)", 500, "Quado Plus, billed monthly. Your key arrives on screen and by email; cancel any time."),
    ("plus", "year", "Plus (yearly)", 4000, "Quado Plus, billed yearly. Your key arrives on screen and by email; cancel any time."),
    ("ultra", "month", "Ultra (monthly)", 700, "Quado Ultra, billed monthly. Your key arrives on screen and by email; cancel any time."),
    ("ultra", "year", "Ultra (yearly)", 5600, "Quado Ultra, billed yearly. Your key arrives on screen and by email; cancel any time."),
]


def token():
    try:
        for line in open(ENV):
            if line.strip().startswith("POLAR_TOKEN="):
                return line.split("=", 1)[1].strip().strip('"').strip("'")
    except FileNotFoundError:
        pass
    sys.exit(f"No POLAR_TOKEN in {ENV}. Make the file (mode 600) with one line: POLAR_TOKEN=<organization access token>")


TOKEN = token()


def call(method, path, body=None):
    req = urllib.request.Request(API + path, method=method, data=None if body is None else json.dumps(body).encode(),
                                 headers={"Authorization": "Bearer " + TOKEN, "Content-Type": "application/json", "Accept": "application/json",
                                          "User-Agent": "quado-setup"})
    try:
        with urllib.request.urlopen(req, timeout=40) as r:
            return json.loads(r.read() or b"{}")
    except urllib.error.HTTPError as e:
        sys.exit(f"{method} {path} failed: {e.code} {e.read().decode()[:400]}")


def items(path):
    out, page = [], 1
    while True:
        d = call("GET", f"{path}{'&' if '?' in path else '?'}limit=100&page={page}")
        out += d.get("items", [])
        if page >= d.get("pagination", {}).get("max_page", 1):
            return out
        page += 1


print("Polar", "SANDBOX" if SANDBOX else "PRODUCTION", "(check only)" if CHECK else "")

# 1. Products
have = {}
for p in items("/products/?is_archived=false"):
    m = p.get("metadata") or {}
    if m.get("quado_plan") and m.get("quado_term"):
        have[(m["quado_plan"], m["quado_term"])] = p
products = {}
for plan, term, name, cents, desc in PLANS:
    p = have.get((plan, term))
    if p:
        price = next((x.get("price_amount") for x in p.get("prices", []) if x.get("amount_type") == "fixed"), None)
        print(f"  product {name}: exists ({p['id'][:8]}…, ${(price or 0) / 100:g})" + ("" if price == cents else f"  NOTE price differs from ${cents / 100:g}"))
        if price != cents and not CHECK:
            # A new price for new buyers; people already subscribed keep the price they signed up at.
            p = call("PATCH", f"/products/{p['id']}", {"prices": [{"amount_type": "fixed", "price_amount": cents, "price_currency": "usd"}]})
            print(f"  product {name}: price set to ${cents / 100:g}")
    elif CHECK:
        print(f"  product {name}: would create at ${cents / 100:g}/{term}")
        continue
    else:
        p = call("POST", "/products/", {"name": name, "description": desc, "recurring_interval": term,
                                        "prices": [{"amount_type": "fixed", "price_amount": cents, "price_currency": "usd"}],
                                        "metadata": {"quado_plan": plan, "quado_term": term}})
        print(f"  product {name}: created ({p['id'][:8]}…)")
    products[(plan, term)] = p

# 1b. The student discount: 40% off a year, for the first year (the key Worker applies it to verified students)
yearly = [products[k]["id"] for k in (("plus", "year"), ("ultra", "year")) if k in products]
disc = next((d for d in items("/discounts/?query=Quado%20student") if d.get("name") == "Quado student"), None)
if disc:
    print("  student discount: exists")
elif CHECK:
    print("  student discount: would create (40% off the yearly plans for 12 months)")
else:
    call("POST", "/discounts/", {"name": "Quado student", "type": "percentage", "basis_points": 4000,
                                 "duration": "repeating", "duration_in_months": 12, "products": yearly})
    print("  student discount: created")

# 2. Webhook to the key Worker
hook = next((h for h in items("/webhooks/endpoints") if h.get("url") == HOOK), None)
if hook:
    print("  webhook: exists, events", hook.get("events"))
    if "order.paid" not in (hook.get("events") or []):
        print("  NOTE the webhook does not send order.paid")
elif CHECK:
    print("  webhook: would create for order.paid")
else:
    hook = call("POST", "/webhooks/endpoints", {"url": HOOK, "format": "raw", "events": ["order.paid"]})
    print("  webhook: created")
if hook and not SANDBOX and not CHECK:
    secret = hook.get("secret") or call("GET", f"/webhooks/endpoints/{hook['id']}").get("secret")
    if secret:
        old = json.load(open(SECRETS)) if os.path.exists(SECRETS) else {}
        old["POLAR_WEBHOOK_SECRET"] = secret
        fd = os.open(SECRETS, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
        with os.fdopen(fd, "w") as f:
            json.dump(old, f)
        print("  webhook secret: saved to", SECRETS)
    else:
        print("  NOTE Polar did not return the webhook secret: copy it from the dashboard into", SECRETS)

# 3. Checkout links, one per plan
links = {}
existing = items("/checkout-links/")
for plan, term, name, _, _ in PLANS:
    p = products.get((plan, term))
    if not p:
        continue
    l = next((c for c in existing if any(x.get("id") == p["id"] for x in c.get("products", []))), None)
    if not l and CHECK:
        print(f"  checkout {name}: would create")
        continue
    if not l:
        l = call("POST", "/checkout-links/", {"payment_processor": "stripe", "products": [p["id"]],
                                              "success_url": THANKS, "allow_discount_codes": True, "label": name})
        print(f"  checkout {name}: created")
    else:
        print(f"  checkout {name}: exists")
    links[(plan, term)] = l.get("url")

# 4. The website's links (production only)
if not SANDBOX and not CHECK and len(links) == 4:
    js = open(SITE_JS).read()
    new = ('checkout: { plus: { month: "%s", year: "%s" }, ultra: { month: "%s", year: "%s" } },'
           % (links[("plus", "month")], links[("plus", "year")], links[("ultra", "month")], links[("ultra", "year")]))
    js2 = re.sub(r"checkout: \{ plus: \{ month: \"[^\"]*\", year: \"[^\"]*\" \}, ultra: \{ month: \"[^\"]*\", year: \"[^\"]*\" \} \},", new, js, count=1)
    if js2 != js:
        open(SITE_JS, "w").write(js2)
        print("  site/site.js: checkout links filled in (deploy the site to go live)")
    else:
        print("  site/site.js: already up to date")
print("done")
