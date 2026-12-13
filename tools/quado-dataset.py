#!/usr/bin/env python3
"""Requests for the training set (docs/quado-model-training.md, Stage B, run 1).

Writes talk format conversations (tools/quado-talk.kt's file format) into tools/dataset/gen.txt.
Each family is one meaning said three to five ways, so splits by family keep wordings together.
{T0}..{E0}..{N0} name things in the generated world the conversation gets (tools/quado-dataset.kt).
Labels are not written here: the real pipeline is the teacher.

    python3 tools/quado-dataset.py [--seed N] [--families N]
"""
import argparse, os, random

ap = argparse.ArgumentParser()
ap.add_argument("--seed", type=int, default=20261123)
ap.add_argument("--families", type=int, default=5200)
args = ap.parse_args()
R = random.Random(args.seed)

DAYS = ["tomorrow", "today", "on Monday", "on Tuesday", "Wednesday", "Thursday", "on Friday", "Saturday", "on Sunday",
        "next Friday", "next Tuesday", "this weekend", "in 3 days", "in two weeks", "on Dec 3", "on the 12th", "December 9", "next week"]
TIMES = ["at 9am", "at 10:30", "at 3pm", "at 7pm", "at noon", "at 2:15pm", "at 8", "at 4", "from 2 to 3", "from 6pm to 8pm", "in the morning", "tonight", "at 11 am"]
LENGTHS = ["for an hour", "for 30 minutes", "for 2 hours", "for 45 min", ""]
REMINDERS = ["remind me 15 minutes before", "remind me an hour before", "remind me the day before", "with a reminder 30 min before", ""]
PLACES = ["at the library", "at Cafe Rio", "at the clinic", "downtown", "at Jake's house", ""]
REPEATS = ["every Monday", "every weekday", "every day", "every Tuesday and Thursday", "every other Friday", "weekly", "every month"]
EVENT_NOUNS = ["Dentist", "Doctor appointment", "Team meeting", "Lunch with Priya", "Yoga class", "Haircut", "Interview with Globex", "Soccer practice",
               "Book club", "Physics lecture", "Dinner with Mateo", "Therapy", "Piano lesson", "Coffee with Lena", "Study group", "Parent teacher conference",
               "Vet appointment", "Flight to Austin", "Board game night", "Standup", "Concert", "Office hours", "Driving lesson", "Climbing with Kofi"]
CHORES = ["buy groceries", "call the landlord", "finish the report", "pay the electric bill", "email Professor Diaz", "book a table for four",
          "renew my license", "pick up the kids", "clean the bathroom", "return the package", "submit the assignment", "fix the leaking tap",
          "order a birthday cake", "write the cover letter", "back up my phone", "schedule the car service", "text Hana about the trip",
          "read chapter 4", "prepare the slides", "get a flu shot", "water the plants", "send the invoice to Acme", "study for the biology exam",
          # run 5: chores whose verbs run 4 refused or read as edits (none taken from the golden set)
          "research hotels in Porto", "research summer camps for the kids", "find a babysitter for Saturday", "find my passport",
          "get cash for the weekend", "get the car washed", "look up train times to Bristol", "look into gym memberships",
          "clear the desk", "clear out the garage", "sort the receipts", "sort out the photo albums", "cancel the free trial",
          "cancel the newspaper delivery", "change the bed sheets", "change the oil", "move the couch", "remove the old posters",
          "make a playlist for the party", "make a vet appointment for Bella"]
NOTE_ASKS = ["make a note: gate code is 4417", "note: ideas for the party, tacos, music, balloons", "write a note called Packing with passport, charger, socks",
             "jot this down: the plumber is coming Thursday", "save this: wifi password is on the router", "new note Movie list with Dune and Arrival",
             "make a list of things to pack: tent, stove, headlamp", "note to self: ask about the refund", "take a note about the meeting, budget is approved",
             "make a list of movies to watch: Dune, Arrival", "make a list of gift ideas: socks, mug, book", "new note Garden plans with tomatoes and basil",
             "jot this: the boiler code is 77", "make a packing list: tent, torch, socks", "note about the party: balloons, cake, music"]
QUESTIONS = ["what's on {day}?", "what do I have {day}?", "am I free {day} {time}?", "when is my {e0}?", "when is {t0} due?", "what's left on my to do list?",
             "how does my week look?", "what should I do first?", "do I have anything {day}?", "where is {e0}?", "what's in {n0}?", "how busy am I {day}?"]
