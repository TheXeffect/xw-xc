Built with the help of AI. Tested on the AYN Thor only. Untested on other devices.
I'm still a rookie — this is my first time developing apps and building with AI. Please go easy on me.

# XW / XC

XW and XC are a split of the Dolphin emulator made for the AYN Thor handheld:

- **XW** — Wii and WiiWare games (package `com.xue.xwii`)
- **XC** — GameCube games (package `com.xue.xcube`)

Instead of one app for both systems, each console gets its own app with its
own data folder and settings, built around the Thor's dual screens: the game
runs on the top screen and a companion panel lives on the bottom screen.

This snapshot is public version **1.0** (internal build vc28, versionCode 28).
The APKs are attached to the 1.0 release on this repo.

## What's added on top of stock Dolphin

Base is stock Dolphin at HEAD `413bd3d`. The changed and added files are in
the `dolphin-official/` folder of this repo (overlay them onto a stock
checkout at that commit to rebuild); `BUILD_PLAN.md` has the full build
history.

- **Two separate apps** — XW (Wii/WiiWare) and XC (GameCube) flavors of the
  same tree, each with its own settings and per-app defaults.
- **Dual-screen companion panel** for the Thor's bottom screen.
- **A/B face-button fix** — on the Thor, the physical A button arrives as
  Button B, which stock Dolphin had bound to the emulation menu, so pressing
  A in a game popped the menu open. A/B labels are swapped at the input
  layer so A works as A in-game; the emulation menu moved to the controller
  Back button (long-press Back exits).
- **In-app update checker** — on launch, each app checks this repo's latest
  GitHub release; if a newer version is posted, it asks "there's an update,
  do you want to download?" and offers that flavor's APK.
- **Cheats master toggle** in Settings (no cheat codes are bundled).
- **Final defaults** — XC accent color purple, XW accent Special Edition
  White, UI sounds and menu music OFF, blurry library background.

## Not in this snapshot

The 10 launcher `ic_launcher.png` files (5 densities × 2 flavors) are not
included — the upload path used for this snapshot is text-only. The icons
are inside the release APKs.

No ROMs, BIOS files, games, or saves are in this repo.

## License

Dolphin is licensed under the GNU GPL v2+; this fork keeps the same license.
