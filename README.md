# TV IR Remotes

Two small Android remote apps written in plain Java, with no third-party libraries and no Gradle.

| Folder | App |
| --- | --- |
| `samsung-remote` | Samsung TV remote: IR and Wi-Fi control, voice commands, typing, YouTube playback (v4.1) |
| `bpl-remote` | Power-code finder for a BPL TV over IR (NEC codes; not confirmed for BPL) |

## Build

    ./build.sh samsung-remote
    ./test.sh

The first build creates `release.jks` unless you set `KEYSTORE`. Never commit it.
To update an already installed app, sign with the same key as before.

## Samsung app

- **IR:** needs a phone with an IR blaster.
- **Wi-Fi:** WebSocket on port 8002 (Tizen TVs). The TV's certificate is remembered on first connection.
- **YouTube:** searches with your own YouTube Data API v3 key (entered in the app, never stored in code),
  then plays through DIAL and YouTube's unofficial Lounge API.
- **Arrow typing:** follows one YouTube TV keyboard layout and cannot see the screen.

| File | Contents |
| --- | --- |
| `MainActivity.java` | Screen, IR sending, dialogs, voice actions |
| `SamsungWifi.java` | TV connection, apps, browser, wake-up, discovery, YouTube search |
| `YouTubeCast.java` | Sends a video to the TV |
| `VoiceCommand.java` | Turns spoken phrases into actions |
| `YouTubeKeys.java` | Arrow presses that spell text |

## Voice commands

Tap the mic button; `EN` / `മല` switches language. Examples: "volume up 5", "mute", "open Netflix",
"close app", "turn off TV", "play Malayalam songs". Malayalam: "ശബ്ദം കൂട്ടുക", "യൂട്യൂബ് തുറക്കുക".

## Status

Builds and signs. Parts of the logic were tested on a desktop JVM and against simulated servers.
Behaviour depends on the TV model, so confirm each feature on a real TV.

## Ideas for next steps

- Spelling on the Hotstar keyboard
- Move to a Gradle project
- Split `MainActivity` into smaller classes
