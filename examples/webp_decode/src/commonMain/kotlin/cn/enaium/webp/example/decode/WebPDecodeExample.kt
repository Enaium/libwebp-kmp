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

package cn.enaium.webp.example.decode

import cn.enaium.webp.WebP
import cn.enaium.webp.WebPColorMode
import cn.enaium.webp.WebPDecoderOptions
import cn.enaium.webp.WebPFormat
import cn.enaium.webp.WebPRect

// 4x4 lossless WebP with varying alpha (generated from expectedRgba()).
private const val SAMPLE_WEBP_HEX =
    "5249464666000000574542505650384c5a0000002f03c000107f40906db3418ef290d7" +
        "20c8b6e9fd510e3982009271421c61c430465014498af3da370eb0851eace2205c8e81" +
        "fc7765130b05b0590095b96ddce3be12b7691e100082008810270e1ce95360c2829688" +
        "fe4739dd01"

private fun hexToBytes(hex: String): ByteArray {
    require(hex.length % 2 == 0)
    return ByteArray(hex.length / 2) { index ->
        hex.substring(index * 2, index * 2 + 2).toInt(16).toByte()
    }
}

private fun expectedRgba(): ByteArray {
    val rgba = ByteArray(4 * 4 * 4)
    for (y in 0 until 4) {
        for (x in 0 until 4) {
            val i = (y * 4 + x) * 4
            rgba[i] = (x * 85).toByte()
            rgba[i + 1] = (y * 85).toByte()
            rgba[i + 2] = ((x + y) * 40).toByte()
            rgba[i + 3] = when {
                x == 3 && y == 3 -> 128.toByte()
                x == 0 && y == 0 -> 255.toByte()
                else -> (200 + x * 10 + y * 5).toByte()
            }
        }
    }
    return rgba
}

private fun hex(bytes: ByteArray): String =
    bytes.joinToString("") { byte -> ((byte.toInt() and 0xFF) + 0x100).toString(16).substring(1) }

fun runDecodeExample(): String = buildString {
    val data = hexToBytes(SAMPLE_WEBP_HEX)
    appendLine("libwebp decoder ${WebP.decoderVersion()}, demux ${WebP.demuxVersion()}")

    val info = requireNotNull(WebP.getInfo(data)) { "WebP.getInfo failed" }
    appendLine(
        "info: ${info.width}x${info.height} alpha=${info.hasAlpha} " +
            "animation=${info.hasAnimation} format=${info.format}",
    )
    check(info.width == 4 && info.height == 4)
    check(info.hasAlpha && !info.hasAnimation)
    check(info.format == WebPFormat.LOSSLESS)

    val decoded = requireNotNull(WebP.decode(data)) { "WebP.decode failed" }
    appendLine(
        "decoded: ${decoded.width}x${decoded.height} ${decoded.colorMode} " +
            "stride=${decoded.stride} bytes=${decoded.data.size}",
    )
    check(decoded.data.contentEquals(expectedRgba())) { "decoded pixels do not match source" }
    appendLine("lossless RGBA round-trip: ok (first pixel #${hex(decoded.data.copyOfRange(0, 4))})")

    val cropped = requireNotNull(
        WebP.decode(data, WebPDecoderOptions(crop = WebPRect(1, 1, 2, 2))),
    ) { "crop decode failed" }
    appendLine("cropped: ${cropped.width}x${cropped.height} (${cropped.data.size} bytes)")
    check(cropped.width == 2 && cropped.height == 2)

    val scaled = requireNotNull(
        WebP.decode(data, WebPDecoderOptions(scaledWidth = 8, scaledHeight = 8)),
    ) { "scaled decode failed" }
    appendLine("scaled: ${scaled.width}x${scaled.height} (${scaled.data.size} bytes)")
    check(scaled.width == 8 && scaled.height == 8)

    val flipped = requireNotNull(WebP.decode(data, WebPDecoderOptions(flip = true))) {
        "flip decode failed"
    }
    val topRow = flipped.data.copyOfRange(0, 4 * 4)
    val expectedBottomRow = expectedRgba().copyOfRange(3 * 4 * 4, 4 * 4 * 4)
    check(topRow.contentEquals(expectedBottomRow)) { "flip did not move the bottom row to the top" }
    appendLine("flip: bottom row became top row: ok")

    val bgra = requireNotNull(
        WebP.decode(data, WebPDecoderOptions(colorMode = WebPColorMode.BGRA)),
    ) { "BGRA decode failed" }
    check(bgra.data.size == 4 * 4 * 4)
    check(bgra.data[0] == decoded.data[2] && bgra.data[2] == decoded.data[0])
    appendLine("BGRA output: channel swap verified")

    appendLine("decode example OK")
}
