"""Original sound effects made from scratch, so they are safe to use on a stream."""
import json, os, subprocess, tempfile, wave
import numpy as np

R = 44100
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../launcher/assets/sounds')
os.makedirs(OUT, exist_ok=True)
rng = np.random.default_rng(7)

t = lambda s: np.arange(int(R * s)) / R
env = lambda x, a=.005, k=4.: np.minimum(1, x / a) * np.exp(-k * x)
tone = lambda f, x: np.sin(2 * np.pi * np.cumsum(np.broadcast_to(f, x.shape)) / R)
saw = lambda f, x: 2 * ((np.cumsum(np.broadcast_to(f, x.shape)) / R) % 1) - 1
sq = lambda f, x: np.sign(tone(f, x))
def low(x, n): return np.convolve(x, np.hanning(n) / np.hanning(n).sum(), 'same')
def noise(s): return rng.uniform(-1, 1, int(R * s))
def seq(*parts):
    out = np.zeros(int(R * max(at + len(p) / R for at, p in parts)) + 2)
    for at, p in parts:
        i = int(at * R); out[i:i + len(p)] += p
    return out
def echo(x, delay=.12, k=.4, n=5):
    return seq(*[(i * delay, x * k ** i) for i in range(n)])


def deep_boom():
    x = t(1.8); return echo(np.tanh(3 * tone(38 + 90 * np.exp(-14 * x), x) * env(x, .002, 2.6)) + low(noise(1.8), 60) * env(x, .001, 14), .09, .35)
def air_horn():
    def blast(s):
        x = t(s); f = 466 * (1 + .03 * np.exp(-30 * x)); return low(np.tanh(2 * (saw(f, x) + saw(f * 1.26, x) + saw(f * 1.5, x))), 6) * np.minimum(1, x / .01) * np.minimum(1, (s - x) / .03)
    return seq((0, blast(.13)), (.18, blast(.13)), (.36, blast(.13)), (.54, blast(.8)))
def nuke_siren():
    x = t(4.5); return low(saw(330 + 330 * np.clip(np.sin(np.pi * x / 2.25) * 1.3, 0, 1), x), 14) * np.minimum(1, x / .1) * np.minimum(1, (4.5 - x) / .3)
def sad_trombone():
    def n(f, s, wob=0):
        x = t(s); g = f * (1 - .02 * np.exp(-12 * x)) * (1 + wob * np.sin(2 * np.pi * 6 * x)); return low(saw(g, x), 26) * np.minimum(1, x / .04) * np.minimum(1, (s - x) / .06)
    return seq((0, n(311, .38)), (.42, n(294, .38)), (.84, n(277, .38)), (1.26, n(262, 1.3, .035)))
def victory():
    def n(f, s):
        x = t(s); return (low(sq(f, x), 5) + .5 * tone(f * 2, x)) * env(x, .005, 1.2) * np.minimum(1, (s - x) / .04)
    return seq((0, n(523, .13)), (.13, n(523, .13)), (.26, n(523, .13)), (.39, n(659, .3)), (.6, n(587, .2)), (.8, n(784, 1.1)), (.8, n(1047, 1.1) * .6))
def coin():
    def n(f, s, k):
        x = t(s); return sq(f, x) * env(x, .002, k)
    return seq((0, n(988, .08, 2)), (.08, n(1319, .55, 6)))
def suspense():
    def hit(f, s):
        x = t(s); return np.tanh(2 * low(saw(f, x) + saw(f * 1.19, x) + saw(f / 2, x), 18)) * env(x, .01, 1.3)
    return echo(seq((0, hit(147, .45)), (.45, hit(139, .45)), (.95, hit(98, 2.2))), .07, .3)
def buzzer():
    x = t(.9); return low(sq(155, x) + sq(164, x), 8) * np.minimum(1, (.9 - x) / .03)
