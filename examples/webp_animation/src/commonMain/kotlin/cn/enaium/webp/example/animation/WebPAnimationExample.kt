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

package cn.enaium.webp.example.animation

import cn.enaium.webp.WebP
import cn.enaium.webp.WebPAnimDecoderOptions
import cn.enaium.webp.WebPAnimEncoderOptions
import cn.enaium.webp.WebPColorMode
import cn.enaium.webp.WebPConfig
import cn.enaium.webp.WebPFormat

private const val CANVAS = 32
private const val FRAME_COUNT = 6
private const val FRAME_DURATION_MS = 80

private fun createFrame(index: Int): ByteArray {
    val rgba = ByteArray(CANVAS * CANVAS * 4)
    val blockX = index * 4
    val blockY = index * 3
    for (y in 0 until CANVAS) {
        for (x in 0 until CANVAS) {
            val i = (y * CANVAS + x) * 4
            if (x in blockX until (blockX + 8) && y in blockY until (blockY + 8)) {
                rgba[i] = 255.toByte()
                rgba[i + 1] = (index * 40).toByte()
                rgba[i + 2] = 80.toByte()
                rgba[i + 3] = 255.toByte()
            }
        }
    }
    return rgba
}

fun runAnimationExample(): String = buildString {
    val frames = List(FRAME_COUNT) { createFrame(it) }
    val xmp = "<x:xmpmeta>libwebp-kmp animation example</x:xmpmeta>".encodeToByteArray()
    val frameConfig = WebPConfig(lossless = true, quality = 100f, method = 4, exact = true)

    appendLine("libwebp mux ${WebP.muxVersion()}, demux ${WebP.demuxVersion()}")

    val encoded = WebP.createAnimEncoder(
        CANVAS,
        CANVAS,
        WebPAnimEncoderOptions(
            loopCount = 0,
            minimizeSize = false,
            allowMixed = false,
        ),
    )?.use { encoder ->
        check(encoder.setChunk("XMP ", xmp)) { "setChunk failed: ${encoder.error()}" }
        frames.forEachIndexed { index, frame ->
            check(encoder.addFrame(frame, index * FRAME_DURATION_MS, frameConfig)) {
                "addFrame($index) failed: ${encoder.error()}"
            }
        }
        check(encoder.finish(FRAME_COUNT * FRAME_DURATION_MS)) {
            "finish failed: ${encoder.error()}"
        }
        encoder.assemble() ?: error("assemble failed: ${encoder.error()}")
    } ?: error("WebP.createAnimEncoder failed")
    appendLine("assembled animation: ${encoded.size} bytes")

    val info = requireNotNull(WebP.getInfo(encoded)) { "getInfo on animation failed" }
    check(info.width == CANVAS && info.height == CANVAS && info.hasAnimation)
    appendLine(
        "bitstream: ${info.width}x${info.height} animation=${info.hasAnimation} " +
            "format=${info.format}",
    )
    check(info.format == WebPFormat.UNDEFINED || info.format == WebPFormat.LOSSLESS)

    WebP.createDemuxer(encoded)?.use { demuxer ->
        val container = demuxer.info
        check(container.frameCount == FRAME_COUNT)
        check(container.canvasWidth == CANVAS && container.canvasHeight == CANVAS)
        check(container.loopCount == 0)
        check(container.hasAnimation && container.hasXmp && container.hasAlpha)
        val metadata = demuxer.metadata()
        check(metadata.xmp != null && metadata.xmp.contentEquals(xmp)) {
            "XMP chunk did not survive mux/demux"
        }
        check(metadata.exif == null && metadata.iccProfile == null)
        appendLine(
            "container: canvas=${container.canvasWidth}x${container.canvasHeight} " +
                "frames=${container.frameCount} loop=${container.loopCount} " +
                "flags=0x${container.formatFlags.toString(16)} xmp=${metadata.xmp?.size}B",
        )
        for (frame in demuxer.frames) {
            appendLine(
                "  frame ${frame.frameNumber}: ${frame.width}x${frame.height}@(${frame.x},${frame.y}) " +
                    "duration=${frame.durationMs}ms dispose=${frame.dispose} blend=${frame.blend}",
            )
            check(frame.durationMs == FRAME_DURATION_MS)
        }
    } ?: error("WebP.createDemuxer failed")

    WebP.createAnimDecoder(
        encoded,
        WebPAnimDecoderOptions(colorMode = WebPColorMode.RGBA, useThreads = false),
    )?.use { decoder ->
        val animInfo = decoder.info
        check(animInfo.frameCount == FRAME_COUNT)
        check(animInfo.canvasWidth == CANVAS && animInfo.canvasHeight == CANVAS)
        val pixels = CANVAS * CANVAS * 4
        val timestamps = mutableListOf<Int>()
        var firstFrame: ByteArray? = null
        while (decoder.hasMoreFrames()) {
            val frame = decoder.nextFrame() ?: break
            check(frame.data.size == pixels)
            timestamps += frame.timestampMs
            if (firstFrame == null) firstFrame = frame.data
        }
        check(timestamps == List(FRAME_COUNT) { (it + 1) * FRAME_DURATION_MS })
        check(firstFrame != null && firstFrame.contentEquals(frames[0])) {
            "first decoded frame does not match the source frame"
        }
        appendLine(
            "decoded ${timestamps.size} frames, end timestamps=${timestamps.last()}ms, " +
                "first frame matches source: ok",
        )
        decoder.reset()
        val restarted = decoder.nextFrame() ?: error("decoder produced no frame after reset")
        check(restarted.timestampMs == FRAME_DURATION_MS && restarted.data.contentEquals(frames[0]))
        appendLine("decoder reset: ok")
    } ?: error("WebP.createAnimDecoder failed")

    appendLine("animation example OK")
}
