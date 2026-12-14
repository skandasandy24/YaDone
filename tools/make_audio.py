"""Original music + stings for MissionRemind, synthesised from scratch (no samples).

Writes OGG files into app/src/main/res/raw. Run:  python tools/make_audio.py
"""
import os, subprocess, tempfile, wave
import numpy as np

SR = 44100
OUT = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "res", "raw")
rng = np.random.default_rng(42)


def t_(sec):
    return np.arange(int(sec * SR)) / SR


def note(n):  # midi -> Hz
    return 440.0 * 2 ** ((n - 69) / 12)


def env(n, a=0.005, d=0.1, s=0.6, r=0.1, length=None):
    length = length or n
    a_, d_, r_ = int(a * SR), int(d * SR), int(r * SR)
    e = np.ones(n) * s
    e[:a_] = np.linspace(0, 1, a_, endpoint=False) if a_ else e[:a_]
    if d_:
        e[a_:a_ + d_] = np.linspace(1, s, min(d_, max(0, n - a_)))[: len(e[a_:a_ + d_])]
    if r_ and n > r_:
        e[-r_:] *= np.linspace(1, 0, r_)
    return e


def lowpass(x, cutoff, q=0.7):
    """Gentle FFT low-pass (smooth roll-off)."""
    X = np.fft.rfft(x)
    f = np.fft.rfftfreq(len(x), 1 / SR)
    X *= 1 / np.sqrt(1 + (f / cutoff) ** (4 * q))
    return np.fft.irfft(X, len(x))


def highpass(x, cutoff):
    X = np.fft.rfft(x)
    f = np.fft.rfftfreq(len(x), 1 / SR)
    X *= 1 - 1 / np.sqrt(1 + (f / cutoff) ** 4)
    return np.fft.irfft(X, len(x))


def saw(freq, tt, detune=0.0):
    out = np.zeros_like(tt)
    for d in (-detune, 0, detune) if detune else (0,):
        ph = (tt * freq * (1 + d)) % 1.0
        out += 2 * ph - 1
    return out / (3 if detune else 1)


def square(freq, tt, duty=0.5):
    return np.where((tt * freq) % 1.0 < duty, 1.0, -1.0)


# ---------------- drums ----------------
def kick(len_s=0.45):
    tt = t_(len_s)
    f = 48 + 110 * np.exp(-tt * 28)
    ph = 2 * np.pi * np.cumsum(f) / SR
    return np.sin(ph) * np.exp(-tt * 7) * 1.0 + np.sin(ph * 2) * np.exp(-tt * 40) * 0.2


def snare(len_s=0.3):
    tt = t_(len_s)
    n = highpass(rng.standard_normal(len(tt)), 1800) * np.exp(-tt * 18) * 0.55
    body = np.sin(2 * np.pi * 190 * tt) * np.exp(-tt * 25) * 0.5
    return n + body


def clap(len_s=0.3):
    tt = t_(len_s)
    n = highpass(rng.standard_normal(len(tt)), 1200)
    e = np.zeros_like(tt)
    for off in (0, 0.011, 0.022):
        i = int(off * SR)
        e[i:] += np.exp(-(tt[: len(tt) - i]) * 30)
    return n * e * 0.35


def hat(open_=False):
    tt = t_(0.25 if open_ else 0.06)
    n = highpass(rng.standard_normal(len(tt)), 7000)
    return n * np.exp(-tt * (12 if open_ else 70)) * 0.28


def sub808(midi, len_s, glide_from=None):
    tt = t_(len_s)
    f0 = note(midi)
    if glide_from is not None:
        f = f0 + (note(glide_from) - f0) * np.exp(-tt * 18)
    else:
        f = np.full_like(tt, f0)
    ph = 2 * np.pi * np.cumsum(f) / SR
    x = np.sin(ph) + 0.15 * np.sin(2 * ph)
    x = np.tanh(x * 1.6) * 0.75
    return x * env(len(tt), 0.003, 0.2, 0.75, 0.08)


def pad(midis, len_s, cutoff=1400, vol=0.12):
    tt = t_(len_s)
    x = sum(saw(note(m), tt, 0.004) for m in midis)
    x = lowpass(x, cutoff)
    return x * env(len(tt), 0.25, 0.4, 0.8, 0.35) * vol


