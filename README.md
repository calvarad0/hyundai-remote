# Hyundai Remote

**English** · [Español](README.es.md)

An Android app that controls a Hyundai TV running Android TV or Google TV.

- **Wi-Fi:** power, volume, mute, arrows, OK, Back, Home, typing text, voice search and opening apps. The TV needs no developer options.
- **Infrared:** on phones with an infrared emitter, the same buttons. It works without a network.

The app is in English and Spanish, and needs Android 8.0 or later.

> This is an unofficial personal project. It is not affiliated with Hyundai, Google or the owners of the apps it opens; their names and logos belong to them.

## Tested on

A `SW5_HYUNDAI` TV and a Redmi Note 14 Pro. Over Wi-Fi it uses the standard Android TV remote protocol, so other Android TV and Google TV models may work too. The infrared codes are for TVs made by Skyworth.

## Install

Download the APK from the [latest release](https://github.com/calvarad0/hyundai-remote/releases/latest) on the phone and open it. Android asks for permission to install apps from outside the Play Store. You can also [build it yourself](#build).

## Use it

1. Turn the TV on and connect the phone to the same network.
2. Open the app and choose the TV. If it is not listed, type its IP address.
3. Type the six-character code the TV shows.

The phone remembers the TVs it paired with, so changing to one of them asks for no code.

### Typing

First select a text box on the TV, then use **Type on the TV**. What you send replaces the content of that box, or is added to it if the TV does not report the box.

### Voice

Hold the microphone button while you talk and release it when you finish. With a screen reader, one click starts and another stops.

- The first press only asks for permission to use the microphone.
- The microphone is used only while the button is held, for at most 30 seconds.
- It works over Wi-Fi, with TVs that offer voice.

### Apps

Swipe to the page on the right of the remote, or tap the **Apps** tab. It is not available in infrared mode.

Use **Edit** to choose which apps to show, or to add your own with a name and a link, such as `plex://` or a web address. The TV does not tell the phone which apps it has installed.

An app without a link of its own can be added with `https://play.google.com/store/apps/details?id=<package>`. That should open its Play Store page, where OK opens the app.

## Build

You need JDK 21 and the Android SDK with platform 37.2. Point `JAVA_HOME` and `ANDROID_HOME` at them, then:

```sh
./gradlew :protocol:test :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

To keep the tools inside the project instead, put them in `.toolchain/jdk` and `.toolchain/sdk`, which Git ignores, and run `. ./env.sh` before those commands.

## How it is organised

| Module | Content |
| --- | --- |
| `protocol` | Android TV Remote v2 (pairing on port 6467, remote on 6466) and the infrared codes. Plain Kotlin: its tests run on the PC against a simulated TV. |
| `app` | Discovery, storage and the Compose screens. |

- **Connection:** the app connects only while it is visible, because the TV replaces its own on-screen keyboard while a phone is connected. If the connection drops, it reconnects by itself.
- **Security:** the pairing code proves the TV's certificate. The app then accepts only that certificate.

## License

[MIT](LICENSE). The app also includes [third-party software](THIRD_PARTY.md).

## Sources

- **Protocol:** [Libremote's description](https://github.com/sonalder-darlene/libremote-android-tv/blob/main/PROTOCOL.md) and [androidtvremote2](https://github.com/tronikos/androidtvremote2).
- **Infrared codes:** [Flipper-IRDB](https://github.com/Lucaslhm/Flipper-IRDB), CC0.
- **App icons:** [Simple Icons](https://simpleicons.org), CC0.
