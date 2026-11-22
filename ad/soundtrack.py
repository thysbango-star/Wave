"""Original soundtrack for the Wave launch film — synthesised from scratch (no samples).
120 BPM, A minor. Every cue is locked to the animation timeline in ad.html.
Output: out/wave_ad_audio.wav (48 kHz stereo, exactly 30.000 s)."""
import numpy as np
from scipy.signal import butter, sosfilt, fftconvolve
import wave, os

SR = 48000
DUR = 30.0
N = int(SR * DUR)
rng = np.random.default_rng(7)
t_all = np.arange(N) / SR

L = np.zeros(N); R = np.zeros(N)          # main bus
PAD_L = np.zeros(N); PAD_R = np.zeros(N)  # ducked by the kick
FX_L = np.zeros(N); FX_R = np.zeros(N)    # sent to reverb

def note(n):  # MIDI → Hz
    return 440.0 * 2 ** ((n - 69) / 12)

def env(n, a, d, curve=4.0):
    x = np.arange(n) / SR
    e = np.minimum(1, x / max(a, 1e-4)) * np.exp(-np.maximum(0, x - a) * curve / max(d, 1e-4))
    return e

def lp(x, f, order=2):
    return sosfilt(butter(order, min(f, SR / 2 - 100) / (SR / 2), 'low', output='sos'), x)

def hp(x, f, order=2):
    return sosfilt(butter(order, f / (SR / 2), 'high', output='sos'), x)

def bp(x, f0, f1):
    return sosfilt(butter(2, [f0 / (SR / 2), f1 / (SR / 2)], 'band', output='sos'), x)

def place(sig, at, gain=1.0, pan=0.0, bus='main', send=0.0):
    i = int(at * SR)
    if i >= N: return
    sig = sig[: N - i] * gain
    l, r = np.cos((pan + 1) * np.pi / 4), np.sin((pan + 1) * np.pi / 4)
    tgt = {'main': (L, R), 'pad': (PAD_L, PAD_R)}[bus]
    tgt[0][i:i + len(sig)] += sig * l
    tgt[1][i:i + len(sig)] += sig * r
    if send:
        FX_L[i:i + len(sig)] += sig * l * send
        FX_R[i:i + len(sig)] += sig * r * send

def glide_sine(dur, f0, f1, k=6.0):
    n = int(dur * SR); x = np.arange(n) / SR
    f = f1 + (f0 - f1) * np.exp(-x * k)
    return np.sin(2 * np.pi * np.cumsum(f) / SR)

# ── instruments ─────────────────────────────────────────────────────────
def sub_pulse(dur=1.1):
    s = glide_sine(dur, 78, 41, 7) * env(len(glide_sine(dur, 78, 41)), .006, dur, 3.2)
    return s + .25 * lp(rng.standard_normal(len(s)), 300) * env(len(s), .02, .4, 6)

def kick(dur=.45, hard=1.0):
    s = glide_sine(dur, 150 * hard + 20, 46, 28)
    e = env(len(s), .001, dur, 5.5)
    click = hp(rng.standard_normal(len(s)), 2500) * env(len(s), .0005, .012, 1)
    return np.tanh(1.6 * s * e) + .12 * click

def hat(dur=.06, open_=False):
    n = int((.22 if open_ else dur) * SR)
    s = hp(rng.standard_normal(n), 7000, 4)
    return s * env(n, .0005, .22 if open_ else dur, 5)

def clap():
    n = int(.35 * SR); s = bp(rng.standard_normal(n), 900, 4200); e = np.zeros(n)
    for k, o in enumerate([0, .011, .022, .034]):
        i = int(o * SR); seg = env(n - i, .0008, .18 if k == 3 else .02, 5); e[i:] += seg * (1 if k == 3 else .7)
    return s * e * .8

def snare(v=1.0):
    n = int(.16 * SR); x = np.arange(n) / SR
    s = .5 * np.sin(2 * np.pi * 190 * x) * env(n, .001, .08, 5) + bp(rng.standard_normal(n), 1500, 7000) * env(n, .001, .12, 5)
    return s * v

def tick(f=3200, dur=.03):
    n = int(dur * SR); x = np.arange(n) / SR
    return np.sin(2 * np.pi * f * x) * env(n, .0003, dur, 6) + .3 * hp(rng.standard_normal(n), 5000) * env(n, .0002, .006, 1)

