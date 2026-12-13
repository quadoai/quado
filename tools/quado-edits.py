#!/usr/bin/env python3
"""Generates tools/quado-edits.txt: thousands of follow-up edit conversations for tools/quado-talk.kt.

7.6.3, the user: Quado didn't change "Yea"'s duration after "Change the duration to 5 hours", and
"@Yea change the duration of the task" made a new task. Every conversation here points Quado at
one thing of the sample world (handed over with Ask Quado, picked with @, just made, or named) and
asks for one change in one of many phrasings; the check is that exactly that change happens and
nothing new is made. Run:

    python3 tools/quado-edits.py            # writes tools/quado-edits.txt
    cp tools/quado-talk.kt desktopApp/src/main/kotlin/com/quadrant/desktop/Probe.kt
    TALK=$PWD/tools/quado-edits.txt ./gradlew :desktopApp:probe -q
    rm desktopApp/src/main/kotlin/com/quadrant/desktop/Probe.kt

The sample world is quado-talk.kt's. Seeded, so the file is the same every time.
"""
import random, re
import datetime

R = random.Random(763)
TODAY = datetime.date.today().strftime("%A")

TASKS = [("t-essay", "Hand in the essay"), ("t-mom", "Call mom"), ("t-flights", "Book flights to Denver"), ("t-taxes", "File taxes")]
EVENTS = [("e-dentist", "Dentist"), ("e-gym", "Gym"), ("e-lunch", "Lunch with Sam")]
NOTES = [("n-groceries", "Groceries"), ("n-trip", "Trip ideas")]

DAYS = [("Friday", "{fri}"), ("Monday", "{mon}"), ("tomorrow", "{+1}"), ("Wednesday", "{wed}"), ("Thursday", "{thu}")]
TIMES = [("3pm", "15:00"), ("9am", "09:00"), ("5:30pm", "17:30"), ("noon", "12:00"), ("11am", "11:00")]
HOURS = [("2 hours", 120), ("5 hours", 300), ("3 hours", 180), ("an hour", 60), ("90 minutes", 90), ("45 minutes", 45), ("4 hours", 240)]
REMS = [("30 minutes", 30), ("an hour", 60), ("2 hours", 120), ("10 minutes", 10), ("a day", 1440)]
# Said colour → the key Quado stores (red is Coral, and so on).
COLOURS = [("red", "coral"), ("blue", "ocean"), ("green", "sage"), ("purple", "plum"), ("orange", "tangerine")]

def day_tag(name, tag):
    # A weekday said on that same weekday may be today or a week on; either is a fair reading.
    return f"({{today}}|{tag})" if name == TODAY else tag

# What each thing already is, so no edit asks for what's already there.
D = datetime.date.today()
NOW = {
    "t-essay": {"box": "do", "due": str(D + datetime.timedelta(2)), "time": "17:00", "len": "0"},
    "t-mom": {"box": "schedule", "len": "0"},
    "t-flights": {"box": "schedule", "due": str(D + datetime.timedelta(10)), "len": "0"},
    "t-taxes": {"box": "do", "due": str(D + datetime.timedelta(5)), "len": "0"},
    "e-dentist": {"date": str(D + datetime.timedelta(3)), "time": "15:00", "len": "60"},
    "e-gym": {"date": str(D + datetime.timedelta(1)), "time": "07:00", "len": "60"},
    "e-lunch": {"date": str(D), "time": "13:00", "len": "60", "loc": "Cafe Rio"},
}
NOW["t-new"] = {"due": str(D), "len": "0", "box": "todo"}
NOW["e-new"] = {"date": str(D + datetime.timedelta(1)), "time": "10:00", "len": "60"}
WEEKDAYS = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"]
def day_for(tid, name):
    # A bare weekday said of something already ahead is that weekday in its own week (Focus.weekdayNear).
    if name == "tomorrow": return "{+1}"
    dow = WEEKDAYS.index(name)
    cur = NOW.get(tid, {}).get("due") or NOW.get(tid, {}).get("date")
    if cur and datetime.date.fromisoformat(cur) > D:
        c = datetime.date.fromisoformat(cur)
        mine = c - datetime.timedelta(c.weekday()) + datetime.timedelta(dow)
        if mine >= D: return str(mine)
    ahead = (dow - D.weekday()) % 7
    return "(" + str(D) + "|" + str(D + datetime.timedelta(7)) + ")" if ahead == 0 else str(D + datetime.timedelta(ahead))
