#!/usr/bin/env bash
set -euo pipefail

root=$(cd "$(dirname "$0")/../.." && pwd)
fixture=$(mktemp -d)
trap 'rm -rf "$fixture"' EXIT

cd "$fixture"
git init -q -b main
git config core.hooksPath /dev/null
git config user.email test@localhost
git config user.name Test
mkdir app
printf '        versionName = "4.0.14"\n' > app/build.gradle.kts
git add app
git commit -qm 'Create release'
git tag -a -m '4.0.14' v4.0.14
released=$(git rev-parse HEAD)
git tag v4.0.13
git switch -qc other
printf '        versionName = "4.0.15"\n' > app/build.gradle.kts
git commit -qam 'Prepare unmerged version'
git tag v4.0.15
git switch -q main
git commit --allow-empty -qm 'Advance main'
main=$(git rev-parse HEAD)

select_tag() {
  bash "$root/scripts/select-play-tag.sh" "$1"
}

for tag in "" main 4.0.14 v4.0.13 v4.0.15 v4.0.16; do
  if select_tag "$tag"; then
    echo "Unexpected selection: $tag" >&2
    exit 1
  fi
  test "$(git rev-parse HEAD)" = "$main"
done

test "$(select_tag v4.0.14)" = "$released"
test "$(git rev-parse HEAD)" = "$main"
mkdir bin
cat > bin/gh <<'MOCK'
#!/usr/bin/env bash
set -eu
test "$1" = api
test "$2" = repos/fixture/plain-app/releases/latest
test "$3" = --jq
test "$4" = .tag_name
echo "${LATEST_RELEASE:?}"
MOCK
chmod +x bin/gh
export PATH="$fixture/bin:$PATH"
export GITHUB_REPOSITORY=fixture/plain-app

# A new release uses its own tag; a manual retry uses the latest public release.
test "$(LATEST_RELEASE=v4.0.15 GITHUB_EVENT_NAME=release select_tag v4.0.14)" = "$released"
test "$(LATEST_RELEASE=v4.0.14 GITHUB_EVENT_NAME=workflow_dispatch select_tag '')" = "$released"
if LATEST_RELEASE=v4.0.15 GITHUB_EVENT_NAME=workflow_dispatch select_tag ''; then
  echo 'Manual upload accepted a tag outside main.' >&2
  exit 1
fi
echo "Play Internal tag selection passed."

mkdir -p app/src/main
cp "$root/app/src/main/AndroidManifest.xml" app/src/main/
cat > gradlew <<'MOCK'
#!/usr/bin/env bash
set -eu
test "$1" = :app:bundleGoogleRelease
manifest=app/src/main/AndroidManifest.xml
for name in QUERY_ALL_PACKAGES REQUEST_INSTALL_PACKAGES BIND_ACCESSIBILITY_SERVICE; do
  grep -Fq "android.permission.$name\"" "$manifest" || { echo "Missing $name" >&2; exit 1; }
done
grep -Fq 'android:name=".services.PlainAccessibilityService"' "$manifest"
mkdir -p app/build/outputs/bundle/googleRelease
touch app/build/outputs/bundle/googleRelease/app-google-release.aab
MOCK
chmod +x gradlew
bash "$root/build-aab.sh"
cmp "$root/app/src/main/AndroidManifest.xml" app/src/main/AndroidManifest.xml
echo "Play bundle manifest passed."
