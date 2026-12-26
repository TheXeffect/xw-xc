## Stage 9.10 (versionCode 28, public versionName 1.0) — in-app GitHub update checker, both apps — BUILT AND DELIVERED 2026-12-25 (device test pending)

Ordered by Xue 2026-12-25 ~10:39 CST, minutes after he set the
standing rule: every build gets an in-app update check against
its GitHub repo BEFORE it is published there, added
automatically. Amendment the same day (~10:52 CST): the PUBLIC
version number starts fresh at 1.0 for the GitHub release line
(like WatermelonU's first public release) regardless of the
internal build count. Full record: logs/stage9-10-updatecheck.log;
build script stage9-10-build.sh; run log
logs/stage9-10-build-run.log.

WHAT SHIPPED
- versionName = "1.0" on BOTH flavors; versionCode 28. Going
  forward: public releases are 1.0, 1.1, 1.2... as versionName +
  GitHub release tag, while versionCode keeps incrementing
  (28, 29, ...) underneath so Android installs updates in place.
- New shared file utils/UpdateChecker.kt, hooked from
  MainActivity.onCreate (once per process). On library start it
  quietly GETs https://api.github.com/repos/TheXeffect/xw-xc/
  releases/latest (10 s timeouts, no UI while checking), parses
  the DOTTED version out of the tag ("v1.0" / "1.1" / "v1.2.1"),
  and compares it component-wise (zero-padded, 1.0 == 1.0.0)
  against the installed versionName. Strictly newer -> ONE
  Material prompt ("Update available" / "There's an update —
  do you want to download?" / Download | Later). Download opens
  the flavor's APK asset from the release (exact "XW.apk" /
  "XC.apk" name match, else first asset with the flavor prefix
  ending in .apk) via ACTION_VIEW. Later — or cancelling the
  prompt — stores the normalized version string in
  SharedPreferences "update_checker"/"dismissed_version"; that
  version never prompts again, a still-newer one may.
- Fail-silent everywhere: offline, repo missing (it does not
  exist yet — Xue still has to create it), no release, HTTP or
  JSON errors, unparsable tag, no matching asset -> the app
  behaves exactly as vc27. No spinners, no error dialogs.
- INTERNET permission was already declared; no manifest change,
  no new permissions. Everything else byte-for-byte the vc27
  behavior; libmain.so identical to v27 in both APKs.

DELIVERED 2026-12-25: ~/workspace/your_files/XW.apk
(15,697,949 B, sha256 39029c268ae6ef3f728df84f13c9c140a892ab8b7d4ddfb29c41c5a91a7fae55)
and ~/workspace/your_files/XC.apk (15,683,658 B, sha256
1907b30b49cb36a0600db2528e46327aefcc3a28da81488b2af7016938dc7c64).
Verified: badging (packages, versionCode 28, versionName "1.0",
labels, arm64-v8a only, INTERNET), apksigner peppermini cert
68f5c96e..., UpdateChecker class + endpoint + prefs strings
present in both flavors' dex. Build journey: the memory gate
held ~6 hours across three runs (two killed by runtime
restarts while gating); the final run was launched detached
(setsid), the gate passed once memory freed, and both flavors
built on attempt 1.

Device test owed: install vc28 over vc27; both apps must behave
exactly as vc27 — with no xw-xc repo in existence the checker
must stay completely silent (any prompt/spinner/error is a
bug). The prompt path itself can only be device-tested once
the repo and a v1.1 release exist.

## Stage 9.9 (versionCode 27) — in-game A-button fix, from Xue's v26 Thor test — BUILT AND DELIVERED 2026-12-25 (device test pending)

Xue's v26 test (2026-12-25 ~00:33 CST): both apps launch, no
more force-closing, games launch (Wii + GameCube), library
select works — but IN-GAME, pressing physical A pops the
exit/in-game menu on BOTH apps. Go confirmed 2026-12-25
~03:15 CST ("all my builds go"). Full trace:
logs/stage9-9-abutton.log.

ROOT CAUSE (traced in this tree; same mechanism as FG-2 fix 4,
logs/fg2-fix4.log): the in-game menu has exactly two triggers —
EmulationActivity.onBackPressed (KEYCODE_BACK) and the native
HotkeyScheduler firing HK_MENU ("Emulation Menu"). Physical A
on the Thor arrives as KEYCODE_BUTTON_B (proven by the v24/v25
panel experiment), and Dolphin's input stack binds by NAME:
BUTTON_B becomes the ciface input "Button B", which satisfies
the stored "Emulation Menu" hotkey expression — so every
in-game A press opened the menu (and also fed the game's B:
the bundled GCPad/Wiimote defaults bind A to `Button A`). Not
the bottom panel (EmulationActivity never routes keys to it)
and not a fork remap; mainline bundles no hotkey defaults, so
the firing expression lives in the on-device stored Hotkeys
config — asserted from the code (menu can ONLY open via Back
or HK_MENU), not observed on-device.

FIX (both apps, one shared change): ControllerInterface.
dispatchKeyEvent — the single choke point for all key input
reaching the native stack (EmulationActivity, mapping dialogs,
SettingsActivity) — now hands native a copy of the event with
KEYCODE_BUTTON_A / KEYCODE_BUTTON_B swapped
(withLabelTrueFaceButtons), so every name-based binding sees
each face button under its printed label: physical A = the
game's A and can no longer fire a `Button B` menu hotkey;
physical B = the game's B. The caller's event is unmodified
(unconsumed keys fall through with original keycodes), and
MainActivity never calls this method, so the v26 panel
behavior (physical A selects in the bottom panel, fresh-launch
auto-engage, DPAD_DOWN engages / DPAD_UP disengages) is
untouched. Code byte-identical to the FG-2 fix 4 port.
MENU'S INTENDED CONTROL after the fix: the controller's BACK
button (KEYCODE_BACK -> onBackPressed -> menu; long-press
Back still exits) — plus any hotkey the user deliberately
binds to "Emulation Menu" in Hotkey Settings.

DELIVERED 2026-12-25: ~/workspace/your_files/XW.apk
(15,689,757 B, sha256 55a646f8e8d59ba520a2900c5ad795aa2e8931e9928ae443fe93683a528849be)
and ~/workspace/your_files/XC.apk (15,679,562 B, sha256
0fbbd2c6c5364039dfaedc30e09cb7142a045ba8073245c667d618df0239df85).
Verified: badging (packages, versionCode 27, labels,
arm64-v8a only), apksigner peppermini cert 68f5c96e...,
libmain.so byte-identical to v26 (37857c16... — app-layer
only), withLabelTrueFaceButtons present in both flavors'
compiled ControllerInterface.class, resources still carry
"A = Select" and no "B = Select". Build: stage9-9-build.sh,
gated >= ~1.5 GB MemAvailable sustained (waited out the XD
vc23 / FG-2 fix 4 builds without disturbing them; xwii took
2 attempts after a mid-build memory spike).

Device test owed: install v27 over v26; in EACH app launch a
game and press physical A repeatedly in-game — no menu, A
works as the game's A; then open the in-game menu with the
controller's Back button; spot-check library panel A-select.

## Stage 9.8 HOTFIX (versionCode 26) — from Xue's v25 Thor test, 2026-12-24 — BUILT AND DELIVERED 2026-12-25 (device test pending)

Device results for v25: XC works; **XW force-closes instantly
on launch**, even after clearing XW's storage (fresh-data
launch, XW flavor only). Plus three XC findings folded into
the same build. Full audit + evidence: logs/stage9-8-hotfix.log.

1. XW LAUNCH CRASH — ROOT CAUSE UNPROVEN from the sandbox.
   Audited and CLEARED with evidence: delivered APKs hash-match
   the staged build outputs (no copy corruption); dex header
   checks (adler32 + SHA-1) pass on both dexes in both APKs;
   v24->v25 class structures identical per flavor (the XW/XC
   structural deltas are stable per-flavor R8 effects already
   in working v24); normalized bytecode diffs of all four
   changed classes show ONLY the intended 9.8 changes;
   AccentColors (Special Edition White path) is pure int
   arrays with no resource lookups; DirectoryInitialization is
   flavor-neutral apart from paths XC safely no-ops; flavor
   res/manifest diffs are benign Stage 3 branding; APK content
   diff is only the expected Wii-only assets. No Thor/logcat
   is reachable from the sandbox, so the crash is not
   reproducible here. CORRECTIVE CHANGE: v26 is a full CLEAN
   rebuild (app/build wiped, zero incremental state from the
   OOM-interrupted 9.8 lineage). If XW v26 still closes on the
   Thor, the next step is ONE logcat capture (AndroidRuntime
   FATAL EXCEPTION) before any further change - no more
   guess-shipping.
2. A/B PANEL SWAP (bottom control only, both apps): Xue
   verified his pad is standard (physical A is A, physical B
   is B), yet in v25 physical A does nothing and physical B
   selects. Combined with v24 (activate branch BUTTON_B:
   physical A selected, physical B inert), the only consistent
   mapping is physical A -> KEYCODE_BUTTON_B, physical B ->
   KEYCODE_BUTTON_A (swapped in this input path). v26 routes
   KEYCODE_BUTTON_B to activateFocus(); KEYCODE_BUTTON_A has
   no branch and is inert while engaged. DPAD_CENTER / ENTER /
   NUMPAD_ENTER still activate. "A = Select" pill unchanged
   (now physically accurate). Stock outside bottom control.
   This supersedes his earlier "just leave it" (based on
   believing the pad itself was swapped; he verified it is not).
3. INITIAL D-PAD FOCUS (both apps): in v25 the D-pad did
   nothing on first launch until L1/R1 was pressed. Root
   cause found in code: nothing anywhere requested focus for
   the top screen (grep-confirmed), and on the Thor the top
   screen has NO focusable list at all - Stage 6 hides the
   grid when a presentation display exists, leaving a hero
   showcase; the panel's controller focus is the only D-pad
   surface, and it only engaged via L1/R1/tap. Fix: on a fresh
   launch MainActivity auto-engages bottom control silently
   (new DualScreenPanel.engageBottomControl) once the
   companion is up - focus starts on the selected game, else
   the background game, else the first cover (same rule as
   L1/R1 cycling). A user hand-back cancels the pending
   auto-engage so refreshes never re-grab control.
   Single-screen devices (no presentation): the top grid's
   first cover gets real view focus instead
   (PlatformGamesFragment.focusFirstGame).
4. D-PAD HANDOFF (both apps): DPAD_DOWN while bottom control
   is disengaged engages the panel (MainActivity dispatch,
   notify = toast) - on the Thor there is no top list whose
   "bottom row" could be detected, so Down is the flow-in
   gesture (closest reliable equivalent, as briefed).
   DPAD_UP at the panel's top edge (focus in the cover grid's
   first row, or on the menu row with an empty library)
   disengages back to the top screen via the previously
   unreachable onBottomControlChanged(false) path. L1/R1
   engagement unchanged; A = Select and the single pill
   unchanged; silence migration intact.
5. Build: versionCode 25 -> 26 both flavors, peppermini,
   arm64-v8a only, libmain.so unchanged (app-layer only).
   DELIVERED 2026-12-25: ~/workspace/your_files/XW.apk
   (15,689,757 B, sha256 575db73b5bdbd3b6d857e475defd68c460b49b37cd9aedd2532b585a3c2df4da)
   and ~/workspace/your_files/XC.apk (15,679,562 B, sha256
   e057251b7fa9145fba34c7f13e48f6ace234d3555f98eb7cdf221837c7bafb50).
   Verified post-delivery: badging (packages, versionCode 26,
   labels, arm64-v8a only), apksigner peppermini cert
   68f5c96e..., libmain.so byte-identical to v25
   (37857c16...), resources contain "A = Select" and no
   "B = Select", dex headers pass, xStage98Applied migration
   + v26 log markers present in both dexes. The build itself
   took ~10.5 hours wall-clock on a memory-starved box shared
   with sibling builds: the daemon was killed mid-R8 three
   times (once by a 768 MB heap experiment — reverted; twice
   by external OOM during sibling spikes) and twice by
   service restarts; a gated retry driver landed XW in
   attempt 3 and a same-pipeline XC-only run finished XC.
   Full saga: logs/stage9-8-hotfix.log Part 4.

## Stage 9.8 fix list (from Xue's v24 Thor test, 2026-12-24) — versionCode 25, BUILT AND DELIVERED 2026-12-24 (see delivery section below)

1. A = SELECT in bottom control mode: Xue's v24 test came back
   the OPPOSITE of the 9.7 spec - with bottom control engaged,
   A selected and B did nothing. A now routes to
   activateFocus() (same as tap / DPAD_CENTER) and is fully
   consumed by the panel; ENTER / NUMPAD_ENTER route to the
   same activation (audit below). Both apps (mirror rule).
2. B DELETED from bottom control: no branch, no role, no
   panel action; silently consumed by the host while bottom
   control is active, stock outside it.
3. HINT PILL: the "B = Select" pill is DELETED outright (not
   relabeled, not hidden). One pill remains: "A = Select", in
   the 9.7 right pill's spot (top-right under the R1 label,
   same badge style/size). "A = Close" string deleted; engage
   toast now reads "...A selects".