def resolve(tag):
    if tag == "{today}": return str(D)
    if tag.startswith("{+"): return str(D + datetime.timedelta(int(tag[2:-1])))
    names = ["mon", "tue", "wed", "thu", "fri", "sat", "sun"]
    if tag[1:-1] in names:
        ahead = (names.index(tag[1:-1]) - D.weekday()) % 7 or 7
        return str(D + datetime.timedelta(ahead))
    return tag
def noop(tid, check):
    m = re.search(r"\.\*(\w+) .*?→(?:\.\*)?(.+)$", check)
    if not m or tid not in NOW: return False
    field, want = m.group(1), m.group(2)
    have = NOW[tid].get(field)
    if have is None: return False
    if want.startswith("("): return any(resolve(w) == have for w in want[1:-1].split("|"))
    return resolve(want) == have or (field == "loc" and want.replace("\\", "") in have)
NAMES = ["Final essay", "Weekly call", "Plan the trip", "Big review"]
PLACES = [("the library", "library"), ("the office", "office"), ("Cafe Rio", "Cafe Rio")]
LEADS = ["", "", "", "can you ", "please ", "could you ", "hey quado, ", "ok "]
TAILS = ["", "", "", " please", " thanks", "!"]

NICK = {"t-essay": "the essay", "t-mom": "the call mom task", "t-flights": "the flights", "t-taxes": "the taxes",
        "e-dentist": "the dentist", "e-gym": "the gym", "e-lunch": "the lunch with Sam", "n-groceries": "the groceries", "n-trip": "the trip ideas"}

def esc(s):
    return s.replace(".", "\\.").replace("(", "\\(").replace(")", "\\)").replace("+", "\\+").replace("?", "\\?")

# Task edits: (phrasings with {x}, values, check builder)
def task_edits(tid, title):
    t = esc(title)
    out = []
    for h, m in HOURS:
        for p in ["change the duration to {x}", "set the duration to {x}", "make it {x} long", "it takes {x}", "change how long it takes to {x}",
                  "make it take {x}", "the duration should be {x}", "duration {x}", "change the length to {x}", "it'll take about {x}", "give it {x}"]:
            out.append((p.replace("{x}", h), f'~task "{t}": .*len \\S*→{m}'))
    for d, tag in DAYS:
        for p in ["move it to {x}", "change the due date to {x}", "push it to {x}", "make it due {x}", "reschedule it to {x}", "it's due {x} now", "due {x}", "do it {x} instead"]:
            out.append((p.replace("{x}", d), f'~task "{t}": .*due \\S*→{day_for(tid, d)}'))
    for tm, hhmm in TIMES:
        for p in ["change the time to {x}", "make it {x}", "set it for {x}", "move it to {x}"]:
            out.append((p.replace("{x}", tm), f'~task "{t}": .*time \\S*→{hhmm}'))
    for r, m in REMS:
        for p in ["remind me {x} before", "set a reminder {x} before", "change the reminder to {x} before", "give me a reminder {x} before"]:
            out.append((p.replace("{x}", r), f'~task "{t}": .*rem \\S*→{m}'))
    for p, box in [("move it to do first", "do"), ("make it urgent", "do"), ("put it in schedule", "schedule"), ("delegate it", "delegate"),
                   ("move it to eliminate", "eliminate"), ("put it in delegate", "delegate"), ("it's important but not urgent", "schedule"), ("move it to the do first box", "do")]:
        out.append((p, f'~task "{t}": .*box \\S+→{box}'))
    for n in NAMES:
        for p in ["rename it to {x}", "call it {x}", "change the name to {x}", "change the title to {x}"]:
            out.append((p.replace("{x}", n), f'~task "{t}": .*text .*→{esc(n)}'))
    for p in ["mark it done", "I finished it", "tick it off", "complete it", "mark it as done", "it's done"]:
        out.append((p, f'✓task "{t}"|~task "{t}": .*done false→true'))
    for c, key in COLOURS:
        for p in ["make it {x}", "change the colour to {x}", "colour it {x}"]:
            out.append((p.replace("{x}", c), f'~task "{t}": .*color \\S*→{key}'))
    for pl, word in PLACES:
        for p in ["set the location to {x}", "the place is {x}", "add the location {x}", "it happens at {x}"]:
            out.append((p.replace("{x}", pl), f'~task "{t}": .*loc .*→.*{esc(word)}'))
    for p in ["add steps outline, draft and edit", "add a step: check the brief", "add the steps print it and sign it"]:
        out.append((p, f'~task "{t}": .*steps'))
    for p in ["add a note: bring the charger", "add details: use the blue folder", "note on it: ask Jo first"]:
        out.append((p, f'~task "{t}": .*desc'))
    for p in ["put it on my calendar", "add it to the calendar", "put it on the calendar too"]:
        out.append((p, f'~task "{t}": .*cal false→true|What day should'))
    return out

