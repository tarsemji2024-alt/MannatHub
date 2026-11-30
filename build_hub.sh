#!/bin/bash
# Mannat Communication (तीनों ऐप एक में) - APK बनाने की स्क्रिप्ट
# चलाने का तरीका:   cd ~/MannatHub && bash build_hub.sh
cd "$(dirname "$0")"

# gradle wrapper आपके पुराने किसी प्रोजेक्ट से उठा लेते हैं (वही Gradle 8.7)
if [ ! -f gradlew ]; then
  for d in "$HOME/AllDevices" "$HOME/Jio_app" "$HOME/Red Data" "$HOME/CustomerListApp"; do
    if [ -f "$d/gradlew" ] && [ -d "$d/gradle/wrapper" ]; then
      cp "$d/gradlew" . ; [ -f "$d/gradlew.bat" ] && cp "$d/gradlew.bat" .
      cp -r "$d/gradle" .
      echo "gradle wrapper लिया: $d"
      break
    fi
  done
fi
if [ ! -f gradlew ]; then
  echo "gradlew नहीं मिला। ~/AllDevices या ~/Jio_app में gradlew होना चाहिए।"
  exit 1
fi
chmod +x gradlew

./gradlew assembleDebug || { echo "BUILD FAILED - ऊपर का error भेज दीजिए"; exit 1; }

APK=app/build/outputs/apk/debug/app-debug.apk
ENG=engineer/build/outputs/apk/debug/engineer-debug.apk
DEST="/mnt/c/Users/Tarsem ji/Downloads"
if [ -d "$DEST" ]; then
  cp "$APK" "$DEST/MannatHub.apk" && echo "मुख्य ऐप तैयार:   $DEST/MannatHub.apk"
  [ -f "$ENG" ] && cp "$ENG" "$DEST/MannatEngineer.apk" && echo "इंजीनियर ऐप तैयार: $DEST/MannatEngineer.apk"
else
  echo "मुख्य ऐप तैयार:   $PWD/$APK"
  [ -f "$ENG" ] && echo "इंजीनियर ऐप तैयार: $PWD/$ENG"
fi
