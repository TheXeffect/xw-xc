// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.ui.platform

import org.dolphinemu.dolphinemu.BuildConfig
import org.dolphinemu.dolphinemu.model.GameFile

/**
 * X-Wii / X-Cube fork: identifies which single-platform app this build is.
 *
 * The value comes from the product flavor (see app/build.gradle.kts):
 * PLATFORM_MODE 1 = X-Wii (Wii games only), 2 = X-Cube (GameCube games only).
 * The native emulation engine is unchanged; the restriction is enforced at
 * the app layer (library tabs, game list filtering, boot checks).
 */
object AppVariant {
    private const val PLATFORM_MODE_WII = 1
    private const val PLATFORM_MODE_GAMECUBE = 2

    @JvmStatic
    val isWiiOnly: Boolean
        get() = BuildConfig.PLATFORM_MODE == PLATFORM_MODE_WII

    @JvmStatic
    val isGameCubeOnly: Boolean
        get() = BuildConfig.PLATFORM_MODE == PLATFORM_MODE_GAMECUBE

    /**
     * The platform tabs this app shows, in display order.
     * X-Wii keeps the Wii and WiiWare tabs; X-Cube keeps only GameCube.
     */
    @JvmStatic
    fun getVisiblePlatformTabs(): List<PlatformTab> {
        return if (isWiiOnly) {
            listOf(PlatformTab.WII, PlatformTab.WIIWARE)
        } else {
            listOf(PlatformTab.GAMECUBE)
        }
    }

    /**
     * X-Wii / X-Cube Stage 9 (item 1): the tabs the library pager
     * actually pages through. This is deliberately a separate list
     * from [getVisiblePlatformTabs] (which also drives game
     * filtering): Xue's Stage 8 test - the right-hand WiiWare page
     * (the "folder" page, ic_folder in the pager adapter) sat blank
     * because he has no WiiWare titles, and he asked for the blank
     * page to be removed so there is nothing to move right to.
     * X-Wii therefore pages through the Wii tab ONLY. WiiWare stays
     * an allowed platform (games still scan/cache as before); it
     * just has no page until this list grows a second entry again.
     * X-Cube already had a single page.
     */
    @JvmStatic
    fun getPagerPlatformTabs(): List<PlatformTab> {
        return if (isWiiOnly) {
            listOf(PlatformTab.WII)
        } else {
            listOf(PlatformTab.GAMECUBE)
        }
    }

    @JvmStatic
    fun isPlatformAllowed(platform: Platform): Boolean {
        return getVisiblePlatformTabs().contains(platform.toPlatformTab())
    }

    @JvmStatic
    fun isGameAllowed(game: GameFile): Boolean {
        return isPlatformAllowed(Platform.fromInt(game.getPlatform()))
    }
}
