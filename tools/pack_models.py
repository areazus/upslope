"""Turns .glb models into small files for the app: placed, merged by material, colour picture only.
Usage: pack_models.py <folder with .glb> <folder for .mesh> [name...]
The originals are listed in models.txt. Needs cwebp, from https://developers.google.com/speed/webp.
Layout, little endian: UPM1, 6 floats of bounds, pictures (count, then length and WebP bytes),
parts (count, then picture or -1, cut-out flag, 3 floats of colour, vertex and index counts, vertices, 16-bit indices).
A vertex is 3 floats of position, 4 signed bytes of normal, 2 floats of texture position."""
import json, math, multiprocessing, os, re, struct, subprocess, sys, tempfile
from simplify import simplify

# The most triangles each model may have, for a console that manages about 25 pictures a second. Small plants are drawn in full only close by.
GOALS = {
    'a-frame-cabin': 2600, 'acacia-tree': 4200, 'apple-tree': 6800, 'banana-plant': 5600, 'barn': 2900, 'beach-house': 9700, 'birch-tree': 6000,
    'bracken-fern': 800, 'coconut-palm': 4500, 'dead-tree': 1450, 'desert-mesa': 7800, 'dry-grass': 700, 'fallen-log': 1200, 'fan-palm': 4450,
    'fern': 1300, 'flowering-shrub': 1600, 'granite-boulder': 1700, 'hydrangea-bush': 2200, 'lavender': 1400, 'log-cabin': 10300,
    'meadow-patch': 1500, 'monstera': 2300, 'mossy-boulders': 2550, 'oak-tree': 5000, 'pine-tree': 14000, 'poppies': 1000,
    'red-and-white-lighthouse': 4100, 'rock-arch': 4150, 'round-bale': 480, 'round-bush': 900, 'rowboat': 2500, 'saguaro-cactus': 2750,
    'silo': 3550, 'snowy-rocks': 3700, 'snowy-spruce': 11000, 'stone-cottage': 3600, 'sword-fern': 620, 'tall-grass': 900, 'tree-stump': 820,
    'wildflower-patch': 1800,
}

def mul(a, b): return [[sum(a[i][k] * b[k][j] for k in range(4)) for j in range(4)] for i in range(4)]
ONE = [[float(i == j) for j in range(4)] for i in range(4)]
def local(n):
    if 'matrix' in n: m = n['matrix']; return [[m[c * 4 + r] for c in range(4)] for r in range(4)]
    x, y, z, w = n.get('rotation', (0, 0, 0, 1)); s = n.get('scale', (1, 1, 1)); t = n.get('translation', (0, 0, 0))
    r = [[1-2*(y*y+z*z), 2*(x*y-z*w), 2*(x*z+y*w)], [2*(x*y+z*w), 1-2*(x*x+z*z), 2*(y*z-x*w)], [2*(x*z-y*w), 2*(y*z+x*w), 1-2*(x*x+y*y)]]
    return [[r[i][j] * s[j] for j in range(3)] + [t[i]] for i in range(3)] + [[0, 0, 0, 1]]

def picture(b, kind):
    """As WebP, no more than 512 across. The colours under clear pixels stay, or leaves get pale edges."""
    with tempfile.TemporaryDirectory() as d:
        a, o = os.path.join(d, 'a.' + kind), os.path.join(d, 'o.webp'); open(a, 'wb').write(b)
        w = struct.unpack('>I', b[16:20])[0] if kind == 'png' else next(struct.unpack('>H', b[m.start() + 7:m.start() + 9])[0] for m in re.finditer(b'\xff[\xc0-\xc2]\x00', b))
        subprocess.run(['cwebp', '-quiet', '-q', '75', '-m', '6', '-exact'] + (['-resize', '512', '0'] if w > 512 else []) + [a, '-o', o], check=True)
        return open(o, 'rb').read()

