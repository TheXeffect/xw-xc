// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.ui.main

import android.content.pm.PackageManager
import android.os.Bundle
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.MarginLayoutParams
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout.OnRefreshListener
import com.google.android.material.appbar.AppBarLayout
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.activities.EmulationActivity
import org.dolphinemu.dolphinemu.adapters.PlatformPagerAdapter
import org.dolphinemu.dolphinemu.databinding.ActivityMainBinding
import org.dolphinemu.dolphinemu.features.settings.model.IntSetting
import org.dolphinemu.dolphinemu.features.settings.model.NativeConfig
import org.dolphinemu.dolphinemu.features.settings.ui.MenuTag
import org.dolphinemu.dolphinemu.features.settings.ui.SettingsActivity
import org.dolphinemu.dolphinemu.fragments.GridOptionDialogFragment
import org.dolphinemu.dolphinemu.services.GameFileCacheManager
import org.dolphinemu.dolphinemu.model.GameFile
import org.dolphinemu.dolphinemu.ui.dualscreen.DualScreenPanel
import org.dolphinemu.dolphinemu.ui.platform.AppVariant
import org.dolphinemu.dolphinemu.ui.platform.PlatformGamesFragment
import org.dolphinemu.dolphinemu.ui.platform.PlatformGamesView
import org.dolphinemu.dolphinemu.ui.platform.PlatformTab
import org.dolphinemu.dolphinemu.utils.AfterDirectoryInitializationRunner
import org.dolphinemu.dolphinemu.utils.DirectoryInitialization
import org.dolphinemu.dolphinemu.utils.InsetsHelper
import org.dolphinemu.dolphinemu.utils.LibraryWallpaper
import org.dolphinemu.dolphinemu.utils.Log
import org.dolphinemu.dolphinemu.utils.MenuMusic
import org.dolphinemu.dolphinemu.utils.PermissionsHandler
import org.dolphinemu.dolphinemu.utils.StartupHandler
import org.dolphinemu.dolphinemu.utils.ThemeHelper
import org.dolphinemu.dolphinemu.utils.UpdateChecker
import org.dolphinemu.dolphinemu.utils.WiiUtils

class MainActivity : AppCompatActivity(), MainView, OnRefreshListener, ThemeProvider {
    override var themeId = 0

    private val presenter = MainPresenter(this, this)

    private lateinit var binding: ActivityMainBinding

    private lateinit var menu: Menu

    // X-Wii / X-Cube Stage 4: companion/branding screen for the Thor's
    // bottom screen while the library is in the foreground.
    private var dualScreenCompanion: DualScreenPanel? = null

    // X-Wii / X-Cube Stage 9.8 HOTFIX (v26): on a fresh launch the
    // companion's bottom control is auto-engaged (silently) as soon
    // as it is up, so the D-pad works from the start - in v25
    // nothing held controller focus until L1/R1 was pressed, and
    // the top screen on the Thor is a hero showcase with no
    // focusable list to fall back on. Cleared once the engage
    // lands, and also cleared when the user hands control back to
    // the top screen, so a later library refresh never re-grabs
    // control behind their back (D-pad Down re-engages instead).
    private var launchAutoEngagePending = false

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen().setKeepOnScreenCondition { !DirectoryInitialization.areDolphinDirectoriesReady() }

        ThemeHelper.setTheme(this)
        enableEdgeToEdge()

        super.onCreate(savedInstanceState)

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setInsets()
        ThemeHelper.enableStatusBarScrollTint(this, binding.appbarMain)

        // X-Wii / X-Cube Stage 8 (item 1): there is no toolbar anymore.
        // Stage 6 moved its whole menu to the bottom-screen companion,
        // leaving an empty action-bar-height strip of dead space at the
        // top of the screen; the view is removed from activity_main.xml
        // entirely, so the top screen uses the full area. (The options
        // menu overrides below are now inert - nothing inflates them.)

        // X-Wii / X-Cube Stage 9 (item 1): the branding bar and its
        // title are gone from activity_main.xml - there is no top
        // title left to tint with the accent color.

