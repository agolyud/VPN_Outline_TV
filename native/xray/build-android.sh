#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")"
repo_root="$(cd ../.. && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

# Keep the gomobile version in sync with libXray.
go build -o "$work/bin/" golang.org/x/mobile/cmd/gomobile golang.org/x/mobile/cmd/gobind
export PATH="$work/bin:$PATH"
# The Android network dependency uses Go linkname symbols.
gomobile bind -target=android -androidapi=24 -ldflags="-s -w -checklinkname=0" -o "$work/raw.aar" .

# The app supplies go.Seq and selects one Go library per Android process.
python3 - "$work/raw.aar" "$work/xraybridge.aar" <<'PY'
import io
import sys
import zipfile
from pathlib import Path

with zipfile.ZipFile(sys.argv[1]) as source, zipfile.ZipFile(
    sys.argv[2], "w", zipfile.ZIP_DEFLATED
) as output:
    for name in source.namelist():
        if name.startswith("jni/") and name.endswith("/libgojni.so"):
            output.writestr(name.replace("libgojni.so", "libxraybridge.so"), source.read(name))
        elif name == "classes.jar":
            filtered = io.BytesIO()
            with zipfile.ZipFile(io.BytesIO(source.read(name))) as original, zipfile.ZipFile(
                filtered, "w", zipfile.ZIP_DEFLATED
            ) as classes:
                for entry in original.namelist():
                    if not entry.startswith("go/"):
                        classes.writestr(entry, original.read(entry))
            output.writestr(name, filtered.getvalue())
        else:
            output.writestr(name, source.read(name))
    for notice in sorted(Path("licenses").glob("*.txt")):
        output.write(notice, f"assets/licenses/xray/{notice.name}")
PY
mv "$work/xraybridge.aar" "$repo_root/app/libs/xraybridge.aar"
