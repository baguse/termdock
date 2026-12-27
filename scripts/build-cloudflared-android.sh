#!/usr/bin/env bash
set -euo pipefail

CLOUDFLARED_VERSION="${CLOUDFLARED_VERSION:-2025.4.0}"
NDK_DIR="${ANDROID_NDK_HOME:-$HOME/Library/Android/sdk/ndk/27.1.12297006}"
HOST_TAG="darwin-x86_64"
TOOLCHAIN="$NDK_DIR/toolchains/llvm/prebuilt/$HOST_TAG/bin"
SRC_DIR="/tmp/cloudflared-src"
OUT_BASE="$(cd "$(dirname "$0")/.." && pwd)/integrations/cloudflared/src/main/jniLibs"

if [ ! -d "$SRC_DIR/.git" ]; then
    git clone --depth 1 --branch "$CLOUDFLARED_VERSION" https://github.com/cloudflare/cloudflared.git "$SRC_DIR"
fi

build_abi() {
    local abi="$1"
    local goarch="$2"
    local cc="$3"
    local out_dir="$OUT_BASE/$abi"
    mkdir -p "$out_dir"
    echo "Building cloudflared ($CLOUDFLARED_VERSION) for $abi ($goarch)..."
    (
        cd "$SRC_DIR"
        GOOS=android \
        GOARCH="$goarch" \
        CGO_ENABLED=1 \
        CC="$TOOLCHAIN/$cc" \
        CGO_LDFLAGS="-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384" \
        go build -trimpath -ldflags="-s -w -X main.Version=$CLOUDFLARED_VERSION -extldflags=-Wl,-z,max-page-size=16384,-z,common-page-size=16384" -o "$out_dir/libcloudflared.so" ./cmd/cloudflared
    )
    ls -lh "$out_dir/libcloudflared.so"
}

build_abi "arm64-v8a" "arm64" "aarch64-linux-android29-clang"
build_abi "x86_64" "amd64" "x86_64-linux-android29-clang"
echo "Done."
