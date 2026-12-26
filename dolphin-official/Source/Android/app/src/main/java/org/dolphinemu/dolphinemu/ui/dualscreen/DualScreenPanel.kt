// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.ui.dualscreen

import android.app.Activity
import android.app.Presentation
import android.content.ContentValues
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import androidx.core.content.ContextCompat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.dolphinemu.dolphinemu.NativeLibrary
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.databinding.CardGameCompactBinding
import org.dolphinemu.dolphinemu.dialogs.GamePropertiesDialog
import org.dolphinemu.dolphinemu.features.input.model.InputOverrider
import org.dolphinemu.dolphinemu.features.input.model.controlleremu.EmulatedController
import org.dolphinemu.dolphinemu.features.settings.model.BooleanSetting
import org.dolphinemu.dolphinemu.features.settings.model.IntSetting
import org.dolphinemu.dolphinemu.features.settings.model.NativeConfig
import org.dolphinemu.dolphinemu.features.settings.ui.MenuTag
import org.dolphinemu.dolphinemu.features.settings.ui.SettingsActivity
import org.dolphinemu.dolphinemu.model.GameFile
import org.dolphinemu.dolphinemu.services.GameFileCacheManager
import org.dolphinemu.dolphinemu.ui.platform.AppVariant
import org.dolphinemu.dolphinemu.utils.AccentColors
import org.dolphinemu.dolphinemu.utils.CoilUtils
import org.dolphinemu.dolphinemu.utils.CustomArt
import org.dolphinemu.dolphinemu.utils.DirectoryInitialization
import org.dolphinemu.dolphinemu.utils.Log
import org.dolphinemu.dolphinemu.utils.UiSounds
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.abs

/**
 * X-Wii / X-Cube: dual-screen companion for the AYN Thor's bottom screen.
 *
 * Two modes, both shown as an Android Presentation on the secondary
 * display whenever one exists:
 * - COMPANION (Stage 4, hosted by MainActivity): a branding screen shown
 *   while the app is in the library, so the bottom screen never sits dark
 *   while the app is open.
 * - PANEL (Stage 3, hosted by EmulationActivity): the in-game control
 *   panel - live FPS / VPS / speed readout, one-tap controller layout
 *   switching (X-Wii), save/load state, pause/resume, screenshot,
 *   settings shortcut, and disc swap (X-Cube).
 *
 * Stage 9.1 changes:
 * - SETTINGS REVERTED to the top screen: Stage 9's own-task
 *   bottom-display launch FAILED Xue's device test (tap Settings ->
 *   delay, Settings lands on the bottom display, the TOP display
 *   still loses the app). launchSettings() is a plain main-display
 *   launch again and SettingsActivity.launchOnDisplay is deleted.
 * - COMPANION: the last action button (Import Wii Save) is removed;
 *   per Xue's standing rule it moved into Settings, and Refresh
 *   Library (removed in Stage 9) joins it there. The companion now
 *   has only the Add Games / Settings / Accent row.
 * - COMPANION: covers a little bigger again - 140x196 art, 152dp
 *   title, ~164dp columns.
 * - COMPANION: the browser hint line is centered horizontally.
 * - COMPANION: controller buffer - leaving the cover grid's bottom
 *   row for the menu row now takes TWO consecutive down-presses
 *   (the first is absorbed), so scrolling can't overshoot into
 *   Settings; one up-press from the menu still returns to the
 *   grid's bottom row.
 * - BADGE STYLE (both modes, both apps): every button made by
 *   makeButton - the companion's Add Games / Settings / Accent
 *   row AND all in-game panel buttons - wears the top screen's
 *   corner-badge look EXACTLY: the literal bg_switch_badge
 *   drawable (translucent-black pill, 16dp corners, thin light
 *   stroke) + bold white text. Controller focus swaps in an
 *   accent-filled pill of the same geometry; the stand-apart
 *   groups (X-Wii controller-profile buttons, X-Cube's
 *   Widescreen / Aspect Ratio / Show FPS toggles) get the darker
 *   badge fill (badgeFillDark).
 * - NEW ACCENT PRESET: "Special Edition White" - a seventh accent
 *   (white with a gray outline / raised feel; see AccentColors).
 *   Pickable in Settings and through the Accent buttons like the
 *   other six; shape-drawing accent sites use its gray edge
 *   (getAccentOutline), and its focused pill pairs the white fill
 *   with dark text.
 * - PANEL (X-Wii): the Home button carries an original house
 *   glyph (ic_home_house: white house, gray outline + offset
 *   shadow edge, raised 3D look, Wii menu style - drawn for this
 *   app, no Nintendo asset) left of its "Home" label. X-Cube's
 *   panel has no Home button, so nothing there.
 *
 * Stage 9.2 changes:
 * - COMPANION: the Accent button is REMOVED (item 1) - accent
 *   selection lives in Settings only, per Xue's standing rule.
 *   The menu row is now [Settings | Add Games] (Settings LEFT,
 *   Add Games RIGHT). The in-game panel keeps its own accent
 *   switcher (X-Wii cheats row); it is not the companion button
 *   this item removes.
 * - ACCENT GLITCH ROOT FIX (item 1): tapping a bottom-screen
 *   accent button rebuilt the presentation by DISMISSING it and
 *   showing a new one; while no presentation exists the Thor's
 *   bottom display falls back to its own launcher (the Android
 *   app drawer Xue landed in), and any hiccup in the re-show
 *   strands it there. rebuildPresentation() now swaps the
 *   CONTENT inside the still-showing window (setContentView) -
 *   the presentation is never dismissed for an accent change.
 *   The stop()+start() path remains as a fallback only.
 * - L2 / R2 GAME CYCLING (item 3, COMPANION): L2 moves the cover
 *   selection LEFT, R2 RIGHT, wrapping around at both ends; the
 *   top hero and the companion background follow through the
 *   existing focus-follow path. MainActivity routes the presses
 *   here from anywhere in the library (entering bottom control
 *   in grid mode when needed). The top screen's corner badges
 *   now also say what L2/R2 do, and SMALL L2/R2 labels sit in
 *   the bottom screen's own top corners.
 * - PANEL (X-Wii, item 4): the Home button loses its "Home" text
 *   label - the house glyph alone, centered in the pill (the
 *   spoken label stays as the content description).
 * - SPECIAL EDITION WHITE (item 5): the preset no longer renders
 *   as the black badge pill with a light outline. Its resting
 *   buttons are WHITE pills with a gray outline and a gray
 *   shadow edge offset below the face - the same raised 3D
 *   construction as the Home house glyph - with dark text; its
 *   stand-apart groups take the light-gray dim fill, and the
 *   touchpad / emblem box takes a white fill with the gray
 *   outline. See restingBadgeDrawable().
 * - PANEL THEMING (item 6): in PANEL mode the buttons now take
 *   an accent-dim fill (badge geometry kept) and the panel root
 *   a deep shade of the dim color, so the in-game panel follows
 *   the selected theme instead of staying black with white
 *   outlines for every preset. The companion keeps the literal
 *   badge look Xue approved in Stage 9.1.
 *
 * Stage 9.4 changes:
 * - NO MORE L/R SWITCHING (item 1): the Stage 6 control-switching
 *   action is removed entirely - L1 no longer enters bottom
 *   control, R1 no longer returns from it, and the top screen's
 *   corner badges are deleted. Bottom-screen controller focus is
 *   engaged only by L1/R1 cycling itself; B still hands focus
 *   back (until Stage 9.7 - see below). In-game L/R were never
 *   touched by any of this.
 * - CYCLING ON L1/R1 (item 2): library game cycling moves from
 *   L2/R2 to L1 (previous) / R1 (next), digital keycodes only -
 *   the Stage 9.3 analog trigger-axis path is removed. The
 *   companion's small corner labels now read "L1 = Prev Game" /
 *   "Next Game = R1".
 * - PANEL (item 6): the Enable Cheats button is REMOVED from the
 *   in-game panel (both apps). The master toggle itself was
 *   never panel-only: it lives in Settings -> Config -> General
 *   (upstream SwitchSetting for MAIN_ENABLE_CHEATS), so per the
 *   standing companion-removal rule it stays available under
 *   Settings. In its place: a "Bottom Screen Sleep" button -
 *   the panel content is swapped for a full-screen black view
 *   inside the still-showing window, and the next touch on the
 *   bottom screen rebuilds the panel (wake).
 * - PANEL (item 8): an Exit button joins the main row's right
 *   column (both apps) - one tap calls
 *   NativeLibrary.StopEmulation(), the same exit path as the
 *   emulation menu's Exit item.
 * - BLACK ACCENT (item 7): eighth preset (AccentColors.BLACK) -
 *   pure black fills with a near-black dim shade; resting text
 *   stays WHITE (restingTextColor already returns white for
 *   every preset except Special Edition White).
 *
 * Stage 9.6 changes:
 * - A NO LONGER ACTIVATES (item 1, COMPANION): the physical A
 *   button is removed from the bottom-control key handler. It
 *   was the companion's activate key (Stage 6: "A activates"),
 *   and everything it activated lands on the TOP screen - a
 *   focused cover selects, then launches, the game up top, and
 *   the Settings / Add Games buttons open on the main display -
 *   so pressing A while browsing the bottom screen controlled
 *   the top screen. Xue's v22 test: A must not do that. While
 *   bottom control is active, A now does nothing (MainActivity
 *   swallows it so it can't reach the top screen behind the
 *   panel either); activation is by touch (tap a cover to
 *   select, tap again to play; tap buttons) or DPAD_CENTER,
 *   which keeps its Stage 6 activate role. B still hands focus
 *   back, and in-game A is untouched (EmulationActivity never
 *   forwards keys here; the X-Wii touchpad tap is a touch path,
 *   not the A button).
 *
 * Stage 9.7 changes:
 * - B = SELECT (item 1, COMPANION): Xue's v23 test - in bottom
 *   control NO face button selected (B handed focus back, X/Y
 *   did nothing, A was swallowed). B now calls activateFocus(),
 *   the same activation as a tap / DPAD_CENTER: on a cover it
 *   selects (top hero follows), on the same cover again it
 *   launches, on a button it clicks it. B no longer hands focus
 *   back to the top screen (exitBottomControl is removed);
 *   bottom control ends when the panel stops. Outside bottom
 *   control B is stock, and in-game B is untouched.
 * - A UNCHANGED (item 2): A keeps its v23 behavior - swallowed
 *   while bottom control is active, stock elsewhere (Xue: A
 *   closes the game/view, and he is fine with it). The Stage
 *   9.6 fix stands: A never activates from the bottom panel.
 * - HINT PILLS (item 3, COMPANION): two SMALL badge pills sit
 *   right below the top corner cycling labels - "B = Select"
 *   under the L1 label (top-left), "A = Close" under the R1
 *   label (top-right) - same 10sp badge style/size as the
 *   cycling labels, top offset measured off the labels so they
 *   sit directly underneath at any font scale. Xue: small
 *   icons only, not big.
 * - The engage toast now reads "Controlling the bottom screen
 *   - B selects" (companion_control_bottom).
 *
 * Stage 9.8 changes (supersede the 9.7 items above):
 * - A = SELECT (item 1, COMPANION): Xue's v24 device test came
 *   back the exact opposite of 9.7 - A selected, B did nothing -
 *   so the scheme is simplified: A calls activateFocus() (the
 *   tap / DPAD_CENTER path) while bottom control is engaged and
 *   is fully consumed by the panel; ENTER / NUMPAD_ENTER are
 *   routed to the same activation (the audit in
 *   logs/stage9-8.log: the Thor's face buttons do not arrive
 *   under their standard BUTTON_A/B keycodes).
 * - B DELETED (item 2): no branch, no role, no hint - B is
 *   silently consumed by the host while bottom control is
 *   active and is stock outside it.
 * - HINT PILL (item 3): the "B = Select" pill is DELETED
 *   outright; one pill remains, "A = Select", in the top-right
 *   spot under the R1 label. The engage toast reads "...A
 *   selects".
 * - SILENCE MIGRATION (item 4): a one-time DirectoryInit-
 *   ialization migration (xStage98Applied) forces the Sound
 *   Effects and Menu Music volumes to 0 on existing installs
 *   too - 9.7's zero defaults never reached stored values.
 *
 * Stage 9.8 HOTFIX (versionCode 26, 2026-12-24) - supersedes
 * the A/B reading in the 9.8 block above:
 * - A/B KEYCODE SWAP (COMPANION): Xue's v25 device test proved
 *   the Thor's face buttons arrive SWAPPED in this input path:
 *   v24's activate branch was KEYCODE_BUTTON_B and his
 *   PHYSICAL A selected while physical B was inert; v25's
 *   branch is KEYCODE_BUTTON_A and now physical A is inert
 *   while physical B selects. The only consistent mapping:
 *   physical A -> KEYCODE_BUTTON_B, physical B ->
 *   KEYCODE_BUTTON_A. The panel's activate branch therefore
 *   routes KEYCODE_BUTTON_B (physical A selects);
 *   KEYCODE_BUTTON_A (physical B) has no branch and is inert
 *   while engaged. DPAD_CENTER / ENTER / NUMPAD_ENTER still
 *   activate. The "A = Select" pill is physically accurate
 *   again; stock behavior outside bottom control unchanged.
 * - LAUNCH AUTO-ENGAGE: MainActivity engages bottom control
 *   silently right after launch (engageBottomControl), so the
 *   D-pad works from the start. In v25 nothing held controller
 *   focus until L1/R1 was pressed - the top screen on the Thor
 *   is a hero showcase with no focusable list (Stage 6 hides
 *   the grid when a presentation display exists), so the
 *   panel's controller focus is the only D-pad surface.
 * - D-PAD HANDOFF: DPAD_DOWN while disengaged engages the
 *   panel (MainActivity dispatch); DPAD_UP at the panel's top
 *   edge disengages back to the top screen
 *   (disengageBottomControl). L1/R1 cycling unchanged.
 * - The XW v25 launch crash could NOT be reproduced or
 *   root-caused from the sandbox (full audit in
 *   logs/stage9-8-hotfix.log); v26 is a full CLEAN rebuild so
 *   no incremental state from the OOM-interrupted 9.8 build
 *   lineage carries over.
 *
 * Stage 9.3 changes:
 * - L2/R2 CYCLING FIX (item 1, PRIORITY): v19's keycode routing
 *   never fired on the Thor. The keycode path stays (panel key
 *   handler + MainActivity), and MainActivity now ALSO turns
 *   analog trigger axes into cycling; every path logs under
 *   [L2R2Cycle], and cycleGameSelection() logs its own entry /
 *   exit reasons, so one logcat capture settles what the Thor
 *   actually sends. A successful cycle plays the move sound.
 * - UI SOUNDS (items 6-8): moving the library selection (D-pad,
 *   stick, L2/R2 cycling) plays the picked move sound and
 *   clicking/selecting a cover or activating a focused button
 *   plays the picked confirm sound (utils/UiSounds - fully
 *   synthesized, Settings pickers, Off available).
 * - SPECIAL EDITION WHITE HIGHLIGHT (item 5): with the white
 *   preset active, the focused pill fill and the focused cover's
 *   frame are LIGHT red (AccentColors.getHighlightColor) and the
 *   selected cover's tint is its lighter red dim - a white
 *   highlight on the white pills was invisible.
 * - THEME APPLICATION (item 12): the companion's buttons now
 *   take the accent-dim pill fill like the panel's (badge
 *   geometry kept) and the companion scrim is tinted with a
 *   deep shade of the accent dim, so changing the theme in
 *   Settings restyles the WHOLE bottom screen - buttons,
 *   panels and background - not just the highlight. (This
 *   supersedes the Stage 9.1/9.2 "companion keeps the literal
 *   black badge" design, per Xue's v19 test.)
 * - HINT LINE (item 13): the browser hint ("Tap a cover to show
 *   it up top...") moves from the top of the companion to the
 *   very bottom, below the Settings / Add Games row.
 * - PANEL (X-Wii, item 11): the Home control is rebuilt as a
 *   FrameLayout wearing the shared pill background with the
 *   house glyph as a dead-center ImageView - the compound
 *   drawable on the old Button rendered at the left edge on
 *   device no matter what the layout asked for.
 *
 * Stage 9 changes:
 * - COMPANION: Refresh button removed (item 3; Import Wii Save is
 *   the only library-action button left). The whole menu (action
 *   rows + Add Games / Settings / Accent row) is pinned to the
 *   BOTTOM edge of the bottom screen, browser above it (item 7;
 *   controller-focus grid transitions flipped to match). The
 *   companion background is now the top screen's hero art for the
 *   selected game, blurred + scrimmed like the hero itself
 *   (item 8).
 * - SETTINGS (item 2): launchOnDisplay now gives Settings its own
 *   task (NEW_TASK | MULTIPLE_TASK) - Stage 8's same-task launch
 *   dragged the host task onto the bottom display and left the top
 *   screen on the Android home screen.
 * - PANEL (X-Wii): bottom row is [Enable Cheats | Home | Accent] -
 *   Home in the CENTER (item 4). The four controller profile
 *   (layout) buttons get a darker shade so the controller switcher
 *   stands out as its own group (item 5).
 * - PANEL (X-Cube): the center emblem box drops the splash logo +
 *   "XC" text for an original neutral vector mark (item 10), and
 *   every quick/system-row toggle auto-sizes its text - "Aspect
 *   Ratio: Stretch to Window" no longer clips (item 11).
 *
 * Stage 8 changes:
 * - COMPANION: Open File button removed (item 13; Add Games stays -
 *   they did the same job). Remaining actions: Refresh, Import Wii
 *   Save. Cover cards enlarged again (124x174 art, ~148dp columns,
 *   title 13sp).
 * - SETTINGS ON THE BOTTOM SCREEN (item 9): both Settings buttons
 *   (companion + panel) now launch SettingsActivity onto THIS
 *   display via launchSettings(); the top screen's own Settings
 *   entries are unchanged.
 * - PANEL (X-Wii, item 11): new Home button (emulated Wii Remote
 *   Home via InputOverrider) in the bottom row, WIDER than its
 *   row-mates; the accent switcher moved from the header into that
 *   row, next to Enable Cheats.
 * - PANEL (X-Cube, items 14/15): Reset button and VSync toggle
 *   removed.
 * - ACCENT LABEL CLIPPING (item 5): both accent buttons auto-size
 *   their text - "Accent: GameCube Purple" no longer runs off.
 * - SELF-HEAL (item 17): a 2s watchdog re-shows the presentation if
 *   the system dismisses it while the host lives (Xue: Back on a
 *   frozen game killed the bottom screen for good). stop() disarms
 *   it, so real teardown never resurrects the panel.
 *
 * Stage 7 changes:
 * - COMPANION: About / Import NAND Backup / Online System Update /
 *   Netplay / Grid Options / Install WAD / Load Wii System Menu
 *   buttons removed (both apps); remaining actions are Refresh,
 *   Open File, Import Wii Save. Cover cards enlarged (100x140 art,
 *   ~124dp columns). New accent quick switcher in the top row.
 * - SYNC FIX: controller focus movement over a cover now reports the
 *   game to the host (top showcase tracks bottom navigation live),
 *   and the library fragment no longer resets the hero to the most
 *   recently played game over the user's pick.
 * - PANEL: pepper + app name removed from the header; an accent
 *   switcher chip sits there instead. X-Wii touchpad center column
 *   widened (weight 1.6 -> 2.0, sides 1.0 -> 0.9).
 * - ACCENT APPLIES LIVE: content is rebuilt in place when the
 *   persisted accent index changes (see refreshAccent); the host
 *   re-tints the library title the same moment via onAccentChanged.
 *
 * Stage 6 changes:
 * - COMPANION: the title lockup (app name + platform name) and the
 *   pepper logo are REMOVED from the layout entirely (Xue: dead weight
 *   on the bottom screen) - the cover browser and buttons take the
 *   whole screen. The library's old top-right menu (Grid Options,
 *   Refresh, Open File, Install WAD, Load Wii System Menu, Import Wii
 *   Save, Import NAND Backup, Online System Update, Netplay, About)
 *   now lives here as compact buttons routed to the same
 *   MainPresenter handlers (via the onMenuAction callback); the top
 *   menu itself is empty. Browser cards are a new compact layout
 *   (76x106 art + one-line title) so more covers fit the short bottom
 *   display. Long-pressing a cover opens the same GamePropertiesDialog
 *   as the top grid's long-press, keeping the CustomArt options
 *   (Replace Cover Art / Set as Library Background / Restore Original
 *   Cover) reachable now that selection lives on the bottom screen.
 * - Controller screen switching (COMPANION only, library only): the
 *   host activity forwards gamepad input while bottom control is
 *   active - L1 (handled by the host) enters it, B or R1 leaves it.
 *   D-pad/stick moves a visible focus highlight across the companion's
 *   buttons and covers, A activates. EmulationActivity never forwards
 *   input, so in-game L/R stay normal game buttons.
 * - Settings-disappears fix: MainActivity no longer dismisses the
 *   companion on pause (see MainActivity.onPause), and [ensureShown]
 *   re-shows a presentation that was dismissed while its host was
 *   covered.
 * - PANEL: rebuilt to fit the bottom display with NO scrolling. The
 *   ScrollView is gone; the window is explicitly set to fill the
 *   display (a wrap-content window is the likely reason the Stage 5
 *   fix build's weight sizing never grew the touchpad: fillViewport
 *   can only stretch the root to the window's height, and the window
 *   was sized by its content); the main row's height is computed in
 *   pixels from the display height minus the exact fixed rows, then
 *   corrected once after layout by the measured delta. Static note
 *   texts were dropped, the stats moved into the header row, the
 *   X-Wii layout buttons are one row of four, and X-Cube's quick rows
 *   are slimmer - the freed height goes to the main row, so the
 *   touchpad finally spans the panel. The computed sizes are logged.
 *
 * Stage 5 changes:
 * - COMPANION gains a cover browser (when the host supplies a games
 *   provider): a scrollable grid of the current tab's covers under the
 *   title card. Tapping a cover selects it (the host points the top
 *   screen's hero at it); tapping the selected cover again launches it.
 *   A dedicated adapter is used instead of the library's GameAdapter,
 *   whose long-click handler casts the view context to FragmentActivity
 *   - a Presentation context is not one.
 * - PANEL main row is sized from the presentation display's height, so
 *   the X-Wii touchpad (and X-Cube's taller buttons) stretch to fill
 *   the panel instead of leaving a gap at the bottom.
 * - X-Cube panel gains a second quick-settings row (internal resolution
 *   cycle, VSync, anisotropic filtering - all three re-read live by
 *   VideoConfig::Refresh(), verified in core source) and a system row:
 *   save-state slot selector (Save/Load use it; slot 1 = Stage 4
 *   behavior), console Reset (NativeLibrary.ResetEmulation, the app's
 *   own reset path), and the master Cheats toggle.
 * - Both panels get the master Cheats toggle
 *   (BooleanSetting.MAIN_ENABLE_CHEATS, persisted via NativeConfig).
 *   Honest live behavior, verified in core source: codes are loaded
 *   once at game boot (PatchEngine::Reload via
 *   SConfig::OnTitleDirectlyBooted) and the loader gates on
 *   AreCheatsEnabled() at that moment, so turning cheats ON mid-game
 *   takes effect from the NEXT launch; turning it OFF stops
 *   already-loaded codes immediately (the per-frame runners check
 *   AreCheatsEnabled() every frame). The toggle's feedback line says
 *   exactly that. No cheat codes are bundled or written by this panel.
 *
 * Stage 4 panel changes:
 * - Accent color comes from AccentColors (the user's picker setting),
 *   not the fixed flavor resource.
 * - Layout is a symmetric grid: title and stats centered, action buttons
 *   in balanced columns flanking a center area.
 * - X-Wii gets a pointer TOUCHPAD in the center: relative-drag movement
 *   drives the Wii IR pointer through Dolphin's existing InputOverrider
 *   mechanism (the same one the on-screen overlay's touchscreen pointer
 *   uses: WIIMOTE_IR_X / WIIMOTE_IR_Y overrides). A tap presses the A
 *   button. No emulation-core behavior is changed.
 * - Layout switching now loads the profile into the RUNNING controller
 *   via EmulatedController.loadProfile (the settings UI's own profile
 *   mechanism). The Stage 3 approach - copying keys into WiimoteNew.ini
 *   and calling ReloadConfig - never reached the running controller and
 *   was overridden by per-game profiles anyway; see stage4.log.
 * - Button taps confirm visibly (feedback line on the panel + a toast on
 *   the main display), and screenshots are also published to the public
 *   Pictures collection so they show up in the gallery.
 *
 * The panel is a companion only: Wii and GameCube are single-screen
 * consoles, so no game view is ever mirrored or moved here.
 *
 * UNVERIFIED on real hardware: whether touch input reaches a
 * Presentation on the Thor was confirmed by Xue for Stage 3 buttons
 * (Save State worked); the touchpad's feel, the companion screen, and
 * the gallery copy still await his Stage 4 device test. If no
 * presentation display exists, this class quietly does nothing.
 */
