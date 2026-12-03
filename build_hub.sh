#!/bin/bash
# मुख्य ऐप (Mannat Hub) की APK बनाता है:   cd ~/MannatHub && bash build_hub.sh
cd "$(dirname "$0")"
chmod +x gradlew
./gradlew :app:assembleDebug || { echo "BUILD FAILED - ऊपर का error भेज दीजिए"; exit 1; }
APK=app/build/outputs/apk/debug/app-debug.apk
DEST="/mnt/c/Users/Tarsem ji/Downloads"
if [ -d "$DEST" ]; then cp "$APK" "$DEST/MannatHub.apk" && echo "मुख्य ऐप तैयार: $DEST/MannatHub.apk"
else echo "मुख्य ऐप तैयार: $PWD/$APK"; fi
