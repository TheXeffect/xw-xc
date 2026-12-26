// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import org.dolphinemu.dolphinemu.features.settings.model.IntSetting
import org.dolphinemu.dolphinemu.ui.platform.AppVariant

/**
 * X-Wii / X-Cube Stage 4: user-selectable accent color.
 *
 * The choice is stored in IntSetting.MAIN_ACCENT_COLOR (Dolphin.ini,
 * [Android] AccentColor) as an index into the preset list below, picked
 * from Settings -> Config -> Interface -> Accent Color. A one-time
 * first-run migration in DirectoryInitialization writes the flavor
 * default (blue in X-Wii, GameCube purple in X-Cube) so upgraders and
 * fresh installs start on the color their flavor shipped with in
 * Stage 3.
 *
 * The accent drives the surfaces Stage 3 built on R.color.brand_accent:
 * the dual-screen panel (title + button backgrounds + touchpad outline)
 * and the library branding bar. The wider Material3 scheme does not
 * follow it: those colors are compile-time resource overlays selected
 * by the separate Interface Theme setting.
 *
 * Stage 9.1 adds a seventh preset, SPECIAL_WHITE ("Special Edition
 * White"): a white accent with a gray outline and a raised, 3D-ish
 * feel instead of a flat color. Where the accent fills a shape
 * behind light text (the focused pill button) it renders as white
 * fill + gray stroke + dark text; where it draws an outline (cover
 * focus frame, touchpad/emblem box stroke) getAccentOutline()
 * returns the gray edge color; flat tints and text use the white
 * itself. Dim role: light gray.
 *
 * Stage 9.4 (item 7) adds an eighth preset, BLACK (index 7,
 * appended at the END so every stored index keeps its meaning):
 * pure black accent with a near-black charcoal dim. Xue's rule
 * for it: while black is active, panel/button text stays WHITE -
 * DualScreenPanel's restingTextColor() already returns white for
 * every preset except Special Edition White, so black follows
 * the normal path (accent-tinted body + white text) with no
 * special case needed. One exception, in getAccentOutline():
 * a pure-black outline would vanish on the panel's dark
 * surfaces, so black's outline is the dim charcoal - the same
 * reason Special Edition White's outline is gray.
 */
object AccentColors {
    const val BLUE = 0
    const val PURPLE = 1
    const val RED = 2
    const val GREEN = 3
    const val ORANGE = 4
    const val PINK = 5
    const val SPECIAL_WHITE = 6
    const val BLACK = 7

    // Same blue/purple as the Stage 3 brand_accent resources; the other
    // presets follow the same Tailwind-style 500/700 pairing.
    private val ACCENTS = intArrayOf(
        0xFF3B82F6.toInt(), // Blue
        0xFF8B5CF6.toInt(), // GameCube purple
        0xFFEF4444.toInt(), // Red
        0xFF22C55E.toInt(), // Green
        0xFFF97316.toInt(), // Orange
        0xFFEC4899.toInt(), // Pink
        0xFFFFFFFF.toInt(), // Special Edition White
        0xFF000000.toInt() // Black
    )

    private val ACCENTS_DIM = intArrayOf(
        0xFF1D4ED8.toInt(), // Blue
        0xFF6D28D9.toInt(), // GameCube purple
        0xFFB91C1C.toInt(), // Red
        0xFF15803D.toInt(), // Green
        0xFFC2410C.toInt(), // Orange
        0xFFBE185D.toInt(), // Pink
        0xFFBDBDBD.toInt(), // Special Edition White (light gray)
        0xFF212121.toInt() // Black (near-black charcoal)
    )

    /** The gray edge color of the Special Edition White preset. */
    private const val SPECIAL_WHITE_OUTLINE = 0xFF6E6E6E.toInt()

