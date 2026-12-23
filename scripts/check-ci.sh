#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."

PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s scripts/tests -p test_android_release_version.py
./gradlew :shared:checkAppFeatureParity
bash scripts/check-ui.sh
./gradlew :plain-common:testAndroidHostTest :shared:testAndroidHostTest