def black_hole():
    x = t(4); return np.tanh(2 * tone(55 + 25 * np.sin(2 * np.pi * .4 * x) - 6 * x, x)) * .7 * np.minimum(1, x / .6) * np.minimum(1, (4 - x) / .6) + low(noise(4), 90) * 5 * np.sin(np.pi * x / 4) ** 2
def flash_ring():
    x = t(3); return low(noise(3), 8) * 2 * env(x, .001, 18) + .5 * tone(3400, x) * np.minimum(1, x / .05) * np.exp(-1.1 * x)
def cell_door():
    def clank(k):
        x = t(1); return sum(tone(f, x) * env(x, .001, k + i * 2) for i, f in enumerate((211, 387, 733, 1190, 1873))) * .5 + low(noise(1), 5) * env(x, .001, 40)
    return echo(seq((0, clank(12) * .5), (.32, clank(5))), .16, .3)
def whoosh():
    x = t(1); n = noise(1); m = np.sin(np.pi * x) ** 3; return (low(n, 40) * 3 * (1 - m) + low(n, 9) * m) * m
def teleport():
    x = t(1.1); return echo(tone(300 + 1500 * x ** 2 + 60 * np.sin(2 * np.pi * 22 * x), x) * np.sin(np.pi * x / 1.1), .08, .45)
def record_scratch():
    x = t(.65); f = 900 * np.abs(np.sin(2 * np.pi * 3.2 * x)) + 120; return (low(noise(.65), 6) * 1.2 + .6 * saw(f, x)) * np.abs(np.sin(2 * np.pi * 3.2 * x)) * np.minimum(1, (.65 - x) / .05)
def glass_smash():
    parts = [(0, low(noise(.5), 3) * env(t(.5), .001, 12))]
    for _ in range(26):
        x = t(.35); parts.append((rng.uniform(0, .45), tone(rng.uniform(2200, 7000), x) * env(x, .001, 22) * rng.uniform(.1, .35)))
    return seq(*parts)
def creeper_hiss():
    x = t(1.5); return (noise(1.5) - low(noise(1.5), 9)) * .7 * (x / 1.5) ** 1.5
def thunder():
    x = t(2.8); return low(noise(2.8), 50) * 7 * (env(x, .002, 1.6) * (1 + .8 * low(np.abs(noise(2.8)), 5000)))
def bass_drop():
    x = t(2.4); up = tone(200 + 900 * np.minimum(x, .8) ** 2, x) * (x < .8) * x; b = np.tanh(4 * tone(46, x) * (1 + np.sin(2 * np.pi * 5 * x))) * (x >= .8) * np.exp(-1.2 * np.maximum(0, x - .8)); return up + b


LIST = [(deep_boom, 'Deep boom'), (air_horn, 'Air horn'), (nuke_siren, 'Nuke siren'), (sad_trombone, 'Sad trombone'), (victory, 'Victory'), (coin, 'Coin'),
        (suspense, 'Dun dun dun'), (buzzer, 'Wrong buzzer'), (black_hole, 'Black hole'), (flash_ring, 'Flashbang ring'), (cell_door, 'Cell door'), (whoosh, 'Whoosh'),
        (teleport, 'Teleport'), (record_scratch, 'Record scratch'), (glass_smash, 'Glass smash'), (creeper_hiss, 'Fuse hiss'), (thunder, 'Thunder'), (bass_drop, 'Bass drop')]
index = []
for fn, name in LIST:
    x = fn(); x = x / np.abs(x).max() * .85
    with tempfile.NamedTemporaryFile(suffix='.wav') as tmp:
        with wave.open(tmp.name, 'wb') as w:
            w.setnchannels(1); w.setsampwidth(2); w.setframerate(R); w.writeframes((x * 32767).astype('<i2').tobytes())
        subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-i', tmp.name, '-b:a', '96k', f'{OUT}/{fn.__name__}.mp3'], check=True)
    index.append({'id': fn.__name__, 'name': name})
json.dump(index, open(f'{OUT}/index.json', 'w'))
print(len(index), 'sounds')
