#!/usr/bin/env bash
set -euo pipefail

app="${1:?Pass a built iOS .app bundle}"
executable=$(/usr/libexec/PlistBuddy -c 'Print CFBundleExecutable' "$app/Info.plist")
test -f "$app/$executable"
if /usr/libexec/PlistBuddy -c 'Print NSLocationWhenInUseUsageDescription' "$app/Info.plist" >/dev/null 2>&1; then
  echo "Unexpected location permission purpose string" >&2
  exit 1
fi

# Apple checks the app's compiled native code, including the debug dylib
# and any embedded Mach-O frameworks, not just Swift source files.
while IFS= read -r -d '' binary; do
  if [[ "$(file -b "$binary")" != *Mach-O* ]]; then
    continue
  fi
  if xcrun nm -u "$binary" 2>/dev/null | awk '/_OBJC_CLASS_\$_CLLocationManager/ { found = 1 } END { exit !found }'; then
    echo "Unexpected CLLocationManager reference: $binary" >&2
    exit 1
  fi
  if strings "$binary" | awk '/^request(WhenInUse|Always)Authorization$/ { found = 1 } END { exit !found }'; then
    echo "Unexpected location authorization selector: $binary" >&2
    exit 1
  fi
done < <(find "$app" -type f -print0)

echo "PASS: iOS app does not request location permission"
