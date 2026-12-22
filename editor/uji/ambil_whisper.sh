#!/usr/bin/env bash
# Ambil sumber whisper.cpp (MIT) untuk subtitle otomatis. Dipanggil GitHub Actions sebelum rakitan.
set -euo pipefail
T="$(dirname "$0")/../app/src/main/cpp/whisper"
[ -f "$T/src/whisper.cpp" ] && exit 0
rm -rf "$T"
git clone -q --depth 1 --branch v1.8.2 https://github.com/ggerganov/whisper.cpp "$T"
rm -rf "$T/.git" "$T/examples" "$T/bindings" "$T/models" "$T/samples" "$T/tests"
echo "whisper.cpp siap di $T"
