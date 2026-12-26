# Elliptical controller notes

What we know about the machine's controller, and how we found out. It covers one machine. The sections by version are a log, kept as written at the time,
so an early "not known yet" may be answered further down, and file names are those of that version. How the app works today is in [ARCHITECTURE.md](ARCHITECTURE.md).

If you only read a little: "From iFIT's libraries" has the fields and scales, "Never send" the forbidden commands, 0.8 the controller's reset,
and 0.10 the order of steps into and out of a workout.

Started 2026-12-24. Sources: strideApp's FitPro 1 notes, the controller libraries inside our backup of
`com.ifit.standalone` 2.6.85, and the console's own log. Facts only, no iFIT code.

## Seen on this machine
- USB controller `213c:0002`, HID, the FitPro 1 ID.
- iFIT logged live RPM, watts and speed (km/h), so the controller reports all three.
- Identity probe: machine type **6 (Elliptical)**, software 84, hardware 1, master library 84.
- A question sent to device 2 is answered as device 6.
- Writable: Grade, Resistance, WorkoutMode, FanSpeed, FanState, IdleModeLockout, RequireStartRequested and others.
- Readable: Watts, Rpm, ActualKph, ActualIncline, ActualResistance, CurrentTime, CurrentCalories, MaxGrade, MinGrade,
  MaxResistanceLevel, StartRequested and others.
- **Not supported: Kph (0), Distance (6)**. strideApp asks for both in every poll, so this controller should reject its reads.
  Use ActualDistance (19) or CurrentDistance (4).
- iFIT was still polling during the probe, so the first question got iFIT's reply. See the first live run for how the two apps share it.
- ERU's KeepTheWolfAliveService reopens iFIT within a second of it stopping, and re-enables it.
- iFIT returned to its dashboard by itself after being force-stopped.
- Raw replies contain the serial and part numbers, so they aren't in this repo. Don't publish yours.
- iFIT's screen showed incline -5 to 15 (labelled degrees) and resistance 1 to 26.

## From iFIT's libraries
| Item | Finding |
|---|---|
| Machine types | Elliptical 6, VerticalElliptical 9, FreeStrider 19 |
| Address | DeviceInfo, SystemInfo, VersionInfo and SerialNumber go to device 2. Field reads/writes go to the device number that DeviceInfo reports |
| DeviceInfo reply | Byte 0 machine type, 4 software version, 5 hardware version, 6-9 serial, 10-11 manufacturer, 12 bitmap length, 13 onward bitmap of supported fields (bit n of byte k = field 8k+n) |
| Supported fields | Only request fields in that bitmap. One unsupported field makes the controller reject the whole frame |
| Resistance (field 2) | 2 bytes, little-endian, 0 to 10000 across the range |
| Reading a level | `round(raw / (10000 / max))` |
| Writing a level | `int(level * step) - step * 0.1`, where `step = 10000 / max`; never below 0. Read from code, confirmed on hardware for every level |
| Max resistance (field 42) | 1 byte; read it first, since every resistance value depends on it |
| Cadence (5), watts (3) | 2 bytes, whole numbers |
| Incline (1, actual 17) | 2 bytes, signed, hundredths |
| Limits | iFIT clamps incline and resistance to the machine's reported limits before writing |
| Locked controllers | Status 8 in a reply means locked. This machine never answered that. Upslope doesn't support it: it reports the problem and stops |

## Not known yet
- Idle lockout (95) and RequireStartRequested (108): iFIT touches these while preparing a workout
  (`PreparingWorkoutViewModel`). Work out what it does on an elliptical before replacing workout start.
- Whether incline is really degrees or percent. No conversion was found in the code searched.
- Whether the machine's own keys work with the iFIT apps disabled (disabling them keeps iFIT closed).
  At 22:54:18 Android killed background iFIT for excessive CPU (217 s in 5 min), and it was relaunched to the front half a second later.
  If that happens during a workout, iFIT will cover our app, and our app lets go of the controller. Whether our app causes the
  CPU use is unknown.

## Example frames
The frames `tools/fitpro.py` prints are illustrations. Every field in them is supported here, but they haven't been sent.

## Never send
Command 9 (firmware update) or 56 (bootloader). `tools/fitpro.py` refuses both, and so does the app.

## Changes needed in strideApp
1. `MainActivity.DEVICE_CANDIDATES`: use the type from DeviceInfo and accept the elliptical.
   Today it falls back to device 2, so it may connect to an elliptical and treat it as a treadmill.
2. `FitPro.Field`: add Resistance, Watts, ActualResistance and MaxResistanceLevel. The scaling above is for Resistance only.
   Relabel RPM from belt to cadence.
