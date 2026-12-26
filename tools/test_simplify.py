"""python3 tools/test_simplify.py"""
import math, os, sys, unittest
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import pack_models
from simplify import simplify, sub, cross, dot

HERE = os.path.dirname(os.path.abspath(__file__))

def ball(n):
    c = [((math.sin(math.pi*i/n)*math.cos(2*math.pi*j/n), math.cos(math.pi*i/n), math.sin(math.pi*i/n)*math.sin(2*math.pi*j/n)),) * 2 + ((0, 0),) for i in range(n + 1) for j in range(n)]
    return c, [t for i in range(n) for j in range(n) for a, b in [(i*n+j, i*n+(j+1) % n)] for t in ((a, b, a + n), (b, b + n, a + n))]

def sheet(n): return [((x, 0, z), (0, 1, 0), (x / n, z / n)) for x in range(n + 1) for z in range(n + 1)], [t for x in range(n) for z in range(n) for a in [x*(n+1)+z] for t in ((a, a+1, a+n+1), (a+1, a+n+2, a+n+1))]

def area(part): return sum(math.sqrt(dot(k, k)) / 2 for a, b, c in part[1] for p, q, r in [[part[0][i][0] for i in (a, b, c)]] for k in [cross(sub(q, p), sub(r, p))])

class Simplify(unittest.TestCase):
    def test_small_enough_is_left_alone(self):
        self.assertEqual(128, len(simplify([sheet(8)], 200)[0][1]))

    def test_a_flat_sheet_keeps_its_outline_and_picture(self):
        c, t = simplify([sheet(16)], 20)[0]
        self.assertLessEqual(len(t), 20); self.assertAlmostEqual(256, area((c, t)), places=6)
        for p, _, u in c: self.assertAlmostEqual(p[0] / 16, u[0]); self.assertAlmostEqual(p[2] / 16, u[1])

    def test_a_ball_stays_round_and_closed(self):
        c, t = simplify([ball(24)], 300, worst=0.05)[0]; self.assertLessEqual(len(t), 300); self.assertGreater(area((c, t)), 0.93 * 4 * math.pi)
        sides = {}
        for f in t:
            for x in range(3): k = frozenset(tuple(round(v, 5) for v in c[f[x - y]][0]) for y in (0, 1)); sides[k] = sides.get(k, 0) + 1
        self.assertEqual({2}, set(sides.values()))

    def test_loose_pieces_are_thinned_and_the_rest_grow(self):
        c, t = [], []
        for i in range(100):
            n = len(c); c += [((i + x, y, 0), (0, 0, 1), (x, y)) for x, y in ((0, 0), (.5, 0), (0, 1), (.5, 1))]; t += [(n, n + 1, n + 2), (n + 1, n + 3, n + 2)]
        got = simplify([(c, t)], 100)[0]; self.assertLessEqual(len(got[1]), 100); self.assertGreater(len(got[1]), 90); self.assertGreater(area(got), 1.2 * area((c, t)) / 2)

    def test_a_tree_loses_twigs_before_leaves_or_trunk(self):
        def cards(n, y, w, h): return [((i % 10 + x * w, y + i // 10 + z * h, 0), (0, 0, 1), (x, z)) for i in range(n) for x, z in ((0, 0), (1, 0), (0, 1), (1, 1))], [t for i in range(n) for t in ((4*i, 4*i+1, 4*i+2), (4*i+1, 4*i+3, 4*i+2))]
        leaves = cards(100, 5, .9, .9); wood, t = cards(200, 5, .8, .02); n = len(wood)
        wood += [(p, (0, 0, 1), (0, 0)) for p in ((5, 0, 0), (5.2, 0, 0), (5, 20, 0), (5.2, 20, 0))]; t += [(n, n+1, n+2), (n+1, n+3, n+2)]
        w, l = simplify([(wood, t), leaves], 400, leaves=[1])
        self.assertEqual(200, len(l[1])); self.assertLess(len(w[1]), 202); self.assertLessEqual({(5, 0, 0), (5.2, 0, 0), (5, 20, 0), (5.2, 20, 0)}, {tuple(p) for p, _, _ in w[0]})

    def test_every_model_has_a_budget_and_a_source(self):
        world = os.path.join(HERE, '..', 'android/app/src/main/assets/world'); here = {f[:-5] for f in os.listdir(world) if f.endswith('.mesh')}
        with open(os.path.join(HERE, 'models.txt')) as f: listed = {l.split('/')[-1].strip()[:-4] for l in f if not l.startswith('#')}
        self.assertEqual(here, set(pack_models.GOALS)); self.assertEqual(here, listed)

if __name__ == '__main__': unittest.main()
