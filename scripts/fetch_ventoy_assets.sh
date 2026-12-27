#!/usr/bin/env bash
set -euo pipefail

VER="${1:-1.1.19}"
OUT="app/src/main/assets/ventoy"
TMP="$(mktemp -d)"

mkdir -p "${OUT}"
curl -fSL -o "${TMP}/ventoy.tar.gz" \
  "https://github.com/ventoy/Ventoy/releases/download/v${VER}/ventoy-${VER}-linux.tar.gz"

tar -xzf "${TMP}/ventoy.tar.gz" -C "${TMP}"
SRC="${TMP}/ventoy-${VER}"

cp "${SRC}/boot/boot.img" "${OUT}/boot.img"
xz -dc "${SRC}/boot/core.img.xz" > "${OUT}/core.img"
xz -dc "${SRC}/ventoy/ventoy.disk.img.xz" > "${OUT}/ventoy.disk.img"
printf "%s" "${VER}" > "${OUT}/version"

rm -rf "${TMP}"
echo "[+] Ventoy v${VER} assets siap di ${OUT}"
