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
echo "Play Internal tag selection passed."