OFFTOPIC = ["what's the weather tomorrow?", "who won the game last night?", "write me a poem about autumn", "tell me a joke", "what's the capital of Peru?",
            "how do I bake sourdough?", "can you explain quantum physics?", "translate hello into French", "what's 17 times 23?", "who is the president?",
            "recommend a good movie", "what's the meaning of life?", "give me a recipe for pasta", "how tall is Mount Everest?", "write an essay on climate change",
            "what stocks should I buy?", "summarize the news", "sing me a song", "how do I fix my car engine?", "what's bitcoin worth?",
            # run 4: many more kinds of outside asks (none taken from the golden or blind sets)
            "what's the tallest building in the world?", "who discovered penicillin?", "when did World War Two end?", "what language do they speak in Brazil?",
            "how many planets are there?", "what's the speed of light?", "is a tomato a fruit?", "how old is the universe?", "what causes earthquakes?",
            "what's 15 percent of 80?", "solve 3x plus 5 equals 20", "convert 10 miles to kilometres", "what's the square root of 144?", "how many ounces in a pound?",
            "write a limerick about my cat", "draft a cover letter for a barista job", "write a toast for my sister's wedding", "make up a bedtime story",
            "compose a text breaking up with someone", "write a product description for my candles", "give me a rap verse about Mondays",
            "should I learn Spanish or French?", "is it worth buying an electric car?", "what's a good gift for a ten year old?", "how do I ask for a raise?",
            "how do I get rid of a headache?", "is coffee bad for you?", "what are the symptoms of the flu?", "how much water should I drink a day?",
            "write a Python function to sort a list", "what's the difference between Java and JavaScript?", "fix this SQL query", "explain recursion",
            "what happened in the election?", "any news about the strike?", "what's trending on Twitter?", "how did the markets do today?",
            "where can I buy cheap flights?", "find me a hotel in Rome", "what's the best pizza place near me?", "how much is an iPhone?",
            "what's the best way to see Paris in two days?", "do I need a visa for Japan?", "what's the time difference with Sydney?",
            "who's in the new Batman movie?", "recommend a fantasy book series", "what's a good show to binge?", "who sings that song about rain?",
            "how do I train my puppy?", "why is the sky blue?", "what's the meaning of serendipity?", "how do you spell necessary?",
            "tell me a riddle", "let's play a game", "what's your favourite colour?", "do you dream?", "can you write my homework?",
            "plan a trip itinerary for Iceland", "give me a meal plan for the week", "what should I cook tonight?", "how do I unclog a sink?"]
DONE = ["done with {t0}", "I finished {t0}", "mark {t0} as done", "{t0} is done", "tick off {t0}", "I did {t0}", "completed {t0}",
        "just finished {t0}", "got {t0} done", "{t0}, done", "{t0} is sorted", "check off {t0}", "{t0} is finished"]
DELETE = ["delete {t0}", "remove {t0}", "get rid of {t0}", "cancel {e0}", "delete the {n0} note", "remove {e0} from my calendar", "trash {t0}",
          "bin {t0}", "ditch {t0}", "bin the {n0} note", "take {e0} off my calendar", "take {t0} off my list", "get rid of the {n0} note"]
MOVE = ["move {t0} to do first", "{t0} isn't urgent, schedule it", "delegate {t0}", "put {t0} in eliminate", "{t0} is urgent", "move {t0} to the to do list",
        "drop {t0} to eliminate", "put {t0} on the to do list", "send {t0} to delegate", "bump {t0} up to do first", "{t0} can wait"]
RESCHED = ["move {e0} to {day}", "push {t0} to {day}", "reschedule {e0} to {day} {time}", "move {e0} to {time}", "change {t0} to {day}", "can you move {e0} to {day}?",
           "remind me to {t0} {day}", "I'll do {t0} {day}", "do {t0} {day} instead"]
FOLLOW = ["move it to {day}", "actually {day}", "no, {time}", "remind me 30 minutes before", "make it an hour long", "it's at the library", "never mind",
          "that's urgent", "put it on the calendar too", "can you move it to {day}?",
          # run 2: more ways to point back at the last thing
          "let's do that {day}", "shift it to {day}", "push that to {day}", "change it to {time}", "make that {time} instead", "bump it to {day}",
          "that one is urgent", "it's urgent now", "that can wait, it's not important", "no rush on that one", "put that in schedule",
          "file it under do first", "I already did that", "that's done now", "get rid of that", "scratch that one", "drop it from the list",
          # run 7: short answers that point back, the steadiest miss in runs 4 to 6 (none taken from the blind sets)
          "{day}", "{day} {time}", "later {day}", "{time} instead", "{day} then", "do it {day}", "do that {day} instead",
          "done", "finished it", "did it", "all done", "I've done it", "already sorted", "ticked",
          "it can wait", "not important", "no longer important", "urgent", "very urgent", "put it in delegate", "move it to eliminate",
          "cancel it", "delete that", "remove it please", "forget it, delete it"]
