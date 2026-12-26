"""Makes a model coarser: moves the corner that matters least onto a neighbour, over and over, until few enough triangles are left.
Error quadrics after Garland and Heckbert (1997). Parts made of loose pieces, such as leaves and blades, are thinned out instead:
some pieces go, and the others grow a little to cover for them.

A part is (corners, triangles). A corner is (place, normal, texture place); a triangle is three corner numbers."""
import heapq, math, random

def sub(a, b): return (a[0] - b[0], a[1] - b[1], a[2] - b[2])
def dot(a, b): return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
def cross(a, b): return (a[1]*b[2] - a[2]*b[1], a[2]*b[0] - a[0]*b[2], a[0]*b[1] - a[1]*b[0])
def unit(a): l = math.sqrt(dot(a, a)) or 1; return (a[0] / l, a[1] / l, a[2] / l)

def plane(n, p, w):
    a, b, c = n; d = -dot(n, p)
    return (w*a*a, w*a*b, w*a*c, w*a*d, w*b*b, w*b*c, w*b*d, w*c*c, w*c*d, w*d*d)
def off(q, p):
    x, y, z = p
    return q[0]*x*x + 2*q[1]*x*y + 2*q[2]*x*z + 2*q[3]*x + q[4]*y*y + 2*q[5]*y*z + 2*q[6]*y + q[7]*z*z + 2*q[8]*z + q[9]
def plus(a, b): return tuple(i + j for i, j in zip(a, b))

