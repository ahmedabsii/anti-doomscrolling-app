#!/usr/bin/env python3
"""Renders Sip's zen sounds: the cooldown loop and the two notification chimes.

Everything here is synthesised, so a sound can be re-tuned below and rendered again:

    python3 tools/sound/zen.py                  # every candidate, into tools/sound/build/
    python3 tools/sound/zen.py --only loop      # just the loop candidates (or: chimes)
    python3 tools/sound/zen.py --install d a a  # copy the chosen loop, warning and ready candidates into res/raw

The loop (sound_zen.ogg) is exactly 100 s: ten breaths of 4 s in and 6 s out, starting at the top of an in-breath,
the same clock as Breath.kt. CooldownSound seeks to elapsedRealtime mod the duration, so the bowl lands on each
in-breath and the hummed "om" on each out-breath. Every layer is built to repeat exactly over the loop (frequencies
on a 0.01 Hz grid, filters and reverb applied circularly, decaying strikes wrapped onto the start), so it has no seam.
Its loudness is set against sound_river.ogg (level_db dB from it), so MAX_VOLUME in CooldownSound.kt can stay as it is.

Needs python3 with numpy and scipy, and ffmpeg (with libvorbis) on the PATH.
"""

from __future__ import annotations

import argparse
import re
import shutil
import subprocess
import tempfile
from dataclasses import dataclass, field
from pathlib import Path

import numpy as np
from scipy.io import wavfile
from scipy.signal import fftconvolve

SR = 44_100
LOOP_S = 100
N = SR * LOOP_S
BREATH_S = 10.0
IN_S = 4.0

ROOT = Path(__file__).resolve().parents[2]
RAW = ROOT / "app/src/main/res/raw"
REFERENCE = RAW / "sound_river.ogg"
OUT = Path(__file__).resolve().parent / "build"

# Used when sound_river.ogg is gone: its measured integrated loudness.
REFERENCE_LUFS = -25.9
CHIME_LUFS = -18.0
PEAK_CEILING = 10 ** (-1.0 / 20)


# ---------------------------------------------------------------- helpers

def on_grid(hz: float) -> float:
    """The nearest frequency that fits a whole number of cycles in the loop, so a held tone never clicks at the seam."""
    return round(hz * LOOP_S) / LOOP_S


def smoothstep(x):
    x = np.clip(x, 0.0, 1.0)
    return x * x * (3 - 2 * x)


def breath_level(t):
    """How full the breath is, from 0 to 1, exactly as breathLevel() in Breath.kt."""
    at = np.mod(t, BREATH_S)
    progress = np.where(at < IN_S, at / IN_S, 1 - (at - IN_S) / (BREATH_S - IN_S))
    return smoothstep(progress)


def pan(mono, position):
    """Constant-power pan, position from -1 (left) to 1 (right)."""
    angle = (position + 1) * np.pi / 4
    return np.stack([mono * np.cos(angle), mono * np.sin(angle)])


def fade(c, on, attack, off, release):
    """An envelope over the cycle time c: rises from `on` over `attack`, falls to nothing at `off` over `release`."""
    rise = np.clip((c - on) / attack, 0, 1)
    fall = np.clip((off - c) / release, 0, 1)
    return 0.5 - 0.5 * np.cos(np.pi * np.minimum(rise, fall))