def event_edits(tid, title):
    t = esc(title)
    out = []
    for h, m in HOURS:
        for p in ["change the duration to {x}", "make it {x} long", "make it last {x}", "change the length to {x}", "it lasts {x}", "set the duration to {x}", "it runs {x}"]:
            out.append((p.replace("{x}", h), f'~event "{t}": .*len \\S*→{m}'))
    for d, tag in DAYS:
        for p in ["move it to {x}", "change the date to {x}", "push it to {x}", "reschedule it to {x}", "make it {x} instead"]:
            out.append((p.replace("{x}", d), f'~event "{t}": .*date \\S*→{day_for(tid, d)}'))
    for tm, hhmm in TIMES:
        for p in ["change the time to {x}", "move it to {x}", "make it start at {x}", "start it at {x}"]:
            out.append((p.replace("{x}", tm), f'~event "{t}": .*time \\S*→{hhmm}'))
    for r, m in REMS:
        for p in ["remind me {x} before", "change the reminder to {x} before", "set a reminder {x} before"]:
            out.append((p.replace("{x}", r), f'~event "{t}": .*rem \\S*→{m}'))
    for n in NAMES:
        for p in ["rename it to {x}", "call it {x}", "change the title to {x}"]:
            out.append((p.replace("{x}", n), f'~event "{t}": .*title .*→{esc(n)}'))
    for p, rep in [("make it weekly", "weekly"), ("repeat it every week", "weekly"), ("make it daily", "daily"), ("repeat it every day", "daily"), ("make it monthly", "monthly")]:
        out.append((p, f'~event "{t}": .*rep \\S*→{rep}'))
    for pl, word in PLACES:
        for p in ["set the location to {x}", "the place is {x}", "change the location to {x}"]:
            out.append((p.replace("{x}", pl), f'~event "{t}": .*loc .*→.*{esc(word)}'))
    for c, key in COLOURS:
        for p in ["make it {x}", "change the colour to {x}"]:
            out.append((p.replace("{x}", c), f'~event "{t}": .*color \\S*→{key}'))
    for p in ["make it all day", "it's an all day thing"]:
        out.append((p, f'~event "{t}": .*allday false→true'))
    for p in ["add a note: bring the forms", "add notes: parking at the back"]:
        out.append((p, f'~event "{t}": .*notes'))
    for p in ["delete it", "cancel it", "remove it"]:
        out.append((p, f'-event "{t}"'))
    return out

def note_edits(tid, title):
    t = esc(title)
    out = []
    for p in ["pin it", "pin it to the top"]:
        out.append((p, f'~note "{t}": .*pinned false→true'))
    for p in ["archive it", "put it in the archive"]:
        out.append((p, f'~note "{t}": .*archived false→true'))
    for n in NAMES:
        for p in ["rename it to {x}", "call it {x}", "change the title to {x}"]:
            out.append((p.replace("{x}", n), f'~note "{t}": .*title .*→{esc(n)}'))
    for c, key in COLOURS:
        for p in ["make it {x}", "change the colour to {x}"]:
            out.append((p.replace("{x}", c), f'~note "{t}": .*color \\S*→{key}'))
    for p in ["add cheese and butter", "add a line: call the hotel", "add tomatoes to it"]:
        out.append((p, f'~note "{t}": .*body'))
    for p in ["move it to the Work folder", "put it in the Work folder", "file it under Work"]:
        out.append((p, f'~note "{t}": .*folder \\S*→Work'))
    return out

