"""Turns a small piece of the real map into a trail: a smooth closed loop around a park or a lake, and what stands around it.

  make_trail.py fetch tools/places/<id>    asks the open map services once and keeps their replies next to place.json
  make_trail.py build tools/places/<id>    makes assets/trails/<id>.trail and docs/trails/<id>.svg from the saved replies, offline
  make_trail.py check tools/places/<id>    fails unless building again gives exactly the file already there

docs/trails.md tells what goes into place.json and what comes out. Python 3.9, nothing to install.
Inside, x is metres east and y metres north of the middle of the place. A heading is radians clockwise from north."""
import gzip, heapq, json, math, os, re, statistics, sys, urllib.parse, urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
AGENT = {'User-Agent': 'map-tool/1.0'}
TURN = 3.0        # Corners are rounded to this, metres. Where two of them are too close together for it, tighter.
TIGHTEST = 1.5    # But never tighter than this, unless place.json gives another "tightest".
KEEP_OFF = 1.5    # Nothing solid may be closer than this to the middle of the loop.
SIGHT = 170.0     # How far the app draws.
BEYOND = 130.0    # How far past the park the map is asked for.
STEP = 10.0       # Spacing of the ground heights.

class Wrong(Exception): pass

# ---------------------------------------------------------------- plane geometry

def dist(a, b): return math.hypot(a[0] - b[0], a[1] - b[1])
def closed(p): return list(zip(p, p[1:] + p[:1]))
def area(p): return sum(a[0] * b[1] - b[0] * a[1] for a, b in closed(p)) / 2
def around(p): return sum(dist(a, b) for a, b in closed(p))
def inside(q, p):
    odd = False
    for a, b in closed(p):
        if (a[1] > q[1]) != (b[1] > q[1]) and q[0] < (b[0] - a[0]) * (q[1] - a[1]) / (b[1] - a[1]) + a[0]: odd = not odd
    return odd
def to_line(q, a, b):
    dx, dy = b[0] - a[0], b[1] - a[1]; n = dx * dx + dy * dy
    t = 0 if n == 0 else max(0, min(1, ((q[0] - a[0]) * dx + (q[1] - a[1]) * dy) / n))
    return math.hypot(a[0] + t * dx - q[0], a[1] + t * dy - q[1])
def to_edge(q, p): return min(to_line(q, a, b) for a, b in closed(p))
def to_path(q, p): return min(to_line(q, a, b) for a, b in zip(p, p[1:]))
def cross(o, a, b): return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0])
def meet(a, b, c, d): return cross(a, b, c) * cross(a, b, d) < 0 and cross(c, d, a) * cross(c, d, b) < 0
def simple(p):
    e = closed(p); n = len(e)
    return not any(meet(*e[i], *e[j]) for i in range(n) for j in range(i + 2, n) if (j + 1) % n != i)

def thin(p, off):
    """Leaves out points of a line that are within [off] of it anyway."""
    if len(p) < 3: return p
    k = max(range(1, len(p) - 1), key=lambda i: to_line(p[i], p[0], p[-1]))
    return thin(p[:k + 1], off)[:-1] + thin(p[k:], off) if to_line(p[k], p[0], p[-1]) > off else [p[0], p[-1]]
def thin_ring(p, off):
    p = [q for i, q in enumerate(p) if dist(q, p[i - 1]) > 0.01]
    m = (sum(q[0] for q in p) / len(p), sum(q[1] for q in p) / len(p))
    i = max(range(len(p)), key=lambda i: dist(p[i], m)); p = p[i:] + p[:i]
    k = max(range(len(p)), key=lambda i: dist(p[i], p[0]))
    return thin(p[:k + 1], off)[:-1] + thin(p[k:] + p[:1], off)[:-1]

def clip(p, box):
    """The parts of a line inside a box."""
    out = []; now = []
    for a, b in zip(p, p[1:]):
        t0, t1 = 0.0, 1.0; dx, dy = b[0] - a[0], b[1] - a[1]
        for d, q in ((-dx, a[0] - box[0]), (dx, box[2] - a[0]), (-dy, a[1] - box[1]), (dy, box[3] - a[1])):
            if d == 0:
                if q < 0: t1 = -1
            elif d < 0: t0 = max(t0, q / d)
            else: t1 = min(t1, q / d)
        if t0 >= t1:
            if len(now) > 1: out.append(now)
            now = []; continue
        c, d = ((a[0] + t * dx, a[1] + t * dy) for t in (t0, t1))
        if t0 > 0 or not now:
            if len(now) > 1: out.append(now)
            now = [c]
        now.append(d)
        if t1 < 1: out.append(now); now = []
    return out + ([now] if len(now) > 1 else [])

def triangles(p):
    """Cuts a flat shape into triangles, as places in its list of corners."""
    ix = list(range(len(p))); out = []; way = 1 if area(p) > 0 else -1
    while len(ix) > 3:
        for k in range(len(ix)):
            i, j, l = ix[k - 1], ix[k], ix[(k + 1) % len(ix)]
            if way * cross(p[i], p[j], p[l]) <= 0: continue
            if any(m not in (i, j, l) and all(way * cross(p[a], p[b], p[m]) >= 0 for a, b in ((i, j), (j, l), (l, i))) for m in ix): continue
            out += [i, j, l]; del ix[k]; break
        else:
            # Only corners on a straight line are left, or the shape crosses itself.
            k = min(range(len(ix)), key=lambda k: abs(cross(p[ix[k - 1]], p[ix[k]], p[ix[(k + 1) % len(ix)]]))); del ix[k]
    return out + ix

