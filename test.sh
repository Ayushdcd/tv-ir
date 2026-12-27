#!/usr/bin/env bash
# Plain-JVM tests for the voice phrases, keyboard paths and video casting.
set -euo pipefail
cd "$(dirname "$0")"
rm -rf build/tests && mkdir -p build/tests
src=samsung-remote/src/com/ayush/tvremote
javac -nowarn -d build/tests $(find tests/stubs -name "*.java") $src/VoiceCommand.java $src/YouTubeKeys.java $src/TouchpadView.java $src/Routines.java $src/CastServer.java $src/PageVideo.java $src/Subtitles.java $src/Download.java $src/Zones.java $src/Tracks.java $src/AdSkipper.java tests/com/ayush/tvremote/*.java
java -cp build/tests com.ayush.tvremote.VoiceCommandTest
java -cp build/tests com.ayush.tvremote.YouTubeKeysTest
java -cp build/tests com.ayush.tvremote.TouchpadTest
java -cp build/tests com.ayush.tvremote.RoutinesTest
java -cp build/tests com.ayush.tvremote.CastTest
