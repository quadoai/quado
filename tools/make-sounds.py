#!/usr/bin/env python3
"""
Quado's sounds, made from scratch: soft, warm, short — calm rather than chiming. Since 7.6.7
everything is a muffled wooden tap (`thump`), gone in a tenth of a second, with no bell left in it.

What people find calming in an interface sound (and what this follows): warm low-to-mid notes,
no sharp attack, almost nothing bright above them, under a second long, and few notes — two
rising for "done", one for a touch. The reference is a kalimba or a felt-hammered marimba,
not a bell.

Two voices, so the app sounds like one thing:
  - "wood": a muted marimba bar — a sine with a faint 4th partial that dies very fast, so
    there is a soft knock and then only the pure note.
  - "felt": a kalimba / felt-piano note — a sine with a whisper of its octave, a slow soft
    attack and a short warm decay. It replaces the old bell for the moments worth marking.
Notes come from one major pentatonic scale an octave lower than before, so sounds that play
close together never clash, and everything is low-passed so nothing is sharp on a speaker.

Run from the repo root:  python3 tools/make-sounds.py
Writes androidApp/src/main/res/raw/sfx_*.wav and desktopApp/src/main/resources/sfx/sfx_*.wav.
"""
import os
import wave

import numpy as np

SR = 44100

# C major pentatonic, low and warm — about where a kalimba sits.
N = {
    "G3": 196.00, "A3": 220.00, "C4": 261.63, "D4": 293.66, "E4": 329.63,
    "G4": 392.00, "A4": 440.00, "C5": 523.25, "D5": 587.33, "E5": 659.25, "G5": 783.99,
}


def env(n, attack_ms, decay_ms):
    t = np.arange(n) / SR
    a = max(1, int(SR * attack_ms / 1000))
    e = np.exp(-t / (decay_ms / 1000))
    e[:a] *= 0.5 - 0.5 * np.cos(np.linspace(0, np.pi, a))  # raised-cosine fade-in
    return e


def wood(freq, dur_ms, decay_ms=140, level=1.0):
    n = int(SR * dur_ms / 1000)
    t = np.arange(n) / SR
    body = np.sin(2 * np.pi * freq * t) * env(n, 7, decay_ms)
    knock = 0.08 * np.sin(2 * np.pi * freq * 3.98 * t) * env(n, 3, decay_ms * 0.12)
    return level * (body + knock)


def felt(freq, dur_ms, decay_ms=260, level=1.0):
    n = int(SR * dur_ms / 1000)
    t = np.arange(n) / SR
    body = np.sin(2 * np.pi * freq * t) * env(n, 14, decay_ms)
    octave = 0.10 * np.sin(2 * np.pi * freq * 2.0 * t) * env(n, 12, decay_ms * 0.4)
    # A kalimba tine's faint, quickly gone overtone — just enough to sound like a thing.
    tine = 0.025 * np.sin(2 * np.pi * freq * 5.4 * t) * env(n, 6, decay_ms * 0.08)
    return level * (body + octave + tine)


def thump(freq, dur_ms, decay_ms=110, level=1.0):
    """
    A muffled wooden tap, the opposite of a bell (7.6.7, the user: "less of a bell sound"): the
    pitch drops into the note in the first moments (a mallet sinking into felt), a breath of
    filtered noise is the touch itself, and the note is gone in a tenth of a second instead of
    ringing on. No overtones above the octave.
    """
    n = int(SR * dur_ms / 1000)
    t = np.arange(n) / SR
    bend = freq * (1 + 0.35 * np.exp(-t / 0.012))
    phase = 2 * np.pi * np.cumsum(bend) / SR
    body = np.sin(phase) * env(n, 3, decay_ms)
    under = 0.18 * np.sin(phase / 2) * env(n, 3, decay_ms * 0.6)
    rng = np.random.default_rng(int(freq))
    noise = rng.standard_normal(n) * env(n, 1, 6)
    spec = np.fft.rfft(noise); f = np.fft.rfftfreq(n, 1 / SR); spec[f > 900] = 0
    touch = 0.35 * np.fft.irfft(spec, n) / (np.max(np.abs(np.fft.irfft(spec, n))) + 1e-9)
    return level * (body + under + touch * env(n, 1, 8))


def air(dur_ms, level=0.25, lo=600, hi=3200):
    """A soft breath of band-limited noise, for swipes."""
    n = int(SR * dur_ms / 1000)
    noise = np.random.default_rng(7).standard_normal(n)
    spec = np.fft.rfft(noise)
    f = np.fft.rfftfreq(n, 1 / SR)
    spec[(f < lo) | (f > hi)] = 0
    shaped = np.fft.irfft(spec, n)
    shaped /= np.max(np.abs(shaped)) + 1e-9
    t = np.linspace(0, 1, n)
    return level * shaped * np.sin(np.pi * t) ** 2  # swells in and out


def glide(f0, f1, dur_ms, decay_ms, level=1.0):
    """A wood note that slides a little — open goes up, close comes down."""
    n = int(SR * dur_ms / 1000)
    freq = np.linspace(f0, f1, n)
    phase = 2 * np.pi * np.cumsum(freq) / SR
    return level * np.sin(phase) * env(n, 4, decay_ms)


