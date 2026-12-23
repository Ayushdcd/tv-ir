#!/usr/bin/env bash
# Plain-JVM tests for the voice phrases and the YouTube keyboard paths.
set -euo pipefail
cd "$(dirname "$0")"
rm -rf build/tests && mkdir -p build/tests
src=samsung-remote/src/com/ayush/tvremote
javac -nowarn -d build/tests $src/VoiceCommand.java $src/YouTubeKeys.java tests/com/ayush/tvremote/*.java
java -cp build/tests com.ayush.tvremote.VoiceCommandTest
java -cp build/tests com.ayush.tvremote.YouTubeKeysTest
