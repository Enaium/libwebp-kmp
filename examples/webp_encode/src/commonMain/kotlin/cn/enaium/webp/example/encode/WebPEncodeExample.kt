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

package cn.enaium.webp.example.encode

import cn.enaium.webp.WebP
import cn.enaium.webp.WebPConfig
import cn.enaium.webp.WebPFormat
import cn.enaium.webp.WebPPixelFormat
import kotlin.math.log10
import kotlin.math.sqrt

private fun createImage(width: Int, height: Int): ByteArray {
    val rgba = ByteArray(width * height * 4)
    val cx = width / 2.0
    val cy = height / 2.0
    val radius = minOf(width, height) / 3.0
    var i = 0
    for (y in 0 until height) {
        for (x in 0 until width) {
            val dx = x - cx
            val dy = y - cy
            val inside = dx * dx + dy * dy <= radius * radius
            rgba[i++] = ((x * 255) / (width - 1)).toByte()
            rgba[i++] = ((y * 255) / (height - 1)).toByte()
            rgba[i++] = ((x * 3 + y * 5) and 0xFF).toByte()
            rgba[i++] = if (inside) 255.toByte() else 128.toByte()
        }
    }
    return rgba
}

private fun toBgra(rgba: ByteArray): ByteArray {
    val out = ByteArray(rgba.size)
    var i = 0
    while (i < rgba.size) {
        out[i] = rgba[i + 2]
        out[i + 1] = rgba[i + 1]
        out[i + 2] = rgba[i]
        out[i + 3] = rgba[i + 3]
        i += 4
    }
    return out
}

private fun toRgb(rgba: ByteArray): ByteArray {
    val out = ByteArray(rgba.size / 4 * 3)
    var src = 0
    var dst = 0
    while (src < rgba.size) {
        out[dst++] = rgba[src]
        out[dst++] = rgba[src + 1]
        out[dst++] = rgba[src + 2]
        src += 4
    }
    return out
}

private fun meanAbsErrorRgb(a: ByteArray, b: ByteArray): Double {
    var sum = 0L
    var count = 0L
    for (i in a.indices step 4) {
        for (c in 0 until 3) {
            sum += kotlin.math.abs(a[i + c].toInt() - b[i + c].toInt())
            count++
        }
    }
    return sum.toDouble() / count
}

private fun psnrRgb(a: ByteArray, b: ByteArray): Double {
    var sumSquares = 0.0
    var count = 0L
    for (i in a.indices step 4) {
        for (c in 0 until 3) {
            val d = a[i + c].toDouble() - b[i + c].toDouble()
            sumSquares += d * d
            count++
        }
    }
    val mse = sumSquares / count
    if (mse == 0.0) return Double.POSITIVE_INFINITY
    return 10.0 * log10((255.0 * 255.0) / mse)
}

private fun formatPsnr(value: Double): String =
    if (value.isInfinite()) "inf" else (kotlin.math.round(value * 100) / 100).toString()

fun runEncodeExample(): String = buildString {
    val width = 64
    val height = 48
    val rgba = createImage(width, height)
    appendLine("libwebp encoder ${WebP.encoderVersion()} (decoder ${WebP.decoderVersion()})")

    // Lossy encoding with the default WebPConfig fields (quality 75, method 4).
    val lossyConfig = WebPConfig(quality = 80f, method = 4)
    check(WebP.validateConfig(lossyConfig))
    val lossy = requireNotNull(WebP.encode(rgba, width, height, lossyConfig)) {
        "lossy encode failed"
    }
    val lossyInfo = requireNotNull(WebP.getInfo(lossy))
    check(lossyInfo.width == width && lossyInfo.height == height)
    check(lossyInfo.format == WebPFormat.LOSSY)
    val lossyDecoded = requireNotNull(WebP.decode(lossy)) { "lossy decode failed" }
    val lossyMae = meanAbsErrorRgb(rgba, lossyDecoded.data)
    val lossyPsnr = psnrRgb(rgba, lossyDecoded.data)
    appendLine(
        "lossy q=80 method=4: ${lossy.size} bytes, " +
            "MAE=${(kotlin.math.round(lossyMae * 100) / 100)}, PSNR=${formatPsnr(lossyPsnr)} dB",
    )
    check(lossyMae < 25.0) { "lossy error too high: $lossyMae" }

    // Lossless encoding (exact=true keeps RGB values of transparent pixels).
    val losslessConfig = WebPConfig(lossless = true, quality = 100f, method = 6, exact = true)
    val lossless = requireNotNull(WebP.encode(rgba, width, height, losslessConfig)) {
        "lossless encode failed"
    }
    val losslessInfo = requireNotNull(WebP.getInfo(lossless))
    check(losslessInfo.format == WebPFormat.LOSSLESS && losslessInfo.isLossless)
    check(losslessInfo.hasAlpha)
    val losslessDecoded = requireNotNull(WebP.decode(lossless))
    check(losslessDecoded.data.contentEquals(rgba)) { "lossless round-trip mismatch" }
    appendLine("lossless q=100 method=6 exact: ${lossless.size} bytes, exact round-trip ok")

    // Near-lossless lossless encoding.
    val nearConfig = WebPConfig(lossless = true, quality = 90f, method = 4, nearLossless = 60)
    val near = requireNotNull(WebP.encode(rgba, width, height, nearConfig)) {
        "near-lossless encode failed"
    }
    val nearDecoded = requireNotNull(WebP.decode(near))
    appendLine(
        "near-lossless=60: ${near.size} bytes, " +
            "PSNR=${formatPsnr(psnrRgb(rgba, nearDecoded.data))} dB",
    )

    // Alternative input layouts.
    val bgra = toBgra(rgba)
    val exactConfig = WebPConfig(lossless = true, quality = 100f, exact = true)
    val bgraEncoded = requireNotNull(
        WebP.encode(bgra, width, height, exactConfig, WebPPixelFormat.BGRA),
    ) { "BGRA encode failed" }
    val bgraDecoded = requireNotNull(WebP.decode(bgraEncoded))
    check(bgraDecoded.data.contentEquals(rgba)) { "BGRA input round-trip mismatch" }
    appendLine("BGRA input lossless: ${bgraEncoded.size} bytes, round-trip ok")

    val rgb = toRgb(rgba)
    val rgbEncoded = requireNotNull(
        WebP.encode(rgb, width, height, WebPConfig(quality = 90f), WebPPixelFormat.RGB),
    ) { "RGB encode failed" }
    val rgbInfo = requireNotNull(WebP.getInfo(rgbEncoded))
    check(rgbInfo.width == width && rgbInfo.height == height && !rgbInfo.hasAlpha)
    appendLine("RGB input lossy q=90: ${rgbEncoded.size} bytes, alpha=false")

    // Invalid configurations are rejected before encoding.
    check(!WebP.validateConfig(WebPConfig(quality = 123f)))
    check(WebP.encode(rgba, width, height, WebPConfig(quality = 123f)) == null)
    appendLine("invalid config rejected: ok")

    appendLine("encode example OK")
}