def seq(*parts, total_ms=None):
    """Places (offset_ms, signal) pieces on one timeline."""
    end = max(int(SR * off / 1000) + len(sig) for off, sig in parts)
    if total_ms:
        end = max(end, int(SR * total_ms / 1000))
    out = np.zeros(end)
    for off, sig in parts:
        s = int(SR * off / 1000)
        out[s:s + len(sig)] += sig
    return out


def room(x, amount=0.07):
    """A quiet, short room: a few early reflections that soften the end of each note."""
    out = np.concatenate([x, np.zeros(int(SR * 0.09))])
    for delay_ms, gain in ((17, 0.55), (29, 0.4), (43, 0.3), (61, 0.2)):
        d = int(SR * delay_ms / 1000)
        out[d:d + len(x)] += amount * gain * x
    return out


def finish(x, peak):
    x = room(x)
    # Warm low-pass (one pole, ~1.8 kHz, twice): nothing bright, nothing sharp.
    a = np.exp(-2 * np.pi * 1400 / SR)
    for _ in range(2):
        y = np.zeros_like(x)
        prev = 0.0
        for i, v in enumerate(x):
            prev = (1 - a) * v + a * prev
            y[i] = prev
        x = y
    # Trim the silent tail and fade the last 15 ms so it never clicks off.
    keep = np.nonzero(np.abs(x) > 1e-4 * np.max(np.abs(x)))[0]
    x = x[: keep[-1] + 1] if len(keep) else x
    fade = min(len(x), int(SR * 0.015))
    x[-fade:] *= np.linspace(1, 0, fade)
    return x / (np.max(np.abs(x)) + 1e-9) * peak


SOUNDS = {
    # A light touch: one muted tap, barely there.
    "tap": (lambda: thump(N["A4"] / 2, 60, decay_ms=22), 0.30),
    # Something added: two soft taps stepping up.
    "add": (lambda: seq((0, thump(N["E4"], 140, 70)), (70, thump(N["G4"], 160, 85))), 0.45),
    # Something finished, the one that should feel best: two warm taps rising, then quiet.
    "done": (lambda: seq((0, thump(N["C4"], 180, 95, 0.9)), (85, thump(N["G4"], 220, 120, 0.95))), 0.55),
    # Gone: two soft taps stepping down, darker.
    "delete": (lambda: seq((0, thump(N["G3"], 150, 75)), (80, thump(N["D4"] / 2 * 1.5, 170, 85))), 0.42),
    # Put back: the reverse of delete, quick and light.
    "undo": (lambda: seq((0, thump(N["D4"], 130, 65)), (70, thump(N["G4"], 150, 80))), 0.42),
    # A swipe: a breath of air, low and quiet.
    "swipe": (lambda: air(130, 1.0, lo=300, hi=1400), 0.20),
    # Opening a sheet: a small upward slide, short.
    "open": (lambda: glide(N["C4"], N["E4"], 110, 45), 0.28),
    # Closing it: the same, coming down.
    "close": (lambda: glide(N["E4"], N["C4"], 100, 40), 0.25),
    # Sending to Quado: a quick, quiet lift.
    "send": (lambda: seq((0, thump(N["G4"], 100, 45)), (55, thump(N["C5"], 120, 60, 0.8))), 0.36),
    # Quado's answer: two soft taps, a gentle "here you go".
    "reply": (lambda: seq((0, thump(N["E4"], 170, 90, 0.9)), (100, thump(N["A4"], 200, 105, 0.8))), 0.44),
    # A focus session starting: one low, round tap with its fifth.
    "timer_start": (lambda: seq((0, thump(N["C4"], 260, 150)), (0, thump(N["G4"], 260, 130, 0.45))), 0.46),
    # A focus session over: three falling taps, unhurried, none left ringing.
    "timer_end": (lambda: seq(
        (0, thump(N["C5"], 260, 150, 0.8)),
        (260, thump(N["A4"], 260, 150, 0.8)),
        (520, thump(N["E4"], 360, 210, 0.9)),
    ), 0.52),
    # Not possible: two soft, low, same taps, a shake of the head, not a buzzer.
    "nope": (lambda: seq((0, thump(N["E4"] / 2 * 1.5, 120, 55)), (120, thump(N["E4"] / 2 * 1.5, 130, 60))), 0.36),
    # Welcome: a short rising line of taps settling on a soft pair.
    "welcome": (lambda: seq(
        (0, thump(N["C4"], 300, 170, 0.8)),
        (160, thump(N["E4"], 300, 170, 0.8)),
        (320, thump(N["G4"], 320, 190, 0.8)),
        (480, thump(N["C5"], 420, 240, 0.75)),
        (480, thump(N["E4"], 420, 240, 0.35)),
    ), 0.52),
}


def write(path, x):
    pcm = (np.clip(x, -1, 1) * 32767).astype("<i2")
    with wave.open(path, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(pcm.tobytes())


if __name__ == "__main__":
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    targets = [os.path.join(root, "androidApp/src/main/res/raw"), os.path.join(root, "desktopApp/src/main/resources/sfx")]
    for name, (make, peak) in SOUNDS.items():
        x = finish(make(), peak)
        for t in targets:
            write(os.path.join(t, f"sfx_{name}.wav"), x)
        rms = float(np.sqrt(np.mean(x ** 2)))
        print(f"sfx_{name}.wav  {len(x) / SR * 1000:5.0f} ms  peak {peak:.2f}  rms {rms:.3f}")
