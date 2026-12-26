# Notices and credits

Required Notice: Copyright 2026 the Upslope authors (https://github.com/areazus/upslope)

Upslope is under the PolyForm Noncommercial License 1.0.0, see [LICENSE.md](LICENSE.md). Commercial use needs permission.

This file says what in this repo comes from others, or was made with their work. Those parts keep their own licences.

The app has a Credits page, under Programs. Its words are in [credits.txt](android/app/src/main/assets/credits.txt). If something changes here, change it there too.
The app also shows the map credit on the ride screen and the maker of each guided video. Keep all of these on screen.

## strideApp

Built using the FitPro 1 protocol notes and build setup from strideApp
(https://github.com/keranm/strideApp, Apache License 2.0). The build wrapper files are copied from it. Its notice:

> STRIDE
> Copyright 2026 The Idea Works — https://theidea.works
>
> This product includes software developed as part of the STRIDE project, licensed under the Apache License, Version 2.0.

## Gradle wrapper

`android/gradlew` and `android/gradle/wrapper/` are part of Gradle (https://gradle.org), Apache License 2.0
(https://www.apache.org/licenses/LICENSE-2.0). The text is in [android/gradle/LICENSE.txt](android/gradle/LICENSE.txt).

## 3D models

The 3D models in `android/app/src/main/assets/world` (every .mesh file) are by vinish.dev
(https://vinish.dev/free-3d-models/), CC BY 4.0 (https://creativecommons.org/licenses/by/4.0/).

Changed for Upslope: fewer triangles, smaller pictures, merged by material, reduced to their colour pictures and freed of the soil under some plants.
`tools/pack_models.py` does all of it, from the originals listed in [tools/models.txt](tools/models.txt).

Everything else in the worlds (ground, paths, sea, fences, lap gates, skies, distant hills) is drawn by Upslope itself.

## Maps and places

For the files in `android/app/src/main/assets/trails`, `docs/trails` and `tools/places`:

- **Map**: © OpenStreetMap contributors, Open Database License (https://www.openstreetmap.org/copyright). The credit must be visible in the app.
  The trail files are made from that database, so they are under the same licence and must be offered under it to anyone who gets the app.
- **Trees**: NYC Parks, Forestry Tree Points, as of December 2026, via NYC Open Data (https://data.cityofnewyork.us/d/hn5i-inap). The page names no licence. The city's Administrative
  Code, section 23-502(d), says public data sets come without licence requirements or restrictions on use, though the city may ask for the source, the version and what was
  changed to be named. Changed: only the trees around the park, placed on its map.
- **Ground heights**: U.S. Geological Survey, 3D Elevation Program. In the public domain; the credit is a courtesy.

## Videos

The guided workouts play videos by Sunny Health & Fitness in YouTube's own player. No video, picture or sound from them is in this repo or in the app.
The times in the plans follow the videos; the levels and the incline are ours.

## The controller

What the app knows about the controller comes from strideApp's notes, from reading the maker's app that was on our own machine, and from trying things on
that machine. Facts only, no iFIT code. See [docs/protocol.md](docs/protocol.md).

## Tests

JUnit 4 (https://junit.org/junit4, Eclipse Public License 1.0) is downloaded for the tests and isn't in the app.
