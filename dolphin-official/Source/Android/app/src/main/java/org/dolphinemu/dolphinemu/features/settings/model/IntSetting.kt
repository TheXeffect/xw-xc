// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.features.settings.model

import android.content.pm.ActivityInfo
import org.dolphinemu.dolphinemu.NativeLibrary
import org.dolphinemu.dolphinemu.overlay.InputOverlayPointer
import java.util.*

enum class IntSetting(
    private val file: String,
    private val section: String,
    private val key: String,
    private val defaultValue: Int
) : AbstractIntSetting {
    // These entries have the same names and order as in C++, just for consistency.
    MAIN_CPU_CORE(
        Settings.FILE_DOLPHIN,
        Settings.SECTION_INI_CORE,
        "CPUCore",
        NativeLibrary.DefaultCPUCore()
    ),
    MAIN_GC_LANGUAGE(Settings.FILE_DOLPHIN, Settings.SECTION_INI_CORE, "SelectedLanguage", 0),
    MAIN_MEM1_SIZE(Settings.FILE_DOLPHIN, Settings.SECTION_INI_CORE, "MEM1Size", 0x01800000),
    MAIN_MEM2_SIZE(Settings.FILE_DOLPHIN, Settings.SECTION_INI_CORE, "MEM2Size", 0x04000000),
    MAIN_SLOT_A(Settings.FILE_DOLPHIN, Settings.SECTION_INI_CORE, "SlotA", 8),
    MAIN_SLOT_B(Settings.FILE_DOLPHIN, Settings.SECTION_INI_CORE, "SlotB", 255),
    MAIN_SERIAL_PORT_1(Settings.FILE_DOLPHIN, Settings.SECTION_INI_CORE, "SerialPort1", 255),
    MAIN_FALLBACK_REGION(Settings.FILE_DOLPHIN, Settings.SECTION_INI_CORE, "FallbackRegion", 2),
    MAIN_SI_DEVICE_0(Settings.FILE_DOLPHIN, Settings.SECTION_INI_CORE, "SIDevice0", 6),
    MAIN_SI_DEVICE_1(Settings.FILE_DOLPHIN, Settings.SECTION_INI_CORE, "SIDevice1", 0),
    MAIN_SI_DEVICE_2(Settings.FILE_DOLPHIN, Settings.SECTION_INI_CORE, "SIDevice2", 0),
    MAIN_SI_DEVICE_3(Settings.FILE_DOLPHIN, Settings.SECTION_INI_CORE, "SIDevice3", 0),
    MAIN_AUDIO_VOLUME(Settings.FILE_DOLPHIN, Settings.SECTION_INI_DSP, "Volume", 100),
    MAIN_AUDIO_BUFFER_SIZE(Settings.FILE_DOLPHIN, Settings.SECTION_INI_DSP, "AudioBufferSize", 80),
    MAIN_OVERLAY_GC_CONTROLLER(
        Settings.FILE_DOLPHIN,
        Settings.SECTION_INI_ANDROID,
        "OverlayGCController",
        0
    ),

    // Defaults to GameCube controller 1
    MAIN_OVERLAY_WII_CONTROLLER(
        Settings.FILE_DOLPHIN,
        Settings.SECTION_INI_ANDROID,
        "OverlayWiiController",
        4
    ),

    // Defaults to Wii Remote 1
    MAIN_CONTROL_SCALE(Settings.FILE_DOLPHIN, Settings.SECTION_INI_ANDROID, "ControlScale", 50),
    MAIN_CONTROL_OPACITY(Settings.FILE_DOLPHIN, Settings.SECTION_INI_ANDROID, "ControlOpacity", 65),
    MAIN_EMULATION_ORIENTATION(
        Settings.FILE_DOLPHIN,
        Settings.SECTION_INI_ANDROID,
        "EmulationOrientation",
        ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
    ),
    MAIN_INTERFACE_THEME(Settings.FILE_DOLPHIN, Settings.SECTION_INI_ANDROID, "InterfaceTheme", 0),

    // X-Wii / X-Cube Stage 4: accent color preset index (see utils/AccentColors).
    // The enum default only matters before the Stage 4 first-run migration
    // writes the flavor default (blue in X-Wii, purple in X-Cube).
    // Stage 9.3 (item 4): the fresh-install default is now Special
    // Edition White (index 6) in BOTH flavors - Xue tried it in v19
    // and picked it as the default. Existing installs keep whatever
    // they have saved; this default only applies when no AccentColor
    // key exists yet.
    // Stage 9.7 (item 4): the per-app fresh defaults are Special
    // Edition White for X-Wii and GameCube Purple (index 1) for
    // X-Cube, applied by AccentColors.defaultIndex() through the
    // Stage 4 migration (an enum constant can't vary per flavor,
    // so this shared default stays 6 and the migration writes the
    // flavor's value at first directory init).
    MAIN_ACCENT_COLOR(Settings.FILE_DOLPHIN, Settings.SECTION_INI_ANDROID, "AccentColor", 6),

    // X-Wii / X-Cube Stage 9.3 (items 6-8): library UI sound effect
    // picks (utils/UiSounds sound ids; 0 = Off).
    // Stage 9.4 (item 4): the sound pack was replaced wholesale.
    // Stage 9.5 (item 2): the pack was replaced AGAIN - the ids are
    // unchanged, so the defaults below still read move = Pebble
    // Tap (3), confirm = Stardust Twinkle (1), and a value stored
    // by an earlier stage selects the new pack's sound with that
    // id (see UiSounds).
    MAIN_UI_MOVE_SOUND(Settings.FILE_DOLPHIN, Settings.SECTION_INI_ANDROID, "UiMoveSound", 3),
    MAIN_UI_CONFIRM_SOUND(
        Settings.FILE_DOLPHIN,
        Settings.SECTION_INI_ANDROID,
        "UiConfirmSound",
        1
    ),

    // X-Wii / X-Cube Stage 9.5 (item 1): volume controls, 0-100%.
    // UiSoundVolume scales utils/UiSounds playback (100 = full).
    // MenuMusicVolume scales utils/MenuMusic playback; its default
    // of 60 preserved the level MenuMusic hard-coded (0.6f) before
    // the slider existed, so existing installs sounded unchanged
    // until the slider was moved.
    // Stage 9.7 (item 5): BOTH defaults are now 0 - UI sounds and
    // menu music are OFF out of the box (Xue: "leave it off, all
    // of it"). The sliders and the sound pack stay in Settings,
    // fully available; these are only the values used when no key
    // is stored yet, so an existing install's saved volumes are
    // NOT reset.
    MAIN_UI_SOUND_VOLUME(Settings.FILE_DOLPHIN, Settings.SECTION_INI_ANDROID, "UiSoundVolume", 0),
    MAIN_MENU_MUSIC_VOLUME(
        Settings.FILE_DOLPHIN,
        Settings.SECTION_INI_ANDROID,
        "MenuMusicVolume",
        0
    ),

    // X-Wii / X-Cube Stage 9.3 (item 9): hero art visibility on the
    // library top screen (0 = Show, 2 = Hide) so the library
    // wallpaper can show through the cover + hero art.
    // Stage 9.4 (item 3): the Blur mode (1) is removed - a stored
    // 1 now falls through to Show in PlatformGamesFragment.
    MAIN_HERO_ART_MODE(Settings.FILE_DOLPHIN, Settings.SECTION_INI_ANDROID, "HeroArtMode", 0),
    MAIN_INTERFACE_THEME_MODE(
        Settings.FILE_DOLPHIN,
        Settings.SECTION_INI_ANDROID,
        "InterfaceThemeMode",
        -1
    ),
    MAIN_LAST_PLATFORM_TAB(
        Settings.FILE_DOLPHIN,
        Settings.SECTION_INI_ANDROID,
        "LastPlatformTab",
        0
    ),
    MAIN_IR_MODE(
        Settings.FILE_DOLPHIN,
        Settings.SECTION_INI_ANDROID,
        "IRMode",
        InputOverlayPointer.MODE_FOLLOW
    ),
    MAIN_DOUBLE_TAP_BUTTON(
        Settings.FILE_DOLPHIN,
        Settings.SECTION_INI_ANDROID_OVERLAY_BUTTONS,
        "DoubleTapButton",
        NativeLibrary.ButtonType.WIIMOTE_BUTTON_A
    ),
    SYSCONF_LANGUAGE(Settings.FILE_SYSCONF, "IPL", "LNG", 0x01),
    SYSCONF_SOUND_MODE(Settings.FILE_SYSCONF, "IPL", "SND", 0x01),
    SYSCONF_SENSOR_BAR_POSITION(Settings.FILE_SYSCONF, "BT", "BAR", 0x01),
    SYSCONF_SENSOR_BAR_SENSITIVITY(Settings.FILE_SYSCONF, "BT", "SENS", 0x03),
    SYSCONF_SPEAKER_VOLUME(Settings.FILE_SYSCONF, "BT", "SPKV", 0x58),
    GFX_ASPECT_RATIO(Settings.FILE_GFX, Settings.SECTION_GFX_SETTINGS, "AspectRatio", 0),
    GFX_SAFE_TEXTURE_CACHE_COLOR_SAMPLES(
        Settings.FILE_GFX,
        Settings.SECTION_GFX_SETTINGS,
        "SafeTextureCacheColorSamples",
        128
    ),
    GFX_PNG_COMPRESSION_LEVEL(
        Settings.FILE_GFX,
        Settings.SECTION_GFX_SETTINGS,
        "PNGCompressionLevel",
        6
    ),
    GFX_MSAA(Settings.FILE_GFX, Settings.SECTION_GFX_SETTINGS, "MSAA", 1),
    // X-Wii / X-Cube Stage 9.3 (item 3): fresh-install defaults picked
    // by Xue for the Thor - 2x internal resolution (the panel's own
    // cycle uses 1/2/3 for 1x/2x/3x) and Hybrid Ubershaders
    // (ShaderCompilationMode 2 = AsynchronousUberShaders, labeled
    // "Hybrid Ubershaders" in the Settings UI). These are only the
    // fallbacks used when GFX.ini has no value yet; an existing
    // install's saved settings are untouched.
    GFX_EFB_SCALE(Settings.FILE_GFX, Settings.SECTION_GFX_SETTINGS, "InternalResolution", 2),
    GFX_SHADER_COMPILATION_MODE(
        Settings.FILE_GFX,
        Settings.SECTION_GFX_SETTINGS,
        "ShaderCompilationMode",
        2
    ),
    GFX_ENHANCE_FORCE_TEXTURE_FILTERING(
        Settings.FILE_GFX,
        Settings.SECTION_GFX_ENHANCEMENTS,
        "ForceTextureFiltering",
        0
    ),
    GFX_ENHANCE_MAX_ANISOTROPY(
        Settings.FILE_GFX,
        Settings.SECTION_GFX_ENHANCEMENTS,
        "MaxAnisotropy",
        0
    ),
    GFX_CC_GAME_COLOR_SPACE(
        Settings.FILE_GFX,
        Settings.SECTION_GFX_COLOR_CORRECTION,
        "GameColorSpace",
        0
    ),
    GFX_STEREO_MODE(Settings.FILE_GFX, Settings.SECTION_STEREOSCOPY, "StereoMode", 0),
    GFX_PERF_SAMP_WINDOW(
        Settings.FILE_GFX,
        Settings.SECTION_GFX_SETTINGS,
        "PerfSampWindowMS",
        1000
    ),
    GFX_CROP_CUSTOM_TOP(
        Settings.FILE_GFX,
        Settings.SECTION_GFX_SETTINGS,
        "CropCustomTop",
        0
    ),
    GFX_CROP_CUSTOM_BOTTOM(
        Settings.FILE_GFX,
        Settings.SECTION_GFX_SETTINGS,
        "CropCustomBottom",
        0
    ),
    GFX_CROP_CUSTOM_LEFT(
        Settings.FILE_GFX,
        Settings.SECTION_GFX_SETTINGS,
        "CropCustomLeft",
        0
    ),
    GFX_CROP_CUSTOM_RIGHT(
        Settings.FILE_GFX,
        Settings.SECTION_GFX_SETTINGS,
        "CropCustomRight",
        0
    ),
    LOGGER_VERBOSITY(Settings.FILE_LOGGER, Settings.SECTION_LOGGER_OPTIONS, "Verbosity", 1),
    WIIMOTE_1_SOURCE(Settings.FILE_WIIMOTE, "Wiimote1", "Source", 1),
    WIIMOTE_2_SOURCE(Settings.FILE_WIIMOTE, "Wiimote2", "Source", 0),
    WIIMOTE_3_SOURCE(Settings.FILE_WIIMOTE, "Wiimote3", "Source", 0),
    WIIMOTE_4_SOURCE(Settings.FILE_WIIMOTE, "Wiimote4", "Source", 0),
    WIIMOTE_BB_SOURCE(Settings.FILE_WIIMOTE, "BalanceBoard", "Source", 0),
    NETPLAY_CONNECT_PORT(Settings.FILE_DOLPHIN, Settings.SECTION_INI_NETPLAY, "ConnectPort", 2626),
    NETPLAY_HOST_PORT(Settings.FILE_DOLPHIN, Settings.SECTION_INI_NETPLAY, "HostPort", 2626),
    NETPLAY_CLIENT_BUFFER_SIZE(
        Settings.FILE_DOLPHIN,
        Settings.SECTION_INI_NETPLAY,
        "BufferSizeClient",
        1
    ),
    NETPLAY_BUFFER_SIZE(
        Settings.FILE_DOLPHIN,
        Settings.SECTION_INI_NETPLAY,
        "BufferSize",
        5
    );

    override val isOverridden: Boolean
        get() = NativeConfig.isOverridden(file, section, key)

    override val isRuntimeEditable: Boolean
        get() {
            if (file == Settings.FILE_SYSCONF) return false
            for (setting in NOT_RUNTIME_EDITABLE) {
                if (setting == this) return false
            }
            return NativeConfig.isSettingSaveable(file, section, key)
        }

    override fun delete(settings: Settings): Boolean {
        if (!NativeConfig.isSettingSaveable(file, section, key)) {
            throw UnsupportedOperationException("Unsupported setting: $file, $section, $key")
        }
        return NativeConfig.deleteKey(settings.writeLayer, file, section, key)
    }

    override val int: Int
        get() = NativeConfig.getInt(NativeConfig.LAYER_ACTIVE, file, section, key, defaultValue)

    override fun setInt(settings: Settings, newValue: Int) {
        if (!NativeConfig.isSettingSaveable(file, section, key)) {
            throw UnsupportedOperationException("Unsupported setting: $file, $section, $key")
        }
        NativeConfig.setInt(settings.writeLayer, file, section, key, newValue)
    }

    fun setInt(layer: Int, newValue: Int) {
        if (!NativeConfig.isSettingSaveable(file, section, key)) {
            throw UnsupportedOperationException("Unsupported setting: $file, $section, $key")
        }
        NativeConfig.setInt(layer, file, section, key, newValue)
    }

    companion object {
        private val NOT_RUNTIME_EDITABLE_ARRAY = arrayOf(
            MAIN_CPU_CORE,
            MAIN_GC_LANGUAGE,
            MAIN_MEM1_SIZE,
            MAIN_MEM2_SIZE,
            MAIN_SLOT_A,
            MAIN_SLOT_B,
            MAIN_SERIAL_PORT_1,
            MAIN_FALLBACK_REGION
        )

        private val NOT_RUNTIME_EDITABLE: Set<IntSetting> =
            HashSet(listOf(*NOT_RUNTIME_EDITABLE_ARRAY))

        @JvmStatic
        fun getSettingForSIDevice(channel: Int): IntSetting {
            return arrayOf(
                MAIN_SI_DEVICE_0,
                MAIN_SI_DEVICE_1,
                MAIN_SI_DEVICE_2,
                MAIN_SI_DEVICE_3
            )[channel]
        }

        @JvmStatic
        fun getSettingForWiimoteSource(index: Int): IntSetting {
            return arrayOf(
                WIIMOTE_1_SOURCE,
                WIIMOTE_2_SOURCE,
                WIIMOTE_3_SOURCE,
                WIIMOTE_4_SOURCE,
                WIIMOTE_BB_SOURCE
            )[index]
        }
    }
}
