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

/** Image characteristic hint for libwebp's encoder (`WebPImageHint`). */
enum class WebPImageHint(val value: Int) {
    DEFAULT(0),
    PICTURE(1),
    PHOTO(2),
    GRAPH(3),
}

/**
 * Encoder configuration mirroring libwebp's `WebPConfig`.
 *
 * Defaults match `WebPConfigInit()` (lossy preset, quality 75, method 4).
 * See the libwebp `encode.h` documentation for the exact meaning and valid
 * ranges of each field.
 */
data class WebPConfig(
    val lossless: Boolean = false,
    val quality: Float = 75f,
    val method: Int = 4,
    val imageHint: WebPImageHint = WebPImageHint.DEFAULT,
    val targetSize: Int = 0,
    val targetPSNR: Float = 0f,
    val segments: Int = 4,
    val snsStrength: Int = 50,
    val filterStrength: Int = 60,
    val filterSharpness: Int = 0,
    val filterType: Int = 1,
    val autofilter: Boolean = false,
    val alphaCompression: Boolean = true,
    val alphaFiltering: Int = 1,
    val alphaQuality: Int = 100,
    val pass: Int = 1,
    val showCompressed: Boolean = false,
    val preprocessing: Int = 0,
    val partitions: Int = 0,
    val partitionLimit: Int = 0,
    val emulateJpegSize: Boolean = false,
    val threadLevel: Boolean = false,
    val lowMemory: Boolean = false,
    val nearLossless: Int = 100,
    val exact: Boolean = false,
    val useDeltaPalette: Int = 0,
    val useSharpYuv: Boolean = false,
    val qmin: Int = 0,
    val qmax: Int = 100,
)

/**
 * Advanced decoder options mirroring libwebp's `WebPDecoderOptions`.
 *
 * Cropping is enabled when [crop] is non-null; scaling is enabled when
 * [scaledWidth] or [scaledHeight] is non-zero (one zero dimension is derived
 * from the other, preserving aspect ratio; negative values are rejected by
 * libwebp and make decoding return null).
 */
data class WebPDecoderOptions(
    val colorMode: WebPColorMode = WebPColorMode.RGBA,
    val bypassFiltering: Boolean = false,
    val noFancyUpsampling: Boolean = false,
    val crop: WebPRect? = null,
    val scaledWidth: Int = 0,
    val scaledHeight: Int = 0,
    val useThreads: Boolean = false,
    val ditheringStrength: Int = 0,
    val flip: Boolean = false,
    val alphaDitheringStrength: Int = 0,
)

/**
 * Options for [WebP.createAnimEncoder], mirroring libwebp's
 * `WebPAnimEncoderOptions`.
 *
 * [backgroundColor] uses libwebp's packed layout: bits 0..7 alpha, 8..15 red,
 * 16..23 green, 24..31 blue. The default is opaque white (`-1`).
 */
data class WebPAnimEncoderOptions(
    val backgroundColor: Int = -1,
    val loopCount: Int = 0,
    val minimizeSize: Boolean = false,
    val kmin: Int = 0,
    val kmax: Int = 0,
    val allowMixed: Boolean = false,
    val verbose: Boolean = false,
)

/**
 * Options for [WebP.createAnimDecoder].
 *
 * libwebp supports only [WebPColorMode.RGBA], [WebPColorMode.BGRA],
 * [WebPColorMode.RGB_PREMULTIPLIED] and [WebPColorMode.BGR_PREMULTIPLIED] for
 * animation decoding.
 */
data class WebPAnimDecoderOptions(
    val colorMode: WebPColorMode = WebPColorMode.RGBA,
    val useThreads: Boolean = false,
)

// =========================================================================
// Option array layout shared with bridge/webp_kmp_bridge.h
// =========================================================================

internal const val DECODE_OPTION_COUNT = 16

internal fun WebPDecoderOptions.toOptionArray(): IntArray = IntArray(DECODE_OPTION_COUNT).also { o ->
    o[0] = colorMode.value
    o[1] = if (bypassFiltering) 1 else 0
    o[2] = if (noFancyUpsampling) 1 else 0
    val cropRect = crop
    if (cropRect != null) {
        o[3] = 1
        o[4] = cropRect.x
        o[5] = cropRect.y
        o[6] = cropRect.width
        o[7] = cropRect.height
    } else {
        o[3] = 0
        o[4] = 0
        o[5] = 0
        o[6] = 0
        o[7] = 0
    }
    if (scaledWidth != 0 || scaledHeight != 0) {
        o[8] = 1
        o[9] = scaledWidth
        o[10] = scaledHeight
    } else {
        o[8] = 0
        o[9] = 0
        o[10] = 0
    }
    o[11] = if (useThreads) 1 else 0
    o[12] = ditheringStrength
    o[13] = if (flip) 1 else 0
    o[14] = alphaDitheringStrength
    o[15] = 0
}

internal const val CONFIG_OPTION_COUNT = 29

internal fun WebPConfig.toOptionArray(): IntArray = IntArray(CONFIG_OPTION_COUNT).also { o ->
    o[0] = if (lossless) 1 else 0
    o[1] = quality.toRawBits()
    o[2] = method
    o[3] = imageHint.value
    o[4] = targetSize
    o[5] = targetPSNR.toRawBits()
    o[6] = segments
    o[7] = snsStrength
    o[8] = filterStrength
    o[9] = filterSharpness
    o[10] = filterType
    o[11] = if (autofilter) 1 else 0
    o[12] = if (alphaCompression) 1 else 0
    o[13] = alphaFiltering
    o[14] = alphaQuality
    o[15] = pass
    o[16] = if (showCompressed) 1 else 0
    o[17] = preprocessing
    o[18] = partitions
    o[19] = partitionLimit
    o[20] = if (emulateJpegSize) 1 else 0
    o[21] = if (threadLevel) 1 else 0
    o[22] = if (lowMemory) 1 else 0
    o[23] = nearLossless
    o[24] = if (exact) 1 else 0
    o[25] = useDeltaPalette
    o[26] = if (useSharpYuv) 1 else 0
    o[27] = qmin
    o[28] = qmax
}

internal const val ANIM_ENCODER_OPTION_COUNT = 7

internal fun WebPAnimEncoderOptions.toOptionArray(): IntArray =
    IntArray(ANIM_ENCODER_OPTION_COUNT).also { o ->
        o[0] = backgroundColor
        o[1] = loopCount
        o[2] = if (minimizeSize) 1 else 0
        o[3] = kmin
        o[4] = kmax
        o[5] = if (allowMixed) 1 else 0
        o[6] = if (verbose) 1 else 0
    }

internal const val ANIM_DECODER_OPTION_COUNT = 2

internal fun WebPAnimDecoderOptions.toOptionArray(): IntArray =
    IntArray(ANIM_DECODER_OPTION_COUNT).also { o ->
        o[0] = colorMode.value
        o[1] = if (useThreads) 1 else 0
    }