def pluck(f, dur=.35, bright=4000):
    n = int(dur * SR); x = np.arange(n) / SR
    saw = 2 * ((x * f) % 1) - 1
    s = lp(saw + .5 * np.sin(2 * np.pi * f * x), bright) * env(n, .002, dur, 6)
    return s

def bass(f, dur=.48):
    n = int(dur * SR); x = np.arange(n) / SR
    s = np.sin(2 * np.pi * f * x) + .35 * np.sin(2 * np.pi * 2 * f * x) * env(n, .002, .12, 4)
    return np.tanh(1.4 * s) * env(n, .004, dur, 3.4)

def pad_chord(notes, dur, a=1.5, rel=2.0, cutoff=2200, det=.18):
    n = int(dur * SR); x = np.arange(n) / SR; s = np.zeros(n)
    for m in notes:
        for d in (-det, 0, det):
            f = note(m + d / 10)
            s += (2 * ((x * f + rng.random()) % 1) - 1) * .5 + np.sin(2 * np.pi * f * x)
    s = lp(s / (len(notes) * 3), cutoff, 2)
    e = np.minimum(1, x / a) * np.minimum(1, np.maximum(0, (dur - x) / rel))
    return s * e

def noise_riser(dur, f0=300, f1=9000, curve=2.0):
    n = int(dur * SR); out = np.zeros(n); src = rng.standard_normal(n); chunk = int(.02 * SR)
    for i in range(0, n, chunk):
        p = i / n; fc = f0 * (f1 / f0) ** (p ** curve)
        seg = src[max(0, i - 2048): i + chunk]
        out[i:i + chunk] = lp(seg, fc)[-len(out[i:i + chunk]):]
    return out * np.linspace(0, 1, n) ** 2.2

def sweep_tone(dur, f0, f1, wave_='saw', cutoff=3000):
    n = int(dur * SR); x = np.arange(n) / SR; f = f0 * (f1 / f0) ** (x / dur)
    ph = np.cumsum(f) / SR
    s = (2 * (ph % 1) - 1) if wave_ == 'saw' else np.sin(2 * np.pi * ph)
    return lp(s, cutoff) * np.linspace(0, 1, n) ** 1.6

def whoosh(dur=.5, f=2500):
    n = int(dur * SR); s = bp(rng.standard_normal(n), f * .4, min(f * 2.4, 20000))
    x = np.linspace(0, 1, n); return s * np.sin(np.pi * x) ** 2

def chime(fs, dur=1.2):
    n = int(dur * SR); x = np.arange(n) / SR; s = np.zeros(n)
    for k, f in enumerate(fs):
        d = int(k * .07 * SR); seg = np.sin(2 * np.pi * f * x[: n - d]) * env(n - d, .002, dur, 5) + .3 * np.sin(2 * np.pi * 2 * f * x[: n - d]) * env(n - d, .001, .3, 5)
        s[d:] += seg
    return s / len(fs)

def boom(dur=3.0):
    s = glide_sine(dur, 90, 32, 3.5) * env(int(dur * SR), .004, dur, 2.6)
    body = lp(rng.standard_normal(len(s)), 180) * env(len(s), .01, 1.2, 4)
    return np.tanh(1.3 * s) + .5 * body

# ── 0–4  THE PULSE ──────────────────────────────────────────────────────
for p in [0.95, 1.75, 2.45, 3.05]:
    place(sub_pulse(), p, .9, 0, send=.15)
air = lp(rng.standard_normal(int(9 * SR)), 900) * .25
air *= np.clip(np.linspace(-.1, 1.4, len(air)), 0, 1) * np.clip(np.linspace(1.6, 0, len(air)), 0, 1)
place(air, 0.3, .35, -.3, 'pad', send=.4); place(air[::-1].copy(), 0.3, .35, .3, 'pad', send=.4)
place(pad_chord([45, 52, 57, 60, 64], 8.2, a=3.0, rel=2.5, cutoff=900), 0.6, .26, 0, 'pad', send=.5)

# ── 4–8  THE WAVE REVEAL ─────────────────────────────────────────────────
place(noise_riser(2.9, 250, 8000), 3.3, .32, 0, send=.3)
place(sweep_tone(2.9, 110, 440, cutoff=2400), 3.3, .16, -.2, send=.3)
place(sweep_tone(2.9, 165, 660, cutoff=2400), 3.3, .12, .2, send=.3)
for i, at in enumerate([3.95, 4.08, 4.21, 4.34]):  # bars rising
    place(pluck(note(57 + [0, 3, 7, 12][i]), .5, 2500), at, .16, -.4 + i * .27, send=.35)