class Mesh:
    """Every part of a model, joined where the places are the same within a part."""
    def __init__(self, parts, leaves=()):
        self.leaves = set(leaves)
        self.corner, self.place, self.part, self.tri, self.of, self.at = [], [], [], [], [], []
        for number, (corners, tris) in enumerate(parts):
            seen, spot, here = {}, {}, []
            for p, n, t in corners:
                k = tuple(round(x, 5) for x in p)
                key = (k, tuple(round(x, 2) for x in n), tuple(round(x, 4) for x in t))
                if key not in seen:
                    if k not in spot: spot[k] = len(self.at); self.at.append(tuple(p))
                    seen[key] = len(self.corner); self.corner.append((p, n, t)); self.place.append(spot[k])
                here.append(seen[key])
            for a, b, c in tris:
                f = (here[a], here[b], here[c])
                if len({self.place[i] for i in f}) == 3: self.tri.append(f); self.of.append(number)
        self.left = len(self.tri)
        self.round = [set() for _ in self.at]
        for i, f in enumerate(self.tri):
            for c in f: self.round[self.place[c]].add(i)

    def where(self, f): return [self.at[self.place[c]] for c in f]

    def pieces(self):
        """Triangles that hang together, as lists."""
        seen, out = set(), []
        for i, f in enumerate(self.tri):
            if f is None or i in seen: continue
            seen.add(i); piece, todo = [], [i]
            while todo:
                q = todo.pop(); piece.append(q)
                for c in self.tri[q]:
                    for r in self.round[self.place[c]]:
                        if r not in seen: seen.add(r); todo.append(r)
            out.append(piece)
        return out

    def coarsen(self, goal, worst, leaves=True):
        """Down to [goal] triangles, or until the next step would move the surface by more than about [worst]. Without [leaves] it leaves those alone, and goes easy on trunks."""
        q = [(0,) * 10] * len(self.at); area = [0.0] * len(self.at); sides = {}
        for i, f in enumerate(self.tri):
            if f is None: continue
            a, b, c = self.where(f); n = cross(sub(b, a), sub(c, a)); s = math.sqrt(dot(n, n)) / 2
            if s == 0: continue
            n = unit(n); k = plane(n, a, s)
            for x in range(3):
                g, h = self.place[f[x]], self.place[f[x - 2]]
                q[g] = plus(q[g], k); area[g] += s
                sides.setdefault((min(g, h), max(g, h)), []).append(n)
        # An open edge is part of the outline, so it is held in place from the side as well.
        for (g, h), ns in sides.items():
            if len(ns) == 1:
                e = sub(self.at[h], self.at[g]); k = plane(unit(cross(e, ns[0])), self.at[g], 3 * dot(e, e))
                q[g] = plus(q[g], k); q[h] = plus(q[h], k)
        size = {}
        name = {}; firm = set()
        for number, piece in enumerate(self.pieces()):
            size[number] = len(piece)
            if not leaves and self.upright(piece): firm.add(number)
            for i in piece:
                for c in self.tri[i]: name[self.place[c]] = number
        turn = [0] * len(self.at); heap = []
        # A leaf is a flat card with a picture. Losing a corner of it loses leaf, so twigs and bark go first.
        care = [1] * len(self.at)
        for f, n in zip(self.tri, self.of):
            if f and n in self.leaves:
                for c in f: care[self.place[c]] = 400

        def offer(g):
            """The best neighbour to move g onto."""
            best = None
            for h in {self.place[c] for i in self.round[g] for c in self.tri[i]} - {g}:
                e = sub(self.at[h], self.at[g])
                cost = max(0, off(q[g], self.at[h])) / (area[g] or 1) + 1e-6 * dot(e, e)
                if best is None or cost < best[0]:
                    if self.moved(g, h) is not None: best = (cost, h)
            if best: heapq.heappush(heap, (best[0] * care[g], g, best[1], turn[g]))
        for g in range(len(self.at)):
            if self.round[g]: offer(g)
        limit = worst * worst
        while heap and self.left > goal:
            cost, g, h, t = heapq.heappop(heap)
            if t != turn[g] or not self.round[g]: continue
            if cost > limit * 400: break
            if cost > limit * care[g] or not leaves and care[g] > 1 or name[g] in firm and cost > limit / 16: continue
            new = self.moved(g, h)
            if new is None: turn[g] += 1; offer(g); continue
            gone = len(self.round[g]) - len(new)
            if size[name[g]] - gone < 2: continue
            size[name[g]] -= gone
            near = {self.place[c] for i in self.round[g] for c in self.tri[i]} - {g}
            for i in list(self.round[g]):
                for c in self.tri[i]: self.round[self.place[c]].discard(i)
                self.tri[i] = new.get(i)
                if i in new:
                    for c in new[i]: self.round[self.place[c]].add(i)
            self.left -= gone; q[h] = plus(q[h], q[g]); area[h] += area[g]; self.round[g] = set()
            for n in near:
                if self.round[n]: turn[n] += 1; offer(n)

    def moved(self, g, h):
        """The triangles round g once it sits on h, or None when that would tear the picture, fold the surface or leave a sliver."""
        onto = {}
        for i in self.round[g]:
            f = self.tri[i]; a = [c for c in f if self.place[c] == g][0]; b = [c for c in f if self.place[c] == h]
            if b: onto.setdefault(a, b[0])
        if not onto: return None
        new = {}
        for i in self.round[g]:
            f = self.tri[i]
            if any(self.place[c] == h for c in f): continue
            a = [c for c in f if self.place[c] == g][0]
            if a not in onto:
                # This side of a crease or a seam doesn't reach h. Only a corner that carries the picture on will do.
                ta, na = self.corner[a][2], self.corner[a][1]; e = sub(self.at[h], self.at[g]); far = math.sqrt(dot(e, e)); dense = 0
                for c in f:
                    if c != a:
                        w = sub(self.at[self.place[c]], self.at[g]); u = self.corner[c][2]
                        dense = max(dense, math.hypot(u[0] - ta[0], u[1] - ta[1]) / (math.sqrt(dot(w, w)) or 1))
                fit = [c for j in self.round[h] for c in self.tri[j] if self.place[c] == h and dot(unit(self.corner[c][1]), unit(na)) > 0.7
                       and math.hypot(self.corner[c][2][0] - ta[0], self.corner[c][2][1] - ta[1]) <= 1.5 * dense * far + 1e-6]
                if not fit: return None
                onto[a] = fit[0]
            p = self.where(f); k = tuple(onto[c] if c == a else c for c in f); r = self.where(k)
            old = cross(sub(p[1], p[0]), sub(p[2], p[0])); now = cross(sub(r[1], r[0]), sub(r[2], r[0]))
            if dot(unit(old), unit(now)) < 0.3: return None
            def shape(v, n): return math.sqrt(dot(n, n)) / (max(dot(sub(v[x], v[x - 1]), sub(v[x], v[x - 1])) for x in range(3)) or 1)
            s = shape(r, now)
            if s < 0.04 and s < shape(p, old): return None
            new[i] = k
        return new

    def upright(self, piece):
        """Trunks and stems, which hold the rest up. Without them the top of a tree or a flower would float."""
        ps = [p for i in piece for p in self.where(self.tri[i])]; wide = [max(p[x] for p in ps) - min(p[x] for p in ps) for x in range(3)]
        return self.of[piece[0]] not in self.leaves and wide[1] > math.hypot(wide[0], wide[2])

    def shown(self, piece):
        """How much of a piece there is to see for each triangle it costs. Leaves count for more than the twigs they hide."""
        out = 0
        for i in piece: a, b, c = self.where(self.tri[i]); n = cross(sub(b, a), sub(c, a)); out += math.sqrt(dot(n, n))
        return out / len(piece) * (4 if self.of[piece[0]] in self.leaves else 1)

    def thin(self, goal, most=1.5, leaves=True, least=0.4):
        """Drops loose pieces, those that show least first, and lets the others of their part grow. Every part keeps [least] of its share."""
        by = {}
        for piece in self.pieces():
            if leaves or not self.upright(piece): by.setdefault(self.of[piece[0]], []).append(piece)
        loose = {n: p for n, p in by.items() if len(p) >= 8 and (leaves or n not in self.leaves)}
        have = sum(len(i) for p in loose.values() for i in p)
        if not have or self.left <= goal: return
        share = max(0.0, (goal - (self.left - have)) / have); r = random.Random(7); kept = {}; rest = []; room = goal - (self.left - have)
        for n, pieces in loose.items():
            # Pieces much alike would otherwise all go from one side.
            pieces = sorted(pieces, key=lambda p: -self.shown(p) * r.uniform(0.7, 1.3)); keep = least * share * sum(len(p) for p in pieces); kept[n] = []
            for p in pieces:
                if keep >= len(p): keep -= len(p); room -= len(p); kept[n].append(p)
                else: rest.append((self.shown(p) * r.uniform(0.7, 1.3), n, p))
        for _, n, p in sorted(rest, key=lambda x: -x[0]):
            if room >= len(p): room -= len(p); kept[n].append(p); continue
            self.left -= len(p)
            for i in p:
                for c in self.tri[i]: self.round[self.place[c]].discard(i)
                self.tri[i] = None
        for n, pieces in loose.items():
            grow = min(most, math.sqrt(len(pieces) / max(1, len(kept[n]))))
            if grow > 1.02:
                for p in kept[n]: self.scale(p, grow)

    def scale(self, piece, by):
        """From its foot, so that a blade still stands on the ground."""
        spots = {self.place[c] for i in piece for c in self.tri[i]}; ps = [self.at[g] for g in spots]
        low = min(p[1] for p in ps); high = max(p[1] for p in ps); feet = [p for p in ps if p[1] <= low + 0.1 * (high - low)]
        o = [sum(p[x] for p in feet) / len(feet) for x in range(3)]
        # Wider rather than taller, or the plant would outgrow itself.
        for g in spots: p = self.at[g]; self.at[g] = (o[0] + (p[0]-o[0]) * by, o[1] + (p[1]-o[1]) * by ** 0.1, o[2] + (p[2]-o[2]) * by)

    def parts(self, count):
        """Back to parts, with only the corners that are still used."""
        out = [([], [], {}) for _ in range(count)]
        for f, n in zip(self.tri, self.of):
            if f is None: continue
            corners, tris, seen = out[n]
            for c in f:
                if c not in seen: seen[c] = len(corners); corners.append((self.at[self.place[c]], *self.corner[c][1:]))
            tris.append(tuple(seen[c] for c in f))
        return [(c, t) for c, t, _ in out]

def simplify(parts, goal, leaves=(), worst=0.008):
    """[leaves] are the numbers of the parts with a cut-out picture. [worst] is a share of the model's size."""
    m = Mesh(parts, leaves); every = [p for c, _ in parts for p, _, _ in c]
    if m.left <= goal: return m.parts(len(parts))
    size = max(max(p[x] for p in every) - min(p[x] for p in every) for x in range(3))
    seen = [0.0, 0.0]
    for f, n in zip(m.tri, m.of): a, b, c = m.where(f); k = cross(sub(b, a), sub(c, a)); seen[n in m.leaves] += math.sqrt(dot(k, k))
    if seen[1] > seen[0]:
        # Mostly leaves, so a tree or a bush. Twigs that the leaves hide go before any leaf does, down to a third of the wood. Trunks and stems stay.
        m.coarsen(goal, worst * size, leaves=False)
        wood = sum(n not in m.leaves for f, n in zip(m.tri, m.of) if f)
        m.thin(max(goal, m.left - wood * 2 // 3), most=1, leaves=False)
    m.coarsen(goal, worst * size); m.thin(goal)
    return m.parts(len(parts))