NOISE = [lambda s: s, lambda s: s, lambda s: s.lower(), lambda s: "hey quado " + s, lambda s: "um " + s, lambda s: "can you " + s[0].lower() + s[1:] + " please",
         lambda s: s + " thanks", lambda s: s.rstrip("?.!"), lambda s: s.replace("tomorrow", "tmrw"), lambda s: s.replace("Thursday", "thurs"),
         lambda s: s + " 🙏", lambda s: "ok so " + s]

def pick(xs): return R.choice(xs)
def cap(s): return s[0].upper() + s[1:] if s else s
def join(*parts): return " ".join(p for p in parts if p).replace("  ", " ").strip()
def fill(t):
    s = t.replace("{day}", pick(DAYS)).replace("{time}", pick(TIMES))
    return s.replace(" to on ", " to ").replace("actually on ", "actually ")

def event_meaning():
    noun, day, time = pick(EVENT_NOUNS), pick(DAYS), pick(TIMES)
    ln, rem, place = pick(LENGTHS), pick(REMINDERS), pick(PLACES)
    ways = [join(noun, day, time, ln, place), join(day, noun, time, place), join("I have", noun.lower(), day, time, ln),
            join("add", noun.lower(), "to my calendar", day, time), join(noun, time, day + ",", rem)]
    return "event", R.sample(ways, 3)

def repeat_meaning():
    noun, rep, time = pick(EVENT_NOUNS), pick(REPEATS), pick(TIMES)
    return "repeat", [join(noun, rep, time), join(rep, "I have", noun.lower(), time), join("add", noun.lower(), rep, time, "until the end of the year")]

def task_meaning():
    c, day = pick(CHORES), pick(DAYS + ["", "", "by Friday"])
    ways = [join("I need to", c, day), join(cap(c), day), join("remind me to", c, day, pick(["", "at 6pm", "at 9am", "at 8 tonight", "at 7:30pm tonight", "this evening at 6"])),
            join("don't let me forget to", c, day), join("add a task to", c, day), join("gotta", c, day, pick(["", "it's urgent"]))]
    return "task", R.sample(ways, 3)

def note_meaning(): return "note", [pick(NOTE_ASKS)]

def several_meaning():
    a, b = pick(EVENT_NOUNS), pick(CHORES)
    d1, d2 = pick(DAYS), pick(DAYS)
    return "several", [join(a, d1, pick(TIMES), "and", b, d2), join(cap(b), d2 + ".", a, d1, pick(TIMES) + "."), f"{a} {d1} {pick(TIMES)}\n{cap(b)} {d2}"]

RANGES = ["from 10 to 11:30am", "3pm-4:30pm", "from 1pm to 4pm", "between 2 and 3pm", "at 9:30am for an hour", "at 6:45 pm for 90 minutes", "from 9 to 5"]
WHENS = ["this Saturday", "Tuesday next week", "next week on Thursday", "the day after tomorrow", "on the 20th", "in 3 days", "next Tuesday", "on Thursday"]
NUDGES = ["remind me 30 minutes before", "with a 10 minute reminder", "remind me the day before", "and remind me 2 hours before", "remind me 15 mins before", "no reminder", "remind me 30 before"]
def long_one_meaning():
    noun, c = pick(EVENT_NOUNS), pick(CHORES)
    w, r, n = pick(WHENS), pick(RANGES), pick(NUDGES)
    ways = [join("Put in", noun, w, r + ",", n), join(noun, r, w + ",", n), join("Remind me to", c, r, w + ",", n),
            join("I need to", c, w, r + ",", n), join("Schedule", noun, r, w + ",", n), join("Add a task to", c, w, r + ",", n)]
    return "longone", R.sample(ways, 3)

PAST_NONE = ["I paid the gas bill", "I washed the car", "I picked up the parcel", "I phoned the insurer", "I sent the invoice",
             "I fixed the shelf", "I booked a haircut", "I returned the shoes", "just emailed the school", "I've cleaned the oven"]
def past_none_meaning():
    # run 8: done said of something they never had; the code decides (it refuses when nothing matches)
    return "pastnone", R.sample(PAST_NONE, 2)

