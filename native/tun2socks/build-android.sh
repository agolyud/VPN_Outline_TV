#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"
repo_root="$(cd ../.. && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

# Use NDK r28+ for 16 KiB ELF alignment on arm64-v8a and x86_64.
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK directory}"
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/28.2.13676358}"

# This revision uses Outline SDK v0.0.2 and supports Shadowsocks prefixes.
git clone https://github.com/Jigsaw-Code/outline-go-tun2socks.git "$work/src"
cd "$work/src"
git checkout --detach dada2652ae2c6205f2daa3f88c805bbd6b28a713
go get golang.org/x/mobile/cmd/gomobile@v0.0.0-20261011034528-197770444867
go build -o ./bin/ golang.org/x/mobile/cmd/gomobile golang.org/x/mobile/cmd/gobind
export PATH="$PWD/bin:$PATH"
gomobile bind -target=android -androidapi=24 -ldflags="-s -w" \
    -o "$work/tun2socks.aar" ./outline/tun2socks ./outline/shadowsocks

# The app supplies go.Seq to select the native library for each process.
cd "$work"
unzip -p tun2socks.aar classes.jar > classes.jar
zip -qd classes.jar 'go/*'
zip -q tun2socks.aar classes.jar
mv tun2socks.aar "$repo_root/app/libs/tun2socks.aar"
