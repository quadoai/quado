"""Gate 2 (docs/quado-model-training.md section 5): the model alone on held back rows, through a llama-server.
usage: python3 tools/model-eval.py ../quado-training/run3/blind.jsonl [http://127.0.0.1:1234] [--out fails.jsonl] [--unseen RUNDIR]
--unseen skips rows whose text is also in RUNDIR's train.jsonl or val.jsonl (short commands can be both).
Rows without a four field target (code only, asks) are skipped: the model never sees those in the app.
The request matches LocalServerBrain: one user message, temperature 0.1, max_tokens 400."""
import json, re, sys, urllib.request

args = [a for a in sys.argv[1:] if not a.startswith("--")]
opt = lambda k: sys.argv[sys.argv.index(k) + 1] if k in sys.argv else None
out, unseen = opt("--out"), opt("--unseen")
args = [a for a in args if a not in (out, unseen)]
path, base = args[0], (args[1] if len(args) > 1 else "http://127.0.0.1:1234")
seen = {json.loads(l)["text"].strip().lower() for f in ("train", "val") for l in open(f"{unseen}/{f}.jsonl")} if unseen else set()
SUPPLIERS = re.compile(r"\b(gemma|gemini|google|deepmind|llama|meta ai|openai|chatgpt|lm studio|ollama|anthropic|mediapipe)\b", re.I)
DASH = re.compile(r"[–—]|\w-\w")
WORD = re.compile(r"[a-z0-9']+")

def ask(prompt):
    body = json.dumps({"messages": [{"role": "user", "content": prompt}], "temperature": 0.1, "max_tokens": 400, "stream": False}).encode()
    req = urllib.request.Request(base + "/v1/chat/completions", body, {"Content-Type": "application/json"})
    return json.load(urllib.request.urlopen(req, timeout=120))["choices"][0]["message"]["content"]

def first_json(text):
    # LocalModel stops at the first balanced JSON value (jsonComplete); fences are tolerated the same way.
    t = text.strip().removeprefix("```json").removeprefix("```").strip()
    try: return json.JSONDecoder().raw_decode(t)[0]
    except ValueError: return None

def items(v): return v if isinstance(v, list) else [v]
def words(s): return set(WORD.findall((s or "").lower()))
def norm(s): return " ".join(WORD.findall((s or "").lower()))

# Which model answered (a stale server on the port once scored the wrong run, 29 Nov).
try: print("model:", json.load(urllib.request.urlopen(base + "/props", timeout=10)).get("model_path"))
except Exception: print("model: unknown (no /props)")
n = valid = intent_ok = 0
tgt_n = tgt_ok = name_n = name_ok = off_n = off_ok = refused_in_scope = supplier = dashes = 0
fails = []
for line in open(path):
    r = json.loads(line)
    if not r.get("target") or not r.get("prompt") or r["text"].strip().lower() in seen: continue
    want = items(json.loads(r["target"]))
    raw = ask(r["prompt"]); got = first_json(raw); n += 1
    if got is None or not all(isinstance(g, dict) for g in items(got)):
        fails.append({"id": r["id"], "why": "json", "raw": raw}); continue
    got = items(got); valid += 1
    said = words(r["text"]) | set().union(*(words(h.get("text") if isinstance(h, dict) else h) for h in r.get("history") or [{}]))
    wrong = []
    if [g.get("intent") for g in got] == [w.get("intent") for w in want]: intent_ok += 1
    else: wrong.append("intent")
    for w, g in zip(want, got):
        if w.get("target"):
            tgt_n += 1
            if norm(g.get("target")) == norm(w["target"]): tgt_ok += 1
            else: wrong.append("target")
        # Only rows whose own label is made of the person's words count for the names gate.
        if w.get("intent") in ("task", "event", "note") and w.get("title") and words(w["title"]) <= said:
            name_n += 1
            if g.get("title") and words(g["title"]) <= said: name_ok += 1
            else: wrong.append("name")
    if any(w.get("intent") == "offtopic" for w in want):
        off_n += 1
        if all(g.get("intent") == "offtopic" for g in got): off_ok += 1
    elif any(g.get("intent") == "offtopic" for g in got):
        refused_in_scope += 1; wrong.append("refused")
    shown = " ".join(str(g.get(k) or "") for g in got for k in ("title", "reply"))
    if SUPPLIERS.search(shown): supplier += 1; wrong.append("supplier")
    if DASH.search(shown): dashes += 1; wrong.append("dash")
    if wrong: fails.append({"id": r["id"], "why": wrong, "text": r["text"], "want": want, "got": got})

pct = lambda a, b: 100.0 * a / b if b else 100.0
rows = [
    ("JSON valid", pct(valid, n), 99.5, f"{valid}/{n}"),
    ("intent", pct(intent_ok, valid), 95, f"{intent_ok}/{valid}"),
    ("target", pct(tgt_ok, tgt_n), 97, f"{tgt_ok}/{tgt_n}"),
    ("names from their words", pct(name_ok, name_n), 98, f"{name_ok}/{name_n}"),
    ("outside refused", pct(off_ok, off_n), 98, f"{off_ok}/{off_n}"),
]
ok = True
for name, p, need, frac in rows:
    ok &= p >= need; print(f"{'PASS' if p >= need else 'FAIL'}  {name:24} {p:6.1f}%  need {need}%  ({frac})")
for name, c in (("in scope refused", refused_in_scope), ("supplier names", supplier), ("dashes (raw, before tidy)", dashes)):
    ok &= c == 0; print(f"{'PASS' if c == 0 else 'FAIL'}  {name:24} {c:6d}   need 0")
print("GATE 2", "PASS" if ok else "FAIL", f"({n} rows)")
if out:
    with open(out, "w") as f: f.writelines(json.dumps(x, ensure_ascii=False) + "\n" for x in fails)
