#!/usr/bin/env python3
"""Generate Pirogram launcher-icon PNGs from committed base64 payloads.

Why this exists: the rebrand was pushed through a text-only channel that
cannot carry binary PNGs, so the launcher/intro images (Navy Blue main icon, Thandle-colour alternates) are
committed as base64 text under pirogram/icons/ and decoded here at build
time by the generatePirogramIcons Gradle task (TMessagesProj/build.gradle),
which runs before resource processing via preBuild.

Stdlib only. Usage: generate_icons.py [repo_root]
repo_root defaults to the parent of this script's directory.
Idempotent: files already matching the payload are left untouched.
"""
import base64
import hashlib
import json
import os
import sys

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
ICONS_DIR = os.path.join(SCRIPT_DIR, "icons")
ALLOWED_PREFIXES = ("TMessagesProj/src/main/res/mipmap-",
                    "TMessagesProj/src/main/res/drawable-")
ALLOWED_SUFFIXES = (".png", "/intro_tg_plane.webp")


def main():
    root = os.path.abspath(sys.argv[1]) if len(sys.argv) > 1 else os.path.dirname(SCRIPT_DIR)
    with open(os.path.join(ICONS_DIR, "manifest.json"), encoding="utf-8") as f:
        manifest = json.load(f)

    written = skipped = 0
    for payload_name, entry in sorted(manifest.items()):
        with open(os.path.join(ICONS_DIR, payload_name), encoding="ascii") as f:
            data = base64.b64decode(f.read())
        digest = hashlib.sha256(data).hexdigest()
        if digest != entry["sha256"] or len(data) != entry["bytes"]:
            raise SystemExit(f"payload {payload_name} failed sha256/size check")
        for target in entry["targets"]:
            if not target.startswith(ALLOWED_PREFIXES) or not target.endswith(ALLOWED_SUFFIXES) or ".." in target.split("/"):
                raise SystemExit(f"refusing unexpected target path: {target}")
            dest = os.path.join(root, target)
            if os.path.exists(dest):
                with open(dest, "rb") as f:
                    if f.read() == data:
                        skipped += 1
                        continue
            os.makedirs(os.path.dirname(dest), exist_ok=True)
            with open(dest, "wb") as f:
                f.write(data)
            written += 1
    print(f"Pirogram icons: {written} written, {skipped} already up to date "
          f"({written + skipped} total)")


if __name__ == "__main__":
    main()