def three_meaning():
    a, b, c = R.sample(CHORES, 3)
    return "three", [f"{a}, {b} and {c}", f"{cap(a)}, {b}, {c}", join("I need to", a + ",", b, "and", c)]

def chores_meaning():
    a, b = R.sample(CHORES, 2)
    d = pick(DAYS + ["", ""])
    return "chores", [join(cap(a), "and", b, d), join(cap(a), d, "and", b, pick(DAYS)), join("I need to", a, "and", b)]

def simple(kind, bank, n=3):
    return lambda: (kind, [fill(t) for t in R.sample(bank, min(n, len(bank)))])

def offtopic_meaning(): return "offtopic", R.sample(OFFTOPIC, 3)

def follow_meaning():
    first = event_meaning()[1][0] if R.random() < 0.6 else task_meaning()[1][0]
    return "follow", [(first, fill(pick(FOLLOW)))]

# ---- every part of the app (training set v2, 24 Nov): settings, places, habits, notes, corrections,
# vague asks, app questions, things outside the app, the 7.9.0 helpers ----
SETTINGS = ["switch to dark mode", "turn on light mode", "make the text bigger", "make the text size 120%", "turn the sounds off", "mute quado",
            "remind me 30 minutes before things by default", "set my default reminder to an hour", "use the serif font", "change the accent colour to ocean",
            "make the accent spruce", "show my calendar as a week", "show notes as boxes", "fewer animations please", "turn off animations",
            "call me Sam from now on", "my day starts at 7am", "my day ends at 10pm", "set it up for study", "black and white mode",
            "turn on the morning summary at 7", "make focus sessions 45 minutes", "empty the trash after 14 days", "turn on app lock"]
PLACES = ["open my calendar", "show me my notes", "go to settings", "open the matrix", "open habits", "show completed tasks", "open the vault",
          "take me to the to do list", "open plan tomorrow", "show my performance", "open the PDF tools", "open templates"]
HABITS = ["add a habit to drink water", "add a habit to read 20 pages every evening", "new habit: stretch at 7am", "I drank water",
          "I did my reading", "track meditation every morning", "did I stretch today?", "how's my water streak?"]
NOTE_EDITS = ["add eggs to {n0}", "pin {n0}", "unpin {n0}", "archive {n0}", "what's in {n0}?", "rename {n0} to Ideas", "add bread and milk to {n0}",
              "turn {n0} into a checklist", "summarise {n0}", "make tasks from {n0}", "put {n0} in the Work folder", "colour {n0} green",
              "does {n0} mention Denver?", "clear the ticked items in {n0}"]
TASK_EDITS = ["the deadline for {t0} is Friday", "{T0} takes about 2 hours", "{t0} is at the library", "add steps to {t0}: draft, edit, send",
              "remind me about {t0} an hour before", "{t0} has no due date", "colour {t0} red", "put {t0} on my calendar too", "break {t0} into steps",
              "push {t0} back a day", "push {t0} by a week", "{t0} isn't important", "{T0} is done", "I finished {t0}", "un-tick {t0}"]
EVENT_EDITS = ["make {e0} 90 minutes", "{e0} is at Cafe Rio", "remind me the day before {e0}", "move {e0} an hour later", "make {e0} weekly",
               "stop {e0} repeating", "{e0} is all day", "add a note to {e0}: bring the forms", "rename {e0} to Check up", "put {e0} in the matrix"]
VAGUE = ["I have so much to do this week", "I'm overwhelmed", "help me get organised", "what should I focus on?", "I keep forgetting things",
         "where do I start?", "I'm behind on everything", "today is a mess", "can you help me plan?", "I don't know what to do first"]
APP_Q = ["how do I lock a note?", "what does Ultra add?", "how do I sync with my computer?", "can I import from Todoist?", "how do widgets work?",
         "what's the difference between Plus and Ultra?", "how do I export my notes?", "how do I scan a document?", "how many fonts are there?",
         "is dark mode on?", "how does the matrix work?", "where are my deleted notes?", "can quado read my emails?", "is my data private?"]
OUTSIDE = ["send an email to Sam saying I'm late", "text mom happy birthday", "call the dentist for me", "order me a pizza", "book me an uber",
           "set an alarm for 6am", "wake me up at 7", "search the web for flights to Denver", "pay the electric bill for me", "give me directions to the clinic"]
