#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."

export TEST_REAL_CARGO="$(command -v cargo)"
export TEST_REAL_RUSTUP="$(command -v rustup)"
export TEST_REAL_CARGO_HOME="${CARGO_HOME:-$HOME/.cargo}"
fixture="$(mktemp -d)"
trap 'rm -rf "$fixture"' EXIT
export TEST_RUST_TOOL_LOG="$fixture/tools.log"

mkdir -p "$fixture/path/bin"
cat > "$fixture/path/bin/proxy" <<'TOOL'
#!/bin/sh
printf '%s %s\n' "${0##*/}" "$*" >> "$TEST_RUST_TOOL_LOG"
export CARGO_HOME="$TEST_REAL_CARGO_HOME"
case "${0##*/}" in
    cargo) exec "$TEST_REAL_CARGO" "$@" ;;
    rustup) exec "$TEST_REAL_RUSTUP" "$@" ;;
esac
TOOL
chmod +x "$fixture/path/bin/proxy"
ln -s proxy "$fixture/path/bin/cargo"
ln -s proxy "$fixture/path/bin/rustup"

CARGO_HOME="$fixture/no-cargo-home" PATH="$fixture/path/bin:$PATH" \
    ./gradlew :shared:generateHttpServerPorts :shared:generatePrefKeys :app:installRustAndroidTarget
grep -q '^cargo metadata ' "$TEST_RUST_TOOL_LOG"
grep -q '^rustup target add ' "$TEST_RUST_TOOL_LOG"

: > "$TEST_RUST_TOOL_LOG"
# Remove Rust tool wrappers from PATH, as when launched by an IDE.
filtered_path=
IFS=: read -r -a directories <<< "$PATH"
for dir in "${directories[@]}"; do
    [[ -n "$dir" && ! -x "$dir/cargo" && ! -x "$dir/rustup" ]] || continue
    filtered_path="${filtered_path:+$filtered_path:}$dir"
done
CARGO_HOME="$fixture/path" PATH="$filtered_path" \
    ./gradlew :shared:generateHttpServerPorts :app:installRustAndroidTarget --rerun-tasks
grep -q '^cargo metadata ' "$TEST_RUST_TOOL_LOG"
grep -q '^rustup target add ' "$TEST_RUST_TOOL_LOG"
