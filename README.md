<div align="center">
<img src="./imgs/icon.svg" width="112" alt="" />

# BudKit

**A fork of [LibrePods](https://github.com/librepods-org/librepods) for Android**, with more things to do with your AirPods.

[Download](https://github.com/zeldarrr/budkit/releases) · [What the fork adds](#what-was-there-and-what-the-fork-adds) · [Install](#install) · [Report a bug](https://github.com/zeldarrr/budkit/issues/new?template=bug-report.yml)

<img src="./imgs/screens.png" alt="AirPods, list of songs, player, heart rate, settings, and the AirPods page with other colors" />

<sub>Pages of the app with example data, in French. The app is also in English.</sub>
</div>

> [!IMPORTANT]
> BudKit is an independent fork. It isn't affiliated with or endorsed by the LibrePods project or Apple. **LibrePods did the hard part**: understanding the protocol of AirPods and making them work on Android. If BudKit is useful to you, [sponsor the author of LibrePods](https://github.com/sponsors/kavishdevar).
>
> Please report problems of BudKit [here](https://github.com/zeldarrr/budkit/issues), not to them.

## What was there, and what the fork adds

BudKit starts from the `android/rewrite` branch of LibrePods, at commit [`6221619`](https://github.com/librepods-org/librepods/commit/6221619). Everything after it is the work of this fork.

| | Already in LibrePods | Added by BudKit |
| --- | --- | --- |
| **Basics** | Battery, listening modes, ear detection, conversation detection, renaming, press and hold, widgets, popups | A new Material 3 Expressive design for every page, popup and widget. The first page only has what you use every day, over a shape that changes with the listening mode. Everything else is in the settings, sorted and with a search. You can change the colors, the navigation bar, the player, the size of the text and the vibrations. At the first start, AirPods come out of their case in 3D, drawn live in your colors |
| **Music player** | – | For the songs on your phone, with their lyrics, playlists, favorites and a sleep timer. In 5.1 songs, each speaker keeps its place around your head, and a page shows where the sound comes from |
| **Scenes** | – | Listening mode, surround and equalizer in one tap, or by themselves when an app that you choose plays. What was there before comes back |
| **Heart rate** (AirPods Pro 3) | Live value, storage on the phone, alert above a threshold, sending to Health Connect | Graph of the last hour, day or week, with minimum, average and maximum |
| **Spatial audio** | – | For everything you play, even stereo music. It follows your head, and a short test adapts it to your ears. Can also give head movements to the spatial audio of Android |
| **Parametric equalizer** | – | Up to 20 bands that you drag on a curve, for any AirPods. It reads and writes the settings of AutoEQ and Equalizer APO |
| **Microphone** | Recorder in high quality | The same quality for other apps that record |
| **Head movements** | Nod or shake to answer calls, posture reminder | Head mouse: move the pointer of a computer |
| **Intercom** | – | Hear in your AirPods what the phone hears in another room, or talk through its speaker |
| **Sound guide** | – | Walk with sounds that come from where you have to turn. Works on its own, or follows Google Maps or Vela |
| **Losing them** | – | An alert when a bud falls, with the place on a map, another one when you leave them behind, and a page to find them |
| **Stem** | Press and hold | Double and triple press; taking photos without root |
| **Sleep** | – | At night, when nobody touched the phone for a while, or when AirPods think that you fell asleep: the app looks at the gyroscope a few times, a few seconds each. If neither your head nor the phone moves, the sound goes down, then it pauses |
| **Other apps** | – | 31 [AppFunctions](https://developer.android.com/ai/appfunctions), so that assistants can control your AirPods, if you allow it. Other Android apps can ask you for access through [the BudKit link](./docs/budkit-link.md) |
| **Hearing aid, transparency, equalizer** | All of it | Only the design |

The fork also removes the purchases and the look that imitated Apple, with its blur, and the background service does less work. On Linux, it only adds two scripts: [`airpods-settings.py`](./linux/airpods-settings.py) and [`apple-identity.sh`](./linux/apple-identity.sh).

## Install

1. Download the APK from the [releases](https://github.com/zeldarrr/budkit/releases) and open it. It installs next to LibrePods. Don't let both run at the same time, since they would fight over the AirPods.
2. **Without root**, you need one of these:
   - Android 17
   - a Pixel with the March update of Android 16 or later, and the Google Play system update
   - a OnePlus, Oppo or Realme phone with Android 16

   Other phones need root and Xposed, [as with LibrePods](https://github.com/librepods-org/librepods/blob/main/android/README.md).
3. Some features need [Shizuku](https://shizuku.rikka.app), but not root: spatial audio, the exact bass of the parametric equalizer, the microphone for other apps, and photos with the stem. The app tells you when.

## State of this version

This is a beta, tested on a Pixel 10 Pro with AirPods Pro 3. Other models should work as well as with LibrePods, but nobody tried them with BudKit yet.

- **Little or no use outside of tests so far**: stopping when you fall asleep, the sound guide in the street, following Google Maps and Vela, and the alert when a bud falls.
- With spatial audio, or the exact bass of the parametric equalizer, videos are heard about 0.3 s late: apps don't know about the delay of Bluetooth anymore.
- AirPods report head movements slowly while their microphone is on, so spatial audio stops following your head.
- Hearing aid, transparency and connecting to two devices at once still need root: AirPods only offer them to devices that look like Apple's. Adding AirPods to the Find My network isn't possible.
- Heart rate is for information only. It isn't medical advice.

## Privacy

No account, no ads, no statistics. Your data stays on the phone. The app only connects to the internet to show the release notes, and to search for a destination and the way there with the sound guide.

## Build

```sh
cd android
./gradlew assembleFossRelease
```

You need JDK 21, the Android SDK, and the NDK `30.0.14904198`. The code keeps the package `me.kavishdevar.librepods`, which makes it easier to exchange changes with LibrePods.

## How it was made

The changes of this fork were written with [Claude Code](https://claude.com/claude-code). [zeldarrr](https://github.com/zeldarrr) chose the features, directed the work, and tested it on real AirPods. LibrePods describes [its own use of AI](https://github.com/librepods-org/librepods#use-of-ai) in its README.

## Credits

- [Kavish Devar](https://github.com/kavishdevar) and [everyone who contributed to LibrePods](https://github.com/librepods-org/librepods/graphs/contributors)
- [@tyalie](https://github.com/tyalie/AAP-Protocol-Defintion), for the first documentation of the protocol, and [@pabloaul](https://github.com/pabloaul/apple-wireshark), for the Wireshark dissector
- [@rithvikvibhu](https://gist.github.com/rithvikvibhu/45e24bbe5ade30125f152383daf07016) and the people of lagrangepoint, for the hearing aid
- [Google Sans Flex](https://fonts.google.com/specimen/Google+Sans+Flex), the font of the app ([SIL Open Font License](./android/licenses/GoogleSansFlex-OFL.txt)). It is a trademark of Google LLC
- [Shizuku](https://github.com/RikkaApps/Shizuku)

## License

[GPL-3.0 or later](./LICENSE), like LibrePods.

Copyright (C) 2025 LibrePods contributors<br>
Copyright (C) 2026 zeldarrr, for the changes of BudKit

The LibrePods name and logo belong to the LibrePods project. AirPods is a trademark of Apple Inc.
