#!/usr/bin/env python3
"""Offline orthographic software renderer for block and item model JSON (preview and check tool).

Standard library only. It draws boxes with per-face uv, uv rotation, element rotation, tinted by the vanilla
face shading, nearest-neighbour sampled, so a pixel of the texture stays a square block in the picture.
Nothing of this goes into the game; it only lets an author look at a model without a client.

    python3 industry/tools/render_model.py OUT.png [--scale 12] [--view iso|front|side|top|back] \
        MODEL [x z yrot [axisrot_deg]] [MODEL ...]

MODEL is a path to a model json under some src/main/resources/assets/<namespace>/models/ (the namespace and
the texture folder are found from the path). Several models may be given; each can be placed with a block
offset (x z in blocks) and a rotation about the vertical axis of its block (degrees), like a blockstate
variant. Use python API render(...) for rotor angles: a model name followed by `@angle` rotates it about
the vertical block axis through (8, 8) by that angle (spinning rotors).
Also `check(model_path)` runs the geometric checks used before committing: overlapping coplanar faces,
uv outside 0..16, elements outside -16..32, faces without a texture or without a defined texture variable.
"""
import json, math, os, struct, sys, zlib

SHADE = {'up': 1.0, 'down': 0.55, 'north': 0.82, 'south': 0.82, 'east': 0.68, 'west': 0.68}
NORMAL = {'up': (0, 1, 0), 'down': (0, -1, 0), 'north': (0, 0, -1), 'south': (0, 0, 1), 'east': (1, 0, 0),
          'west': (-1, 0, 0)}
_cache = {}