3. `readLimits`: read max resistance, and don't depend on speed limits.
4. Remove belt start, speed targets and pace changes; add resistance control with clamping.
5. Workout screens, Home Assistant and Bluetooth: report an elliptical, not a treadmill.

## First live run of our read-only app (2026-12-24, 22:38)

- Field reads addressed to device 6 work. No missed reads were logged in about 20 seconds, with iFIT and ERU still running.
- The controller reported incline -5.0 to 15.0 and maximum resistance 26, matching iFIT's screen.
- Cadence followed the pedals: 10, 15, 25, 28, then 0.
- Outside a workout (mode 1), speed and time stayed at 0.
- Resistance read 5 (wrong scale, see version 0.2) and incline 0.0 throughout. Incline hasn't been compared with a known setting.
- While our app was open, iFIT logged repeated `Write request failed` USB errors: iFIT lost access at least part of the time.
  iFIT was idle on its dashboard. Never open our app during an iFIT workout.
- Our app doesn't log retries, so "no missed reads" means none failed after a retry.
- Watts stayed at 18 while cadence went from 10 to 28, then 0. Unexplained, so don't treat watts as verified.

## Version 0.3: incline control (0.3.1 installed 2026-12-24)

- Writes field 1 only, alone in its frame: whole numbers from -5 to 15, one step per tap, signed hundredths.
- **Incline writes work in idle mode (1)**. Tested 0 to 1 and back to 0; other values are untested.
- Fields 1 (set) and 17 (actual) share a scale. Actual moved in steps of 0.5 and arrived within about 3 seconds per step.
- The buttons stay off after connecting until set and actual agree, because a step from an old set value could be a long ramp move.
- The send gate now accepts 47 write frames: 26 resistance levels and 21 inclines.

## Version 0.2: resistance control (0.2.3 installed and tested 2026-12-24)

- Writes field 2 only, alone in its frame, using iFIT's formula. The send gate accepted exactly 26 write frames, one per level (47 since 0.3).
- One level per tap from the set level (field 2), one change at a time. If field 2 doesn't match within 8 seconds,
  control turns off and says why.
- **Resistance writes work in idle mode (1)**, with no workout mode change.
- Tested every level from 1 to 26 and back: all 50 changes accepted and read back exactly. The actual reading rose and fell
  throughout, to about 11600 at level 26, so it isn't capped at 10000. Nobody has checked the feel by pedalling yet.
- **Field 18 (actual) is on a different scale; never use it as the level.** Settled readings, level to raw actual:
  1: 2000, 2: 2300, 3: 2700, 4: 3100, 5: 3500, 6: 3900, 7: 4300, 8: 4700, 9: 5000 (each within about 100).
  Version 0.2.2 used it, so its minus button raised the level from 6 to 9. Fixed in 0.2.3.
- `readIds` reproduces the poll iFIT logged on this machine byte for byte. iFIT polls the target (1, 2), not the actual (17, 18).
- While idle, target resistance (field 2) reads 0 and actual (field 18) reads raw 2000 to 2100, moving in steps of 100.
  That is where level 1 sits. The 5 shown by versions 0.1 to 0.2.2 was wrong.
- Sharing with iFIT: the first try after the console slept got no answer, the next could not open the controller,
  and the third connected at once. The app now retries for several seconds.
- After our app closed at 22:46:40, iFIT logged a burst of errors at 22:47:12 and later a line saying 2,475 successful reads
  (time window unknown), without a restart. How the two apps share the controller is still not fully understood.

## 0.4 and running without iFIT (2026-12-24)

- With all four iFIT apps disabled, our app connects at once, reads, and sets incline and resistance.
- 0.4.0 moved the board loop to `Machine.kt` unchanged; `Protocol.kt`, `Board.kt` and `StepControl.kt` are as in 0.3.1.
- Incline -5 -> -4 -> -5 and resistance 1 -> 2 -> 1 were confirmed on the machine with 0.4.0. The ramp was found at -5
  after 0.3.1 was opened at the console at 23:15:58 for 20 seconds.
- CPU, one core = 100%: about 27% riding (demo at the real reading rate), 10% ready, under 1% after leaving the app.
- Android killed iFIT for excessive CPU at 22:14 as well, before our app was installed.
- Demo ride, never touches USB: `am start -n us.areaz.elliptical/.MainActivity --ez demo true` (add `--ez realtime true` `--ez drop true` or `--ez fault true`).
- Not tested: starting and pausing by real pedalling, and whether adb over Wi-Fi returns after a restart.
- Android Settings can't be enabled from the adb shell: ERU disabled it, and Android 9 lets the shell undo only its own kind of disabling. The build is `user`, with no `su`.

