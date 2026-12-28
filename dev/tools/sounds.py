"""Synteza dźwięków moda. Pętle powstają z szumu okresowego, więc nie mają szwu. Wymaga numpy, scipy i ffmpeg z libvorbis."""
import numpy as np, subprocess, os, json, wave, sys
from scipy.signal import butter, sosfilt, lfilter
SR = 44100
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../src/main/resources/assets/kataklizm/sounds')
os.makedirs(OUT, exist_ok=True)
rng = np.random.default_rng(7)

def loopnoise(sec, shape):
    """Szum okresowy o zadanym widmie shape(f)."""
    n = int(sec * SR); f = np.fft.rfftfreq(n, 1 / SR)
    s = shape(np.maximum(f, 1e-3)) * np.exp(2j * np.pi * rng.random(len(f))); s[0] = 0
    x = np.fft.irfft(s, n); return x / np.abs(x).std()
def band(lo, hi, tilt=0.0, soft=0.35):
    return lambda f: f ** tilt / (1 + (lo / f) ** (2 / soft)) / (1 + (f / hi) ** (2 / soft))
def slow(sec, cycles, lo, hi):
    """Wolna, okresowa modulacja z kilku fal o losowych fazach."""
    t = np.arange(int(sec * SR)) / (sec * SR); x = sum(np.sin(2 * np.pi * (c * t + rng.random())) / (i + 1) ** .5 for i, c in enumerate(cycles))
    x = (x - x.min()) / (x.max() - x.min()); return lo + (hi - lo) * x
def T(sec): return np.arange(int(sec * SR)) / SR
def noise(sec): return rng.standard_normal(int(sec * SR))
def bp(x, lo, hi, o=2): return sosfilt(butter(o, [lo, hi], 'band', fs=SR, output='sos'), x)
def lp(x, f, o=2): return sosfilt(butter(o, f, 'low', fs=SR, output='sos'), x)
def hp(x, f, o=2): return sosfilt(butter(o, f, 'high', fs=SR, output='sos'), x)
def env(sec, a, d): t = T(sec); return np.minimum(1, t / a) * np.exp(-np.maximum(0, t - a) / d)
def put(dst, src, at, g=1.0, wrap=False):
    i = int(at * SR)
    if wrap: np.add.at(dst, (np.arange(len(src)) + i) % len(dst), src * g)
    else: n = min(len(src), len(dst) - i); dst[i:i + n] += src[:n] * g
