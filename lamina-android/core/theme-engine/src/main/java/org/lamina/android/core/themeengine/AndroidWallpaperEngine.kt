package org.lamina.android.core.themeengine

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.RectF
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelFileDescriptor
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.lamina.android.core.model.WallpaperApplyTarget
import org.lamina.android.core.model.WallpaperCropMode
import org.lamina.android.core.model.WallpaperResolutionCap
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

sealed class WallpaperApplyOutcome {
    data class Applied(
        val target: WallpaperApplyTarget,
        val cropMode: WallpaperCropMode,
        val resolutionCap: WallpaperResolutionCap,
        val message: String,
    ) : WallpaperApplyOutcome()

    data class BlockedUnsupportedFormat(
        val reason: String,
    ) : WallpaperApplyOutcome()

    data class Failed(
        val reason: String,
    ) : WallpaperApplyOutcome()
}

/** Outcome of asking Android for the wallpaper that is currently set. */
sealed class CurrentWallpaperReadResult {
    /** The current wallpaper image was copied to [file]. */
    data class Read(val file: File) : CurrentWallpaperReadResult()

    /** Android 12 and below: the user must first grant the storage permission. */
    data object NeedsPermission : CurrentWallpaperReadResult()

    /** Android blocks apps from reading the wallpaper here; ask the user to pick the image instead. */
    data class UsePicker(val reason: String) : CurrentWallpaperReadResult()

    data class Unavailable(val reason: String) : CurrentWallpaperReadResult()
}

interface WallpaperPlatformGateway {
    /**
     * Copies the currently set static wallpaper into [dest] when Android allows it. Never requests permissions
     * itself and never changes the wallpaper.
     */
    suspend fun readCurrentWallpaper(target: WallpaperApplyTarget, dest: File): CurrentWallpaperReadResult =
        CurrentWallpaperReadResult.Unavailable("Reading the current wallpaper is not supported here.")

    suspend fun applyWallpaperFile(
        file: File?,
        target: WallpaperApplyTarget,
        cropMode: WallpaperCropMode,
        resolutionCap: WallpaperResolutionCap,
    ): WallpaperApplyOutcome

    suspend fun clearSystemWallpaper(target: WallpaperApplyTarget): WallpaperApplyOutcome
}

