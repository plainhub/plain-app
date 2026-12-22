#!/usr/bin/env bash
set -euo pipefail

if [[ "${GITHUB_EVENT_NAME:-}" == workflow_dispatch ]]; then
  tag=$(gh api "repos/$GITHUB_REPOSITORY/releases/latest" --jq .tag_name)
else
  tag=$1
fi
if [[ ! "$tag" =~ ^v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$ ]]; then
  echo 'Use an exact Android release tag, such as v4.0.14.' >&2
  exit 1
fi

if ! commit=$(git rev-parse --verify --quiet "refs/tags/${tag}^{commit}") ||
   ! git merge-base --is-ancestor "$commit" HEAD; then
  echo 'The release tag must point to a commit on main.' >&2
  exit 1
fi

gradle=$(git show "$commit:app/build.gradle.kts")
if ! grep -Fxq "        versionName = \"${tag#v}\"" <<< "$gradle"; then
  echo 'The Android version in the tagged source does not match the tag.' >&2
  exit 1
fi

printf '%s\n' "$commit"
