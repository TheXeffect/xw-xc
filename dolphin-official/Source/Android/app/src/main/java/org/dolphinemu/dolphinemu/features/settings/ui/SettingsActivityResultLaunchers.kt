// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.features.settings.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import org.dolphinemu.dolphinemu.utils.FileBrowserHelper
import org.dolphinemu.dolphinemu.utils.LibraryWallpaper
import org.dolphinemu.dolphinemu.utils.MenuMusic
import org.dolphinemu.dolphinemu.utils.WiiSaveImporter

class SettingsActivityResultLaunchers(
    private val fragment: Fragment, private val getAdapter: () -> SettingsAdapter?
) {
    val requestDirectory = fragment.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result: ActivityResult ->
        val intent = result.data
        if (result.resultCode == Activity.RESULT_OK && intent != null) {
            val path = FileBrowserHelper.getSelectedPath(intent)
            if (path != null) {
                getAdapter()?.onFilePickerConfirmation(path)
            }
        }
    }

    val requestGameFile = fragment.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result: ActivityResult ->
        onFileResult(
            result,
            FileBrowserHelper.GAME_EXTENSIONS,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
    }

    val requestGbaRomFile = fragment.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result: ActivityResult ->
        onFileResult(
            result,
            FileBrowserHelper.GBA_ROM_EXTENSIONS,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
    }

    /**
     * X-Wii / X-Cube Stage 6: the Settings "Menu Music" picker. Same
     * document-picker flow as the other file settings, but on selection
     * the audio file is COPIED into the user directory as
     * menu_music.<ext> (see MenuMusic.importFile) and the setting then
     * stores the copied file's path, so the library's existing
     * menu-music player picks it up with no manual file handling.
     */
    val requestMenuMusicFile = fragment.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result: ActivityResult ->
        val intent = result.data
        val uri = intent?.data
        val context = fragment.requireContext()
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            val canonicalizedUri = context.contentResolver.canonicalize(uri) ?: uri
            val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION and intent.flags
            FileBrowserHelper.runAfterExtensionCheck(
                context, canonicalizedUri, FileBrowserHelper.AUDIO_EXTENSIONS
            ) {
                context.contentResolver.takePersistableUriPermission(canonicalizedUri, takeFlags)
                val copied = MenuMusic.importFile(context, canonicalizedUri)
                getAdapter()?.onFilePickerConfirmation(
                    copied?.absolutePath ?: canonicalizedUri.toString()
                )
            }
        }
    }

    /**
     * X-Wii / X-Cube Stage 8: the Settings "Library Wallpaper" picker.
     * Same flow as the menu-music picker: the chosen image/video file
     * is COPIED into the user directory as library_wallpaper.<ext>
     * (see LibraryWallpaper.importFile) and the setting then stores
     * the copied file's path.
     */
    val requestLibraryWallpaperFile = fragment.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result: ActivityResult ->
        val intent = result.data
        val uri = intent?.data
        val context = fragment.requireContext()
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            val canonicalizedUri = context.contentResolver.canonicalize(uri) ?: uri
            val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION and intent.flags
            FileBrowserHelper.runAfterExtensionCheck(
                context, canonicalizedUri, FileBrowserHelper.WALLPAPER_EXTENSIONS
            ) {
                context.contentResolver.takePersistableUriPermission(canonicalizedUri, takeFlags)
                val copied = LibraryWallpaper.importFile(context, canonicalizedUri)
                getAdapter()?.onFilePickerConfirmation(
                    copied?.absolutePath ?: canonicalizedUri.toString()
                )
            }
        }
    }

    /**
     * X-Wii / X-Cube Stage 9.1: the Settings "Import Wii Save" entry
     * (moved here from the bottom companion under Xue's standing
     * rule). Same flow the companion button ran through
     * MainPresenter: pick a file, check the .bin extension, then the
     * shared import implementation in WiiSaveImporter (progress
     * dialog, overwrite prompt, native import, result message).
     * Unlike the other pickers in this class there is no setting to
     * store the picked path in - the file is imported on the spot.
     */
    val requestWiiSaveFile = fragment.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result: ActivityResult ->
        val intent = result.data
        val uri = intent?.data
        val activity = fragment.requireActivity()
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            val canonicalizedUri = activity.contentResolver.canonicalize(uri) ?: uri
            val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION and intent.flags
            FileBrowserHelper.runAfterExtensionCheck(
                activity, canonicalizedUri, FileBrowserHelper.BIN_EXTENSION
            ) {
                activity.contentResolver.takePersistableUriPermission(canonicalizedUri, takeFlags)
                WiiSaveImporter.importWiiSave(activity, canonicalizedUri.toString())
            }
        }
    }

    val requestBinFile = fragment.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result: ActivityResult ->
        onFileResult(
            result,
            FileBrowserHelper.BIN_EXTENSION,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
    }

    val requestRawFile = fragment.registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result: ActivityResult ->
        onFileResult(
            result,
            FileBrowserHelper.RAW_EXTENSION,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
    }

    private fun onFileResult(result: ActivityResult, validExtensions: Set<String>, flags: Int) {
        val intent = result.data
        val uri = intent?.data
        val context = fragment.requireContext()
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            val canonicalizedUri = context.contentResolver.canonicalize(uri) ?: uri
            val takeFlags = flags and intent.flags
            FileBrowserHelper.runAfterExtensionCheck(context, canonicalizedUri, validExtensions) {
                context.contentResolver.takePersistableUriPermission(canonicalizedUri, takeFlags)
                getAdapter()?.onFilePickerConfirmation(canonicalizedUri.toString())
            }
        }
    }
}
