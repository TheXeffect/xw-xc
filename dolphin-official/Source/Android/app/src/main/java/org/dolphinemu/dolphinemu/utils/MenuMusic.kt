// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import android.content.ContentResolver
import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import org.dolphinemu.dolphinemu.features.settings.model.IntSetting
import java.io.File
import java.io.FileOutputStream

/**
 * X-Wii / X-Cube Stage 3: library background music.
 *
 * Plays a user-supplied audio file from the app's own user directory,
 * looping while the game library is on screen and stopping as soon as a
 * game launches (or the library leaves the foreground). The user drops in
 * their own file named "menu_music" with any common audio extension
 * (menu_music.ogg / .mp3 / .wav / .m4a / .flac) — no music is bundled with
 * the app, and nothing is downloaded.
 */
object MenuMusic {
    private val EXTENSIONS = listOf("ogg", "mp3", "wav", "m4a", "flac", "opus")

    private var player: MediaPlayer? = null

    fun findMusicFile(): File? {
        if (!DirectoryInitialization.areDolphinDirectoriesReady()) {
            return null
        }
        val userDirectory = File(DirectoryInitialization.getUserDirectory())
        for (extension in EXTENSIONS) {
            val candidate = File(userDirectory, "menu_music.$extension")
            if (candidate.isFile) {
                return candidate
            }
        }
        return null
    }

    /**
     * Stage 9.5 (item 1b): playback volume comes from the "Menu
     * Music Volume" slider (IntSetting.MAIN_MENU_MUSIC_VOLUME,
     * 0-100%). The setting's default of 60 preserves the 0.6f this
     * player hard-coded before the slider existed.
     */
    private fun currentVolume(): Float =
        IntSetting.MAIN_MENU_MUSIC_VOLUME.int.coerceIn(0, 100) / 100f

    @Synchronized
    fun start() {
        if (player != null) {
            // Already playing: just re-apply the volume, so moving
            // the slider in Settings takes effect when the library
            // comes back to the foreground.
            try {
                val volume = currentVolume()
                player?.setVolume(volume, volume)
            } catch (ignored: Exception) {
            }
            return
        }
        val musicFile = findMusicFile() ?: return
        try {
            player = MediaPlayer().apply {
                setDataSource(musicFile.absolutePath)
                isLooping = true
                val volume = currentVolume()
                setVolume(volume, volume)
                prepare()
                start()
            }
            Log.info("[MenuMusic] Playing ${musicFile.name}")
        } catch (e: Exception) {
            Log.error("[MenuMusic] Could not play ${musicFile.absolutePath}: $e")
            stop()
        }
    }

    @Synchronized
    fun stop() {
        try {
            player?.stop()
        } catch (ignored: Exception) {
        }
        player?.release()
        player = null
    }

    /**
     * Stage 6: copies the audio file behind [uri] (from the Settings
     * document picker) into the user directory as menu_music.<ext>,
     * replacing any previous menu music, so [findMusicFile] picks it up
     * with no manual file management. Returns the copied file, or null
     * if the copy failed. The extension comes from the picked file's
     * display name, falling back to its MIME type; files whose type
     * can't be mapped to a playable extension are rejected by the
     * picker's extension check before this is called.
     */
    fun importFile(context: Context, uri: Uri): File? {
        if (!DirectoryInitialization.areDolphinDirectoriesReady()) {
            return null
        }
        val extension = extensionFor(context, uri) ?: return null
        val userDirectory = File(DirectoryInitialization.getUserDirectory())
        val target = File(userDirectory, "menu_music.$extension")
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                // Replace any other menu_music.* so exactly one exists.
                for (other in EXTENSIONS) {
                    if (other != extension) {
                        File(userDirectory, "menu_music.$other").delete()
                    }
                }
                FileOutputStream(target).use { output -> input.copyTo(output) }
            } ?: return null
            Log.info("[MenuMusic] Imported ${target.name} (${target.length()} bytes)")
            target
        } catch (e: Exception) {
            Log.error("[MenuMusic] Import failed for $uri: $e")
            null
        }
    }

    /** Stage 6: deletes any menu_music.* file. True if one was removed. */
    fun clear(): Boolean {
        if (!DirectoryInitialization.areDolphinDirectoriesReady()) {
            return false
        }
        val userDirectory = File(DirectoryInitialization.getUserDirectory())
        var removed = false
        for (extension in EXTENSIONS) {
            val file = File(userDirectory, "menu_music.$extension")
            if (file.exists()) {
                removed = file.delete() || removed
            }
        }
        if (removed) {
            Log.info("[MenuMusic] Menu music cleared")
        }
        return removed
    }

    private fun extensionFor(context: Context, uri: Uri): String? {
        val resolver: ContentResolver = context.contentResolver
        // Preferred: the picked file's display name ("Wii Menu.mp3").
        var displayName: String? = null
        try {
            resolver.query(uri, null, null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) {
                    displayName = cursor.getString(index)
                }
            }
        } catch (ignored: Exception) {
        }
        val fromName = displayName?.substringAfterLast('.', "")?.lowercase()
        if (fromName != null && EXTENSIONS.contains(fromName)) {
            return fromName
        }
        // Fallback: the content's MIME type.
        return when (resolver.getType(uri)) {
            "audio/mpeg", "audio/mp3" -> "mp3"
            "audio/ogg", "audio/opus", "application/ogg" -> "ogg"
            "audio/wav", "audio/x-wav", "audio/wave" -> "wav"
            "audio/mp4", "audio/x-m4a", "audio/m4a" -> "m4a"
            "audio/flac", "audio/x-flac" -> "flac"
            else -> null
        }
    }
}