4. AUDIT (why 9.7's B never fired): the dispatch path and the
   handler provably work (D-pad / L1 / R1 reach
   handleBottomControlKey; the B branch was gated identically
   to DPAD_CENTER's). But under v24 code a KEYCODE_BUTTON_A
   press was provably inert (no branch + host swallow), yet A
   visibly selected - so the Thor's face buttons do NOT arrive
   at MainActivity under their standard BUTTON_A/B keycodes;
   A acted through a "confirm" keycode the panel treats as
   activate (DPAD_CENTER, or ENTER's default click past the
   swallow). Same device form as the 9.2/9.3 L2/R2 keycodes
   never reaching the library activity. Exact substitute
   keycodes honestly unknown without a logcat; 9.8 therefore
   routes ALL standard confirm keycodes to activateFocus()
   and logs every key routed while bottom control is engaged
   under [BottomControlKey], so ONE logcat capture during the
   v25 test settles it. Full audit: logs/stage9-8.log.
5. ONE-TIME SILENCE MIGRATION: 9.7's zero volume defaults only
   applied to fresh installs; Xue's install kept its stored
   9.5-era volumes and the UI sounds (move AND confirm) still
   played. New applyStage98FirstRunUpdates() (guarded by the
   xStage98Applied shared preference, the Stage 4 mechanism -
   runs exactly once) forces MAIN_UI_SOUND_VOLUME and
   MAIN_MENU_MUSIC_VOLUME to 0 at LAYER_BASE on upgrade.
   Coverage verified: AudioTrack exists ONLY in UiSounds.kt
   and every UI sound funnels through the single play() that
   reads MAIN_UI_SOUND_VOLUME (early-return at 0); MenuMusic
   reads MAIN_MENU_MUSIC_VOLUME - no UI sound bypasses the
   two settings. Sliders/pack work normally afterwards and
   are never forced again.
6. Everything else from 9.7 unchanged: accent defaults (XC
   purple, XW Special Edition White), blurred background.

## STAGE 9.8 — BUILT AND DELIVERED 2026-12-24 (device test pending)
Both flavors rebuilt, versionCode 24 -> 25, delivered to
~/workspace/your_files/XW.apk (15,689,757 B, sha256
d95a42570a399d949b3cc624c8b25c6838f20f4c3a72eba4b938b7daaf2bceb8) and
~/workspace/your_files/XC.apk (15,679,562 B, sha256
c886f1ac81843b5b77fd0d87ed4bdb2821c43feea562d47c2d23f6c638663afc).
Signing: Gradle emitted unsigned APKs; zipaligned + apksigner-signed
(build-tools 37.0.0) with the same peppermini keystore as Stages
1-9.7; apksigner verify OK, signer cert SHA-256 68f5c96e...
identical, so they install as in-place updates over v24. aapt2
badging confirms packages com.xue.xwii / com.xue.xcube +
versionCode 25 + labels XW / XC + arm64-v8a only. libmain.so in
both APKs is byte-identical to the Stage 9.7 mainline lib (sha256
37857c16...): no native changes, NO frame-gen content, no cheat
codes bundled. Both APKs' packaged resources contain "A = Select"
and contain NO "B = Select" / "A = Close". Full run:
logs/stage9-8.log (Gradle logs: stage9-8-gradle-xwii.log,
stage9-8-gradle-xcube.log).

Build note: attempt 1's X-Wii Gradle daemon was OOM-killed at
lintVital when a concurrent Flycast/XD build started mid-run;
attempt 2 then sat ~1 hour at the memory gate through a
sustained host-level memory crunch (shared cell; this VM's own
processes were ~1.8 GB of 8 GB) and was killed at gate check
59 before its bounded gate could fall through into a starved
build; attempt 3 (unbounded >= 3 GB gate) passed the gate at
18:31 UTC and built cleanly: X-Wii BUILD SUCCESSFUL, X-Cube
BUILD SUCCESSFUL (--offline, --max-workers=1, .gradle-home-9.2).

Test priorities: (1) L1/R1 to engage bottom control, A
selects/launches covers and clicks focused buttons, both
apps; (2) only ONE hint pill - "A = Select" top-right under
the R1 label, no B pill anywhere; engage toast "...A
selects"; (3) B does nothing while bottom control is
engaged; (4) FIRST launch after updating forces both volumes
to 0 (existing install goes silent; migration runs once -
sliders still work afterwards and stay where they're set);
(5) if A still misfires, grab ONE adb logcat filtered on
[BottomControlKey] BEFORE any more changes - it names the
exact keycodes the Thor sends for A and B.

## Stage 9.7 fix list (from Xue's v23 Thor test, 2026-12-24) — versionCode 24, BUILT AND DELIVERED 2026-12-24 (see delivery section below)

1. B = SELECT in bottom control mode: in v23 NO face button
   selected while bottom control was engaged (B handed focus
   back, X/Y did nothing, A closed the game on top). B now
   activates the focused cover/button (activateFocus(), same
   as tap / DPAD_CENTER). Both apps (mirror rule).
2. A = CLOSE: keep A's tested v23 behavior (Xue is fine with
   it); do NOT reintroduce A activating/launching from the
   bottom panel (Stage 9.6 fix stands). No A code change.
3. HINT ICONS on the bottom screen: two SMALL badge pills,
   "B = Select" top-left right below the "L1 = Prev Game"
   label, "A = Close" top-right right below "Next Game = R1",
   same size/style as the corner labels. Xue: small only.
4. PER-APP DEFAULT ACCENT (final build): X-Wii defaults to
   Special Edition White; X-Cube defaults to GameCube Purple.
   Defaults only (AccentColors.defaultIndex(), per-flavor) -
   all presets stay in the picker; stored picks never reset.
5. SOUND DEFAULTS OFF (final build): Sound Effects Volume
   and Menu Music Volume defaults both 0 ("leave it off, all
   of it"). IntSetting defaults only; sliders/pack stay in
   Settings; stored user volumes untouched. Playback code
   (the v23 loudness fix) NOT touched.
6. BACKGROUND: leave the blurred hero background exactly
   as-is.

## Stage 9.6 fix list (from Xue's v22 Thor test, 2026-12-24) — versionCode 23, BUILT AND DELIVERED 2026-12-24 (see delivery section below)

1. A BUTTON: pressing A controls/affects the top screen — Xue does
   NOT want that (reported 2026-12-24 ~06:31 CST; Xue first said B,
   then corrected himself: it's A, ~06:32 CST). A must not control
   the top screen. Both apps (mirror rule).
2. SOUND PACK TOO LOUD: the Stage 9.5 pack's base level is too loud —
   at 15% volume Xue said "still loud", and even 5% (the slider's
   lowest step) is loud. Xue (2026-12-24 ~06:39 CST): make it so the
   sounds don't go that loud — "nobody's going to like it where it's
   at right now". Lower the pack's master/base level so the slider
   range is usable and max isn't blasting. Also verify the Sound
   Effects Volume slider actually scales library playback and the
   Settings picker preview (possible non-applying bug). Both apps.

## Stage 9.5 fix list (from Xue's v21 Thor test, 2026-12-24 ~05:45-06:02 CST) — versionCode 22

GO given by Xue 2026-12-24 ~06:02 CST. Both apps (mirror rule):

1. VOLUME CONTROLS in Settings: (a) a volume slider for the UI sound
   effects, (b) a volume slider for the background/menu music. Both
   apps. The sounds may be too loud at full volume.
2. NEW SOUND PACK, again: replace the Stage 9.4 synthesized pack with a
   new, improved set of original synthesized sounds. Hard requirement
   from Xue: the MOVE sound and the SELECT/CONFIRM sound must be
   clearly DIFFERENT from each other — moving is one distinct sound,
   selecting is another, never the same or near-same. Keep the separate
   Move and Confirm Settings pickers with the new pack + Off. (The
   game-select/confirm sound should keep the magic-sparkle character
   Xue asked for in the v20 test, but as a fresh take, not a copy of
   the 9.4 Magic Sparkle.)
3. Nothing else changes. v21 verdicts carried: Exit button works,
   black accent liked, Special Edition White is fine (it sits at the
   top of the accent list; Xue initially missed it there — NOT a bug,
   do not move it).

Constraints (same as 9.4): mainline tree ONLY (dolphin-official), NO
frame-gen content, NO cheat codes bundled, peppermini signer,
arm64-v8a only, versionCode 22, deliverables overwrite
~/workspace/your_files/XW.apk and ~/workspace/your_files/XC.apk,
one flavor at a time, --max-workers=1, private Gradle home
~/workspace/dolphin-split/.gradle-home-9.2, log logs/stage9-5.log,
Stage 9.5 delivery section at the top of this file, verify
size/sha256/badging/arm64/signer before reporting.

# X-Wii / X-Cube — split Dolphin build plan (v2, updated 2026-12-22 ~9:45pm CST)

## STAGE 9.7 — BUILT AND DELIVERED 2026-12-24 (device test pending)
Both flavors rebuilt, versionCode 23 -> 24, delivered to
~/workspace/your_files/XW.apk (15,689,757 B, sha256
dd0104e7f7c6be128e0d73978d53954b2331efdee3bbbeb748234c8d61f9a11a) and
~/workspace/your_files/XC.apk (15,679,562 B, sha256
0918c54e36e6f20e43fc1bd444fc0121efa147464d47cd66f5fd855a0b3985a8).
Signing: Gradle emitted unsigned APKs; zipaligned + apksigner-signed
(build-tools 37.0.0) with the same peppermini keystore as Stages
1-9.6; apksigner verify OK, signer cert SHA-256 68f5c96e...
identical, so they install as in-place updates over v23. aapt2
badging confirms packages com.xue.xwii / com.xue.xcube +
versionCode 24 + labels XW / XC + arm64-v8a only. libmain.so in
both APKs is byte-identical to the Stage 9.6 mainline lib (sha256
37857c16...): no native changes, NO frame-gen content, no cheat
codes bundled. Both APKs' packaged resources contain the new
"B = Select" / "A = Close" strings. Full run: logs/stage9-7.log
(Gradle logs: stage9-7-gradle-xwii.log, stage9-7-gradle-xcube.log).
All 6 items from the "Stage 9.7 fix list" above are implemented
at code level; runtime behavior awaits Xue's Thor test.

Per-item results:
1. B = SELECT (both apps, ui/dualscreen/DualScreenPanel.kt):
   the KEYCODE_BUTTON_B branch of handleBottomControlKey now
   calls activateFocus() - the same path as tap / DPAD_CENTER
   (cover: select, press again to launch; button: confirm
   sound + performClick). B's old focus-return is REMOVED
   with exitBottomControl() itself (its only caller), so
   bottom control now ends only when the panel stops (host
   destroyed); touch is unaffected, and outside bottom
   control (top-screen library, in-game) B is stock. The
   engage toast now reads "Controlling the bottom screen -
   B selects".
2. A = CLOSE: no code change - the Stage 9.6 routing stands
   (A swallowed while bottom control is active, stock
   elsewhere).
3. HINT PILLS (both apps, DualScreenPanel + strings.xml):
   new strings companion_hint_select "B = Select" /
   companion_hint_close "A = Close", rendered as TextViews
   built EXACTLY like the L1/R1 corner labels (10sp bold
   white on bg_switch_badge, 8/3dp padding - same height as
   a corner label, width wraps the text) and placed directly
   beneath them: left pill at TOP|START, top margin = 6dp +
   measured L1-label height + 4dp gap; right pill mirrored
   at TOP|END under the R1 label. Shown with the companion
   browser, same as the corner labels.
4. DEFAULT ACCENT (both apps, utils/AccentColors.kt):
   defaultIndex() is per-flavor - X-Cube returns PURPLE (1),
   X-Wii returns SPECIAL_WHITE (6). It feeds only the Stage 4
   first-run migration, so this shapes FRESH installs; stored
   picks are never overwritten, and all 8 presets stay in
   the picker/cycler in both apps. (The shared
   MAIN_ACCENT_COLOR enum default stays 6; the migration
   writes the flavor value at first directory init.)
5. SOUND DEFAULTS OFF (both apps, IntSetting.kt):
   MAIN_UI_SOUND_VOLUME default 100 -> 0, MAIN_MENU_MUSIC_
   VOLUME default 60 -> 0. Defaults only - nothing else
   writes these keys, so existing installs keep their saved
   volumes; sliders and the sound pack remain in Settings.
   UiSounds/MenuMusic playback code untouched (v23 gains
   intact).
6. BACKGROUND: untouched - blurred hero art as v23.

Build note: the run waited ~17 min on a >= 3 GB memory gate;
the memory was held by two IDLE Gradle daemons from finished
builds (fg0 tree ~3.1 GB, default home ~0.9 GB), stopped with
gradlew --stop per the Stage 9.3 precedent - no active build
was interrupted. X-Wii BUILD SUCCESSFUL in 12m 17s, X-Cube
in 6m 11s (--offline, --max-workers=1, .gradle-home-9.2).

Test priorities: (1) L1/R1 to engage bottom control, B
selects/launches covers and clicks focused buttons, both
apps; (2) hint pills small, directly under the L1/R1 corner
labels; (3) A still never activates from the bottom panel;
(4) B no longer returns focus to the top - bottom control
stays until a game launches or the app exits; (5) defaults
items (4/5) are FRESH-INSTALL only - verify with a data
clear or fresh install: XC starts purple, XW starts Special
Edition White, both volumes start at 0.

## STAGE 9.6 — BUILT AND DELIVERED 2026-12-24 (device test pending)
Both flavors rebuilt, versionCode 22 -> 23, delivered to
~/workspace/your_files/XW.apk (15,689,757 B, sha256
ee663e0d458acd9b1060e12d2e2a98de3d2d2375e7a0b1d7cc41944c101acc73) and
~/workspace/your_files/XC.apk (15,675,466 B, sha256
e92fae331dcd65537eaaeacb53b6750fdbab8f60f91bcdde542051665e7979f1;
both the same byte size as v22 by coincidence, hashes differ).
Signing: Gradle emitted unsigned APKs; zipaligned + apksigner-signed
(build-tools 37.0.0) with the same peppermini keystore as Stages
1-9.5; apksigner verify OK, signer cert SHA-256 68f5c96e...
identical, so they install as in-place updates over v22. aapt2
badging confirms packages com.xue.xwii / com.xue.xcube +
versionCode 23 + labels XW / XC + arm64-v8a only. libmain.so in
both APKs is byte-identical to the Stage 9.5 mainline lib (sha256
37857c16...): no native changes, NO frame-gen content, no cheat
codes bundled. Full run: logs/stage9-6.log (Gradle logs:
stage9-6-gradle-xwii.log, stage9-6-gradle-xcube.log). Both items
from the "Stage 9.6 fix list" above are implemented at code level;
runtime behavior awaits Xue's Thor test.

Per-item results:
1. A BUTTON (both apps, ui/dualscreen/DualScreenPanel.kt): the
   mechanism was the companion's bottom-control key handler -
   while bottom control is engaged (any L1/R1 cycle press
   engages it), MainActivity routes gamepad keys to
   handleBottomControlKey, where KEYCODE_BUTTON_A called
   activateFocus(). On a focused cover that selects the game
   (top hero jumps to it) and, on a second press, LAUNCHES it
   on the top screen; on a focused button it clicks it - and
   the companion's Settings / Add Games buttons open on the TOP
   display. So A, pressed from the companion side, drove the
   top screen. FIX: KEYCODE_BUTTON_A is removed from the
   handler; A now falls through and MainActivity swallows it
   while bottom control is active (isGamepadKey), so it does
   nothing in that mode and can't reach the top screen behind
   the panel. Covers/buttons activate by touch (tap /
   tap-again-to-play) or DPAD_CENTER, which keeps its activate
   role; B still hands focus back, after which A behaves stock
   on the top screen. In-game A was never routed to the panel
   (EmulationActivity forwards nothing) and is untouched, as is
   the X-Wii touchpad tap (a touch path, not the A button).
2. SOUND PACK LEVEL (both apps, utils/UiSounds.kt):
   verification first - play() is the ONLY playback path for UI
   sounds (no other AudioTrack use outside UiSounds/MenuMusic),
   so library navigation and any Settings-side audition share
   it, and the slider value was already read fresh on every
   play (Settings writes LAYER_BASE_OR_CURRENT, play() reads
   LAYER_ACTIVE - no mismatch, no stale cache). The slider was
   NOT disconnected; the defect was scaling: it fed
   setVolume() linearly over hot synthesis peaks (0.65-0.8 FS),
   and perceived loudness is roughly logarithmic, so 15%
   (-16 dB) and even 5% (-26 dB) stayed plainly loud - exactly
   Xue's report. FIX, at that single point in play(): a
   MASTER_GAIN of 0.5 under the whole pack plus a squared
   perceptual taper on the slider. Playback gains now:
   100% -> 0.50 (was 1.0), 50% -> 0.125 (was 0.5),
   15% -> ~0.011 (was 0.15), 5% -> ~0.0013 (was 0.05). The
   Stage 9.5 sounds themselves - synthesis, ids, pickers,
   balance between sounds - are unchanged, as is the separate
   Menu Music volume.
3. Nothing else changed.

## STAGE 9.5 — BUILT AND DELIVERED 2026-12-24 ~06:26 CST (device test pending)
Both flavors rebuilt, versionCode 21 -> 22, delivered to
~/workspace/your_files/XW.apk (15,689,757 B, sha256
6a56237ff59119d8fcfbcdf8a1b3666d153d550b8a79094407179bb94e71e9e9) and
~/workspace/your_files/XC.apk (15,675,466 B, sha256
4bdc921d0ce24fa268f9c40069745d899b53baaffcc553d89cd9ec866332a7d0;
same byte size as v21 by coincidence, hash differs). Signing:
Gradle emitted unsigned APKs; zipaligned + apksigner-signed
(build-tools 37.0.0) with the same peppermini keystore as Stages
1-9.4; apksigner verify OK (v2+v3), signer cert SHA-256
68f5c96e... identical, so they install as in-place updates over
v21. aapt2 badging confirms packages com.xue.xwii / com.xue.xcube
+ versionCode 22 + labels XW / XC + arm64-v8a only. libmain.so in
both APKs is byte-identical to the Stage 9.4 mainline lib (sha256
37857c16...): no native changes, NO frame-gen content, no cheat
codes bundled. resources.arsc of both APKs contains the new
strings ("Stardust Twinkle", "Pebble Tap", "Sound Effects
Volume", "Menu Music Volume") and no old pack names ("Magic
Sparkle", "Crystal Tap", "Harp Gliss"). Full run:
logs/stage9-5.log (Gradle logs: stage9-5-gradle-xwii.log,
stage9-5-gradle-xcube.log). Both items from the "Stage 9.5 fix
list" above are implemented at code level; runtime behavior
awaits Xue's Thor test.

Per-item results:
1. VOLUME CONTROLS (both apps, Settings -> Interface):
   IntSetting.MAIN_UI_SOUND_VOLUME ("UiSoundVolume", 0-100%,
   default 100) and MAIN_MENU_MUSIC_VOLUME ("MenuMusicVolume",
   0-100%, default 60 - preserves the 0.6f MenuMusic hard-coded
   before, so existing installs sound unchanged until the slider
   moves). IntSliderSettings (step 5) sit with the sound pickers
   and the menu-music picker respectively. UiSounds scales each
   play via AudioTrack.setVolume (0% = silent); MenuMusic takes
   its volume from the setting at start and re-applies it when
   start() is called while already playing, so slider changes
   land when the library returns to the foreground.
2. NEW SOUND PACK (utils/UiSounds.kt rewritten): all 7 Stage 9.4
   sounds deleted. Two families that never blur together -
   NAVIGATION (short, dry, low, percussive): Pebble Tap (tiny
   stone click + fast low ping, 60 ms; move default), Bamboo
   Tick (woody pitch-drop "tok"), Soft Thump (muted low bump,
   soft attack), Leaf Rustle (darkening filtered noise, no
   tone). CONFIRM (bright, melodic, rewarding): Stardust Twinkle
   (confirm default - a FRESH magic sparkle: rising sine
   glissando 900 -> 2600 Hz with vibrato plus six scattered tiny
   high bells over a C6 anchor; NOT the 9.4 rising-arpeggio
   Magic Sparkle), Aurora Chime (E6 + B6 bells with detuned
   twins beating slowly), Twinkle Cascade (three bright bells
   stepping down G6 -> E6 -> C6). Move vs confirm are maximally
   different in character, as Xue required. Sound ids unchanged
   (0-7, 0 = Off), so stored 9.3/9.4 picker values select the
   new pack's sound with that id; separate Move / Confirm
   pickers kept with the new names.
3. Nothing else changed (v21 verdicts carried: Exit button
   works, black accent liked, Special Edition White untouched at
   the top of the accent list).

## STAGE 9.4 — BUILT AND DELIVERED 2026-12-24 ~05:35 CST (device test pending)
Both flavors rebuilt, versionCode 20 -> 21, delivered to
~/workspace/your_files/XW.apk (15,685,661 B, sha256
c6d4942e059b3067a5aadd81e85fede611c68b933eaff5d796b7c3e06b67d180) and
~/workspace/your_files/XC.apk (15,675,466 B, sha256
96e22d4f6a65714c08b89d43578aa393bab444bc9bb199661bc50a475e090eab).
Signing: Gradle emitted unsigned APKs; zipaligned + apksigner-signed
(build-tools 37.0.0) with the same peppermini keystore as Stages 1-9.3;
apksigner verify OK (v2+v3), signer cert SHA-256 68f5c96e... identical,
so they install as in-place updates over v20. aapt2 badging confirms
packages com.xue.xwii / com.xue.xcube + versionCode 21 + labels XW / XC +
arm64-v8a only. libmain.so in XW.apk is byte-identical to the Stage 9.3
mainline lib (sha256 37857c16...): no native changes, NO frame-gen
content, no cheat codes bundled. resources.arsc of both APKs contains
the new strings ("Bottom Screen Sleep", "Magic Sparkle", "L1 = Prev
Game", "Next Game = R1") and no "L2 = Prev Game". Full run:
logs/stage9-4.log (Gradle logs: stage9-4-gradle-xwii.log,
stage9-4-gradle-xcube.log). All 8 items from the "Stage 9.4 fix list"
below are implemented at code level; runtime behavior awaits Xue's
Thor test.

Per-item results:
1. Top-screen L/R corner badges DELETED (views + strings + the
   MainActivity visibility/inset code), and the L/R control-switching
   action REMOVED entirely: enterBottomControl() is gone, MainActivity's
   L1-enter branch is gone, R1 no longer exits bottom control in the
   panel key handler (B still hands focus back). Bottom-screen
   controller focus is now engaged only by cycling itself, so the
   highlight shows where an L1/R1 press landed.
2. Library cycling moved to L1 (prev) / R1 (next), digital keycodes:
   MainActivity.dispatchKeyEvent routes KEYCODE_BUTTON_L1/R1 into
   cycleGameSelection() before the bottom-control branch (identical
   behavior in both focus states; the panel handler mirrors it). The
   Stage 9.2 L2/R2 keycode branch, the Stage 9.3 [L2R2Cycle] logging,
   and the whole trigger-axis path (handleTriggerAxes, armed flags,
   thresholds) are REMOVED. Bottom corner labels now read
   "L1 = Prev Game" / "Next Game = R1"; the control toast says B
   returns to the top.
3. Hero Art Blur option REMOVED: Blur entry + value 1 dropped from
   heroArtMode arrays (Hide keeps value 2 so stored picks keep
   meaning; a stored 1 falls back to Show), the blur branch deleted
   from PlatformGamesFragment.applyHeroArtMode() (the Show branch
   still clears any render effect a 9.3 Blur pick left on the cover),
   hero_art_blur string removed. Picker now offers Show / Hide only.
4. NEW UI SOUND PACK (utils/UiSounds.kt rewritten): all 7 Stage 9.3
   sounds deleted. New fully-synthesized pack, designed to sound like
   objects/magic instead of test tones: 1 Magic Sparkle (rising bell
   arpeggio C6-E6-G6-C7 with inharmonic bell partials + a tremolo
   shimmer tail - the confirm/select sound), 2 Star Chime (two glassy
   bells), 3 Crystal Tap (short glass tap - move default), 4 Wood
   Knock (pitch-drop thump), 5 Bubble Pop (upward pitch bubble),
   6 Feather Whoosh (filtered noise), 7 Harp Gliss (descending bell
   cascade), 0 Off. Separate Move / Confirm pickers kept with the new
   names. New defaults: move = Crystal Tap (3), confirm = Magic
   Sparkle (1). NOTE: a picker value stored by Stage 9.3 now selects
   the new pack's sound with that id (1 -> Magic Sparkle, 6 -> Feather
   Whoosh) - always a valid sound.
5. Top screen hero restacked (fragment_grid.xml): title block at the
   TOP of the top screen, centered (title + subtitle centered), cover
   BELOW it, centered, sized to the leftover height (weight 1) instead
   of the full hero height - a little smaller, and title/cover can
   never overlap. Hero background (-56dp) and scrim untouched.
6. Enable Cheats button REMOVED from the bottom in-game panel (both
   apps): X-Wii bottom row is now [Bottom Screen Sleep | Home |
   Accent]; X-Cube system row is [State Slot | Bottom Screen Sleep].
   The master toggle itself was ALREADY in Settings -> Config ->
   General (upstream SwitchSetting for MAIN_ENABLE_CHEATS, verified in
   SettingsFragmentPresenter.kt) and keeps working there, so the
   standing removal rule needed no new Settings code. In its place:
   "Bottom Screen Sleep" - the panel content swaps for a full-screen
   black view inside the still-showing window (apps can't power a
   secondary display off; on the Thor's OLED black is effectively
   off, and the window never drops so there's no app-drawer failure
   mode). Touching the bottom screen rebuilds the panel (wake).
7. BLACK accent preset added: AccentColors.BLACK = 7, appended at the
   END of the preset arrays (accent 0xFF000000, dim 0xFF212121) and of
   the Settings picker, so stored indices keep meaning; the panel's
   accent switcher cycles it too. While black is active, panel/button
   text stays WHITE (restingTextColor returns white for every preset
   except Special Edition White). Black's drawn outline uses the dim
   charcoal so it doesn't vanish on dark surfaces.
8. EXIT button added to the bottom in-game panel (both apps), at the
   bottom of the main row's right column (X-Wii: Pause / Settings /
   Recenter Pointer / Exit; X-Cube: Pause / Settings / Swap Disc /
   Exit). One tap calls NativeLibrary.StopEmulation() - the same exit
   path as the emulation menu's Exit item; the activity finishes
   itself.

Test priorities: (1) L1/R1 cycling in the library, both apps;
(2) Bottom Screen Sleep - bottom screen goes black, touch wakes it;
(3) Exit button leaves the game in one tap; (4) black accent -
buttons black, text white; (5) confirm sound = Magic Sparkle
(Settings -> Interface -> Move/Confirm Sound pickers); (6) hero -
title at top centered, cover smaller and centered below it;
(7) Hero Art picker shows only Show / Hide; (8) Enable Cheats still
present in Settings -> Config -> General.

## STAGE 9.3 — BUILT AND DELIVERED 2026-12-24 ~04:20 CST (device test pending)
Both flavors rebuilt, versionCode 19 -> 20, delivered to
~/workspace/your_files/XW.apk (15,685,661 B, sha256
6be55ee4fd06380a8777394ddc253da5da75cf685eb11d58a5760e90fa66d960) and
~/workspace/your_files/XC.apk (15,675,466 B, sha256
90c2f3da7b292b41d88cd2aff8f9bc706845ec28d784fde5dd733d045203b99b).
Signing: Gradle emitted unsigned APKs; zipaligned + apksigner-signed
(build-tools 37.0.0) with the same peppermini keystore as Stages 1-9.2;
apksigner verify OK, signer cert SHA-256 68f5c96e... identical, so they
install as in-place updates over v19. aapt2 badging confirms packages
com.xue.xwii / com.xue.xcube + versionCode 20 + labels XW / XC +
arm64-v8a only. Packaged-content checks: drawable/ic_home_house in
XW.apk, drawable/ic_panel_emblem in XC.apk, bg_switch_badge in both;
XW's Thor Classic.ini still carries the Stage 9 ZL=`Button L1` /
ZR=`Button R1` bindings; libmain.so sha256 37857c16... in BOTH APKs =
the Stage 9 mainline native lib, so no FG-0/FG-1 content and no native
changes. No cheat codes bundled. Full run: logs/stage9-3.log (Gradle
logs: stage9-3-gradle-xwii.log, stage9-3-gradle-xwii2.log,
stage9-3-gradle-xcube.log). All 14 items from "Next-stage items from
Xue's v19 Thor test" below are implemented at code level; runtime
behavior awaits Xue's Thor test.

Per-item results:
1. L2/R2 cycling fix (both apps): v19 only listened for
   KEYCODE_BUTTON_L2/R2 in dispatchKeyEvent + the panel handler, and
   on the Thor the presses evidently never arrived there as keycodes
   in the library activity (Stage 8/9 DID prove the triggers emit
   L2/R2 keycodes in the EMULATION activity - different window).
   9.3 keeps the keycode path and ADDS a trigger-axis path:
   MainActivity.onGenericMotionEvent reads AXIS_LTRIGGER/AXIS_RTRIGGER
   and AXIS_BRAKE/AXIS_GAS (max of each pair), press threshold 0.5,
   re-arm at 0.25 (one squeeze = one step), active whether or not
   bottom control is on, routed into the same cycleGameSelection().
   Every path logs under [L2R2Cycle] - L1/L2/R1/R2 key DOWNs in
   dispatchKeyEvent, axis press/re-arm, the panel key handler, and
   cycleGameSelection's own entry/exit reasons + result - so if
   cycling still fails, ONE adb logcat capture settles what the Thor
   sends. Navigation only, wraps, no launch (unchanged semantics).
2. Top corner badges are single-line "L = Bottom screen" /
   "R = Top screen" again (switch_badge_left/right strings). The
   bottom screen's small L2/R2 corner labels stay as built in 9.2.
3. Fresh-install defaults (settings-model defaults only - the value
   used when the INI key is absent, so existing installs' saved
   settings are NEVER stomped): MAIN_GFX_BACKEND default "Vulkan",
   GFX_EFB_SCALE 2 (2x), GFX_SHADER_COMPILATION_MODE 2 (Hybrid
   Ubershaders), GFX_WAIT_FOR_SHADERS_BEFORE_STARTING true,
   MAIN_CPU_THREAD (Dual Core) already defaulted true upstream.
4. Default accent = Special Edition White, both apps:
   MAIN_ACCENT_COLOR default 6 + AccentColors.defaultIndex() returns
   SPECIAL_WHITE in both flavors (fresh installs; existing installs
   keep the index they already stored).
5. Special Edition White highlight = LIGHT red: new
   AccentColors.getHighlightColor()/getHighlightDim() (Material Red
   400 #EF5350 / Red 300 #E57373 for the white preset; the accent /
   dim accent for the flat presets). Applied to the focused pill
   fill (white text now), the bottom browser's focus-frame stroke,
   and the selected cover's tint.
6+7+8. UI sounds: new utils/UiSounds.kt - seven ORIGINAL synthesized
   sounds (Blip, Tick, Pop, Sweep, Chime, Ding + Off), generated
   sample-by-sample from sine waves at play time; nothing recorded,
   no audio files bundled. Played via a throwaway MODE_STATIC
   AudioTrack (sonification attributes on API 26+, legacy stream
   constructor below; minSdk is 24), released via a main-looper
   Handler; failures are caught + logged [UiSounds], never crash.
   Wiring: move sound on DualScreenPanel.moveFocus (only when focus
   actually changes), cycleGameSelection, and the top grid's
   onGameFocused; confirm sound on cover tap/A-press
   (onBrowserGameClicked), focused-button activation, and the top
   grid's click-to-launch (GameAdapter.onClick). Settings ->
   Interface gains "Move Sound" and "Confirm Sound" pickers (shared
   list, Off first). Defaults: Move = Blip, Confirm = Ding.
9. Hero Art setting (Settings -> Interface: Show / Blur / Hide):
   Hide makes the top hero's cover + background + scrim INVISIBLE
   (title stays) so the library wallpaper shows fully; Blur adds a
   strong (36f) RenderEffect blur to the cover on top of the
   background's existing 24f blur; Show = as before. Applied at the
   end of every updateHero() and re-applied in onResume via the
   remembered last hero game, so it takes effect returning from
   Settings without moving the selection. (fragment_grid.xml: the
   scrim view got @+id/hero_scrim.)
10. Accent list reordered: Special Edition White FIRST, then Blue,
    Purple, Red, Green, Orange, Pink; values reordered to
    [6,0,1,2,3,4,5] so stored indices keep their meaning.
11. X-Wii Home icon centered: the control is no longer a Button -
    a FrameLayout wearing the shared pill background (same weight-2
    slot, same margins/height, pressHome() unchanged) with the
    ic_home_house glyph as an ImageView child at Gravity.CENTER,
    30dp. The v19 left-shift came from the compound drawable being
    laid out with the button's (empty) text from the start edge.
    Panel mode never registers the Home control in focusButtonRows,
    so the type change is safe.
12. Theme restyles the whole bottom screen: new
    themedButtonBackground() gives companion AND panel buttons the
    accent-dim pill fill (badge geometry kept; Special Edition
    White keeps its own white pill); setPillColor()'s stand-apart
    groups take the darker dim shade in both modes (9.2 did panel
    only); the companion scrim is tinted a deep shade (x0.22) of
    the accent dim at the same 0xB3 alpha. This supersedes the
    9.1/9.2 "companion keeps the literal black badge" design, per
    Xue's v19 test. (Companion content is rebuilt in place on
    accent change since 9.2, so the new look applies live.)
13. Hint line at the very bottom of the bottom screen: the browser
    hint is now added AFTER the Settings / Add Games row in the
    browser branch, and below the menu row in the no-browser branch
    too. Still centered (9.1).
14. Top tab removed entirely: the TabLayout is deleted from
    activity_main.xml (the empty AppBarLayout stays as the inset
    anchor - binding.appbarMain is referenced by MainActivity and
    LibraryWallpaper), its setupWithViewPager + tab listener are
    removed from MainActivity, and LibraryWallpaper's
    tabsPlatforms line is gone. No tab bar, nothing focusable or
    selectable at the top; the single-page pager and game list work
    exactly as before (verified: no tabsPlatforms references remain
    in the source).

Build notes: FG-1's idle Gradle daemon was stopped first (it held
~3 GB; Stage 9.2 OOM'd in that situation). One flavor per
invocation, --max-workers=1, daemon heap -Xmx1024m, private Gradle
home .gradle-home-9.2: X-Wii BUILD SUCCESSFUL in 13m 45s, X-Cube in
6m 36s; X-Wii then rebuilt incrementally in 5m after a UiSounds
hardening pass (API-24/25-safe AudioTrack construction +
deterministic track release). No TLS issues.

Test priorities for Xue: (1) L2/R2 cycling in the library, BOTH
apps - if it still doesn't move, grab one adb logcat and search
[L2R2Cycle] BEFORE any more changes; (2) top tab gone entirely -
nothing to navigate to at the top; (3) X-Wii in-game Home house
dead center; (4) Special Edition White is the default on fresh
installs and its highlight reads LIGHT red; existing installs keep
their saved accent - pick Special Edition White in Settings to test
items 4/5/12; (5) theme change restyles the whole bottom screen;
(6) move/confirm sounds play and the two Settings pickers change
them; (7) Hero Art Blur/Hide vs the library wallpaper; (8) hint
line sits at the very bottom of the bottom screen; (9) the baked
defaults (item 3) only apply to fresh installs - his existing
settings are untouched by design.

## Stage 9 fix list (from Xue's Stage 8 device test, 2026-12-23 late)
1. Remove the title at the very top of the main screen — the "XW" / "Nintendo Wii" title text in XW and the "XC" / "Nintendo GameCube" title text in XC. Just delete it. Xue's reason: he wants to post/share this on GitHub. Applies to BOTH apps (Xue confirmed XC too, 2026-12-23, and repeated it while testing XC). NOTE: in Stage 8 the top screen still has the "folder" page — moving right on the top screen shows a BLANK area (an empty page/slot is still in the pager). Remove that blank page/slot entirely so there is nothing to move right to.
2. BUG (Stage 8 item 9, confirmed on BOTH XW and XC): tapping Settings kicks the TOP screen out to the regular Android home screen — the main display loses the app when Settings opens on the bottom display, AND the game won't show up again on the top screen afterward. Fix the launch so the top screen stays in the app (or revert to opening Settings on top if the dual-display launch can't keep the main activity alive).
3. Remove the Refresh (refresh library) button from the bottom companion screen.
4. In-game bottom panel layout: Home button in the CENTER (bottom center), with Accent on one side and Enable Cheats on the other (left/right) — NOT Home on the left as Stage 8 built it.
5. Controller profile buttons (Pointer+Nunchuk, Sideways, Classic, Pointer only): make their color a little bit DARKER than the rest of the panel so they stand apart — Xue's reason: so it's more visible/noticeable that that's how you change the controller.
6. Trigger fix (Xue, Stage 8 device test): L2/R2 work but L1/R1 do nothing, and he wants the trigger functions MOVED: ZL from L2 → L1, ZR from R2 → R1. I.e. bind ZL = Button L1, ZR = Button R1 in the Thor profiles (a move, not an addition — this supersedes the Stage 8 item-10 L2/R2-only binding).
7. Bottom-screen menu: pin it to the BOTTOM edge of the bottom screen instead of the top — on the dual-screen Thor he wants to reach DOWN, not up. Applies to BOTH apps (Xue confirmed for XW too — the Settings button and the rest of the bottom-screen menu sit at the bottom).
8. Bottom screen background: use the top screen's hero art (the selected game's hero background) as the bottom screen's background too. BOTH apps (Xue: "same thing with the Wii").
9. Hero up MORE on the top screen — as close as possible to the top-left / top-right corner badges (the L/R screen-switch badges); move it right up near where those sit. (Stage 8 had raised it to −36dp/−30dp; not high enough.) BOTH apps.
10. Bottom screen logo: remove the "XC" logo on the bottom screen and replace it with a DIFFERENT icon (replacement not chosen yet — Xue: "we've gotta figure out a solution"). Named for XC; check whether XW's bottom logo gets the same treatment.
11. BUG: on the bottom screen, tapping Aspect Ratio (XC quick toggle) makes its text get CUT OFF — the value reads "Stretch to the…" and the rest is hidden; the label doesn't fit its button. Auto-size/shrink the text like the Stage 8 accent-button fix, or widen the button.

## STAGE 9.1 — BUILT AND DELIVERED 2026-12-24 ~01:25 CST (device test pending)
Both flavors rebuilt, versionCode 17 -> 18, delivered to
~/workspace/your_files/X-Wii.apk (15,718,541 B, sha256
7687d9fc3769e6e4c5fa91090b8a8d2d9100725ed14e040cfec3a8e220c57ef7) and
~/workspace/your_files/X-Cube.apk (15,708,346 B, sha256
0416c2b6fb57b0449904cda24ff36ed3cc5fec396448ea51ede623c1eb8d382d).
Signing: Gradle emitted unsigned APKs; zipaligned + apksigner-signed
with the same peppermini keystore as Stages 1-9; apksigner verify OK
(v2+v3), signer cert SHA-256 68f5c96e... identical, so they install as
updates over v17. aapt2 badging confirms packages + versionCode 18 +
application-labels XW / XC + arm64-v8a only. Packaged-content checks:
drawable/ic_home_house present in X-Wii.apk, drawable/ic_panel_emblem
in X-Cube.apk, bg_switch_badge in both; X-Wii's Thor Classic.ini still
carries the Stage 9 L1/R1 bindings. Full run: logs/stage9-1.log.
Runtime behavior of everything below awaits Xue's Thor test.

STANDING RULES recorded by Xue during this stage (apply to ALL
future stages):
- Companion removals move to Settings: anything removed from the
  bottom companion screen gets added under Settings and left in
  the Settings menu. Features move, they don't disappear.
- Mirror principle: whatever setup X-Wii has for Settings and the
  bottom screen, X-Cube matches it wherever a Cube equivalent
  exists (Wii-only features have no equivalent and stay Wii-only).
- Build labeling: every emulation build description (README /
  GitHub / release notes) carries this exact block:
  "Built with the help of AI. Tested on the AYN Thor only.
  Untested on other devices.
  I'm still a rookie — this is my first time developing apps, and
  my first time building anything with AI. Please go easy on me."
  (No README or release notes were touched in this stage - the
  deliverables are the APKs and this plan - so the block is
  recorded here for the first surface that needs it.)

PER-ITEM RESULTS:
- ITEM 1 (Settings launch REVERT, both apps): DONE. Xue's Stage 9
  device test: tap Settings -> delay, Settings eventually appears
  on the bottom display, and the TOP display still loses the app.
  DualScreenPanel.launchSettings() is back to the plain
  main-display launch (companion host callback, else
  SettingsActivity.launch), and SettingsActivity.launchOnDisplay
  is DELETED so the bottom-display path cannot be re-entered.
  Settings now opens on the top screen from both bottom-screen
  Settings buttons, exactly like the top screen's own entries.
  CHECK FIRST on device: top screen must stay in the app/game.
- ITEM 2 (Import Wii Save -> Settings, X-Wii only): DONE. The
  companion button is removed (shared companion code; X-Cube
  never had a Wii-save use for it). Settings' top level gains an
  "Import Wii Save" RunRunnable (X-Wii only, global settings
  only, disabled during emulation like the old library-only
  button): it opens the same system file picker the Settings
  file pickers use, the result goes through the .bin extension
  check in the new
  SettingsActivityResultLaunchers.requestWiiSaveFile, and then
  runs utils/WiiSaveImporter - MainPresenter.importWiiSave's
  body moved verbatim into that shared helper; MainPresenter now
  delegates to it, so the library menu path and the Settings
  entry run literally the same import code (progress dialog,
  overwrite prompt, native import, result message).
- ITEM 3 (Refresh Library -> Settings, BOTH apps): DONE, per the
  standing rule above (Stage 9 removed the companion Refresh
  button). Settings' top level gains a "Refresh Library"
  RunRunnable calling GameFileCacheManager.startRescan() - the
  exact call the companion button reached through MainPresenter's
  menu_refresh handler; that handler's other half,
  setRefreshing(true), was only the library's own spinner UI and
  has no Settings-side equivalent. A "Library refresh started"
  toast confirms the tap.
- ITEM 4 (covers a little bigger, both apps): DONE. Card art
  124x174 -> 140x196 dp, title width 136 -> 152 dp (13sp
  unchanged), browser span divisor 148 -> 164 (~164dp columns).
  Bottom-pinned menu layout and focus navigation unchanged in
  structure.
- ITEM 5 (two-down navigation buffer, both apps): DONE.
  moveFocus: the first down-press on the cover grid's bottom row
  is absorbed (focus stays on the cover; an internal
  gridDownBufferArmed flag is set), the second CONSECUTIVE
  down-press drops into the Add Games / Settings / Accent row.
  Sideways or up movement, entering bottom control, and library
  refreshes disarm the buffer. Deliberately asymmetric: UP from
  the menu row back into the grid is unchanged - one press,
  landing on the grid's bottom row - because the overshoot Xue
  hit only happens scrolling down. Touch navigation untouched.
- ITEM 6 (hint text centered, both apps): DONE. The companion's
  browser hint line ("Tap a cover to show it up top...") now has
  gravity CENTER; it was the only off-center line (the no-browser
  hint was already centered). Nothing else about the line changed.
- ITEM 7 (badge/pill restyle, both apps, companion + in-game
  panel): DONE. Every button built by makeButton - the single
  Button factory for the companion action row (Add Games /
  Settings / Accent) and the whole in-game panel (Pause,
  Settings, Swap Disc / Recenter Pointer, main-row buttons,
  layout/profile buttons, quick toggles, system row, Enable
  Cheats, Home, Accent) - now uses the LITERAL
  R.drawable.bg_switch_badge as its resting background: the same
  drawable as the top screen's "L = Bottom screen" /
  "R = Top screen" corner badges (translucent-black #B3000000
  fill, 16dp corners, 1dp #66FFFFFF stroke), with bold white
  text labels (text kept, no icons-only change; auto-size text
  untouched). State variants keep the badge geometry via
  pillBackground(): controller focus = full-accent fill; the
  stand-apart groups (next item) = darker fill. The touchpad and
  emblem boxes are not buttons and keep their outlinedBox style.
- ITEM 8 (stand-apart darker groups): DONE. X-Wii's four
  controller-profile buttons and X-Cube's Widescreen Hack /
  Aspect Ratio / Show FPS toggles get badgeFillDark (#E6000000 -
  the badge's translucent black at higher opacity; same pill,
  visibly darker). This supersedes Stage 9's darkened-accent
  fill for the profile buttons (the base style is the badge
  now); the unused darken() helper was removed. Auto-size text
  on the XC toggles is untouched.
- ITEM 9 (Home glyph, X-Wii only): DONE. The panel's Home
  button shows an ORIGINAL vector house glyph
  (res/drawable/ic_home_house.xml, drawn for this app) left of
  its "Home" label: white house fill, gray outline (#6E6E6E),
  and a gray copy of the shape offset +1.2 units below as a
  shadow edge - the raised 3D Wii-menu look Xue asked for. No
  Nintendo asset is used or bundled. pressHome() behavior
  unchanged. X-Cube's panel has no Home button (verified: one
  creation site, in X-Wii's cheats row), so X-Cube gets no
  glyph - no Cube equivalent exists.
- ITEM 10 (NEW accent preset "Special Edition White", both
  apps): DONE. AccentColors gains index 6 (ACCENTS #FFFFFF,
  ACCENTS_DIM #BDBDBD light gray) alongside the existing six -
  none replaced. Pickable everywhere the accent is: the
  Settings -> Config -> Interface picker (accentColorEntries /
  Values extended, name "Special Edition White") and the
  bottom-screen Accent buttons (ACCENT_NAME_IDS extended;
  cycleAccent cycles by array size). Gray-outline/3D rendering:
  AccentColors.getAccentOutline() returns the gray edge
  (#6E6E6E) for this preset and the accent itself otherwise;
  it drives the cover focus-frame stroke and the touchpad /
  emblem outlinedBox stroke. The focused pill button renders
  white fill + gray stroke + dark text (#212121) - white text
  on a white pill would be unreadable. Flat accent consumers
  (emblem tint, touchpad label, selected-cover dim background,
  LibraryWallpaper's accent shapes) take the white / light-gray
  values directly. Live application works like the other
  presets: refreshAccent rebuilds the bottom screens in place.
- ITEM 11 (mirror audit): DONE, nothing to align. The companion
  and the panel are one shared code path for both flavors; the
  Settings additions sit in the shared top-level list. Remaining
  flavor differences are platform-inherent (X-Wii touchpad /
  layout row / Home vs X-Cube emblem box / quick rows - no
  cross equivalent) plus the two sanctioned Wii-only items
  (Import Wii Save, Home glyph). Refresh Library and every
  style item apply to both apps identically.
- CANCELLED (not built): the bottom-button size bump Xue asked
  for and then cancelled mid-stage. It was never implemented;
  button sizes are exactly Stage 9's.
- FG-0 not included; no cheat codes bundled; package IDs and
  labels unchanged.

## STAGE 9 — BUILT AND DELIVERED 2026-12-24 ~00:46 CST (device test pending)
Both flavors rebuilt, versionCode 16 -> 17, delivered to
~/workspace/your_files/X-Wii.apk (15,718,485 B, sha256 fc841ada…) and
~/workspace/your_files/X-Cube.apk (15,704,250 B, sha256 0c6c3b00…).
Signing: Gradle emitted unsigned APKs; zipaligned + apksigner-signed
with the same peppermini keystore as Stages 1-8; apksigner verify OK
(v2+v3), signer cert SHA-256 68f5c96e… identical, so they install as
updates. aapt2 badging confirms packages + versionCode 17 +
application-labels XW / XC + arm64-v8a only. Full run: logs/stage9.log.
Runtime behavior of everything below awaits Xue's Thor test.
- ITEM 1 (top title + blank folder page): the branding bar (the
  "XW"/"Nintendo Wii" and "XC"/"Nintendo GameCube" lockup) is REMOVED
  from activity_main.xml; MainActivity's title re-tints and
  LibraryWallpaper's bar call went with it. The blank right-hand page
  was X-Wii's WiiWare tab (the "folder" page): the pager now uses a
  new AppVariant.getPagerPlatformTabs() - X-Wii pages through [WII]
  only, X-Cube [GAMECUBE] as before. Game filtering is untouched
  (WiiWare stays an allowed platform), but WiiWare titles will not
  LIST until the page is restored (one line in AppVariant).
- ITEM 2 (Settings kicks top screen to home): root cause found -
  Stage 8 launched Settings into the caller's task with only
  setLaunchDisplayId; a task lives on one display, so the launch
  dragged the whole host task (library / running game) onto the
  bottom display, leaving the top display task-less. Fix:
  launchOnDisplay now adds FLAG_ACTIVITY_NEW_TASK |
  FLAG_ACTIVITY_MULTIPLE_TASK, giving Settings its OWN task on the
  bottom display; the host task never moves. UNVERIFIED on device -
  check FIRST (library + in-game, both apps). If the Thor still
  loses the top screen, the documented fallback is reverting
  DualScreenPanel.launchSettings() to the main-display launch.
- ITEM 3: Refresh removed from the companion. Remaining companion
  library action: Import Wii Save (plus Add Games / Settings /
  Accent in the main row).
- ITEM 4: X-Wii panel bottom row is now [Enable Cheats(1) |
  Home(2) | Accent(1)] - Home in the CENTER, still the widest.
  (X-Cube's panel has no Home button; unchanged.)
- ITEM 5: the four controller profile buttons (Pointer+Nunchuk,
  Sideways, Classic, Pointer only) now use a darkened shade of the
  dim accent (RGB x 0.65) so the switcher stands out as a group.
- ITEM 6: Thor Classic.ini - ZL = `Button L1`, ZR = `Button R1`,
  and the paired digital trigger clicks moved with them
  (Triggers/L = `Button L1`, Triggers/R = `Button R1`); analog
  trigger axes stay on Axis 17+/18+ (bumpers have no analog axis).
  Bundled asset updated AND force-copied over the installed profile
  once via the new xStage9Applied one-time update. Verified inside
  the delivered X-Wii.apk. X-Cube's GCPad Thor Gamepad already had
  its triggers on L1/R1. (Shake on L2 / Sideways Toggle on R2 in the
  other Thor profiles were NOT moved - not part of this item.)
- ITEM 7: companion menu pinned to the BOTTOM edge of the bottom
  screen: cover browser on top, then action rows, then the Add
  Games / Settings / Accent row at the very bottom. Controller
  focus navigation re-geometried to match (grid above the buttons;
  entering control starts on the main menu row). Both apps (shared
  companion code).
- ITEM 8: companion background = the top screen's hero art for the
  selected game (same CustomArt background / launcher background /
  game chain as PlatformGamesFragment, same 24f blur, #B3000000
  scrim like the top hero). Follows tap selection, controller-focus
  movement, and refreshes (selected > current > most-played >
  first). Library companion only - the in-game panel keeps its
  black background.
- ITEM 9: hero higher - hero_background margins -36dp -> -56dp,
  title translationY -30dp -> -46dp; with the branding bar gone
  (item 1) the hero also starts ~48dp higher on the screen. Cover
  art untouched.
- ITEM 10: XC emblem replaced. buildEmblemBox no longer shows the
  splash logo or the "XC" text; instead a new ORIGINAL vector
  drawable, ic_panel_emblem - two concentric rings with a center
  dot (a plain "orbit" mark), white linework tinted with the live
  accent color, 84dp. No letters, no Nintendo art. X-Wii checked:
  its panel center is the touchpad (text only) and the companion
  has had no logo since Stage 6 - no equivalent existed to treat.
- ITEM 11: Aspect Ratio clipping fixed with the Stage 8 autosize
  treatment, applied to ALL X-Cube quick/system toggles
  (Widescreen, Aspect Ratio, Show FPS, Resolution, Anisotropy,
  State Slot) plus the shared Cheats button - every "Name: Value"
  label now shrinks to fit instead of clipping.
- REGRESSION CHECKS: packaged X-Wii.apk contains the corrected Thor
  Classic.ini, all 4 Thor Wiimote profiles + Thor Gamepad profiles,
  and all 17 per-game UserGameSettings INIs; X-Cube.apk contains
  drawable/ic_panel_emblem and its GCPad Thor Gamepad profile.
  FG-0 not included; no cheat codes bundled.

## STAGE 8 — BUILT AND DELIVERED 2026-12-23 ~23:34 CST (device test pending)
Both flavors rebuilt, versionCode 15 -> 16, delivered to
~/workspace/your_files/X-Wii.apk (15,718,485 B, sha256 e32f75b3…) and
~/workspace/your_files/X-Cube.apk (15,704,194 B, sha256 fbbd4f83…).
Signing: Gradle emitted unsigned APKs; zipaligned + apksigner-signed
with the same peppermini keystore as Stages 1-7; apksigner verify OK
(v2+v3), signer cert SHA-256 68f5c96e… identical, so they install as
updates. aapt2 badging confirms packages + versionCode 16 +
application-labels XW / XC + arm64-v8a only. Full run: logs/stage8.log.
Runtime behavior of everything below awaits Xue's Thor test.
- ITEM 1 (dead toolbar space): the empty MaterialToolbar is REMOVED
  from activity_main.xml (its menu has lived on the companion since
  Stage 6); MainActivity's toolbar wiring is gone and its options-menu
  overrides are inert. The top screen uses the full area.
- ITEMS 5/8 (clipped top-left text / build number): the text was the
  toolbar SUBTITLE carrying the version string - gone with the
  toolbar; setVersionString() is now a deliberate no-op, so the build
  string shows nowhere in the library. The other clipping spot -
  "Accent: GameCube Purple" in the fixed-size accent buttons - is
  fixed with auto-sizing text on both accent buttons, plus item 11's
  roomier placement.
- ITEM 4 (switch indicator): centered hint line replaced by two BIG
  corner badges overlaid on the top screen: top-LEFT "L = Bottom
  screen", top-RIGHT "R = Top screen" (bold 15sp on a dark pill,
  status-bar inset applied), shown only with a second display.
- ITEMS 2/3 (covers bigger): card art 100x140 -> 124x174, title
  112dp/11sp -> 136dp/13sp, browser columns ~124dp -> ~148dp.
- ITEM 6 (hero higher): hero background margins -20dp -> -36dp,
  title block translationY -16dp -> -30dp. Cover art untouched.
- ITEM 7 (live wallpaper): LibraryWallpaper + AnimatedWallpaperView.
  Built-in effect (original, drawn in code: slow accent-tinted soft
  shapes on near-black) shows by default; Settings -> Interface ->
  "Library Wallpaper" picks a user GIF/WebP/MP4/WebM (copied into
  the user dir like menu music) that replaces it; "Clear Library
  Wallpaper" returns to the effect. Library chrome goes transparent
  while attached. NO Nintendo art/assets anywhere.
- ITEM 9 (Settings on bottom screen): both bottom-screen Settings
  buttons launch SettingsActivity onto the presentation display via
  ActivityOptions.setLaunchDisplayId (SettingsActivity
  .launchOnDisplay), falling back to the old main-display launch if
  refused. Top-screen Settings entries unchanged. ON-DEVICE
  BEHAVIOR UNVERIFIED - first thing to check in the test.
- ITEM 10 (Classic remap): Thor Classic.ini ZL = `Button L2` only,
  ZR = `Button R2` only, in the bundled asset AND force-copied over
  the installed profile once via the new xStage8Applied one-time
  update (installBundledUserContent never overwrites, and Stage 5's
  refresh already ran on Xue's Thor).
- ITEM 11 (Home button): X-Wii panel bottom row is now
  [Home (weight 2) | Enable Cheats (1) | Accent (1)] - Home is wider
  than the other two, and the accent control moved down from the
  header as asked. Home pulses the emulated Wii Remote HOME via
  InputOverrider (touchpad's channel).
- ITEM 12 (X-Cube covers, PRIORITY): the shared cover pipeline's
  failure mode was fixed app-layer: inner fetches no longer return
  the no_banner placeholder AS the cover (it got cached as the real
  cover), every failure is logged with game id + URL under
  [GameCoverFetcher], and the final fallback is the game's own
  embedded banner (GameFile.getBanner) - a game should never be
  fully blank now. If any cover still fails on device, the logcat
  lines name the exact source that failed; capture via adb before
  more blind changes (standing rule).
- ITEM 13: Open File removed from the companion; Add Games kept.
  Remaining companion actions: Refresh, Import Wii Save.
- ITEMS 14/15: X-Cube panel - Reset button removed from the system
  row; VSync toggle removed from quick row 2.
- ITEM 16 (Arcade GP camera check): NOT FIXED - investigated, no
  app-layer fix exists. Nothing in the Stage 6/7 diffs touches
  Triforce, the AM baseboard, EXI/SI devices, or per-game config
  for these titles (X-Cube ships no UserGameSettings INIs), the
  games still list and launch (regular GC games run fine), and the
  camera check is answered inside the core's AM baseboard
  emulation - emulated-console behavior the repo AGENTS.md bars
  changing. Next step is the standing one: adb logcat capture on
  the Thor while booting Arcade GP, before any further changes.
- ITEM 17 (Back/freeze killed bottom screen): DualScreenPanel now
  self-heals - a dismiss listener logs the event and a 2s watchdog
  re-shows the presentation whenever it is gone while the host is
  alive and the panel was never stopped; stop() disarms it first,
  so game exit / teardown never resurrects it.
- ITEM 18 (rename): display names only - app_name_suffixed,
  app_name and brand_title are now "XW" (Wii) and "XC" (GameCube);
  package IDs com.xue.xwii / com.xue.xcube unchanged, so installs
  stay in-place updates and saves/settings carry over.
- REGRESSION CHECKS: packaged X-Wii.apk contains the corrected
  Thor Classic.ini, all 4 Thor Wiimote profiles + Thor Gamepad
  profile and all 17 per-game UserGameSettings INIs; X-Cube.apk
  resources contain the new badge + wallpaper strings. Per-game
  profiles, loadProfile switching, screenshot MediaStore publish,
  menu-music picker, cheats toggle, X-Cube quick toggles that
  remain, and state slots code paths untouched by this stage's
  diff. FG-0 not included; no cheat codes bundled.

## STAGE 3 — APPROVED AND STARTED 2026-12-23 ~14:38 CST
Xue said "Can you start building it?" Scope = everything agreed 2026-12-23:
splash rebrand, OLED true-black default theme, menu music (user-supplied
file), per-game auto controller profiles for his 17 Wii games, Steam
Deck-style library UI + custom artwork, and the dual-screen bottom panel
(both apps, themed, FPS + controller switching + settings + shortcuts;
X-Cube adds disc-swap). Build order: quick config/theme/splash wins first,
then music, then library UI, dual-screen last (most experimental). Log to
logs/stage3.log; update this file's status honestly as slices land.

## STAGE 7 — BUILT AND DELIVERED 2026-12-23 ~18:43 CST (device test pending)
Both flavors rebuilt, versionCode 14 -> 15, delivered to
~/workspace/your_files/X-Wii.apk (15,706,141 B, sha256 46bc326f…) and
~/workspace/your_files/X-Cube.apk (15,695,946 B, sha256 990419dd…).
Signing: Gradle emitted unsigned APKs; zipaligned + apksigner-signed
with the same peppermini keystore as Stages 1-6; apksigner verify OK
(v2+v3), signer cert SHA-256 68f5c96e… identical, so they install as
updates. aapt2 badging confirms packages + versionCode 15 +
arm64-v8a only. Full run: logs/stage7.log. Runtime behavior of
everything below awaits Xue's Thor test.
- COMPANION REMOVALS (items 1/5/6/18/19): About, Import NAND Backup,
  Online System Update, Netplay, Grid Options, Install WAD and Load
  Wii System Menu are gone from the bottom companion (both apps).
  Remaining: Add Games, Settings, Refresh, Open File, Import Wii
  Save - plus the new accent switcher (below).
- BIGGER COVERS (items 2/16): card art 76x106 -> 100x140, title
  wider, browser columns ~124dp (3-5 across instead of ~5-6).
- SYNC FIX (items 3/17, priority): three root causes addressed.
  (a) Controller focus movement on the bottom screen never told the
  top screen anything - moving the highlight now reports the exact
  GameFile (identity, not position) and the top showcase follows
  live. (b) The fragment's showGames() reset the hero to the most
  recently played game on every refresh, overwriting Xue's pick -
  the fragment now records the explicit selection by path and
  re-shows it. (c) Pager/list drift - see pager lock.
- PAGER LOCK (item 7): in dual-screen showcase mode the ViewPager
  consumes all touches, so the top screen can't swipe to the other
  tab behind the showcase; tab taps still switch pages and the
  bottom browser follows the tab as before.
- SWITCH INDICATOR (item 4 + steers): a LABELED line under the top
  branding bar reads "L → Bottom | R → Top" (not icon-only), shown
  only when a second display exists.
- TOUCHPAD WIDER (item 8): X-Wii panel center column weight
  1.6 -> 2.0, side columns 1.0 -> 0.9. Height mechanism untouched.
- PANEL HEADER (item 9): pepper mark + app name removed from the
  in-game panel header (both apps). The top library title STAYS
  (items 14/15/20) - see accent.
- HERO SHIFT (item 21 + steer refinement): the hero BACKGROUND
  renders higher (-20dp top/bottom margins) and the title block
  sits higher (-16dp translationY). The cover art itself did not
  move.
- ACCENT (items 10-15/20): (a) the top library title now actually
  follows the picker - root cause of it staying blue was timing:
  the old re-tint ran before Dolphin.ini was loaded on cold start;
  it now also runs when directory init completes, and instantly
  when the bottom switcher is used. (b) Quick switcher ON the
  bottom screen: an "Accent: <name>" button on the companion and a
  chip in the panel header, cycling the six presets through the
  same persisted MAIN_ACCENT_COLOR setting. (c) LIVE APPLY: the
  panel/companion rebuild in place when the persisted accent
  changes (refreshAccent, called on host resume and by the
  switcher), and the host re-tints the title the same moment.
  Documented exception: the wider Material3 theme remains a
  compile-time overlay (separate Interface Theme setting) and
  still only changes with the app - it never followed the accent.
- REGRESSION CHECKS: packaged X-Wii.apk still contains the Stage 5
  Classic trigger remap, the 4 Thor profiles and all 17 per-game
  UserGameSettings INIs; per-game profiles, loadProfile switching,
  screenshot MediaStore publish, Settings/companion lifetime,
  menu-music picker, cheats toggle, X-Cube quick toggles/fillers,
  state slots and Reset code paths untouched.

## STAGE 6 — BUILT AND DELIVERED 2026-12-23 ~17:47 CST (device test pending)
Both flavors rebuilt, versionCode 13 -> 14, delivered to
~/workspace/your_files/X-Wii.apk (15,706,197 B, sha256 83cd2f16…) and
~/workspace/your_files/X-Cube.apk (15,696,002 B, sha256 673ee3bd…).
Signing: Gradle emitted unsigned APKs; zipaligned + apksigner-signed
with the same peppermini keystore as Stages 1-5; apksigner verify OK
(v2+v3), signer cert SHA-256 68f5c96e… identical, so they install as
updates. aapt2 badging confirms packages + versionCode 14 +
arm64-v8a only. Full run: logs/stage6.log. Runtime behavior of
everything below awaits Xue's Thor test.
- COMPANION CLEANUP (item 1): the title lockup + Pepper logo block is
  removed from the companion layout entirely (not hidden); buttons
  and the cover browser expand into the space. (Pepper mark stays in
  the in-game panel header; top-screen branding bar untouched.)
- MENU MOVED DOWN (item 2): menu_game_grid.xml is now empty - no
  top-right items on the top screen. Grid Options / Refresh / Open
  File / Install WAD / Load Wii System Menu (X-Wii only) / Import Wii
  Save / Import NAND Backup / Online System Update / Netplay / About
  are compact buttons on the companion, routed by menu id to the same
  MainPresenter.handleOptionSelection handlers. The ten ids are
  declared in res/values/ids.xml (Stage 4's button_add_directory
  pattern).
- CONTROLLER SWITCHING (item 3): MainActivity.dispatchKeyEvent /
  onGenericMotionEvent - L1 in the library hands control to the
  bottom screen (visible focus highlight over companion buttons +
  covers; D-pad/stick moves, A activates, B or R1 returns). Presses
  are consumed. EmulationActivity is untouched, so in-game L/R stay
  normal game buttons.
- SETTINGS BUG (item 4): root cause was MainActivity.onPause stopping
  the companion whenever any activity covered the library. The
  companion now lives until onDestroy, and DualScreenPanel
  .ensureShown() re-shows a dismissed presentation from both hosts'
  onResume.
- TOUCHPAD (item 5) + NO-SCROLL PANEL (item 7): panel rebuilt.
  Presentation window explicitly fills the display (a wrap-content
  window is the likely reason v13's weight sizing never saw extra
  space); ScrollView removed; stats merged into the header; X-Wii
  layout buttons are one row of four (56dp); X-Cube quick rows slim
  (44dp buttons); static note texts dropped except a one-line restart
  note. Main row height is computed in pixels from the display height
  minus the exact fixed rows, then corrected once after layout by the
  measured delta; sizes are logged ([DualScreenPanel] logcat).
  Budget on the Thor's ~413dp bottom display: X-Wii main row ~211dp
  (touchpad ~200dp wide x ~203dp tall), X-Cube ~173dp.
- LIBRARY REDESIGN (item 8): when a presentation display exists,
  PlatformGamesFragment hides the top grid - the top screen is a
  full-screen showcase of the selected game (existing hero, blurred
  background kept); selection happens on the bottom browser (touch,
  or item 3's controller focus). No second display = grid unchanged.
  Companion cards are a new compact layout (76x106 art + one-line
  title, ~5 across) so more covers fit; with 17 games the list still
  scrolls internally (a game list - the chrome no longer crowds it).
  Long-press on a bottom cover opens the same GamePropertiesDialog
  as the top grid's long-press, so Replace Cover Art / Set as
  Library Background / Restore Original Cover stay reachable.
- MENU MUSIC PICKER (item 9): Settings -> Interface (right under
  Accent Color) gains "Menu Music" - a FilePicker using the system
  document picker (audio extensions only). On selection the file is
  copied into the user dir as menu_music.<ext> (MenuMusic.importFile;
  other menu_music.* variants removed) and the setting stores the
  copied path; the existing player behavior is unchanged. Plus
  "Clear Menu Music" (confirm dialog) deleting menu_music.* and
  clearing the stored path. Nothing bundled.
- REGRESSION CHECKS: packaged X-Wii.apk still contains the Stage 5
  Classic trigger remap, the 4 Thor profiles and the per-game
  UserGameSettings INIs; accent picker / loadProfile switching /
  screenshot MediaStore publish / X-Cube quick toggles + fillers /
  cheats toggle code paths untouched.

## STAGE 5 FIX — BUILT AND DELIVERED 2026-12-23 ~16:41 CST (device test pending)
Xue's Stage 5 test found: X-Wii force-closes when navigating the
library; X-Cube force-closes on open; X-Wii touchpad still small;
X-Wii layout buttons too slim; accent picker not findable. Both
flavors rebuilt, versionCode 12 -> 13, delivered to
~/workspace/your_files/X-Wii.apk (15,702,213 B, sha256 b85f46d7…) and
~/workspace/your_files/X-Cube.apk (15,687,922 B, sha256 df20f7d2…).
Signing: zipaligned + apksigner with the same peppermini keystore;
verify OK (v2+v3), signer cert SHA-256 68f5c96e… identical, so they
install as updates. aapt2 badging confirms packages + versionCode 13
+ arm64-v8a only. Full run: logs/stage5fix.log.
- CRASH (both flavors, shared code): the Stage 5 cover browser is
  the trigger - it is the only Stage 5 code whose execution timing
  matches both reports. Two defects fixed. (1) CONFIRMED logic bug:
  MainActivity's games provider mapped pager POSITION through
  PlatformTab.fromInt(), conflating position with tab value - X-Cube
  (position 0 = GAMECUBE, correct) populated the browser at startup,
  X-Wii (position 0 -> GAMECUBE = no fragment; position 1 -> WII
  fragment) only populated it on tab switch. Now maps position -> tab
  via AppVariant.getVisiblePlatformTabs(). (2) The browser inflated
  the game-card layout and issued Coil cover loads with the
  Presentation's window context (not an AppCompat/LifecycleOwner
  context) - the first card/Coil path in the app to do so. The
  browser RecyclerView, LayoutManager and card inflation now use the
  host activity context, exactly like the library's GameAdapter.
  Exact throwing line unproven without a device logcat; if the crash
  persists, capture logcat via adb on Xue's PC before more changes.
- TOUCHPAD: Stage 5's height formula (display ~413dp - 375 reserved
  = ~38dp) clamped straight back to the 176dp Stage 4 floor, so the
  pad never grew. Fixed properly: panel ScrollView is fillViewport
  and the main row is weight-sized (height 0 + weight 1, Stage 4
  heights as minimums), so the touchpad spans the panel's full
  available height, centered, side buttons stretched around it.
  dp() also now uses the presentation display's own density.
- LAYOUT BUTTONS: were slim 50dp strips with ~14sp text. Grid
  buttons now default to 64dp / 16sp in both panels; the four X-Wii
  layout buttons (Pointer + Nunchuk / Sideways / Classic / Pointer)
  are 76dp / 17sp - taller, chunkier, bigger text.
- ACCENT PICKER: was wired correctly all along (verified in the
  Stage 5 APK's resources/dex) but sat at the very BOTTOM of
  Config -> Interface, below the fold. Moved to the TOP of the
  Interface settings list; same "Accent Color" label, six presets,
  same Dolphin.ini persistence, both flavors.

## STAGE 5 — BUILT AND DELIVERED 2026-12-23 ~16:17 CST (device test pending)
Both flavors rebuilt, versionCode 11 -> 12, delivered to
~/workspace/your_files/X-Wii.apk (15,702,213 B, sha256 76721f90…) and
~/workspace/your_files/X-Cube.apk (15,687,922 B, sha256 6dddd296…).
Signing: Gradle emitted unsigned APKs; zipaligned + apksigner-signed
with the same peppermini keystore as Stages 1-4; apksigner verify OK
(v2+v3), signer cert SHA-256 68f5c96e… identical, so they install as
updates. aapt2 badging confirms packages + versionCode 12 + arm64-v8a
only. Full run: logs/stage5.log. Runtime behavior of everything below
awaits Xue's Thor test.
- HERO SIZING FIX: hero:grid weights 7:4 -> 5:6 (hero cover still
  fills the banner and dwarfs the tiles; the grid gets the majority
  back so the bottom row is no longer clipped), plus the grid's
  obsolete spacing_fab bottom inset (72dp, left over from the Stage 4
  FAB removal) dropped in PlatformGamesFragment.
- BOTTOM-SCREEN COVER BROWSER (Xue's headline idea): the companion
  screen keeps its title lockup + Add Games/Settings pair on top and
  gains a scrollable touch cover grid of the current tab's games
  below (dedicated adapter reusing card_game + CoilUtils; upstream
  GameAdapter can't run in a Presentation). Tap a cover = select it
  and the top-screen hero follows; tap the selected cover again =
  launch (same EmulationActivity.launch path as the top grid).
  Refreshes on library updates and tab switches. No second display =
  nothing changes; the top grid remains the browser there. In-game the
  bottom screen still switches to the control panel.
- X-WII TOUCHPAD: the panel's main row height is now computed from
  the bottom display's height (never below the Stage 4 size), the
  side buttons stretch with it, and the center column widened
  (weight 1.3 -> 1.6) - the touchpad fills the space that was a gap.
- CLASSIC TRIGGER REMAP: Thor Classic profile - Classic ZL is now
  `Button L1` | `Button L2`, ZR is `Button R1` | `Button R2` (L2 does
  L1's job, R2 does R1's; bumpers kept). A Stage 5 one-time migration
  (xStage5Applied) force-copies the updated profile into existing
  installs, since the bundled-content installer only copies missing
  files. Per-game INIs only reference the profile by name - unchanged.
- X-CUBE PANEL FILLERS (all five of Xue's picks shipped): quick row 2
  = internal Resolution cycle (1x/2x/3x), VSync toggle, Anisotropic
  Filtering cycle - all three verified live in core source
  (VideoConfig::Refresh() re-reads GFX_EFB_SCALE / GFX_VSYNC /
  GFX_ENHANCE_MAX_ANISOTROPY on config change, the Stage 4 standard);
  system row = state-slot selector (1-8; panel Save/Load use it,
  default 1 = old behavior), console Reset (NativeLibrary
  .ResetEmulation, the app's own path), Cheats toggle.
- CHEATS MASTER TOGGLE (both panels; X-Wii gets a row under the
  layout grid): writes BooleanSetting.MAIN_ENABLE_CHEATS persisted.
  NO codes bundled or written - codes are still Xue's to choose
  (CHEATS_WISHLIST.md). HONEST LIVE BEHAVIOR (core-verified): turning
  cheats ON mid-game takes effect from the NEXT game launch - codes
  load once at boot via PatchEngine::Reload and the loader gates on
  AreCheatsEnabled() at load time; turning it OFF mid-game stops
  already-loaded codes immediately (per-frame runners check the flag
  live). The panel's feedback line says it applies from next launch.

## STAGE 4 — BUILT AND DELIVERED 2026-12-23 ~15:48 CST (device test pending)
Both flavors rebuilt, versionCode 10 -> 11, delivered to
~/workspace/your_files/X-Wii.apk (15,694,021 B, sha256 f5f8a1d3…) and
~/workspace/your_files/X-Cube.apk (15,683,826 B, sha256 2b2643ac…).
Signing: Gradle ran without the keystore properties this stage, so the
APKs were zipaligned + signed with apksigner using the same peppermini
keystore as Stages 1-3; apksigner verify OK (v2+v3), signer cert SHA-256
68f5c96e… identical, so they install as updates. aapt2 badging confirms
packages + versionCode 11 + arm64-v8a only. Full run: logs/stage4.log.
Runtime behavior of everything below awaits Xue's Thor test.
- Accent COLOR PICKER (both flavors, shared code — X-Cube included with
  purple default, X-Wii blue): presets blue/purple/red/green/orange/pink
  in Config > Interface, persisted as Dolphin.ini [Android] AccentColor;
  drives the dual-screen panel, library branding, companion, and pepper
  icon. Wider Material3 scheme does not follow (compile-time overlays —
  documented in log).
- X-Wii panel TOUCHPAD (center): relative drag drives the Wii IR pointer
  via the existing InputOverrider mechanism; tap = A button; Recenter
  button. Panel rebuilt SYMMETRICAL (centered title/stats, balanced
  button columns). Layout switching FIXED: Stage 3's ReloadConfig route
  never reached the running controller (root cause in log); now loads
  the profile into the running controller via EmulatedController.
  loadProfile. Profile install verified (names/paths OK, copy runs on
  every launch, so upgraders got them).
- Panel Settings button pausing the game = known-expected (Android
  main-display behavior), not fixed by design.
- Screenshot: panel tap now confirms (panel line + toast) AND publishes
  the capture to Pictures/<app name> via MediaStore so it appears in
  the gallery (core capture unchanged).
- COMPANION screen: bottom screen shows a branding screen in the
  library (never dark while the app is foreground), panel in-game,
  companion again after exit. Companion = centered title card: pepper
  mark + app name BIG (44sp, accent) + platform name underneath, with a
  symmetrical Add Games | Settings button pair below (both open on the
  main display). Add Games runs the same picker flow as the old FAB.
- Library header: centered two-line logo lockup (X-Wii / Nintendo Wii,
  X-Cube / Nintendo GameCube) is the ONE brand element (white toolbar
  title removed). No app-icon graphic in the header or on the companion.
  Settings removed from the library top corner/overflow (now on the
  companion + in-game panel). Folder FAB (button_add_directory) removed
  from BOTH apps (duplicated Add Game). Platform tab icons removed
  (apps are single-system; tabs still switch by tap/swipe but are
  unlabeled); game tiles had no platform badges to remove.
- Hero: top banner enlarged (weights 7:4, cover fills banner height,
  title 38sp) — the banner cover icon is now much bigger than the grid
  tiles; grid tiles stay uniform (focused-tile scaling was dropped).
- Pepper icon: original vector chili silhouette (ic_pepper.xml),
  accent-tinted at runtime, on the companion title card and small in
  the in-game panel header, both flavors.
- X-Cube panel: main buttons enlarged (68dp) and a QUICK SETTINGS row
  added (Widescreen Hack, Aspect Ratio cycle, Show FPS) — only toggles
  verified live in core source (NativeConfig Set fires OnConfigChanged;
  VideoConfig::RefreshConfig re-reads all three). X-Wii panel keeps
  its touchpad layout.

## STAGE 3 — BUILT AND DELIVERED 2026-12-23 ~15:07 CST (device test pending)
Both flavors rebuilt, versionCode 3 -> 10, signed with the same peppermini
keystore as Stage 2 (cert SHA-256 68f5c96e... identical to Stage 2 APKs, so
they install as updates). Verified here: apksigner verify OK, aapt2 badging
(com.xue.xwii / com.xue.xcube, versionCode 10), arm64-v8a only, distinct
launcher icons (X-Wii ic_launcher_background #ffffffff, X-Cube #ff4b2e9e).
Delivered: ~/workspace/your_files/X-Wii.apk (15,425,542 B, sha256
1a2cbbfaf3991e646fd502422bfed8a31b3298c573051b32550d82b53cb6aaa5) and
~/workspace/your_files/X-Cube.apk (15,414,471 B, sha256
ba19dbfb78c61480f06778d87402ade2958c2c8f5f1538b125803f8e7952d5c7).
Full run: logs/stage3.log. NOTHING below is device-verified yet — runtime
behavior awaits Xue's Thor test.
- DONE (code, builds clean): per-flavor splash rebrand (black background +
  original ic_splash_logo art matching each launcher icon, Main + TV splash
  themes overridden per flavor); OLED black backgrounds ON by default
  (setting default flipped + one-time Stage 3 migration enables it for
  upgraders; X-Cube also gets a full GameCube-purple Material color scheme,
  X-Wii keeps blue); Wiimote pointer fix in the default profile AND the
  named profiles (IR Relative Input on + 12% dead zone + shake on L2 +
  Sideways Toggle hotkey on R2); named Thor profiles (Pointer + Nunchuk /
  Sideways / Classic / Pointer) installed into the user dir's
  Config/Profiles on first launch; per-game auto-profiles for all 17 games
  via bundled user GameSettings INIs ([Controls] WiimoteProfile1 /
  PadProfile1) — mechanism verified in core source (InputConfig reads
  [Controls] profile keys at boot and loads from the user profile dir).
  A one-time migration also refreshes upgraders' existing WiimoteNew.ini /
  GCPadNew.ini so the pointer fix actually lands.
- DONE (code): menu music — library loops <userdir>/menu_music.(ogg|mp3|
  wav|m4a|flac|opus) if Xue drops one in, stops when the library leaves
  the foreground / a game launches. No audio bundled, none downloaded.
- DONE (code): library UI — pinned branding bar (flavor name + platform,
  accent color) above the tabs; per-tab hero header (focused game's cover
  large over a blurred/darkened backdrop; defaults to most recently
  played; follows grid focus); CustomArt system (<userdir>/CustomArt/
  <game id>/cover.png + background.png, checked before GameTDB covers,
  cache key includes art mtime; long-press a game -> Replace Cover Art /
  Set as Library Background / Restore Original Cover via the system photo
  picker). NOT done from plan sec. 3-4: a separate Favorites row/tab and
  search/sort controls (upstream grid options already cover sort order;
  favorites were cut to keep this build shippable — noted honestly).
- DONE (code, MOST EXPERIMENTAL — unverified): dual-screen panel
  (ui/dualscreen/DualScreenPanel.kt) shown as an Android Presentation on
  the secondary display during emulation: FPS/VPS/speed via three new
  read-only JNI getters over the core's existing PerformanceMetrics,
  X-Wii layout switching (writes the chosen bundled profile into the base
  Wiimote config, saves, ReloadConfig + RefreshWiimotes), save/load state
  slot 1, pause/resume, screenshot, Settings shortcut, X-Cube disc swap.
  Themed black + flavor accent. Unknowns only a Thor can answer: whether
  the bottom screen is exposed as a presentation display during fullscreen
  emulation, whether touch reaches the Presentation, and whether the
  running game picks up a live profile/extension switch.
- Game IDs: NTSC-U/PAL retail IDs from GameTDB knowledge. High confidence:
  RMCE01, R3ME01, R3OE01, RPBE01, R2PE01, RENE8P, RSRE8P, STKE08, RMBE01,
  ST7E01, RMKE01. Lower confidence (confirm on device; a wrong ID is
  harmless — the profile just won't auto-load for that pressing):
  SCPE20 Centipede: Infestation, RYFE69 Monopoly, S75E69 Monopoly
  Streets, R62E01 Samurai Shodown Anthology, SLSEXJ The Last Story,
  RNYE8P NiGHTS: Journey of Dreams.

Project names as specified by Xue in the v2 spec: **X-Wii** and **X-Cube**
(supersedes the earlier spoken "X Wii / X Cube" — hyphenated forms from his written spec win).
Source: official https://github.com/dolphin-emu/dolphin (GPL-2.0-or-later)
Clone: ~/workspace/dolphin-split/dolphin-official
HEAD: 413bd3dad0c594edfba8c06d38d3836d4536f0ff (2026-12-21)

## STATUS (honest, 2026-12-22 evening)
- STAGE 1 COMPLETE (2026-12-22 22:48 CST): toolchain installed (NDK
  30.0.15729638, CMake 3.31.6, Gradle 9.6.1 wrapper) and the UNMODIFIED
  upstream Dolphin built successfully in 46m57s. Verified APK:
  ~/workspace/dolphin-split/upstream-test/dolphin-upstream-release.apk
  (15 MB, package org.dolphinemu.dolphinemu, apksigner Verifies, arm64
  libmain.so inside). Log: logs/stage1.log. This proves the machine can
  build Dolphin; X-Wii/X-Cube modifications are Stage 2, started next.
- Gotcha found: sandbox egress CA rotates; Gradle TLS failures = stale
  truststore. Working truststore: ~/workspace/dolphin-split/truststore.p12
  (procedure in stage1.log and in ~/AGENTS.md).
- STAGE 2 COMPLETE (2026-12-22 23:19 CST): both flavor APKs built + verified
  (apksigner Verifies, badging, arm64-only, distinct icons):
  ~/workspace/your_files/X-Wii.apk (com.xue.xwii, 15,394,931 B) and
  ~/workspace/your_files/X-Cube.apk (com.xue.xcube, 15,393,995 B).
  Implemented: flavors, per-platform library filter + boot refusal, legacy
  shared dir disabled, per-flavor settings hiding, Thor controller default
  profiles (GC pad both; Wii Remote+Nunchuk in X-Wii), original icons.
  Log: logs/stage2.log. DEVICE TEST: Xue installed and ran both on his
  AYN Thor on 2026-12-23. His feedback: library UI is still stock Dolphin,
  and Dolphin's own splash screen (Theme.Dolphin.Splash uses
  @drawable/ic_dolphin_launcher) still shows at app launch. Remaining stages:
  Steam Deck library UI + custom artwork (plan sec. 3-4) + per-flavor splash
  rebrand (X-Wii/X-Cube art instead of the Dolphin splash) — splash fix added
  to the list with Xue's approval on 2026-12-23; + OLED true-black theme as
  the default theme in both apps (Xue asked 2026-12-23); + background menu
  music in the library: Wii menu music looping in X-Wii, GameCube menu music
  in X-Cube, stopping when a game launches (Xue asked 2026-12-23). Music is
  user-supplied: app plays a menu_music audio file from its own user dir —
  Pepper does not bundle or download Nintendo's recording; Xue drops in his
  own file. + per-game auto controller profiles for X-Wii (Xue asked
  2026-12-23): named Thor profiles (upright pointer, sideways remote,
  nunchuk, Classic/GC) assigned per game via game settings so the right
  layout loads automatically when a game starts; needs Xue's game list (or
  library screenshots) to cover his actual games, plus a sideways-toggle
  hotkey as a fallback. Then source zip + BUILDING doc.

## Per-game profile assignments (from Xue's library screenshots, 2026-12-23)
17 Wii games seen in X-Wii on his Thor. Planned auto-load profiles:
- Pointer + Nunchuk: Metroid Prime Trilogy (pointer tuning matters most),
  Centipede: Infestation, Mario Sports Mix, Mario Super Sluggers,
  Sonic and the Black Knight (sword swing mapped to a button, not waggle).
- Sideways remote: Metroid: Other M (sideways + IR still active for its
  first-person pointing), Punch-Out!! (button punches beat fake motion).
- Classic / GameCube pad: Mario Kart Wii CTGP Revolution, Tatsunoko vs.
  Capcom, Samurai Shodown Anthology, Sonic Riders: Regravitified,
  The Last Story.
- Pointer only (upright): Fortune Street, Monopoly, Monopoly Streets,
  Pokémon Battle Revolution, NiGHTS: Journey of Dreams.
Also noted from the screenshots: Mario Super Sluggers, Monopoly, Monopoly
Streets and Pokémon Battle Revolution show blank/gray covers in the library —
candidates for the custom artwork system (plan sec. 4).

## Dual-screen (AYN Thor bottom screen) — Xue asked 2026-12-23
Wii/GameCube are single-screen consoles, so the game itself has only one
image; the Thor's bottom screen can only be a companion screen, built in the
app layer via Android's secondary-display (Presentation) support. Candidate
content (Xue to pick): (1) Wii pointer touchpad — touch on the bottom screen
drives the IR pointer, a possible fix for the wonky pointer; (2) shortcut
buttons: save/load state, pause, sideways toggle, screenshot; (3) game info:
cover art, title, play time, FPS. Feasibility of touch input on the
Presentation needs on-device verification on the Thor.
XUE'S CHOICE (2026-12-23): the bottom screen is a live controller control
panel — tap-to-switch controller layouts on the fly (upright / sideways /
nunchuk / Classic), extension switching, sideways toggle and quick
adjustments, all WITHOUT pausing the game or digging through menus. Design
note: layout/profile switches are instant; an extension change makes the
game briefly see a controller reconnect, same as unplugging on a real Wii —
that is normal, not a bug. Xue also wants SETTINGS on the bottom screen
(added 2026-12-23): open and change settings from the bottom panel while the
game keeps running on top, instead of pausing into the menu. Note: control
and most quick settings apply live; a few core settings (e.g. video backend)
only take effect on game restart no matter where they are changed — the
panel should say so on those rather than pretend otherwise. Xue also wants
the FPS counter on the bottom screen (added 2026-12-23) instead of an
overlay on the game — top screen stays clean; the panel shows FPS (and can
show speed/VPS alongside). The dual-screen panel applies to BOTH apps
(Xue confirmed he wants it for GameCube too, 2026-12-23): X-Cube's panel
gets the same FPS/settings/shortcuts plus GameCube-specific items — a
disc-swap button for two-disc games and controller-port options. The panel
itself is themed to match the app (Xue, 2026-12-23): OLED true-black
background with the flavor accent (blue in X-Wii, GameCube purple in
X-Cube), same look as the library theme. INSTALL.md drafted 2026-12-22 late (install steps + first-test
  checklist) in this folder, not yet sent to Xue — deliver with next stage
  or when he reports his test, don't chase him about testing.

## What the official source actually is (inspected)
- Android app: Source/Android, Gradle/Kotlin, Jetpack Compose UI (important:
  the modern UI is Compose, so a custom library front-end is realistic).
- app/build.gradle.kts: applicationId "org.dolphinemu.dolphinemu", compileSdk 37,
  targetSdk 37, minSdk 24, ndkVersion "30.0.15729638", CMake 3.25.0+,
  ABIs arm64-v8a + x86_64. Native engine built by Gradle via CMakeLists.txt.
- User directory (DirectoryInitialization.kt): default is
  context.getExternalFilesDir(null) = Android/data/<applicationId>/files/.
  Legacy option uses shared /sdcard/dolphin-emu — will be removed in both apps.
- Library UI today: PlatformPagerAdapter tabs = GameCube, Wii, Folder.
  DiscIO::Platform enum: GameCubeDisc, Triforce, WiiDisc, WiiWAD, ELFOrDOL.
  Game covers already come from GameFile / GameFileCache (banner art is cached
  per user directory, so it is automatically separate per app).

## 1. How the two separate applications are created
One fork, two Gradle product flavors (cleaner than two copied trees, same result):
- Flavor "xwii":  applicationId com.xue.xwii,  app_name "X-Wii"
- Flavor "xcube": applicationId com.xue.xcube, app_name "X-Cube"
Different applicationId = different Android app: installs side by side, also
alongside official Dolphin. Each flavor gets its own launcher icon (original
art: white/blue Wii-style for X-Wii, purple Cube-style for X-Cube — no
Nintendo logos), its own default config set, and its own build of the UI layer.
The native engine (libmain.so, Dolphin core) is identical in both — that is
what "both use Dolphin's underlying emulation engine" means; the platform
restriction is enforced in the app layer (library filter + boot check), not by
deleting the other console's core, which would break shared engine code.
Namespace stays org.dolphinemu.dolphinemu (code requirement); GPL license,
COPYING and Dolphin credits/notices stay in both apps and in the source zip.

## 2. How libraries and data are separated
- Data: per-applicationId external files dir => separate Config (all .ini
  settings), GC/ and Wii/ save folders, savestates, shader caches, cover caches.
  The legacy shared /sdcard/dolphin-emu path is disabled in code in both apps
  so data can never bleed across. SharedPreferences are per-package by Android
  design. Custom artwork (sec. 4) lives inside each app's own user dir.
- Library: GameFileCache scan filtered by DiscIO::Platform —
  X-Wii keeps WiiDisc + WiiWAD only; X-Cube keeps GameCubeDisc only.
  The other platform's tab is removed from PlatformPagerAdapter/PlatformTab in
  each flavor, and the launch path (MainActivity / boot intent) rejects the
  other platform with a message instead of booting it. Each app remembers its
  own game folders (ISO paths setting lives in its own config).

## 3. Steam Deck-inspired interface (implementation)
Dolphin's Android UI is Jetpack Compose, so the library front-end is replaced
per flavor with a Compose "big library" screen:
- Top bar: permanent branding top-left — "X-Wii" + "NINTENDO WII" subtitle in
  blue accent (#3B82F6 family) in X-Wii; "X-Cube" + "NINTENDO GAMECUBE" in
  purple accent (#8B5CF6 / GameCube purple) in X-Cube. Branding stays pinned
  on every tab/screen of the launcher.
- Hero area: large cover of the focused game, with the background being a
  blurred, darkened version of that game's own artwork (Compose: load cover
  bitmap, blur + crossfade with animateContentSize / Crossfade on focus change).
  Background swaps automatically as focus moves in the grid.
- Below: cover grid (LazyVerticalGrid, D-pad focusable), a "Recently played"
  row and "Favorites" (stored per app in its own config/DB — Dolphin already
  tracks last-played in GameFileCache; favorites flag added per app).
- Search field, sort (name / last played / platform-irrelevant), filter and
  simple collections = filtered views over the app's GameFile list.
- Game detail panel: title, game ID, size, last played, "Play" plus launch
  options that already exist in Dolphin (per-game settings, properties,
  convert, delete) surfaced from the detail sheet.
- Controller-first: every element focusable, focus highlight in accent color,
  D-pad navigation is the primary input path (sec. 5), touch still works.
- Scope honesty: this replaces the LIBRARY screen. In-game emulation UI
  (pause menu, settings screens) stays Dolphin's existing UI with the accent
  theme applied where the theme system allows; rewriting every settings
  screen is out of scope and would break upstream maintainability.

## 4. Custom artwork
Per game, keyed by Game ID, stored in the app's own user dir
(e.g. <userdir>/CustomArt/<gameid>/cover.png, banner.png, background.png):
- Long-press / detail menu: "Replace cover", "Replace banner", "Set as
  background art" via Android photo picker (no broad storage permission),
  "Restore original" deletes the custom file and the cached original returns.
- Library loader checks CustomArt first, falls back to Dolphin's cached art.
- A global custom launcher background image can be set the same way
  (stored as <userdir>/CustomArt/launcher_background.png).
- Files are plain PNG/JPG on disk in the app's folder => persist across
  restarts, and are 100% separate between X-Wii and X-Cube.

## 5. AYN Thor Max controls
Thor's built-in controls present to Android as a standard gamepad
(KEYCODE_BUTTON_A/B/X/Y, AXIS_X/Y left stick, AXIS_Z/RZ right stick,
AXIS_HAT_X/Y D-pad, BUTTON_L1/R1, AXIS_LTRIGGER/RTRIGGER + BUTTON_L2/R2,
BUTTON_START, BUTTON_SELECT). Dolphin Android maps physical pads through its
InputCommon evdev/Android layer and per-device .ini profiles.
- Ship default profiles with NO duplicate/conflicting bindings:
  GCPadNew.ini (X-Cube, and GC controller in X-Wii) and WiimoteNew.ini
  (X-Wii: emulated Wii Remote + Nunchuk extension as the default).
  Standard Xbox-position mapping (what Android reports): A=South, B=East,
  X=West, Y=North — mapped so GameCube A (big button) = physical A position,
  B = B, X = X, Y = Y; sticks to sticks; D-pad to D-pad; L1->GC L, R1->GC R,
  L2/R2 analog -> GC Z / triggers as in the profile table in the repo notes.
  Wii Remote: A/B = A/B, 1/2 = X/Y, D-pad = D-pad, Nunchuk stick = left stick,
  C = L1, Z = R1, pointer via right stick (IR) with a toggle.
- Launcher navigation: D-pad moves focus, A = confirm/launch, B = back,
  Start = play focused game, Select = game options. Handled by Compose focus
  + onPreviewKeyEvent in the library screen.
- CAVEAT (stated up front): Android keycodes above are the standard every
  AYN handheld so far uses, but the Thor's exact device descriptor string in
  Dolphin's mapping UI can only be confirmed on the real device. Profiles ship
  bound to the generic Android gamepad device so they work even if the
  descriptor differs; on-device verification is step 1 of Thor testing.

## 6. Device optimization for Thor Max
- Build arm64-v8a ONLY (drops x86_64, halves native build size/time).
- Defaults in shipped config: Vulkan backend, dual-core on, prefetch/custom
  textures off by default, native resolution default 1x with per-game override,
  "Skip EFB access" etc. left at Dolphin defaults (no unsafe hacks baked in).
- Release build type (not RelWithDebInfo) for the deliverable APKs to reduce
  size/RAM on this build machine; signed with Xue's existing keystore so
  future updates install in place.

## 7. Build and test plan
1. Extract NDK 30.0.15729638 + CMake 3.31.6 ON THE HOME DISK; verify
   source.properties. Set Source/Android/build.properties (ndkPath/cmakePath).
2. FIRST build the UNMODIFIED upstream app once (arm64, release) to prove the
   toolchain works before changing anything. If upstream doesn't build here,
   no fork will — find that out first.
3. Add flavors + identity + library filter + data separation; build both.
4. Add Steam Deck library UI + artwork system + control profiles; build both.
5. Verify: apksigner verify, aapt2 dump badging (package/name/icon differ),
   install both on an Android target and confirm: both appear separately,
   each shows only its platform, settings/saves don't cross over.
   Available target here: Xue's S25 Ultra (paired phone) for install/launch
   testing. NO Thor is connected to this machine — Thor-specific testing
   (physical controls, descriptor) requires Xue to sideload on the Thor and
   report, or pair the Thor. That limit will be stated on delivery, not hidden.
6. Deliverables: X-Wii.apk, X-Cube.apk, full modified source zip (with GPL
   license), BUILDING.md + INSTALL.md.
Realistic time (estimate, not a promise): upstream test build alone is
several hours on this VM (~1.5 usable CPU, ~6 GB RAM, -j2 Release). UI work
is interleaved. Nothing will be called complete until built + verified.

## Stage 6 scope (from Xue's v13 device test, 2026-12-23 ~16:57-17:00 CST)

v13 status: Xue is navigating both apps' libraries and bottom screens and
giving UI feedback; no crash reported in this round yet (not an explicit
all-clear).

1. Bottom companion screen, BOTH flavors: remove the title lockup
   ("X-Wii"/"Nintendo Wii", "X-Cube"/"Nintendo GameCube") AND the Pepper
   logo. Remove the whole block from the layout - do NOT just hide the
   graphics. No dead/selectable empty area may remain; the cover browser
   and buttons expand into the freed space.
2. Library top-right corner, BOTH flavors: remove the four top items
   (Grid Options, Refresh, Open File, and the overflow menu) from the top
   screen entirely, and add them to the bottom screen (companion).
   Overflow contents (Install WAD, Load Wii System Menu, Import Wii Save,
   Import NAND Backup, Online System Update, Netplay, About) move to the
   bottom screen as buttons/list calling the same handlers.
3. Controller switch button, BOTH flavors: a button that switches
   joystick/controller control between the top screen (game) and the
   bottom screen (panel/companion). In bottom mode the D-pad/stick moves
   a focus highlight across the bottom screen's buttons and covers, A
   activates, B (or the button again) returns control to the top/game.
   Works in the library and in-game.

Status: scope recorded at Xue's request ("remember to add..."). Build NOT
yet started - waiting for Xue's go. FG-0 remains approved and queued
behind this.
   Clarification from Xue (~17:00 CST): think of it as two buttons - one
   button switches control DOWN to the bottom screen, another button
   switches control back UP to the top screen. He called this the
   important part of Stage 6.
   Button mapping (Xue, ~17:00 CST): L switches control to the BOTTOM
   screen, R switches control back to the TOP screen. The switching
   press itself should be consumed by the app, not passed to the game.
   Constraint (Xue, ~17:01 CST): the L/R screen switching works ONLY in
   the game menu / library screens, NOT while a game is playing. During
   gameplay L and R stay normal game buttons.
4. BUG (Xue, v13 test ~17:02 CST): tapping Settings makes the bottom
   screen disappear. The companion/panel must stay visible (or return on
   its own) while Settings is open - opening Settings must not kill the
   bottom screen. (Distinct from the known behavior of Settings pausing
   the game, which Xue already accepted.)
5. STILL BROKEN (Xue, v13 test ~17:04 CST): the X-Wii in-game touchpad
   is still small on the real Thor - "Nothing's changed." The v13
   weight-sizing fix did not take effect on hardware (Stage 5's sizing
   attempt also missed). Next attempt must use a different mechanism and
   be verified against the actual panel dimensions, not another
   variation of the same layout math.
6. Device note (Xue, v13 test ~17:05 CST): Tatsunoko vs. Capcom runs a
   little choppy on the Thor. Also confirmed in the same round: the v13
   controller-layout buttons DID get bigger and he likes them.
7. Bottom screen must NOT scroll (Xue, ~17:09 CST, in X-Cube): the
   bottom panel's content overflows the Thor's small bottom display and
   he has to scroll it - "I don't want to scroll on the bottom screen."
   Fix by shrinking the panel's icons/buttons/spacing so everything
   fits on the one screen with no scrolling. (Open point for build time:
   whether this also covers the library companion's cover grid, which
   scrolls by design, or only the in-game panel.)
8. Library redesign, dual-screen only (Xue, ~17:10 CST, conditional on
   the bottom screen working well): remove the game cover GRID from the
   top screen entirely. The top screen shows ONLY the selected game,
   enlarged (big cover + name showcase). Games are picked on the BOTTOM
   screen (its cover browser becomes the selector, via touch and the
   L/R controller switching). Single-screen devices keep the normal
   top-screen grid as fallback. Note the tension with item 7: with 17
   Wii games, the bottom grid needs small covers (or paging) to fit
   without scrolling - builder to shrink covers to fit.
   (Item 8 applies to BOTH emulators - confirmed by Xue ~17:10 CST.)
   Art note (Xue, ~17:11 CST): he wants to change the BIG background
   too, not just the cover - that is the existing "Set as Library
   Background" long-press option. In the redesign, cover AND background
   changes must stay reachable from the bottom-screen selection flow.

## Stage 7 fix list (from Xue's v14 device test, 2026-12-23 evening)
1. Remove these buttons from the bottom companion screen: About, Import NAND Backup, Online System Update ("Perform System Update"), Netplay. (Xue named them on X-Wii; companion is shared code — confirm whether X-Cube too.)
2. Bottom-screen game covers are too small — make them a bit bigger (Stage 6 shrank them to compact 76x106 cards; go up a size while keeping the grid usable).
3. BUG: picking a game on the bottom screen shows the WRONG game on the top showcase — the top art/title does not match the game he picked, "way off". Bottom selection and top hero are out of sync (suspect index/position mismatch between the companion browser list and the fragment's game list).
4. Add a small indicator icon at the top showing the screen-switch controls: L (left) = control goes to the bottom screen, R (right) = control back to the top screen — so he can see how to switch without guessing. (His wording: "a little button icon at the top telling me if I click left it goes to the bottom screen, if I click right goes to the top screen.")
5. Also remove Grid Options from the bottom screen (adds to item 1's removal list: About, Import NAND Backup, Online System Update, Netplay, Grid Options).
6. Also remove Load Wii System Menu from the bottom screen (X-Wii-only button). Removal list now: About, Import NAND Backup, Online System Update, Netplay, Grid Options, Load Wii System Menu.
7. Top screen still swipes sideways for no reason — that's the leftover stock ViewPager tab swipe (Wii / WiiWare pages) under the showcase. Fix: lock/disable pager swiping in dual-screen showcase mode. NOTE: this pager is also a prime suspect for item 3 — if the pager sits on a different page than the bottom browser's list, the top showcase and bottom pick will disagree.
8. X-Wii touchpad: make it a little WIDER. (Device context: in v14 the touchpad finally grew — he launched a game and asked only for more width, not the old "still small/nothing changed". So Stage 6's new sizing mechanism worked for height; widen the center column, side buttons give up a little width.)
9. Remove the "X-Wii" name + chili pepper from the IN-GAME panel header too. Stage 6 removed the lockup/logo from the library companion, but the in-game panel header still carries the small brand name + pepper mark — Xue: "didn't we say remove the name? Remove the X Wii with the chili." Panel header is shared code, so apply to X-Cube's panel header as well unless he says otherwise.
10. Accent color: Xue expected to change the theme color from the bottom screen and couldn't. The picker exists (Settings -> Interface -> Accent Color, first item since v13) and recolors the bottom screens, but there's no control on the bottom screen itself. Stage 7: add a quick accent-color switcher directly on the bottom screen (companion and/or in-game panel) cycling the six presets, using the same persisted setting.
11. Accent color only takes effect on NEXT LAUNCH (per the presenter code comment) — Xue picked GameCube Purple in X-Wii and saw no change, thought it was broken. Stage 7: make accent changes apply live where feasible (panel/companion/branding re-tint without relaunch), or at minimum the picker should say "applies on next launch". The bottom-screen quick switcher (item 10) should apply immediately if possible.
12. BUG (device, v14): accent picker appears dead. Xue found Config -> Interface -> Accent Color, picked GameCube Purple in X-Wii: "the color doesn't change at all. If I click on the color, nothing happens." Code inspection 2026-12-23: entries/values arrays are 0-5 and consistent, MAIN_ACCENT_COLOR persists to Dolphin.ini [Android] AccentColor, AccentColors reads it at surface-build time. Open question for diagnosis: does the dialog's selection checkmark move when he taps (save broken vs repaint broken)? Stage 7 must make the picker visibly respond and apply live.
13. Diagnosis update on item 12: the picker dialog's selection dot DOES move to Purple — the pick registers. So either (a) the value isn't reaching the surfaces, or (b) Xue is looking at the top screen, whose Material theme by design does NOT follow the accent (documented Stage 4 limitation — accent only drives the dual-screen panel + library branding bar). Decisive check asked: after picking purple and relaunching, are the BOTTOM screen buttons purple or still blue? If still blue, the repaint/persistence path is genuinely broken and Stage 7 fixes it for real, ideally making the accent apply live and visibly.
14. Accent follow-up, clarified by Xue: after relaunch the BOTTOM screen did turn purple (picker works, applies on relaunch). But the "X-Wii" name AT THE TOP (library branding bar) does NOT change color — its color is the fixed per-flavor resource, not the runtime accent. Stage 7: make the top branding name follow the accent picker like the panel does. (Also resolves item 12/13: picker itself is fine; remaining asks are live-apply and top-bar tint.)
15. Clarification on item 14: do NOT remove the top "X-Wii" name — Xue: "No, don't clear it off. Have it match the color when we change it, matches what the bottom one." The top name STAYS; only its color follows the accent picker. (Item 9's removal was about the in-game panel header, a different spot.)
16. X-Cube device test (same session): bottom covers are small there too — item 2 (bigger + wider bottom covers) confirmed for BOTH apps. Xue also re-emphasized for X-Wii: covers should be "a little bit bigger and wider because it's like super tiny right now."
17. X-Cube confirms item 3's bug too, with a clearer description: as he moves around on the bottom screen, the top showcase does NOT move with the cover — the top should track his bottom navigation live and doesn't.
18. Removals confirmed for X-Cube as well: Perform System Update, Netplay, About, Import NAND Backup. So the removal list applies to BOTH apps (shared companion): About, Import NAND Backup, Online System Update, Netplay, Grid Options (from the X-Wii round), Load Wii System Menu (X-Wii only).
19. Also remove Install WAD from the bottom screen (Xue: doesn't know what it is, no use for it). Full removal list now: About, Import NAND Backup, Online System Update, Netplay, Grid Options, Load Wii System Menu (X-Wii only), Install WAD. What remains on the companion: Add Games, Settings, Refresh, Open File, Import Wii Save.
20. X-Cube confirmed: the top "X-Cube" title must also follow the accent color change, same as X-Wii (items 14/15 apply to both apps' top titles).
21. Added mid-build, then refined by Xue: on the TOP screen, move the HERO BACKGROUND up a little bit more, and the title higher (both apps).

## Stage 8 fix list (from Xue's Stage 7 / v15 device test, 2026-12-23)
1. X-Wii top screen: the old top-right "folder area" (where the removed library toolbar items lived) is gone as icons but its empty SPACE is still there — dead space remains, like the items were deleted but the container still takes the room. Remove the container/space entirely so the top screen uses the full area.
2. CONFIRMED WORKING in v15: bottom-screen selection now matches the top showcase (sync bug fixed on device). BUT bottom game covers are still too small for Xue even after the Stage 7 enlargement (100×140) — make them bigger again in Stage 8.
3. Bottom-screen cover title text a little bigger too (with item 2's bigger covers).
4. Switch indicator redesign: replace the centered "L → Bottom | R → Top" text line with two BIG, noticeable corner icons/badges — top-LEFT corner shows "L = Bottom screen", top-RIGHT corner shows "R = Top screen" (Xue re-emphasized during the X-Cube test: bigger and more noticeable). Xue confirmed accent color changing works in v15.
Note: all Stage 8 items apply to BOTH apps (shared library/companion code) — Xue confirmed he expects X-Cube to get the same fixes.
Decision (Xue, v15 test): Import Wii Save STAYS on the bottom screen — it is not reachable through Settings, so removing it would lose the function.
5. Glitch (X-Cube, likely both): the accent-colored text at the VERY TOP-LEFT corner has a lot of missing/clipped text. (Xue first located it "under the accent color," then clarified: top-left corner.) Confirmed again on X-Cube with long accent names — "GameCube Purple" writing is cut off. Note this may be the same top-left build-number text as item 8 — removing it may resolve this too; builder to check what text lives at the top-left and make sure nothing there is clipped.
6. Top screen up a little MORE: Stage 7 raised the hero background/title, but Xue wants the top screen (hero background + title area) moved up a bit further still — and the title in particular a little higher.
7. APPROVED by Xue ("Let's try that"): live/animated wallpaper behind the library, "like the Nintendo Switch settings live wallpaper at the back". Caveat noted to Xue: Pepper can't bundle Nintendo's own wallpaper art — route is a user-supplied animated file (picker like menu music) and/or an original built-in animated effect.
8. Remove the build number shown at the top-left corner of the top screen entirely (Xue first said move it, then corrected: remove it).
9. Move Settings to the BOTTOM screen: Xue wants the settings themselves to open/display on the bottom screen instead of the top (today the bottom only has a Settings button; the Settings UI opens on top). Builder to find the cleanest way to present the settings UI on the secondary display.
10. Device report (v15): in-game, L2/R2 work but L1/R1 do nothing in the game Xue was testing. Xue's decision: REMOVE the L1/R1 mappings entirely — ZL = L2 only, ZR = R2 only (drop the `Button L1` / `Button R1` alternatives from the Thor Classic profile bindings).
11. Add a Home button for Wii (X-Wii) on the BOTTOM in-game panel, placed where "Enable Cheats" sits (same area of the panel). Make the Home button WIDER than the other two items there (Enable Cheats and the accent color control). Also move the accent color control in the panel down to the bottom area as well (Xue: "move the color accent to the bottom as well").
12. BUG (X-Cube, v15): ALL game covers are missing their art (Xue confirmed: all of them). Priority — covers worked before. If it can't be pinned from the diff, next step is the adb logcat capture before blind changes. Xue also re-confirmed for X-Cube specifically: settings on the bottom screen (item 9) and bigger covers + bigger text (items 2/3) — "they're really small" there too.
13. Remove ONLY Open File from the bottom companion (Xue corrected himself: KEEP Add Games, remove Open File — they do the same thing, one is enough).
14. Remove the Reset button from the X-Cube bottom in-game panel (Xue, during X-Cube game test).
15. Remove the VSync toggle from the X-Cube bottom in-game panel too (with the Reset removal, item 14).
16. BUG (v15 test): Xue's arcade Mario games (Mario Kart Arcade GP titles, Triforce, in X-Cube) worked before but now hang at the game's camera check on boot ("checking for cameras"). BOTH arcade games fail; regular GameCube games still work (Pokémon tested fine) — so it's Triforce-specific, not a general launch break. Xue asked for this kept as a note/reminder — it is, here and in the project notes.
17. BUG (v15, same session as item 16): pressing Back while Arcade GP was stuck froze the game and the BOTTOM SCREEN DISAPPEARED (companion display vanished). Builder to check the companion Presentation lifecycle on freeze/back.
18. FINAL BUILD rename (Xue, corrected): when the final build is done, the Wii app's name becomes "XW" (not XXW) and the GameCube app's name becomes "XC". Display name/label change — keep the package IDs (com.xue.xwii / com.xue.xcube) unchanged so installs stay in-place updates and saves/settings carry over.

## Stage 9.2 fix list (from Xue's v18 Thor test, 2026-12-24 ~01:57–02:15 CST) — versionCode 19
1. **Remove the Accent button from the bottom companion (both apps).** Accent selection lives in Settings only (the picker is already at Settings → Interface). Bottom companion row becomes: **Settings on the LEFT, Add Games on the RIGHT.** (The bottom-screen accent tap was also glitching the bottom screen out to the Android app drawer — removing the button removes that path; if the glitch lives in shared accent-cycling code, fix the root cause too.)
2. **Remove the leftover line on the top main screen (both apps)** — the thin line that still indicates the removed folder/tab location. No folder exists; the line goes.
3. **L2 / R2 game cycling (both apps, library):** L2 moves the game selection LEFT, R2 moves it RIGHT, cycling through the covers. Show it: add the L2/R2 detail to the **top screen's corner badges**, and add **small** L2/R2 labels at the **bottom screen's top-left and top-right** corners.
4. **X-Wii in-game Home button:** remove the "Home" text label; show ONLY the house icon, **centered** in the button.
5. **Special Edition White preset (both apps):** it currently renders black with a white outline on device. It must render **WHITE with a grayish shadow/outline** (the 3D popped look, like the Home house glyph).
6. **In-game panel theming (both apps):** the in-game bottom panel must follow the selected theme/accent — on device it is just black with white outlines regardless of theme. Theme it like the library companion.
Context: v18 first game launch crashed once, second try worked — no logcat available; note only, do not chase blindly.

## Stage 9.2 — DELIVERED 2026-12-24 ~02:51 CST (versionCode 19) — Thor test still pending

Built from the Stage 9.1 (v18) source state in the dolphin-official tree.
First combined build attempt was OOM-killed by the sandbox (FG-0's Gradle/Kotlin
daemons were still resident); the retry built one flavor at a time with a
project-private Gradle home (~/workspace/dolphin-split/.gradle-home-9.2/,
--max-workers=1, capped daemon/Kotlin heaps) — BUILD SUCCESSFUL for both
flavors (X-Wii 11m 50s, X-Cube 7m 20s; full logs:
logs/stage9-2-gradle-xwii.log / logs/stage9-2-gradle-xcube.log, narrative in
logs/stage9-2.log). The FG-0 tree and its build were never touched.
Deliverables in ~/workspace/your_files/ (fresh, re-verified after copy):
- X-Wii.apk — 15,722,637 B, sha256 87e08bc51f9f69ef25be1c7e4f4bbef759155fc0c4eb368a1aee2073b28ba121
- X-Cube.apk — 15,708,346 B, sha256 9af9d8259f8b6e0c2b328531e801ad264a3a0c6ecc5874c205d5f40a813f7eef
aapt2 badging: com.xue.xwii / com.xue.xcube, versionCode 19, labels XW / XC,
arm64-v8a only. apksigner verify (build-tools 37.0.0, peppermini keystore):
Verifies, v2 + v3 schemes true, signer cert SHA-256
68f5c96e8dde4b49f00017dc4ad46d4a7841d251da1963e594a1d7255fd64e76 — identical to
Stages 1–9.1, so both install as in-place updates over v18. Packaged checks:
Thor Classic.ini inside X-Wii.apk still carries the Stage 9 bindings
(ZL = `Button L1`, ZR = `Button R1`); ic_home_house present in X-Wii,
ic_panel_emblem in X-Cube; libmain.so sha256 37857c16... — identical to the
Stage 9 mainline native library, so no FG-0 content and no native changes.
No cheat codes bundled. FG-0 NOT included.

Per-item results (all at code/build level; runtime behavior awaits Xue's
Thor test):
1. Accent button REMOVED from the bottom companion (both apps); the row is
   now [Settings | Add Games] (Settings left, Add Games right). Accent
   selection lives in Settings -> Interface only, per the standing rule.
   The in-game panel keeps its own accent switcher (different control, not
   in this item's scope). ROOT-CAUSE FIX for the app-drawer glitch: the
   accent tap path (cycleAccent -> refreshAccent -> rebuildPresentation)
   DISMISSED the bottom Presentation and showed a new one; in between, the
   Thor's bottom display fell back to its own launcher, and a failed
   re-show stranded it there. Accent changes now swap the content INSIDE
   the still-showing window (new PanelPresentation.rebuildContent() via
   setContentView); dismiss-and-reshow remains only as a fallback when no
   presentation is currently showing. This fixes the same glitch path for
   the Settings picker and the panel switcher too.
2. Leftover line REMOVED (both apps): it was the TabLayout selected-tab
   indicator (3dp strip) in activity_main.xml — the tabs themselves have
   carried no text/icons since Stage 4/9, so the indicator was the only
   visible artifact. app:tabIndicatorHeight is now 0dp; the tab strip
   renders nothing at all. The pager and its single page are untouched.
3. L2/R2 game cycling (both apps, library): L2 = previous game,
   R2 = next game, wrapping around the cover list. Routed in
   MainActivity.dispatchKeyEvent BEFORE the bottom-control branch, so it
   works whether or not the bottom screen has control, and also via the
   panel's own key handler when bottom control is active (both call the
   new DualScreenPanel.cycleGameSelection()). Cycling enters bottom
   control in cover-grid mode if it wasn't active (same as tapping a
   cover), moves the selection, scrolls the grid, and updates the top
   showcase; with an empty library the press falls through untouched.
   Display: the top corner badges now read "L = Bottom screen /
   L2 = Previous game" and "R = Top screen / R2 = Next game" (two lines
   each); the bottom screen gets SMALL (10sp) badge-backed labels in its
   top corners: "L2 = Prev Game" (left) and "Next Game = R2" (right).
   Key events only — Xue's Stage 8/9 tests proved the Thor triggers emit
   Button L2/R2 keycodes on the digital click; analog axes untouched.
4. X-Wii Home button: house glyph ONLY, centered in the pill — the "Home"
   text label is gone (empty label + compound drawable, padding 0; the
   spoken name stays as the content description). pressHome() behavior
   unchanged.
5. Special Edition White now renders as itself: new restingBadgeDrawable()
   — a white pill face with a 1dp gray stroke over a solid gray pill
   offset 3dp down (the shadow edge — the same popped 3D treatment as the
   Home house glyph) — plus dark text (#212121), used for every resting
   button in both modes when the preset is active. Focus-restore in
   applyFocusHighlight() uses the same resting style. The touchpad/emblem
   boxes (outlinedBox) take a white fill for this preset, and their text /
   emblem tint switch to dark/gray so nothing is white-on-white. (The
   preset's focus fill was already white+gray+dark in Stage 9.1; the
   black came from the shared black badge drawable every resting button
   wore.)
6. In-game panel themed: makeButton() gives PANEL-mode buttons an
   accent-dim pill fill (badge geometry kept) for every non-special
   preset, and setPillColor()'s non-focused branch uses a darker shade of
   the same dim color so the darker stand-apart groups (X-Wii controller
   profiles; X-Cube Widescreen/Aspect/Show FPS) still stand apart; the
   panel root background is now a deep shade (x0.22) of the accent dim
   instead of flat black. The focused button keeps the full accent fill.
   Companion buttons keep the literal badge look, matching the top
   screen's corner badges as Stage 9.1 specified.

Test priorities for Xue: (a) change the accent from Settings -> Interface —
the bottom screen must stay in the app the whole time (the drawer glitch
path is rebuilt in place now); (b) the thin line should be gone from the
top screen in both apps; (c) L2/R2 cycle games in the library, with the new
badge text up top and the small labels on the bottom screen; (d) X-Wii
in-game Home button shows just the house; (e) pick Special Edition White —
buttons should be white pills with a gray edge; (f) the in-game panel
should wear the selected theme's color, not plain black.

## Deliverable file names (Xue, 2026-12-24 ~03:15 CST)
From now on the download files are named **XW.apk** and **XC.apk** (matching the app names) — deliver future builds to ~/workspace/your_files/XW.apk and ~/workspace/your_files/XC.apk. The Stage 9.2 v19 files were renamed in place on 2026-12-24 (hashes unchanged: XW 87e08bc5…, XC 9af9d825…).

## Next-stage items from Xue's v19 Thor test (2026-12-24 ~03:16–03:19 CST)
1. FIX L2/R2 library cycling (dead on device in v19, BOTH apps): R2 moves the highlight RIGHT / scans to the next game, L2 moves LEFT — navigation only, no launching. Must actually work on the Thor.
2. Top-screen corner badges: remove the L2/R2 text — badges go back to "L = Bottom screen" / "R = Top screen" only. Bottom screen's small L2/R2 labels stay. (The earlier "make badges smaller" idea is cancelled.)
3. Bake in default settings (both apps): Vulkan backend, 2x internal resolution, Hybrid Ubershaders, Compile Shaders Before Starting ON, Dual Core ON.
4. Default accent = Special Edition White (both apps) — Xue tried it in v19 and liked it.
5. Special Edition White highlight fix: when the white preset is active, the selection highlight must be LIGHT RED (white-on-white is invisible). Applies wherever the accent drives the highlight/focus.
6. UI navigation sound effects: play a short sound when moving the D-pad / changing the selected game in the library (both apps). Synthesized original sounds only, no bundled recordings.
7. Confirm sound effect: a distinct short sound when clicking/selecting (confirming) an item, in addition to item 6's move sound (both apps).
8. Built-in SFX pack: include several original synthesized sound effects (Pepper-made) and a Settings picker so the user can choose which sound plays for move and which for confirm (both apps).
9. Wallpaper visibility: add Settings options to BLUR or fully HIDE (invisible) the game cover and hero art on the top screen so the library wallpaper / user-picked background shows through (currently the art covers ~98% of it). Both apps.
10. Theme list order: move the Special Edition White accent preset to the TOP of the accent/theme list in Settings → Interface (first option). Both apps.
11. Home icon position bug (v19 device): in the X-Wii in-game bottom panel the Home house icon renders all the way to the LEFT instead of centered. Fix so it sits dead center.

STANDING RULE (Xue, restated 2026-12-24): any change named for one flavor applies to BOTH XW and XC, except platform-inherent items, and except when Xue specifically says a change is ONLY for one app.
12. Theme application bug: changing the theme in Settings → Interface currently only changes the highlight color. The whole bottom screen UI must take the theme (buttons, panels, background), same as the top. Both apps.
13. Move the bottom screen's hint/description line ("Tap a cover to show it up top. Tap it again to play. Long-press a cover for artwork options.") from the top of the bottom screen to the very bottom. Both apps.
14. Remove the top tab entirely (both apps): v19 only hid the tab indicator line — the tab itself is still there and still focusable/selectable (disc-colored selection shows when navigated to). Remove the tab bar/pager tab completely so there is no selectable area at the top of the main screen.

## Stage 9.4 fix list (from Xue's v20 Thor test, 2026-12-24 ~04:38–04:58 CST) — versionCode 21
GO given 2026-12-24 ~04:58 CST. BOTH apps (mirror rule) unless noted.
1. DELETE the top-screen L/R corner badges AND remove the L/R control-switching action entirely. No more L/R screen switching.
2. Library cycling moves from L2/R2 to L1 (previous game) / R1 (next game) — digital buttons (KEYCODE_BUTTON_L1/R1). Bottom-screen corner labels change from L2/R2 to "L1 = Prev Game" / "Next Game = R1".
3. Remove the BLUR option from the Hero Art setting (keep Show / Hide).
4. DELETE all 7 current UI sounds (Blip/Tick/Pop/Sweep/Chime/Ding set — Xue: "they all suck"). Design a NEW, distinctive, non-generic synthesized pack. The game-SELECT/confirm sound must be a MAGIC effect (sparkly magical chime). Keep separate Move and Confirm pickers in Settings with the new pack + Off.
5. Top screen cover: a little SMALLER, CENTERED. Game title at the TOP of the top screen, centered with the cover. Title and cover must NOT overlap.
6. Remove the "Enable Cheats" button from the bottom in-game panel; per the standing removal rule, Enable Cheats goes under Settings (both apps). In its place add a "Bottom Screen Sleep" button: turns the bottom screen off (black); touching the bottom screen wakes it back up.
7. Add a BLACK accent preset. When the black accent is active, button/panel TEXT stays WHITE.
8. Add an EXIT button on the bottom in-game panel — one tap exits the emulation. Both apps.
Deliverables: ~/workspace/your_files/XW.apk and XC.apk, versionCode 21, peppermini signer, arm64 only. Log: logs/stage9-4.log. No cheat codes bundled; no FG content (mainline native lib).