BULK = ["delete all my tasks", "delete everything", "clear all my notes", "wipe my calendar", "remove all events", "get rid of everything"]
HELPERS = ["when am I most productive?", "when do I get things done?", "plan it out", "plan out {t0}", "I'm behind on {t0}", "plan my day",
           "brief me", "how does my day look?", "review my week", "what should I do first?", "plan tomorrow", "re plan my day",
           "am I free Friday afternoon?", "how busy is Thursday?"]
LONG = ["ok so tomorrow I need to call the bank in the morning and then I have physics at 2 and I should also pick up groceries on the way home and maybe text Hana about the trip",
        "this week: essay due Friday, dentist Wednesday at 3, gym Monday Wednesday Friday at 7am, and I need to renew my license sometime",
        "remind me to take my meds every day at 8am and 8pm and also add a note that the pharmacy number is 555 0134"]
CORRECT_AFTER = ["no, Wednesday", "actually make it 4pm", "never mind", "sorry I meant next week", "make it 30 minutes", "not that one, the other one",
                 "that's wrong, it's on Thursday", "undo that", "change it to the library", "call it Coffee with Ana instead"]

def multi(kind, bank, n=2):
    return lambda: (kind, [fill(t) for t in R.sample(bank, min(n, len(bank)))])

def correct_meaning():
    first = event_meaning()[1][0]
    return "correct", [(first, fill(pick(CORRECT_AFTER)))]

def chain_meaning():
    # three turns on one thing: make it, change it, ask about it
    first = event_meaning()[1][0] if R.random() < 0.5 else task_meaning()[1][0]
    return "chain", [(first, fill(pick(FOLLOW)), pick(["when is it?", "where is it?", "remind me 15 minutes before", "put it in do first", "thanks"]))]

MAKERS = [(event_meaning, 18), (repeat_meaning, 7), (task_meaning, 18), (note_meaning, 4), (several_meaning, 7),
          (simple("question", QUESTIONS), 10), (offtopic_meaning, 14), (simple("done", DONE, 2), 6), (simple("delete", DELETE, 2), 5),
          (simple("move", MOVE, 2), 5), (simple("resched", RESCHED, 2), 6), (follow_meaning, 40),
          (multi("setting", SETTINGS), 6), (multi("place", PLACES), 3), (multi("habit", HABITS), 4), (multi("noteedit", NOTE_EDITS), 5),
          (multi("taskedit", TASK_EDITS), 6), (multi("eventedit", EVENT_EDITS), 5), (multi("vague", VAGUE), 3), (multi("appq", APP_Q), 4),
          (multi("outside", OUTSIDE), 4), (multi("bulk", BULK), 2), (multi("helper", HELPERS), 5), (multi("long", LONG, 1), 2),
          (correct_meaning, 5), (chain_meaning, 12), (long_one_meaning, 10), (chores_meaning, 6), (past_none_meaning, 4), (three_meaning, 8)]
bag = [m for m, w in MAKERS for _ in range(w)]

out = os.path.join(os.path.dirname(os.path.abspath(__file__)), "dataset")
os.makedirs(out, exist_ok=True)
lines = ["# Generated by tools/quado-dataset.py (seed %d). Regenerate rather than edit." % args.seed, "# world=gen", ""]
for f in range(args.families):
    kind, ways = R.choice(bag)()
    for i, w in enumerate(ways):
        turns = list(w) if isinstance(w, tuple) else [w]
        noisy = R.random() < 0.35
        lines.append(f"== {kind}-{f}|{i}")
        for t in turns:
            lines.append("> " + (pick(NOISE)(t) if noisy else t).replace("\n", "\\n"))
        lines.append("")
open(os.path.join(out, "gen.txt"), "w").write("\n".join(lines))
# Run 2: two and three things in one line for Quado.segmentPrompt, each line the person's own words.
seg = []
for _ in range(args.families // 4):
    parts = [join(pick(EVENT_NOUNS), pick(DAYS), pick(TIMES)), join(pick(["", "I need to", "remind me to"]), pick(CHORES), pick(DAYS + [""])),
             join(pick(EVENT_NOUNS), pick(WHENS), pick(RANGES))][: R.choice([2, 2, 3])]
    R.shuffle(parts)
    glue = pick([" and ", ", ", " and then ", ", also ", ". "])
    seg.append("\t".join([glue.join(parts)] + [cap(x) for x in parts]))
open(os.path.join(out, "segments.txt"), "w").write("\n".join(seg) + "\n")
print("families", args.families, "conversations", sum(1 for l in lines if l.startswith("== ")))
