/*
 * Copyright 2014 Dolphin Emulator Project
 * SPDX-License-Identifier: GPL-2.0-or-later
 */

package org.dolphinemu.dolphinemu.utils

import android.content.Context
import android.os.Build
import android.os.Environment
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.preference.PreferenceManager
import org.dolphinemu.dolphinemu.NativeLibrary
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.features.settings.model.BooleanSetting
import org.dolphinemu.dolphinemu.features.settings.model.IntSetting
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import kotlin.concurrent.thread
import kotlin.system.exitProcess

/**
 * A class that spawns its own thread in order perform initialization.
 *
 * The initialization steps include:
 * - Extracting the Sys directory from the APK so it can be accessed using regular file APIs
 * - Letting the native code know where on external storage it should place the User directory
 * - Running the native code's init steps (which include things like populating the User directory)
 */
object DirectoryInitialization {
    private val directoryState = MutableLiveData(DirectoryInitializationState.NOT_YET_INITIALIZED)

    @Volatile
    private var areDirectoriesAvailable = false

    private lateinit var userPath: String
    private lateinit var driverPath: String
    private var usingLegacyUserDirectory = false

    enum class DirectoryInitializationState {
        NOT_YET_INITIALIZED, INITIALIZING, DOLPHIN_DIRECTORIES_INITIALIZED
    }

    @JvmStatic
    fun start(context: Context) {
        if (directoryState.value != DirectoryInitializationState.NOT_YET_INITIALIZED) {
            return
        }

        directoryState.value = DirectoryInitializationState.INITIALIZING

        // Can take a few seconds to run, so don't block UI thread.
        thread { init(context) }
    }

    private fun init(context: Context) {
        if (directoryState.value == DirectoryInitializationState.DOLPHIN_DIRECTORIES_INITIALIZED) {
            return
        }

        if (!setDolphinUserDirectory(context)) {
            ContextCompat.getMainExecutor(context).execute {
                Toast.makeText(context, R.string.external_storage_not_mounted, Toast.LENGTH_LONG)
                    .show()
                exitProcess(1)
            }
            return
        }

        installDefaultConfig(context)
        installBundledUserContent(context)

        extractSysDirectory(context)
        NativeLibrary.Initialize()

        areDirectoriesAvailable = true

        applyStage3FirstRunUpdates(context)
        applyStage4FirstRunUpdates(context)
        applyStage5FirstRunUpdates(context)
        applyStage8FirstRunUpdates(context)
        applyStage9FirstRunUpdates(context)
        applyStage98FirstRunUpdates(context)
        checkThemeSettings(context)

        directoryState.postValue(DirectoryInitializationState.DOLPHIN_DIRECTORIES_INITIALIZED)
    }

    private fun getLegacyUserDirectoryPath(): File? {
        val externalPath = Environment.getExternalStorageDirectory() ?: return null
        return File(externalPath, "dolphin-emu")
    }

    @JvmStatic
    fun getUserDirectoryPath(context: Context?): File? {
        if (context == null) {
            return null
        }

        if (Environment.getExternalStorageState() != Environment.MEDIA_MOUNTED) {
            return null
        }

        usingLegacyUserDirectory =
            preferLegacyUserDirectory(context) && PermissionsHandler.hasWriteAccess(context)

        return if (usingLegacyUserDirectory) {
            getLegacyUserDirectoryPath()
        } else {
            context.getExternalFilesDir(null)
        }
    }

    private fun setDolphinUserDirectory(context: Context): Boolean {
        val path = getUserDirectoryPath(context) ?: return false

        userPath = path.absolutePath

        Log.debug("[DirectoryInitialization] User Dir: $userPath")
        NativeLibrary.SetUserDirectory(userPath)

        var cacheDir = context.externalCacheDir
        if (cacheDir == null) {
            // In some custom ROMs getExternalCacheDir might return null for some reason. If that
            // is the case, fallback to getCacheDir which seems to work just fine.
            cacheDir = context.cacheDir ?: return false
        }

        Log.debug("[DirectoryInitialization] Cache Dir: ${cacheDir.path}")
        NativeLibrary.SetCacheDirectory(cacheDir.path)

        return true
    }