def polite(s):
    lead = R.choice(LEADS)
    # Nobody says "can you the place is the library": a statement only takes a plain lead.
    if lead in ("can you ", "could you ") and re.match(r"(?i)(the |it|its |no |i |don't |duration |due )", s): lead = R.choice(["", "ok ", "hey quado, "])
    return (lead + s[0].lower() + s[1:] if lead else s[0].upper() + s[1:]) + R.choice(TAILS)

lines = ["# Generated by tools/quado-edits.py: follow up edits on one thing, every way of pointing at it.", ""]
n = 0
def convo(name, steps):
    global n
    n += 1
    lines.append(f"== {name} #{n}")
    for text, checks in steps:
        lines.append(f"> {text}")
        lines.extend(checks)
    lines.append("")

NO_NEW = "! \\+task|\\+event|\\+note"
for kind, things, edits in [("task", TASKS, task_edits), ("event", EVENTS, event_edits), ("note", NOTES, note_edits)]:
    for tid, title in things:
        for edit, check in edits(tid, title):
            if noop(tid, check): continue
            mode = R.choice(["hand", "hand", "pick", "pick_after", "named"] if kind != "note" else ["hand", "pick", "named"])
            said = polite(edit)
            if mode == "hand":
                convo(f"{kind} handed over, then {edit}", [(f"@{kind}:{tid}", []), (said, ["? " + check, NO_NEW])])
            elif mode == "pick":
                # "@Title change the duration to 5 hours"
                convo(f"{kind} picked, {edit}", [(f"@[{tid}] {said[0].lower() + said[1:]}", ["? " + check, NO_NEW])])
            elif mode == "pick_after":
                # "change the duration of @Title to 5 hours" style: the pick replaces "it"
                if " it " in f" {edit} ":
                    convo(f"{kind} picked inside, {edit}", [(polite(f" {edit} ".replace(" it ", f" @[{tid}] ", 1).strip()), ["? " + check, NO_NEW])])
                else:
                    convo(f"{kind} picked, {edit}", [(f"@[{tid}] {said[0].lower() + said[1:]}", ["? " + check, NO_NEW])])
            else:
                # Named in words: "the essay", "the dentist" stands in for "it".
                if " it " in f" {edit} " and not edit.startswith("call it") and "steps" not in edit:
                    words = NICK[tid]
                    convo(f"{kind} named, {edit}", [(polite(f" {edit} ".replace(" it ", f" {words} ", 1).strip()), ["? " + check, NO_NEW])])
                else:
                    convo(f"{kind} handed over, then {edit}", [(f"@{kind}:{tid}", []), (said, ["? " + check, NO_NEW])])

# Just made, then changed: "Draft the report by Friday" then the edit says "it".
for edit, check in task_edits("t-new", "Draft the report"):
    if noop("t-new", check): continue
    if R.random() < 0.35:
        convo(f"new task then {edit}", [("Draft the report by Friday", ["? \\+task \"Draft the report\""]), (polite(edit), ["? " + check, NO_NEW])])
for edit, check in event_edits("e-new", "Coffee with Priya"):
    if noop("e-new", check): continue
    if R.random() < 0.35:
        convo(f"new event then {edit}", [("Coffee with Priya tomorrow at 10am", ["? \\+event \"Coffee with Priya\""]), (polite(edit), ["? " + check, NO_NEW])])

# Several turns on the same thing: each change lands on it, none makes anything new. Three
# different kinds of change, none of them already so, and a rename carries into the checks after.
def field(check):
    m = re.search(r"\.\*(\w+) ", check)
    return m.group(1) if m else check[:1]
def chain(kind, tid, title, edits):
    pool = [(e, c) for e, c in edits(tid, title) if not noop(tid, c) and not c.startswith("-")]
    picks, seen = [], set()
    while len(picks) < 3:
        e, c = R.choice(pool)
        if field(c) in seen: continue
        seen.add(field(c)); picks.append((e, c))
    steps, name = [(f"@{kind}:{tid}", [])], title
    for e, c in picks:
        steps.append((polite(e), ["? " + c.replace(esc(title), esc(name)), NO_NEW]))
        m = re.search(r"(?:text|title) \.\*→(.+)$", c)
        if m: name = m.group(1).replace("\\", "")
    convo(f"{kind} handed over, three changes", steps)
for tid, title in TASKS:
    for _ in range(25): chain("task", tid, title, task_edits)