# ---------------------------------------------------------------- the map

class Plane:
    """Flat metres around one spot. Off by millimetres over a park."""
    def __init__(self, lat, lon):
        self.lat, self.lon = lat, lon; f = math.radians(lat)
        self.ky = 111132.954 - 559.822 * math.cos(2 * f) + 1.175 * math.cos(4 * f)
        self.kx = 111412.84 * math.cos(f) - 93.5 * math.cos(3 * f) + 0.118 * math.cos(5 * f)
    def at(self, lat, lon): return ((lon - self.lon) * self.kx, (lat - self.lat) * self.ky)
    def back(self, x, y): return (self.lat + y / self.ky, self.lon + x / self.kx)

class Shape:
    """A way of the map, or the outer edge of a relation."""
    def __init__(self, key, tags, nodes, points): self.key, self.tags, self.nodes, self.points = key, tags, nodes, points
    ring = property(lambda self: len(self.points) > 3 and self.points[0] == self.points[-1])

def shapes(elements, plane):
    out = []; seen = set()
    for e in sorted(elements, key=lambda e: (e['type'], e['id'])):
        if (e['type'], e['id']) in seen: continue
        seen.add((e['type'], e['id'])); key = '%s/%d' % (e['type'], e['id'])
        if e['type'] == 'way': out.append(Shape(key, e.get('tags', {}), e['nodes'], [plane.at(g['lat'], g['lon']) for g in e['geometry']]))
        elif e['type'] == 'relation':
            parts = [[plane.at(g['lat'], g['lon']) for g in m['geometry']] for m in e['members'] if m['type'] == 'way' and m.get('role') != 'inner' and all(m.get('geometry') or [None])]
            while parts:
                p = parts.pop(0); more = True
                while p[0] != p[-1] and more:
                    more = False
                    for i, q in enumerate(parts):
                        if q[0] == p[-1] or q[-1] == p[-1]: p = p + (q if q[0] == p[-1] else q[::-1])[1:]; del parts[i]; more = True; break
                out.append(Shape(key, e.get('tags', {}), [], p))
    return out

def number(text):
    m = re.match(r'\s*(\d+(?:\.\d+)?)\s*(m|ft|\')?', text or '')
    return float(m[1]) * (0.3048 if m[2] in ('ft', "'") else 1) if m else None

GREEN = {('leisure', 'park'), ('leisure', 'garden'), ('leisure', 'nature_reserve'), ('landuse', 'cemetery'), ('landuse', 'recreation_ground'), ('natural', 'water')}

def outline_of(place, all_shapes, box):
    rings = [s for s in all_shapes if s.ring]
    if place.get('osm'):
        found = [s for s in rings if s.key == place['osm']]
        if not found: raise Wrong('%s is not a closed shape in the saved map' % place['osm'])
    else:
        found = [s for s in rings if GREEN & set(s.tags.items()) and all(box[0] <= x <= box[2] and box[1] <= y <= box[3] for x, y in s.points)]
        if not found: raise Wrong('no park or lake lies wholly inside the box; give its map id as "osm"')
    return max(found, key=lambda s: (abs(area(s.points[:-1])), s.key))

# ---------------------------------------------------------------- the way round

FOOT = ('footway', 'path', 'pedestrian', 'cycleway', 'track', 'living_street')

def ring_of_paths(all_shapes, outline, reach):
    """The shortest closed way around the outline over paths and sidewalks the map really has, without crossing a street or going into the park."""
    links = {}; spot = {}
    for s in all_shapes:
        if s.tags.get('highway') not in FOOT or s.tags.get('footway') == 'crossing' or s.tags.get('area') == 'yes' or s.tags.get('tunnel') or s.tags.get('bridge'): continue
        for m, n, a, b in zip(s.nodes, s.nodes[1:], s.points, s.points[1:]):
            k = max(1, int(dist(a, b)))
            on = [(a[0] + (b[0] - a[0]) * i / k, a[1] + (b[1] - a[1]) * i / k) for i in range(k + 1)]
            if any(to_edge(q, outline) > (0.5 if inside(q, outline) else reach) for q in on): continue
            spot[m], spot[n] = a, b; links.setdefault(m, {})[n] = links.setdefault(n, {})[m] = dist(a, b)
    # Any way round crosses a line going east from inside the park an odd number of times. So look for the shortest way from a place back to
    # itself that is on the other side of that line.
    heart = within(outline)
    def over(m, n):
        a, b = spot[m], spot[n]
        return (a[1] > heart[1]) != (b[1] > heart[1]) and heart[0] < (b[0] - a[0]) * (heart[1] - a[1]) / (b[1] - a[1]) + a[0]
    best = None
    for start in sorted({m for m in links for n in links[m] if over(m, n)}):
        far = {(start, False): 0.0}; came = {}; queue = [(0.0, start, False)]
        while queue:
            d, m, side = heapq.heappop(queue)
            if d > far[m, side]: continue
            if (m, side) == (start, True): break
            for n in sorted(links[m]):
                to = (n, side != over(m, n)); e = d + links[m][n]
                if e < far.get(to, math.inf): far[to] = e; came[to] = (m, side); heapq.heappush(queue, (e,) + to)
        if (start, True) in far and (best is None or far[start, True] < best[0] - 1e-6):
            way = []; q = (start, True)
            while q in came: way.append(spot[q[0]]); q = came[q]
            if simple(way): best = (far[start, True], way)
    return best and best[1]