    private fun extractSysDirectory(context: Context) {
        val sysDirectory = File(context.filesDir, "Sys")

        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        val revision = NativeLibrary.GetGitRevision()
        if (preferences.getString("sysDirectoryVersion", "") != revision) {
            // There is no extracted Sys directory, or there is a Sys directory from another
            // version of Dolphin that might contain outdated files. Let's (re-)extract Sys.
            deleteDirectoryRecursively(sysDirectory)
            copyAssetFolder("Sys", sysDirectory, context)

            preferences.edit {
                putString("sysDirectoryVersion", revision)
            }
        }

        // Let the native code know where the Sys directory is.
        SetSysDirectory(sysDirectory.path)

        val driverDirectory = File(context.filesDir, "GPUDrivers")
        driverDirectory.mkdirs()
        val driverExtractedDir = File(driverDirectory, "Extracted")
        driverExtractedDir.mkdirs()
        val driverTmpDir = File(driverDirectory, "Tmp")
        driverTmpDir.mkdirs()
        val driverFileRedirectDir = File(driverDirectory, "FileRedirect")
        driverFileRedirectDir.mkdirs()

        SetGpuDriverDirectories(driverDirectory.path, context.applicationInfo.nativeLibraryDir)
        driverPath = driverExtractedDir.absolutePath
    }

    private fun deleteDirectoryRecursively(file: File) {
        if (file.isDirectory) {
            val files = file.listFiles() ?: return
            for (child in files) {
                deleteDirectoryRecursively(child)
            }
        }

        if (!file.delete()) {
            Log.error("[DirectoryInitialization] Failed to delete ${file.absolutePath}")
        }
    }

    @JvmStatic
    fun shouldStart(context: Context): Boolean {
        return getDolphinDirectoriesState().value == DirectoryInitializationState.NOT_YET_INITIALIZED && !isWaitingForWriteAccess(
            context
        )
    }

    @JvmStatic
    fun areDolphinDirectoriesReady(): Boolean {
        return directoryState.value == DirectoryInitializationState.DOLPHIN_DIRECTORIES_INITIALIZED
    }

    @JvmStatic
    fun getDolphinDirectoriesState(): LiveData<DirectoryInitializationState> {
        return directoryState
    }

    @JvmStatic
    fun getUserDirectory(): String {
        if (!areDirectoriesAvailable) {
            throw IllegalStateException(
                "DirectoryInitialization must run before accessing the user directory!"
            )
        }

        return userPath
    }

    @JvmStatic
    fun getExtractedDriverDirectory(): String {
        if (!areDirectoriesAvailable) {
            throw IllegalStateException(
                "DirectoryInitialization must run before accessing the driver directory!"
            )
        }

        return driverPath
    }

    @JvmStatic
    fun getGameListCache(): File {
        return File(NativeLibrary.GetCacheDirectory(), "gamelist.cache")
    }

    private fun copyAsset(asset: String, output: File, context: Context) {
        Log.verbose("[DirectoryInitialization] Copying File $asset to $output")

        try {
            context.assets.open(asset).use { input ->
                FileOutputStream(output).use { outputStream ->
                    copyFile(input, outputStream)
                }
            }
        } catch (e: IOException) {
            Log.error("[DirectoryInitialization] Failed to copy asset file: $asset${e.message}")
        }
    }

    private fun copyAssetFolder(assetFolder: String, outputFolder: File, context: Context) {
        Log.verbose("[DirectoryInitialization] Copying Folder $assetFolder to $outputFolder")

        try {
            val assetList = context.assets.list(assetFolder) ?: return

            var createdFolder = false
            for (file in assetList) {
                if (!createdFolder) {
                    if (!outputFolder.mkdir()) {
                        Log.error(
                            "[DirectoryInitialization] Failed to create folder " + outputFolder.absolutePath
                        )
                    }
                    createdFolder = true
                }

                val childAsset = assetFolder + File.separator + file
                val childOutput = File(outputFolder, file)
                copyAssetFolder(childAsset, childOutput, context)
                copyAsset(childAsset, childOutput, context)
            }
        } catch (e: IOException) {
            Log.error(
                "[DirectoryInitialization] Failed to copy asset folder: $assetFolder${e.message}"
            )
        }
    }

