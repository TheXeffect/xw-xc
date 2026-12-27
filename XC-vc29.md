# XC 1.1 · vc29 handoff

Use Dolphin 413bd3dad0c594edfba8c06d38d3836d4536f0ff with its Android submodules. Verify this snapshot with sha256sum -c vc29.sha256 from the repository root. Copy dolphin-official/Source into the checkout, merging directories. All 66 files are from the supplied overlay, including launcher images. UpdateChecker.kt matches vc28.

Use Android SDK 37.0, NDK 30.0.15729638, CMake 3.31.5 and JDK 17. In Source/Android run bash gradlew :app:assembleXcubeRelease. Leave out signing properties. Pepper signs the resulting unsigned APK with the existing release key. This branch alone does not certify a successful build or device test.

Cloud verification: Kotlin and native compilation completed. Used the pinned ARM64 NDK with -g0 on temporary Ninja compile rules for disk space. Gradle assembled XcubeRelease with the completed native outputs, excluding duplicate CMake configure and build tasks. APK package com.xue.xcube 1.1 (29), unsigned, 16 KB ZIP alignment checked. No device tests. Deliver future downloads as one standard ZIP without numbered parts.