## 0.5: fan, and the bar over other apps (2026-12-24)

- Fan is field 98 (FanState), 1 byte: 0 off, 1 low, 2 medium, 3 high, 4 auto. The write mask is 13 bytes long. iFIT uses this field, not FanSpeed (8).
- 0 -> 4 -> 0 was accepted and read back on the machine, one step at a time. Whether air moves, and what auto does here, hasn't been checked by a person.
- `RideService` (foreground) now owns the connection and the ride. It lets go after a finished ride once the app is left,
  on Stop in the notification, or after 10 minutes without pedalling away from the app (the last two are untested).
- The bar ignores touches. CPU is about 5% of one core with the bar over Netflix.
- The log line "changed at the machine" marks a value our app didn't set, e.g. from the machine's own keys.

## 0.5.1: back to rest after a ride (2026-12-24)

- "Finish ride" walks incline to 0 and resistance to 1, one confirmed step at a time. A tap, or a change made at the machine, takes over.
  Checked on the machine from -5 and level 4 with `am start -n us.areaz.elliptical/.MainActivity --ez rest true`. The fan is left alone.
  If contact is lost when the ride is finished, nothing is changed.
- Settings was disabled by `com.ifit.eru`. ERU has a hidden privileged mode, and code that turns debugging off when leaving it,
  so re-enabling ERU to get Settings back could cost us adb.

## 0.6 and 0.7: the rider, app buttons, and resistance dropping by itself (2026-12-24)

- First real ride (0.5.1): it started on pedalling, paused on stopping, and "Finish ride" took incline 3.5 -> 0 and resistance to 1.
  Incline, resistance and fan changes made away from our app were picked up. The machine moves incline in half steps.
- **Solved in 0.8, see below:** resistance goes to 0 by itself. Seen 23:41:23 (3 -> 0, pedalling at 33 then 16 rpm), 23:42:18 (2 -> 0, stopped)
  and 23:44:10 (1 -> 0, stopped). Nothing was pressed. In the first two, actual resistance (field 18) fell to 2000 too,
  so the load really came off. 0.7 logs the last 40 readings ("before: ...") at each such change.
- Level 1 (raw 345) and raw 0 both read 2000 in field 18, so 1 is as light as it gets.
- `RiderView.kt`: own drawing, moves at the real rpm and tilts with the actual ramp. 20 frames a second; 37% of one core riding.
- The bar now takes taps and opens the app (this replaces "ignores touches" in 0.5). Touches beside it aren't affected.
- Netflix and Hulu buttons open the installed apps; a button is left out if its app isn't installed.

## 0.8: the controller's 30-second reset (2026-12-24)

- In idle mode (1), the controller clears itself 30 s after the last press on the machine's own buttons. Three drops came 29.6, 30.2 and
  30.3 s after the last change made at the machine. Resistance, fan, rpm and watts read 0 at once while pedalling at 36 rpm; incline is kept.
- Settings made by our app don't start the timer: level 4 held for 62 s with no button presses. They don't stop it either (fan set 2 s before was cleared).
- The app now puts the level back in one write as soon as it reads 0, and the fan too if someone was pedalling in the last 5 s.
  Not for level 1, not after "Finish ride", and at most 3 times in 20 s. Unit tested.
- Confirmed in a real ride at 00:13:52, 30.0 s after the last button press: level 5 was accepted again within 5 ms of the bad reading and read back
  0.26 s later; the fan was back 0.5 s after. Actual resistance (field 18) read 3200 to 3300 throughout. The rpm reading still dips for 2-3 s after a reset.
- A cleaner fix may be leaving idle mode during a ride, as a workout app might. That's a WorkoutMode write: not tried.

## 0.9: trying to leave idle mode (2026-12-25, solved in 0.10)

- Setting WorkoutMode (field 12) to Running (2) at 00:21:11, nobody pedalling, was refused with status 4 (Failed). Mode stayed 1, controls kept working.
- Read at 00:22: IdleModeLockout (95) = 1, RequireStartRequested (108) = 1, StartRequested (96) = 0, IdleTimeout (34) = 3, PauseTimeout (35) = 600.
  IdleTimeout 3 may be the 30 s reset if it counts in tens of seconds; that's a guess.
- iFIT's code turns the lockout on when a workout ends and off before the next one, and turns RequireStartRequested off on shutdown.
  Likely order: 95 -> 0, then 12 -> 2; at the end 12 -> 1, then 95 -> 1. Neither 95 nor 108 has been written.
