// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.dialogs

import android.app.Dialog
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.DialogFragment
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.dolphinemu.dolphinemu.DolphinApplication
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.utils.CustomArt
import org.dolphinemu.dolphinemu.activities.ConvertActivity
import org.dolphinemu.dolphinemu.features.cheats.ui.CheatsActivity
import org.dolphinemu.dolphinemu.features.riivolution.ui.RiivolutionBootActivity
import org.dolphinemu.dolphinemu.features.settings.model.Settings
import org.dolphinemu.dolphinemu.features.settings.model.StringSetting
import org.dolphinemu.dolphinemu.features.settings.ui.MenuTag
import org.dolphinemu.dolphinemu.features.settings.ui.SettingsActivity
import org.dolphinemu.dolphinemu.model.GameFile
import org.dolphinemu.dolphinemu.ui.main.MainPresenter
import org.dolphinemu.dolphinemu.ui.platform.Platform
import org.dolphinemu.dolphinemu.utils.AlertDialogItemsBuilder
import org.dolphinemu.dolphinemu.utils.DirectoryInitialization
import org.dolphinemu.dolphinemu.utils.Log
import java.io.File

class GamePropertiesDialog : DialogFragment() {
    // X-Wii / X-Cube Stage 3: photo picker for custom artwork. The target
    // file is chosen from the dialog menu item that launched the picker.
    private var pendingArtTarget: File? = null