    @Throws(IOException::class)
    private fun copyFile(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(1024)
        var read: Int

        while (input.read(buffer).also { read = it } != -1) {
            output.write(buffer, 0, read)
        }
    }

    @JvmStatic
    fun preferOldFolderPicker(context: Context): Boolean {
        // As of January 2021, ACTION_OPEN_DOCUMENT_TREE seems to be broken on the Nvidia Shield TV
        // (the activity can't be navigated correctly with a gamepad). We can use the old folder
        // picker for the time being - Android 11 hasn't been released for this device. We have an
        // explicit check for Android 11 below in hopes that Nvidia will fix this before releasing
        // Android 11.
        //
        // No Android TV device other than the Nvidia Shield TV is known to have an implementation
        // of ACTION_OPEN_DOCUMENT or ACTION_OPEN_DOCUMENT_TREE that even launches, but
        // "fortunately", no Android TV device other than the Shield TV is known to be able to run
        // Dolphin (either due to the 64-bit requirement or due to the GLES 3.0 requirement), so
        // we can ignore this problem.
        //
        // All phones which are running a compatible version of Android support ACTION_OPEN_DOCUMENT
        // and ACTION_OPEN_DOCUMENT_TREE, as this is required by the mobile Android CTS (unlike
        // Android TV).

        return Build.VERSION.SDK_INT < Build.VERSION_CODES.R && PermissionsHandler.isExternalStorageLegacy() && TvUtil.isLeanback(
            context
        )
    }

    private fun isExternalFilesDirEmpty(context: Context): Boolean {
        val dir =
            context.getExternalFilesDir(null) ?: return false // External storage not available
        val contents = dir.listFiles()
        return contents == null || contents.isEmpty()
    }

    private fun legacyUserDirectoryExists(): Boolean {
        return try {
            getLegacyUserDirectoryPath()?.exists() == true
        } catch (_: SecurityException) {
            // Most likely we don't have permission to read external storage.
            // Return true so that external storage permissions will be requested.
            //
            // Strangely, we don't seem to trigger this case in practice, even with no
            // permissions... But this only makes things more convenient for users, so no harm
            // done.
            true
        }
    }

    private fun preferLegacyUserDirectory(context: Context): Boolean {
        // X-Wii / X-Cube fork: the legacy shared /sdcard/dolphin-emu user
        // directory is disabled. It was shared between every Dolphin install
        // on the device, which would break the separation between the two
        // apps (and the official Dolphin app). Each app only ever uses its
        // own Android/data/<applicationId>/files/ directory.
        return false
    }

    /**
     * X-Wii / X-Cube fork: installs this app's bundled default config files
     * (assets/DefaultConfig, per product flavor) into the user directory's
     * Config folder on first run. Files that already exist are never
     * overwritten, so user changes persist. Runs before native
     * initialization so the native code picks the defaults up when it first
     * loads the config.
     */
    private fun installDefaultConfig(context: Context) {
        val assetFolder = "DefaultConfig"
        val fileNames = try {
            context.assets.list(assetFolder)
        } catch (e: IOException) {
            null
        } ?: return

        if (fileNames.isEmpty()) {
            return
        }

        val configDirectory = File(userPath, "Config")
        if (!configDirectory.exists() && !configDirectory.mkdirs()) {
            Log.error("[DirectoryInitialization] Failed to create folder " + configDirectory.absolutePath)
            return
        }

        for (fileName in fileNames) {
            val output = File(configDirectory, fileName)
            if (!output.exists()) {
                copyAsset(assetFolder + File.separator + fileName, output, context)
            }
        }
    }