for tid, title in EVENTS:
    for _ in range(25): chain("event", tid, title, event_edits)

# Additions and subtractions: something set, then taken off again, or made longer or shorter.
OFF_REM = ["remove the reminder", "no reminder", "don't remind me", "turn off the reminder", "cancel the reminder", "take the reminder off"]
OFF_LOC = ["remove the location", "clear the place", "no location", "take the location off", "remove the place"]
OFF_DUE = ["remove the due date", "clear the date", "no due date", "take the date off"]
OFF_STEP = ["remove the step print", "take off the print step", "delete the step print", "drop the print step"]
TICK = ["tick off print", "I printed it", "done with print", "check off the print step"]
LONGER = [("make it 30 minutes longer", 150), ("add 30 minutes to it", 150), ("give it another hour", 180), ("make it an hour shorter", 60), ("take 30 minutes off it", 90), ("make it half an hour shorter", 90)]
def ends_empty(field):
    return f"{field} [^→]*→(?:[ ,]|$)"
def pair(kind, tid, title, first, firstcheck, second, secondcheck):
    t = esc(title)
    convo(f"{kind} handed over, add then take off: {second}", [(f"@{kind}:{tid}", []), (polite(first), ["? " + firstcheck.format(t=t), NO_NEW]), (polite(second), ["? " + secondcheck.format(t=t), NO_NEW])])
for tid, title in TASKS:
    for off in OFF_REM:
        pair("task", tid, title, "remind me an hour before", '~task "{t}": .*rem \\S*→60', off, '~task "{t}": .*rem \\S*→-1')
    for off in OFF_LOC:
        pair("task", tid, title, "the place is the library", '~task "{t}": .*loc .*→.*library', off, '~task "{t}": .*' + ends_empty("loc"))
    for off in OFF_DUE:
        pair("task", tid, title, "move it to tomorrow", '~task "{t}": .*due \\S*→{{+1}}', off, '~task "{t}": .*' + ends_empty("due"))
    for off in OFF_STEP:
        pair("task", tid, title, "add steps buy paper, print and staple", '~task "{t}": .*steps', off, '~task "{t}": .*steps .*→(?:.*/)?Buy paper/Staple')
    for tk in TICK:
        pair("task", tid, title, "add steps buy paper, print and staple", '~task "{t}": .*steps', tk, '~task "{t}": .*steps .*→.*xPrint')
    for more, want in LONGER:
        pair("task", tid, title, "make it 2 hours long", '~task "{t}": .*len \\S*→120', more, f'~task "{{t}}": .*len \\S*→{want}')
for tid, title in EVENTS:
    for off in OFF_REM:
        pair("event", tid, title, "remind me 2 hours before", '~event "{t}": .*rem \\S*→120', off, '~event "{t}": .*rem \\S*→-1')
    for off in ["stop repeating it", "don't repeat it", "make it a one off", "no repeat", "it doesn't repeat"]:
        pair("event", tid, title, "make it weekly", '~event "{t}": .*rep \\S*→weekly', off, '~event "{t}": .*rep \\S*→none')
    for more, want in LONGER:
        pair("event", tid, title, "make it 2 hours long", '~event "{t}": .*len \\S*→120', more, f'~event "{{t}}": .*len \\S*→{want}')
for tid, title in NOTES:
    for off in ["unpin it", "take the pin off", "don't pin it"]:
        pair("note", tid, title, "pin it", '~note "{t}": .*pinned false→true', off, '~note "{t}": .*pinned true→false')
    for off in ["remove cheese", "take cheese off", "delete the cheese line", "remove cheese from it"]:
        pair("note", tid, title, "add cheese and butter", '~note "{t}": .*body', off, '~note "{t}": .*body')

# A change with no value asks for it, rather than making a task out of the words.
for kind, things in [("task", TASKS), ("event", EVENTS)]:
    for tid, title in things:
        for p in ["change the duration", "change the duration of the {k}", "change the time", "change the date", "change the reminder", "rename it", "move it"]:
            text = p.replace("{k}", kind)
            convo(f"{kind} change with nothing to change to: {text}", [(f"@[{tid}] {text}", ["! \\+task|\\+event|\\+note"])])

open("tools/quado-edits.txt", "w").write("\n".join(lines) + "\n")
print(n, "conversations")