def pack(src, dst, goal):
    b = open(src, 'rb').read(); n = struct.unpack_from('<I', b, 12)[0]; j = json.loads(b[20:20 + n]); base = 28 + n
    def read(i):
        a = j['accessors'][i]; v = j['bufferViews'][a['bufferView']]
        k = {'SCALAR': 1, 'VEC2': 2, 'VEC3': 3, 'VEC4': 4}[a['type']]; f, size = {5126: ('f', 4), 5123: ('H', 2), 5125: ('I', 4), 5121: ('B', 1)}[a['componentType']]
        at = base + v.get('byteOffset', 0) + a.get('byteOffset', 0); step = v.get('byteStride') or k * size
        return [struct.unpack_from('<%d%s' % (k, f), b, at + q * step) for q in range(a['count'])]
    groups = {}
    def visit(i, m):
        node = j['nodes'][i]; m = mul(m, local(node))
        for p in j['meshes'][node['mesh']]['primitives'] if 'mesh' in node else []:
            # The meadow has its own ground.
            if j['materials'][p.get('material', 0)].get('name', '').startswith(('Soil', 'Humus', 'Dirt', 'Leaf_Litter')): continue
            pos = read(p['attributes']['POSITION']); nor = read(p['attributes']['NORMAL']); uv = read(p['attributes']['TEXCOORD_0']) if 'TEXCOORD_0' in p['attributes'] else [(0, 0)] * len(pos)
            idx = [q[0] for q in read(p['indices'])] if 'indices' in p else list(range(len(pos)))
            vs, ix = groups.setdefault(p.get('material', -1), ([], [])); first = len(vs)
            for (x, y, z), (a, c, d), t in zip(pos, nor, uv):
                P = [m[r][0]*x + m[r][1]*y + m[r][2]*z + m[r][3] for r in range(3)]; N = [m[r][0]*a + m[r][1]*c + m[r][2]*d for r in range(3)]; l = math.sqrt(sum(q*q for q in N)) or 1
                vs.append((P, [round(q / l * 127) for q in N], t))
            ix += [first + q for q in idx]
        for c in node.get('children', []): visit(c, m)
    for r in j['scenes'][j.get('scene', 0)]['nodes']: visit(r, ONE)
    before = sum(len(i) for _, i in groups.values()) // 3
    done = simplify([(vs, [ix[q:q + 3] for q in range(0, len(ix), 3)]) for vs, ix in groups.values()], goal,
                    [n for n, mat in enumerate(groups) if mat >= 0 and j['materials'][mat].get('alphaMode') == 'MASK'])
    groups = {mat: (vs, [i for t in ts for i in t]) for mat, (vs, ts) in zip(groups, done) if ts}
    pics, parts, seen = [], [], {}
    for mat, (vs, ix) in groups.items():
        d = j['materials'][mat] if mat >= 0 else {}; q = d.get('pbrMetallicRoughness', {}); tex = -1; t = q.get('baseColorTexture')
        if t:
            assert not t.get('extensions') and not t.get('texCoord'), 'moved texture'
            x = j['textures'][t['index']]; im = x.get('extensions', {}).get('EXT_texture_webp', x)['source']
            if im not in seen: v = j['bufferViews'][j['images'][im]['bufferView']]; o = base + v.get('byteOffset', 0); seen[im] = len(pics); pics.append(picture(b[o:o + v['byteLength']], j['images'][im]['mimeType'][6:]))
            tex = seen[im]
        assert len(vs) < 65536
        parts.append(struct.pack('<iI3fII', tex, d.get('alphaMode') == 'MASK', *[c ** (1 / 2.2) for c in q.get('baseColorFactor', (1, 1, 1, 1))[:3]], len(vs), len(ix))
            + b''.join(struct.pack('<3f4b2f', *P, *N, 0, *t) for P, N, t in vs) + struct.pack('<%dH' % len(ix), *ix) + b'\0' * (len(ix) % 2 * 2))
    every = [v[0] for vs, _ in groups.values() for v in vs]
    out = b'UPM1' + struct.pack('<6f', *[min(v[i] for v in every) for i in range(3)], *[max(v[i] for v in every) for i in range(3)])
    out += struct.pack('<I', len(pics)) + b''.join(struct.pack('<I', len(p)) + p + b'\0' * (-len(p) % 4) for p in pics) + struct.pack('<I', len(parts)) + b''.join(parts)
    open(dst, 'wb').write(out)
    now = sum(len(i) for _, i in groups.values()) // 3
    return '%-26s parts %2d pictures %d triangles %5d of %5d, allowed %5d, %3d kB' % (os.path.basename(dst), len(parts), len(pics), now, before, goal, len(out) // 1000)

if __name__ == '__main__':
    src, dst, names = sys.argv[1], sys.argv[2], sys.argv[3:]
    plan = {n: g for n, g in GOALS.items() if n in names or not names}
    with multiprocessing.Pool(max(1, (os.cpu_count() or 2) - 2)) as pool:
        for line in [pool.apply_async(pack, (os.path.join(src, n + '.glb'), os.path.join(dst, n + '.mesh'), g)) for n, g in plan.items()]: print(line.get(), flush=True)
