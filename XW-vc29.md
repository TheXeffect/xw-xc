# XW 1.1 · vc29

Dolphin 413bd3dad0c594edfba8c06d38d3836d4536f0ff with the 66 files in dolphin-official, verified against vc29.sha256. Includes gamepad key consumption and disabled top-screen menu. UpdateChecker.kt remains unchanged and looks for XW.apk on TheXeffect/xw-xc.

Build from Source/Android with bash gradlew :app:assembleXwiiRelease. This run reused the matching compiled ARM64 CMake outputs from the XC checkout, excluding the duplicate CMake configure and build tasks. All six packaged libraries matched. No other release variant was assembled.

com.xue.xwii 1.1 (29). Unsigned for Pepper. Passed ZIP integrity, alignment and metadata checks. No on-device validation. Deliver as a single ZIP.

Unsigned APK SHA-256 47344df321a04336fee655123abfe2fb05606c9523aef65244e1c5faeebda438