class DualScreenPanel(
    private val activity: Activity,
    private val mode: Mode = Mode.PANEL,
    private val onAddGames: (() -> Unit)? = null,
    private val onOpenSettings: (() -> Unit)? = null,
    private val gamesProvider: (() -> List<GameFile>)? = null,
    private val onGameSelected: ((GameFile) -> Unit)? = null,
    private val onGameLaunch: ((GameFile) -> Unit)? = null,
    // Stage 6: the companion's library-action buttons (the library's
    // old top-right menu items) report their menu item id here; the
    // host runs the same handler the toolbar menu used.
    private val onMenuAction: ((Int) -> Unit)? = null,
    // Stage 6: notified when controller control of the bottom screen
    // turns on/off, so the host can tell the user (toast).
    private val onBottomControlChanged: ((Boolean) -> Unit)? = null,
    // Stage 7: notified when the accent color is changed from the
    // bottom-screen switcher, so the host can re-tint its own accent
    // surfaces (the library title) immediately.
    private val onAccentChanged: (() -> Unit)? = null
) {
    enum class Mode { PANEL, COMPANION }

    private var presentation: Presentation? = null
    private val handler = Handler(Looper.getMainLooper())

    // Stage 9 (item 8): resolves the hero-default background (most
    // recently played game) - getTimePlayedMs() is a suspend call.
    // Never cancelled: the jobs are one-shot and tiny, and this panel
    // instance is rebuilt in place (stop/start) by refreshAccent, so
    // a cancelled scope would silently kill later resolutions.
    private val panelScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main
    )

    // Stage 8 (item 17): self-heal state. wantShown is true from a
    // successful start() until stop(); while it is true, the watchdog
    // below re-shows the presentation if the system dismisses it
    // behind our back (which is what Xue hit: he pressed Back on a
    // frozen game, the game stayed on the top screen, and the bottom
    // screen vanished for good - nothing ever re-showed it, because
    // the hosts only call ensureShown() on resume and a frozen game
    // produces no resume cycle).
    private var wantShown = false

    private val healthCheck = object : Runnable {
        override fun run() {
            healthCheckTick()
            if (wantShown) {
                handler.postDelayed(this, HEALTH_CHECK_MS)
            }
        }
    }

    private fun healthCheckTick() {
        if (!wantShown) {
            return
        }
        val current = presentation
        if (current != null && current.isShowing) {
            return
        }
        if (activity.isFinishing || activity.isDestroyed) {
            return
        }
        Log.info("[DualScreenPanel] $mode presentation missing (watchdog); re-showing")
        if (current != null) {
            try {
                current.dismiss()
            } catch (ignored: Exception) {
            }
            presentation = null
            browserAdapter = null
            browserRecyclerView = null
            browserEmptyView = null
            companionBackgroundView = null
            companionBackgroundPath = null
        }
        start()
        if (mode == Mode.COMPANION) {
            refreshBrowser()
        }
    }

    private var fpsView: TextView? = null
    private var vpsView: TextView? = null
    private var speedView: TextView? = null
    private var pauseButton: Button? = null
    private var feedbackView: TextView? = null

    // Cover browser state (COMPANION mode, Stage 5).
    private var browserAdapter: BrowserAdapter? = null
    private var browserRecyclerView: RecyclerView? = null
    private var browserEmptyView: TextView? = null
    private var selectedGamePath: String? = null

    // Stage 9 (item 8): the companion's background art - the top
    // screen's hero art for the currently selected game, shown behind
    // the bottom screen's content. companionBackgroundPath is the
    // game path the view currently shows (null = plain black).
    private var companionBackgroundView: ImageView? = null
    private var companionBackgroundPath: String? = null

    // Stage 7: the accent index the current presentation content was
    // built with. refreshAccent() rebuilds the content in place when
    // the persisted setting no longer matches (live accent apply).
    private var builtAccentIndex: Int = -1

    // Stage 7: last game path reported to the host from controller
    // focus movement, so the top showcase tracks bottom navigation
    // without re-firing for the same cover.
    private var lastFocusNotifiedPath: String? = null

    // Save-state slot chosen on the panel (X-Cube system row). The
    // panel's Save/Load buttons use it; it starts at 1, which is exactly
    // the Stage 4 behavior.
    private var stateSlot = 1

    // Controller control of the bottom screen (Stage 6, COMPANION mode
    // only). While active, the host activity forwards gamepad keys and
    // stick motion here; a focus highlight moves across the companion's
    // buttons and covers. Focus is either a button (row/column into
    // focusButtonRows) or a cover (adapter position).
    private var bottomControl = false

    // Stage 9.4 (item 6): true while the in-game panel's content is
    // swapped for the black sleep view (see sleepBottomScreen()).
    private var bottomScreenAsleep = false
    private var focusButtonRows: List<List<Button>> = emptyList()
    private var focusIsGrid = false
    private var focusRow = 0
    private var focusCol = 0
    private var focusGridPosition = 0
    // Stage 9.1: one-press buffer between the cover grid's bottom
    // row and the menu row below it - the first down-press there is
    // absorbed, the second consecutive one drops into the menu (see
    // moveFocus). Any other movement disarms it.
    private var gridDownBufferArmed = false
    private var stickArmedX = true
    private var stickArmedY = true

    private val feedbackClearer = Runnable { feedbackView?.text = "" }

    private val statsTicker = object : Runnable {
        override fun run() {
            updateStats()
            handler.postDelayed(this, STATS_INTERVAL_MS)
        }
    }

    // Touchpad state (X-Wii panel mode only). The cursor position is kept
    // in the same normalized coordinates InputOverlayPointer produces:
    // x right-positive, y down-positive, roughly [-1, 1].
    private var touchpadRegistered = false
    private var touchpadCursorX = 0f
    private var touchpadCursorY = 0f
    private var touchpadLastX = 0f
    private var touchpadLastY = 0f
    private var touchpadDownTimeMs = 0L
    private var touchpadMovedPx = 0f

    /** The Wii Remote the touchpad/layout buttons act on (1 = index 0). */
    private val wiimoteIndex: Int
        get() = (IntSetting.MAIN_OVERLAY_WII_CONTROLLER.int - 4).coerceIn(0, 3)

    fun start() {
        if (presentation != null) {
            return
        }
        val displayManager =
            activity.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        val displays = displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
        if (displays.isEmpty()) {
            Log.info("[DualScreenPanel] No presentation display found; nothing shown")
            return
        }
        val display = displays[0]
        try {
            val panel = PanelPresentation(activity, display)
            // Stage 8 (item 17): log system-side dismissals so a logcat
            // capture shows the exact moment the bottom screen is
            // taken away; the watchdog then brings it back.
            panel.setOnDismissListener {
                if (wantShown) {
                    Log.info(
                        "[DualScreenPanel] $mode presentation dismissed " +
                            "while still wanted; watchdog will re-show it"
                    )
                }
            }
            panel.show()
            presentation = panel
            wantShown = true
            handler.removeCallbacks(healthCheck)
            handler.postDelayed(healthCheck, HEALTH_CHECK_MS)
            if (mode == Mode.PANEL) {
                handler.post(statsTicker)
            }
            Log.info("[DualScreenPanel] $mode shown on display ${display.displayId} (${display.name})")
        } catch (e: Exception) {
            Log.error("[DualScreenPanel] Failed to show $mode: $e")
        }
    }

    fun stop() {
        // Stage 8 (item 17): disarm the watchdog FIRST, so a real
        // teardown (host destroyed / game exited) never resurrects
        // the presentation.
        wantShown = false
        handler.removeCallbacks(healthCheck)
        handler.removeCallbacks(statsTicker)
        handler.removeCallbacks(feedbackClearer)
        unregisterTouchpad()
        bottomControl = false
        bottomScreenAsleep = false
        try {
            presentation?.dismiss()
        } catch (ignored: Exception) {
        }
        presentation = null
        browserAdapter = null
        browserRecyclerView = null
        browserEmptyView = null
        companionBackgroundView = null
        companionBackgroundPath = null
        focusButtonRows = emptyList()
    }

    /**
     * Stage 6: re-shows the presentation if it was dismissed while the
     * host activity stayed alive (Android can drop a Presentation when
     * its owner is covered by another activity, e.g. Settings). Called
     * from the hosts' onResume. No-op when the presentation is up.
     */
    fun ensureShown() {
        val current = presentation ?: return
        if (current.isShowing) {
            // Stage 7: still up - but the accent may have changed
            // while the host was covered (e.g. picked in Settings).
            refreshAccent()
            return
        }
        Log.info("[DualScreenPanel] $mode presentation was dismissed; re-showing")
        try {
            current.dismiss()
        } catch (ignored: Exception) {
        }
        presentation = null
        browserAdapter = null
        browserRecyclerView = null
        browserEmptyView = null
        companionBackgroundView = null
        companionBackgroundPath = null
        start()
        if (mode == Mode.COMPANION) {
            refreshBrowser()
        }
    }

    /**
     * Stage 7: live accent apply. The panel/companion surfaces bake
     * the accent color in when their content is built; if the
     * persisted setting has changed since then (Settings picker, or
     * the bottom-screen switcher), rebuild the content in place so
     * the new color shows immediately - no app relaunch. Called from
     * [ensureShown] (both hosts call it on resume) and directly by
     * the accent switcher.
     */
    fun refreshAccent() {
        if (presentation?.isShowing != true) {
            return
        }
        if (builtAccentIndex == AccentColors.selectedIndex()) {
            return
        }
        Log.info(
            "[DualScreenPanel] Accent changed " +
                "($builtAccentIndex -> ${AccentColors.selectedIndex()}); rebuilding $mode live"
        )
        rebuildPresentation()
    }

    /** Tears the presentation down and shows it again from scratch. */
    private fun rebuildPresentation() {
        val panel = presentation as? PanelPresentation
        if (panel != null && panel.isShowing) {
            // Stage 9.2 (item 1, root fix): swap the content inside
            // the STILL-SHOWING window instead of dismiss + re-show.
            // The old path left the Thor's bottom display with no
            // presentation at all for the length of the rebuild -
            // it falls back to its own launcher (the Android app
            // drawer Xue landed in when he tapped Accent) - and a
            // failed re-show stranded it there. The window now
            // never goes away during an accent change.
            if (mode == Mode.COMPANION) {
                // The builder creates a fresh background view;
                // forget the path the OLD view was showing or
                // updateCompanionBackground() would no-op against
                // it and leave the new view blank.
                companionBackgroundPath = null
            }
            panel.rebuildContent()
            if (bottomControl) {
                // The rebuilt views start un-highlighted; redraw
                // the controller focus where it was.
                applyFocusHighlight()
            }
            if (mode == Mode.COMPANION) {
                refreshBrowser()
            }
            return
        }
        stop()
        start()
        if (mode == Mode.COMPANION) {
            refreshBrowser()
        }
    }

    /**
     * Stage 7: the in-game panel's accent switcher (the companion's
     * own Accent button is REMOVED in Stage 9.2 - accent selection
     * lives in Settings; this panel switcher is a separate control
     * Xue kept). Cycles the presets, persists through the same
     * MAIN_ACCENT_COLOR setting the Settings picker uses, applies
     * live on this screen, and notifies the host so the top
     * screen's accent surfaces follow at once.
     */
    private fun cycleAccent() {
        val next = (AccentColors.selectedIndex() + 1) % ACCENT_NAME_IDS.size
        IntSetting.MAIN_ACCENT_COLOR.setInt(NativeConfig.LAYER_BASE, next)
        NativeConfig.save(NativeConfig.LAYER_BASE)
        onAccentChanged?.invoke()
        refreshAccent()
        Log.info("[DualScreenPanel] Accent switcher -> index $next")
    }

    /** "Accent: <current preset name>" label for the switcher. */
    private fun accentSwitcherLabel(): String =
        activity.getString(R.string.accent_label) + ": " +
            activity.getString(ACCENT_NAME_IDS[AccentColors.selectedIndex()])

    /**
     * Settings opens on the TOP (main) display, with a plain launch.
     *
     * Stage 9.1 REVERT: Stage 8 put Settings on this (bottom)
     * display via setLaunchDisplayId; Xue's device test showed the
     * launch dragging the host task with it and leaving the top
     * screen on the Android home screen. Stage 9 retried with its
     * own task (NEW_TASK | MULTIPLE_TASK); Xue's Stage 9 test on
     * the real Thor: tap Settings -> delay, Settings eventually
     * appears on the bottom display, and the TOP display still
     * loses the app. Xue's standing priority is that the top screen
     * must never be lost, so the bottom-display launch is reverted
     * entirely (SettingsActivity.launchOnDisplay is gone too) and
     * both bottom-screen Settings buttons use the same plain
     * main-display launch as the top screen's own Settings entries.
     */
    private fun launchSettings() {
        if (mode == Mode.COMPANION && onOpenSettings != null) {
            onOpenSettings.invoke()
        } else {
            SettingsActivity.launch(activity, MenuTag.SETTINGS)
        }
    }

    /**
     * Stage 8 (item 5): long labels like "Accent: GameCube Purple"
     * clipped inside the panel/companion's fixed-size accent buttons.
     * Let the text shrink to fit instead of running off the edge.
     */
    private fun enableAutoSizeText(button: Button) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            button.setAutoSizeTextTypeUniformWithConfiguration(
                8, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP
            )
        }
        button.maxLines = 1
        button.ellipsize = android.text.TextUtils.TruncateAt.END
    }

    // -- Controller control of the bottom screen (Stage 6) ---------------

    fun isBottomControlActive(): Boolean = bottomControl && mode == Mode.COMPANION

    // Stage 9.4 (item 1): enterBottomControl() is GONE with the rest
    // of the L/R control-switching action - L1 no longer hands
    // control to the bottom screen (it cycles games now, item 2).
    // Controller focus on the bottom screen is only ever engaged by
    // cycleGameSelection() itself, so the highlight can show where
    // an L1/R1 press landed.
    // Stage 9.7 (item 1): exitBottomControl() is GONE too - B, its
    // only caller, became the bottom screen's SELECT button (see
    // handleBottomControlKey), so nothing hands controller focus
    // back to the top screen; bottomControl clears in stop() when
    // the host goes away. onBottomControlChanged therefore only
    // ever fires with `true` now (the engage toast in MainActivity);
    // the `false` toast text (companion_control_top) is unreached
    // but kept for the callback's contract.
    // Stage 9.8 (item 1/2): the select role moved from B to A -
    // Xue's v24 device test showed the exact opposite of the 9.7
    // routing on his Thor (A selected, B did nothing), so B's role
    // is deleted outright and A activates (see
    // handleBottomControlKey and the audit in logs/stage9-8.log).

    /**
     * Stage 9.4 (item 6): "Bottom Screen Sleep". The panel's content
     * is swapped for a full-screen black view INSIDE the still-
     * showing presentation window - Android gives apps no way to
     * power a secondary display off, so black content in the live
     * window is the closest an app can get (on the Thor's OLED
     * bottom panel, black pixels draw ~no power and emit no light).
     * The window itself never goes away, so the Stage 9.2 app-
     * drawer failure mode (display falling back to its launcher
     * between presentations) cannot happen. The next touch on the
     * bottom screen wakes it (see PanelPresentation.showSleepScreen).
     */
    fun sleepBottomScreen() {
        if (mode != Mode.PANEL || bottomScreenAsleep) {
            return
        }
        val panel = presentation as? PanelPresentation ?: return
        if (!panel.isShowing) {
            return
        }
        bottomScreenAsleep = true
        panel.showSleepScreen()
        Log.info("[DualScreenPanel] Bottom screen asleep (black); touch to wake")
    }

    /** Stage 9.4 (item 6): rebuilds the panel content after sleep. */
    fun wakeBottomScreen() {
        if (!bottomScreenAsleep) {
            return
        }
        bottomScreenAsleep = false
        (presentation as? PanelPresentation)?.rebuildContent()
        Log.info("[DualScreenPanel] Bottom screen awake")
    }

    /**
     * Handles one gamepad key event forwarded by the host while bottom
     * control is active. Returns true when the event was consumed.
     */
    fun handleBottomControlKey(event: KeyEvent): Boolean {
        if (!isBottomControlActive()) {
            return false
        }
        when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                // Stage 9.8 HOTFIX (v26): A is still the SELECT
                // button while bottom control is engaged, but the
                // keycode that carries the Thor's PHYSICAL A is
                // KEYCODE_BUTTON_B, not BUTTON_A. Evidence (Xue's
                // device tests, pad verified standard - physical
                // A is A, physical B is B): in v24 the activate
                // branch was {BUTTON_B, DPAD_CENTER} and physical
                // A selected while physical B was inert; in v25
                // the branch is {BUTTON_A, DPAD_CENTER, ENTER,
                // NUMPAD_ENTER} with BUTTON_B branchless, and now
                // physical A does nothing while physical B
                // selects. The only assignment consistent with
                // both versions is that the two face buttons
                // arrive swapped in this input path: physical A
                // -> KEYCODE_BUTTON_B, physical B ->
                // KEYCODE_BUTTON_A. (Had physical A sent
                // DPAD_CENTER/ENTER it would still select in v25;
                // had physical B sent DPAD_CENTER it would have
                // selected in v24.) So BUTTON_B is routed to
                // activateFocus() - physical A activates the
                // focused cover or button exactly like a tap /
                // DPAD_CENTER, and every such event is consumed
                // here so it can never also reach the top screen
                // behind the panel. ENTER / NUMPAD_ENTER stay
                // routed to the same activation (keyboard-style
                // confirm), and consuming them keeps an ENTER
                // press from clicking the top screen's focused
                // view instead. KEYCODE_BUTTON_A - physical B -
                // deliberately has NO branch (see the note at the
                // end of this when): physical B is inert while
                // engaged, exactly as specified.
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    activateFocus()
                }
                return true
            }

            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1 -> {
                // Stage 9.4 (item 2): L1 / R1 cycle the game
                // selection (L1 = previous, R1 = next) - the same
                // routing MainActivity applies when the bottom
                // screen does not hold focus, so the bumpers behave
                // identically in both states. (MainActivity's own
                // branch normally consumes these first; this keeps
                // the panel correct if an event reaches it directly.)
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    cycleGameSelection(
                        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_L1) -1 else 1
                    )
                }
                return true
            }

            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    // Stage 9.8 HOTFIX (v26): D-pad UP at the
                    // panel's top edge hands control back to the
                    // top screen instead of moving the highlight
                    // (the mirror of MainActivity's DPAD_DOWN
                    // handoff into the panel). Only the initial
                    // press counts - a held Up still scrolls to
                    // the top row first and hands back on the
                    // next discrete press.
                    if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP &&
                        event.repeatCount == 0 && isAtPanelTopEdge()
                    ) {
                        disengageBottomControl("D-pad up at the panel's top edge")
                        return true
                    }
                    moveFocus(
                        when (event.keyCode) {
                            KeyEvent.KEYCODE_DPAD_UP -> -1
                            KeyEvent.KEYCODE_DPAD_DOWN -> 1
                            else -> 0
                        },
                        when (event.keyCode) {
                            KeyEvent.KEYCODE_DPAD_LEFT -> -1
                            KeyEvent.KEYCODE_DPAD_RIGHT -> 1
                            else -> 0
                        }
                    )
                }
                return true
            }

            KeyEvent.KEYCODE_DPAD_CENTER -> {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                    activateFocus()
                }
                return true
            }

            // Stage 9.8 HOTFIX (v26): KEYCODE_BUTTON_A - the
            // Thor's PHYSICAL B (see the activate branch above
            // for the two-version evidence) - has NO branch here:
            // physical B's bottom-control role is deleted
            // outright, exactly as specified (A = select, B = no
            // role). While bottom control is active a BUTTON_A
            // press falls through unhandled and MainActivity
            // consumes it silently (isGamepadKey), so physical B
            // does nothing in this mode; outside this mode it is
            // stock. In-game keys were never routed here
            // (EmulationActivity forwards nothing). History:
            // through 9.6 BUTTON_B was "return focus", in 9.7 it
            // was "select", in 9.8 the select role moved to the
            // BUTTON_A keycode - which the v25 device test then
            // proved is the one physical B sends.
        }
        return false
    }

    /**
     * Handles gamepad stick / hat motion forwarded by the host while
     * bottom control is active. The stick must return near center
     * before it can move the highlight again (no runaway repeats).
     */
    fun handleBottomControlMotion(event: MotionEvent): Boolean {
        if (!isBottomControlActive()) {
            return false
        }
        if ((event.source and android.view.InputDevice.SOURCE_JOYSTICK) !=
            android.view.InputDevice.SOURCE_JOYSTICK
        ) {
            return false
        }
        val x = axisValue(event, MotionEvent.AXIS_X, MotionEvent.AXIS_HAT_X)
        val y = axisValue(event, MotionEvent.AXIS_Y, MotionEvent.AXIS_HAT_Y)
        if (abs(x) < STICK_CENTER_THRESHOLD) stickArmedX = true
        if (abs(y) < STICK_CENTER_THRESHOLD) stickArmedY = true
        if (stickArmedX && abs(x) >= STICK_MOVE_THRESHOLD) {
            stickArmedX = false
            moveFocus(0, if (x > 0) 1 else -1)
        } else if (stickArmedY && abs(y) >= STICK_MOVE_THRESHOLD) {
            stickArmedY = false
            moveFocus(if (y > 0) 1 else -1, 0)
        }
        // The stick belongs to the bottom screen while it has control.
        return true
    }

    /**
     * Library game cycling. Moves the cover selection one game
     * LEFT (direction -1) or RIGHT (direction +1), wrapping around
     * at both ends. The top screen's hero and the companion
     * background follow through the same focus-follow path D-pad
     * navigation uses ([notifyFocusSelection]); like focus
     * movement, cycling only moves the showcase - a cover still
     * takes a tap / D-pad center / A press to become the launch
     * target (A activates - Stage 9.8 item 1; B has no role -
     * Stage 9.8 item 2; this supersedes the 9.6 A removal and
     * the 9.7 B routing).
     *
     * Stage 9.4 (item 2): driven by L1 (previous) / R1 (next)
     * digital key events, replacing the Stage 9.2/9.3 L2/R2
     * keycode + analog trigger-axis paths, which are removed.
     * When controller focus on the bottom screen is not active
     * yet, cycling engages it in grid mode, starting from the
     * game the user last picked (else the game whose art the
     * background shows, else the first cover), so the highlight
     * shows where the selection landed. (Stage 9.8: A is the
     * select button; B has no bottom-control role.) Returns
     * false when there is no browser to cycle
     * (panel mode, no presentation, empty library) so the host
     * can let the press fall through untouched.
     */
    fun cycleGameSelection(direction: Int): Boolean {
        if (mode != Mode.COMPANION || presentation?.isShowing != true) {
            return false
        }
        val adapter = browserAdapter
        if (adapter == null) {
            return false
        }
        val count = adapter.itemCount
        if (count == 0) {
            return false
        }
        if (!bottomControl) {
            // Stage 9.8 HOTFIX (v26): the engage itself lives in
            // engageBottomControl now (shared with the launch
            // auto-engage and the D-pad-down handoff). It sets
            // grid focus on the selected/background/first game;
            // the !focusIsGrid block below then applies for the
            // already-engaged case exactly as before, and the
            // cycle step moves one game from there.
            engageBottomControl(notify = true, reason = "L1/R1 cycling")
        }
        if (!focusIsGrid) {
            focusIsGrid = true
            focusGridPosition = adapter.games.indexOfFirst {
                it.getPath() == selectedGamePath
            }.takeIf { it >= 0 }
                ?: adapter.games.indexOfFirst {
                    it.getPath() == companionBackgroundPath
                }.takeIf { it >= 0 }
                ?: 0
        }
        focusGridPosition = (focusGridPosition + direction).mod(count)
        gridDownBufferArmed = false
        browserRecyclerView?.scrollToPosition(focusGridPosition)
        applyFocusHighlight()
        notifyFocusSelection()
        Log.info(
            "[DualScreenPanel] Cycled ${if (direction < 0) "LEFT" else "RIGHT"} " +
                "to position $focusGridPosition of $count"
        )
        // Stage 9.3 (item 6): cycling moves the selection, so it
        // plays the move sound like any other selection move.
        UiSounds.playMove()
        return true
    }

    /**
     * Stage 9.8 HOTFIX (v26): engages bottom control WITHOUT
     * moving the selection - the shared engage path for the
     * launch auto-engage (notify = false: no toast on every app
     * start), the D-pad-down handoff and L1/R1 cycling
     * (notify = true). Focus starts on the currently selected
     * game, else the background game, else the first cover -
     * the same starting rule cycling has always used; with an
     * empty library it starts on the first menu button instead.
     * Returns false when the companion isn't up (panel mode, no
     * presentation showing, browser not built) so the host can
     * let the triggering press fall through untouched. Returns
     * true when control was already engaged (nothing to do).
     */
    fun engageBottomControl(notify: Boolean, reason: String): Boolean {
        if (mode != Mode.COMPANION || presentation?.isShowing != true) {
            return false
        }
        val adapter = browserAdapter ?: return false
        if (bottomControl) {
            return true
        }
        bottomControl = true
        if (adapter.itemCount > 0) {
            focusIsGrid = true
            focusGridPosition = adapter.games.indexOfFirst {
                it.getPath() == selectedGamePath
            }.takeIf { it >= 0 }
                ?: adapter.games.indexOfFirst {
                    it.getPath() == companionBackgroundPath
                }.takeIf { it >= 0 }
                ?: 0
            browserRecyclerView?.scrollToPosition(focusGridPosition)
        } else {
            focusIsGrid = false
            focusRow = 0
            focusCol = 0
        }
        gridDownBufferArmed = false
        applyFocusHighlight()
        if (focusIsGrid) {
            notifyFocusSelection()
        }
        if (notify) {
            onBottomControlChanged?.invoke(true)
        }
        Log.info("[DualScreenPanel] Controller focus -> bottom screen ($reason)")
        return true
    }

    /**
     * Stage 9.8 HOTFIX (v26): hands control back to the top
     * screen - clears the panel highlight and reports the change
     * through onBottomControlChanged(false), which makes the
     * host show the "top screen" toast (a callback that existed
     * since Stage 6 but was unreachable until now: bottomControl
     * previously only cleared in stop()).
     */
    private fun disengageBottomControl(reason: String) {
        if (!bottomControl) {
            return
        }
        bottomControl = false
        gridDownBufferArmed = false
        applyFocusHighlight()
        onBottomControlChanged?.invoke(false)
        Log.info("[DualScreenPanel] Controller focus -> top screen ($reason)")
    }

    /**
     * Stage 9.8 HOTFIX (v26): is the panel focus at the panel's
     * top edge, where one more D-pad Up should hand control back
     * to the top screen? True when the focus sits in the cover
     * grid's first row, or when the library is empty and the
     * focus rests on the menu row (the panel's only stop then).
     * Focus on the menu row WITH games present is not the top
     * edge - Up there enters the grid, as it always has.
     */
    private fun isAtPanelTopEdge(): Boolean {
        if (focusIsGrid) {
            return gridItemCount() > 0 && focusGridPosition < gridSpanCount()
        }
        return gridItemCount() == 0
    }

    private fun axisValue(event: MotionEvent, axis: Int, hatAxis: Int): Float {
        val value = event.getAxisValue(axis)
        return if (abs(value) > 0.01f) value else event.getAxisValue(hatAxis)
    }

    private fun gridSpanCount(): Int =
        (browserRecyclerView?.layoutManager as? GridLayoutManager)?.spanCount ?: 1

    private fun gridItemCount(): Int = browserAdapter?.itemCount ?: 0

    /**
     * Stage 9.3 (item 6): every focus move that actually lands
     * somewhere new plays the move sound - D-pad and stick moves
     * alike (both funnel through here). A press that changes
     * nothing (pushing past the end of a row, an absorbed buffer
     * press) stays silent.
     */
    private fun moveFocus(dRow: Int, dCol: Int) {
        val wasGrid = focusIsGrid
        val wasPos = focusGridPosition
        val wasRow = focusRow
        val wasCol = focusCol
        moveFocusInternal(dRow, dCol)
        if (focusIsGrid != wasGrid || focusGridPosition != wasPos ||
            focusRow != wasRow || focusCol != wasCol
        ) {
            UiSounds.playMove()
        }
    }

    private fun moveFocusInternal(dRow: Int, dCol: Int) {
        // Stage 9 (item 7): the geometry flipped - the cover grid now
        // sits ABOVE the button rows (the menu moved to the bottom
        // edge). Down out of the grid's last row lands on the FIRST
        // button row; Up out of the first button row enters the grid
        // at its BOTTOM row. Stages 6-8 had the exact mirror of this.
        if (focusIsGrid) {
            val count = gridItemCount()
            if (count == 0) {
                focusIsGrid = false
                applyFocusHighlight()
                return
            }
            val span = gridSpanCount()
            var next = focusGridPosition
            if (dCol != 0) {
                // Moving sideways along a row cancels a pending
                // buffer press (Stage 9.1) - the two-down rule only
                // applies to consecutive down-presses.
                gridDownBufferArmed = false
                next = (focusGridPosition + dCol).coerceIn(0, count - 1)
            }
            if (dRow < 0) {
                gridDownBufferArmed = false
                if (focusGridPosition - span >= 0) {
                    next = focusGridPosition - span
                }
            }
            if (dRow > 0) {
                if (focusGridPosition + span < count) {
                    gridDownBufferArmed = false
                    next = focusGridPosition + span
                } else if (!gridDownBufferArmed) {
                    // Stage 9.1 buffer: the FIRST down-press on the
                    // grid's bottom row is absorbed - focus stays on
                    // the cover. Only a second consecutive down-press
                    // drops into the menu row below, so scrolling to
                    // the end of the library can't overshoot into
                    // Settings by accident. (Stage 9.2: that row is
                    // Settings / Add Games now.)
                    gridDownBufferArmed = true
                    next = focusGridPosition
                } else {
                    // Bottom row of covers, second consecutive
                    // down-press -> down to the first button row
                    // (the menu below the grid).
                    gridDownBufferArmed = false
                    focusIsGrid = false
                    focusRow = 0
                    focusCol = (focusGridPosition % span)
                        .coerceAtMost((focusButtonRows.getOrNull(focusRow)?.size ?: 1) - 1)
                    applyFocusHighlight()
                    return
                }
            }
            focusGridPosition = next
            browserRecyclerView?.scrollToPosition(focusGridPosition)
            applyFocusHighlight()
            notifyFocusSelection()
            return
        }

        if (focusButtonRows.isEmpty()) {
            return
        }
        if (dCol != 0) {
            val rowSize = focusButtonRows[focusRow].size
            focusCol = (focusCol + dCol).coerceIn(0, rowSize - 1)
        }
        if (dRow < 0) {
            if (focusRow > 0) {
                focusRow -= 1
                focusCol = focusCol.coerceAtMost(focusButtonRows[focusRow].size - 1)
            } else if (gridItemCount() > 0) {
                // Above the first button row -> into the cover grid,
                // landing on its bottom row (closest to the menu),
                // keeping the visual column where possible.
                val count = gridItemCount()
                val span = gridSpanCount()
                val lastRowStart = ((count - 1) / span) * span
                focusIsGrid = true
                focusGridPosition = (lastRowStart + focusCol).coerceAtMost(count - 1)
                browserRecyclerView?.scrollToPosition(focusGridPosition)
                notifyFocusSelection()
            }
        }
        if (dRow > 0 && focusRow < focusButtonRows.size - 1) {
            focusRow += 1
            focusCol = focusCol.coerceAtMost(focusButtonRows[focusRow].size - 1)
        }
        applyFocusHighlight()
    }

    /**
     * Stage 9.1: the badge background itself - the SAME drawable
     * resource the top screen's corner badges use
     * (res/drawable/bg_switch_badge.xml: translucent-black pill,
     * 16dp corners, 1dp #66FFFFFF stroke). Xue's spec for the
     * bottom buttons is consistency with those badges, so the
     * resting state uses the literal resource, not a lookalike.
     * A fresh instance per call (drawables carry per-view state).
     */
    private fun badgeDrawable(context: Context): android.graphics.drawable.Drawable? =
        ContextCompat.getDrawable(context, R.drawable.bg_switch_badge)

    // Stage 9.1: the darker badge fill for the button groups Xue
    // wants standing apart from the rest (X-Wii's controller
    // profile buttons, X-Cube's quick toggles) - the badge's
    // translucent black at higher opacity. Same pill, visibly
    // darker; this replaces Stage 9's darkened-accent fill for the
    // profile buttons now that the base style is the badge.
    private val badgeFillDark: Int = 0xE6000000.toInt()

    /**
     * Stage 9.1: a badge-geometry pill with a swapped fill, for the
     * button states the flat style used to recolor: controller
     * focus (full accent fill; Special Edition White gets its
     * white fill + gray stroke there) and the darker stand-apart
     * groups (badgeFillDark). Geometry and default stroke match
     * bg_switch_badge exactly.
     */
    private fun pillBackground(
        color: Int,
        strokeColor: Int = 0x66FFFFFF
    ): GradientDrawable {
        // Sized with the presentation display's density when there
        // is one (same rule as PanelPresentation.dp - the two
        // displays' densities can differ).
        val density = presentation?.context?.resources?.displayMetrics?.density
            ?: activity.resources.displayMetrics.density
        fun pdp(value: Int): Int = (value * density).toInt()
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = pdp(16).toFloat()
            setColor(color)
            setStroke(pdp(1), strokeColor)
        }
    }

    /**
     * Gives a button the darker stand-apart fill.
     *
     * Stage 9.3 (item 12): the stand-apart groups now take the
     * darker shade of the accent dim in BOTH modes (Stage 9.2 did
     * this in the panel only; the companion's groups wore the flat
     * badge black, which was part of why a theme change barely
     * showed on the bottom screen). The [color] parameter is kept
     * for the existing call sites but no longer used - the fill
     * always derives from the live accent now.
     */
    private fun setPillColor(button: Button, color: Int) {
        when {
            AccentColors.isSpecialWhite() -> {
                // Stage 9.2 (item 5): the stand-apart groups take
                // the preset's light-gray dim fill with the gray
                // outline and dark text, so they still read as
                // their own group against the white resting pills.
                button.background = pillBackground(
                    AccentColors.getAccentDim(),
                    AccentColors.getAccentOutline()
                )
                button.setTextColor(0xFF212121.toInt())
            }

            else -> {
                // Stage 9.2 (item 6) / Stage 9.3 (item 12): a
                // darker shade of the accent-dim button fill, in
                // the panel AND the companion alike.
                button.background = pillBackground(
                    darkenColor(AccentColors.getAccentDim(), 0.55f)
                )
            }
        }
    }

    /**
     * Stage 9.3 (item 12): the resting background of every
     * bottom-screen button, companion and panel alike: an
     * accent-dim pill (badge geometry kept) for the flat presets,
     * so the whole bottom screen takes the picked theme - before
     * this, the companion wore the literal black badge drawable
     * for every preset and a theme change showed only on the
     * highlight. Special Edition White keeps its own white pill
     * (restingBadgeDrawable).
     */
    private fun themedButtonBackground(
        context: Context
    ): android.graphics.drawable.Drawable? {
        return if (AccentColors.isSpecialWhite()) {
            restingBadgeDrawable(context)
        } else {
            pillBackground(AccentColors.getAccentDim())
        }
    }

    /** Stage 9.2: [color] scaled toward black by [factor] (0..1). */
    private fun darkenColor(color: Int, factor: Float): Int {
        return Color.rgb(
            (Color.red(color) * factor).toInt(),
            (Color.green(color) * factor).toInt(),
            (Color.blue(color) * factor).toInt()
        )
    }

    /**
     * Stage 9.2 (item 5): the resting background for bottom-screen
     * buttons. Normally the literal corner-badge drawable
     * (bg_switch_badge). For Special Edition White that badge IS
     * the bug Xue reported - the preset rendered as a black pill
     * with a white outline - so the resting button takes the
     * preset's own look instead: a WHITE pill with a gray outline
     * and a gray shadow edge peeking out below the face, the same
     * raised 3D construction as the Home house glyph
     * (ic_home_house: white shape, gray outline, gray copy offset
     * below). A fresh instance per call (drawables carry per-view
     * state).
     */
    private fun restingBadgeDrawable(context: Context): android.graphics.drawable.Drawable? {
        if (!AccentColors.isSpecialWhite()) {
            return badgeDrawable(context)
        }
        val density = presentation?.context?.resources?.displayMetrics?.density
            ?: activity.resources.displayMetrics.density
        fun pdp(value: Int): Int = (value * density).toInt()
        val shadow = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = pdp(16).toFloat()
            setColor(AccentColors.getAccentOutline())
        }
        val face = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = pdp(16).toFloat()
            setColor(Color.WHITE)
            setStroke(pdp(1), AccentColors.getAccentOutline())
        }
        return android.graphics.drawable.LayerDrawable(
            arrayOf<android.graphics.drawable.Drawable>(shadow, face)
        ).apply {
            // The face stops 3dp short of the bottom, so the gray
            // copy shows as a shadow edge below it - the popped,
            // raised look of the house glyph.
            setLayerInset(1, 0, 0, 0, pdp(3))
        }
    }

    /**
     * Stage 9.2 (item 5): the resting button text color - dark on
     * the Special Edition White pill (white text on a white pill
     * would be unreadable), white on the badge otherwise.
     */
    private fun restingTextColor(): Int =
        if (AccentColors.isSpecialWhite()) 0xFF212121.toInt() else Color.WHITE

    /**
     * Stage 7 (sync bug): controller navigation on the bottom screen
     * must move the top showcase too. Stage 6 only reported a game
     * when a cover was tapped/activated, so as Xue moved the focus
     * highlight around the bottom screen the top hero stayed on
     * whatever it had last shown. Now moving the focus onto a cover
     * reports that exact GameFile (by identity, never by list
     * position) through the same onGameSelected path a tap uses.
     * This deliberately does NOT touch selectedGamePath: a cover
     * still needs an explicit tap (or D-pad center / A press -
     * A activates again since Stage 9.8 item 1) to become
     * the launch target (second tap launches), focus-follow only
     * drives the showcase.
     */
    private fun notifyFocusSelection() {
        if (!focusIsGrid) {
            return
        }
        val game = browserAdapter?.games?.getOrNull(focusGridPosition) ?: return
        if (game.getPath() == lastFocusNotifiedPath) {
            return
        }
        lastFocusNotifiedPath = game.getPath()
        // Stage 9 (item 8): the bottom background follows focus too,
        // like the top hero does.
        updateCompanionBackground(game)
        onGameSelected?.invoke(game)
    }

    private fun activateFocus() {
        if (focusIsGrid) {
            val game = browserAdapter?.games?.getOrNull(focusGridPosition) ?: return
            onBrowserGameClicked(game)
            applyFocusHighlight()
        } else {
            // Stage 9.3 (item 7): activating a focused button with
            // the controller is a click/select - confirm sound.
            // (The cover branch gets its sound in onBrowserGameClicked.)
            if (focusButtonRows.getOrNull(focusRow)?.getOrNull(focusCol) != null) {
                UiSounds.playConfirm()
            }
            focusButtonRows.getOrNull(focusRow)?.getOrNull(focusCol)?.performClick()
        }
    }

    /**
     * Draws the focus highlight: the focused button gets the full
     * highlight pill fill (the accent; Stage 9.3: LIGHT red for
     * Special Edition White, whose white fill was invisible on
     * its own white pills), unfocused buttons wear their resting
     * style (the plain badge drawable, or the white Special
     * Edition pill - see restingBadgeDrawable), and the focused
     * cover gets a highlight frame via the browser adapter. When
     * bottom control is off, everything returns to its normal
     * look.
     */
    private fun applyFocusHighlight() {
        val active = isBottomControlActive()
        for ((rowIndex, row) in focusButtonRows.withIndex()) {
            for ((colIndex, button) in row.withIndex()) {
                val focused = active && !focusIsGrid &&
                    rowIndex == focusRow && colIndex == focusCol
                if (focused) {
                    // Stage 9.3 (item 5): the fill is the HIGHLIGHT
                    // color - the accent for the flat presets, but
                    // LIGHT red for Special Edition White (a white
                    // fill was invisible against its own white
                    // resting pills, so Xue couldn't see the
                    // selection). White text reads on both.
                    button.background = pillBackground(
                        AccentColors.getHighlightColor(),
                        if (AccentColors.isSpecialWhite()) {
                            AccentColors.getAccentOutline()
                        } else {
                            0x66FFFFFF
                        }
                    )
                    button.setTextColor(Color.WHITE)
                } else {
                    // Stage 9.2 (item 5): the resting look goes
                    // through the shared helper so Special Edition
                    // White resets to its white pill + dark text,
                    // not the black badge.
                    // Stage 9.3 (item 12): through the THEMED
                    // helper, so an unfocused button resets to the
                    // accent-dim fill the theme gives it, not the
                    // flat badge.
                    button.background = themedButtonBackground(button.context)
                    button.setTextColor(restingTextColor())
                }
            }
        }
        val adapter = browserAdapter ?: return
        val newFocus = if (active && focusIsGrid) focusGridPosition else -1
        if (adapter.focusedPosition != newFocus) {
            val old = adapter.focusedPosition
            adapter.focusedPosition = newFocus
            if (old >= 0) adapter.notifyItemChanged(old)
            if (newFocus >= 0) adapter.notifyItemChanged(newFocus)
        }
    }

    /**
     * Stage 5 (COMPANION mode): re-reads the game list from the host's
     * provider and refreshes the cover browser. Called by MainActivity
     * when the library data or the selected tab changes. No-op when the
     * browser isn't currently built (no second display, panel mode).
     */
    fun refreshBrowser() {
        val adapter = browserAdapter ?: return
        // Stage 9.1: a fresh game list invalidates any armed
        // grid-exit buffer press.
        gridDownBufferArmed = false
        val games = gamesProvider?.invoke() ?: emptyList()
        adapter.games = games
        adapter.notifyDataSetChanged()
        browserEmptyView?.visibility = if (games.isEmpty()) View.VISIBLE else View.GONE
        browserRecyclerView?.visibility = if (games.isEmpty()) View.GONE else View.VISIBLE
        // Stage 6: keep the controller focus inside the (possibly
        // shrunken) game list.
        if (focusIsGrid && focusGridPosition >= games.size) {
            focusIsGrid = false
            focusGridPosition = 0
            applyFocusHighlight()
        }
        // Stage 9 (item 8): keep the background on the selected game
        // when there is one; otherwise keep whatever game it already
        // shows (e.g. a controller-focus pick) while it is still in
        // the list; otherwise fall back to the hero's own default -
        // the most recently played game, else the first.
        // getTimePlayedMs() is a suspend call, so the default is
        // resolved on a coroutine, exactly like the fragment does.
        val claimed = games.firstOrNull { it.getPath() == selectedGamePath }
            ?: games.firstOrNull { it.getPath() == companionBackgroundPath }
        when {
            claimed != null -> updateCompanionBackground(claimed)
            games.isEmpty() -> updateCompanionBackground(null)
            else -> panelScope.launch {
                var hero = games[0]
                var bestTime = 0L
                for (game in games) {
                    val played = game.getTimePlayedMs()
                    if (played > bestTime) {
                        bestTime = played
                        hero = game
                    }
                }
                // Don't stomp a pick the user made while this ran.
                val pickedMeanwhile =
                    games.any { it.getPath() == selectedGamePath } ||
                        games.any { it.getPath() == companionBackgroundPath }
                if (!pickedMeanwhile) {
                    updateCompanionBackground(hero)
                }
            }
        }
    }

    private fun onBrowserGameClicked(game: GameFile) {
        // Stage 9.3 (item 7): a cover tap / D-pad center press
        // is the click/select action - the confirm sound plays
        // for both the selecting tap and the launching second
        // tap. (Stage 9.8 item 1: the A button reaches this path
        // again through the panel's key handler, as it did
        // before Stage 9.6 removed it.)
        UiSounds.playConfirm()
        if (game.getPath() == selectedGamePath) {
            // Second tap on the selected cover launches the game.
            onGameLaunch?.invoke(game)
        } else {
            selectedGamePath = game.getPath()
            browserAdapter?.notifyDataSetChanged()
            // Stage 9 (item 8): the bottom background follows the pick.
            updateCompanionBackground(game)
            onGameSelected?.invoke(game)
        }
    }

    /**
     * Stage 9 (item 8): points the companion's background at [game]'s
     * hero art - the SAME background the top screen's hero resolves
     * for it (per-game CustomArt background, else the global launcher
     * background, else the game itself through the cover fetcher;
     * identical chain to PlatformGamesFragment.updateHero), blurred
     * on API 31+ exactly like the top hero. A null game clears the
     * background back to plain black. No-ops when the art is already
     * showing or the companion isn't built.
     */
    private fun updateCompanionBackground(game: GameFile?) {
        val view = companionBackgroundView ?: return
        if (game == null) {
            if (companionBackgroundPath != null) {
                companionBackgroundPath = null
                view.setImageDrawable(null)
            }
            return
        }
        if (game.getPath() == companionBackgroundPath) {
            return
        }
        companionBackgroundPath = game.getPath()
        val backgroundData: Any = try {
            CustomArt.findBackground(game) ?: CustomArt.findLauncherBackground() ?: game
        } catch (e: IllegalStateException) {
            game
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            view.setRenderEffect(
                android.graphics.RenderEffect.createBlurEffect(
                    24f, 24f, android.graphics.Shader.TileMode.CLAMP
                )
            )
        }
        CoilUtils.imageLoader.enqueue(
            coil.request.ImageRequest.Builder(activity)
                .data(backgroundData)
                .target(view)
                .build()
        )
    }

    /**
     * Stage 6: long-press on a bottom-screen cover opens the same game
     * properties dialog the top grid's long-press opens - including the
     * CustomArt options (Replace Cover Art / Set as Library Background
     * / Restore Original Cover), which Xue explicitly wants reachable
     * now that game selection lives on the bottom screen. The dialog
     * opens on the main display (it is a fragment on the host activity),
     * exactly like the top grid's flow.
     */
    private fun onBrowserGameLongPressed(game: GameFile) {
        val fragmentActivity = activity as? FragmentActivity ?: return
        val fragment = GamePropertiesDialog.newInstance(game)
        fragmentActivity.supportFragmentManager.beginTransaction()
            .add(fragment, GamePropertiesDialog.TAG).commit()
    }

    /**
     * Stage 5: cover-browser adapter. Deliberately separate from the
     * library's GameAdapter (see the class doc): same Coil cover
     * loading, but click handling is select-then-launch and nothing
     * assumes a FragmentActivity context.
     *
     * Stage 6: uses the compact card layout (card_game_compact) so
     * more covers fit the short bottom display, draws an accent frame
     * around the controller-focused cover ([focusedPosition]), and
     * long-press opens the game properties / artwork dialog.
     */
    private inner class BrowserAdapter : RecyclerView.Adapter<BrowserAdapter.Holder>() {
        var games: List<GameFile> = emptyList()

        /** Adapter position with the controller focus highlight, or -1. */
        var focusedPosition: Int = -1

        inner class Holder(val binding: CardGameCompactBinding) :
            RecyclerView.ViewHolder(binding.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            // Fix build (versionCode 13): inflate with the host
            // ACTIVITY's context, not the Presentation window context
            // the RecyclerView's parent carries. The card layout and
            // Coil's cover loading assume the same environment the
            // library's GameAdapter runs in (AppCompat activity theme
            // and a LifecycleOwner context); the Presentation context
            // provides neither, and populating the browser with it is
            // what crashed Stage 5 (X-Cube at startup, X-Wii on tab
            // switch). The inflated views still live in the
            // Presentation's hierarchy.
            val binding = CardGameCompactBinding.inflate(
                LayoutInflater.from(activity), parent, false
            )
            return Holder(binding)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val game = games[position]
            val binding = holder.binding
            binding.textGameTitle.text =
                game.getTitle(GameFileCacheManager.getTitleDatabase())
            CoilUtils.loadGameCover(null, binding.imageGameScreen, game)
            binding.root.setBackgroundColor(
                if (game.getPath() == selectedGamePath) {
                    // Stage 9.3 (item 5): the selected tint follows
                    // the highlight family - light red for Special
                    // Edition White (its light-gray dim was too
                    // close to the white pills to read as a
                    // selection), the dim accent otherwise.
                    AccentColors.getHighlightDim()
                } else {
                    Color.TRANSPARENT
                }
            )
            binding.root.foreground = if (position == focusedPosition) {
                GradientDrawable().apply {
                    setColor(Color.TRANSPARENT)
                    val density = activity.resources.displayMetrics.density
                    // Stage 9.3 (item 5): the focus frame is a
                    // highlight, so it takes the highlight color -
                    // light red under Special Edition White instead
                    // of the gray outline color.
                    setStroke((3 * density).toInt(), AccentColors.getHighlightColor())
                    cornerRadius = 6 * density
                }
            } else {
                null
            }
            binding.root.setOnClickListener { onBrowserGameClicked(game) }
            binding.root.setOnLongClickListener {
                onBrowserGameLongPressed(game)
                true
            }
        }

        override fun getItemCount(): Int = games.size
    }

    private fun updateStats() {
        if (presentation == null) {
            return
        }
        val running = NativeLibrary.IsRunning()
        fpsView?.text = if (running) {
            activity.getString(R.string.panel_fps) + ": " +
                String.format("%.0f", NativeLibrary.GetCurrentFPS())
        } else {
            activity.getString(R.string.panel_fps) + ": -"
        }
        vpsView?.text = if (running) {
            activity.getString(R.string.panel_vps) + ": " +
                String.format("%.0f", NativeLibrary.GetCurrentVPS())
        } else {
            activity.getString(R.string.panel_vps) + ": -"
        }
        speedView?.text = if (running) {
            activity.getString(R.string.panel_speed) + ": " +
                String.format("%.0f%%", NativeLibrary.GetCurrentSpeedPercent())
        } else {
            activity.getString(R.string.panel_speed) + ": -"
        }
        pauseButton?.text = activity.getString(
            if (NativeLibrary.IsRunningAndUnpaused()) R.string.panel_pause else R.string.panel_resume
        )
    }

    /** Shows a short confirmation on the panel and as a main-display toast. */
    private fun confirm(message: String) {
        feedbackView?.text = message
        handler.removeCallbacks(feedbackClearer)
        handler.postDelayed(feedbackClearer, FEEDBACK_MS)
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
    }

    /**
     * Applies one of the bundled Thor Wiimote profiles to the RUNNING
     * controller, using the same EmulatedController.loadProfile entry the
     * app's own settings profile dialog uses: the profile file's [Profile]
     * section is loaded into the live controller and its references are
     * refreshed. Extension changes make the game briefly see a controller
     * reconnect, exactly like unplugging and replugging an extension on a
     * real Wii. The switch is runtime-only: the next boot is governed by
     * the per-game profile / base config again, as before.
     */
    private fun applyWiimoteProfile(profileName: String, label: String) {
        val profileFile = File(
            DirectoryInitialization.getUserDirectory(),
            "Config/Profiles/Wiimote/$profileName.ini"
        )
        if (!profileFile.isFile) {
            Log.error("[DualScreenPanel] Profile not found: ${profileFile.absolutePath}")
            confirm(activity.getString(R.string.panel_profile_missing))
            return
        }
        try {
            EmulatedController.getWiimote(wiimoteIndex).loadProfile(profileFile.absolutePath)
            Log.info("[DualScreenPanel] Applied Wiimote profile '$profileName' via loadProfile")
            confirm(activity.getString(R.string.panel_layout) + ": " + label)
        } catch (e: Exception) {
            Log.error("[DualScreenPanel] Failed to apply profile '$profileName': $e")
        }
    }

    // -- Touchpad (X-Wii) -------------------------------------------------

    /**
     * The Wii InputOverrider is normally registered by the touch overlay,
     * and only while the overlay is enabled. The panel registers it
     * lazily on the first touchpad touch (by then emulation is certainly
     * running) and unregisters it in stop(). Registering twice is
     * harmless, and stop() runs at EmulationActivity teardown, where the
     * overlay is going away too.
     */
    private fun ensureTouchpadRegistered() {
        if (touchpadRegistered) {
            return
        }
        try {
            InputOverrider.registerWii(wiimoteIndex)
            touchpadRegistered = true
            Log.info("[DualScreenPanel] Touchpad registered Wii InputOverrider (wiimote $wiimoteIndex)")
        } catch (e: Exception) {
            Log.error("[DualScreenPanel] Touchpad registerWii failed: $e")
        }
    }

    private fun unregisterTouchpad() {
        if (!touchpadRegistered) {
            return
        }
        try {
            InputOverrider.unregisterWii(wiimoteIndex)
        } catch (ignored: Exception) {
        }
        touchpadRegistered = false
    }

    private fun pushTouchpadCursor() {
        if (!touchpadRegistered) {
            return
        }
        try {
            InputOverrider.setControlState(
                wiimoteIndex, InputOverrider.ControlId.WIIMOTE_IR_X,
                touchpadCursorX.toDouble()
            )
            // Like InputOverlay, Y is negated: our cursor Y is down-positive.
            InputOverrider.setControlState(
                wiimoteIndex, InputOverrider.ControlId.WIIMOTE_IR_Y,
                -touchpadCursorY.toDouble()
            )
        } catch (e: Exception) {
            Log.error("[DualScreenPanel] Touchpad setControlState failed: $e")
        }
    }

    private fun onTouchpadTouch(view: View, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                ensureTouchpadRegistered()
                touchpadLastX = event.x
                touchpadLastY = event.y
                touchpadDownTimeMs = SystemClock.uptimeMillis()
                touchpadMovedPx = 0f
                pushTouchpadCursor()
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - touchpadLastX
                val dy = event.y - touchpadLastY
                touchpadLastX = event.x
                touchpadLastY = event.y
                touchpadMovedPx += abs(dx) + abs(dy)
                if (view.width > 0 && view.height > 0) {
                    // Trackpad-style relative movement: one full pad-width
                    // drag crosses the full pointer range, like the
                    // overlay's drag mode scaled to this view.
                    touchpadCursorX =
                        (touchpadCursorX + dx * 2f / view.width).coerceIn(-1f, 1f)
                    touchpadCursorY =
                        (touchpadCursorY + dy * 2f / view.height).coerceIn(-1f, 1f)
                    pushTouchpadCursor()
                }
            }

            MotionEvent.ACTION_UP -> {
                val heldMs = SystemClock.uptimeMillis() - touchpadDownTimeMs
                val tapSlopPx = 10f * activity.resources.displayMetrics.density
                if (touchpadRegistered && heldMs < TAP_MAX_MS && touchpadMovedPx < tapSlopPx) {
                    // Tap = Wii Remote A button (same mechanism as the
                    // overlay pointer's double-tap button).
                    try {
                        InputOverrider.setControlState(
                            wiimoteIndex, InputOverrider.ControlId.WIIMOTE_A_BUTTON, 1.0
                        )
                        handler.postDelayed({
                            if (touchpadRegistered) {
                                try {
                                    InputOverrider.setControlState(
                                        wiimoteIndex,
                                        InputOverrider.ControlId.WIIMOTE_A_BUTTON,
                                        0.0
                                    )
                                } catch (ignored: Exception) {
                                }
                            }
                        }, TAP_PRESS_MS)
                    } catch (e: Exception) {
                        Log.error("[DualScreenPanel] Touchpad tap failed: $e")
                    }
                }
            }
        }
        return true
    }

    private fun recenterTouchpad() {
        touchpadCursorX = 0f
        touchpadCursorY = 0f
        pushTouchpadCursor()
    }

    /**
     * Stage 8 (item 11): the X-Wii panel's Home button. Presses the
     * emulated Wii Remote's HOME button through the same
     * InputOverrider channel the touchpad uses (a momentary press,
     * like the touchpad's tap = A), so the game's own Home menu
     * opens. Runtime input only - no emulation behavior is changed.
     */
    private fun pressHome() {
        ensureTouchpadRegistered()
        if (!touchpadRegistered) {
            return
        }
        try {
            InputOverrider.setControlState(
                wiimoteIndex, InputOverrider.ControlId.WIIMOTE_HOME_BUTTON, 1.0
            )
            handler.postDelayed({
                if (touchpadRegistered) {
                    try {
                        InputOverrider.setControlState(
                            wiimoteIndex,
                            InputOverrider.ControlId.WIIMOTE_HOME_BUTTON,
                            0.0
                        )
                    } catch (ignored: Exception) {
                    }
                }
            }, TAP_PRESS_MS)
            Log.info("[DualScreenPanel] Home button pressed (wiimote $wiimoteIndex)")
        } catch (e: Exception) {
            Log.error("[DualScreenPanel] Home press failed: $e")
        }
    }

    // -- Screenshot --------------------------------------------------------

    /**
     * Takes a screenshot with the core's own capture (unchanged: it
     * writes into <userdir>/ScreenShots/), confirms immediately, and in
     * the background publishes the new file to the public Pictures
     * collection so it appears in the gallery - the app-private
     * ScreenShots folder is never scanned by Android's media store.
     */
    private fun takeScreenshot() {
        val shotsDir = File(DirectoryInitialization.getUserDirectory(), "ScreenShots")
        val before = screenshotSnapshot(shotsDir)
        NativeLibrary.SaveScreenShot()
        confirm(activity.getString(R.string.panel_screenshot_saved))
        Thread { publishNewScreenshot(shotsDir, before) }.start()
    }

    private fun screenshotSnapshot(dir: File): Map<String, Long> =
        dir.listFiles()?.filter { it.isFile }?.associate { it.name to it.length() }
            ?: emptyMap()

    private fun publishNewScreenshot(dir: File, before: Map<String, Long>) {
        // The core writes the PNG asynchronously; poll briefly for a new
        // or changed file whose size has settled before copying it.
        var candidate: File? = null
        for (attempt in 0 until 12) {
            try {
                Thread.sleep(300)
            } catch (ignored: InterruptedException) {
                return
            }
            val changed = screenshotSnapshot(dir).entries
                .firstOrNull { (name, size) -> before[name] != size }
                ?: continue
            val file = File(dir, changed.key)
            val size = file.length()
            try {
                Thread.sleep(250)
            } catch (ignored: InterruptedException) {
                return
            }
            if (size > 0 && file.length() == size) {
                candidate = file
                break
            }
        }
        if (candidate == null) {
            Log.info(
                "[DualScreenPanel] Screenshot: no new file detected in " +
                    "${dir.absolutePath}; the capture stays in the app's ScreenShots folder"
            )
            return
        }
        publishScreenshotToGallery(candidate)
    }

    private fun publishScreenshotToGallery(file: File) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Log.info("[DualScreenPanel] Screenshot gallery copy needs Android 10+; skipping")
            return
        }
        val resolver = activity.contentResolver
        val album = activity.getString(R.string.app_name)
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, file.name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                Environment.DIRECTORY_PICTURES + "/" + album
            )
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        var uri: android.net.Uri? = null
        try {
            uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            if (uri == null) {
                Log.error("[DualScreenPanel] Screenshot: MediaStore insert returned null")
                return
            }
            val copied = resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            }
            if (copied == null) {
                throw java.io.IOException("openOutputStream returned null")
            }
            val done = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            resolver.update(uri, done, null, null)
            Log.info("[DualScreenPanel] Screenshot published to Pictures/$album/${file.name}")
        } catch (e: Exception) {
            Log.error("[DualScreenPanel] Screenshot gallery copy failed: $e")
            if (uri != null) {
                try {
                    resolver.delete(uri, null, null)
                } catch (ignored: Exception) {
                }
            }
        }
    }

    private inner class PanelPresentation(outerContext: Context, display: Display) :
        Presentation(outerContext, display) {

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            // Stage 6: the window must FILL the bottom display. A
            // wrap-content window sizes itself to the content, which
            // defeats every "take the leftover space" layout inside it
            // (the likely reason the Stage 5 fix build's weight-sized
            // main row never grew the touchpad on the real Thor).
            try {
                window?.setLayout(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT
                )
            } catch (ignored: Exception) {
            }
            setContentView(
                if (mode == Mode.COMPANION) buildCompanionContent() else buildPanelContent()
            )
            // Stage 7: remember which accent this content was built
            // with, so refreshAccent() can tell a stale build apart
            // from a current one.
            builtAccentIndex = AccentColors.selectedIndex()
        }

        /**
         * Stage 9.2 (item 1, root fix): rebuilds the content inside
         * THIS window while it stays on screen - the accent-change
         * path. The Stage 7-9.1 rebuild dismissed the presentation
         * and showed a new one; in between, the Thor's bottom
         * display had no presentation and fell back to its own
         * launcher (the app drawer), and a failed re-show stranded
         * it there. Swapping the content view never drops the
         * window, so the bottom screen can't be lost this way.
         */
        fun rebuildContent() {
            setContentView(
                if (mode == Mode.COMPANION) buildCompanionContent() else buildPanelContent()
            )
            builtAccentIndex = AccentColors.selectedIndex()
        }

        /**
         * Stage 9.4 (item 6): swaps the panel content for a plain
         * black full-screen view. Any touch on it wakes the panel
         * (the outer class rebuilds the real content); every touch
         * is consumed so nothing leaks through. The presentation
         * window itself stays up the whole time - Android gives
         * apps no per-display power-off, so black content in the
         * live window is the app-level "screen off".
         */
        fun showSleepScreen() {
            val black = View(context).apply {
                setBackgroundColor(Color.BLACK)
                isClickable = true
                setOnTouchListener { _, event ->
                    if (event.action == MotionEvent.ACTION_DOWN) {
                        wakeBottomScreen()
                    }
                    true
                }
            }
            setContentView(
                black,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }

        // Fix build (versionCode 13): convert with THIS display's
        // density. Stage 5 used the main display's density
        // (activity.resources), which mis-sizes everything on the
        // panel whenever the two displays' densities differ.
        private fun dp(value: Int): Int =
            (value * context.resources.displayMetrics.density).toInt()

        private fun makeText(text: String, sizeSp: Float, bold: Boolean = false): TextView {
            return TextView(context).apply {
                this.text = text
                textSize = sizeSp
                setTextColor(Color.WHITE)
                if (bold) {
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                }
            }
        }

        /** Uniform panel button: full column width, fixed height. */
        private fun makeButton(
            label: String,
            heightDp: Int = BUTTON_HEIGHT_DP,
            textSizeSp: Float = 14f,
            onClick: () -> Unit
        ): Button {
            return Button(context).apply {
                text = label
                textSize = textSizeSp
                isAllCaps = false
                // Stage 9.1: badge style (Xue) - every button built
                // here, companion and in-game panel alike, wears the
                // top screen's corner-badge look EXACTLY: the very
                // same bg_switch_badge drawable (translucent-black
                // pill, 16dp corners, thin light stroke) with bold
                // white text, instead of the old flat accent
                // rectangle. State variants (controller focus, the
                // darker stand-apart groups) swap the fill via
                // pillBackground/setPillColor with identical
                // geometry - see those helpers.
                // Stage 9.2: two refinements on that base.
                // (Item 5) Special Edition White's resting style is
                // its own white pill + gray outline + dark text via
                // restingBadgeDrawable()/restingTextColor() - the
                // black badge is what made the preset render
                // "black with a white outline" on Xue's Thor.
                // (Item 6) In PANEL mode the fill follows the theme:
                // an accent-dim pill (badge geometry kept), so the
                // in-game panel is themed like the library surfaces
                // instead of black-with-white-outlines for every
                // preset. The companion keeps the literal badge.
                // Stage 9.3 (item 12): Xue's v19 test - that split
                // is exactly the bug: on the companion a theme
                // change showed ONLY on the highlight, because the
                // buttons stayed badge-black. The companion now
                // takes the same themed fill as the panel (see
                // themedButtonBackground), so buttons, panels and
                // background all follow the theme on both screens.
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setTextColor(restingTextColor())
                background = themedButtonBackground(context)
                val params = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(heightDp)
                )
                params.setMargins(dp(4), dp(4), dp(4), dp(4))
                layoutParams = params
                setOnClickListener { onClick() }
            }
        }

        // Stage 7: makePepper() is gone with the panel header brand it
        // decorated (the ic_pepper drawable itself is untouched - the
        // library companion history aside, nothing here draws it now).

        private fun makeColumn(weight: Float): LinearLayout {
            return LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, weight
                )
            }
        }

        private fun outlinedBox(): GradientDrawable {
            return GradientDrawable().apply {
                // Stage 9.2 (item 5): for Special Edition White the
                // box takes the preset's own look - white fill with
                // the gray outline - instead of the near-black box
                // the flat presets use (on device the black box was
                // half of the "black screen, white outlines" Xue
                // reported for this preset).
                setColor(
                    if (AccentColors.isSpecialWhite()) {
                        Color.WHITE
                    } else {
                        0xFF111111.toInt()
                    }
                )
                cornerRadius = dp(10).toFloat()
                // Stage 9.1: outline color (gray edge for Special
                // Edition White, the accent itself otherwise).
                setStroke(dp(2), AccentColors.getAccentOutline())
            }
        }

        private fun buildPanelContent(): View {
            val accent = AccentColors.getAccent()

            // Stage 6: the panel is sized to fit the bottom display
            // EXACTLY - no ScrollView, no scrolling (Xue: "I don't want
            // to scroll on the bottom screen"). Every row except the
            // main row has a fixed height (the PANEL_* constants below);
            // the main row - touchpad / emblem box flanked by the side
            // buttons - gets whatever height is left, computed in
            // pixels from this display's height and corrected once
            // after layout. The two earlier attempts failed on the real
            // Thor for different reasons: Stage 5's formula reserved
            // 375dp of a ~413dp display before the row saw a pixel, and
            // the fix build's weight sizing ran inside a wrap-content
            // window whose height was set by the content itself, so
            // there was never leftover space to distribute. The window
            // now fills the display (see PanelPresentation.onCreate)
            // and the main row's height is set explicitly, so neither
            // failure mode can recur. Budget on the Thor (~413dp):
            // X-Wii fixed rows 202dp -> main row ~211dp; X-Cube fixed
            // 240dp -> main row ~173dp.
            val metrics = context.resources.displayMetrics
            val fixedDp = PANEL_PADDING_DP * 2 + PANEL_HEADER_DP + PANEL_FEEDBACK_DP +
                PANEL_NOTE_DP +
                if (AppVariant.isGameCubeOnly) {
                    PANEL_QUICK_ROW_DP * 3
                } else {
                    PANEL_LAYOUT_ROW_DP + PANEL_CHEATS_ROW_DP
                }
            var mainRowHeightPx = metrics.heightPixels - dp(fixedDp)
            if (mainRowHeightPx < dp(PANEL_MAIN_ROW_MIN_DP)) {
                mainRowHeightPx = dp(PANEL_MAIN_ROW_MIN_DP)
            }
            Log.info(
                "[DualScreenPanel] Panel display ${metrics.widthPixels}x" +
                    "${metrics.heightPixels}px (density ${metrics.density}); " +
                    "main row $mainRowHeightPx px " +
                    "(~${(mainRowHeightPx / metrics.density).toInt()}dp)"
            )

            val root = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                // Stage 9.2 (item 6): the panel background follows
                // the theme too - a deep shade of the accent's dim
                // color instead of flat black for every preset, so
                // the whole in-game panel reads as themed. (Special
                // Edition White's dim is light gray; its shade
                // lands as a dark gray behind the white pills.)
                setBackgroundColor(darkenColor(AccentColors.getAccentDim(), 0.22f))
                setPadding(dp(12), dp(PANEL_PADDING_DP), dp(12), dp(PANEL_PADDING_DP))
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }

            // Header row: live stats right. Stage 6 merged the old
            // separate stats row in here - its height goes to the
            // touchpad instead.
            // Stage 7: the pepper mark + app name are REMOVED from
            // this header (Xue: "remove the X-Wii with the chili" -
            // this header only; the top library title stays and now
            // follows the accent). The freed left side carried the
            // accent quick switcher chip instead.
            // Stage 8 (item 11): the accent chip leaves the header -
            // Xue wants the accent control at the BOTTOM of the panel,
            // in the row with Enable Cheats and the new Home button.
            // Its tiny 24dp header chip is also where the long
            // "Accent: GameCube Purple" label clipped (item 5).
            val headerRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(PANEL_HEADER_DP)
                )
            }
            headerRow.addView(View(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
            })
            fpsView = makeHeaderStatText(true)
            vpsView = makeHeaderStatText(false)
            speedView = makeHeaderStatText(false)
            headerRow.addView(fpsView)
            headerRow.addView(vpsView)
            headerRow.addView(speedView)
            root.addView(headerRow)

            // Feedback line: fixed height so confirmations don't shift
            // the layout.
            feedbackView = makeText("", 13f, true).apply {
                setTextColor(accent)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(PANEL_FEEDBACK_DP)
                )
            }
            root.addView(feedbackView)

            // Main row: [actions | center | actions] at the computed
            // height. The side buttons stretch to fill their columns;
            // the touchpad / emblem box fills the center column.
            val mainRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, mainRowHeightPx
                )
            }

            // Stage 7: the center column is WIDER than Stage 6
            // (weight 1.6 -> 2.0) and the side columns give up a
            // little width (1.0 -> 0.9) - Xue's v14 test: the Stage 6
            // height fix worked, the touchpad just needs more width.
            val leftColumn = makeColumn(0.9f)
            leftColumn.addView(makeButton(activity.getString(R.string.panel_save_state)) {
                NativeLibrary.SaveState(stateSlot)
                confirm(activity.getString(R.string.panel_state_saved))
            }.also { stretch(it) })
            leftColumn.addView(makeButton(activity.getString(R.string.panel_load_state)) {
                NativeLibrary.LoadState(stateSlot)
                confirm(activity.getString(R.string.panel_state_loaded))
            }.also { stretch(it) })
            leftColumn.addView(makeButton(activity.getString(R.string.panel_screenshot)) {
                takeScreenshot()
            }.also { stretch(it) })
            mainRow.addView(leftColumn)

            val centerColumn = makeColumn(2.0f)
            centerColumn.addView(
                if (AppVariant.isWiiOnly) buildTouchpad() else buildEmblemBox()
            )
            mainRow.addView(centerColumn)

            val rightColumn = makeColumn(0.9f)
            pauseButton = makeButton(activity.getString(R.string.panel_pause)) {
                if (NativeLibrary.IsRunningAndUnpaused()) {
                    NativeLibrary.PauseEmulation(false)
                } else {
                    NativeLibrary.UnPauseEmulation()
                }
                updateStats()
            }
            rightColumn.addView(pauseButton!!.also { stretch(it) })
            rightColumn.addView(makeButton(activity.getString(R.string.panel_settings)) {
                // Stage 9.1: Settings opens on the TOP screen again
                // (the Stage 8/9 bottom-display launches cost the
                // top screen its app on the real Thor - see
                // launchSettings()).
                launchSettings()
            }.also { stretch(it) })
            if (AppVariant.isGameCubeOnly) {
                rightColumn.addView(makeButton(activity.getString(R.string.panel_swap_disc)) {
                    swapDisc()
                }.also { stretch(it) })
            } else {
                rightColumn.addView(
                    makeButton(activity.getString(R.string.panel_recenter_pointer)) {
                        recenterTouchpad()
                    }.also { stretch(it) }
                )
            }
            // Stage 9.4 (item 8): Exit button (both apps) - one tap
            // exits the emulation through NativeLibrary.StopEmulation(),
            // the same call the emulation menu's Exit item uses; the
            // activity finishes itself once the emulation thread
            // stops. Sits at the bottom of the right column.
            rightColumn.addView(makeButton(activity.getString(R.string.panel_exit)) {
                NativeLibrary.StopEmulation()
            }.also { stretch(it) })
            mainRow.addView(rightColumn)
            root.addView(mainRow)

            if (AppVariant.isGameCubeOnly) {
                root.addView(buildQuickSettingsRow())
                root.addView(buildQuickSettingsRow2())
                root.addView(buildSystemRow())
            }

            if (AppVariant.isWiiOnly) {
                // Stage 6: the four layout buttons in ONE row of four
                // (they were two rows of two, plus a label line and a
                // note line - all of that height now goes to the
                // touchpad). Labels wrap to two lines where needed.
                // The dropped extension note's information is not lost:
                // it is in the panel class doc, and a layout tap still
                // confirms the applied layout by name.
                // Stage 9 (item 5): the four controller profile
                // buttons get a DARKER shade than every other panel
                // button, so the controller switcher reads as its own
                // group at a glance (Xue: "that's how you change the
                // controller" should be obvious).
                // Stage 9.1: with the badge restyle the darker shade
                // is the darker badge fill (badgeFillDark) instead of
                // Stage 9's darkened accent - same pill, darker body.
                val layoutButtonColor = badgeFillDark
                val layoutRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(PANEL_LAYOUT_ROW_DP)
                    )
                }
                layoutRow.addView(makeGridButton(
                    activity.getString(R.string.panel_layout_pointer_nunchuk),
                    LAYOUT_BUTTON_HEIGHT_DP, LAYOUT_BUTTON_TEXT_SP
                ) {
                    applyWiimoteProfile(
                        "Thor Pointer + Nunchuk",
                        activity.getString(R.string.panel_layout_pointer_nunchuk)
                    )
                }.also { setPillColor(it, layoutButtonColor) })
                layoutRow.addView(makeGridButton(
                    activity.getString(R.string.panel_layout_sideways),
                    LAYOUT_BUTTON_HEIGHT_DP, LAYOUT_BUTTON_TEXT_SP
                ) {
                    applyWiimoteProfile(
                        "Thor Sideways",
                        activity.getString(R.string.panel_layout_sideways)
                    )
                }.also { setPillColor(it, layoutButtonColor) })
                layoutRow.addView(makeGridButton(
                    activity.getString(R.string.panel_layout_classic),
                    LAYOUT_BUTTON_HEIGHT_DP, LAYOUT_BUTTON_TEXT_SP
                ) {
                    applyWiimoteProfile(
                        "Thor Classic",
                        activity.getString(R.string.panel_layout_classic)
                    )
                }.also { setPillColor(it, layoutButtonColor) })
                layoutRow.addView(makeGridButton(
                    activity.getString(R.string.panel_layout_pointer),
                    LAYOUT_BUTTON_HEIGHT_DP, LAYOUT_BUTTON_TEXT_SP
                ) {
                    applyWiimoteProfile(
                        "Thor Pointer",
                        activity.getString(R.string.panel_layout_pointer)
                    )
                }.also { setPillColor(it, layoutButtonColor) })
                root.addView(layoutRow)
                // Stage 8 (item 11): the bottom row became
                // [Home | Enable Cheats | Accent] - the Home button
                // (emulated Wii Remote Home) WIDER than the other two
                // (weight 2 vs 1), and the accent switcher moved down
                // here from the header, as Xue asked.
                // Stage 9 (item 4): Stage 8 test - Home belongs in the
                // CENTER, not on the left. The row became
                // [Enable Cheats | Home | Accent], Home keeping its
                // wider weight in the middle.
                // Stage 9.4 (item 6): Enable Cheats LEAVES the panel -
                // the master toggle lives in Settings -> Config ->
                // General (upstream SwitchSetting), where it stays.
                // The Bottom Screen Sleep button takes its slot:
                // [Bottom Screen Sleep | Home | Accent].
                val cheatsRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(PANEL_CHEATS_ROW_DP)
                    )
                }
                cheatsRow.addView(makeSleepButton(CHEATS_BUTTON_HEIGHT_DP, 14f))
                // Stage 9.2 (item 4): the Home button shows ONLY
                // the house glyph, centered in the pill - the
                // "Home" text label is gone (Xue). The spoken name
                // stays as the content description. The press
                // behavior is unchanged (pressHome).
                // Stage 9.3 (item 11): Xue's v19 test - the glyph
                // rendered jammed against the LEFT edge of the pill
                // on the Thor. Cause: the glyph was a compound
                // drawable on a Button with an empty label; the
                // button lays its (empty) text + drawable out from
                // the start edge, so the "centered" drawable sat
                // left no matter what gravity said. The control is
                // therefore NOT a Button anymore: it is a
                // FrameLayout wearing the same pill background,
                // with the house glyph as an ImageView child pinned
                // dead center by Gravity.CENTER - there is no text
                // layout left to drag it sideways. It is
                // deliberately not registered in focusButtonRows
                // (panel mode never registers focus rows), so the
                // View type change is safe for focus handling.
                // Stage 9.1: Wii-style Home face - an ORIGINAL house
                // glyph (res/drawable/ic_home_house.xml, drawn for
                // this app: white house, gray outline, gray offset
                // shadow edge for a raised 3D look - no Nintendo
                // asset). Stage 9.2: it now stands alone, centered.
                val homeButton = FrameLayout(context).apply {
                    background = themedButtonBackground(context)
                    layoutParams = LinearLayout.LayoutParams(
                        0, dp(CHEATS_BUTTON_HEIGHT_DP), 2f
                    ).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }
                    isClickable = true
                    isFocusable = true
                    contentDescription = activity.getString(R.string.panel_home)
                    setOnClickListener { pressHome() }
                    addView(ImageView(context).apply {
                        setImageResource(R.drawable.ic_home_house)
                        layoutParams = FrameLayout.LayoutParams(
                            dp(30), dp(30), Gravity.CENTER
                        )
                    })
                }
                cheatsRow.addView(homeButton)
                val panelAccentButton = makeGridButton(
                    accentSwitcherLabel(), CHEATS_BUTTON_HEIGHT_DP, 12f
                ) {
                    cycleAccent()
                }
                enableAutoSizeText(panelAccentButton)
                cheatsRow.addView(panelAccentButton)
                root.addView(cheatsRow)
            }

            root.addView(makeText(activity.getString(R.string.panel_restart_note), 10f).apply {
                setTextColor(0xFFAAAAAA.toInt())
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(PANEL_NOTE_DP)
                )
            })

            // One-shot correction: display metrics describe the full
            // display, but the window can be a few pixels shorter
            // (system decorations). Once the root has its real height,
            // hand the difference to the main row so the panel neither
            // overflows the display nor leaves a gap at the bottom.
            root.post {
                var others = 0
                for (i in 0 until root.childCount) {
                    val child = root.getChildAt(i)
                    if (child === mainRow) continue
                    val lp = child.layoutParams as? LinearLayout.LayoutParams
                    others += child.measuredHeight +
                        (lp?.topMargin ?: 0) + (lp?.bottomMargin ?: 0)
                }
                val corrected = root.height - root.paddingTop - root.paddingBottom - others
                if (corrected > 0 && corrected != mainRow.height) {
                    val lp = mainRow.layoutParams
                    lp.height = corrected
                    mainRow.layoutParams = lp
                    Log.info(
                        "[DualScreenPanel] Main row corrected to $corrected px " +
                            "after layout (root ${root.height}px)"
                    )
                }
            }

            return root
        }

        /**
         * A layout-grid button: equal share of its row, uniform height.
         * Stage 6: defaults are the slim 44dp / 14sp used by the X-Cube
         * quick/system rows (the panel must fit without scrolling);
         * the X-Wii layout buttons pass 56dp / 14sp - chunkier, and
         * now in a single row of four.
         */
        private fun makeGridButton(
            label: String,
            heightDp: Int = GRID_BUTTON_HEIGHT_DP,
            textSizeSp: Float = GRID_BUTTON_TEXT_SP,
            onClick: () -> Unit
        ): Button {
            val button = makeButton(label, heightDp, textSizeSp, onClick)
            button.layoutParams = LinearLayout.LayoutParams(
                0, dp(heightDp), 1f
            ).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }
            return button
        }

        /**
         * Stage 5: makes a main-row button fill an equal vertical share
         * of its column, so the columns stretch with the (now taller)
         * main row instead of leaving dead space inside them.
         */
        private fun stretch(button: Button) {
            button.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }
        }

        /**
         * Stage 9.4 (item 6): the "Bottom Screen Sleep" button,
         * shared by both panels in the slot the Stage 5 Enable
         * Cheats toggle used to occupy. The cheats master toggle
         * itself is NOT gone - it lives in Settings -> Config ->
         * General (upstream SwitchSetting for MAIN_ENABLE_CHEATS),
         * so per the standing companion-removal rule it stays
         * available under Settings; only the panel shortcut is
         * removed. This button puts the bottom screen to sleep
         * (black); touching the bottom screen wakes it - see
         * sleepBottomScreen().
         */
        private fun makeSleepButton(
            heightDp: Int = GRID_BUTTON_HEIGHT_DP,
            textSizeSp: Float = GRID_BUTTON_TEXT_SP
        ): Button {
            val button = makeGridButton(
                activity.getString(R.string.panel_sleep), heightDp, textSizeSp
            ) {
                sleepBottomScreen()
            }
            // "Bottom Screen Sleep" is a long label - same
            // shrink-to-fit treatment as the quick toggles.
            enableAutoSizeText(button)
            return button
        }

        /**
         * X-Cube quick-settings row 2 (Stage 5): more settings
         * verified to apply LIVE by the same standard as the Stage 4
         * row - NativeConfig writes fire Config::OnConfigChanged, and
         * VideoConfig::Refresh() re-reads GFX_EFB_SCALE (internal
         * resolution) and GFX_ENHANCE_MAX_ANISOTROPY on that callback
         * (VideoConfig.cpp). Resolution cycles 1x/2x/3x as
         * requested; anisotropy mirrors the Settings UI's own values
         * (0 = Default, then 2x/4x/8x/16x).
         * Stage 8 (item 15): the VSync toggle that used to sit between
         * them is removed.
         */
        private fun buildQuickSettingsRow2(): View {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(PANEL_QUICK_ROW_DP)
                )
            }

            val resValues = intArrayOf(1, 2, 3)
            val resButton = makeGridButton("") { }
            enableAutoSizeText(resButton)
            fun refreshRes() {
                resButton.text = activity.getString(R.string.panel_quick_resolution) +
                    ": " + IntSetting.GFX_EFB_SCALE.int + "x"
            }
            resButton.setOnClickListener {
                val idx = resValues.indexOf(IntSetting.GFX_EFB_SCALE.int)
                val next = resValues[(idx + 1) % resValues.size]
                IntSetting.GFX_EFB_SCALE.setInt(NativeConfig.LAYER_BASE, next)
                refreshRes()
                confirm(activity.getString(R.string.panel_quick_resolution))
            }
            refreshRes()
            row.addView(resButton)

            // Stage 8 (item 15): the VSync toggle is REMOVED from this
            // row (Xue). VSync itself is untouched - it stays whatever
            // Settings says; the panel just no longer offers it.

            val anisoValues = intArrayOf(0, 1, 2, 3, 4)
            val anisoLabelIds = intArrayOf(
                R.string.filtering_default,
                R.string.multiple_two,
                R.string.multiple_four,
                R.string.multiple_eight,
                R.string.multiple_sixteen
            )
            val anisoButton = makeGridButton("") { }
            enableAutoSizeText(anisoButton)
            fun refreshAniso() {
                val idx = anisoValues.indexOf(IntSetting.GFX_ENHANCE_MAX_ANISOTROPY.int)
                    .coerceAtLeast(0)
                anisoButton.text = activity.getString(R.string.panel_quick_anisotropy) +
                    ": " + activity.getString(anisoLabelIds[idx])
            }
            anisoButton.setOnClickListener {
                val idx = anisoValues.indexOf(IntSetting.GFX_ENHANCE_MAX_ANISOTROPY.int)
                    .coerceAtLeast(0)
                val next = anisoValues[(idx + 1) % anisoValues.size]
                IntSetting.GFX_ENHANCE_MAX_ANISOTROPY.setInt(NativeConfig.LAYER_BASE, next)
                refreshAniso()
                confirm(activity.getString(R.string.panel_quick_anisotropy))
            }
            refreshAniso()
            row.addView(anisoButton)

            return row
        }

        /**
         * X-Cube system row (Stage 5): save-state slot selector (the
         * panel's Save/Load buttons use the chosen slot; JNI has always
         * taken a slot parameter - Stage 4 simply hardcoded 1) and the
         * master Cheats toggle.
         *
         * Stage 8 (item 14): the console Reset button is REMOVED from
         * this row (Xue, during his X-Cube game test).
         */
        private fun buildSystemRow(): View {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(PANEL_QUICK_ROW_DP)
                )
            }

            val slotButton = makeGridButton("") { }
            enableAutoSizeText(slotButton)
            fun refreshSlot() {
                slotButton.text = activity.getString(R.string.panel_state_slot) +
                    ": " + stateSlot
            }
            slotButton.setOnClickListener {
                stateSlot = stateSlot % MAX_STATE_SLOT + 1
                refreshSlot()
                confirm(activity.getString(R.string.panel_state_slot) + ": " + stateSlot)
            }
            refreshSlot()
            row.addView(slotButton)

            // Stage 9.4 (item 6): Bottom Screen Sleep takes the
            // Enable Cheats slot here too (the toggle itself lives
            // in Settings -> Config -> General).
            row.addView(makeSleepButton())

            return row
        }

        /** Stage 6: a compact stat readout for the panel header row. */
        private fun makeHeaderStatText(bold: Boolean): TextView {
            return makeText("", 13f, bold).apply {
                gravity = Gravity.CENTER
                setPadding(dp(7), 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
        }

        private fun buildTouchpad(): View {
            val frame = FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                ).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }
                background = outlinedBox()
                setOnTouchListener { view, event -> onTouchpadTouch(view, event) }
            }
            val label = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            label.addView(makeText(activity.getString(R.string.panel_touchpad), 15f, true).apply {
                // Stage 9.2 (item 5): on the Special Edition White
                // box (white fill) the accent title would be white
                // on white - use dark text there.
                setTextColor(
                    if (AccentColors.isSpecialWhite()) {
                        0xFF212121.toInt()
                    } else {
                        AccentColors.getAccent()
                    }
                )
                gravity = Gravity.CENTER
            })
            label.addView(makeText(activity.getString(R.string.panel_touchpad_hint), 11f).apply {
                setTextColor(
                    if (AccentColors.isSpecialWhite()) {
                        0xFF666666.toInt()
                    } else {
                        0xFFAAAAAA.toInt()
                    }
                )
                gravity = Gravity.CENTER
            })
            frame.addView(label)
            return frame
        }

        /**
         * X-Cube's center box: same outline as the touchpad.
         * Stage 9 (item 10): the old brand art (splash logo + the
         * "XC" app-name text) is REMOVED - Xue wants the XC logo gone
         * from the bottom screen. In its place, one original neutral
         * mark drawn for this build (ic_panel_emblem: two concentric
         * rings with a center dot), tinted with the live accent
         * color. No letters, no app name, no Nintendo art.
         */
        private fun buildEmblemBox(): View {
            val frame = FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                ).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }
                background = outlinedBox()
            }
            val content = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            content.addView(ImageView(context).apply {
                setImageResource(R.drawable.ic_panel_emblem)
                // Stage 9.2 (item 5): on the Special Edition White
                // box (white fill) a white emblem would vanish -
                // tint it the preset's gray edge color there.
                setColorFilter(
                    if (AccentColors.isSpecialWhite()) {
                        AccentColors.getAccentOutline()
                    } else {
                        AccentColors.getAccent()
                    }
                )
                layoutParams = LinearLayout.LayoutParams(dp(84), dp(84))
            })
            frame.addView(content)
            return frame
        }

        /**
         * X-Cube quick-settings row (Stage 4): toggles that genuinely
         * apply LIVE. Each one is written through NativeConfig (whose
         * Set() fires Config::OnConfigChanged), and VideoConfig's
         * RefreshConfig() re-reads all three on that callback:
         * GFX_WIDESCREEN_HACK, GFX_ASPECT_RATIO and GFX_SHOW_FPS.
         * Anything RefreshConfig does not re-read was left out on
         * purpose rather than faked.
         */
        private fun buildQuickSettingsRow(): View {
            // Stage 6: the "Quick settings" label line is gone (its
            // height goes to the main row); the buttons are self-labeled.
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(PANEL_QUICK_ROW_DP)
                )
            }

            val wideButton = makeGridButton("") { }
            enableAutoSizeText(wideButton)
            fun refreshWide() {
                wideButton.text = activity.getString(R.string.panel_quick_widescreen_hack) +
                    ": " + if (BooleanSetting.GFX_WIDESCREEN_HACK.boolean) "On" else "Off"
            }
            wideButton.setOnClickListener {
                val next = !BooleanSetting.GFX_WIDESCREEN_HACK.boolean
                BooleanSetting.GFX_WIDESCREEN_HACK.setBoolean(NativeConfig.LAYER_BASE, next)
                refreshWide()
                confirm(activity.getString(R.string.panel_quick_widescreen_hack))
            }
            refreshWide()
            row.addView(wideButton)

            val aspectLabels = intArrayOf(
                R.string.aspect_ratio_auto,
                R.string.aspect_ratio_force_sixteen_by_nine,
                R.string.aspect_ratio_force_four_by_three,
                R.string.aspect_ratio_stretch
            )
            val aspectButton = makeGridButton("") { }
            // Stage 9 (item 11): "Aspect Ratio: Stretch to Window"
            // overflowed this fixed-width button and rendered as
            // "Stretch to the…" on Xue's Thor. Shrink-to-fit like the
            // Stage 8 accent buttons; the same treatment is applied
            // to every quick/system-row toggle in this stage.
            enableAutoSizeText(aspectButton)
            fun refreshAspect() {
                val idx = IntSetting.GFX_ASPECT_RATIO.int.coerceIn(aspectLabels.indices)
                aspectButton.text = activity.getString(R.string.panel_quick_aspect) +
                    ": " + activity.getString(aspectLabels[idx])
            }
            aspectButton.setOnClickListener {
                val next = (IntSetting.GFX_ASPECT_RATIO.int.coerceIn(aspectLabels.indices) + 1) %
                    aspectLabels.size
                IntSetting.GFX_ASPECT_RATIO.setInt(NativeConfig.LAYER_BASE, next)
                refreshAspect()
                confirm(activity.getString(R.string.panel_quick_aspect))
            }
            refreshAspect()
            row.addView(aspectButton)

            val fpsButton = makeGridButton("") { }
            enableAutoSizeText(fpsButton)
            fun refreshFps() {
                fpsButton.text = activity.getString(R.string.panel_quick_show_fps) +
                    ": " + if (BooleanSetting.GFX_SHOW_FPS.boolean) "On" else "Off"
            }
            fpsButton.setOnClickListener {
                val next = !BooleanSetting.GFX_SHOW_FPS.boolean
                BooleanSetting.GFX_SHOW_FPS.setBoolean(NativeConfig.LAYER_BASE, next)
                refreshFps()
                confirm(activity.getString(R.string.panel_quick_show_fps))
            }
            refreshFps()
            row.addView(fpsButton)

            // Stage 9.1 (X-Cube quick row): Xue - Widescreen Hack,
            // Aspect Ratio and Show FPS get the darker badge fill
            // (badgeFillDark), the same stand-apart treatment as
            // X-Wii's controller profile buttons, so this quick
            // group reads as its own group. Pill shape and the
            // auto-size text above are untouched.
            setPillColor(wideButton, badgeFillDark)
            setPillColor(aspectButton, badgeFillDark)
            setPillColor(fpsButton, badgeFillDark)

            return row
        }

        private fun buildCompanionContent(): View {
            // Stage 9 (item 8): the companion root is now a FrameLayout
            // so the selected game's hero art can sit BEHIND the
            // content as this screen's background - the same art the
            // top screen's hero shows (see updateCompanionBackground).
            // Layers: [hero art] + [dark scrim - Stage 9.3 (item
            // 12): a deep shade of the accent dim at the top hero's
            // 0xB3 alpha] + [the content column built below].
            val frame = FrameLayout(context).apply {
                setBackgroundColor(Color.BLACK)
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            val backgroundView = ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            frame.addView(backgroundView)
            companionBackgroundView = backgroundView
            frame.addView(View(context).apply {
                // Stage 9.3 (item 12): the scrim is no longer flat
                // black for every theme - it is a deep shade of the
                // accent's dim color at the same 0xB3 alpha the top
                // hero uses, so the companion's background takes the
                // picked theme too (for Special Edition White the
                // light-gray dim shades down to a dark gray).
                val dim = AccentColors.getAccentDim()
                setBackgroundColor(
                    (0xB3 shl 24) or (darkenColor(dim, 0.22f) and 0x00FFFFFF)
                )
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            })
            val root = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(10), dp(14), dp(10))
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            frame.addView(root)
            // Stage 6: the Stage 4/5 title lockup (app name + platform
            // name) and the pepper logo are REMOVED from the layout -
            // not hidden, gone (Xue: dead weight; he also didn't want a
            // leftover empty/selectable area). The buttons and the
            // cover browser below expand into the freed space.
            //
            // Stage 9 (item 7): the menu rows are built first but added
            // LAST - the cover browser takes the top of the screen and
            // the whole menu (action rows, then the Add Games /
            // Settings / Accent row) sits on the BOTTOM edge of the
            // bottom screen, where Xue's thumbs already are on the
            // dual-screen Thor ("we want to reach down").
            val focusRows = mutableListOf<List<Button>>()

            // Settings | Add Games - the main menu row.
            // Stage 9.2 (item 1): the Accent button is REMOVED
            // from the companion - accent selection lives in
            // Settings only (the picker at Settings -> Interface),
            // per Xue's standing rule that companion features move
            // to Settings. The row is now Settings on the LEFT and
            // Add Games on the RIGHT, as he laid it out. (The
            // in-game panel's own accent switcher is a different
            // control and stays.)
            val buttonRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            val settings = makeButton(activity.getString(R.string.panel_settings), 44) {
                // Stage 9.1: Settings opens on the TOP screen again
                // (the Stage 8/9 bottom-display launches cost the
                // top screen its app on the real Thor - see
                // launchSettings()).
                launchSettings()
            }
            settings.layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }
            buttonRow.addView(settings)
            val addGames = makeButton(activity.getString(R.string.add_games), 44) {
                onAddGames?.invoke()
            }
            addGames.layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }
            buttonRow.addView(addGames)
            val mainFocusRow = listOf(settings, addGames)

            // Stage 6: the library's old top-right menu was moved
            // here, one button per menu item, reporting its old menu
            // item id to the host's MainPresenter handler.
            // Stage 7: Xue's removal list - Grid Options, Install
            // WAD, Load Wii System Menu, Import NAND Backup, Online
            // System Update, Netplay and About removed.
            // Stage 8 (item 13): Open File removed too (same job as
            // Add Games).
            // Stage 9 (item 3): Refresh removed.
            // Stage 9.1: Import Wii Save, the last action button, is
            // removed as well - under Xue's standing rule (features
            // removed from the companion move to Settings, they don't
            // disappear) it now lives in Settings, as does Refresh
            // Library. The companion keeps only the Settings /
            // Add Games row below (Stage 9.2 removed the Accent
            // button from it - Settings-only now).

            if (gamesProvider == null) {
                // No browser on this host: a weight-1 spacer keeps the
                // menu pinned to the bottom edge anyway (item 7).
                root.addView(View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
                    )
                })
                root.addView(buttonRow)
                // Stage 9.3 (item 13): the hint line sits at the
                // very bottom here too, below the menu row.
                root.addView(makeText(activity.getString(R.string.companion_hint), 13f).apply {
                    setTextColor(0xFF888888.toInt())
                    gravity = Gravity.CENTER
                    setPadding(0, dp(8), 0, 0)
                })
                // The main menu row is the only button row left
                // (Stage 9.1: the action rows are gone).
                focusRows.add(mainFocusRow)
                focusButtonRows = focusRows
                return frame
            }

            // Cover browser: a grid of the current tab's covers filling
            // the rest of the bottom screen, ABOVE the menu. Tap a
            // cover to select it (the top screen's showcase follows);
            // tap the selected cover again to launch the game;
            // long-press opens the game properties / artwork dialog.
            // Stage 6: compact cards (see card_game_compact.xml) and
            // no "Games" title line - more of the short display goes
            // to actual covers.
            // Stage 9.3 (item 13): the hint line is built here but
            // added LAST (below, after the menu row) - Xue wants it
            // at the very bottom of the bottom screen, not the top.
            val browserHint = makeText(activity.getString(R.string.panel_browser_hint), 11f).apply {
                setTextColor(0xFF888888.toInt())
                // Stage 9.1: Xue - the hint line sat off-center to
                // the left; center it across the bottom screen.
                gravity = Gravity.CENTER
                setPadding(0, dp(6), 0, 0)
            }
            browserEmptyView = makeText(
                activity.getString(R.string.panel_browser_empty), 13f
            ).apply {
                setTextColor(0xFFAAAAAA.toInt())
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
                )
            }
            root.addView(browserEmptyView)
            val adapter = BrowserAdapter()
            browserAdapter = adapter
            val metrics = context.resources.displayMetrics
            val widthDp = (metrics.widthPixels / metrics.density).toInt()
            // Stage 6 used ~92dp per column - Xue's v14 test: the
            // covers were "super tiny". Stage 7: ~124dp per column
            // with the enlarged card (100x140 art), so covers are
            // noticeably bigger and wider; fewer across is fine.
            // Stage 8: v15 test - still too small. ~148dp per column
            // with the 124x174 card.
            // Stage 9.1: Stage 9 test - a little bigger again.
            // ~164dp per column with the 140x196 card.
            val spanCount = (widthDp / 164).coerceIn(3, 5)
            // Fix build (versionCode 13): the RecyclerView and its
            // LayoutManager are created with the host activity context
            // (see BrowserAdapter.onCreateViewHolder) so the whole
            // browser subtree runs in the library grid's proven
            // environment; only the span-count metrics come from the
            // presentation display itself.
            browserRecyclerView = RecyclerView(activity).apply {
                layoutManager = GridLayoutManager(activity, spanCount)
                this.adapter = adapter
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
                )
            }
            root.addView(browserRecyclerView)
            // Stage 9 (item 7): the menu goes in LAST, on the bottom
            // edge - the main menu row at the very bottom.
            // Stage 9.1: the action rows that used to sit above it
            // are gone (Import Wii Save moved to Settings).
            root.addView(buttonRow)
            // Stage 9.3 (item 13): ...except the hint line, which
            // now goes under even the menu row - the very bottom
            // of the bottom screen, as Xue asked.
            root.addView(browserHint)
            // Focus rows in visual top-to-bottom order (the cover
            // grid sits above all of these; see moveFocus).
            focusRows.add(mainFocusRow)
            focusButtonRows = focusRows
            // Stage 9.2 (item 3): SMALL cycling labels in the bottom
            // screen's own top corners. Stage 9.4 (items 1+2): the
            // top screen's corner badges are deleted and cycling
            // moved to L1/R1, so these labels now read "L1 = Prev
            // Game" / "Next Game = R1" (companion_cycle_left/right)
            // and are the only on-screen hint for the bumpers. They
            // overlay the frame's corners and wear the badge
            // drawable so they stay readable over the hero art.
            val cycleLeftLabel = TextView(context).apply {
                text = activity.getString(R.string.companion_cycle_left)
                textSize = 10f
                setTextColor(Color.WHITE)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                background = badgeDrawable(context)
                setPadding(dp(8), dp(3), dp(8), dp(3))
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.START
                ).apply { setMargins(dp(6), dp(6), 0, 0) }
            }
            frame.addView(cycleLeftLabel)
            val cycleRightLabel = TextView(context).apply {
                text = activity.getString(R.string.companion_cycle_right)
                textSize = 10f
                setTextColor(Color.WHITE)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                background = badgeDrawable(context)
                setPadding(dp(8), dp(3), dp(8), dp(3))
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.END
                ).apply { setMargins(0, dp(6), dp(6), 0) }
            }
            frame.addView(cycleRightLabel)
            // Stage 9.7 (item 3) / Stage 9.8 (item 3): ONE SMALL
            // face-button hint pill directly below the R1 cycling
            // label, built exactly like the cycling labels (10sp
            // bold white text on bg_switch_badge, 8/3dp padding -
            // same height as a cycling label, only as wide as its
            // text): "A = Select" (top-right). Stage 9.7 shipped
            // two pills ("B = Select" top-left, "A = Close"
            // top-right); Stage 9.8 DELETES the B pill outright -
            // B has no bottom-control role and no hint anywhere -
            // and the surviving pill keeps the right-hand spot the
            // 9.7 "A = Close" pill had, relabeled for A's new
            // select role. The top offset is measured off the R1
            // label (its 6dp top margin + measured height + a 4dp
            // gap) so the pill sits right below it at any font
            // scale.
            cycleRightLabel.measure(
                View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED
            )
            frame.addView(TextView(context).apply {
                text = activity.getString(R.string.companion_hint_select)
                textSize = 10f
                setTextColor(Color.WHITE)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                background = badgeDrawable(context)
                setPadding(dp(8), dp(3), dp(8), dp(3))
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.END
                ).apply {
                    setMargins(0, dp(6) + cycleRightLabel.measuredHeight + dp(4), dp(6), 0)
                }
            })
            // Populate immediately; MainActivity also calls
            // refreshBrowser() whenever the library data changes.
            refreshBrowser()
            return frame
        }

        private fun swapDisc() {
            val gameId = NativeLibrary.GetCurrentGameID()
            val game = GameFileCacheManager.getGameFileByGameId(gameId)
            val secondDisc = game?.let { GameFileCacheManager.findSecondDisc(it) }
            if (secondDisc != null) {
                NativeLibrary.ChangeDisc(secondDisc.getPath())
                confirm(activity.getString(R.string.panel_swap_disc))
            } else {
                Toast.makeText(
                    activity, R.string.panel_no_second_disc, Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    companion object {
        // Stage 7: preset names for the accent switcher, in
        // AccentColors index order (same order as the Settings
        // picker's accentColorEntries array).
        private val ACCENT_NAME_IDS = intArrayOf(
            R.string.accent_color_blue,
            R.string.accent_color_purple,
            R.string.accent_color_red,
            R.string.accent_color_green,
            R.string.accent_color_orange,
            R.string.accent_color_pink,
            // Stage 9.1: seventh preset - the accent switcher cycles
            // ACCENT_NAME_IDS.size, so it joins the cycle on its own.
            R.string.accent_color_special_white,
            // Stage 9.4 (item 7): eighth preset, BLACK (index 7) -
            // appended at the END so stored indices keep meaning.
            R.string.accent_color_black
        )

        private const val STATS_INTERVAL_MS = 500L
        // Stage 8 (item 17): how often the self-heal watchdog checks
        // that the presentation is still on screen.
        private const val HEALTH_CHECK_MS = 2000L
        private const val FEEDBACK_MS = 2500L
        private const val BUTTON_HEIGHT_DP = 50
        // Stage 6 panel sizing (see buildPanelContent): fixed row
        // heights in dp; the main row takes the rest of the display.
        // Button heights are the row height minus the 4dp+4dp margins
        // makeButton/makeGridButton add.
        private const val PANEL_PADDING_DP = 8
        private const val PANEL_HEADER_DP = 30
        private const val PANEL_FEEDBACK_DP = 20
        private const val PANEL_NOTE_DP = 18
        private const val PANEL_LAYOUT_ROW_DP = 64
        private const val PANEL_CHEATS_ROW_DP = 54
        private const val PANEL_QUICK_ROW_DP = 52
        private const val PANEL_MAIN_ROW_MIN_DP = 110
        private const val CHEATS_BUTTON_HEIGHT_DP = 46
        private const val GRID_BUTTON_HEIGHT_DP = 44
        private const val GRID_BUTTON_TEXT_SP = 14f
        private const val LAYOUT_BUTTON_HEIGHT_DP = 56
        private const val LAYOUT_BUTTON_TEXT_SP = 14f
        private const val MAX_STATE_SLOT = 8
        private const val TAP_MAX_MS = 300L
        private const val TAP_PRESS_MS = 60L
        private const val STICK_MOVE_THRESHOLD = 0.5f
        private const val STICK_CENTER_THRESHOLD = 0.3f

        /** True when a secondary (presentation) display exists. */
        fun hasPresentationDisplay(context: Context): Boolean {
            val displayManager =
                context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            return displayManager.getDisplays(
                DisplayManager.DISPLAY_CATEGORY_PRESENTATION
            ).isNotEmpty()
        }
    }
}
