// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import android.graphics.drawable.Drawable
import android.net.Uri
import android.view.View
import android.widget.ImageView
import coil.ImageLoader
import coil.decode.DataSource
import coil.executeBlocking
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.imageLoader
import coil.key.Keyer
import coil.memory.MemoryCache
import coil.request.ImageRequest
import coil.request.Options
import org.dolphinemu.dolphinemu.DolphinApplication
import org.dolphinemu.dolphinemu.R
import org.dolphinemu.dolphinemu.adapters.GameAdapter.GameViewHolder
import org.dolphinemu.dolphinemu.features.settings.model.BooleanSetting
import org.dolphinemu.dolphinemu.model.GameFile
import java.io.File
import java.io.FileNotFoundException

class GameCoverFetcher(
    private val game: GameFile,
    private val options: Options
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val builder = ImageRequest.Builder(DolphinApplication.getAppContext())
        val imageLoader = DolphinApplication.getAppContext().imageLoader
        var dataSource = DataSource.DISK
        var drawable: Drawable? = null

        // 1. Custom artwork (the app's CustomArt folder / <rom>.cover.png).
        val customCoverUri = CoilUtils.findCustomCover(game)
        if (customCoverUri != null) {
            // X-Wii / X-Cube Stage 8: no .error() placeholder on the inner
            // request - a failed load must surface as null so the chain
            // below can fall through, instead of the placeholder being
            // returned (and cached by the outer request) as if it were
            // the game's real cover.
            val request = builder.data(customCoverUri).build()
            drawable = imageLoader.executeBlocking(request).drawable
            if (drawable == null) {
                Log.error(
                    "[GameCoverFetcher] Custom cover failed to load for " +
                        "${game.getGameId()} (${game.getPath()}): $customCoverUri"
                )
            }
        }

        // 2. GameTDB download, when enabled.
        if (drawable == null && BooleanSetting.MAIN_USE_GAME_COVERS.boolean) {
            val url = CoverHelper.buildGameTDBUrl(game, CoverHelper.getRegion(game))
            val request = builder.data(url).build()
            dataSource = DataSource.NETWORK
            drawable = imageLoader.executeBlocking(request).drawable
            if (drawable == null) {
                Log.error(
                    "[GameCoverFetcher] GameTDB cover failed for " +
                        "${game.getGameId()} (${game.getPath()}): $url"
                )
            }
        }

        // 3. X-Wii / X-Cube Stage 8 (item 12): the game's own embedded
        // banner as the last resort. Every GameCube/Wii disc carries
        // banner art, so a game should never end up with the empty
        // placeholder just because the download path hiccuped - which
        // is what X-Cube's library looked like in v15 (every cover
        // blank at once). The banner is smaller than a box cover, but
        // it is the game's real art.
        if (drawable == null) {
            drawable = CoilUtils.loadBannerDrawable(game)
            if (drawable != null) {
                dataSource = DataSource.DISK
            } else {
                Log.error(
                    "[GameCoverFetcher] No cover art at all for " +
                        "${game.getGameId()} (${game.getPath()})"
                )
            }
        }

        return DrawableResult(
            // In the case where the drawable is null, intentionally throw an NPE. This tells Coil
            // to load the error drawable.
            drawable = drawable!!,
            isSampled = false,
            dataSource = dataSource
        )
    }

    class Factory : Fetcher.Factory<GameFile> {
        override fun create(data: GameFile, options: Options, imageLoader: ImageLoader): Fetcher =
            GameCoverFetcher(data, options)
    }
}

class GameCoverKeyer : Keyer<GameFile> {
    override fun key(data: GameFile, options: Options): String {
        // X-Wii / X-Cube Stage 3: include the custom artwork's modification
        // time so replacing a cover in CustomArt actually refreshes the grid
        // instead of serving the stale cached image forever.
        var key = data.getGameId() + data.getPath()
        try {
            val customArtCover = CustomArt.findCover(data)
            if (customArtCover != null) {
                key += ":customart:" + customArtCover.lastModified()
            }
        } catch (ignored: IllegalStateException) {
            // User directory not initialized yet.
        }
        return key
    }
}