# ------------------------------------------------------------------ png io
def read_png(path):
    if path in _cache:
        return _cache[path]
    data = open(path, 'rb').read()
    pos, idat, plte, trns = 8, b'', None, None
    while pos < len(data):
        n, tag = struct.unpack('>I4s', data[pos:pos + 8])
        body = data[pos + 8:pos + 8 + n]
        pos += 12 + n
        if tag == b'IHDR':
            w, h, depth, ctype = struct.unpack('>IIBB', body[:10])
        elif tag == b'IDAT':
            idat += body
        elif tag == b'PLTE':
            plte = body
        elif tag == b'tRNS':
            trns = body
    assert depth == 8, 'only 8 bit png supported: ' + path
    ch = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[ctype]
    raw = zlib.decompress(idat)
    stride = w * ch
    rows, prev = [], bytearray(stride)
    p = 0
    for _ in range(h):
        f = raw[p]
        line = bytearray(raw[p + 1:p + 1 + stride])
        p += 1 + stride
        for i in range(stride):
            a = line[i - ch] if i >= ch else 0
            b = prev[i]
            c = prev[i - ch] if i >= ch else 0
            if f == 1: line[i] = (line[i] + a) & 255
            elif f == 2: line[i] = (line[i] + b) & 255
            elif f == 3: line[i] = (line[i] + (a + b) // 2) & 255
            elif f == 4:
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                pr = a if pa <= pb and pa <= pc else b if pb <= pc else c
                line[i] = (line[i] + pr) & 255
        rows.append(line)
        prev = line
    px = []
    for line in rows:
        row = []
        for x in range(w):
            s = line[x * ch:(x + 1) * ch]
            if ctype == 6: row.append(tuple(s))
            elif ctype == 2: row.append((s[0], s[1], s[2], 255))
            elif ctype == 0: row.append((s[0], s[0], s[0], 255))
            elif ctype == 4: row.append((s[0], s[0], s[0], s[1]))
            else:
                i = s[0]
                a = trns[i] if trns and i < len(trns) else 255
                row.append((plte[3 * i], plte[3 * i + 1], plte[3 * i + 2], a))
        px.append(row)
    _cache[path] = px
    return px


def write_png(path, w, h, rows):
    raw = b''.join(b'\x00' + bytes(v for p in row for v in p) for row in rows)
    def chunk(tag, d):
        b = tag + d
        return struct.pack('>I', len(d)) + b + struct.pack('>I', zlib.crc32(b) & 0xffffffff)
    with open(path, 'wb') as f:
        f.write(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', w, h, 8, 2, 0, 0, 0))
                + chunk(b'IDAT', zlib.compress(raw, 6)) + chunk(b'IEND', b''))


def upscale_png(src, dst, k=12, bg=(96, 100, 106)):
    """Texture sheet to an enlarged, nearest-neighbour preview on a neutral background (first frame only)."""
    px = read_png(src)
    w = len(px[0])
    rows = []
    for row in px[:w]:
        line = []
        for p in row:
            q = tuple(int(p[i] * p[3] / 255 + bg[i] * (1 - p[3] / 255)) for i in range(3))
            line += [q] * k
        rows += [line] * k
    write_png(dst, w * k, len(px[:w]) * k, rows)


# ------------------------------------------------------------------ model loading
def assets_of(path):
    path = os.path.abspath(path)
    parts = path.split(os.sep)
    i = len(parts) - 1 - parts[::-1].index('models')
    return os.sep.join(parts[:i - 1]), parts[i - 1]   # assets dir, namespace


def find_model(ref, assets, default_ns):
    ns, _, name = ref.rpartition(':') if ':' in ref else (default_ns, '', ref)
    return os.path.join(assets, ns, 'models', name + '.json') if ns != 'minecraft' else None


def load_model(path):
    assets, ns = assets_of(path)
    m = json.load(open(path))
    textures, elements = {}, None
    chain = [m]
    cur = m
    while 'parent' in cur:
        ref = cur['parent']
        if ref.startswith('minecraft:'):
            builtin = ref.split('/')[-1]
            if builtin in ('cube_column', 'cube_all', 'cube'):
                chain.append({'builtin': builtin})
            break
        pp = find_model(ref, assets, ns)
        if not pp or not os.path.exists(pp):
            break
        cur = json.load(open(pp))
        chain.append(cur)
    for mm in reversed(chain):
        textures.update(mm.get('textures', {}))
        if 'elements' in mm:
            elements = mm['elements']
        if 'builtin' in mm:
            b = mm['builtin']
            def f(*names):
                return {d: {'texture': '#' + n, 'uv': [0, 0, 16, 16]} for d, n in names}
            if b == 'cube_column':
                faces = {d: {'texture': '#end' if d in ('up', 'down') else '#side', 'uv': [0, 0, 16, 16]}
                         for d in NORMAL}
            else:
                faces = {d: {'texture': '#all', 'uv': [0, 0, 16, 16]} for d in NORMAL}
            elements = [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': faces}]
    return {'textures': textures, 'elements': elements or [], 'assets': assets, 'ns': ns,
            'display': next((c['display'] for c in chain if 'display' in c), {})}


def resolve(model, ref, depth=0):
    while ref.startswith('#') and depth < 10:
        ref = model['textures'].get(ref[1:], '')
        depth += 1
    return None if ref.startswith('#') or not ref else ref


def texture_path(model, ref):
    ns, _, name = ref.rpartition(':') if ':' in ref else (model['ns'], '', ref)
    return os.path.join(model['assets'], ns or model['ns'], 'textures', name + '.png')


# ------------------------------------------------------------------ geometry
def face_frame(d, a, b):
    x0, y0, z0 = a
    x1, y1, z1 = b
    return {'up': ((x0, y1, z0), (1, 0, 0), (0, 0, 1)),
            'down': ((x0, y0, z1), (1, 0, 0), (0, 0, -1)),
            'north': ((x1, y1, z0), (-1, 0, 0), (0, -1, 0)),
            'south': ((x0, y1, z1), (1, 0, 0), (0, -1, 0)),
            'west': ((x0, y1, z0), (0, 0, 1), (0, -1, 0)),
            'east': ((x1, y1, z1), (0, 0, -1), (0, -1, 0))}[d]


def rot_point(p, axis, ang, origin):
    c, s = math.cos(math.radians(ang)), math.sin(math.radians(ang))
    x, y, z = (p[i] - origin[i] for i in range(3))
    if axis == 'y': x, z = x * c + z * s, -x * s + z * c
    elif axis == 'x': y, z = y * c - z * s, y * s + z * c
    else: x, y = x * c - y * s, x * s + y * c
    return (x + origin[0], y + origin[1], z + origin[2])


def rot_vec(v, axis, ang):
    return rot_point(v, axis, ang, (0, 0, 0))


def faces_of(model, placement=(0, 0, 0, 0)):
    """Yield (origin, du, dv, normal, face dict, texture path, direction) in world pixels."""
    ox, oz, yrot, spin = placement
    out = []
    for el in model['elements']:
        a, b = el['from'], el['to']
        for d, f in el['faces'].items():
            o, du, dv = face_frame(d, a, b)
            (x0, y0, z0), (x1, y1, z1) = a, b
            size = {'x': (x1 - x0), 'y': (y1 - y0), 'z': (z1 - z0)}
            du = tuple(c * (size['x'] if c_axis == 0 else size['y'] if c_axis == 1 else size['z'])
                       for c, c_axis in ((du[i], i) for i in range(3)))
            dv = tuple(c * (size['x'] if c_axis == 0 else size['y'] if c_axis == 1 else size['z'])
                       for c, c_axis in ((dv[i], i) for i in range(3)))
            n = NORMAL[d]
            r = el.get('rotation')
            if r:
                org = r['origin']
                o = rot_point(o, r['axis'], r['angle'], org)
                du = rot_vec(du, r['axis'], r['angle'])
                dv = rot_vec(dv, r['axis'], r['angle'])
                n = rot_vec(n, r['axis'], r['angle'])
            # block placement: spin about the vertical axis through the block centre, then y rotation, then offset
            for ang in (spin, -yrot):
                if ang:
                    o = rot_point(o, 'y', ang, (8, 8, 8))
                    du = rot_vec(du, 'y', ang)
                    dv = rot_vec(dv, 'y', ang)
                    n = rot_vec(n, 'y', ang)
            o = (o[0] + 16 * ox, o[1], o[2] + 16 * oz)
            if 'uv' not in f:
                f = dict(f, _auto=auto_uv(d, a, b))
            ref = resolve(model, f.get('texture', ''))
            out.append((o, du, dv, n, f, texture_path(model, ref) if ref else None, d, el.get('shade', True)))
    return out


def auto_uv(d, a, b):
    return {'down': [a[0], 16 - b[2], b[0], 16 - a[2]], 'up': [a[0], a[2], b[0], b[2]],
            'north': [16 - b[0], 16 - b[1], 16 - a[0], 16 - a[1]], 'south': [a[0], 16 - b[1], b[0], 16 - a[1]],
            'west': [a[2], 16 - b[1], b[2], 16 - a[1]], 'east': [16 - b[2], 16 - b[1], 16 - a[2], 16 - a[1]]}[d]


def sample(path, p, q, frame=0):
    px = read_png(path)
    w = len(px[0])
    nframes = max(1, len(px) // w)
    fr = px[(frame % nframes) * w:(frame % nframes + 1) * w]
    x = min(w - 1, max(0, int(p * w)))
    y = min(w - 1, max(0, int(q * w)))
    return fr[y][x]


def view_vectors(view, yaw=None, pitch=None):
    presets = {'front': (0, 0), 'back': (180, 0), 'side': (90, 0), 'west': (270, 0), 'top': (0, 89.9),
               'iso': (225, 30), 'iso2': (135, 30), 'iso3': (315, 30), 'iso4': (45, 30)}
    th, ph = presets.get(view, (0, 0))
    if yaw is not None: th = yaw
    if pitch is not None: ph = pitch
    t, p = math.radians(th), math.radians(ph)
    c = (math.sin(t) * math.cos(p), math.sin(p), -math.cos(t) * math.cos(p))
    f = (-c[0], -c[1], -c[2])
    up0 = (0, 1, 0)
    if ph >= 80: up0 = (math.sin(t), 0, -math.cos(t))   # top view: north is up on screen for yaw 0
    r = (f[1] * up0[2] - f[2] * up0[1], f[2] * up0[0] - f[0] * up0[2], f[0] * up0[1] - f[1] * up0[0])
    ln = math.sqrt(sum(v * v for v in r))
    r = tuple(v / ln for v in r)
    u = (r[1] * f[2] - r[2] * f[1], r[2] * f[0] - r[0] * f[2], r[0] * f[1] - r[1] * f[0])
    return c, r, u


def render(items, out, scale=12, view='iso', bg=(176, 184, 192), yaw=None, pitch=None, frame=0, shaded=True,
           extent=None):
    """items: list of (model_path, (offset_x_blocks, offset_z_blocks, y_rotation_deg, spin_deg))."""
    c, r, u = view_vectors(view, yaw, pitch)
    allf = []
    for path, pl in items:
        allf += faces_of(load_model(path), pl)
    pts = [tuple(o[i] + s * du[i] + t * dv[i] for i in range(3)) for (o, du, dv, *_x) in allf
           for s in (0, 1) for t in (0, 1)]
    dot = lambda a, b: sum(a[i] * b[i] for i in range(3))
    if extent is None:
        xs = [dot(p, r) for p in pts]
        ys = [dot(p, u) for p in pts]
        extent = (min(xs) - 2, max(xs) + 2, min(ys) - 2, max(ys) + 2)
    x0, x1, y0, y1 = extent
    W, H = int((x1 - x0) * scale), int((y1 - y0) * scale)
    img = [[bg] * W for _ in range(H)]
    zb = [[-1e9] * W for _ in range(H)]
    for (o, du, dv, n, f, tex, d, shade, tpass) in [a + (tp,) for tp in (0, 1) for a in allf]:
        if dot(n, c) <= 1e-6 or tex is None or not os.path.exists(tex):
            continue
        uv = f.get('uv') or f.get('_auto')
        rot = f.get('rotation', 0)
        # screen affine map
        sx = lambda p: (dot(p, r) - x0) * scale
        sy = lambda p: (y1 - dot(p, u)) * scale
        P = (sx(o), sy(o))
        A = (dot(du, r) * scale, -dot(du, u) * scale)
        B = (dot(dv, r) * scale, -dot(dv, u) * scale)
        det = A[0] * B[1] - A[1] * B[0]
        if abs(det) < 1e-6:
            continue
        corners = [(P[0] + s * A[0] + t * B[0], P[1] + s * A[1] + t * B[1]) for s in (0, 1) for t in (0, 1)]
        ix0, ix1 = max(0, int(min(q[0] for q in corners))), min(W - 1, int(max(q[0] for q in corners)) + 1)
        iy0, iy1 = max(0, int(min(q[1] for q in corners))), min(H - 1, int(max(q[1] for q in corners)) + 1)
        z0 = dot(o, c)
        zs, zt = dot(du, c), dot(dv, c)
        k = SHADE[d] if shaded else 1.0
        # normal-based shading for rotated faces: pick by dominant axis
        if shaded:
            k = 0.55 + 0.45 * max(0.0, (n[1] + 1) / 2) if abs(n[1]) > 0.5 else 0.68 + 0.14 * abs(n[2])
        for py in range(iy0, iy1 + 1):
            for px_ in range(ix0, ix1 + 1):
                qx, qy = px_ + 0.5 - P[0], py + 0.5 - P[1]
                s = (qx * B[1] - qy * B[0]) / det
                t = (A[0] * qy - A[1] * qx) / det
                if s < 0 or s >= 1 or t < 0 or t >= 1:
                    continue
                z = z0 + s * zs + t * zt
                if z <= zb[py][px_] + 1e-4:
                    continue
                if rot == 0: p, q = s, t
                elif rot == 90: p, q = t, 1 - s
                elif rot == 180: p, q = 1 - s, 1 - t
                else: p, q = 1 - t, s
                tu = (uv[0] + p * (uv[2] - uv[0])) / 16
                tv = (uv[1] + q * (uv[3] - uv[1])) / 16
                col = sample(tex, tu, tv, frame)
                if tpass == 0:
                    if col[3] < 250:
                        continue
                    zb[py][px_] = z
                    img[py][px_] = tuple(min(255, int(col[i] * k)) for i in range(3))
                else:
                    if col[3] >= 250 or col[3] < 8:
                        continue
                    a = col[3] / 255.0
                    old = img[py][px_]
                    img[py][px_] = tuple(min(255, int(col[i] * k * a + old[i] * (1 - a))) for i in range(3))
    write_png(out, W, H, img)
    return W, H


def montage(files, out, gap=8, bg=(176, 184, 192)):
    imgs = []
    for f in files:
        data = read_png_rgb(f)
        imgs.append(data)
    H = max(len(i) for i in imgs)
    rows = [[] for _ in range(H)]
    for im in imgs:
        w = len(im[0])
        for y in range(H):
            rows[y] += (im[y] if y < len(im) else [bg] * w) + [bg] * gap
    write_png(out, len(rows[0]), H, rows)


def read_png_rgb(path):
    _cache.pop(path, None)
    return [[p[:3] for p in row] for row in read_png(path)]


# ------------------------------------------------------------------ geometric check
def check(path):
    """Returns a list of problems for one model json."""
    problems = []
    m = load_model(path)
    els = m['elements']
    planes = {}
    for i, el in enumerate(els):
        name = el.get('name', str(i))
        for v in list(el['from']) + list(el['to']):
            if v < -16 or v > 32:
                problems.append('%s: element outside -16..32' % name)
                break
        for d, f in el['faces'].items():
            if not f.get('texture') or resolve(m, f['texture']) is None:
                problems.append('%s.%s: no texture / undefined variable' % (name, d))
            for v in f.get('uv', []):
                if v < 0 or v > 16:
                    problems.append('%s.%s: uv %s outside 0..16' % (name, d, f['uv']))
                    break
            a, b = el['from'], el['to']
            ax = {'up': 1, 'down': 1, 'north': 2, 'south': 2, 'west': 0, 'east': 0}[d]
            pos = b[ax] if d in ('up', 'south', 'east') else a[ax]
            rect = tuple((a[k], b[k]) for k in range(3) if k != ax)
            if not el.get('rotation'):
                planes.setdefault((d, round(pos, 3)), []).append((name, rect))
    for (d, pos), lst in planes.items():
        for i in range(len(lst)):
            for j in range(i + 1, len(lst)):
                (n1, r1), (n2, r2) = lst[i], lst[j]
                if all(min(r1[k][1], r2[k][1]) - max(r1[k][0], r2[k][0]) > 1e-6 for k in range(2)):
                    problems.append('coplanar overlap %s: %s / %s at %s' % (d, n1, n2, pos))
    return problems


def element_corners(el):
    (x0, y0, z0), (x1, y1, z1) = el['from'], el['to']
    pts = [(x, y, z) for x in (x0, x1) for y in (y0, y1) for z in (z0, z1)]
    r = el.get('rotation')
    if r:
        pts = [rot_point(p, r['axis'], r['angle'], r['origin']) for p in pts]
    return pts


def rotor_clearance(rotor_path, static_path, limit=8.0):
    """Turning about the vertical axle through (8, 8): the largest radius of the rotor model, and every pair
    (rotor box, static box) sharing a height range whose radii overlap, i.e. that could touch while turning.
    A rotor box is taken as the full ring between its smallest and largest radius over its own corners
    (conservative); static boxes by their own ring. Returns (max radius, list of problems)."""
    def ring(el):
        pts = element_corners(el)
        rs = [math.hypot(p[0] - 8, p[2] - 8) for p in pts]
        x0, x1 = min(p[0] for p in pts), max(p[0] for p in pts)
        z0, z1 = min(p[2] for p in pts), max(p[2] for p in pts)
        # nearest point of the footprint rectangle to the axle
        nx = 0 if x0 <= 8 <= x1 else min(abs(x0 - 8), abs(x1 - 8))
        nz = 0 if z0 <= 8 <= z1 else min(abs(z0 - 8), abs(z1 - 8))
        return math.hypot(nx, nz), max(rs), min(p[1] for p in pts), max(p[1] for p in pts)
    rotor = [ring(e) for e in load_model(rotor_path)['elements']]
    static = [(e.get('name'), ring(e)) for e in load_model(static_path)['elements']]
    problems = []
    for i, (rmin, rmax, y0, y1) in enumerate(rotor):
        for name, (smin, smax, sy0, sy1) in static:
            if y0 >= sy1 - 1e-6 or y1 <= sy0 + 1e-6:
                continue
            if rmax > smin + 1e-6 and smax > rmin + 1e-6:
                problems.append('rotor element %d (r %.2f..%.2f, y %.2f..%.2f) vs static %s (r %.2f..%.2f, y %.2f..%.2f)'
                                % (i, rmin, rmax, y0, y1, name, smin, smax, sy0, sy1))
    return max(r[1] for r in rotor), problems


def main(argv):
    if len(argv) > 1 and argv[1] == '--check':
        bad = 0
        for path in argv[2:]:
            problems = check(path)
            bad += len(problems)
            print('%s: %s' % (os.path.basename(path), 'ok' if not problems else '; '.join(problems)))
        sys.exit(1 if bad else 0)
    scale, view, args = 12, 'iso', []
    i = 1
    while i < len(argv):
        if argv[i] == '--scale': scale = int(argv[i + 1]); i += 2
        elif argv[i] == '--view': view = argv[i + 1]; i += 2
        else: args.append(argv[i]); i += 1
    out, rest = args[0], args[1:]
    items = []
    for tok in rest:
        if tok.endswith('.json'):
            items.append([tok, [0, 0, 0, 0]])
        else:
            vals = [float(v) for v in tok.split(',')]
            items[-1][1] = (vals + [0, 0, 0, 0])[:4]
    render([(p, tuple(pl)) for p, pl in items], out, scale, view)


if __name__ == '__main__':
    main(sys.argv)