        // X-Wii / X-Cube Stage 9.4 (item 1): the Stage 8 corner
        // switch badges are deleted from activity_main.xml, and the
        // L/R control-switching action is removed entirely - see
        // dispatchKeyEvent. Nothing to wire up here anymore.

        // X-Wii / X-Cube Stage 4: the old "Add Games" folder FAB
        // (button_add_directory) is removed from the library - it
        // duplicated Add Game, and adding games now happens from the
        // Add Games button on the bottom-screen companion instead.

        presenter.onCreate()

        // X-Wii / X-Cube Stage 9.10 (vc28): quiet GitHub update
        // check - background thread, at most one prompt per newer
        // release, completely silent when offline or when the repo
        // has no newer release. See utils/UpdateChecker.
        UpdateChecker.checkForUpdate(this)

        // Stuff in this block only happens when this activity is newly created (i.e. not a rotation)
        if (savedInstanceState == null) {
            // Stage 9.8 HOTFIX (v26): a fresh launch auto-engages
            // the companion's bottom control once it is up.
            launchAutoEngagePending = true
            StartupHandler.HandleInit(this)
            AfterDirectoryInitializationRunner().runWithLifecycle(this) {
                ThemeHelper.setCorrectTheme(this)
            }
        }
        if (!DirectoryInitialization.isWaitingForWriteAccess(this)) {
            AfterDirectoryInitializationRunner()
                .runWithLifecycle(this) { setPlatformTabsAndStartGameFileCacheService() }
        }
    }

    override fun onResume() {
        ThemeHelper.setCorrectTheme(this)

        super.onResume()
        if (DirectoryInitialization.shouldStart(this)) {
            DirectoryInitialization.start(this)
            AfterDirectoryInitializationRunner()
                .runWithLifecycle(this) { setPlatformTabsAndStartGameFileCacheService() }
        }

        presenter.onResume()

        // X-Wii / X-Cube Stage 3: loop the user's menu_music file (if any)
        // while the library is in the foreground.
        MenuMusic.start()

        // X-Wii / X-Cube Stage 8 (item 7): live library wallpaper -
        // the user's animated file if they picked one, otherwise the
        // built-in animated effect. Re-attached on every resume so a
        // new pick in Settings shows as soon as the user comes back;
        // attach() itself no-ops when nothing changed.
        if (DirectoryInitialization.areDolphinDirectoriesReady()) {
            LibraryWallpaper.attach(this, binding)
        }

        // X-Wii / X-Cube Stage 4: show the companion screen on the second
        // display (Thor bottom screen) so it never sits dark in the
        // library. The in-game control panel takes over during emulation.
        if (dualScreenCompanion == null) {
            dualScreenCompanion = DualScreenPanel(
                this,
                DualScreenPanel.Mode.COMPANION,
                // Add Games: same flow the removed folder FAB launched
                // (the picker itself opens on this main display).
                onAddGames = {
                    AfterDirectoryInitializationRunner().runWithLifecycle(this) {
                        presenter.launchFileListActivity()
                    }
                },
                // Settings moved off the library top corner onto the
                // companion screen; it still displays on the main display.
                onOpenSettings = { SettingsActivity.launch(this, MenuTag.SETTINGS) },
                // X-Wii / X-Cube Stage 6: the library's old top-right menu
                // (Grid Options, Refresh, Open File, Install WAD, System
                // Menu, Import Wii Save, Import NAND Backup, Online
                // Update, Netplay, About) now lives as buttons on the
                // companion; they run the exact same presenter handlers
                // the toolbar menu used to call.
                onMenuAction = { itemId -> presenter.handleOptionSelection(itemId, this) },
                // Stage 7: the bottom-screen accent switcher changed
                // the color - the top screen followed live by
                // re-tinting the library title.
                // Stage 9 (item 1): the library title is removed, so
                // there is nothing left up here to re-tint; the bottom
                // screens still rebuild themselves live.
                onAccentChanged = { },
                // Stage 6: controller screen switching feedback.
                onBottomControlChanged = { active ->
                    // Stage 9.8 HOTFIX (v26): the user handing
                    // control back to the top screen cancels any
                    // pending launch auto-engage, so a library
                    // refresh can't silently re-grab control.
                    if (!active) {
                        launchAutoEngagePending = false
                    }
                    Toast.makeText(
                        this,
                        if (active) R.string.companion_control_bottom
                        else R.string.companion_control_top,
                        Toast.LENGTH_SHORT
                    ).show()
                },
                // X-Wii / X-Cube Stage 5: cover browser on the bottom
                // screen. Data comes from the currently selected tab's
                // fragment; a tap selects (hero follows up top), a
                // second tap on the same cover launches the game.
                gamesProvider = {
                    currentPlatformGamesFragment()?.companionGames() ?: emptyList()
                },
                onGameSelected = { game ->
                    currentPlatformGamesFragment()?.showGameInHero(game)
                },
                onGameLaunch = { game -> launchGameFromCompanion(game) }
            )
        }
        dualScreenCompanion?.start()
        // Stage 6: if the presentation was dismissed while this activity
        // was covered (e.g. by Settings), bring it back.
        dualScreenCompanion?.ensureShown()
        dualScreenCompanion?.refreshBrowser()
        // Stage 9.8 HOTFIX (v26): launch auto-engage - hand the
        // D-pad to the bottom screen right away on a fresh launch
        // (silent: no toast on every start). If the browser data
        // isn't in yet the engage still lands on the menu row and
        // showGames() retries once the library arrives.
        if (launchAutoEngagePending &&
            dualScreenCompanion?.engageBottomControl(
                notify = false, reason = "launch auto-engage"
            ) == true
        ) {
            launchAutoEngagePending = false
        }
    }

    /**
     * Stage 5: the fragment behind the currently selected platform tab.
     *
     * Fix build (versionCode 13): the pager position is NOT a
     * PlatformTab value. The flavors show different tab lists (X-Wii:
     * [WII, WIIWARE] at positions 0-1; X-Cube: [GAMECUBE] at position
     * 0) while fragments are tagged by tab value, so feeding
     * currentItem into PlatformTab.fromInt() returned no fragment on
     * X-Wii's Wii tab and the wrong fragment on its WiiWare tab. Map
     * position -> tab through the same list the pager adapter uses.
     */
    private fun currentPlatformGamesFragment(): PlatformGamesFragment? {
        if (!::binding.isInitialized) {
            return null
        }
        // Stage 9 (item 1): map through the PAGER's tab list (the same
        // list the adapter pages through), not the allowed-platforms
        // list - X-Wii's pager has one page now.
        val tabs = AppVariant.getPagerPlatformTabs()
        val tab = tabs.getOrNull(binding.pagerPlatforms.currentItem) ?: return null
        return getPlatformGamesView(tab) as? PlatformGamesFragment
    }

    /** Stage 5: same launch path as a tap on the top-screen grid. */
    private fun launchGameFromCompanion(game: GameFile) {
        val paths = GameFileCacheManager.findSecondDiscAndGetPaths(game)
        EmulationActivity.launch(this, paths, false)
    }

    override fun onPause() {
        // X-Wii / X-Cube Stage 6 (bug fix): the companion is NO LONGER
        // stopped here. Stage 4 stopped it on every pause, so opening
        // Settings (or any other activity) over the library dismissed
        // the bottom screen - Xue: "when I click setting the bottom
        // screen just disappears." The companion now stays up while
        // Settings is open; it is torn down in onDestroy instead. When a
        // game launches, EmulationActivity's own Presentation is shown
        // on the same display afterwards, so it covers the companion
        // for the duration of the game and the companion reappears when
        // the game exits.
        //
        // X-Wii / X-Cube Stage 3: music stops when the library leaves the
        // foreground (including when a game launches).
        MenuMusic.stop()
        super.onPause()
    }

    override fun onDestroy() {
        dualScreenCompanion?.stop()
        dualScreenCompanion = null
        super.onDestroy()
    }

    /**
     * Library gamepad routing.
     *
     * Stage 9.4 (items 1+2): the Stage 6 L/R control-switching
     * action is REMOVED entirely - L1 no longer hands control to
     * the bottom screen and R1 no longer hands it back (Xue's v20
     * test: "we don't have any use for the top screen anymore...
     * We don't want those actions anymore"), and the top-screen
     * corner badges that advertised it are deleted. In their
     * place, L1 / R1 now cycle the library's game selection
     * (L1 = previous game, R1 = next game, wrapping), replacing
     * the Stage 9.2/9.3 L2/R2 cycling - both its keycode path and
     * the Stage 9.3 analog trigger-axis path are gone; L1/R1 are
     * plain digital buttons (KEYCODE_BUTTON_L1 / R1), the same
     * keycodes Stage 6 proved reach this activity on the Thor.
     *
     * Cycling is routed BEFORE the bottom-control branch so the
     * presses behave the same whether or not the bottom screen
     * currently has controller focus. The panel returns false
     * when it has nothing to cycle (no presentation, empty
     * library), and the press then falls through untouched.
     * Cycling engages the companion's grid focus so the highlight
     * shows where the selection landed; A is the companion's
     * select button while it has focus (Stage 9.8 - B's 9.7
     * select role never fired on the Thor and is deleted;
     * handled in the panel).
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val companion = dualScreenCompanion
        if ((event.keyCode == KeyEvent.KEYCODE_BUTTON_L1 ||
                event.keyCode == KeyEvent.KEYCODE_BUTTON_R1) &&
            event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
            companion?.cycleGameSelection(
                if (event.keyCode == KeyEvent.KEYCODE_BUTTON_L1) -1 else 1
            ) == true
        ) {
            return true
        }
        // Stage 9.8 HOTFIX (v26): D-pad DOWN handoff - while the
        // bottom screen does NOT hold control, a Down press flows
        // straight into the bottom panel instead of requiring an
        // L1/R1 (or tap) first. On the Thor the top screen is a
        // hero showcase with no focusable list (Stage 6 hides the
        // grid when a presentation display exists), so there is
        // no "bottom row of the top list" to detect - Down IS the
        // flow-in gesture, and the panel's D-pad Up at its top
        // edge hands control back. On single-screen devices
        // engageBottomControl() returns false (no presentation)
        // and the press falls through to stock grid navigation.
        if (companion != null && !companion.isBottomControlActive() &&
            event.keyCode == KeyEvent.KEYCODE_DPAD_DOWN &&
            event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 &&
            companion.engageBottomControl(notify = true, reason = "D-pad down handoff")
        ) {
            return true
        }
        if (companion != null && companion.isBottomControlActive()) {
            // Stage 9.8: log every key routed while the bottom
            // screen has control. Xue's v24/v25 device tests
            // together proved the Thor's face buttons arrive
            // SWAPPED in this input path: v24's BUTTON_B branch
            // selected on physical A, v25's BUTTON_A branch
            // selected on physical B - so physical A sends
            // KEYCODE_BUTTON_B and physical B sends
            // KEYCODE_BUTTON_A (v26 routes the panel accordingly;
            // see the audit in logs/stage9-8-hotfix.log). The
            // [BottomControlKey] capture stays in place so a
            // device test can confirm the mapping directly.
            Log.info(
                "[BottomControlKey] keyCode=" + event.keyCode +
                    " action=" + event.action +
                    " repeat=" + event.repeatCount
            )
            if (companion.handleBottomControlKey(event)) {
                return true
            }
            // While the bottom screen has control, swallow the rest of
            // the gamepad so the top screen doesn't react behind it.
            if (isGamepadKey(event.keyCode)) {
                return true
            }
            return super.dispatchKeyEvent(event)
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        // Stage 9.4 (item 2): the Stage 9.3 trigger-axis cycling
        // path is removed with the rest of the L2/R2 cycling; the
        // only motion routing left is the bottom screen's stick
        // navigation while it holds controller focus.
        val companion = dualScreenCompanion
        if (companion != null && companion.isBottomControlActive() &&
            companion.handleBottomControlMotion(event)
        ) {
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    private fun isGamepadKey(keyCode: Int): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B,
            KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y,
            KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1,
            KeyEvent.KEYCODE_BUTTON_L2, KeyEvent.KEYCODE_BUTTON_R2,
            KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_SELECT,
            KeyEvent.KEYCODE_BUTTON_MODE -> true

            else -> false
        }
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) {
            MainPresenter.skipRescanningLibrary()
        } else if (DirectoryInitialization.areDolphinDirectoriesReady()) {
            // If the currently selected platform tab changed, save it to disk
            NativeConfig.save(NativeConfig.LAYER_BASE)
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_game_grid, menu)
        this.menu = menu
        // X-Cube has no Wii content, so the Wii System Menu entry doesn't apply.
        menu.findItem(R.id.menu_load_wii_system_menu)?.isVisible =
            !AppVariant.isGameCubeOnly
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        AfterDirectoryInitializationRunner().runWithLifecycle(this) {
            if (WiiUtils.isSystemMenuInstalled()) {
                val resId =
                    if (WiiUtils.isSystemMenuvWii()) R.string.grid_menu_load_vwii_system_menu_installed else R.string.grid_menu_load_wii_system_menu_installed

                // If this callback ends up running after another call to onCreateOptionsMenu,
                // we need to use the new Menu passed to the latest call of onCreateOptionsMenu.
                // Therefore, we use a field here instead of the onPrepareOptionsMenu argument.
                // Stage 6: the item no longer exists in the (now empty)
                // top menu - it lives on the bottom-screen companion -
                // so this lookup must be null-safe.
                this.menu.findItem(R.id.menu_load_wii_system_menu)?.title =
                    getString(resId, WiiUtils.getSystemMenuVersion())
            }
        }
        return super.onPrepareOptionsMenu(menu)
    }

    /**
     * MainView
     */
    override fun setVersionString(version: String) {
        // X-Wii / X-Cube Stage 8 (items 5/8): deliberately NOT shown.
        // The version string used to be written into the toolbar
        // subtitle - the text at the very top-left corner of the top
        // screen, which rendered clipped and which Xue asked to have
        // removed entirely. The toolbar itself is gone (item 1), and
        // the build string is not displayed anywhere in the library.
    }

    override fun launchSettingsActivity(menuTag: MenuTag?) {
        SettingsActivity.launch(this, menuTag)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == PermissionsHandler.REQUEST_CODE_WRITE_PERMISSION) {
            if (grantResults[0] == PackageManager.PERMISSION_DENIED) {
                PermissionsHandler.setWritePermissionDenied()
            }

            DirectoryInitialization.start(this)
            AfterDirectoryInitializationRunner()
                .runWithLifecycle(this) { setPlatformTabsAndStartGameFileCacheService() }
        }
    }

    /**
     * Called by the framework whenever any actionbar/toolbar icon is clicked.
     *
     * @param item The icon that was clicked on.
     * @return True if the event was handled, false to bubble it up to the OS.
     */
    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return presenter.handleOptionSelection(item.itemId, this)
    }

    /**
     * Called when the user requests a refresh by swiping down.
     */
    override fun onRefresh() {
        setRefreshing(true)
        GameFileCacheManager.startRescan()
    }

    /**
     * Shows or hides the loading indicator.
     */
    override fun setRefreshing(refreshing: Boolean) =
        forEachPlatformGamesView { view: PlatformGamesView -> view.setRefreshing(refreshing) }

    /**
     * To be called when the game file cache is updated.
     */
    override fun showGames() {
        forEachPlatformGamesView { obj: PlatformGamesView -> obj.showGames() }
        // Stage 5: keep the bottom-screen cover browser in sync.
        dualScreenCompanion?.refreshBrowser()
        // Stage 9.8 HOTFIX (v26): the library may only arrive
        // after onResume ran - retry the launch auto-engage here
        // so the initial focus lands on a real cover.
        if (launchAutoEngagePending &&
            dualScreenCompanion?.engageBottomControl(
                notify = false, reason = "launch auto-engage (library ready)"
            ) == true
        ) {
            launchAutoEngagePending = false
        }
    }

    override fun reloadGrid() {
        forEachPlatformGamesView { obj: PlatformGamesView -> obj.refetchMetadata() }
    }

    override fun showGridOptions() =
        GridOptionDialogFragment().show(supportFragmentManager, "gridOptions")

    private fun forEachPlatformGamesView(action: (PlatformGamesView) -> Unit) {
        for (platformTab in PlatformTab.values()) {
            val fragment = getPlatformGamesView(platformTab)
            if (fragment != null) {
                action(fragment)
            }
        }
    }

    private fun getPlatformGamesView(platformTab: PlatformTab): PlatformGamesView? {
        val fragmentTag =
            "android:switcher:" + binding.pagerPlatforms.id + ":" + platformTab.toInt()
        return supportFragmentManager.findFragmentByTag(fragmentTag) as PlatformGamesView?
    }

    // Don't call this before DirectoryInitialization completes.
    private fun setPlatformTabsAndStartGameFileCacheService() {
        // X-Wii / X-Cube Stage 3: directories are ready here, so the menu
        // music file (if the user supplied one) can start now.
        MenuMusic.start()

        // X-Wii / X-Cube Stage 8 (item 7): directories are ready, so the
        // library wallpaper (user file or built-in effect) can attach.
        LibraryWallpaper.attach(this, binding)

        // X-Wii / X-Cube Stage 7 (accent bug): Dolphin.ini is loaded by
        // now, so the saved accent can finally be read; rebuild the
        // companion if it was built with the pre-init (default) accent.
        // (Stage 9: the top title this also used to re-tint is removed.)
        dualScreenCompanion?.refreshAccent()

        val platformPagerAdapter = PlatformPagerAdapter(
            supportFragmentManager, this
        )
        binding.pagerPlatforms.adapter = platformPagerAdapter
        binding.pagerPlatforms.offscreenPageLimit = platformPagerAdapter.count

        // X-Wii / X-Cube Stage 9.3 (item 14): the TabLayout is GONE
        // from activity_main.xml - there is no tab strip left to set
        // up or listen to. Each flavor's pager has exactly one page
        // (Stage 9 removed X-Wii's WiiWare page; X-Cube always had
        // one), so the old tab-selected bookkeeping (saving
        // MAIN_LAST_PLATFORM_TAB, refreshing the bottom browser on
        // tab switches) has nothing to react to anymore. The pager
        // and the single game list work exactly as they did.

        binding.pagerPlatforms.currentItem = IntSetting.MAIN_LAST_PLATFORM_TAB.int

        // X-Wii / X-Cube Stage 7: lock pager SWIPING in dual-screen
        // showcase mode. The stock ViewPager changed pages on any
        // horizontal drag across the top screen, which moved the
        // showcase to the other tab's fragment while the bottom
        // browser still showed the previous list - one root of the
        // top/bottom mismatch, and the "top swipes sideways for no
        // reason" Xue reported. Consuming all touches at the pager
        // leaves ViewPager nothing to page with, so the two screens
        // can no longer drift apart. Single-screen devices keep the
        // stock swipe. (Stage 9.3: the tab strip that used to switch
        // pages is removed entirely - item 14 - and each flavor has
        // a single page left anyway.)
        if (DualScreenPanel.hasPresentationDisplay(this)) {
            binding.pagerPlatforms.setOnTouchListener { _, _ -> true }
        }

        showGames()

        // Stage 9.8 HOTFIX (v26): single-screen devices have no
        // companion to hold controller focus, so give the top
        // grid's first cover Android view focus at startup -
        // the same "D-pad works from launch" fix in the form
        // that applies there. (On the Thor the grid is hidden in
        // showcase mode and the companion auto-engage above
        // covers it instead.)
        if (!DualScreenPanel.hasPresentationDisplay(this)) {
            currentPlatformGamesFragment()?.focusFirstGame()
        }
        GameFileCacheManager.startLoad()
    }

    override fun setTheme(themeId: Int) {
        super.setTheme(themeId)
        this.themeId = themeId
    }

    private fun setInsets() =
        ViewCompat.setOnApplyWindowInsetsListener(binding.appbarMain) { _: View?, windowInsets: WindowInsetsCompat ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())

            InsetsHelper.insetAppBar(insets, binding.appbarMain)

            binding.pagerPlatforms.setPadding(insets.left, 0, insets.right, 0)

            InsetsHelper.applyNavbarWorkaround(insets.bottom, binding.workaroundView)

            // Stage 9.4 (item 1): the corner switch badges that used
            // to need their own status-bar inset here are deleted.

            windowInsets
        }
}