    /**
     * X-Wii / X-Cube Stage 3: copies bundled named controller profiles
     * (assets/UserProfiles/<type>/<name>.ini) into the user directory's
     * Config/Profiles/<type>/ folder, and bundled per-game settings
     * (assets/UserGameSettings/<game id>.ini) into the user directory's
     * GameSettings/ folder. The native core reads per-game controller
     * profiles from exactly those locations (InputConfig::LoadConfig), so
     * this is what makes the right Thor profile auto-load per game.
     * Files are only copied when missing, so user edits are never clobbered.
     */
    private fun installBundledUserContent(context: Context) {
        for (profileType in listOf("Wiimote", "GCPad")) {
            val assetFolder = "UserProfiles" + File.separator + profileType
            val fileNames = try {
                context.assets.list(assetFolder)
            } catch (e: IOException) {
                null
            } ?: continue

            val targetDirectory = File(
                File(File(userPath, "Config"), "Profiles"), profileType
            )
            if (!targetDirectory.exists() && !targetDirectory.mkdirs()) {
                Log.error("[DirectoryInitialization] Failed to create folder " + targetDirectory.absolutePath)
                continue
            }

            for (fileName in fileNames) {
                val output = File(targetDirectory, fileName)
                if (!output.exists()) {
                    copyAsset(assetFolder + File.separator + fileName, output, context)
                }
            }
        }

        val gameSettingsFolder = "UserGameSettings"
        val gameSettingNames = try {
            context.assets.list(gameSettingsFolder)
        } catch (e: IOException) {
            null
        } ?: return

        val gameSettingsDirectory = File(userPath, "GameSettings")
        if (!gameSettingsDirectory.exists() && !gameSettingsDirectory.mkdirs()) {
            Log.error("[DirectoryInitialization] Failed to create folder " + gameSettingsDirectory.absolutePath)
            return
        }

        for (fileName in gameSettingNames) {
            val output = File(gameSettingsDirectory, fileName)
            if (!output.exists()) {
                copyAsset(gameSettingsFolder + File.separator + fileName, output, context)
            }
        }
    }

    /**
     * X-Wii / X-Cube Stage 3: one-time updates for installs upgrading from
     * Stage 2. Runs exactly once (guarded by a shared preference):
     * - Refreshes the bundled default controller configs (WiimoteNew.ini /
     *   GCPadNew.ini) from assets. installDefaultConfig deliberately never
     *   overwrites existing files, but Stage 3 changes the defaults (pointer
     *   dead zone / relative input fix), so a one-time overwrite is needed
     *   for upgraders to actually receive the fix.
     * - Turns on black (OLED) backgrounds by default, as requested.
     * After this has run once, the user's own changes are left alone.
     */
    private fun applyStage3FirstRunUpdates(context: Context) {
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        if (preferences.getBoolean("xStage3Applied", false)) {
            return
        }

        val assetFolder = "DefaultConfig"
        val fileNames = try {
            context.assets.list(assetFolder)
        } catch (e: IOException) {
            null
        }
        if (fileNames != null) {
            val configDirectory = File(userPath, "Config")
            if (configDirectory.exists()) {
                for (fileName in fileNames) {
                    copyAsset(
                        assetFolder + File.separator + fileName,
                        File(configDirectory, fileName),
                        context
                    )
                }
            }
        }

        BooleanSetting.MAIN_USE_BLACK_BACKGROUNDS.setBoolean(
            org.dolphinemu.dolphinemu.features.settings.model.NativeConfig.LAYER_BASE, true
        )
        org.dolphinemu.dolphinemu.features.settings.model.NativeConfig.save(
            org.dolphinemu.dolphinemu.features.settings.model.NativeConfig.LAYER_BASE
        )

        preferences.edit { putBoolean("xStage3Applied", true) }
    }

    /**
     * X-Wii / X-Cube Stage 4: one-time setup for the accent color picker.
     * Writes the flavor's default accent (blue in X-Wii, GameCube purple
     * in X-Cube) into the base config layer so the picker and the themed
     * surfaces start on the color the flavor shipped with in Stage 3.
     * Runs exactly once (guarded by a shared preference); after that the
     * user's own pick is left alone.
     */
    private fun applyStage4FirstRunUpdates(context: Context) {
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        if (preferences.getBoolean("xStage4Applied", false)) {
            return
        }

        IntSetting.MAIN_ACCENT_COLOR.setInt(
            org.dolphinemu.dolphinemu.features.settings.model.NativeConfig.LAYER_BASE,
            AccentColors.defaultIndex()
        )
        org.dolphinemu.dolphinemu.features.settings.model.NativeConfig.save(
            org.dolphinemu.dolphinemu.features.settings.model.NativeConfig.LAYER_BASE
        )

        preferences.edit { putBoolean("xStage4Applied", true) }
    }

