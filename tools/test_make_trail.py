"""python3 tools/test_make_trail.py   Works from the saved map replies, so it needs no network."""
import json, math, os, sys, tempfile, unittest
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import make_trail as m

FOLDER = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'places', 'seth-low')
with open(os.path.join(FOLDER, 'place.json')) as f: PLACE = json.load(f)

class Trails(unittest.TestCase):
    def sound(self, t):
        """The loop closes without a jump, goes once around the outline and never leaves its side of it."""
        for p, q in zip(t['pieces'], t['pieces'][1:] + t['pieces'][:1]):
            self.assertLess(m.dist(m.along(p, p[4]), q[:2]), 1e-6)
            self.assertLess(abs(math.remainder(p[2] + p[3] * p[4] - q[2], math.tau)), 1e-6)
        self.assertAlmostEqual(abs(sum(p[3] * p[4] for p in t['pieces'])), math.tau, 6)
        self.assertTrue(m.simple(t['loop'][::4])); self.assertTrue(all(m.inside(q, t['loop']) for q in t['outline']))

    def test_the_mapped_way_round(self):
        t = m.make(PLACE, FOLDER); self.sound(t)
        self.assertEqual(t['how'], 'paths'); self.assertLess(abs(t['length'] / m.around(t['ring']) - 1), 0.01)

    def test_the_same_again(self):
        a = m.text(m.make(PLACE, FOLDER)); self.assertEqual(a, m.text(m.make(PLACE, FOLDER)))
        with open(os.path.join(m.ROOT, 'android/app/src/main/assets/trails/seth-low.trail'), 'rb') as f: self.assertEqual(a, f.read())

    def test_another_park(self):
        t = m.make(dict(PLACE, osm='way/100219342'), FOLDER); self.sound(t); self.assertEqual(t['how'], 'paths'); self.assertLess(t['length'], 260)

    def test_without_a_map_id_it_takes_the_largest_park(self):
        place = dict(PLACE); del place['osm']; self.assertEqual(m.text(m.make(place, FOLDER)), m.text(m.make(PLACE, FOLDER)))

    def test_without_mapped_paths_it_goes_beside_the_outline(self):
        t = m.make(dict(PLACE, route='outline', clockwise=False), FOLDER); self.sound(t); self.assertEqual(t['how'], 'outline')
        self.assertLess(max(m.to_edge(q, t['outline']) for q in t['loop']), 9)

    def test_corners_close_together_become_one(self):
        t = m.make(dict(PLACE, tightest=3.0), FOLDER); self.sound(t); self.assertGreater(min(1 / abs(p[3]) for p in t['pieces'] if p[3]), 2.999)
        self.assertLess(abs(t['length'] / m.around(t['ring']) - 1), 0.02)

    def test_a_map_id_alone_gets_a_box(self):
        asked = []; real, m.ask = m.ask, lambda url, data=None: asked.append(data) or b'{"elements": [{"bounds": {"minlat": 40.6, "minlon": -73.99, "maxlat": 40.61, "maxlon": -73.98}}]}'
        try:
            with tempfile.TemporaryDirectory() as d:
                for n in ('osm',): open(os.path.join(d, n + '.json.gz'), 'w').close()
                m.fetch({'id': 'x', 'title': 'X', 'osm': 'way/5'}, d)
                with open(os.path.join(d, 'place.json')) as f: box = json.load(f)['bbox']
        finally: m.ask = real
        self.assertEqual(asked[0]['data'], '[out:json];way(5);out bb;')
        self.assertAlmostEqual((40.6 - box[0]) * 111050, 130, delta=1); self.assertAlmostEqual((box[3] + 73.98) * 84600, 130, delta=2)

    def test_it_refuses_a_loop_through_a_street(self):
        with self.assertRaises(m.Wrong): m.make(dict(PLACE, route='outline', offset=14.0), FOLDER)

    def test_flat_shapes_are_cut_up_whole(self):
        for p in [f[3] for f in m.make(PLACE, FOLDER)['flat']] + list(([(0, 0), (4, 0), (4, 4), (2, 1), (0, 4)], [(0, 4), (2, 1), (4, 4), (4, 0), (0, 0)], [(0, 0), (1, 0), (2, 0), (2, 2), (0, 2)])):
            t = m.triangles(p); self.assertAlmostEqual(sum(abs(m.area([p[i] for i in t[k:k + 3]])) for k in range(0, len(t), 3)), abs(m.area(p)))

    def test_a_lap_can_start_anywhere_on_the_same_loop(self):
        old = m.smooth([(0, 0), (0, 80), (120, 80), (120, 0)], True)
        for q in ((-20, 31), (60, 95), (119, 79), (120, 1)):
            new = m.begin(old, q); ends = [m.along(p, p[4]) for p in new]
            self.assertAlmostEqual(sum(p[4] for p in old), sum(p[4] for p in new), 6)
            self.assertLess(m.dist(q, new[0]), min(m.dist(q, d) for d in m.dots(old, 0.1)) + 0.1)
            for end, piece in zip(ends, new[1:] + new[:1]): self.assertLess(m.dist(end, piece), 1e-6)


if __name__ == '__main__': unittest.main()
