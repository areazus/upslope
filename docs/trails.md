# Trails: loops around real places

A trail is one closed loop around a real park or lake, at its true size, with what stands around it.
`tools/make_trail.py` makes the file from open map data, `worlds/Trail.kt` in the app reads it. Once around is one lap, at its real distance.

![Seth Low Park](trails/seth-low.png)

## Add another place

1. Find the park on openstreetmap.org. Its page shows whether it is a way or a relation, and its number.
2. Make `tools/places/<id>/place.json`. A map id or a box is enough; with an id alone, `fetch` finds the box and writes it in:

   ```json
   {"id": "my-park", "title": "My Park", "osm": "way/123", "bbox": [south, west, north, east]}
   ```

   Let the box reach about 130 m past the park on every side. The app draws 170 m far, so 170 m leaves no gap at the end of a street, for a larger file.
   `build` prints how far the map really reaches.
   Without `osm` the largest park, garden, cemetery or lake wholly inside the box is taken.
3. Run these from the top of the repo. Only `fetch` uses the network. It skips what is already saved, so delete a `.json.gz` to get it anew.

   ```
   python3 tools/make_trail.py fetch tools/places/my-park
   python3 tools/make_trail.py build tools/places/my-park
   qlmanage -t -s 1400 -o docs/trails docs/trails/my-park.svg    # picture, on a Mac
   ```
4. Hold the picture next to a map. Read what `build` prints: length, clearances, and which heights and widths are guesses.
5. Run `python3 tools/test_make_trail.py` and the app's unit tests, which check every trail in the assets.

More that `place.json` can say:

| key | meaning |
|---|---|
| `route` | `auto` (default), `paths` (only mapped paths) or `outline` (only beside the outline) |
| `offset` | metres outside the outline for `outline`; less than 0 is inside. Unless given, the first of 3, 2, 1.5 and 1 that has room |
| `tightest` | the tightest turn in metres, 1.5 unless given. Corners too close together for it become one |
| `start` | `[lat, lon]`: a lap starts at the point of the loop nearest to it |
| `reach` | how far from the outline a mapped path may be, 15 unless given |
| `clockwise` | `true` unless given |
| `ground` | `"usgs-3dep"` for real heights, United States only. Without it the ground is flat |
| `trees` | an open list of trees with a Socrata address (many cities have one). See `tools/places/seth-low`. Trees in OpenStreetMap are always used |

## Where the loop runs

- It takes the shortest closed way around the outline over sidewalks and paths that are really mapped. It never uses a crossing and never goes into the park.
- If the map has no such way, it runs beside the outline.
- Clockwise, so the park is on the right and the street on the left, as when riding around a block where traffic keeps right.
- Corners are rounded to 3 m. Where two corners are too close together for that the arc is tighter, but never under 1.5 m (`tightest`). Nothing is stretched or shrunk.
- It starts halfway along its longest straight, or at its point nearest to `start`.
- The tool stops, and writes nothing, if the loop comes within 1.5 m of a building or touches a street or water.

## Real or assumed

| | real | assumed |
|---|---|---|
| Buildings | outline; height where the map has one (`r`) | height from the number of floors (`f`), or 7 m, 3 m for a garage or roof (`a`) |
| Streets | middle line and name; width from the map (`t`), or measured from the crossings drawn over it (`m`) | width from lanes and kind (`a`) |
| Paths | middle line | width: the file has none |
| Trees | place, species, trunk | height and crown: the file has none |
| Ground | heights every 10 m | everything between them |

A tree closer than 1.5 m to the middle of the loop is moved sideways to 1.6 m and marked. A tree more than 1 m out on a street is left out.

Seth Low Park: 624.83 m around, on the mapped sidewalk along Avenue P, Stillwell Avenue, Bay Parkway and West 12th Street.
That sidewalk is 628.61 m, so rounding the corners took 3.78 m (0.60%). 491 of 492 building heights are real.
The north tip has two corners 2.8 m apart, so it turns with 1.56 m. With `"tightest": 3` it would be 3 m.
Bealin Square, the triangle across Stillwell Avenue, is scenery and not part of the loop.

## File

UTF-8 text, one thing a line, fields split by tabs. The first line is `UPSLOPE TRAIL 1`.
x is metres east and y metres north of `middle`. Lists of points are whole centimetres, `x y x y ...`, and closed shapes don't repeat the first point.

| line | fields |
|---|---|
| `id`, `title`, `date` | text; the date is that of the map |
| `middle` | latitude, longitude |
| `credit` | must be shown to the user, one line each |
| `way` | `paths` or `outline`; its length in metres before rounding |
| `loop` | x, y, heading, turn, length: metres and radians, in riding order. A heading is clockwise from north. The turn is radians a metre, right is more than 0, 0 is straight |
| `ground` | west, south, spacing, columns, rows, then heights above the sea in centimetres, west to east and then northwards |
| `area` | kind, name or sport, surface, 1 for the park itself, points, triangles as places in the list of points. In drawing order |
| `street` | name, kind, width in cm, `t` `m` or `a`, points |
| `path` | 1 for a crossing, surface, points |
| `building` | kind, height in cm, `r` `f` or `a`, points counter-clockwise |
| `tree` | species, trunk in cm, 1 if moved, point |

## In the app

`Scenery.kt` turns a trail into shapes, with the ground, the buildings and the smaller things in files of their own, and `PlaceRenderer.kt` draws them. To show a new trail, add a `World` with `place = true` and its lap length to `World.ALL` in `Land.kt` (a test compares the length with the file).
Made up, because no map has it: what the fence, windows, doors, steps, roofs, cars, benches, lamps, signals and play equipment look like, the colours of buildings, and the height of trees (from the trunk).
Their style follows photos of the place, looked at but not copied.

`People.kt` has the two walkers, a man and an older woman. They go round the other way at 1.15 m/s from a random place, so the rider meets them somewhere else each time. One of them waves, never the same one more than twice running.

## Credits

The full list of what comes from others is in [NOTICE.md](../NOTICE.md).

- Map: © OpenStreetMap contributors, [ODbL](https://www.openstreetmap.org/copyright). The credit must be visible in the app. The trail files are made from that database, so they are under ODbL too, and must be offered under it to anyone who gets the app.
- Trees: NYC Parks, Forestry Tree Points, via NYC Open Data. Free to use; name the source and what was changed. [NOTICE.md](../NOTICE.md) has the details.
- Ground heights: U.S. Geological Survey, 3D Elevation Program.