def save(name, x, peak=0.89, q=4):
    x = x - x.mean(); x = np.tanh(x / np.abs(x).max() * 1.25); x = x / np.abs(x).max() * peak
    with wave.open('/tmp/s.wav', 'wb') as w: w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR); w.writeframes((x * 32767).astype('<i2').tobytes())
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', '/tmp/s.wav', '-c:a', 'libvorbis', '-q:a', str(q), f'{OUT}/{name}.ogg'], check=True)
    print(name, round(len(x) / SR, 1), 's', os.path.getsize(f'{OUT}/{name}.ogg') // 1024, 'KB rms', round(float(np.sqrt((x ** 2).mean())), 3))

def click(f, d, sec=0.05): t = T(sec); return np.sin(2 * np.pi * f * t) * np.exp(-t / d)
def burst(lo, hi, d, sec): return bp(noise(sec), lo, hi) * np.exp(-T(sec) / d)

def loops():
    s = 14; x = loopnoise(s, band(90, 620, -.7)) * slow(s, (2, 3, 5, 9), .35, 1) + .35 * loopnoise(s, band(500, 2600, -.6)) * slow(s, (3, 4, 7, 13), .1, 1); save('wind', x, .8)
    s = 14; t = T(s); x = np.zeros(len(t))
    for base, dep, cyc, g in ((430, 130, (2, 3, 7), 1), (640, 190, (3, 5, 8), .7), (930, 240, (2, 5, 9), .4)):
        f = base + dep * (slow(s, cyc, -1, 1)); ph = 2 * np.pi * np.cumsum(f) / SR; ph *= np.round(ph[-1] / (2 * np.pi)) * 2 * np.pi / ph[-1]
        a = loopnoise(s, band(.5, 26, 0)); b = loopnoise(s, band(.5, 26, 0)); x += g * (a * np.cos(ph) + b * np.sin(ph)) * slow(s, (3, 4, 9), .1, 1) ** 1.4
    save('howl', x + .5 * loopnoise(s, band(200, 1500, -.7)), .75)
    s = 12; train = 1 + .30 * np.sin(2 * np.pi * np.round(7.3 * s) / s * T(s)) * slow(s, (2, 5), .3, 1)
    x = (loopnoise(s, band(24, 150, -.5)) * 1.0 + .75 * loopnoise(s, band(140, 800, -.7)) + .28 * loopnoise(s, band(800, 3800, -.6))) * slow(s, (1, 3, 4), .7, 1) * train
    for _ in range(26): put(x, burst(300, 3500, .03, .2), rng.random() * s, rng.uniform(.4, 1.4), True)
    save('tornado', x, .95)
    s = 10; x = loopnoise(s, band(45, 260, -.6)) * slow(s, (2, 3, 7, 11), .45, 1) + .22 * loopnoise(s, band(300, 2600, -.5)) * slow(s, (5, 8, 13), .3, 1)
    for _ in range(420): put(x, burst(900, 9000, rng.uniform(.0015, .009), .05), rng.random() * s, rng.uniform(.6, 3.4) ** 1.3, True)
    save('fire_roar', x, .85)
    s = 12; x = loopnoise(s, band(60, 420, -.5)) * slow(s, (2, 3, 5), .6, 1) + .75 * loopnoise(s, band(400, 5200, -.75)) * slow(s, (3, 4, 9, 14), .45, 1)
    for _ in range(240):
        f = rng.uniform(260, 900); t = T(.09); put(x, np.sin(2 * np.pi * (f * t + f * 2.2 * t * t)) * np.exp(-t / .02), rng.random() * s, rng.uniform(.2, .8), True)
    save('water_roar', x, .9)
    s = 10; x = loopnoise(s, band(700, 11000, -.55)) * slow(s, (2, 3, 7), .8, 1) + .35 * loopnoise(s, band(120, 600, -.4))
    for _ in range(1500): put(x, click(rng.uniform(1300, 5200), rng.uniform(.0015, .006), .03), rng.random() * s, rng.uniform(.3, 1.8), True)
    save('downpour', x, .7)
    s = 8; x = .35 * loopnoise(s, band(900, 9000, -.5))
    for _ in range(900): put(x, click(rng.uniform(1900, 6800), rng.uniform(.002, .008), .04) + burst(1500, 9000, .002, .04), rng.random() * s, rng.uniform(.4, 2.6), True)
    for _ in range(150): put(x, burst(120, 700, .02, .12), rng.random() * s, rng.uniform(1, 3), True)
    save('hail', x, .8)
    s = 10; x = loopnoise(s, band(16, 70, -.2)) * slow(s, (3, 5, 8), .5, 1) * 1.4 + .35 * loopnoise(s, band(70, 260, -.6)) * slow(s, (7, 11, 17), .2, 1)
    for _ in range(90): put(x, burst(500, 3800, .012, .08), rng.random() * s, rng.uniform(.2, .8), True)
    save('quake', x, .95)
    def engine(name, sec, fire, cyl, rough, bright):
        n = int(sec * SR); rate = np.round(fire * sec) / sec; x = np.zeros(n); k = int(rate * sec)
        amp = 1 + rough * rng.standard_normal(cyl)
        for i in range(k):
            p = T(.05); y = np.sin(2 * np.pi * rate * .5 * p) * np.exp(-p / .010) + .55 * np.sin(2 * np.pi * rate * 2.02 * p) * np.exp(-p / .006) + bright * burst(500, 3200, .003, .05)
            put(x, y, (i + rough * .10 * rng.standard_normal()) / rate % sec, amp[i % cyl], True)
        x += .10 * np.abs(x).max() * loopnoise(sec, band(80, 900, -.6)) * .3; save(name, x, .8)
    engine('engine', 2.4, 66, 4, .10, .10); engine('engine_diesel', 2.4, 48, 6, .20, .42)

def one_shots():
    # Syrena mechaniczna: 10 s, narasta, trzyma ton i opada.
    s = 10; t = T(s); f = np.interp(t, [0, 3.2, 6.4, 10], [170, 462, 462, 150]); f = f + 3 * np.sin(2 * np.pi * 5 * t); ph = 2 * np.pi * np.cumsum(f) / SR
    x = sum(np.sin(ph * h) / h ** 1.15 for h in (1, 2, 3, 4, 5, 6)) + .6 * sum(np.sin(ph * 1.5 * h) / h ** 1.3 for h in (1, 2, 3)); x *= np.interp(t, [0, 1.2, 6.6, 9.4, 10], [0, 1, 1, .25, 0])
    d = np.zeros(len(x)); [put(d, x, dt, g) for dt, g in ((0, 1), (.13, .35), (.31, .24), (.52, .15))]; save('siren', d, .9)
    for v in (1, 2):
        s = 1.7; x = np.zeros(int(s * SR)); at = 0.02
        for i in range(12): put(x, burst(500, 7000, .006, .16) + .8 * burst(140, 700, .02, .16), at, rng.uniform(.4, 1.5)); at += rng.exponential(.10) + .02
        c = T(.9); put(x, bp(np.sign(np.sin(2 * np.pi * np.cumsum(60 + 90 * c + 14 * rng.standard_normal(len(c))) / SR)), 200, 1800) * np.exp(-c / .5), .1, .35); put(x, burst(80, 2400, .12, .6), 1.0, 1.6); save(f'tree_crack{v}', x)
        s = 2.6; x = bp(noise(s), 300, 4500) * np.interp(T(s), [0, .5, .62, 1.6, 2.6], [.05, .5, .5, .06, 0]); put(x, burst(28, 140, .22, 1.4), .55, 5); put(x, burst(140, 900, .10, .6), .55, 2.2)
        for i in range(40): put(x, burst(700, 8000, .005, .06), .55 + rng.exponential(.35), rng.uniform(.4, 1.6))
        save(f'tree_crash{v}', x)
        s = 3.2; x = bp(noise(s), 40, 260) * np.interp(T(s), [0, .15, 1.2, 3.2], [0, 1, .6, 0]) * 1.8
        for i in range(120): put(x, burst(rng.uniform(150, 500), rng.uniform(900, 4500), rng.uniform(.01, .05), .2), abs(rng.normal(.8, .6)), rng.uniform(.3, 1.7))
        save(f'collapse{v}', x)
        s = 8; x = np.zeros(int(s * SR))
        for i in range(9): put(x, lp(noise(3.5), rng.uniform(60, 190)) * env(3.5, rng.uniform(.05, .4), rng.uniform(.4, 1.1)), rng.uniform(0, 3.6), rng.uniform(.4, 1.3) * 6)
        save(f'thunder_far{v}', x * np.interp(T(s), [0, .1, 5, 8], [0, 1, .5, 0]), .92)
    s = 1.5; x = np.zeros(int(s * SR)); [put(x, sum(np.sin(2 * np.pi * f * h * T(.6)) / h ** 2 for h in (1, 2, 3)) * env(.6, .008, .16), at, 1) for at, f in ((0, 880), (.17, 659), (.42, 880), (.59, 659))]; save('alert', x, .6)
    s = .8; t = T(s); x = sum(np.sign(np.sin(2 * np.pi * f * t)) for f in (415, 523)); save('horn', bp(x, 250, 4200) * np.interp(t, [0, .02, .7, .8], [0, 1, 1, 0]), .8)
    s = 4; t = T(s); f = 700 + 620 * (.5 - .5 * np.cos(2 * np.pi * t / s)); ph = 2 * np.pi * np.cumsum(f) / SR; save('police', bp(np.sin(ph) + .45 * np.sin(3 * ph) + .2 * np.sin(5 * ph), 400, 6000), .8)
    s = 2; t = T(s); f = np.where(t < 1, 960, 720); ph = 2 * np.pi * np.cumsum(f) / SR; save('ambulance', bp(np.sin(ph) + .5 * np.sin(3 * ph), 400, 6000), .8)
    for v in (1, 2):
        s = 1.6; x = np.zeros(int(s * SR)); put(x, burst(50, 500, .07, .5), 0, 4); put(x, burst(500, 5000, .09, .7), 0, 1.6)
        for f in (311, 547, 823, 1270, 2140): put(x, click(f * rng.uniform(.95, 1.05), rng.uniform(.05, .2), .8), rng.uniform(0, .04), .5)
        for i in range(46): put(x, click(rng.uniform(3000, 9000), .01, .05), .05 + rng.exponential(.25), rng.uniform(.1, .5))
        save(f'crash{v}', x, .95)
    s = 1.2; t = T(s); f = 1050 + 70 * np.sin(2 * np.pi * 11 * t) - 180 * t; ph = 2 * np.pi * np.cumsum(f + 25 * rng.standard_normal(len(t))) / SR; save('skid', (np.sin(ph) + .4 * np.sin(2 * ph) + .5 * bp(noise(s), 700, 3000)) * np.interp(t, [0, .05, .9, 1.2], [0, 1, .8, 0]), .55)
    x = np.zeros(int(.45 * SR)); put(x, burst(60, 420, .035, .3), 0, 3); put(x, burst(900, 5000, .008, .1), .015, .8); save('car_door', x, .7)
    s = 1.3; t = T(s); x = bp(noise(s), 200, 2500) * (.5 + .5 * np.sign(np.sin(2 * np.pi * 11 * t))) * np.interp(t, [0, .05, .9, 1.0, 1.3], [0, 1, 1, .2, 0]); put(x, burst(50, 400, .12, .5), .95, 3); save('starter', x, .6)
    s = 1.0; x = np.zeros(int(s * SR)); [put(x, burst(1500, 12000, rng.uniform(.003, .03), .15) * np.sign(np.sin(2 * np.pi * 100 * T(.15))), rng.random() * .8, rng.uniform(.4, 1.6)) for _ in range(22)]; save('spark', x, .8)
    s = .9; save('spray', bp(noise(s), 1200, 9000) * np.interp(T(s), [0, .08, .6, .9], [0, 1, .8, 0]), .5)

loops(); one_shots()
many = {'tree_crack', 'tree_crash', 'collapse', 'thunder_far', 'crash'}
names = 'wind howl tornado fire_roar water_roar downpour hail quake engine engine_diesel siren tree_crack tree_crash collapse thunder_far alert horn police ambulance crash skid car_door starter spark spray'.split()
far = {'siren': 128, 'tree_crash': 40, 'tree_crack': 40, 'collapse': 64, 'police': 80, 'ambulance': 80, 'crash': 48, 'horn': 48}
j = {}
for n in names:
    files = [n + '1', n + '2'] if n in many else [n]
    j[n] = {'subtitle': 'subtitles.kataklizm.' + n, 'sounds': [({'name': 'kataklizm:' + f, 'attenuation_distance': far[n]} if n in far else {'name': 'kataklizm:' + f}) for f in files]}
json.dump(j, open(os.path.join(OUT, '../sounds.json'), 'w'), indent=1)
