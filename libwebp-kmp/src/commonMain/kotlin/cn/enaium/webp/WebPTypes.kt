/*
 * Copyright (c) 2026 Enaium
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package cn.enaium.webp

/** Maximum image width/height accepted by libwebp, in pixels. */
const val WEBP_MAX_DIMENSION: Int = 16383

/** A libwebp version packed as `major.minor.revision`. */
data class WebPVersion(val major: Int, val minor: Int, val revision: Int) {
    override fun toString(): String = "$major.$minor.$revision"

    companion object {
        /** Converts a packed libwebp version integer (e.g. `0x010600`) to a [WebPVersion]. */
        fun fromPacked(packed: Int): WebPVersion = WebPVersion(
            (packed ushr 16) and 0xFF,
            (packed ushr 8) and 0xFF,
            packed and 0xFF,
        )
    }
}

/** The compression format of a WebP bitstream. */
enum class WebPFormat(val value: Int) {
    UNDEFINED(0),
    LOSSY(1),
    LOSSLESS(2);

    companion object {
        fun fromValue(value: Int): WebPFormat =
            entries.firstOrNull { it.value == value } ?: UNDEFINED
    }
}

/**
 * Output pixel layout for decoding (values match libwebp's `WEBP_CSP_MODE`).
 *
 * Only packed RGB/RGBA modes are exposed; YUV output is not part of the
 * high-level API.
 */
enum class WebPColorMode(val value: Int, val bytesPerPixel: Int) {
    RGB(0, 3),
    RGBA(1, 4),
    BGR(2, 3),
    BGRA(3, 4),
    ARGB(4, 4),
    RGBA_4444(5, 2),
    RGB_565(6, 2),
    RGB_PREMULTIPLIED(7, 4),
    BGR_PREMULTIPLIED(8, 4),
    ARGB_PREMULTIPLIED(9, 4),
    RGBA_4444_PREMULTIPLIED(10, 2);

    companion object {
        fun fromValue(value: Int): WebPColorMode =
            entries.firstOrNull { it.value == value }
                ?: throw IllegalArgumentException("Unsupported WebP color mode: $value")
    }
}

/** Input pixel layout for encoding; all buffers are tightly packed rows. */
enum class WebPPixelFormat(val value: Int, val bytesPerPixel: Int) {
    RGB(0, 3),
    RGBA(1, 4),
    BGR(2, 3),
    BGRA(3, 4),
    RGBX(4, 4),
    BGRX(5, 4);

    companion object {
        fun fromValue(value: Int): WebPPixelFormat =
            entries.firstOrNull { it.value == value }
                ?: throw IllegalArgumentException("Unsupported WebP pixel format: $value")
    }
}

/** Basic header information extracted from a WebP bitstream. */
data class WebPFeatures(
    val width: Int,
    val height: Int,
    val hasAlpha: Boolean,
    val hasAnimation: Boolean,
    val format: WebPFormat,
) {
    val isLossless: Boolean get() = format == WebPFormat.LOSSLESS
}

/** A rectangle in pixels; used for decoder cropping. */
data class WebPRect(val x: Int, val y: Int, val width: Int, val height: Int)

/**
 * Decoded pixel data in [colorMode] layout, tightly packed with
 * `stride == width * colorMode.bytesPerPixel`.
 */
class WebPImage(
    val width: Int,
    val height: Int,
    val colorMode: WebPColorMode,
    val data: ByteArray,
) {
    init {
        require(width > 0 && height > 0) { "Invalid image dimensions: ${width}x$height" }
        val expected = width.toLong() * height.toLong() * colorMode.bytesPerPixel
        require(data.size.toLong() == expected) {
            "Expected ${expected} bytes for ${width}x$height $colorMode, got ${data.size}"
        }
    }

    /** Bytes per scanline (`width * bytesPerPixel`). */
    val stride: Int get() = width * colorMode.bytesPerPixel

    override fun equals(other: Any?): Boolean =
        other is WebPImage &&
            width == other.width &&
            height == other.height &&
            colorMode == other.colorMode &&
            data.contentEquals(other.data)

    override fun hashCode(): Int {
        var result = width
        result = 31 * result + height
        result = 31 * result + colorMode.hashCode()
        result = 31 * result + data.contentHashCode()
        return result
    }

    override fun toString(): String =
        "WebPImage(width=$width, height=$height, colorMode=$colorMode, bytes=${data.size})"
}

internal fun checkPixelBuffer(
    pixels: ByteArray,
    width: Int,
    height: Int,
    bytesPerPixel: Int,
) {
    require(width in 1..WEBP_MAX_DIMENSION) {
        "width must be in 1..$WEBP_MAX_DIMENSION, got $width"
    }
    require(height in 1..WEBP_MAX_DIMENSION) {
        "height must be in 1..$WEBP_MAX_DIMENSION, got $height"
    }
    val expected = width.toLong() * height.toLong() * bytesPerPixel
    require(pixels.size.toLong() == expected) {
        "Expected ${expected} bytes for ${width}x$height input, got ${pixels.size}"
    }
}
