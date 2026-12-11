# IG无水印 (ig-dl)

Android app that downloads Instagram reels/posts without watermark, using only on-device parsing — no login, no API key.

- Paste or share an Instagram link (or let clipboard auto-detection pick it up); the app tries several local parse channels in order and saves the media to the gallery album.
- Batch queue, duplicate detection (already-downloaded links prompt before re-downloading), built-in player, optional HTTP/SOCKS proxy setting for networks that cannot reach Instagram directly.
- Single-module Java, zero third-party libraries. Manual build pipeline (aapt2 → javac → d8 → zipalign → apksigner), no Gradle.

## Build

Requires a JDK and Android SDK build-tools 34 + android-34 platform. Paths at the top of `build.sh` point to a local toolchain layout — adjust `JDK`, `SDK`, and `ROOT` for your machine.

Launcher icons are generated, not committed:

```bash
python3 make_icon.py   # writes src/res/mipmap-*/ic_launcher*.png
./build.sh             # produces ig-dl.apk (debug-signed)
```

For personal use. Respect the platform's terms and creators' rights.