def within(p):
    """A place well inside a shape."""
    xs = [q[0] for q in p]; ys = [q[1] for q in p]
    grid = [(min(xs) + (max(xs) - min(xs)) * (i + .5) / 20, min(ys) + (max(ys) - min(ys)) * (j + .5) / 20) for i in range(20) for j in range(20)]
    return max((q for q in grid if inside(q, p)), key=lambda q: to_edge(q, p))

def beside(outline, off, crinkle):
    """The outline without crinkles smaller than [crinkle], moved outwards by [off]; inwards when that is less than 0."""
    p = thin_ring(outline, crinkle)
    if area(p) < 0: p = p[::-1]
    lines = []
    for a, b in closed(p):
        d = dist(a, b); nx, ny = (b[1] - a[1]) / d * off, (a[0] - b[0]) / d * off
        lines.append(((a[0] + nx, a[1] + ny), (b[0] + nx, b[1] + ny)))
    out = []
    for (a, b), (c, d) in zip(lines[-1:] + lines[:-1], lines):
        ux, uy, vx, vy = b[0] - a[0], b[1] - a[1], d[0] - c[0], d[1] - c[1]; k = ux * vy - uy * vx
        if abs(k) < 1e-6 * math.hypot(ux, uy) * math.hypot(vx, vy): out.append(b); continue
        t = ((c[0] - a[0]) * vy - (c[1] - a[1]) * vx) / k; q = (a[0] + t * ux, a[1] + t * uy)
        # A very sharp corner would shoot far out, so cut it off.
        out += [q] if dist(q, b) < 4 * abs(off) else [b, c]
    if not simple(out) or min(to_edge(q, p) for q in out) < abs(off) * 0.7: raise Wrong('the outline is too crinkled to go around at %.1f m; try another offset' % off)
    return out

def merged(p, i):
    """The ring with corner i and the nearer one beside it made into one, where the lines outside them meet."""
    n = len(p); j = (i + 1) % n if dist(p[i], p[(i + 1) % n]) < dist(p[i], p[i - 1]) else i
    b, c = p[j - 1], p[j]; a, d = p[(j - 2) % n], p[(j + 1) % n]; q = ((b[0] + c[0]) / 2, (b[1] + c[1]) / 2)
    ux, uy, vx, vy = b[0] - a[0], b[1] - a[1], d[0] - c[0], d[1] - c[1]; k = ux * vy - uy * vx
    if abs(k) > 0.05 * math.hypot(ux, uy) * math.hypot(vx, vy):
        t = ((c[0] - a[0]) * vy - (c[1] - a[1]) * vx) / k; o = (a[0] + t * ux, a[1] + t * uy)
        if dist(o, q) < 2 * TURN: q = o
    out = list(p); out[j] = q; del out[(j - 1) % n]
    return out

def smooth(ring, clockwise, tightest=TIGHTEST):
    """Rounds every corner with an arc that touches both sides. Gives pieces: x, y, heading, turn per metre (right is more than 0), length."""
    p = thin_ring(ring, 0.3)
    if (area(p) < 0) != clockwise: p = p[::-1]
    return rounded(p, tightest)

def rounded(p, tightest):
    n = len(p); long = [dist(p[i], p[(i + 1) % n]) for i in range(n)]
    way = [math.atan2(p[(i + 1) % n][0] - p[i][0], p[(i + 1) % n][1] - p[i][1]) for i in range(n)]
    turn = [math.remainder(way[i] - way[i - 1], math.tau) for i in range(n)]
    # Gentle bends get a wide arc and sharp corners one of TURN, so nothing is cut more than it has to be.
    cut = [TURN * max(1.0, math.tan(abs(t) / 2)) for t in turn]
    fit = [min(1.0, long[i] / (cut[i] + cut[(i + 1) % n])) for i in range(n)]
    cut = [c * min(fit[i - 1], fit[i]) for i, c in enumerate(cut)]
    bow = [c / math.tan(abs(t) / 2) if abs(t) > 1e-9 else math.inf for c, t in zip(cut, turn)]; i = min(range(n), key=lambda i: bow[i])
    if bow[i] < tightest - 1e-9:
        if n < 4: raise Wrong('a corner at %.0f, %.0f would need a turn of %.1f m' % (p[i] + (bow[i],)))
        return rounded(merged(p, i), tightest)
    out = []
    for i in range(n):
        x, y = p[i]; h = way[i - 1]; t = turn[i]
        if abs(t) > 1e-9:
            r = bow[i]
            out.append((x - math.sin(h) * cut[i], y - math.cos(h) * cut[i], h, math.copysign(1 / r, t), r * abs(t)))
        else: cut[i] = 0
        h = way[i]; l = long[i] - cut[i] - cut[(i + 1) % n]
        if l > 1e-6: out.append((x + math.sin(h) * cut[i], y + math.cos(h) * cut[i], h, 0.0, l))
    # Begins halfway along its longest straight, away from any corner.
    k = max(range(len(out)), key=lambda i: (out[i][3] == 0, out[i][4])); x, y, h, _, l = out[k]
    if out[k][3] == 0: return [(x + math.sin(h) * l / 2, y + math.cos(h) * l / 2, h, 0.0, l / 2)] + out[k + 1:] + out[:k] + [(x, y, h, 0.0, l / 2)]
    return out

