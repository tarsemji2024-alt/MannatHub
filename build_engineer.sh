#!/bin/bash
# इंजीनियर ऐप की APK बनाता है (engineer फ़ोल्डर इसी प्रोजेक्ट के अंदर होना चाहिए):   cd ~/MannatHub && bash build_engineer.sh
cd "$(dirname "$0")"
[ -d engineer ] || { echo "engineer फ़ोल्डर नहीं मिला। engineer.zip को इसी फ़ोल्डर में खोलिए।"; exit 1; }
chmod +x gradlew
./gradlew :engineer:assembleDebug || { echo "BUILD FAILED - ऊपर का error भेज दीजिए"; exit 1; }
APK=engineer/build/outputs/apk/debug/engineer-debug.apk
DEST="$(ls -d /mnt/c/Users/*/Downloads 2>/dev/null | grep -v -i "default\|public" | head -1)"
if [ -n "$DEST" ] && [ -d "$DEST" ]; then cp "$APK" "$DEST/MannatEngineer.apk" && echo "इंजीनियर ऐप तैयार: $DEST/MannatEngineer.apk"
else echo "इंजीनियर ऐप तैयार: $PWD/$APK"; fi
