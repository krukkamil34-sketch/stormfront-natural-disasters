"""Tekstury, modele, stany bloków, łupy i tagi moda. Nowy blok = jedna linia w odpowiedniej sekcji. Wymaga numpy, pillow, cairocffi."""
import numpy as np, json, os, math, cairocffi as cairo
from PIL import Image
BASE = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../src/main/resources')
A, D = f'{BASE}/assets/kataklizm', f'{BASE}/data'
S = 32
rng = np.random.default_rng(11)

def out(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True); json.dump(obj, open(path, 'w', encoding='utf-8'), indent=1, ensure_ascii=False)
def grain(size=S, scale=1):
    a = rng.random((size // scale + 1, size // scale + 1)); a = np.kron(a, np.ones((scale, scale)))[:size, :size]; return a
def smooth(size=S, cells=4):
    g = rng.random((cells, cells)); y, x = np.mgrid[0:size, 0:size] * cells / size; i, j = y.astype(int), x.astype(int); f, h = y - i, x - j; f, h = f * f * (3 - 2 * f), h * h * (3 - 2 * h)
    n = lambda a, b: g[a % cells, b % cells]; return (n(i, j) * (1 - h) + n(i, j + 1) * h) * (1 - f) + (n(i + 1, j) * (1 - h) + n(i + 1, j + 1) * h) * f
def tex(base, fine=.14, blot=.12, cells=4):
    v = 1 + fine * (grain() - .5) + blot * (smooth(S, cells) - .5) + fine * .6 * (grain(S, 2) - .5); return np.clip(np.array(base)[None, None] * v[..., None], 0, 255)
def rgba(a, alpha=None): return np.dstack([a, np.full(a.shape[:2], 255.) if alpha is None else alpha])
def save(name, a, folder='block'):
    os.makedirs(f'{A}/textures/{folder}', exist_ok=True); a = a if a.shape[2] == 4 else rgba(a); Image.fromarray(np.clip(a, 0, 255).astype('uint8'), 'RGBA').save(f'{A}/textures/{folder}/{name}.png')
def cracks(a, n=4, dark=.45):
    for _ in range(n):
        x, y, t = rng.random() * S, rng.random() * S, rng.random() * 6.3
        for _ in range(26):
            a[int(y) % S, int(x) % S] *= dark; t += rng.normal(0, .5); x += math.cos(t); y += math.sin(t)
    return a
def paint(w, h, draw, scale=1):
    s = cairo.ImageSurface(cairo.FORMAT_ARGB32, w, h); c = cairo.Context(s); c.scale(scale, scale); draw(c); s.flush()
    a = np.frombuffer(bytes(s.get_data()), 'uint8').reshape(h, w, 4).astype(float); al = a[..., 3:4]; rgb = np.where(al > 0, a[..., 2::-1] * 255 / np.maximum(al, 1), 0); return np.dstack([rgb, al])
def over(a, b): al = b[..., 3:4] / 255; return np.dstack([a[..., :3] * (1 - al) + b[..., :3] * al, np.maximum(a[..., 3], b[..., 3]) if a.shape[2] == 4 else np.full(a.shape[:2], 255.)])
def bevel(a, d=.75, l=1.18, n=1): a[:n] *= l; a[:, :n] *= l; a[-n:] *= d; a[:, -n:] *= d; return a

# ------------------------------------------------------------------ tekstury bloków
ROAD = (62, 63, 66)
def road(): return tex(ROAD, .22, .10)
def stripe(a, x0, x1, y0=0, y1=S, c=(214, 212, 202)):
    m = grain() > .10; p = np.array(c)[None, None] * (1 + .10 * (grain() - .5))[..., None]; a[y0:y1, x0:x1][m[y0:y1, x0:x1]] = p[y0:y1, x0:x1][m[y0:y1, x0:x1]]; return a
save('asphalt', road()); save('asphalt_dash', stripe(road(), 14, 18, 0, 20)); save('asphalt_line', stripe(road(), 14, 18)); save('asphalt_parking', stripe(road(), 0, 4))
z = road(); stripe(z, 2, 15); save('asphalt_zebra', z)
save('cracked_asphalt', cracks(road(), 9, .55))
def slabs(base, gap=.62, n=2):
    a = tex(base, .10, .08); k = S // n
    for i in range(n): a[i * k] *= gap; a[:, i * k] *= gap; a[(i * k + 1) % S] *= 1.07; a[:, (i * k + 1) % S] *= 1.07
    return a
save('sidewalk', slabs((156, 153, 147)))
r = tex((128, 124, 118), .25, .2)
for _ in range(46):
    x, y, w, h = *rng.integers(0, S, 2), *rng.integers(3, 9, 2); c = np.array([(150, 146, 140), (118, 113, 108), (166, 120, 98), (96, 94, 92)][rng.integers(4)]) * rng.uniform(.85, 1.1)
    for i in range(h):
        for j in range(w): r[(y + i) % S, (x + j) % S] = c * (1.18 if i == 0 else .62 if i == h - 1 else 1) * (1 + .1 * (rng.random() - .5))
save('rubble', r)
c = tex((142, 144, 145), .07, .10, 3); c[::16] *= .72
for y in (4, 20):
    for x in (4, 20): c[y:y + 2, x:x + 2] *= .5
save('reinforced_concrete', c)
b = np.zeros((S, S, 3))
for i in range(4):
    for j in range(-1, 3):
        x0 = j * 16 + (8 if i % 2 else 0)
        for y in range(8):
            for x in range(16):
                X = x0 + x
                if 0 <= X < S: e = min(x, 15 - x) / 3; f = min(y, 7 - y) / 2; b[i * 8 + y, X] = np.array((178, 158, 112)) * (.60 + .40 * min(1, e) * min(1, f + .3)) * (1 + .12 * (rng.random() - .5)) * (.92 if (x + y) % 2 else 1)
save('sandbag', b)
e = tex((38, 34, 31), .5, .4); m = grain() > .93; e[m] = (112, 108, 102); save('scorched_earth', e)
l = np.zeros((S, S, 3))
for x in range(S): l[:, x] = np.array((34, 31, 30)) * (.7 + .7 * rng.random())
l *= (1 + .35 * (smooth(S, 5) - .5))[..., None]; m = (smooth(S, 8) > .80); l[m] = (92, 88, 85); save('charred_log', l)
y, x = np.mgrid[0:S, 0:S] - 15.5; d = np.hypot(x, y); save('charred_log_top', np.array((52, 46, 42))[None, None] * (.75 + .35 * (np.sin(d * 1.5) > 0) + .2 * grain())[..., None] * np.where(d > 14, .55, 1)[..., None])
al = np.zeros((S, S)); h = np.zeros((S, S, 3))
for _ in range(60):
    x, y, r0 = rng.random() * S, rng.random() * S, rng.uniform(.8, 2)
    yy, xx = np.mgrid[0:S, 0:S]; dd = np.hypot((xx - x + 16) % 32 - 16, (yy - y + 16) % 32 - 16); k = dd < r0; al[k] = 255; h[k] = (232, 241, 247); h[k & (yy - y > .3)] = (188, 205, 218)
save('hail', rgba(h, al))
metal = lambda c: bevel(tex(c, .05, .05), .8, 1.1)
save('metal_dark', metal((66, 72, 77))); save('metal_light', metal((174, 180, 184))); save('metal_white', metal((226, 229, 230))); save('metal_red', metal((178, 38, 32))); save('metal_green', metal((52, 96, 68))); save('metal_yellow', metal((226, 176, 44)))
save('lamp_on', np.clip(tex((255, 244, 206), .02, .02), 0, 255)); save('lamp_off', tex((150, 152, 148), .05, .03))
w = tex((112, 86, 62), .25, .2); w *= (1 + .3 * (np.kron(rng.random((1, 16)), np.ones((S, 2))) - .5))[..., None]; save('pole_wood', w); save('bench_wood', w * np.array((1.25, 1.1, .95)))
def siren(on):
    a = metal((196, 58, 40) if on else (170, 52, 40))
    for y in range(6, 27, 4): a[y:y + 2, 4:28] = (28, 22, 20); a[y + 2, 4:28] *= 1.15
    if on: a[1:4, 12:20] = (255, 214, 120)
    return a
save('siren', siren(False)); save('siren_on', siren(True)); save('siren_top', metal((120, 124, 128)))
def light(p):
    a = tex((30, 32, 34), .06, .03)
    for i, (on, off) in enumerate((((255, 60, 44), (74, 20, 18)), ((255, 190, 40), (78, 58, 16)), ((60, 240, 120), (16, 66, 34)))):
        lit = {0: 2, 1: 1, 2: 0}.get(p, 9) == i; yy, xx = np.mgrid[0:S, 0:S]; dd = np.hypot(xx - 15.5, yy - (5.5 + i * 10.3)); a[dd < 4.7] = on if lit else off
        if lit: a[dd < 2.2] = np.minimum(255, np.array(on) * .5 + 135)
    return a
for p in range(4): save(f'traffic_{p}', light(p))

def text(c, s, x, y, size, col, bold=True):
    c.select_font_face('DejaVu Sans', cairo.FONT_SLANT_NORMAL, cairo.FONT_WEIGHT_BOLD if bold else cairo.FONT_WEIGHT_NORMAL); c.set_font_size(size); e = c.text_extents(s); c.move_to(x - e[2] / 2 - e[0], y - e[3] / 2 - e[1]); c.set_source_rgb(*col); c.show_text(s)
def poly(c, pts, col, line=None):
    c.move_to(*pts[0]); [c.line_to(*p) for p in pts[1:]]; c.close_path(); c.set_source_rgb(*col)
    if line: c.set_line_width(line); c.stroke()
    else: c.fill()
def disc(c, x, y, r, col): c.arc(x, y, r, 0, 7); c.set_source_rgb(*col); c.fill()
W, K, RED, BLU, YEL, GRN = (.96,) * 3, (.10,) * 3, (.79, .13, .12), (.09, .33, .66), (.95, .74, .13), (.09, .48, .27)
def walker(c, x, y, s, col):
    disc(c, x + .5 * s, y, 1.7 * s, col); c.set_source_rgb(*col); c.set_line_width(1.8 * s); c.set_line_cap(1)
    for a, b in (((0, 2.5), (-.5, 7)), ((-.5, 7), (-3.5, 12)), ((-.5, 7), (3, 12)), ((0, 3.4), (3.6, 6)), ((0, 3.4), (-3.4, 6))): c.move_to(x + a[0] * s, y + a[1] * s); c.line_to(x + b[0] * s, y + b[1] * s); c.stroke()
def sign(i):
    def d(c):
        if i == 0: o = [(16 + 15 * math.cos(math.pi / 8 + k * math.pi / 4), 16 + 15 * math.sin(math.pi / 8 + k * math.pi / 4)) for k in range(8)]; poly(c, o, RED); poly(c, o, W, 1.4); text(c, 'STOP', 16, 16, 9.4, W)
        elif i == 1: disc(c, 16, 16, 15.4, RED); disc(c, 16, 16, 11.4, W); text(c, '50', 16, 16, 13, K)
        elif i == 2: poly(c, [(16, 1), (31, 16), (16, 31), (1, 16)], W); poly(c, [(16, 6), (26, 16), (16, 26), (6, 16)], YEL)
        elif i == 3: c.rectangle(1, 1, 30, 30); c.set_source_rgb(*BLU); c.fill(); poly(c, [(16, 3), (29, 28), (3, 28)], W); walker(c, 16, 11.5, 1.05, K)
        elif i == 4: c.rectangle(1, 1, 30, 30); c.set_source_rgb(*BLU); c.fill(); text(c, 'P', 16, 16, 25, W)
        elif i == 5: c.rectangle(0, 4, 32, 24); c.set_source_rgb(*GRN); c.fill(); walker(c, 9, 10, 1.15, W); poly(c, [(17, 14), (23, 14), (23, 10), (30, 16.5), (23, 23), (23, 19), (17, 19)], W)
        elif i == 6: disc(c, 16, 16, 15.4, RED); c.rectangle(6, 13, 20, 6); c.set_source_rgb(*W); c.fill()
        else: poly(c, [(16, 2), (31, 29), (1, 29)], RED); poly(c, [(16, 8.5), (25.5, 25.8), (6.5, 25.8)], YEL); text(c, '!', 16, 19.5, 13, K)
    return paint(S, S, d)
for i in range(8): save(f'road_sign_{i}', sign(i))
def board(i):
    col = [(.13, .45, .30), (.86, .36, .10), (.93, .95, .96), (.72, .12, .10), (.08, .20, .46), (.10, .46, .28), (.13, .38, .60), (.36, .22, .14)][i]
    def d(c):
        c.rectangle(0, 0, 32, 32); c.set_source_rgb(*col); c.fill(); c.rectangle(1, 1, 30, 30); c.set_source_rgba(1, 1, 1, .35); c.set_line_width(1); c.stroke(); c.set_line_cap(1); c.set_line_join(1)
        if i == 0: c.set_source_rgb(*W); c.set_line_width(2.4); c.move_to(5, 8); c.line_to(9, 8); c.line_to(13, 20); c.line_to(25, 20); c.line_to(27, 11); c.line_to(10.4, 11); c.stroke(); disc(c, 14.5, 25, 2.2, W); disc(c, 23.5, 25, 2.2, W)
        elif i == 1: c.rectangle(8, 6, 11, 21); c.set_source_rgb(*W); c.fill(); c.rectangle(10, 9, 7, 5); c.set_source_rgb(*col); c.fill(); c.set_source_rgb(*W); c.set_line_width(2); c.move_to(19, 17); c.line_to(22, 17); c.line_to(22, 23); c.line_to(25, 23); c.line_to(25, 12); c.line_to(21, 8); c.stroke()
        elif i == 2: c.set_source_rgb(*RED); c.rectangle(12.5, 5, 7, 22); c.rectangle(5, 12.5, 22, 7); c.fill()
        elif i == 3: c.set_source_rgb(1, .80, .25); c.move_to(16, 4); c.curve_to(18, 11, 26, 14, 24, 21); c.curve_to(23, 27, 9, 28, 8, 20); c.curve_to(8, 16, 11, 15, 11.5, 11); c.curve_to(14, 13, 16, 10, 16, 4); c.fill()
        elif i == 4: poly(c, [(16, 4), (26, 8), (25, 18), (16, 28), (7, 18), (6, 8)], W); poly(c, [(16, 9), (17.8, 14), (23, 14), (18.8, 17.2), (20.4, 22), (16, 19), (11.6, 22), (13.2, 17.2), (9, 14), (14.2, 14)], col)
        elif i == 5: poly(c, [(16, 5), (28, 16), (24, 16), (24, 26), (8, 26), (8, 16), (4, 16)], W); poly(c, [(16, 13), (20.5, 19), (17.6, 19), (17.6, 24), (14.4, 24), (14.4, 19), (11.5, 19)], col)
        elif i == 6: disc(c, 12, 17, 5.5, W); disc(c, 19, 14, 7, W); disc(c, 24, 19, 4.5, W); c.rectangle(12, 17, 13, 6.4); c.set_source_rgb(*W); c.fill()
        else: c.rectangle(7, 12, 14, 12); c.set_source_rgb(*W); c.fill(); c.arc(21, 16.5, 4, -1.6, 1.6); c.set_line_width(2.2); c.stroke(); [(c.move_to(x, 9), c.curve_to(x + 2, 7, x - 2, 6, x, 4), c.set_line_width(1.6), c.stroke()) for x in (10, 14, 18)]
    return paint(S, S, d)
for i in range(8): save(f'board_{i}', board(i))
p = tex((214, 218, 220), .04, .03); p[3:12, 6:26] = (26, 44, 40); p[5:10, 8:24] = np.where((grain()[5:10, 8:24] > .5)[..., None], (120, 240, 160), (40, 90, 66)); p[14:17, 4:28] = (214, 92, 26); p[19:29, 6:12] = (44, 48, 52); p[19:29, 20:26] = (44, 48, 52); save('pump_front', bevel(p)); p = tex((214, 218, 220), .04, .03); p[14:17] = (214, 92, 26); save('pump_side', bevel(p))
a = tex((206, 210, 211), .04, .03); yy, xx = np.mgrid[0:S, 0:S]; dd = np.hypot(xx - 15.5, yy - 15.5); a[dd < 12] = (52, 56, 60); a[(dd < 12) & ((dd.astype(int) % 3) == 0)] = (150, 155, 158); save('ac_front', bevel(a)); a = tex((206, 210, 211), .04, .03); a[6:26:3, 4:28] *= .7; save('ac_side', bevel(a))
def door(top):
    a = metal((104, 112, 110)); a[:, 14:18] *= .86
    if top: a[5:13, 8:24] = (30, 40, 46); a[6:8, 9:22] = (96, 122, 134)
    a[(26 if top else 4):(29 if top else 7)] = np.where((((np.arange(S)[None, :] + np.arange(3)[:, None]) // 4) % 2 == 0)[..., None], (222, 180, 44), (34, 34, 34))
    a[14:20, 25:28] = (190, 194, 196); return a
save('shelter_door_top', door(True)); save('shelter_door_bottom', door(False))
s = metal((226, 229, 230)); s[6:20, 6:26] = (18, 34, 44)
for i, x in enumerate(range(8, 24)): s[17 - int(3 + 3 * math.sin(i * .7)):18, x] = (96, 214, 150)
save('station_front', s)

# ------------------------------------------------------------------ modele
T = lambda n: n if ':' in n else 'kataklizm:block/' + n
def model(name, obj): out(f'{A}/models/block/{name}.json', obj)
def cube(name, t=None, **k): model(name, {'parent': 'minecraft:block/cube_all', 'textures': {'all': T(t or name)}, **k})
def boxes(name, parts, particle, render=None):
    """parts: (x0,y0,z0,x1,y1,z1, tekstura) albo z osobną teksturą przodu na końcu"""
    tx, el = {'particle': T(particle)}, []
    for b in parts:
        f, t = b[:3], b[3:6]; side = b[6]; front = b[7] if len(b) > 7 else side; tx[side] = T(side); tx[front] = T(front); w = lambda a, b0: max(1, min(16, abs(b0 - a)))
        dx, dy, dz = w(f[0], t[0]), w(f[1], t[1]), w(f[2], t[2]); full = len(b) > 7
        uv = {'north': [0, 0, 16, 16] if full else [0, 0, dx, dy], 'south': [0, 0, dx, dy], 'east': [0, 0, dz, dy], 'west': [0, 0, dz, dy], 'up': [0, 0, dx, dz], 'down': [0, 0, dx, dz]}
        el.append({'from': list(f), 'to': list(t), 'faces': {k: {'uv': v, 'texture': '#' + (front if k == 'north' else side)} for k, v in uv.items()}})
    m = {'parent': 'minecraft:block/block', 'textures': tx, 'elements': el}
    if render: m['render_type'] = render
    model(name, m)
def state(name, v): out(f'{A}/blockstates/{name}.json', {'variants': v})
def facing(name, m=None, extra=('',), names=None):
    state(name, {f'facing={f}' + (',' + e if e else ''): {'model': T((names or {}).get(e, m or name)), **({'y': y} if y else {})} for f, y in (('north', 0), ('east', 90), ('south', 180), ('west', 270)) for e in extra})
def item(name, parent=None, tex_=None):
    out(f'{A}/models/item/{name}.json', {'parent': parent or T(name)} if not tex_ else {'parent': 'minecraft:item/generated', 'textures': {'layer0': tex_}})

simple = ['rubble', 'reinforced_concrete', 'sandbag', 'asphalt', 'cracked_asphalt', 'sidewalk', 'scorched_earth']
for n in simple: cube(n); state(n, {'': {'model': T(n)}}); item(n)
for n in ('asphalt_dash', 'asphalt_line', 'asphalt_zebra', 'asphalt_parking'):
    model(n, {'parent': 'minecraft:block/cube_bottom_top', 'textures': {'top': T(n), 'side': T('asphalt'), 'bottom': T('asphalt')}}); state(n, {'axis=z': {'model': T(n)}, 'axis=x': {'model': T(n), 'y': 90}}); item(n)
for n, p in (('sidewalk_slab', 'slab'), ('sidewalk_slab_top', 'slab_top')): model(n, {'parent': f'minecraft:block/{p}', 'textures': {k: T('sidewalk') for k in ('top', 'side', 'bottom')}})
state('sidewalk_slab', {'type=bottom': {'model': T('sidewalk_slab')}, 'type=top': {'model': T('sidewalk_slab_top')}, 'type=double': {'model': T('sidewalk')}}); item('sidewalk_slab')
model('charred_log', {'parent': 'minecraft:block/cube_column', 'textures': {'end': T('charred_log_top'), 'side': T('charred_log')}}); model('charred_log_horizontal', {'parent': 'minecraft:block/cube_column_horizontal', 'textures': {'end': T('charred_log_top'), 'side': T('charred_log')}})
state('charred_log', {'axis=y': {'model': T('charred_log')}, 'axis=z': {'model': T('charred_log_horizontal'), 'x': 90}, 'axis=x': {'model': T('charred_log_horizontal'), 'x': 90, 'y': 90}}); item('charred_log')
for i in (0, 1): model(f'flame{i}', {'parent': f'minecraft:block/fire_floor{i}', 'render_type': 'minecraft:cutout'})
state('flame', {'': [{'model': T(f'flame{i}'), 'y': y} for i in (0, 1) for y in (0, 90)]})
model('hail', {'parent': 'minecraft:block/carpet', 'textures': {'wool': T('hail')}, 'render_type': 'minecraft:cutout'}); state('hail', {'': [{'model': T('hail'), 'y': y} for y in (0, 90, 180, 270)]}); item('hail')
for s_ in ('siren', 'siren_on'): model(s_, {'parent': 'minecraft:block/cube_bottom_top', 'textures': {'top': T('siren_top'), 'bottom': T('siren_top'), 'side': T(s_)}})
state('siren', {'lit=false': {'model': T('siren')}, 'lit=true': {'model': T('siren_on')}}); item('siren')
boxes('guardrail', [(0, 7, 7, 16, 9, 8, 'metal_light'), (0, 9, 6.4, 16, 11, 8, 'metal_light'), (0, 11, 7, 16, 13, 8, 'metal_light'), (6.5, 0, 8, 9.5, 12, 10, 'metal_light')], 'metal_light')
boxes('concrete_barrier', [(0, 0, 3, 16, 3, 13, 'reinforced_concrete'), (0, 3, 4.5, 16, 6, 11.5, 'reinforced_concrete'), (0, 6, 6, 16, 14, 10, 'reinforced_concrete')], 'reinforced_concrete')
boxes('lamp_post', [(6.5, 0, 6.5, 9.5, 16, 9.5, 'metal_dark')], 'metal_dark')
for n, t in (('street_lamp', 'lamp_off'), ('street_lamp_on', 'lamp_on')): boxes(n, [(6.5, 0, 6.5, 9.5, 12, 9.5, 'metal_dark'), (7, 12, -6, 9, 13.5, 9.5, 'metal_dark'), (5.2, 11.6, -8, 10.8, 13.6, 1, 'metal_dark'), (5.8, 11.1, -7.2, 10.2, 11.7, .2, t)], 'metal_dark')
for p in range(4): boxes(f'traffic_light_{p}', [(5, 0, 6, 11, 16, 10, 'metal_dark', f'traffic_{p}'), (6.5, 0, 10, 9.5, 16, 12, 'metal_dark')], 'metal_dark')
for i in range(8): boxes(f'road_sign_{i}', [(7.2, 0, 7.2, 8.8, 14, 8.8, 'metal_light')], 'metal_light'); m = json.load(open(f'{A}/models/block/road_sign_{i}.json')); m['textures']['front'] = T(f'road_sign_{i}'); m['textures']['back'] = T('metal_light'); m['render_type'] = 'minecraft:cutout'; m['elements'].append({'from': [1, 2, 6.6], 'to': [15, 16, 6.6], 'faces': {'north': {'uv': [0, 0, 16, 16], 'texture': '#front'}, 'south': {'uv': [16, 0, 0, 16], 'texture': '#front', 'tintindex': -1}}}); model(f'road_sign_{i}', m)
for i in range(8): boxes(f'sign_board_{i}', [(0, 0, 13, 16, 16, 16, 'metal_dark', f'board_{i}')], 'metal_dark')
boxes('hydrant', [(5, 0, 5, 11, 1, 11, 'metal_red'), (6, 1, 6, 10, 9, 10, 'metal_red'), (5.4, 9, 5.4, 10.6, 10, 10.6, 'metal_red'), (6.4, 10, 6.4, 9.6, 12, 9.6, 'metal_red'), (3.6, 5, 6.6, 12.4, 7.6, 9.4, 'metal_yellow'), (6.8, 5, 4.4, 9.2, 7.4, 6, 'metal_yellow')], 'metal_red')
boxes('bin', [(4, 1, 4, 12, 12, 12, 'metal_green'), (3.6, 12, 3.6, 12.4, 14, 12.4, 'metal_dark'), (7, 0, 7, 9, 1, 9, 'metal_dark')], 'metal_green')
boxes('bench', [(0, 7, 3, 16, 8, 6, 'bench_wood'), (0, 7, 6.6, 16, 8, 9.6, 'bench_wood'), (0, 7, 10.2, 16, 8, 12, 'bench_wood'), (0, 10, 12, 16, 12, 13, 'bench_wood'), (0, 13, 12.4, 16, 15.5, 13.4, 'bench_wood'), (1, 0, 4, 2.4, 7, 12, 'metal_dark'), (13.6, 0, 4, 15, 7, 12, 'metal_dark'), (1, 7, 12, 2.4, 15, 13, 'metal_dark'), (13.6, 7, 12, 15, 15, 13, 'metal_dark')], 'bench_wood')
boxes('fuel_pump', [(3, 1, 4, 13, 16, 12, 'pump_side', 'pump_front'), (2, 0, 3, 14, 1, 13, 'metal_dark'), (13, 6, 6, 14.2, 12, 8, 'metal_dark')], 'pump_side')
boxes('ac_unit', [(1, 1, 2, 15, 13, 14, 'ac_side', 'ac_front'), (2, 0, 3, 4, 1, 13, 'metal_dark'), (12, 0, 3, 14, 1, 13, 'metal_dark')], 'ac_side')
boxes('power_pole', [(6, 0, 6, 10, 16, 10, 'pole_wood')], 'pole_wood')
ins = [(x, 9.6, 7.2, x + 1.6, 13, 8.8, 'metal_white') for x in (-6.4, 7.2, 20.8)]
boxes('power_pole_top', [(6, 0, 6, 10, 8, 10, 'pole_wood'), (-8, 8, 7, 24, 9.6, 9, 'pole_wood'), (6.6, 8, 6.6, 9.4, 11, 9.4, 'pole_wood')] + ins, 'pole_wood')
boxes('weather_station', [(5, 0, 5, 11, 2, 11, 'metal_dark'), (7, 2, 7, 9, 16, 9, 'metal_white'), (4.5, 5, 5.2, 11.5, 11, 7.2, 'metal_white', 'station_front'), (2, 14, 7.6, 14, 14.8, 8.4, 'metal_dark'), (1, 13, 6.8, 3, 16, 9.2, 'metal_red'), (13, 13, 6.8, 15, 16, 9.2, 'metal_white')], 'metal_white')
for n in ('guardrail', 'concrete_barrier', 'hydrant', 'bin', 'bench', 'fuel_pump', 'ac_unit', 'power_pole', 'power_pole_top', 'weather_station', 'lamp_post'): facing(n); item(n)
facing('street_lamp', extra=('lit=false', 'lit=true'), names={'lit=false': 'street_lamp', 'lit=true': 'street_lamp_on'}); item('street_lamp', T('street_lamp_on'))
facing('traffic_light', extra=[f'phase={p}' for p in range(4)], names={f'phase={p}': f'traffic_light_{p}' for p in range(4)}); item('traffic_light', T('traffic_light_0'))
for n in ('road_sign', 'sign_board'): facing(n, extra=[f'variant={p}' for p in range(8)], names={f'variant={p}': f'{n}_{p}' for p in range(8)}); item(n, T(n + '_0'))
v = {}
for half, hn in (('lower', 'bottom'), ('upper', 'top')):
    for hinge in ('left', 'right'):
        for op in (False, True):
            n = f'shelter_door_{hn}_{hinge}' + ('_open' if op else ''); model(n, {'parent': f'minecraft:block/door_{hn}_{hinge}' + ('_open' if op else ''), 'textures': {'top': T('shelter_door_top'), 'bottom': T('shelter_door_bottom')}, 'render_type': 'minecraft:cutout'})
            for f, b0 in (('east', 0), ('south', 90), ('west', 180), ('north', 270)):
                y = (b0 + ((90 if hinge == 'left' else 270) if op else 0)) % 360; v[f'facing={f},half={half},hinge={hinge},open={str(op).lower()}'] = {'model': T(n), **({'y': y} if y else {})}
state('shelter_door', v)

# ------------------------------------------------------------------ ikony przedmiotów i klęsk
def console(c):
    c.set_line_join(1); c.rectangle(4, 3, 24, 26); c.set_source_rgb(.16, .19, .22); c.fill_preserve(); c.set_source_rgb(.36, .42, .47); c.set_line_width(1.5); c.stroke(); c.rectangle(7, 6, 18, 12); c.set_source_rgb(.06, .13, .12); c.fill()
    c.set_source_rgb(.38, .92, .60); c.set_line_width(1.5); c.set_line_cap(1)
    for i, w in enumerate((7, 5.4, 3.8, 2.4, 1.2)): c.move_to(16 - w + i * .4, 8 + i * 2.1); c.line_to(16 + w + i * .4, 8 + i * 2.1); c.stroke()
    disc(c, 10.5, 23.5, 3, (.80, .16, .13)); disc(c, 10, 23, 1.1, (1, .6, .5)); [disc(c, x, 22, 1.2, (.93, .70, .16)) for x in (17, 21, 25)]; c.rectangle(16, 25, 9.5, 1.6); c.set_source_rgb(.36, .42, .47); c.fill()
def tablet(c):
    c.rectangle(3, 6, 26, 20); c.set_source_rgb(.88, .90, .91); c.fill_preserve(); c.set_source_rgb(.55, .60, .63); c.set_line_width(1.3); c.stroke(); c.rectangle(6, 9, 20, 14); c.set_source_rgb(.05, .10, .13); c.fill()
    for r_, col in ((6, (.12, .55, .30)), (4, (.93, .85, .22)), (2, (.88, .22, .15))): disc(c, 17, 15.5, r_, col)
    c.set_source_rgba(.7, 1, .85, .8); c.set_line_width(.9); [(c.arc(16, 16, q, 0, 7), c.stroke()) for q in (3.4, 6.4)]; c.move_to(16, 16); c.line_to(22, 10.5); c.stroke()
def ext(c):
    c.set_line_cap(1); c.set_line_join(1); c.rectangle(11, 10, 11, 19); c.set_source_rgb(.80, .12, .10); c.fill(); c.rectangle(12.5, 10, 2, 19); c.set_source_rgb(.95, .45, .40); c.fill(); c.rectangle(11, 16, 11, 6); c.set_source_rgb(.95, .93, .88); c.fill(); c.rectangle(13.5, 6, 6, 4); c.set_source_rgb(.2, .22, .24); c.fill()
    c.set_source_rgb(.2, .22, .24); c.set_line_width(2); c.move_to(18, 5); c.line_to(25, 3.4); c.stroke(); c.move_to(14, 7); c.curve_to(6, 6, 5, 13, 6, 20); c.stroke(); c.rectangle(4, 19, 4, 6); c.fill()
def icon(name, d): save(name, paint(S, S, d), 'item'); item(name, tex_='kataklizm:item/' + name)
icon('disaster_console', console); icon('barometer', tablet); icon('fire_extinguisher', ext)
save('shelter_door', paint(S, S, lambda c: (c.rectangle(9, 2, 14, 28), c.set_source_rgb(.42, .45, .44), c.fill_preserve(), c.set_source_rgb(.22, .24, .24), c.set_line_width(1.4), c.stroke(), c.rectangle(12, 5, 8, 5), c.set_source_rgb(.38, .50, .56), c.fill(), c.rectangle(9, 14, 14, 3), c.set_source_rgb(.88, .70, .18), c.fill())), 'item'); item('shelter_door', tex_='kataklizm:item/shelter_door')

LIGHT = (.93, .95, .97)
def cloud(c, x, y, s, col=LIGHT): [disc(c, x + a * s, y + b * s, r_ * s, col) for a, b, r_ in ((-6, 1, 4.6), (0, -2, 6.2), (6, 1, 4.6), (0, 2, 4.6))]
def k_tornado(c):
    c.set_line_cap(1); c.set_source_rgb(*LIGHT); c.set_line_width(3)
    for i, (w, o) in enumerate(((11, 0), (8.6, 1), (6.4, .6), (4.4, -.6), (2.6, -1.4), (1, -2.4))): c.move_to(16 - w + o, 5 + i * 4.5); c.curve_to(16 - w / 2 + o, 6.6 + i * 4.5, 16 + w / 2 + o, 6.6 + i * 4.5, 16 + w + o, 5 + i * 4.5); c.stroke()
def k_hurricane(c):
    c.set_source_rgb(*LIGHT); c.arc(16, 16, 7.4, 0, 7); c.fill(); c.set_line_width(4); c.set_line_cap(1)
    c.move_to(9.6, 14); c.curve_to(9, 6, 17, 2.6, 25, 4); c.stroke(); c.move_to(22.4, 18); c.curve_to(23, 26, 15, 29.4, 7, 28); c.stroke(); disc(c, 16, 16, 3.1, (.10, .13, .16))
def k_tsunami(c):
    c.set_source_rgb(.45, .78, .95); c.move_to(2, 28); c.curve_to(4, 12, 14, 3, 25, 7); c.curve_to(30, 9, 31, 15, 27, 17); c.curve_to(27, 13, 23, 11, 20, 14); c.curve_to(17, 18, 21, 25, 30, 25); c.line_to(30, 28); c.close_path(); c.fill(); c.set_source_rgb(1, 1, 1); c.set_line_width(2); c.set_line_cap(1); c.move_to(6, 24); c.curve_to(8, 14, 15, 6, 24, 9); c.stroke()
def k_flood(c):
    poly(c, [(16, 3), (28, 13), (4, 13)], LIGHT); c.rectangle(7, 13, 18, 8); c.set_source_rgb(*LIGHT); c.fill(); c.rectangle(13.5, 14.5, 5, 6.5); c.set_source_rgb(.10, .13, .16); c.fill(); c.set_source_rgb(.45, .78, .95); c.set_line_width(2.8); c.set_line_cap(1)
    for y in (22.5, 28): c.move_to(2.5, y); [c.rel_curve_to(2.2, -3, 4.6, -3, 6.75, 0) if k_ % 2 == 0 else c.rel_curve_to(2.2, 3, 4.6, 3, 6.75, 0) for k_ in range(4)]; c.stroke()
def k_fire(c):
    c.set_source_rgb(1, .48, .12); c.move_to(17, 2); c.curve_to(19, 10, 28, 14, 26, 22); c.curve_to(25, 31, 7, 32, 6, 21); c.curve_to(6, 16, 10, 14, 10.4, 9); c.curve_to(14, 12, 17, 9, 17, 2); c.fill(); c.set_source_rgb(1, .84, .34); c.move_to(16.6, 14); c.curve_to(18, 19, 22, 20, 21, 25); c.curve_to(20, 29.6, 12, 29.6, 11.4, 24.4); c.curve_to(11.4, 21, 15.6, 19, 16.6, 14); c.fill()
def k_snow(c):
    c.set_source_rgb(.80, .93, 1); c.set_line_width(2.4); c.set_line_cap(1)
    for i in range(6):
        a_ = i * math.pi / 3 + math.pi / 6; q = lambda r_, d_=0: (16 + r_ * math.cos(a_ + d_), 16 + r_ * math.sin(a_ + d_)); c.move_to(16, 16); c.line_to(*q(13)); c.stroke(); c.move_to(*q(8.4)); c.line_to(*q(12.4, .40)); c.stroke(); c.move_to(*q(8.4)); c.line_to(*q(12.4, -.40)); c.stroke()
def k_storm(c): cloud(c, 16, 9.6, 1.15); poly(c, [(18, 13), (10, 23), (15.4, 23), (12.4, 31), (22.6, 19.6), (17, 19.6), (20.6, 13)], (1, .80, .22))
def k_hail(c): cloud(c, 16, 9.6, 1.15); [disc(c, x, y, r_, (.72, .90, 1)) for x, y, r_ in ((8, 21, 2.6), (16, 23.4, 3.1), (24, 21, 2.6), (12, 28.4, 2.2), (21, 28.6, 2.4))]
def k_heat(c):
    disc(c, 13, 13, 6.4, (1, .74, .20)); c.set_source_rgb(1, .74, .20); c.set_line_width(2.4); c.set_line_cap(1)
    for i in range(8): a_ = i * math.pi / 4; c.move_to(13 + 9 * math.cos(a_), 13 + 9 * math.sin(a_)); c.line_to(13 + 11.6 * math.cos(a_), 13 + 11.6 * math.sin(a_)); c.stroke()
    c.set_source_rgb(.10, .13, .16); c.set_line_width(7.6); c.move_to(24, 10); c.line_to(24, 26); c.stroke(); disc(c, 24, 26, 5.4, (.10, .13, .16)); c.set_source_rgb(*LIGHT); c.set_line_width(5); c.move_to(24, 10); c.line_to(24, 25); c.stroke(); disc(c, 24, 26, 4, (.90, .22, .16)); c.set_source_rgb(.90, .22, .16); c.set_line_width(2.4); c.move_to(24, 13); c.line_to(24, 25); c.stroke()
strip = np.hstack([paint(S, S, k) for k in (k_tornado, k_hurricane, k_tsunami, k_flood, k_fire, k_snow, k_storm, k_hail, k_heat)]); save('icons', strip, 'gui')
n = 64; yy, xx = np.mgrid[0:n, 0:n]; dd = np.hypot(xx - 31.5, yy - 31.5) / 31.5; f = .55 * smooth(n, 5) + .3 * smooth(n, 11) + .15 * smooth(n, 21); al = np.clip((1 - dd) * 1.6, 0, 1) * np.clip((f - .18) * 1.8, 0, 1) * 255; sh = 225 + 30 * smooth(n, 6); save('puff', np.dstack([sh, sh, sh, al]), 'effect')

# ------------------------------------------------------------------ łupy, tagi, receptury
blocks = [f[:-5] for f in sorted(os.listdir(f'{A}/blockstates')) if f != 'surge_water.json']
for b in blocks:
    if b in ('flame', 'hail'): continue
    e = {'type': 'minecraft:item', 'name': 'kataklizm:' + b}; cond = [{'condition': 'minecraft:survives_explosion'}]
    if b == 'shelter_door': e['conditions'] = [{'condition': 'minecraft:block_state_property', 'block': 'kataklizm:' + b, 'properties': {'half': 'lower'}}]
    if b == 'sidewalk_slab': e['functions'] = [{'function': 'minecraft:set_count', 'count': 2, 'conditions': [{'condition': 'minecraft:block_state_property', 'block': 'kataklizm:' + b, 'properties': {'type': 'double'}}]}]
    if b == 'scorched_earth': e['name'] = 'minecraft:dirt'
    out(f'{D}/kataklizm/loot_table/blocks/{b}.json', {'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [e], 'conditions': cond}]})
Q = lambda *n: ['kataklizm:' + x for x in n]
def tag(path, vals): out(f'{D}/{path}.json', {'values': vals})
roads = [b for b in blocks if 'asphalt' in b or b.startswith('sidewalk')]
tag('minecraft/tags/block/mineable/pickaxe', Q(*roads, 'reinforced_concrete', 'siren', 'weather_station', 'guardrail', 'concrete_barrier', 'lamp_post', 'street_lamp', 'traffic_light', 'road_sign', 'sign_board', 'hydrant', 'bin', 'fuel_pump', 'ac_unit', 'shelter_door'))
tag('minecraft/tags/block/mineable/axe', Q('charred_log', 'power_pole', 'power_pole_top', 'bench')); tag('minecraft/tags/block/mineable/shovel', Q('scorched_earth', 'rubble', 'hail', 'sandbag')); tag('minecraft/tags/block/dirt', Q('scorched_earth')); tag('minecraft/tags/block/needs_iron_tool', Q('reinforced_concrete')); tag('minecraft/tags/block/slabs', Q('sidewalk_slab')); tag('minecraft/tags/block/doors', Q('shelter_door'))
tag('kataklizm/tags/block/wind_proof', Q(*roads, 'reinforced_concrete', 'shelter_door', 'hydrant', 'rubble', 'charred_log')); tag('kataklizm/tags/block/wind_90', Q('siren', 'sandbag', 'fuel_pump', 'concrete_barrier', 'weather_station')); tag('kataklizm/tags/block/wind_75', Q('guardrail', 'lamp_post', 'street_lamp')); tag('kataklizm/tags/block/wind_60', Q('traffic_light', 'power_pole', 'power_pole_top', 'bench', 'ac_unit')); tag('kataklizm/tags/block/wind_45', Q('road_sign', 'sign_board', 'bin')); tag('kataklizm/tags/block/wind_30', [])
def shaped(name, rows, keys, count=1): out(f'{D}/kataklizm/recipe/{name}.json', {'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': rows, 'key': {k: ({'tag': v[1:]} if v[0] == '#' else {'item': v}) for k, v in keys.items()}, 'result': {'id': 'kataklizm:' + name, 'count': count}})
I, C, RS = 'minecraft:iron_ingot', 'minecraft:copper_ingot', 'minecraft:redstone'
for f in os.listdir(f'{D}/kataklizm/recipe') if os.path.isdir(f'{D}/kataklizm/recipe') else []: os.remove(f'{D}/kataklizm/recipe/{f}')
shaped('siren', ['ICI', 'INI', 'IRI'], {'I': I, 'C': C, 'N': 'minecraft:note_block', 'R': RS}); shaped('barometer', ['CCC', 'CGC', 'RIR'], {'C': C, 'G': '#c:glass_blocks', 'R': RS, 'I': I}); shaped('weather_station', ['C C', ' I ', 'IRI'], {'C': C, 'I': I, 'R': RS}); shaped('fire_extinguisher', [' SI', 'IWI', 'III'], {'S': 'minecraft:string', 'I': I, 'W': 'minecraft:water_bucket'})
shaped('sandbag', ['LSL', 'SSS', 'LSL'], {'L': 'minecraft:string', 'S': '#minecraft:sand'}, 6); shaped('reinforced_concrete', ['CIC', 'ICI', 'CIC'], {'C': 'minecraft:light_gray_concrete', 'I': I}, 8); shaped('shelter_door', ['RR', 'II', 'RR'], {'R': 'kataklizm:reinforced_concrete', 'I': I}, 2)
shaped('asphalt', ['GCG', 'CGC', 'GCG'], {'G': 'minecraft:gravel', 'C': 'minecraft:charcoal'}, 16); shaped('sidewalk', ['SS', 'SS'], {'S': 'minecraft:smooth_stone'}, 8); shaped('sidewalk_slab', ['SSS'], {'S': 'kataklizm:sidewalk'}, 6); shaped('lamp_post', ['I', 'I', 'I'], {'I': I}, 6); shaped('street_lamp', ['IIG', 'I  '], {'I': I, 'G': 'minecraft:glowstone'}, 2)
shaped('power_pole', ['L', 'L', 'L'], {'L': '#minecraft:logs'}, 6); shaped('power_pole_top', ['CLC', ' L '], {'L': '#minecraft:logs', 'C': C}, 2); shaped('guardrail', ['III', ' I '], {'I': I}, 8); shaped('concrete_barrier', [' C ', 'CCC'], {'C': 'minecraft:light_gray_concrete'}, 6)
print(len(blocks), 'blokow')
