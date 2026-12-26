// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import android.content.Context
import android.net.Uri
import org.dolphinemu.dolphinemu.model.GameFile
import java.io.File
import java.io.FileOutputStream

/**
 * X-Wii / X-Cube Stage 3: per-game custom artwork, stored inside the app's
 * own user directory so X-Wii and X-Cube art can never mix:
 *
 *   <userdir>/CustomArt/<game id>/cover.png       - grid cover override
 *   <userdir>/CustomArt/<game id>/background.png  - library hero background
 *   <userdir>/CustomArt/launcher_background.png   - global library backdrop
 *
 * The library checks CustomArt first and falls back to Dolphin's normal
 * cover sources (GameTDB / disc banner) when no custom file exists.
 * Deleting the custom file restores the original artwork.
 */
object CustomArt {
    private fun customArtRoot(): File = File(DirectoryInitialization.getUserDirectory(), "CustomArt")

    fun coverFile(gameId: String): File = File(File(customArtRoot(), gameId), "cover.png")

    fun backgroundFile(gameId: String): File = File(File(customArtRoot(), gameId), "background.png")

    fun launcherBackgroundFile(): File = File(customArtRoot(), "launcher_background.png")

    fun findCover(game: GameFile): File? {
        val file = coverFile(game.getGameId())
        return if (file.isFile) file else null
    }

    fun findBackground(game: GameFile): File? {
        val file = backgroundFile(game.getGameId())
        if (file.isFile) return file
        val cover = coverFile(game.getGameId())
        return if (cover.isFile) cover else null
    }

    fun findLauncherBackground(): File? {
        val file = launcherBackgroundFile()
        return if (file.isFile) file else null
    }

    /** Copies the image at [source] to [target]. Returns true on success. */
    fun saveFromUri(context: Context, source: Uri, target: File): Boolean {
        return try {
            target.parentFile?.mkdirs()
            context.contentResolver.openInputStream(source)?.use { input ->
                FileOutputStream(target).use { output -> input.copyTo(output) }
            } != null
        } catch (e: Exception) {
            Log.error("[CustomArt] Failed to save artwork to $target: $e")
            false
        }
    }

    /** Deletes both custom files for a game. Returns true if anything was removed. */
    fun clearForGame(gameId: String): Boolean {
        var removed = false
        for (file in listOf(coverFile(gameId), backgroundFile(gameId))) {
            if (file.exists()) {
                removed = file.delete() || removed
            }
        }
        return removed
    }
}
