# RC Car controller

An **unofficial, compatible** replacement for the "LH Car" Android app (v1.10.53). It joins the car's WiFi,
shows the camera, and drives. Nothing else.

> This project is not affiliated with, endorsed by, or supported by the car's manufacturer or the authors of the
> LH Car app. It was written independently, for interoperability, from protocol notes made by studying the
> official app. Use it at your own risk.

## Install

This app isn't on any app store. Download the APK from the
[latest release](https://github.com/IanNorris/lhcar-controller/releases/latest), or from the artifacts of any
[Build APK run](https://github.com/IanNorris/lhcar-controller/actions/workflows/build.yml).
Open it on an Android 10+ phone and allow "install unknown apps" when asked. You can also install it over USB:

```
adb install -r lhcar-controller-<version>.apk
```

## Using it

1. Turn the car on and open the app. Allow the Location / Nearby devices permission, which Android requires before an app can list WiFi networks.
2. Pick the car's WiFi from the list (likely car networks are marked 🚗). Android shows a "connect to device" dialog; tap Connect.
   The app remembers the network, so next time it connects by itself.
3. Left stick: forward/back. Right stick: steering (swap them with **Settings → Right-hand mode**).
   **Tilt** steers by turning the phone like a steering wheel (the steering stick still overrides it).
   **Speed** toggles slow/fast (or slow/medium/fast with **Settings → Speed steps**).
   **WiFi** picks a different network. **Log** shows what the app is doing, which helps if something isn't working.

### Game controller

Pair a controller with the phone over Bluetooth (or USB) before or while the app is open; 🎮 appears in the
status bar when one is connected and the on-screen sticks follow it. Xbox, PlayStation (DualShock 4 / DualSense),
8BitDo and generic HID pads work: the app works out which axes carry the right stick and triggers for each pad,
and pads without analog triggers can use L2/R2 as on/off triggers.

| Control | Action |
|---|---|
| Left stick / D-pad left-right | Steering |
| Right trigger / left trigger | Forward / reverse |
| **Y** (PlayStation △) | Toggle slow/fast |
| **B** (PlayStation ○) | Emergency stop: stays stopped until every stick and trigger is released |

That's the default **Triggers (GTA style)** layout. **⚙ Settings** (or Start / Options on the controller) also offers
**Twin stick** (left stick drives, right stick steers, like an RC transmitter) and **Single stick**; the triggers and
D-pad keep working in every layout.

**X / □** (or the 📷 button) saves a snapshot of the camera picture, without any of the on-screen controls,
to Photos → *Pictures/LHCar*.

**Settings → Video → VR headset view** shows the picture side by side for a phone VR headset and hides the
on-screen controls; drive with a controller (Start / Options gets back to Settings).

**RB / R1** and **LB / L1** zoom the picture in and out (or pinch on the screen; double-tap to reset).

Every button action (speed, emergency stop, open settings, snapshot, zoom) can be moved to another button in
**Settings → Controller buttons**. Settings also has invert steering / throttle, a steering-response curve (gentler around the centre) and a
**Max throttle** limit that applies to touch and controller alike.

**Test your controller** at the top of Settings shows live steering / throttle bars and the last button
pressed, using the current settings, so you can check a new pad without the car.

A finger on an on-screen stick overrides the controller for that axis. The on-screen sticks fade out while
the controller is in use and come back when you touch the screen (this can be turned off in Settings). If the controller disconnects, the car stops.

### Why it should stay connected

The original app used whatever network the phone happened to be on. The car's WiFi has no internet,
so Android would often leave it or send traffic over mobile data. This app *requests* the car network
specifically and pins all of its traffic to it. That request stays active, so if the car restarts or
drives out of range, Android rejoins it automatically and the app reconnects video and controls.

## Which car board?

The car can contain one of six WiFi boards. As in the original app, the board is detected from the
phone's IP address on the car network:

| Phone IP | Board | Video | Drive commands |
|---|---|---|---|
| 192.168.0.x / 192.168.10.x | Anyka | TCP 7060, H.264 or MJPEG | TCP 50000 |
| 192.168.18.x | BK | UDP 7070, MJPEG | UDP 7080, XOR with MAC key |
| 192.168.28.x | XR872 | UDP 7070, MJPEG | UDP 7080 |
| 192.168.1.x / 192.168.99.x | JR | RTSP :7070/webcam, RTP/JPEG | UDP via RTCP socket, XOR with BSSID key |
| 192.168.210.x | W8028 | RTSP :554, H.264 | UDP 7080 |
| 172.16/17/19.x | FH (Fullhan) | proprietary TCP, H.264 | proprietary UDP serial |

All boards use the same 8-byte drive frame: `66 steer throttle camera speed flags xor 99`.
Full protocol notes, with references into the decompiled app, are in `docs/protocol/`.

Gesture control and "follow me" are not included: in the original app both ran on the phone (Caffe models + OpenCV),
not on the car.

## Build

```
./build.sh                 # runs the protocol tests, then builds the release APK
./build.sh :proto:test     # tests only
```

`build.sh` uses JDK 17 and Gradle from nix, and uses `$ANDROID_HOME` for the Android SDK (default `/data/android-sdk`).
You can also open the project in Android Studio.

GitHub Actions runs the tests and builds the APK on every push. Pushing a tag such as `v1.0.0` also publishes a
release with the APK attached.

- `proto/`: plain-Kotlin protocol code (one driver per board, RTSP/RTP, JPEG rebuilding, FH crypto), plus tests.
  The tests run every driver except XR872 against a fake car on localhost.
- `app/`: the Android app: WiFi handling, video decoding, sticks.

## If something doesn't work

Open **Log** and note what it says.

- The FH driver re-implements the vendor's closed library from disassembly, so it is the most likely to need a tweak.
- JR boards also need the car's BSSID, so keep the Location permission on.
