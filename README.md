# TV IR Remotes

Two small Android remote apps written in plain Java, with no third-party libraries and no Gradle.

| Folder | App |
| --- | --- |
| `samsung-remote` | Samsung TV remote: IR and Wi-Fi control, voice commands, typing, YouTube playback (v10.2) |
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

## More features

- TV search uses SSDP, then scans the subnet.
- POWER in Wi-Fi mode falls back to Wake-on-LAN, then IR. Other keys fall back to IR if the TV does not answer.
- Keyboard: with the TV's keyboard open, text appears as you type.
- Touchpad: swipe, tap, two-finger tap for Return; optional browser pointer.
- Voice: "channel 12", "hdmi 2", and routines such as `movie night = turn on, wait 3, hdmi 1`.
- The phone's volume buttons control the TV. A Quick Settings tile opens a small panel.

`stubs/` holds a compile-time stand-in for `TileService`, so an API 23 `android.jar` is enough.
`tests/stubs/` does the same for the touchpad test.

## Status

Builds and signs. Parts of the logic were tested on a desktop JVM and against simulated servers.
Behaviour depends on the TV model, so confirm each feature on a real TV.

## Ideas for next steps

- Spelling on the Hotstar keyboard
- Move to a Gradle project
- Split `MainActivity` into smaller classes

## Cast, apps and your own buttons

- **Cast tab:** *Add URL* takes a direct video link, a web page with a video file on it, or a YouTube link.
  *Add file* picks a video on the phone. Tap a saved item to play it, long-press to remove it.
- The phone passes the video to the TV, so keep it on the same Wi-Fi until the video ends.
- Protected or script-built pages (Netflix, Hotstar and the like) cannot be cast this way.
- **Apps** lists the apps on the TV. The two **+** buttons run a voice phrase or routine; long-press to change one.

## Player, subtitles, quality and websites

- After casting, the **player** screen has a seek bar, -10 s, +30 s, pause and stop. Reopen it with *Cast > Player*.
- **Subtitles:** an SRT or VTT file on the phone, a link, or one found on the page. Not for `.m3u8` streams.
- **Quality** appears when a link offers several versions. A single `.mp4` file has only one.
- **Website:** browse to a page, start its video, then tap *Videos found*. Protected (DRM) video does not work.

## Download, then play

- After choosing a video, pick **Download, then play**. Use it when a site or the TV refuses to play it directly.
- Streams (`.m3u8`) are joined into one file. Protected, live and separate-sound streams are not supported.
- Downloads stay in the app's own folder. Long-press the entry in the Cast tab to delete one.
- Tapping the video that is already on the TV opens the player. To pick another from the same page, tap Stop first.
- The casting notification has -10 s, play/pause, +30 s and Stop. Tap it to open the player.

## Now playing, YouTube browsing and staying connected

- A bar at the top shows the video on the TV (YouTube, or one you cast) with a seek bar. The notification has the same.
- **Cast > YouTube** (and any YouTube search) opens a list with thumbnails. Swipe sideways for categories, long-press for details.
- The TV's permission is kept, and the app reconnects by itself. On the TV, set *Access Notification* to *First Time Only*.
- **Cast > Seedr** opens seedr.cc inside the app: add a torrent file or magnet link there, then tap the video file to play it on the TV.

## New layout

- Top: Power, connection pill (tap for IR/Wi-Fi and retry), Source, Sleep, gear (Set up TV, Play setup, Routines).
- Centre card: D-pad, Touch, 123, Type, Cast. Type and Cast hide some lower rows to make room.
- Below: volume and channel rockers, Speak, playback keys, Apps, two shortcuts, and *More* for Menu, Exit and colour keys.

## Audio language, your place, and now watching

- **Player > Audio language** for MKV and MP4 files with several tracks. Not for `.m3u8` streams.
- The Web, Seedr and YouTube screens reopen where you left them.
- Tap the now-playing bar during YouTube for Previous, Next, the channel's videos, similar videos and Up next.

## YouTube ads and sponsors

**Settings > YouTube ads and sponsors.** While the app is connected to the TV's YouTube it mutes ads, presses
Skip Ad when YouTube offers it, and jumps over segments from [SponsorBlock](https://sponsor.ajay.app/).
The behaviour follows [iSponsorBlockTV](https://github.com/dmunozv04/iSponsorBlockTV).

If casting stops while the app is in the background, set the phone's battery setting for the app to
**Unrestricted**.
