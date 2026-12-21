package com.ravi.fit.ui.feedback

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Captures opt-in screenshots of the current app window cleanly (`PixelCopy` on Android 14+ with
 * safe `View.draw` fallback for Robolectric/non-hardware windows) and stages cached PNGs strictly
 * inside `cacheDir/feedback_screenshots/` for [FileProvider] Share Sheet fallback.
 */
object WindowScreenshotCapturer {
    private const val SCREENSHOT_CACHE_SUBDIR: String = "feedback_screenshots"
    private const val FILE_PROVIDER_SUFFIX: String = ".feedback.fileprovider"
    private const val MAX_OUTPUT_WIDTH_PX: Int = 720
    private const val PNG_QUALITY_FULL: Int = 100
    private const val MIN_VIEW_DIMENSION_PX: Int = 1

    /**
     * Captures the current Compose host [view] (preferring hardware-accurate [PixelCopy] on the
     * hosting [Activity.getWindow]) and returns scaled PNG bytes, or `null` if unavailable.
     *
     * @param view Active root or Compose [View] currently attached to the window.
     */
    // View.draw fallback (@UiThread) and in-memory ByteArrayOutputStream PNG compression (@WorkerThread)
    // run inline in the caller's coroutine so openFeedbackSheet captures deterministically before opening.
    @SuppressLint("ThreadConstraint")
    suspend fun capturePngBytes(view: View): ByteArray? {
        if (view.width < MIN_VIEW_DIMENSION_PX || view.height < MIN_VIEW_DIMENSION_PX) return null
        val rawBitmap = captureWithPixelCopyOrFallback(view) ?: return null
        val scaledBitmap = scaleBitmapIfNeeded(rawBitmap)
        return try {
            ByteArrayOutputStream().use { stream ->
                scaledBitmap.compress(Bitmap.CompressFormat.PNG, PNG_QUALITY_FULL, stream)
                stream.toByteArray()
            }
        } finally {
            if (scaledBitmap !== rawBitmap) {
                scaledBitmap.recycle()
            }
            rawBitmap.recycle()
        }
    }

    /**
     * Writes [pngBytes] into `cacheDir/feedback_screenshots/` and returns a content [Uri] granted
     * via the scoped `FileProvider` so offline Android Share Sheet attachments never touch `MediaStore`.
     *
     * @param context Android [Context] providing `cacheDir` and package name.
     * @param pngBytes Encoded opt-in screenshot PNG bytes.
     * @return Scoped `content://` [Uri] ready for `Intent.EXTRA_STREAM`, or `null` on failure.
     */
    fun writeShareableScreenshotUri(
        context: Context,
        pngBytes: ByteArray,
    ): Uri? = runCatching {
        val appContext = context.applicationContext ?: context
        val dir = File(appContext.cacheDir, SCREENSHOT_CACHE_SUBDIR).apply { mkdirs() }
        pruneOldScreenshots(dir)
        val outFile = File(dir, "simplyfit_feedback_${System.currentTimeMillis()}.png")
        outFile.writeBytes(pngBytes)
        FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}$FILE_PROVIDER_SUFFIX",
            outFile,
        )
    }.getOrNull()

    /**
     * Attempts hardware [PixelCopy] against the hosting [Activity] window first, falling back to
     * drawing [view] onto a software [Canvas] if [PixelCopy] fails or no hardware surface exists.
     *
     * @param view Compose host [View].
     */
    private suspend fun captureWithPixelCopyOrFallback(view: View): Bitmap? {
        val window = findActivity(view.context)?.window
        val targetView = window?.decorView?.rootView ?: view
        val width = targetView.width
        val height = targetView.height
        if (width < MIN_VIEW_DIMENSION_PX || height < MIN_VIEW_DIMENSION_PX) return null
        if (window != null) {
            val pixelCopyBitmap = requestPixelCopy(window, width, height)
            if (pixelCopyBitmap != null) return pixelCopyBitmap
        }
        return runCatching {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
                targetView.draw(Canvas(bitmap))
            }
        }.getOrNull()
    }

    /**
     * Invokes [PixelCopy.request] asynchronously on the main looper and resumes with the captured
     * [Bitmap] on [PixelCopy.SUCCESS] or `null` otherwise.
     *
     * @param window Hosting Android [android.view.Window].
     * @param width Target bitmap width in pixels.
     * @param height Target bitmap height in pixels.
     */
    private suspend fun requestPixelCopy(
        window: android.view.Window,
        width: Int,
        height: Int,
    ): Bitmap? = suspendCancellableCoroutine { continuation ->
        val bitmap = runCatching {
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        }.getOrNull()
        if (bitmap == null) {
            continuation.resume(null)
            return@suspendCancellableCoroutine
        }
        try {
            PixelCopy.request(
                window,
                bitmap,
                { result ->
                    if (!continuation.isActive) {
                        bitmap.recycle()
                        return@request
                    }
                    if (result == PixelCopy.SUCCESS) {
                        continuation.resume(bitmap)
                    } else {
                        bitmap.recycle()
                        continuation.resume(null)
                    }
                },
                Handler(Looper.getMainLooper()),
            )
        } catch (_: Exception) {
            bitmap.recycle()
            if (continuation.isActive) {
                continuation.resume(null)
            }
        }
    }

    /**
     * Downscales [source] proportionally when wider than [MAX_OUTPUT_WIDTH_PX] to keep GitHub
     * artifact payloads compact.
     *
     * @param source Full-resolution captured [Bitmap].
     */
    private fun scaleBitmapIfNeeded(source: Bitmap): Bitmap {
        if (source.width <= MAX_OUTPUT_WIDTH_PX) return source
        val scale = MAX_OUTPUT_WIDTH_PX.toFloat() / source.width.toFloat()
        val targetHeight = (source.height * scale).toInt().coerceAtLeast(MIN_VIEW_DIMENSION_PX)
        return Bitmap.createScaledBitmap(source, MAX_OUTPUT_WIDTH_PX, targetHeight, true)
    }

    /**
     * Unwraps [ContextWrapper] chains to find the hosting [Activity], or `null` when unavailable.
     *
     * @param context Context associated with a [View].
     */
    private fun findActivity(context: Context): Activity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }

    /**
     * Keeps the cache subdirectory clean by retaining only the most recent ephemeral screenshots.
     *
     * @param dir `cacheDir/feedback_screenshots/` directory.
     */
    private fun pruneOldScreenshots(dir: File) {
        val existing = dir.listFiles()?.sortedByDescending(File::lastModified) ?: return
        existing.drop(MAX_CACHED_SCREENSHOTS).forEach(File::delete)
    }

    private const val MAX_CACHED_SCREENSHOTS: Int = 5
}