def along(piece, d):
    x, y, h, c, _ = piece
    if c == 0: return (x + math.sin(h) * d, y + math.cos(h) * d)
    return (x + (math.cos(h) - math.cos(h + c * d)) / c, y + (math.sin(h + c * d) - math.sin(h)) / c)

def begin(pieces, q):
    """The same loop, starting from its point nearest to [q]."""
    i, d = min(((i, p[4] * k / n) for i, p in enumerate(pieces) for n in [max(1, math.ceil(p[4] * 10))] for k in range(n)), key=lambda t: dist(q, along(pieces[t[0]], t[1])))
    p = pieces[i]; x, y = along(p, d)[:2]
    first = (x, y, p[2] + p[3] * d, p[3], p[4] - d); last = [tuple(p[:4]) + (d,)] if d > 0 else []
    out = [first] + pieces[i + 1:] + pieces[:i] + last
    # The old start may have cut a straight in two.
    for k in range(len(out) - 1, 0, -1):
        a, b = out[k - 1], out[k]
        if a[3] == b[3] == 0 and dist(along(a, a[4]), b) < 1e-6 and abs(math.sin(a[2] - b[2])) < 1e-9: out[k - 1:k + 1] = [tuple(a[:4]) + (a[4] + b[4],)]
    return out

def dots(pieces, step=0.5): return [along(p, p[4] * i / k) for p in pieces for k in [max(1, math.ceil(p[4] / step))] for i in range(k)]

# ---------------------------------------------------------------- what stands around

CLASS = {'motorway': 14, 'trunk': 14, 'primary': 12, 'secondary': 11, 'tertiary': 10, 'residential': 9, 'unclassified': 8, 'living_street': 6, 'service': 4}

def streets(all_shapes, box):
    roads = [s for s in all_shapes if s.tags.get('highway', '').replace('_link', '') in CLASS and s.tags.get('area') != 'yes']
    # Crossings are drawn from curb to curb, so they tell how wide a street really is.
    seen = {}
    for c in all_shapes:
        if c.tags.get('footway') != 'crossing': continue
        for r in roads:
            for k in set(c.nodes) & set(r.nodes):
                i = r.nodes.index(k); a, b = r.points[max(0, i - 1)], r.points[min(len(r.points) - 1, i + 1)]; d = dist(a, b)
                if d == 0: continue
                u, v = c.points[0], c.points[-1]; wide = abs((v[0] - u[0]) * (b[1] - a[1]) - (v[1] - u[1]) * (b[0] - a[0])) / d
                # Only one that goes nearly straight over.
                if wide > 0.9 * dist(u, v) and wide > 4: seen.setdefault(r.tags.get('name', r.key), []).append(wide)
    out = []
    for r in roads:
        name = r.tags.get('name', ''); told = number(r.tags.get('width')); m = seen.get(name or r.key)
        if told: wide, how = told, 't'
        elif m: wide, how = statistics.median(m), 'm'
        else:
            parked = any(k.startswith('parking') and v in ('parallel', 'lane', 'yes', 'on_street') for k, v in r.tags.items())
            lanes = number(r.tags.get('lanes')); wide = lanes * 3.2 + (4.4 if parked else 0) if lanes else CLASS[r.tags['highway'].replace('_link', '')]; how = 'a'
        for p in clip(r.points, box): out.append((name, r.tags['highway'], wide, how, thin(p, 0.1)))
    return out

def buildings(all_shapes):
    out = []
    for s in all_shapes:
        if 'building' not in s.tags or s.tags['building'] == 'no' or not s.ring: continue
        told = number(s.tags.get('height')); floors = number(s.tags.get('building:levels')); p = thin_ring(s.points[:-1], 0.2)
        if len(p) < 3 or abs(area(p)) < 4: continue
        if area(p) < 0: p = p[::-1]
        kind = s.tags['building']; small = kind in ('garage', 'garages', 'shed', 'roof', 'carport')
        high, how = (told, 'r') if told else (floors * 3.2, 'f') if floors else (3.0 if small else 7.0, 'a')
        out.append((s.key, kind, high, how, p))
    return out

FLAT = [('water', {('natural', 'water'), ('leisure', 'swimming_pool')}), ('playground', {('leisure', 'playground')}), ('pitch', {('leisure', 'pitch')}),
        ('sand', {('natural', 'sand'), ('natural', 'beach')}), ('grass', {('landuse', 'grass'), ('landuse', 'meadow'), ('natural', 'grassland')}),
        ('wood', {('natural', 'wood'), ('landuse', 'forest')}), ('park', {('leisure', 'park'), ('leisure', 'garden'), ('landuse', 'cemetery'), ('landuse', 'recreation_ground')}),
        ('parking', {('amenity', 'parking')})]
