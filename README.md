# Upslope

An Android app that replaces the maker's app on an iFIT-era elliptical. It runs on the machine's own console, talks to the motor and resistance controller
over USB, and works without an account or a subscription.

Upslope is a personal project. It is not affiliated with, endorsed by or supported by iFIT, NordicTrack, YouTube or Google. Their names are used only to say
what the app works with.

![The home page, with the last seven days](docs/screens/home.jpg)
![A ride through the forest](docs/screens/ride.jpg)

Both pictures are from demo mode, with made-up riders and rides.

## Read this first

**This app moves real exercise equipment.** It raises and lowers a motorised ramp and changes the resistance while someone may be standing on the machine.
It comes with no warranty, and you use it at your own risk. Before you ride, try every control with nobody on the machine. Keep children and pets away from
the ramp, and know where the machine's own Stop button and power switch are.

Replacing the maker's app may affect your warranty.

## What it has been tested on

One machine: an elliptical with a built-in Android 9 console and a FitPro 1 controller (USB `213c:0002`, machine type 6, incline -5 to 15, resistance 1 to 26).
Nothing else. Some controllers are locked and have to be unlocked first. Upslope can't do that, so it won't work with those.
The app refuses a controller that says it isn't an elliptical, and it turns a control off if the machine reports other limits for it.

| | checked |
|---|---|
| Incline, resistance and fan control, ride start, pause and wind-down | on the machine, in real rides |
| Guided video workouts | mostly in demo mode, plus one short real ride |
| Riding along to any YouTube video, most of the worlds | mostly in demo mode |

It doesn't work with treadmills, bikes or Bluetooth machines. [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) says what that would take.

## What it does

- **Manual rides** through 3D worlds, with time, distance, laps, cadence and speed. One world is modelled on a real park, at its true size.
- **Guided workouts** that set incline and resistance along with a YouTube video. You can change either at any time, and your change stays for the rest of the workout.
- **Any YouTube video** to ride along to, with the controls beside it.
- **A slim bar over other apps**, so a ride goes on while you watch something else.
- **A screen that sleeps.** It stays on during a ride and otherwise goes dark after the time set in Android. Pedalling, or a button on the machine, wakes it.
- **Riders and history**, kept only on the console: riders with their own rides, and the last seven days.
- **A careful ending**: finishing a ride walks incline and resistance back one step at a time. A ride left paused for 8 minutes ends by itself.

## Build and test

You need JDK 17 and the Android SDK (platform 34). There are no libraries in the app, and only JUnit for the tests.

```
cd android
./gradlew testDebugUnitTest assembleDebug lintDebug
```

The app is then in `android/app/build/outputs/apk/debug/app-debug.apk`. Android has to know where the SDK is: set `ANDROID_HOME`, or put `sdk.dir=` in
`android/local.properties`, which git ignores.

The map and model tools have their own tests. They need Python 3.9 or newer, nothing else, and no network:

```
python3 tools/test_make_trail.py
python3 tools/test_simplify.py
```

## Try it without a machine

Demo mode makes up a ride and never touches USB. It has its own riders, and saves nothing. The screens are laid out for a 1920 wide landscape screen.

```
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n us.areaz.elliptical/.MainActivity --ez demo true
```

Close the app before changing the options. They can be combined:

| option | what it does |
|---|---|
| `--ez realtime true` | runs at real speed instead of about ten times faster |
| `--ez fault true` | shows a control that has turned itself off |
| `--ez drop true` | loses contact after 100 seconds of the ride |
| `--es world forest` | starts in that world: `meadow`, `beach`, `forest`, `jungle`, `snow`, `desert`, `seth-low` or `still` |
| `--es video <video id>` | rides along with that YouTube video, guided if it is one of the workouts |

While a demo runs, `--ei ahead <metres>` moves the world on and `--ei seek <seconds>` moves the video.

## Put it on a console

You need adb access to the console. How to get it differs between machines and isn't covered here.

1. Install it with `adb install -r`, as above.
2. Only one app can hold the controller. While the maker's apps run they take it back again and again, so the machine we tested has them disabled.
   Keep a way to undo that.
3. Open Upslope and allow the USB connection when it asks.
4. For the bar over other apps, allow Upslope to display over other apps in Android's settings, or with
   `adb shell appops set us.areaz.elliptical SYSTEM_ALERT_WINDOW allow`.
5. With nobody on the machine, move incline and resistance up and down one step and check that the machine follows.

## Where things are

| | |
|---|---|
| [android/](android) | the app |
| [tools/](tools) | makes the trail files, simplifies and packs the 3D models, and an independent copy of the resistance formula that the tests are checked against |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | how the code fits together, and where a new connection, protocol or machine goes |
| [docs/protocol.md](docs/protocol.md) | what we know about the controller, and how we found out |
| [docs/trails.md](docs/trails.md) | how a real place becomes a world |
| [CONTRIBUTING.md](CONTRIBUTING.md) | how to change things, and the safety rules |
| [NOTICE.md](NOTICE.md) | what comes from others, and under which licence |

## Privacy

Riders and rides stay on the console, in the app's own folder. There is no account and no tracking of our own. The internet is used only for YouTube's
player and search page, which are Google's and follow Google's terms. The camera permission is only for the test photo in the hidden menu.

## Licence

Copyright 2026 the Upslope authors. Upslope's own code and text are under the [PolyForm Noncommercial License 1.0.0](LICENSE.md).

You may use, change and share it for anything that isn't commercial, such as at home, for a hobby, to study, or in a school or charity.
You may not use it to make money: no selling it, and no using it in a business. For that, ask first by opening an issue. Because of that limit this isn't open source in the usual sense, but the source is here to read and change.

Some folders hold other people's work and keep its licence, which does allow commercial use:

| | |
|---|---|
| `android/app/src/main/assets/world` | 3D models by vinish.dev, CC BY 4.0 |
| `android/app/src/main/assets/trails`, `docs/trails`, `tools/places` | made from OpenStreetMap, Open Database License 1.0 |
| `android/gradlew`, `android/gradle` | the build wrapper, Apache License 2.0 |

[NOTICE.md](NOTICE.md) has the details, and the app shows the credits under Programs, Credits.