@Singleton
class AndroidWallpaperEngine @Inject constructor(
    @ApplicationContext private val context: Context,
) : WallpaperPlatformGateway {

    override suspend fun applyWallpaperFile(
        file: File?,
        target: WallpaperApplyTarget,
        cropMode: WallpaperCropMode,
        resolutionCap: WallpaperResolutionCap,
    ): WallpaperApplyOutcome {
        if (file == null || !file.exists() || !file.isFile) {
            return WallpaperApplyOutcome.Failed("Wallpaper asset file is missing from package storage.")
        }
        if (ThemeAssetResolver.isSvgAssetFile(file)) {
            return WallpaperApplyOutcome.BlockedUnsupportedFormat(
                "Vector SVG wallpapers render inside Lamina Launcher only. Android WallpaperManager requires raster .jpg, .png, or .webp.",
            )
        }
        if (!ThemeAssetResolver.isRasterWallpaperFile(file)) {
            return WallpaperApplyOutcome.BlockedUnsupportedFormat(
                "Unsupported wallpaper format (${file.extension.uppercase()}). Expected .jpg, .png, or .webp.",
            )
        }

        return withContext(Dispatchers.IO) {
            runCatching {
                val manager = WallpaperManager.getInstance(context)
                val decoded = decodeSampledBitmap(file, resolutionCap.maxDimensionPx)
                    ?: return@withContext WallpaperApplyOutcome.Failed("Unable to decode raster wallpaper image.")

                val targetW = (manager.desiredMinimumWidth.takeIf { it > 0 } ?: decoded.width)
                    .coerceAtMost(resolutionCap.maxDimensionPx)
                val targetH = (manager.desiredMinimumHeight.takeIf { it > 0 } ?: decoded.height)
                    .coerceAtMost(resolutionCap.maxDimensionPx)

                val transformed = applyCropAndScale(decoded, targetW, targetH, cropMode, resolutionCap.maxDimensionPx)
                if (transformed !== decoded) {
                    decoded.recycle()
                }

                try {
                    val flags = when (target) {
                        WallpaperApplyTarget.HOME -> WallpaperManager.FLAG_SYSTEM
                        WallpaperApplyTarget.LOCK -> WallpaperManager.FLAG_LOCK
                        WallpaperApplyTarget.BOTH -> WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
                    }
                    manager.setBitmap(transformed, null, true, flags)
                } finally {
                    transformed.recycle()
                }

                WallpaperApplyOutcome.Applied(
                    target = target,
                    cropMode = cropMode,
                    resolutionCap = resolutionCap,
                    message = "Applied ${target.label} wallpaper (${cropMode.label}, ${resolutionCap.label}) via Android WallpaperManager.",
                )
            }.getOrElse { err ->
                WallpaperApplyOutcome.Failed("WallpaperManager rejected update: ${err.message ?: "Permission or OS restriction"}")
            }
        }
    }

    override suspend fun readCurrentWallpaper(target: WallpaperApplyTarget, dest: File): CurrentWallpaperReadResult {
        // Android 13 returns the default wallpaper and Android 14+ always throws a SecurityException for apps
        // without the broad all-files permission, which Lamina deliberately does not request.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return CurrentWallpaperReadResult.UsePicker(
                "Android 13 and newer do not let apps read your wallpaper. Choose your current wallpaper image (for example from Photos or a screenshot) and Lamina will save it.",
            )
        }
        if (context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            return CurrentWallpaperReadResult.NeedsPermission
        }
        return withContext(Dispatchers.IO) {
            try {
                val manager = WallpaperManager.getInstance(context)
                if (manager.wallpaperInfo != null) {
                    return@withContext CurrentWallpaperReadResult.Unavailable(
                        "Your current wallpaper is a live wallpaper, which cannot be saved as an image.",
                    )
                }
                val flag = if (target == WallpaperApplyTarget.LOCK) WallpaperManager.FLAG_LOCK else WallpaperManager.FLAG_SYSTEM
                val descriptor: ParcelFileDescriptor = manager.getWallpaperFile(flag)
                    ?: return@withContext CurrentWallpaperReadResult.Unavailable(
                        "Android did not provide an image for your current wallpaper (it may be the system default).",
                    )
                ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                }
                CurrentWallpaperReadResult.Read(dest)
            } catch (e: SecurityException) {
                CurrentWallpaperReadResult.NeedsPermission
            } catch (e: Exception) {
                CurrentWallpaperReadResult.Unavailable("Could not read the current wallpaper: ${e.message ?: "OS error"}")
            }
        }
    }

    override suspend fun clearSystemWallpaper(target: WallpaperApplyTarget): WallpaperApplyOutcome {
        return withContext(Dispatchers.IO) {
            runCatching {
                val manager = WallpaperManager.getInstance(context)
                val flags = when (target) {
                    WallpaperApplyTarget.HOME -> WallpaperManager.FLAG_SYSTEM
                    WallpaperApplyTarget.LOCK -> WallpaperManager.FLAG_LOCK
                    WallpaperApplyTarget.BOTH -> WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
                }
                manager.clear(flags)
                WallpaperApplyOutcome.Applied(
                    target = target,
                    cropMode = WallpaperCropMode.CENTER_CROP,
                    resolutionCap = WallpaperResolutionCap.ORIGINAL,
                    message = "Reset ${target.label} wallpaper to Android default via WallpaperManager.clear().",
                )
            }.getOrElse { err ->
                WallpaperApplyOutcome.Failed("Could not reset OS wallpaper: ${err.message ?: "OS error"}")
            }
        }
    }

    private fun decodeSampledBitmap(file: File, maxDimensionPx: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimensionPx)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
    }

    private fun applyCropAndScale(
        source: Bitmap,
        targetW: Int,
        targetH: Int,
        cropMode: WallpaperCropMode,
        maxDimensionPx: Int,
    ): Bitmap {
        val (scaledW, scaledH) = clampDimensions(targetW, targetH, maxDimensionPx)
        if (cropMode == WallpaperCropMode.FIT_CENTER &&
            source.width <= maxDimensionPx &&
            source.height <= maxDimensionPx
        ) {
            return source
        }

        val srcW = source.width.toFloat()
        val srcH = source.height.toFloat()
        val dstW = scaledW.toFloat()
        val dstH = scaledH.toFloat()

        val scale = when (cropMode) {
            WallpaperCropMode.CENTER_CROP, WallpaperCropMode.TOP_CROP -> max(dstW / srcW, dstH / srcH)
            WallpaperCropMode.FIT_CENTER -> min(dstW / srcW, dstH / srcH)
        }

        val drawW = srcW * scale
        val drawH = srcH * scale
        val left = (dstW - drawW) / 2f
        val top = when (cropMode) {
            WallpaperCropMode.TOP_CROP -> 0f
            WallpaperCropMode.CENTER_CROP, WallpaperCropMode.FIT_CENTER -> (dstH - drawH) / 2f
        }

        val output = Bitmap.createBitmap(scaledW, scaledH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val matrix = Matrix().apply {
            postScale(scale, scale)
            postTranslate(left, top)
        }
        canvas.drawBitmap(source, matrix, null)
        return output
    }

    companion object {
        fun computeInSampleSize(width: Int, height: Int, maxDimensionPx: Int): Int {
            var inSampleSize = 1
            val longest = max(width, height)
            if (longest > maxDimensionPx && maxDimensionPx > 0) {
                var half = longest / 2
                while (half / inSampleSize >= maxDimensionPx) {
                    inSampleSize *= 2
                }
            }
            return inSampleSize.coerceAtLeast(1)
        }

        fun clampDimensions(width: Int, height: Int, maxDimensionPx: Int): Pair<Int, Int> {
            val w = width.coerceAtLeast(1)
            val h = height.coerceAtLeast(1)
            val longest = max(w, h)
            if (longest <= maxDimensionPx || maxDimensionPx <= 0) return w to h
            val ratio = maxDimensionPx.toFloat() / longest.toFloat()
            return (w * ratio).roundToInt().coerceAtLeast(1) to (h * ratio).roundToInt().coerceAtLeast(1)
        }
    }
}