def slow_noise(rng, n, max_hz):
    """A smooth random curve, mean 0 and spread 1, that repeats exactly every n samples."""
    spec = np.zeros(n // 2 + 1, complex)
    top = max(1, int(max_hz * n / SR))
    spec[1 : top + 1] = rng.normal(size=top) + 1j * rng.normal(size=top)
    curve = np.fft.irfft(spec, n)
    return curve / curve.std()


def circular(x, response):
    """Filters x by a frequency response, treating x as one period of a loop."""
    return np.fft.irfft(np.fft.rfft(x) * response, x.shape[-1])


def high_pass(f, corner):
    """Two-pole high pass: phone speakers can't play the deep bass, so don't spend loudness on it."""
    return (f / corner) ** 2 / np.sqrt(1 + (f / corner) ** 4)


def PHONE(f):
    """Roughly what a phone's small speaker leaves of a sound: little below 350 Hz."""
    return high_pass(f, 350.0) ** 2


# ---------------------------------------------------------------- voices

# Formants (centre Hz, bandwidth Hz, level) of a low male voice. They act in parallel, as band passes, which keeps
# more of the upper harmonics than a cascade would: a phone speaker plays little below 350 Hz, so they carry the voice.
VOWELS = {
    "o": [(430, 80, 1.0), (780, 100, 0.7), (2500, 160, 0.12), (3300, 220, 0.06)],
    "m": [(260, 70, 1.0), (1000, 220, 0.2), (2200, 300, 0.09), (3000, 350, 0.04)],
}


def band_pass(f, centre, width):
    """A formant as a two-pole band pass, 1 at its centre."""
    return 1j * f * width / (centre**2 - f**2 + 1j * f * width)


def vowel_shape(f, vowel):
    return sum(level * band_pass(f, centre, width) for centre, width, level in VOWELS[vowel])


def vowel_response(f, vowel, f0):
    # Scale each mouth shape to the same loudness on a hummed note, so the morph changes colour, not level.
    harmonics = np.arange(1, int(4000 / f0)) * f0
    weight = np.sqrt(np.sum(np.abs(vowel_shape(harmonics, vowel)) ** 2 / np.arange(1, len(harmonics) + 1) ** 2.4))
    return vowel_shape(f, vowel) / weight


def glottal(freq, rng, top_hz=4000.0, tilt=1.2, breath=0.025):
    """A buzz from the vocal folds: band-limited harmonics falling off by k^-tilt, plus a little breath.
    A steeper tilt (2.5 or so) leaves a soft, rounded hum with no buzz in it."""
    cycles = np.concatenate(([0.0], np.cumsum(freq[:-1]))) / SR
    source = np.zeros_like(freq)
    for k in range(1, int(top_hz / freq.mean())):
        source += np.sin(2 * np.pi * k * cycles) / k**tilt
    return source + breath * rng.normal(size=len(freq))


@dataclass
class Singer:
    hz: float
    gain: float = 1.0
    position: float = 0.0
    late: float = 0.0  # seconds after the out-breath starts


def sung_pitch(c, singer, rng, n, onset):
    """Pitch over the loop: a small scoop into each note, a gentle vibrato that grows, and a slow wander."""
    since = np.mod(c - onset, BREATH_S)
    scoop = -0.012 * np.exp(-since / 0.22)
    vibrato = 0.0035 * smoothstep((since - 1.0) / 1.5) * np.sin(2 * np.pi * 4.8 * since + rng.uniform(0, 6.28))
    wander = 0.0012 * slow_noise(rng, n, 0.25)
    deviation = scoop + vibrato + wander
    # A mean of exactly zero keeps a whole number of cycles in the loop, so the phase meets itself at the seam.
    return on_grid(singer.hz) * (1 + deviation - deviation.mean())


def om_choir(t, singers, rng, open_until=6.4, closed_by=7.6, onset=IN_S + 0.05, release_end=9.7, tilt=1.2):
    """Hummed "om" on each out-breath: the mouth starts open on "o" and closes to "mmm". Returns (2, n)."""
    n = len(t)
    c = np.mod(t, BREATH_S)
    f = np.fft.rfftfreq(n, 1 / SR)
    buses = {"o": np.zeros((2, n)), "m": np.zeros((2, n))}
    closing = smoothstep((c - open_until) / max(closed_by - open_until, 1e-3))
    for singer in singers:
        start = onset + singer.late
        env = fade(c, start, 0.7, release_end - 0.15 * singer.late, 1.6)
        top = 4000.0 if tilt < 2 else 1500.0
        source = glottal(sung_pitch(c, singer, rng, n, start), rng, top, tilt, 0.025 if tilt < 2 else 0.004)
        source *= env * singer.gain
        buses["o"] += pan(source * (1 - closing), singer.position)
        buses["m"] += pan(source * closing, singer.position)
    f0 = np.mean([s.hz for s in singers])
    mouth = vowel_response(f, "o", f0) * 0.85
    lips = vowel_response(f, "m", f0)
    return circular(buses["o"], mouth) + circular(buses["m"], lips)


# ---------------------------------------------------------------- bowls and water

# Partials of a singing bowl: (ratio to the fundamental, level, seconds to fade by 60 dB, beat Hz).
# The ratios are the bowl's own, not a harmonic series, and each partial is a slightly detuned pair that beats.
BOWL = [
    (1.000, 1.00, 16.0, 0.55),
    (2.760, 0.50, 9.0, 1.10),
    (5.120, 0.22, 5.0, 1.70),
    (8.380, 0.09, 2.8, 2.30),
    (12.25, 0.035, 1.6, 3.10),
]


def bowl(f0, seconds, rng, strike=1.0, ring=1.0, brightness=1.0, beating=1.0, thud=1.0):
    """One soft mallet strike on a bowl. Returns (2, n)."""
    n = int(seconds * SR)
    t = np.arange(n) / SR
    out = np.zeros((2, n))
    for i, (ratio, level, t60, beat) in enumerate(BOWL):
        hz = f0 * ratio
        if hz > 9000:
            continue
        decay = np.exp(-6.91 * t / (t60 * ring))
        level *= brightness ** i
        for side, position in ((-1, -0.35 + 0.1 * i), (1, 0.35 - 0.1 * i)):
            tone = np.sin(2 * np.pi * (hz + side * beating * beat / 2) * t + rng.uniform(0, 2 * np.pi))
            out += pan(tone * decay * level * 0.5, position)
    out *= 1 - np.exp(-t / 0.006)  # felt mallet: no click
    thump = rng.normal(size=n) * np.exp(-t / 0.012) * 0.04 * thud
    thump = np.convolve(thump, np.hanning(41) / 20, mode="same")
    out += pan(thump, 0.0)
    return out * strike


def drop(seconds, rng, hz=None):
    """A water drop: a tiny bubble ringing with a quick upward chirp. Returns (2, n)."""
    n = int(seconds * SR)
    t = np.arange(n) / SR
    hz = hz or rng.uniform(700, 1400)
    rise = rng.uniform(8, 16)  # the pitch climbs as the bubble rises
    cycles = hz * (t + rise * t * t / 2)
    tone = np.sin(2 * np.pi * cycles) * np.exp(-t / rng.uniform(0.012, 0.022)) * (1 - np.exp(-t / 0.0007))
    return pan(tone, rng.uniform(-0.6, 0.6))


def place(track, sound, at_s, wrap):
    """Adds a sound into a track at a time; in the loop, whatever runs past the end comes back at the start."""
    start = int(at_s * SR)
    n = track.shape[1]
    length = sound.shape[1]
    if wrap:
        index = (start + np.arange(length)) % n
        np.add.at(track, (slice(None), index), sound)
    else:
        end = min(n, start + length)
        track[:, start:end] += sound[:, : end - start]


# ---------------------------------------------------------------- drone, stream, room

def drone(t, root, rng, partials=((2, 0.5), (3, 1.0), (4, 0.9), (6, 0.5), (8, 0.25))):
    """A warm held chord on the root's 2nd to 4th harmonics (and a touch of 6th and 8th), each a slow chorus."""
    out = np.zeros((2, len(t)))
    for harmonic, level in partials:
        for detune, position in ((-0.07, -0.5), (0.0, 0.0), (0.06, 0.5)):
            hz = on_grid(root * harmonic + detune)
            out += pan(np.sin(2 * np.pi * hz * t + rng.uniform(0, 2 * np.pi)) * level, position)
    swell = 0.82 + 0.18 * breath_level(t)
    wander = 1 + 0.06 * slow_noise(rng, len(t), 0.08)
    return out * swell * wander


def stream(t, rng):
    """A faint brook far off: shaped noise, made to babble by a quick random flutter."""
    n = len(t)
    f = np.fft.rfftfreq(n, 1 / SR)
    centre = 1300.0
    shape = np.exp(-0.5 * (np.log2(np.maximum(f, 1) / centre) / 0.9) ** 2)
    out = np.zeros((2, n))
    for ch in range(2):
        water = circular(rng.normal(size=n), shape)
        babble = np.clip(1 + 0.55 * slow_noise(rng, n, 9.0), 0, None)
        drift = 1 + 0.25 * slow_noise(rng, n, 0.05)
        out[ch] = water * babble * drift
    return out


def room_ir(rng, seconds=3.2, t60=2.6, predelay=0.025):
    """A quiet hall: noise fading out, the highs sooner than the lows. Returns (2, n)."""
    n = int(seconds * SR)
    t = np.arange(n) / SR
    f = np.fft.rfftfreq(n, 1 / SR)
    lows = 1 / np.sqrt(1 + (f / 2200) ** 4)
    ir = np.zeros((2, n))
    for ch in range(2):
        noise = rng.normal(size=n)
        low = np.fft.irfft(np.fft.rfft(noise) * lows, n)
        high = noise - low
        ir[ch] = low * np.exp(-6.91 * t / t60) + 0.4 * high * np.exp(-6.91 * t / (t60 * 0.35))
        ir[ch] *= smoothstep(t / 0.03)
        ir[ch] /= np.sqrt(np.sum(ir[ch] ** 2))
    return np.concatenate([np.zeros((2, int(predelay * SR))), ir], axis=1)


def reverb_loop(x, ir, wet):
    response = np.fft.rfft(ir, x.shape[1])
    return x + wet * circular(x, response)


def reverb_once(x, ir, wet):
    tail = np.stack([fftconvolve(x[ch], ir[ch])[: x.shape[1]] for ch in range(2)])
    return x + wet * tail


# ---------------------------------------------------------------- loudness and files

def write_wav(path, x):
    wavfile.write(path, SR, np.ascontiguousarray(x.T, dtype=np.float32))


def loudness(path) -> float:
    """Integrated loudness in LUFS, from ffmpeg's EBU R128 meter."""
    log = subprocess.run(
        ["ffmpeg", "-hide_banner", "-nostats", "-i", str(path), "-af", "ebur128", "-f", "null", "-"],
        capture_output=True, text=True, check=True,
    ).stderr
    return float(re.findall(r"I:\s+(-?[\d.]+) LUFS", log)[-1])


def phone_loudness(path) -> float:
    """Integrated loudness after a 350 Hz high pass: closer to what a phone speaker actually plays."""
    log = subprocess.run(
        ["ffmpeg", "-hide_banner", "-nostats", "-i", str(path),
         "-af", "highpass=f=350,highpass=f=350,ebur128", "-f", "null", "-"],
        capture_output=True, text=True, check=True,
    ).stderr
    return float(re.findall(r"I:\s+(-?[\d.]+) LUFS", log)[-1])


def loudness_of(x, scratch) -> float:
    path = Path(scratch) / "measure.wav"
    write_wav(path, x)
    return loudness(path)


def encode(x, path, target_lufs, scratch):
    """Sets x to the target loudness, keeps its peaks under -1 dBFS, and writes 44.1 kHz stereo Vorbis."""
    x = x * 10 ** ((target_lufs - loudness_of(x, scratch)) / 20)
    peak = np.abs(x).max()
    if peak > PEAK_CEILING:
        print(f"  note: {path.name} peaks at {20 * np.log10(peak):.1f} dBFS, softly limited")
        x = np.tanh(x / PEAK_CEILING) * PEAK_CEILING
    wav = Path(scratch) / "encode.wav"
    write_wav(wav, x)
    subprocess.run(
        ["ffmpeg", "-hide_banner", "-loglevel", "error", "-y", "-i", str(wav),
         "-c:a", "libvorbis", "-q:a", "5", "-ar", str(SR), "-ac", "2", str(path)],
        check=True,
    )
    duration = float(subprocess.run(
        ["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", str(path)],
        capture_output=True, text=True, check=True,
    ).stdout)
    print(f"  {path.name}: {duration:.3f} s, {loudness(path):.1f} LUFS ({phone_loudness(path):.1f} through a phone"
          f" speaker), peak {20 * np.log10(np.abs(x).max()):.1f} dBFS")


def seam_jump(x) -> float:
    """How big the step across the loop point is, against the largest step anywhere inside it (1 or less is seamless)."""
    steps = np.abs(np.diff(x, axis=1)).max()
    across = np.abs(x[:, 0] - x[:, -1]).max()
    return across / steps


# ---------------------------------------------------------------- the loop

@dataclass
class Loop:
    """One candidate for the cooldown loop. Layer levels are loudness relative to each other, in LU."""

    name: str
    about: str
    root: float  # the drone's root; it is heard through its 2nd to 4th harmonics
    singers: list[Singer]
    bowls: list[float]  # bowl pitches, taking turns breath by breath
    voice_db: float = 0.0
    bowl_db: float = -2.0
    drone_db: float | None = -8.0
    stream_db: float | None = None  # a synthesised brook (off when the recorded river is mixed in)
    river_db: float | None = -18.0  # the recorded river (sound_river.ogg), relative to the zen, in LU
    open_until: float = 6.4  # when the "o" starts closing to "mmm", in seconds into the breath
    closed_by: float = 7.6
    # Gentleness: a voice tilt of 2.5 or so hums without buzz; bowls can ring every few breaths, darker, beating slower.
    voice_tilt: float = 1.2
    voice_wet: float = 0.45
    bowl_every: int = 1
    bowl_brightness: float = 1.0
    bowl_beating: float = 1.0
    bowl_thud: float = 1.0
    level_db: float = 0.0  # overall loudness against sound_river.ogg
    strikes: list[float] = field(default_factory=lambda: [1.0, 0.8, 0.9, 0.75, 0.95, 0.85, 0.8, 0.9, 0.75, 0.85])
    seed: int = 7


D2, A2, D3, A3, D4, A4 = 73.42, 110.0, 146.83, 220.0, 293.66, 440.0

LOOPS = {
    # The first pass (a loud om choir) felt intense on the phone; these are the quiet ones the user asked for.
    "d": Loop(
        "d", "still: a soft pure drone, and a dark bowl every second in-breath, ringing slowly; no voices",
        root=D2, singers=[], bowls=[D4],
        bowl_db=0.0, drone_db=-3.0, bowl_every=2, bowl_brightness=0.45, bowl_beating=0.35, bowl_thud=0.0,
        level_db=-4.0, seed=31,
    ),
    "e": Loop(
        "e", "far hum: one rounded hum, far away, on each out-breath, a soft drone, and a dark bowl every second breath",
        root=D2, singers=[Singer(D3, 1.0, 0.0, 0.0)], bowls=[A3],
        voice_db=-2.0, bowl_db=0.0, drone_db=-4.0, voice_tilt=2.6, voice_wet=0.9, open_until=4.0, closed_by=4.1,
        bowl_every=2, bowl_brightness=0.45, bowl_beating=0.35, bowl_thud=0.0, river_db=-27.0, level_db=-4.0,
        seed=37,  # chosen: the river sits 27 LU under the zen, just a trace
    ),
    "f": Loop(
        "f", "bowls only: two dark bowls (D and A) take turns every in-breath over the faint river; no drone, no voices",
        root=D2, singers=[], bowls=[D4, A3],
        bowl_db=0.0, drone_db=None, bowl_brightness=0.4, bowl_beating=0.3, bowl_thud=0.0, river_db=-14.0,
        strikes=[0.8, 0.7, 0.75, 0.65, 0.8, 0.7, 0.75, 0.65, 0.8, 0.7], level_db=-5.0, seed=41,
    ),
}


def render_loop(spec: Loop, scratch) -> np.ndarray:
    rng = np.random.default_rng(spec.seed)
    t = np.arange(N) / SR
    room = room_ir(rng)

    layers = {}
    if spec.singers:
        layers["voice"] = reverb_loop(om_choir(
            t, spec.singers, rng, spec.open_until, spec.closed_by, tilt=spec.voice_tilt), room, spec.voice_wet)
    bowls = np.zeros((2, N))
    for breath in range(0, int(LOOP_S / BREATH_S), spec.bowl_every):
        hz = spec.bowls[(breath // spec.bowl_every) % len(spec.bowls)]
        struck = bowl(hz, 30.0, rng, strike=spec.strikes[breath], brightness=spec.bowl_brightness,
                      beating=spec.bowl_beating, thud=spec.bowl_thud)
        place(bowls, struck, breath * BREATH_S, wrap=True)
    layers["bowl"] = reverb_loop(bowls, room, 0.35)
    if spec.drone_db is not None:
        layers["drone"] = reverb_loop(drone(t, spec.root, rng), room, 0.2)
    if spec.stream_db is not None:
        layers["stream"] = stream(t, rng)

    # Layers are balanced as a phone speaker plays them, so nothing that matters hides in bass the phone can't play.
    levels = {"voice": spec.voice_db, "bowl": spec.bowl_db, "drone": spec.drone_db, "stream": spec.stream_db}
    f = np.fft.rfftfreq(N, 1 / SR)
    mix = np.zeros((2, N))
    for name, layer in layers.items():
        heard = loudness_of(circular(layer, PHONE(f)), scratch)
        mix += layer * 10 ** ((levels[name] - 20 - heard) / 20)
    mix = circular(mix, high_pass(f, 150.0))
    if spec.river_db is not None:
        # The river recording is also a 100 s loop on the breath clock, so it lines up sample for sample.
        river = recorded(REFERENCE)
        mix += river * 10 ** ((loudness_of(mix, scratch) + spec.river_db - loudness_of(river, scratch)) / 20)
    return mix


def recorded(path) -> np.ndarray:
    """Decodes a 100 s loop to (2, N) floats."""
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", str(path), "-ar", str(SR), "-ac", "2", "-f", "f32le", "-"],
                         capture_output=True, check=True).stdout
    x = np.frombuffer(raw, np.float32).reshape(-1, 2).T.astype(float)
    return np.pad(x, ((0, 0), (0, max(0, N - x.shape[1]))))[:, :N]


# ---------------------------------------------------------------- the chimes

CHIME_S = 2.2


def finish_chime(x):
    """Lets the chime ring out but ends it softly at CHIME_S, well inside 2.5 s."""
    t = np.arange(x.shape[1]) / SR
    return x * (1 - smoothstep((t - (CHIME_S - 0.6)) / 0.6))


def hum(seconds, rng, singers):
    """A short closed-lip hum under a chime."""
    n = int(seconds * SR)
    t = np.arange(n) / SR
    f = np.fft.rfftfreq(n, 1 / SR)
    out = np.zeros((2, n))
    env = fade(t, 0.0, 0.25, seconds - 0.05, 1.1)
    for singer in singers:
        freq = singer.hz * (1 - 0.01 * np.exp(-t / 0.15) + 0.002 * np.sin(2 * np.pi * 4.6 * t) * smoothstep(t - 0.4))
        out += pan(glottal(freq, rng) * env * singer.gain, singer.position)
    return circular(out, vowel_response(f, "m", np.mean([s.hz for s in singers])))


def chime(kind: str, variant: str, scratch) -> np.ndarray:
    rng = np.random.default_rng({"warning": 101, "ready": 202}[kind] + ord(variant))
    n = int(CHIME_S * SR)
    room = room_ir(rng, seconds=2.0, t60=1.6)
    out = np.zeros((2, n))
    if kind == "warning":
        # One soft bowl: a gentle "two minutes left".
        hz = {"a": 587.33, "b": 587.33, "c": 440.0}[variant]
        place(out, bowl(hz, CHIME_S, rng, ring=0.35, brightness=0.8), 0.02, wrap=False)
        if variant == "b":
            for at, pitch in ((0.32, 1250), (0.61, 980), (0.93, 1420)):
                place(out, drop(0.2, rng, pitch) * 0.55, at, wrap=False)
    else:
        # Two rising bowl notes, a fifth apart: "the cooldown is over".
        low, high = {"a": (440.0, 659.25), "b": (440.0, 659.25), "c": (392.0, 587.33)}[variant]
        place(out, bowl(low, CHIME_S, rng, ring=0.35, brightness=0.8) * 0.85, 0.02, wrap=False)
        place(out, bowl(high, CHIME_S, rng, ring=0.3, brightness=0.75), 0.42, wrap=False)
        if variant in ("a", "c"):
            singers = [Singer(A2 if variant == "a" else 98.0, 1.0, -0.2), Singer(low / 2, 0.6, 0.25)]
            murmur = hum(CHIME_S, rng, singers)
            peak = np.abs(out).max()
            out += murmur / np.abs(murmur).max() * peak * 0.35
        else:
            for at, pitch in ((0.18, 1100), (0.66, 1350), (0.9, 900), (1.2, 1500)):
                place(out, drop(0.2, rng, pitch) * 0.5, at, wrap=False)
    out = reverb_once(out, room, 0.4)
    f = np.fft.rfftfreq(n, 1 / SR)
    return finish_chime(circular(out, high_pass(f, 120.0)))


CHIMES = {
    ("warning", "a"): "one soft D bowl",
    ("warning", "b"): "the same D bowl with three water drops",
    ("warning", "c"): "one lower A bowl, darker",
    ("ready", "a"): "A then E bowls rising, over a short closed-lip hum",
    ("ready", "b"): "A then E bowls rising, with four water drops",
    ("ready", "c"): "G then D bowls rising, over a deeper hum",
}


# ---------------------------------------------------------------- main

def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--only", choices=["loop", "chimes"], help="render just the loop or just the chimes")
    parser.add_argument("--out", type=Path, default=OUT, help=f"where candidates go (default {OUT})")
    parser.add_argument("--install", nargs=3, metavar=("LOOP", "WARNING", "READY"),
                        help="copy these rendered candidates into res/raw as sound_zen, chime_warning and chime_ready")
    args = parser.parse_args()

    if args.install:
        loop, warning, ready = args.install
        for source, target in (
            (f"sound_zen_{loop}.ogg", "sound_zen.ogg"),
            (f"chime_warning_{warning}.ogg", "chime_warning.ogg"),
            (f"chime_ready_{ready}.ogg", "chime_ready.ogg"),
        ):
            shutil.copyfile(args.out / source, RAW / target)
            print(f"{source} -> {RAW / target}")
        return

    args.out.mkdir(parents=True, exist_ok=True)
    target = loudness(REFERENCE) if REFERENCE.exists() else REFERENCE_LUFS
    with tempfile.TemporaryDirectory() as scratch:
        if args.only != "chimes":
            print(f"loop, against sound_river.ogg at {target:.1f} LUFS:")
            for spec in LOOPS.values():
                x = render_loop(spec, scratch)
                print(f"  {spec.name}: {spec.about} (seam step {seam_jump(x):.2f} of the largest step)")
                encode(x, args.out / f"sound_zen_{spec.name}.ogg", target + spec.level_db, scratch)
        if args.only != "loop":
            print(f"chimes, at {CHIME_LUFS:.0f} LUFS:")
            for (kind, variant), about in CHIMES.items():
                print(f"  {kind} {variant}: {about}")
                encode(chime(kind, variant, scratch), args.out / f"chime_{kind}_{variant}.ogg", CHIME_LUFS, scratch)


if __name__ == "__main__":
    main()