ORDER = ('park', 'wood', 'grass', 'sand', 'parking', 'water', 'playground', 'pitch')

def flats(all_shapes, outline):
    out = []
    for s in all_shapes:
        if not s.ring or 'building' in s.tags: continue
        kind = next((k for k, tags in FLAT if tags & set(s.tags.items())), 'park' if s.key == outline.key else None)
        if not kind: continue
        p = thin_ring(s.points[:-1], 0.1)
        if len(p) < 3: continue
        if area(p) < 0: p = p[::-1]
        out.append((kind, s.tags.get('sport') or s.tags.get('name', ''), s.tags.get('surface', ''), p, s.key == outline.key))
    return sorted(out, key=lambda a: ORDER.index(a[0]))

def trees(place, folder, elements, plane):
    out = [(plane.at(e['lat'], e['lon']), (number(e['tags'].get('diameter')) or 0) * 100, e['tags'].get('species') or e['tags'].get('genus', ''))
           for e in sorted(elements, key=lambda e: e['id']) if e['type'] == 'node' and e.get('tags', {}).get('natural') == 'tree']
    how = place.get('trees')
    if how:
        for t in load(folder, 'trees'):
            if how['point'] not in t or any(t.get(k) not in v for k, v in how.get('keep', {}).items()): continue
            lon, lat = t[how['point']]['coordinates']; q = plane.at(lat, lon)
            if all(dist(q, o[0]) > 1 for o in out): out.append((q, float(t.get(how['trunk_inches']) or 0) * 2.54, t.get(how['species'], '').split(' - ')[0]))
    return sorted(out)

# ---------------------------------------------------------------- saved replies

def load(folder, name):
    with gzip.open(os.path.join(folder, name + '.json.gz')) as f: return json.load(f)
