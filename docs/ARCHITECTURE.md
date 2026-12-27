# How the code fits together

One Android app, one Gradle module, no libraries. Everything is under `android/app/src/main/java/us/areaz/elliptical/`.

## The path from the pedals to the screen

```
controller <-> Transport <-> Board <-> BoardMachine <-> Hub <-> MainActivity, RideService, the views
               bytes         FitPro    polling loop     one ride
```

`BoardMachine` asks the controller for its readings four times a second, on a thread of its own, and hands each one over as a `Live`. `Hub` lives on the main
thread. It gives the reading to the `Ride`, lets a workout's `Guide` ask for new settings, and tells the screen and the bar to redraw.
A tap goes the other way: `Hub.tap`, then the machine, which sends it as one checked step.

## Packages

| | |
|---|---|
| (root) | `MainActivity` puts the screen together and decides what shows. `RideService` keeps a ride going behind other apps. `Hub` holds the one connection and the one ride. `Sleep.kt` decides when the screen stays on and when it wakes; the service keeps the processor awake so the machine can still be heard in the dark. The first two can't move or be renamed: the launcher and Android know them by name. |
| `ride` | `Ride`: the clock, start, pause and finish, distance and laps. No Android in it. |
| `machine` | What the rest of the app knows about a machine: the `Machine` interface, `Live` readings, the `Setting`s that can change, and `Equipment`, the facts about one kind of machine. `DemoMachine` makes a ride up. |
| `transport` | `Transport` carries bytes. `UsbTransport` is the only one. |
| `fitpro` | The FitPro 1 protocol. `Protocol` builds and reads frames and has the gate, `Board` asks and waits for answers, `BoardMachine` is the loop, `StepControl` changes one setting a step at a time, `WorkoutSteps` and `ResetGuard` follow the controller's modes. |
| `workouts` | `Workout` has the plans, `Guide` follows one during a ride. |
| `worlds` | `Land` has the list of worlds. `LandRenderer` draws the made-up ones, `PlaceRenderer` the real ones from a `Trail` and its `Scenery`. The animals and people are drawn as `Rig`s. |
| `storage` | `Store` keeps riders and rides in two text files. |
| `ui` | The views. `Look` has the colours and small helpers. |

Only `Hub` picks a transport and a machine. Nothing outside `fitpro` knows a field or a frame, and nothing in `fitpro` knows about USB. `UsbTransport.find` does know which USB ids the FitPro controller has.

## Who decides what is allowed

There are two lists on purpose. `Equipment` says what the app offers: the ranges of the buttons and where a finished ride leaves the machine.
`Protocol.isSafeToSend` says what may be sent. It doesn't look at `Equipment`, so a mistake there can't widen it. `EquipmentTest` checks that they agree.
`BoardMachine` also compares its limits with those the machine reports, and turns a control off when they differ.

## Adding things

**A transport**, for example Bluetooth. Implement `Transport`: `send` a frame, `receive` what comes next or null after a while, `close`. `BoardTest` shows how
little `Board` needs. Then `Hub.connect` and `MainActivity.connect` have to find the device and ask for its permission, which is USB only today.

**A protocol**, for example FTMS, the Bluetooth standard for fitness machines. Make a package next to `fitpro` with a class that implements `Machine` and reports
`Live`. It needs a gate of its own, with tests, and must confirm each step before the next. FTMS works with separate characteristics instead of one stream of
frames, so it may talk to Bluetooth itself and not use `Transport` at all.

**A kind of machine**. Describe it as another `Equipment`, and have `Hub` choose it from what the machine says it is. For a machine on FitPro 1, `Board.identify` has
to accept its type and `Protocol` needs a list of allowed writes for it. Don't widen the elliptical's list.

## What would still be hard

- **A treadmill's belt.** This app has no rules for a moving belt: starting only when asked, a stop that always works, what happens when contact is lost or the
  app crashes, a safety key, slow changes of speed. Here the rider's own legs drive everything, and much of the code leans on that. Work these out first.
- **A ride is made of pedal turns.** `Ride` starts, pauses and measures distance from the cadence. A treadmill has a speed and no cadence, so `Ride` needs another
  way to know that someone is moving. `Held`, which spots a cadence that is only being repeated, is about this controller too.
- **`BoardMachine` is one long loop** made of things learnt on one machine, and has no test. Another FitPro machine may well behave differently.
  Test it with nobody on the machine.
- **`Setting` has three entries**: incline, resistance and fan. Speed would be a fourth, and the screen has room for two steppers.
- **The screen is laid out for 1920 wide landscape.** Phones and tablets need layouts of their own.
- **Workout plans are written in levels from 1 to 26.** Another machine's levels mean something else.

## Why there is one module

`ride`, `machine`, `workouts` and the FitPro frames have no Android in them and could be a plain Kotlin module. The rest can't yet: `BoardMachine` uses Android's log
and clock, and `worlds` reaches for `Hub` and `Store` in a few places. With one app, a second module would split `fitpro` in two and add build files without making anything
easier. If there is ever a second app to share the code with, those packages are where to cut.