    /**
     * X-Wii / X-Cube Stage 5: one-time refresh of the bundled Thor
     * Classic Wiimote profile. Stage 5 adds L2/R2 as extra bindings for
     * the Classic ZL/ZR buttons (Xue: his R1 does nothing, so the
     * triggers double for the bumpers). installBundledUserContent only
     * copies profiles that are missing, so without this overwrite,
     * existing installs would keep the old profile forever. Runs exactly
     * once (guarded by a shared preference); the file is a shipped
     * profile, not user data - per-game INIs merely reference it by
     * name and are untouched.
     */
    private fun applyStage5FirstRunUpdates(context: Context) {
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        if (preferences.getBoolean("xStage5Applied", false)) {
            return
        }

        val target = File(
            File(File(File(userPath, "Config"), "Profiles"), "Wiimote"),
            "Thor Classic.ini"
        )
        if (target.parentFile?.exists() == true) {
            copyAsset(
                "UserProfiles" + File.separator + "Wiimote" + File.separator +
                    "Thor Classic.ini",
                target,
                context
            )
        }

        preferences.edit { putBoolean("xStage5Applied", true) }
    }

    /**
     * X-Wii / X-Cube Stage 8: one-time refresh of the bundled Thor
     * Classic Wiimote profile, same mechanism as the Stage 5 refresh.
     * Stage 8 removes the L1/R1 alternatives Stage 5 added to ZL/ZR
     * (Xue's device test: L2/R2 work, L1/R1 do nothing), leaving
     * ZL = `Button L2` and ZR = `Button R2` only. Runs exactly once
     * (guarded by a shared preference). X-Cube ships no Wiimote
     * profiles, so there the asset lookup simply finds nothing.
     */
    private fun applyStage8FirstRunUpdates(context: Context) {
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        if (preferences.getBoolean("xStage8Applied", false)) {
            return
        }

        val wiimoteProfiles = try {
            context.assets.list(
                "UserProfiles" + File.separator + "Wiimote"
            )?.toList() ?: emptyList()
        } catch (e: IOException) {
            emptyList()
        }
        if (wiimoteProfiles.contains("Thor Classic.ini")) {
            val target = File(
                File(File(File(userPath, "Config"), "Profiles"), "Wiimote"),
                "Thor Classic.ini"
            )
            if (target.parentFile?.exists() == true) {
                copyAsset(
                    "UserProfiles" + File.separator + "Wiimote" + File.separator +
                        "Thor Classic.ini",
                    target,
                    context
                )
            }
        }

        preferences.edit { putBoolean("xStage8Applied", true) }
    }

    /**
     * X-Wii / X-Cube Stage 9: one-time refresh of the bundled Thor
     * Classic Wiimote profile, same mechanism as the Stage 5/8
     * refreshes. Stage 9 MOVES the trigger functions from L2/R2 to
     * L1/R1 (Xue's Stage 8 device test: L2/R2 work but the bumpers
     * are what he presses): ZL = `Button L1`, ZR = `Button R1`, and
     * the paired digital trigger clicks move with them. Runs exactly
     * once (guarded by a shared preference). X-Cube ships no Wiimote
     * profiles, so there the asset lookup simply finds nothing.
     */
    private fun applyStage9FirstRunUpdates(context: Context) {
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        if (preferences.getBoolean("xStage9Applied", false)) {
            return
        }

        val wiimoteProfiles = try {
            context.assets.list(
                "UserProfiles" + File.separator + "Wiimote"
            )?.toList() ?: emptyList()
        } catch (e: IOException) {
            emptyList()
        }
        if (wiimoteProfiles.contains("Thor Classic.ini")) {
            val target = File(
                File(File(File(userPath, "Config"), "Profiles"), "Wiimote"),
                "Thor Classic.ini"
            )
            if (target.parentFile?.exists() == true) {
                copyAsset(
                    "UserProfiles" + File.separator + "Wiimote" + File.separator +
                        "Thor Classic.ini",
                    target,
                    context
                )
            }
        }

        preferences.edit { putBoolean("xStage9Applied", true) }
    }

