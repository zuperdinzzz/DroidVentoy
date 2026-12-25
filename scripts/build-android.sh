#!/usr/bin/env bash
set -euo pipefail

# Tentukan direktori proyek secara otomatis
PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

echo "===== DroidVentoy Rust Build ====="
echo "Project: $PROJECT_DIR"

# Pastikan Cargo.toml tersedia
if [[ ! -f "$PROJECT_DIR/rust-core/Cargo.toml" ]]; then
    echo "ERROR: rust-core/Cargo.toml tidak ditemukan"
    exit 1
fi

# Build dari direktori Rust agar Cargo menemukan Cargo.toml
cd "$PROJECT_DIR/rust-core"

mkdir -p "$PROJECT_DIR/app/src/main/jniLibs"

cargo ndk \
    -t arm64-v8a \
    -t armeabi-v7a \
    -t x86_64 \
    -o "$PROJECT_DIR/app/src/main/jniLibs" \
    build --release

echo
echo "===== BUILD SELESAI ====="
echo "Library hasil build:"
find "$PROJECT_DIR/app/src/main/jniLibs" -type f