place(boom(3.2), 6.2, .95, 0, send=.35)          # logo becomes crisp
place(hp(rng.standard_normal(int(.25 * SR)), 3000) * env(int(.25 * SR), .001, .25, 7), 6.2, .25, 0, send=.6)
place(pad_chord([45, 57, 60, 64, 71], 2.2, a=.02, rel=1.8, cutoff=3200), 6.2, .30, 0, 'pad', send=.6)
place(whoosh(.55, 3500), 6.4, .25, .3, send=.3)  # headline
place(whoosh(.8, 1800), 7.55, .35, -.2, send=.4) # liquid dissolve

# ── beat & harmony 8–25 ──────────────────────────────────────────────────
prog = [(45, [57, 60, 64]), (41, [53, 57, 60]), (48, [55, 60, 64]), (43, [55, 59, 62])]  # Am F C G
for bar in range(int((26 - 8) / 2)):
    at = 8 + bar * 2.0; root, chord = prog[bar % 4]
    lvl = .22 if at < 14 else .26
    place(pad_chord([c - 12 for c in chord] + chord, 2.05, a=.4, rel=.6, cutoff=1400 if at < 14 else 2400), at, lvl, 0, 'pad', send=.35)
    for b in range(4):
        bt = at + b * .5
        if at >= 14 or b in (0, 2):
            place(bass(note(root - 12 if b != 3 else root - 5), .45), bt, .42 if at >= 14 else .34)
