// SPDX-License-Identifier: GPL-2.0-or-later

package org.dolphinemu.dolphinemu.utils

import android.content.ContentResolver
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.view.Choreographer
import android.view.View
import coil.request.ImageRequest
import org.dolphinemu.dolphinemu.databinding.ActivityMainBinding
import java.io.File
import java.io.FileOutputStream
import kotlin.math.sin

/**
 * X-Wii / X-Cube Stage 8: live wallpaper behind the game library.
 *
 * Two layers, both fully original - no artwork is bundled with the app:
 * - A user-supplied animated file (GIF / animated WebP / MP4 / WebM,
 *   or a still image), picked in Settings and copied into the user
 *   directory as library_wallpaper.<ext>, exactly like the Stage 6
 *   menu-music flow.
 * - Until the user picks one, a built-in animated effect
 *   ([AnimatedWallpaperView]: slow-drifting soft shapes tinted with
 *   the current accent color over near-black) is shown instead, so
 *   the library has a living background out of the box.
 */
object LibraryWallpaper {
    private val EXTENSIONS = listOf("gif", "webp", "mp4", "webm", "png", "jpg", "jpeg")
    private val VIDEO_EXTENSIONS = listOf("mp4", "webm")

    // What attach() last put on screen, so MainActivity.onResume can
    // re-call it freely without restarting the video / reload each time.
    private var appliedKey: String? = null

    fun findWallpaperFile(): File? {
        if (!DirectoryInitialization.areDolphinDirectoriesReady()) {
            return null
        }
        val userDirectory = File(DirectoryInitialization.getUserDirectory())
        for (extension in EXTENSIONS) {
            val candidate = File(userDirectory, "library_wallpaper.$extension")
            if (candidate.isFile) {
                return candidate
            }
        }
        return null
    }

    /**
     * Points the library's wallpaper layer (declared in
     * activity_main.xml) at the user's file, or at the built-in
     * effect when there is none, and makes the library's chrome
     * (app bar, tabs, pager) transparent so the wallpaper shows
     * through behind the hero and the game grid.
     */
    fun attach(activity: Context, binding: ActivityMainBinding) {
        val file = findWallpaperFile()
        val key = if (file != null) {
            file.absolutePath + ":" + file.lastModified()
        } else {
            "builtin"
        }
        if (key == appliedKey) {
            return
        }
        appliedKey = key

        binding.wallpaperBuiltin.visibility = View.GONE
        binding.wallpaperImage.visibility = View.GONE
        binding.wallpaperVideo.visibility = View.GONE
        try {
            binding.wallpaperVideo.stopPlayback()
        } catch (ignored: Exception) {
        }

        if (file == null) {
            binding.wallpaperBuiltin.visibility = View.VISIBLE
            Log.info("[LibraryWallpaper] Showing the built-in animated effect")
        } else if (VIDEO_EXTENSIONS.contains(file.extension.lowercase())) {
            val video = binding.wallpaperVideo
            video.visibility = View.VISIBLE
            video.setVideoPath(file.absolutePath)
            video.setOnPreparedListener { player ->
                player.isLooping = true
                player.setVolume(0f, 0f)
            }
            video.setOnErrorListener { _, _, _ ->
                // A video the device can't play must not take the
                // library down with it - fall back to the effect.
                Log.error("[LibraryWallpaper] Could not play ${file.name}; using built-in effect")
                video.visibility = View.GONE
                binding.wallpaperBuiltin.visibility = View.VISIBLE
                true
            }
            video.start()
            Log.info("[LibraryWallpaper] Showing video wallpaper ${file.name}")
        } else {
            val image = binding.wallpaperImage
            image.visibility = View.VISIBLE
            // Animated GIF/WebP play through the platform's own
            // ImageDecoder + AnimatedImageDrawable (API 28+) - no
            // extra image-library module needed. Anything it refuses
            // falls back to Coil, which shows the first frame as a
            // still.
            var loaded = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    val drawable = android.graphics.ImageDecoder.decodeDrawable(
                        android.graphics.ImageDecoder.createSource(file)
                    )
                    image.setImageDrawable(drawable)
                    if (drawable is android.graphics.drawable.AnimatedImageDrawable) {
                        drawable.start()
                    }
                    loaded = true
                } catch (e: Exception) {
                    Log.error("[LibraryWallpaper] ImageDecoder failed for ${file.name}: $e")
                }
            }
            if (!loaded) {
                CoilUtils.imageLoader.enqueue(
                    ImageRequest.Builder(activity)
                        .data(file)
                        .target(image)
                        .build()
                )
            }
            Log.info("[LibraryWallpaper] Showing image wallpaper ${file.name}")
        }

        // The wallpaper only reads as a wallpaper if the surfaces above
        // it let it through.
        binding.root.setBackgroundColor(Color.TRANSPARENT)
        binding.appbarMain.setBackgroundColor(Color.TRANSPARENT)
        // Stage 9 (item 1): the branding bar no longer exists.
        // Stage 9.3 (item 14): the platform tab strip no longer
        // exists either - nothing left between the app bar and the
        // pager to make transparent.
        binding.pagerPlatforms.setBackgroundColor(Color.TRANSPARENT)
    }

    /** Copies the picked file into the user directory. See MenuMusic.importFile. */
    fun importFile(context: Context, uri: Uri): File? {
        if (!DirectoryInitialization.areDolphinDirectoriesReady()) {
            return null
        }
        val extension = extensionFor(context, uri) ?: return null
        val userDirectory = File(DirectoryInitialization.getUserDirectory())
        val target = File(userDirectory, "library_wallpaper.$extension")
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                // Replace any other library_wallpaper.* so exactly one exists.
                for (other in EXTENSIONS) {
                    if (other != extension) {
                        File(userDirectory, "library_wallpaper.$other").delete()
                    }
                }
                FileOutputStream(target).use { output -> input.copyTo(output) }
            } ?: return null
            appliedKey = null
            Log.info("[LibraryWallpaper] Imported ${target.name} (${target.length()} bytes)")
            target
        } catch (e: Exception) {
            Log.error("[LibraryWallpaper] Import failed for $uri: $e")
            null
        }
    }

    /** Deletes any library_wallpaper.* file. True if one was removed. */
    fun clear(): Boolean {
        if (!DirectoryInitialization.areDolphinDirectoriesReady()) {
            return false
        }
        val userDirectory = File(DirectoryInitialization.getUserDirectory())
        var removed = false
        for (extension in EXTENSIONS) {
            val file = File(userDirectory, "library_wallpaper.$extension")
            if (file.exists()) {
                removed = file.delete() || removed
            }
        }
        if (removed) {
            appliedKey = null
            Log.info("[LibraryWallpaper] Library wallpaper cleared")
        }
        return removed
    }

    private fun extensionFor(context: Context, uri: Uri): String? {
        val resolver: ContentResolver = context.contentResolver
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
        return when (resolver.getType(uri)) {
            "image/gif" -> "gif"
            "image/webp" -> "webp"
            "image/png" -> "png"
            "image/jpeg" -> "jpg"
            "video/mp4" -> "mp4"
            "video/webm" -> "webm"
            else -> null
        }
    }
}