def keep(folder, name, data):
    json.loads(data)
    with open(os.path.join(folder, name + '.json.gz'), 'wb') as f: f.write(gzip.compress(data, mtime=0))
    print('kept', name, len(data) // 1000, 'kB')
def ask(url, data=None):
    with urllib.request.urlopen(urllib.request.Request(url, urllib.parse.urlencode(data).encode() if data else None, AGENT), timeout=90) as r: return r.read()

def plan(place, folder):
    """The saved map, the outline, the plane around it and the box in metres."""
    if 'bbox' not in place: raise Wrong('no box yet: run fetch first')
    m = load(folder, 'osm'); lat0, lon0, lat1, lon1 = place['bbox']
    if m.get('remark'): raise Wrong('the map reply is incomplete: ' + m['remark'])
    plane = Plane((lat0 + lat1) / 2, (lon0 + lon1) / 2); box = plane.at(lat0, lon0) + plane.at(lat1, lon1)
    found = shapes(m['elements'], plane)
    return m, plane, box, found, outline_of(place, found, box)
def grid(box): return math.floor(box[0] / STEP) * STEP, math.floor(box[1] / STEP) * STEP, math.ceil(box[2] / STEP) - math.floor(box[0] / STEP) + 1, math.ceil(box[3] / STEP) - math.floor(box[1] / STEP) + 1

def fetch(place, folder):
    if 'bbox' not in place:
        # Only a map id: asks where it is, and writes a box around it into place.json.
        if 'osm' not in place: raise Wrong('place.json needs "osm" or "bbox"')
        kind, n = place['osm'].split('/'); e = json.loads(ask('https://overpass-api.de/api/interpreter', {'data': '[out:json];%s(%d);out bb;' % ({'way': 'way', 'relation': 'rel'}[kind], int(n))}))['elements']
        if not e: raise Wrong('the map has no ' + place['osm'])
        b = e[0]['bounds']; f = Plane(b['minlat'], b['minlon'])
        place['bbox'] = [round(v, 5) for v in f.back(-BEYOND, -BEYOND) + tuple(p + q / k for p, q, k in ((b['maxlat'], BEYOND, f.ky), (b['maxlon'], BEYOND, f.kx)))]
        with open(os.path.join(folder, 'place.json'), 'w') as o: json.dump(place, o, indent=2, ensure_ascii=False); o.write('\n')
    if not os.path.exists(os.path.join(folder, 'osm.json.gz')):
        q = '[out:json][timeout:60][bbox:%s];(way;node[~"."~"."];relation["type"="multipolygon"];);out body geom qt;' % ','.join(map(str, place['bbox']))
        keep(folder, 'osm', ask('https://overpass-api.de/api/interpreter', {'data': q}))
    south, west, north, east = place['bbox']; how = place.get('trees')
    if how and not os.path.exists(os.path.join(folder, 'trees.json.gz')):
        fields = [how[k] for k in ('point', 'species', 'trunk_inches')] + list(how.get('keep', {}))
        keep(folder, 'trees', ask(how['url'] + '?' + urllib.parse.urlencode({'$select': ','.join(fields), '$where': how['area'].format(south=south, west=west, north=north, east=east), '$order': ':id', '$limit': 5000})))
    if place.get('ground') and not os.path.exists(os.path.join(folder, 'ground.json.gz')):
        if place['ground'] != 'usgs-3dep': raise Wrong('unknown source of heights')
        _, plane, box, _, _ = plan(place, folder); x0, y0, nx, ny = grid(box)
        spots = [plane.back(x0 + i * STEP, y0 + j * STEP) for j in range(ny) for i in range(nx)]; got = []
        for k in range(0, len(spots), 800):
            r = json.loads(ask('https://elevation.nationalmap.gov/arcgis/rest/services/3DEPElevation/ImageServer/getSamples', {
                'geometry': json.dumps({'points': [[round(o, 8), round(a, 8)] for a, o in spots[k:k + 800]], 'spatialReference': {'wkid': 4326}}),
                'geometryType': 'esriGeometryMultipoint', 'returnFirstValueOnly': 'true', 'interpolation': 'RSP_BilinearInterpolation', 'f': 'json'}))
            if len(r.get('samples', [])) != len(spots[k:k + 800]): raise Wrong('heights are missing: %s' % str(r)[:200])
            got += [[round(s['location']['x'], 8), round(s['location']['y'], 8), s['value'], s['resolution']] for s in sorted(r['samples'], key=lambda s: s['locationId'])]
        keep(folder, 'ground', json.dumps(got).encode())

# ---------------------------------------------------------------- putting it together

def make(place, folder):
    m, plane, box, found, park = plan(place, folder)
    outline = park.points[:-1]; how = place.get('route', 'auto')
    houses = buildings(found); roads = streets(found, box); flat = flats(found, park); tightest = place.get('tightest', TIGHTEST)
    def ride(ring):
        """The smooth loop, or a refusal when nobody could ride it."""
        pieces = smooth(ring, place.get('clockwise', True), tightest)
        if 'start' in place: pieces = begin(pieces, plane.at(*place['start']))
        loop = dots(pieces); w, s, e, n = min(q[0] for q in loop), min(q[1] for q in loop), max(q[0] for q in loop), max(q[1] for q in loop)
        for key, _, _, _, p in houses:
            if any(w - 9 < q[0] < e + 9 and s - 9 < q[1] < n + 9 for q in p) and any(inside(q, p) or to_edge(q, p) < KEEP_OFF for q in loop): raise Wrong('the loop runs into building ' + key)
        for name, _, wide, _, p in roads:
            if min(to_path(q, p) for q in loop) < wide / 2: raise Wrong('the loop runs onto ' + (name or 'a street'))
        for f in flat:
            if f[0] == 'water' and any(inside(q, f[3]) for q in loop): raise Wrong('the loop runs into water')
        return ring, pieces, loop
    way = ring_of_paths(found, outline, place.get('reach', 15.0)) if how in ('auto', 'paths') else None; kind = 'paths'
    if way: ring, pieces, loop = ride(way)
    elif how == 'paths': raise Wrong('the map has no closed way around it')
    else:
        kind = 'outline'; done = None
        # As far out as there is room, with the outline no straighter than it has to be.
        for off in [place['offset']] if 'offset' in place else [3.0, 2.0, 1.5, 1.0]:
            for crinkle in (1.0, 1.5, 2.0, 2.5):
                try: done = done or ride(beside(outline, off, crinkle))
                except Wrong as e: why = e
        if not done: raise why
        ring, pieces, loop = done
    length = sum(p[4] for p in pieces)
    near = lambda q: min(dist(q, l) for l in loop[::4])
    houses = [b for b in houses if min(near(q) for q in b[4]) < SIGHT]
    flat = [f for f in flat if min(near(q) for q in f[3]) < SIGHT]
    paths = [(1 if s.tags.get('footway') == 'crossing' else 0, s.tags.get('surface', ''), thin(p, 0.1)) for s in found if s.tags.get('highway') in FOOT + ('steps',) for p in clip(s.points, box)]
    wood = [t for t in trees(place, folder, m['elements'], plane) if box[0] <= t[0][0] <= box[2] and box[1] <= t[0][1] <= box[3]]
    # A trunk in the rider's face helps nobody: those are moved straight sideways to KEEP_OFF, and marked. One out on a street is left out.
    stood = []; dropped = 0
    for q, trunk, name in wood:
        if any(to_path(q, r[4]) < r[2] / 2 - 1 for r in roads): dropped += 1; continue
        i = min(range(len(loop)), key=lambda i: dist(q, loop[i])); c = loop[i]; moved = dist(q, c) < KEEP_OFF
        if moved:
            a, b = loop[i - 1], loop[(i + 1) % len(loop)]; d = math.copysign((KEEP_OFF + 0.1) / dist(a, b), cross(a, b, q))
            q = (c[0] - (b[1] - a[1]) * d, c[1] + (b[0] - a[0]) * d)
        stood.append((q, trunk, name, moved))
    land = None
    if place.get('ground'):
        x0, y0, nx, ny = grid(box); got = load(folder, 'ground')
        if len(got) != nx * ny or dist(plane.at(got[0][1], got[0][0]), (x0, y0)) > 0.1 or dist(plane.at(got[-1][1], got[-1][0]), (x0 + (nx - 1) * STEP, y0 + (ny - 1) * STEP)) > 0.1: raise Wrong('the saved heights belong to another box; fetch them again')
        land = (x0, y0, nx, ny, [float(g[2]) for g in got])
    return dict(place=place, plane=plane, date=m['osm3s']['timestamp_osm_base'], outline=outline, ring=ring, how=kind, pieces=pieces, loop=loop, length=length,
                houses=houses, roads=roads, flat=flat, paths=paths, trees=stood, dropped=dropped, land=land, box=box)

def text(t):
    cm = lambda p: ' '.join('%d %d' % (round(x * 100), round(y * 100)) for x, y in p)
    word = lambda s: re.sub(r'[\t\n\r]+', ' ', s)
    place = t['place']; out = ['UPSLOPE TRAIL 1', 'id\t' + place['id'], 'title\t' + word(place['title']), 'middle\t%.7f\t%.7f' % (t['plane'].lat, t['plane'].lon),
        'credit\tMap data © OpenStreetMap contributors, ODbL, openstreetmap.org/copyright']
    if place.get('trees'): out.append('credit\t' + word(place['trees']['credit']))
    if t['land']: out.append('credit\tGround heights: U.S. Geological Survey, 3D Elevation Program')
    out += ['date\t' + t['date'], 'way\t%s\t%.3f' % (t['how'], around(t['ring']))]
    out += ['loop\t%.6f\t%.6f\t%.9f\t%.9f\t%.6f' % p for p in t['pieces']]
    if t['land']: x0, y0, nx, ny, h = t['land']; out.append('ground\t%d\t%d\t%d\t%d\t%d\t%s' % (x0, y0, STEP, nx, ny, ' '.join('%d' % round(v * 100) for v in h)))
    out += ['area\t%s\t%s\t%s\t%d\t%s\t%s' % (k, word(n), word(s), main, cm(p), ' '.join(map(str, triangles(p)))) for k, n, s, p, main in t['flat']]
    out += ['street\t%s\t%s\t%d\t%s\t%s' % (word(n), c, round(w * 100), how, cm(p)) for n, c, w, how, p in t['roads']]
    out += ['path\t%d\t%s\t%s' % (c, word(s), cm(p)) for c, s, p in t['paths']]
    out += ['building\t%s\t%d\t%s\t%s' % (word(k), round(h * 100), how, cm(p)) for _, k, h, how, p in t['houses']]
    out += ['tree\t%s\t%d\t%d\t%s' % (word(n), round(d), moved, cm([q])) for q, d, n, moved in t['trees']]
    return ('\n'.join(out) + '\n').encode()

COLOUR = {'park': '#cfe3b4', 'wood': '#a9cb8c', 'grass': '#bfdc9b', 'sand': '#f0e2b0', 'parking': '#dddddd', 'water': '#a8d3ea', 'playground': '#f3cfa6', 'pitch': '#8fc3b0'}
def picture(t):
    """The place seen from above, north up, to hold next to a map."""
    x0, y0, x1, y1 = t['box']; size = 1400; k = (size - 40) / max(x1 - x0, y1 - y0); ox, oy = (size - k * (x1 - x0)) / 2, (size - k * (y1 - y0)) / 2
    X = lambda x: '%.1f' % (ox + (x - x0) * k); Y = lambda y: '%.1f' % (oy + (y1 - y) * k)
    P = lambda p: ' '.join(X(x) + ',' + Y(y) for x, y in p); safe = lambda s: s.replace('&', '&amp;').replace('<', '&lt;')
    say = lambda x, y, s, more='': '<text x="%s" y="%s" %s>%s</text>' % (x, y, more, safe(s))
    o = ['<svg xmlns="http://www.w3.org/2000/svg" width="%d" height="%d" viewBox="0 0 %d %d" font-family="Helvetica" font-size="15"><rect width="100%%" height="100%%" fill="#f1efea"/>' % ((size,) * 4)]
    line = lambda p, c, w, more='': '<polyline points="%s" fill="none" stroke="%s" stroke-width="%.1f" stroke-linejoin="round" %s/>' % (P(p), c, w, more)
    o += [line(p, '#ffffff', w * k) for _, _, w, _, p in t['roads']]
    o += ['<polygon points="%s" fill="%s" stroke="%s" stroke-width="%s"/>' % (P(p), COLOUR[a], '#2f6b2f' if main else '#7f8f80', 3 if main else 1) for a, _, _, p, main in t['flat']]
    o += [line(p, '#c9b9a0', 1.5 * k, 'stroke-dasharray="4 4"' if c else '') for c, _, p in t['paths']]
    o += ['<polygon points="%s" fill="%s" stroke="#8d7f78" stroke-width="0.7"/>' % (P(p), '#cdbfb8' if how == 'r' else '#e8a0a0') for _, _, _, how, p in t['houses']]
    o += ['<circle cx="%s" cy="%s" r="%.1f" fill="%s" fill-opacity="0.65"/>' % (X(q[0]), Y(q[1]), 1.6 * k, '#d08a1d' if moved else '#3f8f3f') for q, _, _, moved in t['trees']]
    o += ['<polygon points="%s" fill="none" stroke="#d3222a" stroke-width="4"/>' % P(t['loop'][::2])]
    run = 0; mark = 0
    for p in t['pieces']:
        while mark * 100 < run + p[4]:
            q = along(p, mark * 100 - run); o += ['<circle cx="%s" cy="%s" r="5" fill="#fff" stroke="#d3222a" stroke-width="2"/>' % (X(q[0]), Y(q[1])), say(X(q[0] + 2), Y(q[1] + 2), 'start' if mark == 0 else '%d m' % (mark * 100), 'fill="#d3222a" font-weight="bold" stroke="#fff" stroke-width="3" paint-order="stroke"')]; mark += 1
        run += p[4]
    long = {}
    for n, _, _, _, p in t['roads']:
        for a, b in zip(p, p[1:]):
            if n and dist(a, b) > dist(*long.get(n, ((0, 0), (0, 0)))): long[n] = (a, b)
    for n, (a, b) in sorted(long.items()):
        if a[0] > b[0]: a, b = b, a
        x, y = X((a[0] + b[0]) / 2), Y((a[1] + b[1]) / 2)
        o.append(say(x, y, n, 'text-anchor="middle" fill="#444" stroke="#fff" stroke-width="3" paint-order="stroke" transform="rotate(%.1f %s %s)"' % (-math.degrees(math.atan2(b[1] - a[1], b[0] - a[0])), x, y)))
    for a, n, _, p, _ in t['flat']:
        if n and a != 'water': o.append(say(X(sum(q[0] for q in p) / len(p)), Y(sum(q[1] for q in p) / len(p)), n, 'text-anchor="middle" font-size="12" fill="#123"'))
    o += ['<rect x="20" y="1330" width="1000" height="60" fill="#fff" fill-opacity="0.9"/>', say(30, 1355, '%s: one time round is %.1f m. North is up. Orange trees were moved off the loop.' % (t['place']['title'], t['length'])),
          say(30, 1378, '© OpenStreetMap contributors, ODbL' + ('. ' + t['place']['trees']['credit'] if t['place'].get('trees') else ''), 'font-size="12"'),
          '<path d="M1200 1370h%.1f" stroke="#000" stroke-width="4"/>' % (50 * k), say(1200, 1360, '50 m'), '</svg>']
    return '\n'.join(o).encode()

def report(t):
    raw = around(t['ring']); d = lambda f: ', '.join('%s %d' % (k, sum(1 for x in f if x == k)) for k in sorted(set(f)))
    print('one time round %.2f m; the %s it follows %.2f m; smoothing took %.2f m, %.2f%%' % (t['length'], 'mapped path' if t['how'] == 'paths' else 'moved outline', raw, raw - t['length'], 100 * (raw - t['length']) / raw))
    print('the loop strays at most %.2f m from it, and its tightest turn is %.1f m' % (max(to_edge(q, t['ring']) for q in t['loop']), min(1 / abs(p[3]) for p in t['pieces'] if p[3])))
    print('to the outline %.1f to %.1f m; into the park %.1f m' % (min(to_edge(q, t['outline']) for q in t['loop']), max(to_edge(q, t['outline']) for q in t['loop']), max([to_edge(q, t['outline']) for q in t['loop'] if inside(q, t['outline'])] or [0])))
    print('nearest building %.1f m; nearest curb %.1f m' % (min(to_edge(q, b[4]) for b in t['houses'] for q in t['loop']), min(to_path(q, r[4]) - r[2] / 2 for r in t['roads'] for q in t['loop'])))
    print('buildings %d (heights: %s), in the park %d, walls make %d triangles' % (len(t['houses']), d([b[3] for b in t['houses']]), sum(inside(b[4][0], t['outline']) for b in t['houses']), sum(2 * len(b[4]) for b in t['houses'])))
    print('streets', sorted({'%s %.1f %s' % (n or c, w, how) for n, c, w, how, _ in t['roads']}))
    print('areas', d([a[0] + ' ' + a[1] for a in t['flat']])); print('trees %d, left out on a street %d, in the park %d, moved %d' % (len(t['trees']), t['dropped'], sum(inside(q[0], t['outline']) for q in t['trees']), sum(q[3] for q in t['trees'])))
    b, l = t['box'], t['loop']; print('the map reaches %.0f m west, %.0f m south, %.0f m east and %.0f m north of the loop' % (min(q[0] for q in l) - b[0], min(q[1] for q in l) - b[1], b[2] - max(q[0] for q in l), b[3] - max(q[1] for q in l)))
    if t['land']: print('ground %.1f to %.1f m above the sea' % (min(t['land'][4]), max(t['land'][4])))

def main(what, folder):
    with open(os.path.join(folder, 'place.json')) as f: place = json.load(f)
    trail = os.path.join(ROOT, 'android/app/src/main/assets/trails', place['id'] + '.trail'); view = os.path.join(ROOT, 'docs/trails', place['id'] + '.svg')
    if what == 'fetch': return fetch(place, folder)
    t = make(place, folder); made = text(t)
    if what == 'check':
        with open(trail, 'rb') as f:
            if f.read() != made: raise Wrong(trail + ' is not what the saved map gives')
        return print('the same')
    if what != 'build': raise Wrong('fetch, build or check?')
    for path, data in ((trail, made), (view, picture(t))):
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, 'wb') as f: f.write(data)
        print(path, len(data) // 1000, 'kB')
    report(t)

if __name__ == '__main__':
    if len(sys.argv) != 3: sys.exit(__doc__)
    try: main(*sys.argv[1:])
    except Wrong as e: sys.exit('Stopped: %s' % e)