    private val pickArtwork =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            val target = pendingArtTarget
            pendingArtTarget = null
            if (uri != null && target != null) {
                val context = DolphinApplication.getAppContext()
                val saved = CustomArt.saveFromUri(context, uri, target)
                if (saved) {
                    Toast.makeText(context, R.string.custom_art_saved, Toast.LENGTH_SHORT).show()
                    (activity as? org.dolphinemu.dolphinemu.ui.main.MainActivity)?.reloadGrid()
                }
            }
        }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val path = requireArguments().getString(ARG_PATH)!!
        val gameId = requireArguments().getString(ARG_GAME_ID)!!
        val gameTdbId = requireArguments().getString(ARG_GAMETDB_ID)!!
        val revision = requireArguments().getInt(ARG_REVISION)
        val discNumber = requireArguments().getInt(ARG_DISC_NUMBER)
        val platform = requireArguments().getInt(ARG_PLATFORM)
        val shouldAllowConversion = requireArguments().getBoolean(ARG_SHOULD_ALLOW_CONVERSION)

        val isDisc =
            platform == Platform.GAMECUBE.toInt() || platform == Platform.TRIFORCE.toInt() || platform == Platform.WII.toInt()
        val isWii = platform == Platform.WII.toInt() || platform == Platform.WIIWARE.toInt()

        val itemsBuilder = AlertDialogItemsBuilder(requireContext())

        itemsBuilder.add(R.string.properties_details) { _, _ ->
            GameDetailsDialog.newInstance(path)
                .show(requireActivity().supportFragmentManager, "game_details")
        }

        if (isDisc) {
            itemsBuilder.add(R.string.properties_start_with_riivolution) { _, _ ->
                RiivolutionBootActivity.launch(requireContext(), path, gameId, revision, discNumber)
            }

            itemsBuilder.add(R.string.properties_set_default_iso) { _, _ ->
                Settings().use { settings ->
                    settings.loadSettings()
                    StringSetting.MAIN_DEFAULT_ISO.setString(settings, path)
                    settings.saveSettings()
                }
            }
        }

        if (shouldAllowConversion) {
            itemsBuilder.add(R.string.properties_convert) { _, _ ->
                ConvertActivity.launch(requireContext(), path)
            }
        }

        if (isDisc && isWii) {
            itemsBuilder.add(R.string.properties_system_update) { _, _ ->
                MainPresenter.launchDiscUpdate(path, requireActivity())
            }
        }

        itemsBuilder.add(R.string.properties_edit_game_settings) { _, _ ->
            SettingsActivity.launch(requireContext(), MenuTag.SETTINGS, gameId, revision, isWii)
        }

        itemsBuilder.add(R.string.properties_edit_cheats) { _, _ ->
            CheatsActivity.launch(requireContext(), gameId, gameTdbId, revision, isWii)
        }

        itemsBuilder.add(R.string.properties_clear_game_settings) { _, _ ->
            clearGameSettingsWithConfirmation(gameId)
        }

        // X-Wii / X-Cube Stage 3: custom artwork (stored per game ID in the
        // app's own CustomArt folder; see CustomArt). Picking an image opens
        // the system photo picker - no broad storage permission needed.
        itemsBuilder.add(R.string.custom_art_replace_cover) { _, _ ->
            pendingArtTarget = CustomArt.coverFile(gameId)
            pickArtwork.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }

        itemsBuilder.add(R.string.custom_art_set_background) { _, _ ->
            pendingArtTarget = CustomArt.backgroundFile(gameId)
            pickArtwork.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }

        itemsBuilder.add(R.string.custom_art_restore) { _, _ ->
            val context = DolphinApplication.getAppContext()
            val removed = CustomArt.clearForGame(gameId)
            Toast.makeText(
                context,
                if (removed) R.string.custom_art_restored else R.string.custom_art_none,
                Toast.LENGTH_SHORT
            ).show()
            if (removed) {
                (activity as? org.dolphinemu.dolphinemu.ui.main.MainActivity)?.reloadGrid()
            }
        }

        val builder = MaterialAlertDialogBuilder(requireContext()).setTitle(
            requireContext().getString(
                R.string.preferences_game_properties_with_game_id, gameId
            )
        )
        itemsBuilder.applyToBuilder(builder)
        return builder.create()
    }

    private fun clearGameSettingsWithConfirmation(gameId: String) {
        MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.properties_clear_game_settings)
            .setMessage(R.string.properties_clear_game_settings_confirmation)
            .setPositiveButton(R.string.yes) { _, _ -> clearGameSettings(gameId) }
            .setNegativeButton(R.string.no, null).show()
    }

    private fun clearGameSettings(gameId: String) {
        val context: Context = DolphinApplication.getAppContext()
        val gameSettingsPath =
            DirectoryInitialization.getUserDirectory() + "/GameSettings/$gameId.ini"
        val gameProfilesPath = DirectoryInitialization.getUserDirectory() + "/Config/Profiles/"
        val gameSettingsFile = File(gameSettingsPath)
        val gameProfilesDirectory = File(gameProfilesPath)
        val hadGameProfiles = recursivelyDeleteGameProfiles(gameProfilesDirectory, gameId)

        if (gameSettingsFile.exists() || hadGameProfiles) {
            if (gameSettingsFile.delete() || hadGameProfiles) {
                Toast.makeText(
                    context,
                    context.resources.getString(R.string.properties_clear_success, gameId),
                    Toast.LENGTH_SHORT
                ).show()
            } else {
                Toast.makeText(
                    context,
                    context.resources.getString(R.string.properties_clear_failure, gameId),
                    Toast.LENGTH_SHORT
                ).show()
            }
        } else {
            Toast.makeText(context, R.string.properties_clear_missing, Toast.LENGTH_SHORT).show()
        }
    }

    private fun recursivelyDeleteGameProfiles(file: File, gameId: String): Boolean {
        var hadGameProfiles = false

        if (file.isDirectory) {
            val files = file.listFiles() ?: return false

            for (child in files) {
                if (child.name.startsWith(gameId) && child.isFile) {
                    if (!child.delete()) {
                        Log.error("[GamePropertiesDialog] Failed to delete ${child.absolutePath}")
                    }
                    hadGameProfiles = true
                }
                hadGameProfiles = hadGameProfiles or recursivelyDeleteGameProfiles(child, gameId)
            }
        }
        return hadGameProfiles
    }

    companion object {
        const val TAG = "GamePropertiesDialog"
        private const val ARG_PATH = "path"
        private const val ARG_GAME_ID = "game_id"
        private const val ARG_GAMETDB_ID = "gametdb_id"
        const val ARG_REVISION = "revision"
        const val ARG_DISC_NUMBER = "disc_number"
        private const val ARG_PLATFORM = "platform"
        private const val ARG_SHOULD_ALLOW_CONVERSION = "should_allow_conversion"

        @JvmStatic
        fun newInstance(gameFile: GameFile?): GamePropertiesDialog {
            val fragment = GamePropertiesDialog()
            val nonNullGameFile = gameFile!!

            val arguments = Bundle()
            arguments.putString(ARG_PATH, nonNullGameFile.getPath())
            arguments.putString(ARG_GAME_ID, nonNullGameFile.getGameId())
            arguments.putString(ARG_GAMETDB_ID, nonNullGameFile.getGameTdbId())
            arguments.putInt(ARG_REVISION, nonNullGameFile.getRevision())
            arguments.putInt(ARG_DISC_NUMBER, nonNullGameFile.getDiscNumber())
            arguments.putInt(ARG_PLATFORM, nonNullGameFile.getPlatform())
            arguments.putBoolean(
                ARG_SHOULD_ALLOW_CONVERSION, nonNullGameFile.shouldAllowConversion()
            )
            fragment.arguments = arguments

            return fragment
        }
    }
}