object CoilUtils {
    val imageLoader = ImageLoader.Builder(DolphinApplication.getAppContext())
        .components {
            add(GameCoverKeyer())
            add(GameCoverFetcher.Factory())
        }
        .memoryCache {
            MemoryCache.Builder(DolphinApplication.getAppContext())
                .maxSizePercent(0.9)
                .build()
        }
        .build()

    fun loadGameCover(
        gameViewHolder: GameViewHolder?,
        imageView: ImageView,
        gameFile: GameFile
    ) {
        imageView.scaleType = ImageView.ScaleType.FIT_CENTER
        val imageRequest = ImageRequest.Builder(imageView.context)
            .data(gameFile)
            .error(R.drawable.no_banner)
            .target(imageView)
            .listener(
                onSuccess = { _, _ -> disableInnerTitle(gameViewHolder) },
                onError = { _, _ -> enableInnerTitle(gameViewHolder) }
            )
            .build()
        imageLoader.enqueue(imageRequest)
    }

    private fun enableInnerTitle(gameViewHolder: GameViewHolder?) {
        if (gameViewHolder != null && !BooleanSetting.MAIN_SHOW_GAME_TITLES.boolean) {
            gameViewHolder.binding.textGameTitleInner.visibility = View.VISIBLE
        }
    }

    private fun disableInnerTitle(gameViewHolder: GameViewHolder?) {
        if (gameViewHolder != null && !BooleanSetting.MAIN_SHOW_GAME_TITLES.boolean) {
            gameViewHolder.binding.textGameTitleInner.visibility = View.GONE
        }
    }

    /**
     * X-Wii / X-Cube Stage 8: builds a drawable from the banner image
     * embedded in the game itself (GameFile.getBanner's raw pixels).
     * Returns null when the game has no banner (homebrew, some discs).
     */
    fun loadBannerDrawable(game: GameFile): Drawable? {
        return try {
            val width = game.getBannerWidth()
            val height = game.getBannerHeight()
            if (width <= 0 || height <= 0) {
                return null
            }
            val pixels = game.getBanner()
            if (pixels == null || pixels.size < width * height) {
                return null
            }
            val bitmap = android.graphics.Bitmap.createBitmap(
                pixels, width, height, android.graphics.Bitmap.Config.ARGB_8888
            )
            android.graphics.drawable.BitmapDrawable(
                DolphinApplication.getAppContext().resources, bitmap
            )
        } catch (e: Exception) {
            Log.error("[GameCoverFetcher] Banner fallback failed for ${game.getGameId()}: $e")
            null
        }
    }

    fun findCustomCover(gameFile: GameFile): Uri? {
        // X-Wii / X-Cube Stage 3: the app's own CustomArt folder wins over
        // the upstream <rom>.cover.png location, so artwork is per-app and
        // keyed by game ID (see CustomArt).
        try {
            val customArtCover = CustomArt.findCover(gameFile)
            if (customArtCover != null) {
                return Uri.fromFile(customArtCover)
            }
        } catch (ignored: IllegalStateException) {
            // User directory not initialized yet; fall through to upstream.
        }

        val customCoverPath = gameFile.customCoverPath
        var customCoverUri: Uri? = null
        var customCoverExists = false
        if (ContentHandler.isContentUri(customCoverPath)) {
            try {
                customCoverUri = ContentHandler.unmangle(customCoverPath)
                customCoverExists = true
            } catch (ignored: FileNotFoundException) {
            } catch (ignored: SecurityException) {
                // Let customCoverExists remain false
            }
        } else {
            customCoverUri = Uri.parse(customCoverPath)
            customCoverExists = File(customCoverPath).exists()
        }

        return if (customCoverExists) {
            customCoverUri
        } else {
            null
        }
    }
}
