#!/bin/bash

function err_and_exit()
{
  echo "$1" >&2
  exit 1
}

function getVersionName()
{
  echo $(grep versionName ./app/build.gradle.kts | awk -F '"' '{print $2}')
}

perl -i -0pe 's/\n\s+<service\n[^<]*\.services\.PlainAccessibilityService[\s\S]*?<\/service>//g' ./app/src/main/AndroidManifest.xml

cat > ./keystore.properties <<EOF
storePassword=$ANDROID_STORE_PASSWORD
keyPassword=$ANDROID_KEY_PASSWORD
keyAlias=release
storeFile=release.jks
EOF

if [ -n "$ANDROID_HOME" ]; then
  SDK_DIR="$ANDROID_HOME"
elif [ -d "$HOME/Library/Android/sdk" ]; then
  SDK_DIR="$HOME/Library/Android/sdk"
else
  SDK_DIR="/usr/local/lib/android/sdk"
fi
cat > ./local.properties <<EOF
sdk.dir=$SDK_DIR
EOF

cat > ./app/play-config.json <<EOF
$PLAY_STORE_CONFIG_JSON
EOF

# Only the googleRelease bundle is needed; bundleRelease would also build
# the unused github flavor.
./gradlew :app:bundleGoogleRelease || err_and_exit "build failed"

BUILD_FILE="PlainApp-$(getVersionName)-Google-Play.aab"
mv ./app/build/outputs/bundle/googleRelease/app-google-release.aab $BUILD_FILE