/**
 * X-Wii / X-Cube Stage 8: the built-in library wallpaper effect.
 *
 * An original animation drawn in code: a few large, soft radial
 * blobs in the current accent color drift slowly across a
 * near-black field on offset sine paths - a quiet "living
 * background" in the spirit of a console settings screen, with no
 * image assets of any kind. The accent is read at draw time, so the
 * effect follows the accent picker live like the other surfaces.
 * Animation runs on a Choreographer loop only while the view is
 * attached and visible.
 */
class AnimatedWallpaperView @JvmOverloads constructor(
    context: Context,
    attrs: android.util.AttributeSet? = null
) : View(context, attrs) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var running = false
    private var startTimeMs = 0L

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) {
                return
            }
            invalidate()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startTimeMs = System.currentTimeMillis()
        running = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    override fun onDetachedFromWindow() {
        running = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE && isAttachedToWindow && !running) {
            running = true
            Choreographer.getInstance().postFrameCallback(frameCallback)
        } else if (visibility != VISIBLE) {
            running = false
            Choreographer.getInstance().removeFrameCallback(frameCallback)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) {
            return
        }
        canvas.drawColor(0xFF050508.toInt())

        val t = (System.currentTimeMillis() - startTimeMs) / 1000.0
        val accent = AccentColors.getAccent()
        val accentDim = AccentColors.getAccentDim()
        val radius = maxOf(w, h) * 0.55f

        // Four blobs on slow, offset sine paths (periods ~26-47s), so
        // the field never visibly repeats on a human timescale.
        drawBlob(
            canvas, accentDim, 70,
            w * (0.22f + 0.10f * sin(t * 2.0 * Math.PI / 41.0).toFloat()),
            h * (0.20f + 0.08f * sin(t * 2.0 * Math.PI / 29.0 + 1.3).toFloat()),
            radius
        )
        drawBlob(
            canvas, accent, 46,
            w * (0.80f + 0.09f * sin(t * 2.0 * Math.PI / 47.0 + 2.1).toFloat()),
            h * (0.30f + 0.10f * sin(t * 2.0 * Math.PI / 34.0 + 0.4).toFloat()),
            radius * 0.9f
        )
        drawBlob(
            canvas, accentDim, 58,
            w * (0.65f + 0.11f * sin(t * 2.0 * Math.PI / 26.0 + 4.0).toFloat()),
            h * (0.82f + 0.07f * sin(t * 2.0 * Math.PI / 38.0 + 2.8).toFloat()),
            radius * 1.05f
        )
        drawBlob(
            canvas, accent, 30,
            w * (0.15f + 0.08f * sin(t * 2.0 * Math.PI / 31.0 + 5.2).toFloat()),
            h * (0.75f + 0.09f * sin(t * 2.0 * Math.PI / 44.0 + 1.9).toFloat()),
            radius * 0.7f
        )
    }

    private fun drawBlob(
        canvas: Canvas, color: Int, alpha: Int, cx: Float, cy: Float, radius: Float
    ) {
        val gradient = RadialGradient(
            cx, cy, radius,
            Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color)),
            Color.argb(0, Color.red(color), Color.green(color), Color.blue(color)),
            Shader.TileMode.CLAMP
        )
        paint.shader = gradient
        canvas.drawCircle(cx, cy, radius, paint)
        paint.shader = null
    }
}
