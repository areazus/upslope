# Contributing

Thanks for having a look. Please open an issue before you put a lot of work into a change.

Upslope is under the [PolyForm Noncommercial License 1.0.0](LICENSE.md), so nobody may use it commercially without permission.
By sending in a change you say that it is yours to give, that others get it under that licence, and that the owner of this repo may also use and license it in other ways,
including commercially, such as in an app store.

## Build and test

```
cd android
./gradlew testDebugUnitTest assembleDebug lintDebug
cd ..
python3 tools/test_make_trail.py
python3 tools/test_simplify.py
```

Run all of it before you send a change. Lint gives a few old warnings; don't add new ones, and don't turn checks off.
Five tests are skipped on a normal run. Four draw pictures of the characters, to look at:

```
SHEETS=/some/folder ./gradlew testDebugUnitTest --tests '*SheetTest*'
```

The fifth needs a log from a real machine, which isn't in the repo.

[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) says what is where.

For anything on screen, run it in demo mode too. The README has the options. Say in your change what you checked on a real machine and what you didn't.

## Safety rules for the controller

This app moves a motorised ramp with a person on it. These rules come first.

- **Everything goes through the gate.** `Protocol.isSafeToSend` is the last check before a frame leaves the app. It passes the identity question,
  reads, and a fixed list of writes. Nothing may send around it.
- **A new write needs proof.** Add it to the list only with a test that every other value is still refused, and only after trying it with nobody on the machine.
- **Never send** firmware commands (9 and 56).
- **One step at a time.** A setting changes by one step, and the next waits until the machine reports the last one back. If it doesn't, the control turns off.
- **Don't guess.** A machine of another type, or with other limits, is refused.
- **The rider wins.** A press, in the app or on the machine's own buttons, takes over from any plan.
- The polling loop in `BoardMachine` has no tests and is full of things learnt on the real machine. Leave its order, conditions and timing alone unless you can
  test on a machine, and keep the comments that say why.
- Never publish logs or raw replies with a serial or part number in them.

## Style

- Plain Kotlin and plain Android views, no libraries.
- Short names and short comments. A comment says why, or what was found out, not what the next line does.
- Logic that can be pure is pure, so it can be tested off the machine.
- Words on screen are short, plain and calm.
- No feature, setting or abstraction that the app doesn't use today.
- Characters are our own designs. Learn from other projects as you like, but don't copy code, text or art. If something under a free licence does come in, credit
  it in [NOTICE.md](NOTICE.md).
- Don't put names, addresses, serial numbers or other private details in code, tests or commits.

## Things that must not change

Saved rides and the console's launcher depend on these: the application id, the names `us.areaz.elliptical.MainActivity` and `us.areaz.elliptical.RideService`,
the ids of worlds and workouts, and the formats of `riders.txt` and `rides.txt`.

## Add a guided workout

Add a `Workout` to `Workout.ALL` in `workouts/Workout.kt`. It needs an id of its own, the id of the YouTube video, a title, the maker, the minutes, a grade, the plan, and the
second at which the riding stops. The plan is a list of stretches:

```
0 e Get ready;200 r6 Add resistance;694 f3
```

That is: seconds into the video, then `e` for easy, `r6` for steady at level 6 or `f3` for fast at level 3, then a name if you want one. Words after a `|` replace
the hint about the pace. The incline follows from the level.

Watch the whole video and use the trainer's own times. Their levels are for other machines, so only follow the shape. The video must allow being played in other apps.
`GuideTest` checks the plan (and counts the workouts, so raise that number), then try it in demo mode with `--es video <video id>`.

YouTube has rules for its player, and the app keeps to them: nothing is drawn over it, the app says who it is, and videos are never downloaded.

## Add a world

Add a `World` to `World.ALL` in `worlds/Land.kt`: its colours, the lie of the land, the models it uses and a recipe that puts them on each stretch of path.
A new model needs a `Kind` there too, and a `.mesh` file made with `tools/pack_models.py`. Give it a budget there, add its address to `tools/models.txt`,
and credit it in NOTICE.md and in `assets/credits.txt`. Use the maker's original, not a copy from another project.

For a real place, see [docs/trails.md](docs/trails.md).

## Add a connection, a protocol or a kind of machine

[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md#adding-things) says where each one goes and what is still in the way. In short:

- **A connection** implements `Transport`, and only carries bytes.
- **A protocol** gets a package of its own, implements `Machine`, and has its own gate with a fixed list of writes and tests that everything else is refused.
- **A kind of machine** is described by an `Equipment`, with its own list of writes. Never widen another machine's list for it.

Please open an issue first, and say which machine you can test on. We don't take code for a machine nobody has tried it on.