def pluck(midi, len_s=0.35, vol=0.22, cutoff=3000):
    tt = t_(len_s)
    x = square(note(midi), tt, 0.3) * 0.6 + saw(note(midi + 12), tt) * 0.3
    x = lowpass(x, cutoff) * np.exp(-tt * 9)
    return x * vol


def brass(midis, len_s, vol=0.2):
    tt = t_(len_s)
    x = sum(saw(note(m), tt, 0.006) for m in midis)
    sweep = lowpass(x, 2600)
    return sweep * env(len(tt), 0.03, 0.15, 0.85, 0.25) * vol


def place(buf, x, at):
    i = int(at * SR)
    j = min(len(buf), i + len(x))
    if i < len(buf):
        buf[i:j] += x[: j - i]


def master(x, gain=0.9):
    x = x - np.mean(x)
    x = np.tanh(x * 1.2)
    peak = np.max(np.abs(x)) or 1
    return x / peak * gain


def write_ogg(name, x, q=4, stereo_width=0.0):
    os.makedirs(OUT, exist_ok=True)
    pcm = (np.clip(x, -1, 1) * 32767).astype(np.int16)
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as f:
        tmp = f.name
    with wave.open(tmp, "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes(pcm.tobytes())
    out = os.path.join(OUT, name + ".ogg")
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", tmp, "-c:a", "libvorbis", "-q:a", str(q), out], check=True)
    os.remove(tmp)
    print("wrote", out, f"{len(x)/SR:.1f}s")


# ---------------- menu music: slow night-drive trap groove, A minor ----------------
def music():
    bpm = 88
    beat = 60 / bpm
    bars = 16
    total = bars * 4 * beat
    buf = np.zeros(int(total * SR) + SR)
    prog = [  # (bass root, pad chord)
        (45, [57, 60, 64, 67]),   # Am7
        (41, [53, 57, 60, 64]),   # Fmaj7
        (48, [55, 60, 64, 67]),   # C
        (43, [55, 59, 62, 66]),   # G(add)
    ]
    lead = [76, 74, 72, 69, 72, 74, 76, 79, 77, 76, 74, 72, 74, 72, 69, 67]
    for bar in range(bars):
        t0 = bar * 4 * beat
        root, chord = prog[bar % 4]
        place(buf, pad(chord, 4 * beat + 0.3), t0)
        # drums (half-time feel): kick 1 and the "and" of 2, clap on 3
        place(buf, kick(), t0)
        place(buf, kick() * 0.8, t0 + 1.5 * beat)
        if bar % 2 == 1:
            place(buf, kick() * 0.7, t0 + 3.25 * beat)
        place(buf, clap() + snare() * 0.5, t0 + 2 * beat)
        for s in range(8):
            v = 1.0 if s % 2 == 0 else 0.6
            place(buf, hat() * v, t0 + s * beat / 2)
        if bar % 4 == 3:  # hat roll
            for k in range(6):
                place(buf, hat() * 0.5, t0 + 3 * beat + k * beat / 6)
        place(buf, hat(True) * 0.5, t0 + 3.5 * beat)
        # 808
        place(buf, sub808(root - 12, 1.4 * beat), t0)
        place(buf, sub808(root - 12, 0.9 * beat, glide_from=root - 5), t0 + 1.5 * beat)
        place(buf, sub808(root - 12, 1.0 * beat), t0 + 2.75 * beat)
        # pluck arpeggio on bars 5-16
        if bar >= 4:
            arp = [chord[0] + 12, chord[2] + 12, chord[1] + 12, chord[3] + 12]
            for k in range(8):
                place(buf, pluck(arp[k % 4], 0.3, 0.09), t0 + k * beat / 2)
        # lead hook on bars 9-16
        if bar >= 8:
            for k in range(2):
                n = lead[((bar - 8) * 2 + k) % len(lead)]
                place(buf, pluck(n, 1.2, 0.16, 2200), t0 + k * 2 * beat + 0.5 * beat)
    loop = buf[: int(total * SR)]
    # fold the tail back into the start so the loop is seamless
    tail = buf[int(total * SR):]
    loop[: len(tail)] += tail
    write_ogg("music_menu", master(loop, 0.85), q=3)


def sting_pass():
    beat = 0.16
    buf = np.zeros(int(3.6 * SR))
    seq = [([53, 57, 60], 0), ([55, 59, 62], 2), ([57, 60, 64, 69], 4)]
    for chord, b in seq:
        place(buf, brass(chord, 0.3 if b < 4 else 2.2, 0.25), b * beat)
        place(buf, kick(), b * beat)
    place(buf, sub808(33, 2.0), 4 * beat)
    place(buf, clap() * 1.2, 4 * beat)
    for k, n in enumerate([81, 84, 88, 93]):
        place(buf, pluck(n, 0.6, 0.12), 4 * beat + 0.08 * k)
    shimmer = highpass(rng.standard_normal(int(2.0 * SR)), 6000) * np.exp(-t_(2.0) * 2.5) * 0.08
    place(buf, shimmer, 4 * beat)
    write_ogg("sting_pass", master(buf))


def sting_fail():
    buf = np.zeros(int(2.8 * SR))
    tt = t_(1.8)
    f = note(57) * np.exp(-tt * 0.9)
    ph = 2 * np.pi * np.cumsum(f) / SR
    tone = (np.sign(np.sin(ph)) * 0.4 + np.sin(ph * 1.01) * 0.6)
    place(buf, lowpass(tone, 1200) * env(len(tt), 0.01, 0.3, 0.7, 0.6) * 0.5, 0.05)
    place(buf, kick(0.9) * 1.2, 0)
    place(buf, sub808(28, 2.2, glide_from=40), 0)
    place(buf, brass([45, 48, 51], 1.6, 0.2), 0.35)
    write_ogg("sting_fail", master(buf))


def sting_alert():
    buf = np.zeros(int(1.6 * SR))
    tt = t_(0.5)
    sw = highpass(rng.standard_normal(len(tt)), 2500) * np.linspace(0, 1, len(tt)) ** 2 * 0.25
    place(buf, sw, 0)
    place(buf, kick(), 0.5)
    place(buf, brass([57, 64, 69, 72], 1.0, 0.28), 0.5)
    place(buf, pluck(81, 0.5, 0.15), 0.5)
    place(buf, pluck(84, 0.6, 0.12), 0.62)
    write_ogg("sting_alert", master(buf))


def sfx_pop():
    tt = t_(0.12)
    f = 900 + 900 * np.exp(-tt * 40)
    ph = 2 * np.pi * np.cumsum(f) / SR
    click = highpass(rng.standard_normal(len(tt)), 5000) * np.exp(-tt * 90) * 0.25
    x = np.sin(ph) * np.exp(-tt * 30) * 0.6 + click
    write_ogg("sfx_pop", master(x, 0.7))


def alert_ring():
    """Loopable 4-beat alert phrase at 120 bpm (2 s): punchy, unmistakable, not a phone ringtone."""
    beat = 0.5
    total = 8 * beat
    buf = np.zeros(int(total * SR) + SR)
    motif = [(81, 0), (84, 0.5), (88, 1.0), (86, 1.5), (84, 2.5), (81, 3.0)]
    for rep in range(2):
        t0 = rep * 4 * beat
        place(buf, kick(), t0)
        place(buf, kick() * 0.8, t0 + 1.5 * beat)
        place(buf, clap() * 1.2, t0 + 1 * beat)
        place(buf, clap() * 1.2, t0 + 3 * beat)
        for s in range(8):
            place(buf, hat() * 0.8, t0 + s * beat / 2)
        place(buf, sub808(33, 1.8 * beat), t0)
        place(buf, sub808(36, 1.5 * beat, glide_from=31), t0 + 2 * beat)
        for n, b in motif:
            place(buf, pluck(n, 0.4, 0.3, 4000), t0 + b * beat)
        place(buf, brass([57, 60, 64], 0.35, 0.18), t0 + 2 * beat)
    loop = buf[: int(total * SR)]
    tail = buf[int(total * SR):]
    loop[: len(tail)] += tail
    write_ogg("alert_ring", master(loop, 0.95), q=5)


if __name__ == "__main__":
    sfx_pop(); sting_alert(); sting_pass(); sting_fail(); music()   # alert tones: tools/make_tones.py