    /**
     * X-Wii / X-Cube Stage 9.8: one-time silence for existing
     * installs. Stage 9.7 set the Sound Effects Volume and Menu
     * Music Volume DEFAULTS to 0, but a default only applies when
     * no INI key exists - installs that already had volumes stored
     * (100 / 60 from the Stage 9.5 era) kept playing UI sounds and
     * menu music (Xue's v24 device test: the move AND confirm
     * sounds still played - "needs to be in silent"). This
     * migration forces both volumes to 0 in the base config layer
     * exactly once, on the first launch of the build that carries
     * it (guarded by a shared preference, the Stage 4 mechanism).
     * Coverage is the whole UI audio surface, verified for this
     * stage: every UiSounds playback - move, confirm/select, and
     * any other sound id - funnels through the single private
     * play() that reads MAIN_UI_SOUND_VOLUME fresh on each play
     * and returns early at 0 (AudioTrack exists only in
     * UiSounds.kt), and MenuMusic reads MAIN_MENU_MUSIC_VOLUME.
     * No UI sound plays outside those two settings, so nothing
     * else needs forcing. Afterwards the Settings sliders and the
     * sound pack work exactly as before: if the user turns a
     * volume back up, the stored value stands and is never forced
     * again (this runs once, not per launch).
     */
    private fun applyStage98FirstRunUpdates(context: Context) {
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        if (preferences.getBoolean("xStage98Applied", false)) {
            return
        }

        IntSetting.MAIN_UI_SOUND_VOLUME.setInt(
            org.dolphinemu.dolphinemu.features.settings.model.NativeConfig.LAYER_BASE,
            0
        )
        IntSetting.MAIN_MENU_MUSIC_VOLUME.setInt(
            org.dolphinemu.dolphinemu.features.settings.model.NativeConfig.LAYER_BASE,
            0
        )
        org.dolphinemu.dolphinemu.features.settings.model.NativeConfig.save(
            org.dolphinemu.dolphinemu.features.settings.model.NativeConfig.LAYER_BASE
        )

        preferences.edit { putBoolean("xStage98Applied", true) }
    }

    @JvmStatic
    fun isUsingLegacyUserDirectory(): Boolean {
        return usingLegacyUserDirectory
    }

    @JvmStatic
    fun isWaitingForWriteAccess(context: Context): Boolean {
        // This first check is only for performance, not correctness
        if (directoryState.value != DirectoryInitializationState.NOT_YET_INITIALIZED) {
            return false
        }

        return preferLegacyUserDirectory(context) && !PermissionsHandler.hasWriteAccess(context)
    }

    private fun checkThemeSettings(context: Context) {
        val preferences = PreferenceManager.getDefaultSharedPreferences(context)
        if (IntSetting.MAIN_INTERFACE_THEME.int != preferences.getInt(
                ThemeHelper.CURRENT_THEME, ThemeHelper.DEFAULT
            )
        ) {
            preferences.edit {
                putInt(ThemeHelper.CURRENT_THEME, IntSetting.MAIN_INTERFACE_THEME.int)
            }
        }

        if (IntSetting.MAIN_INTERFACE_THEME_MODE.int != preferences.getInt(
                ThemeHelper.CURRENT_THEME_MODE, AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            )
        ) {
            preferences.edit {
                putInt(ThemeHelper.CURRENT_THEME_MODE, IntSetting.MAIN_INTERFACE_THEME_MODE.int)
            }
        }

        if (BooleanSetting.MAIN_USE_BLACK_BACKGROUNDS.boolean != preferences.getBoolean(
                ThemeHelper.USE_BLACK_BACKGROUNDS, false
            )
        ) {
            preferences.edit {
                putBoolean(
                    ThemeHelper.USE_BLACK_BACKGROUNDS,
                    BooleanSetting.MAIN_USE_BLACK_BACKGROUNDS.boolean
                )
            }
        }
    }

    @Suppress("FunctionName")
    @JvmStatic
    private external fun SetSysDirectory(path: String)

    @Suppress("FunctionName")
    @JvmStatic
    private external fun SetGpuDriverDirectories(path: String, libPath: String)
}