    /**
     * Stage 9.3 (item 5): Special Edition White's HIGHLIGHT colors.
     * With the white preset active, a white (or light-gray)
     * selection highlight is invisible against the white pills -
     * Xue couldn't tell what he was selecting. Wherever the accent
     * drives a highlight/focus (focused pill fill, cover focus
     * frame, selected-cover tint), the white preset uses LIGHT red
     * instead: Material Red 400 for the highlight itself, Red 300
     * for its dimmer selected-state tint. The preset's resting
     * style (white pill, gray outline) is unchanged.
     */
    private const val SPECIAL_WHITE_HIGHLIGHT = 0xFFEF5350.toInt()
    private const val SPECIAL_WHITE_HIGHLIGHT_DIM = 0xFFE57373.toInt()

    /**
     * The accent index this flavor starts with before the user picks one.
     * Stage 9.3 (item 4): Special Edition White in BOTH flavors - Xue
     * tried it in v19, liked it, and made it the default. (Stages 4-9.2
     * defaulted to blue in X-Wii and GameCube purple in X-Cube.)
     * Stage 9.7 (item 4): per-app defaults for the final build -
     * X-Wii keeps Special Edition White; X-Cube goes back to
     * GameCube PURPLE, its Stage 4 flavor color. All presets stay
     * in the picker in both apps. The Stage 4 first-run migration
     * that consumes this has already run on upgraded installs, so
     * this only shapes fresh installs; a stored user pick is never
     * overwritten. (IntSetting.MAIN_ACCENT_COLOR's enum default
     * stays 6 - an enum constant can't vary per flavor; the
     * migration writes this per-flavor value into the base layer
     * at first directory init, before the library UI reads it.)
     */
    @JvmStatic
    fun defaultIndex(): Int = if (AppVariant.isGameCubeOnly) PURPLE else SPECIAL_WHITE

    /** The user's chosen accent index, clamped to the preset range. */
    @JvmStatic
    fun selectedIndex(): Int =
        IntSetting.MAIN_ACCENT_COLOR.int.coerceIn(ACCENTS.indices)

    @JvmStatic
    fun getAccent(): Int = ACCENTS[selectedIndex()]

    @JvmStatic
    fun getAccentDim(): Int = ACCENTS_DIM[selectedIndex()]

    /** True when the Special Edition White preset is selected. */
    @JvmStatic
    fun isSpecialWhite(): Boolean = selectedIndex() == SPECIAL_WHITE

    /** True when the Black preset is selected (Stage 9.4 item 7). */
    @JvmStatic
    fun isBlack(): Boolean = selectedIndex() == BLACK

    /**
     * The color for OUTLINES drawn in the accent: the accent itself
     * for the six flat presets; the gray edge color for Special
     * Edition White, whose white would vanish as a bare outline on
     * light artwork; the dim charcoal for Black, whose pure black
     * would vanish on the panel's dark surfaces.
     */
    @JvmStatic
    fun getAccentOutline(): Int = when {
        isSpecialWhite() -> SPECIAL_WHITE_OUTLINE
        isBlack() -> getAccentDim()
        else -> getAccent()
    }

    /**
     * Stage 9.3 (item 5): the color for HIGHLIGHTS / focus states
     * driven by the accent (the controller-focused pill's fill, the
     * focused cover's frame). The accent itself for the six flat
     * presets; LIGHT red for Special Edition White, whose white
     * highlight was invisible on its own white pills.
     */
    @JvmStatic
    fun getHighlightColor(): Int =
        if (isSpecialWhite()) SPECIAL_WHITE_HIGHLIGHT else getAccent()

    /**
     * Stage 9.3 (item 5): the dimmer companion of [getHighlightColor]
     * for selected-state tints (the selected cover's background in
     * the bottom browser). The dim accent for the flat presets;
     * light red (Red 300) for Special Edition White.
     */
    @JvmStatic
    fun getHighlightDim(): Int =
        if (isSpecialWhite()) SPECIAL_WHITE_HIGHLIGHT_DIM else getAccentDim()
}