- 0.9 is installed. It can set the mode only through adb (`--ei mode 2` or `1`); rides don't use it. The 0.8 restore still does the work.

## 0.10: rides use Running mode (2026-12-25)
RequireStartRequested (108) was never written; it isn't needed. Tested with nobody pedalling:
- Lockout (95) to 0, then mode 2: accepted. The lockout is what blocked it. Resistance, incline and fan writes work in Running.
- About 31 s after Running was set, with nobody pedalling, the controller goes to Pause (3) by itself. Not known yet whether pedalling
  prevents that. Writing Running again resumes it with resistance, incline and fan kept.
- In Pause, resistance and incline writes work, and Finish winds down correctly (tested 00:39).
- Pause to Idle directly is refused (status 4). Results (4), then Idle (1), works from Running and Pause.
- Results turned to Idle by itself after about 4 s once. Going to Idle clears resistance and fan. It also stopped a moving ramp at 0.5,
  so the app waits for the ramp before ending.
- The app: Running when pedalling starts; after Finish ride, wind down, Results, Idle, lockout on. On connecting with no ride it does the
  same tidy-up, which was tested by killing the app in Running. A lost app leaves the controller in Running or Pause until then.
- Three refusals in a row and the ride carries on without Running. The 0.8 restore stays on as a backup.
- The send gate allows mode 1, 2, 4 and lockout 0, 1, nothing else new.
- Hidden menu: five taps on the rider within 4 s, then "Reset controller" (Results, Idle, lockout on, reconnect). Mid-ride it stays in idle until the next start.
- `--es ride RIDING|PAUSED|DONE` over adb tells only the controller loop, for tests without pedalling. It replaced `--ei mode`.
- NOT tested yet: a real ride in Running, and whether the machine's own buttons still cause the 30 s reset, beep and dip there.

## 0.10.1: named Upslope (2026-12-25)
Only the shown name, repo and folder changed. The app ID and log tag stay `us.areaz.elliptical` and `Elliptical`, so permissions carry over.

## 0.11: test camera (2026-12-25)
The console reports one front camera. The built-in camera app was already disabled, so it stays that way. The hidden menu has "Test camera":
it asks for camera access on screen (but this console grants it by itself on install and `pm revoke` had no effect, so no prompt appears), takes one photo into the app's private folder, shows it, and can delete it. Not yet run on the machine.

## First real ride in Running, and 0.11.1 (2026-12-25)
- 45:16 ride on 0.11.0. Mode stayed 2 from 07:25:54 until the pedals stopped, then went to 3. So pedalling prevents the 31 s pause.
- Four resistance and two fan presses on the machine's own buttons, no 30 s reset. Finish wound down and returned to Idle with the lockout on.
- A second rider at 08:55 wasn't counted: the app waited for "New ride", then closed itself when Netflix opened.
- 0.11.1: 4 s of pedalling after a finished ride starts the next one. Away from the app it stays connected until 10 minutes after the last
  pedalling or after leaving, whichever is later, with no bar while a finished ride is all there is to show.

## 0.11.2: short stops (2026-12-25)
- In the morning log the controller was in Pause at the first zero-rpm reading, not after 30 s. The app pauses only after 3 s, so a shorter
  stop left the controller in Pause. Now 3 s of pedalling in Pause sends Running again.
- NOT tested with a rider: whether rpm is reported in Pause at all, and stop-and-go (about 1 s and about 5 s). Expect mode 2 after both.

## Second real ride, stops and the camera (2026-12-25, 0.11.2)
- 10:21 ride. Two stops of a few seconds: the controller paused, then went back to Running by itself once pedalling resumed; the app sent no
  RUN. Resistance and incline were kept. Many presses on the machine's own keys, no reset. The short-stop code stays as a backup.
- Whether rpm is reported in Pause is still unknown: Pause ended before any moving reading was logged.
- Camera: works, 1600x1200 (also 1280x720, 640x480, 320x240), colour, upright. It looks up from below. A rider's face is large, sharp and well lit
  in daylight, but the top of the head touches the top of the frame, so a taller or closer rider may be cut off.

## Distance (from the two rides on 2026-12-25)
- SPEED (16) divided by RPM is constant, about 0.2037 km/h per rpm, at inclines 0 to 8 and levels 2 to 7. That is 3.395 m per pedal turn.
- A 0.25 mile lap is about 118.5 turns. SPEED is 0 outside Running, so count turns instead. The 45:16 ride comes to 3.74 miles, 14.9 laps.
