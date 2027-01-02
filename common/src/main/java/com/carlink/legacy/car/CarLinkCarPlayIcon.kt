package com.carlink.legacy.car

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.AtomicFile
import com.carlink.legacy.ui.LegacySettingsPrefs
import com.shilapi.xcertplay.AirPlayPersistence
import com.shilapi.xcertplay.airplay.AirPlayIcon
import com.shilapi.xcertplay.compat.isRealSdkAtLeast
import com.shilapi.xcertplay.decodeAirPlayIcon
import com.shilapi.xcertplay.documentPickerIsSystem
import com.shilapi.xcertplay.launchCarButtonImagePicker
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import com.shilapi.xcertplay.host.R
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.min

/** CarPlay car button: car-tab image, then a saved CarPlay icon, then the Changan logo. */
internal object CarLinkCarPlayIcon {
    const val PICK_IMAGE = 4420
    private const val MAX_INPUT_BYTES = 32 * 1024 * 1024
    private val lock = Any()
    private var revision = 0L
    private var bundledChangan: AirPlayIcon? = null
    internal const val BACKGROUND = 0xFF1C2531.toInt()

    internal data class Fit(val left: Float, val top: Float, val width: Float, val height: Float)

    /** Uniformly scales the whole image and centers it inside the square. */
    fun fit(width: Int, height: Int, target: Int): Fit {
        require(width > 0 && height > 0 && target > 0)
        val scale = min(target.toFloat() / width, target.toFloat() / height)
        val fittedWidth = width * scale
        val fittedHeight = height * scale
        return Fit((target - fittedWidth) / 2f, (target - fittedHeight) / 2f, fittedWidth, fittedHeight)
    }

    private fun file(context: Context) = File(context.filesDir, "carlink-carplay-custom-icon.png")

    fun custom(context: Context): AirPlayIcon? = synchronized(lock) {
        try {
            val f = file(context)
            if (!f.exists() && !File(f.path + ".bak").exists()) null
            else decodeAirPlayIcon(AtomicFile(f).readFully())
        } catch (_: Exception) {
            null
        }
    }

    fun automatic(context: Context): AirPlayIcon? {
        if (LegacySettingsPrefs.carBrand(context) != LegacySettingsPrefs.BRAND_CHANGAN) return null
        if (AirPlayPersistence.loadCustomAirPlayIconFile(context)?.length()?.let { it > 0L } == true) return null
        return synchronized(lock) {
            bundledChangan ?: try {
                context.resources.openRawResource(R.raw.carlink_changan_home).use { it.readBytes() }.let { bytes ->
                    val icon = decodeAirPlayIcon(fitEncoded(bytes))
                    bundledChangan = icon
                    icon
                }
            } catch (_: Exception) {
                null
            } catch (_: OutOfMemoryError) {
                null
            }
        }
    }

    /** The image shown in settings when CarPlay will not use its original default icon. */
    fun preview(context: Context): Bitmap? {
        val icon = custom(context)
        if (icon != null) return BitmapFactory.decodeByteArray(icon.data, 0, icon.data.size)
        return automatic(context)?.let { BitmapFactory.decodeByteArray(it.data, 0, it.data.size) }
    }

    fun hasSelection(context: Context): Boolean =
        custom(context) != null || AirPlayPersistence.loadCustomAirPlayIconFile(context)?.length()?.let { it > 0L } == true

    @Suppress("DEPRECATION")
    fun launch(activity: Activity): Result<Unit> {
        val open: () -> Unit = {
            activity.startActivityForResult(
                Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                PICK_IMAGE,
            )
        }
        return launchCarButtonImagePicker(
            openDocument = if (isRealSdkAtLeast(Build.VERSION_CODES.KITKAT)) open else null,
            getContent = {
                activity.startActivityForResult(
                    Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                    PICK_IMAGE,
                )
            },
            documentPickerIsSystem = activity.documentPickerIsSystem(),
        )
    }