for b in range(int((26.5 - 8) / .5)):
    bt = 8 + b * .5
    if bt < 14:
        if b % 2 == 0: place(kick(hard=.8), bt, .7)
        if bt >= 9.0: place(hat(), bt + .25, .10, .25)
    else:
        place(kick(), bt, .85)
        if b % 2 == 1: place(clap(), bt, .34, 0, send=.25)
        for s in range(4):
            if s: place(hat(.04), bt + s * .125, .05 + (.03 if s == 2 else 0), .3 - s * .15)
        if 20 <= bt < 25:  # creator lift: arpeggio
            root, chord = prog[int((bt - 8) // 2) % 4]
            for s in range(4):
                place(pluck(note(chord[s % 3] + 12), .22, 5000), bt + s * .125, .07, -.5 + s * .33, send=.3)

# discovery: search typing + results
for i in range(10): place(tick(2800 + (i % 3) * 300, .02), 10.6 + i * .075, .12, .2)
place(chime([note(76), note(81)], .9), 11.2, .12, 0, send=.4)
place(whoosh(.9, 1500), 11.35, .22, 0, send=.3)          # cards reorganise
place(noise_riser(.85, 400, 9000, 1.4), 13.15, .3, 0, send=.3)  # cover expands
place(boom(1.4), 14.0, .45, 0, send=.2)

# player
for k in range(6): place(tick(2200 + k * 180, .025), 14.95 + k * .11, .13, -.3 + k * .12)
place(tick(1500, .05), 15.6, .2)                         # play press
place(whoosh(.5, 2600), 16.75, .22, .4, send=.3)          # track swipe
place(pad_chord([57, 60, 64, 69, 72], 1.6, a=.05, rel=1.2, cutoff=4200), 17.0, .22, 0, 'pad', send=.5)  # "every mood"
for k in range(60):  # particle shimmer
    place(np.sin(2 * np.pi * (2000 + rng.random() * 4000) * np.arange(int(.08 * SR)) / SR) * env(int(.08 * SR), .002, .08, 5),
          19.0 + rng.random() * 1.4, .025, rng.random() * 2 - 1, send=.6)

# creators
place(whoosh(.45, 2000), 20.55, .25, -.3)
up = sweep_tone(.85, 520, 1040, 'sine', 6000) * .7; place(up, 21.0, .14, 0, send=.3)        # upload progress
place(chime([note(76), note(81), note(88)], 1.4), 21.9, .2, 0, send=.5)                        # uploaded ✓
place(whoosh(.45, 4000), 21.65, .2, .3)                                                        # artwork reveal
for k in range(3): place(tick(2600, .02), 22.05 + k * .17, .13)
place(tick(1800, .05), 23.3, .25); place(chime([note(81), note(88)], .8), 23.35, .14, .2, send=.5)  # PRIVATE → PUBLIC
place(whoosh(.75, 2400), 23.85, .3, 0, send=.4)                                                # publish
place(kick(.3, .6), 24.55, .3)

# ── 25–27 build, 27 drop, 27.18 final impact ─────────────────────────────
place(noise_riser(2.0, 300, 12000, 1.6), 25.0, .4, 0, send=.3)
place(sweep_tone(2.0, 220, 1320, cutoff=5000), 25.0, .12, -.2, send=.3)
place(sweep_tone(2.0, 330, 1980, cutoff=5000), 25.0, .09, .2, send=.3)
at, gap = 25.5, .25
while at < 26.95:
    place(snare(min(1, .35 + (at - 25.5))), at, .25, 0, send=.2); at += gap; gap = max(.045, gap * .86)

DRY_FINAL_L = np.zeros(N); DRY_FINAL_R = np.zeros(N)
def place_final(sig, at, gain, pan=0):
    i = int(at * SR); sig = sig[: N - i] * gain
    l, r = np.cos((pan + 1) * np.pi / 4), np.sin((pan + 1) * np.pi / 4)
    DRY_FINAL_L[i:i + len(sig)] += sig * l; DRY_FINAL_R[i:i + len(sig)] += sig * r

place_final(boom(2.8), 27.18, 1.0)
place_final(hp(rng.standard_normal(int(.4 * SR)), 2500) * env(int(.4 * SR), .001, .4, 6), 27.18, .3)
fin = pad_chord([33, 45, 52, 57, 59, 64, 71], 2.82, a=.03, rel=2.2, cutoff=3600)
place_final(fin, 27.18, .42, 0)
place_final(chime([note(81), note(88), note(93)], 2.2), 27.6, .10, .2)
place_final(np.sin(2 * np.pi * note(81) * np.arange(int(.9 * SR)) / SR) * env(int(.9 * SR), .003, .9, 5), 29.15, .10, -.1)  # final pulse

# ── mix ──────────────────────────────────────────────────────────────────
def reverb(x, seconds=2.6, seed=1):
    r = np.random.default_rng(seed); n = int(seconds * SR)
    ir = r.standard_normal(n) * np.exp(-np.arange(n) / SR * 6.5 / seconds)
    ir = lp(ir, 6000); ir /= np.sqrt(np.sum(ir ** 2))
    return fftconvolve(x, ir)[: len(x)]

# kick ducking on the pad bus (from 8s)
duck = np.ones(N)
for b in range(int((26.5 - 8) / .5)):
    bt = 8 + b * .5
    if bt < 14 and b % 2: continue
    i = int(bt * SR); n = int(.42 * SR)
    duck[i:i + n] = np.minimum(duck[i:i + n], 1 - .55 * np.exp(-np.arange(min(n, N - i)) / SR * 9))
mixL = L + PAD_L * duck + .5 * reverb(FX_L + PAD_L * .4, seed=1)
mixR = R + PAD_R * duck + .5 * reverb(FX_R + PAD_R * .4, seed=2)

# 27.00–27.18: the audio drop (silence), then the final impact with its own big tail
gate = np.ones(N); a, b = int(27.0 * SR), int(27.18 * SR)
gate[a - int(.012 * SR):a] = np.linspace(1, 0, int(.012 * SR)); gate[a:] = 0
mixL *= gate; mixR *= gate
mixL += DRY_FINAL_L + .7 * reverb(DRY_FINAL_L, 3.5, 3)
mixR += DRY_FINAL_R + .7 * reverb(DRY_FINAL_R, 3.5, 4)

mixL = hp(mixL, 28); mixR = hp(mixR, 28)
peak = max(np.abs(mixL).max(), np.abs(mixR).max())
mixL, mixR = np.tanh(1.25 * mixL / peak) / np.tanh(1.25), np.tanh(1.25 * mixR / peak) / np.tanh(1.25)
fade = np.ones(N); fade[-int(.35 * SR):] = np.linspace(1, 0, int(.35 * SR)) ** 2
mixL *= fade * .89; mixR *= fade * .89

os.makedirs('out', exist_ok=True)
pcm = (np.stack([mixL, mixR], 1) * 32767).astype(np.int16)
with wave.open('out/wave_ad_audio.wav', 'wb') as w:
    w.setnchannels(2); w.setsampwidth(2); w.setframerate(SR); w.writeframes(pcm.tobytes())
print('wrote out/wave_ad_audio.wav', pcm.shape[0] / SR, 's')