    fun importImage(context: Context, uri: Uri): Boolean {
        val started = synchronized(lock) { revision }
        var temp: File? = null
        return try {
            val copied = File.createTempFile("carlink-car-image", ".tmp", context.cacheDir)
            temp = copied
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("No image")
            input.use { source ->
                copied.outputStream().use { output ->
                    val buffer = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_INPUT_BYTES) throw IOException("Image is too large")
                        output.write(buffer, 0, count)
                    }
                }
            }
            // The filename constructor exists on Android 4.4; the stream constructor does not.
            val orientation = try {
                ExifInterface(copied.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } catch (_: Exception) {
                ExifInterface.ORIENTATION_NORMAL
            }
            val bounds = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
                inScaled = false
            }
            BitmapFactory.decodeFile(copied.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Invalid image")
            val decoded = BitmapFactory.decodeFile(copied.path, decodeOptions(bounds)) ?: throw IOException("Invalid image")
            val encoded = try {
                encode(decoded, orientation)
            } finally {
                decoded.recycle()
            }
            synchronized(lock) {
                if (started != revision) false else {
                    val atomic = AtomicFile(file(context))
                    val output = atomic.startWrite()
                    try {
                        output.write(encoded)
                        atomic.finishWrite(output)
                    } catch (e: Throwable) {
                        atomic.failWrite(output)
                        throw e
                    }
                    true
                }
            }
        } catch (_: Exception) {
            false
        } catch (_: OutOfMemoryError) {
            false
        } finally {
            temp?.delete()
        }
    }

    /** Clears chosen icons and restores the icon for the selected car brand. */
    fun reset(context: Context): Boolean = synchronized(lock) {
        revision++
        AtomicFile(file(context)).delete()
        AirPlayPersistence.clearCustomAirPlayIcon(context)
        !file(context).exists() && AirPlayPersistence.loadCustomAirPlayIconFile(context) == null
    }

    private fun decodeOptions(bounds: BitmapFactory.Options): BitmapFactory.Options {
        var sample = 1
        val longEdge = max(bounds.outWidth, bounds.outHeight).toLong()
        while (longEdge / (sample.toLong() * 2) >= AirPlayPersistence.ICON_MAX_EDGE * 4 && sample < (1 shl 28)) {
            sample *= 2
        }
        return BitmapFactory.Options().apply {
            inSampleSize = sample
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
    }

    /** Fits bundled artwork with the same geometry, background and filtering as imported images. */
    internal fun fitEncoded(bytes: ByteArray): ByteArray {
        val bounds = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
            inScaled = false
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Invalid image")
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions(bounds))
            ?: throw IOException("Invalid image")
        return try {
            encode(bitmap, ExifInterface.ORIENTATION_NORMAL)
        } finally {
            bitmap.recycle()
        }
    }

    private fun orientationMatrix(orientation: Int): Matrix = Matrix().apply {
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                setRotate(90f)
                postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                setRotate(-90f)
                postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(270f)
        }
    }

    internal fun encode(bitmap: Bitmap, orientation: Int): ByteArray {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        // Halve large images progressively so the final filtered draw does not skip too many pixels.
        var source = bitmap
        try {
            val target = AirPlayPersistence.ICON_MAX_EDGE
            while (max(source.width, source.height) > target * 2) {
                val w = max(1, (source.width + 1) / 2)
                val h = max(1, (source.height + 1) / 2)
                val half = Bitmap.createScaledBitmap(source, w, h, true)
                if (half === source) break
                if (source !== bitmap) source.recycle()
                source = half
            }

            val outputBitmap = Bitmap.createBitmap(target, target, Bitmap.Config.ARGB_8888)
            try {
                source.density = outputBitmap.density
                val matrix = orientationMatrix(orientation)
                val mapped = RectF(0f, 0f, source.width.toFloat(), source.height.toFloat())
                matrix.mapRect(mapped)
                val rotated = orientation >= ExifInterface.ORIENTATION_TRANSPOSE &&
                    orientation <= ExifInterface.ORIENTATION_ROTATE_270
                val width = if (rotated) bitmap.height else bitmap.width
                val height = if (rotated) bitmap.width else bitmap.height
                val fitted = fit(width, height, target)
                matrix.postTranslate(-mapped.left, -mapped.top)
                // Undo any rounding of the intermediate bitmap using the original aspect ratio.
                val post = Matrix()
                if (rotated) {
                    post.setScale(fitted.width / source.height, fitted.height / source.width)
                } else {
                    post.setScale(fitted.width / source.width, fitted.height / source.height)
                }
                post.postTranslate(fitted.left, fitted.top)
                matrix.postConcat(post)
                val canvas = Canvas(outputBitmap)
                canvas.drawColor(BACKGROUND)
                canvas.drawBitmap(source, matrix, paint)
                val pixels = IntArray(target * target)
                outputBitmap.getPixels(pixels, 0, target, 0, 0, target, target)
                return opaquePng(pixels, target)
            } finally {
                outputBitmap.recycle()
            }
        } finally {
            if (source !== bitmap) source.recycle()
        }
    }

    /** Writes a PNG without an alpha channel. Large photos lose some colour detail, never pixels. */
    private fun opaquePng(pixels: IntArray, size: Int): ByteArray {
        val unique = LinkedHashMap<Int, Int>()
        for (pixel in pixels) {
            val color = pixel and 0xffffff
            unique[color] = (unique[color] ?: 0) + 1
        }
        if (unique.size <= 256) {
            val palette = unique.keys.toIntArray()
            return indexedPng(pixels, size, palette)
        }
        val rgb = rgbPng(pixels, size)
        if (rgb.size <= AirPlayPersistence.ICON_MAX_BYTES) return rgb

        // Reduce colour detail only when needed, keeping the icon at 192 x 192.
        val background = BACKGROUND and 0xffffff
        val levels = arrayOf(
            intArrayOf(6, 7, 6),
            intArrayOf(5, 6, 5),
            intArrayOf(4, 5, 4),
            intArrayOf(4, 4, 4),
            intArrayOf(3, 3, 3),
            intArrayOf(2, 2, 2),
        )
        for (level in levels) {
            val palette = ArrayList<Int>()
            val mapping = HashMap<Int, Int>()
            val indices = ByteArray(pixels.size)
            for (i in pixels.indices) {
                val color = pixels[i] and 0xffffff
                val key: Int
                val reduced: Int
                if (color == background) {
                    key = -1
                    reduced = background
                } else {
                    val r = (((color shr 16) and 255) * (level[0] - 1) + 127) / 255
                    val g = (((color shr 8) and 255) * (level[1] - 1) + 127) / 255
                    val b = ((color and 255) * (level[2] - 1) + 127) / 255
                    key = (r shl 16) or (g shl 8) or b
                    reduced = ((r * 255 + (level[0] - 1) / 2) / (level[0] - 1) shl 16) or
                        ((g * 255 + (level[1] - 1) / 2) / (level[1] - 1) shl 8) or
                        ((b * 255 + (level[2] - 1) / 2) / (level[2] - 1))
                }
                var index = mapping[key]
                if (index == null) {
                    index = palette.size
                    mapping[key] = index
                    palette.add(reduced)
                }
                indices[i] = index.toByte()
            }
            if (palette.size > 256) continue
            val encoded = writeIndexedPng(indices, size, palette.toIntArray())
            if (encoded.size <= AirPlayPersistence.ICON_MAX_BYTES) return encoded
        }
        throw IOException("Image cannot fit the CarPlay icon limits")
    }

    private fun rgbPng(pixels: IntArray, size: Int): ByteArray {
        val stride = size * 3
        val raw = ByteArray((stride + 1) * size)
        var previous = IntArray(stride)
        var current = IntArray(stride)
        val none = ByteArray(stride)
        val sub = ByteArray(stride)
        val up = ByteArray(stride)
        for (y in 0 until size) {
            for (x in 0 until size) {
                val color = pixels[y * size + x]
                current[x * 3] = (color shr 16) and 255
                current[x * 3 + 1] = (color shr 8) and 255
                current[x * 3 + 2] = color and 255
            }
            var scoreNone = 0
            var scoreSub = 0
            var scoreUp = 0
            fun score(value: Int): Int {
                val v = value and 255
                return if (v < 128) v else 256 - v
            }
            for (i in 0 until stride) {
                val a = current[i]
                val b = (a - if (i >= 3) current[i - 3] else 0) and 255
                val c = (a - previous[i]) and 255
                none[i] = a.toByte()
                sub[i] = b.toByte()
                up[i] = c.toByte()
                scoreNone += score(a)
                scoreSub += score(b)
                scoreUp += score(c)
            }
            val offset = y * (stride + 1)
            when {
                scoreSub <= scoreNone && scoreSub <= scoreUp -> {
                    raw[offset] = 1
                    System.arraycopy(sub, 0, raw, offset + 1, stride)
                }
                scoreUp <= scoreNone -> {
                    raw[offset] = 2
                    System.arraycopy(up, 0, raw, offset + 1, stride)
                }
                else -> System.arraycopy(none, 0, raw, offset + 1, stride)
            }
            val swap = previous
            previous = current
            current = swap
        }
        return png(raw, size, 2, null)
    }

    private fun indexedPng(pixels: IntArray, size: Int, palette: IntArray): ByteArray {
        val mapping = HashMap<Int, Int>()
        for (i in palette.indices) mapping[palette[i]] = i
        val indices = ByteArray(pixels.size) { mapping[pixels[it] and 0xffffff]!!.toByte() }
        return writeIndexedPng(indices, size, palette)
    }

    private fun writeIndexedPng(indices: ByteArray, size: Int, palette: IntArray): ByteArray {
        val raw = ByteArray((size + 1) * size)
        for (y in 0 until size) System.arraycopy(indices, y * size, raw, y * (size + 1) + 1, size)
        val plte = ByteArray(palette.size * 3)
        for (i in palette.indices) {
            plte[i * 3] = (palette[i] shr 16).toByte()
            plte[i * 3 + 1] = (palette[i] shr 8).toByte()
            plte[i * 3 + 2] = palette[i].toByte()
        }
        return png(raw, size, 3, plte)
    }

    private fun png(raw: ByteArray, size: Int, colorType: Int, palette: ByteArray?): ByteArray {
        val compressed = ByteArrayOutputStream()
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        try {
            DeflaterOutputStream(compressed, deflater).use { it.write(raw) }
        } finally {
            deflater.end()
        }
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        out.write(byteArrayOf(137.toByte(), 80, 78, 71, 13, 10, 26, 10))
        val header = ByteArrayOutputStream()
        DataOutputStream(header).apply {
            writeInt(size)
            writeInt(size)
            writeByte(8)
            writeByte(colorType)
            writeByte(0)
            writeByte(0)
            writeByte(0)
        }
        chunk(out, "IHDR", header.toByteArray())
        if (palette != null) chunk(out, "PLTE", palette)
        chunk(out, "IDAT", compressed.toByteArray())
        chunk(out, "IEND", ByteArray(0))
        out.flush()
        return bytes.toByteArray()
    }

    private fun chunk(out: DataOutputStream, type: String, data: ByteArray) {
        val name = type.toByteArray(Charsets.US_ASCII)
        out.writeInt(data.size)
        out.write(name)
        out.write(data)
        val crc = CRC32()
        crc.update(name)
        crc.update(data)
        out.writeInt(crc.value.toInt())
    }
}
