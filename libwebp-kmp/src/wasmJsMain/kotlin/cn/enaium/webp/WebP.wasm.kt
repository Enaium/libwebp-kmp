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

@file:OptIn(kotlin.js.ExperimentalJsExport::class, kotlin.ExperimentalStdlibApi::class)

package cn.enaium.webp

import org.khronos.webgl.Int8Array
import org.khronos.webgl.toByteArray
import org.khronos.webgl.toInt32Array
import org.khronos.webgl.toInt8Array

private fun r32(index: Int): Int = webpKmpResultI32Get(index)

private fun resultBytes(): ByteArray = webpKmpResultBytesGet().toByteArray()

actual object WebP {

    actual fun decoderVersion(): WebPVersion =
        WebPVersion.fromPacked(webp_kmp_decoder_version())

    actual fun encoderVersion(): WebPVersion =
        WebPVersion.fromPacked(webp_kmp_encoder_version())

    actual fun demuxVersion(): WebPVersion =
        WebPVersion.fromPacked(webp_kmp_demux_version())

    actual fun muxVersion(): WebPVersion =
        WebPVersion.fromPacked(webp_kmp_mux_version())

    actual fun getInfo(data: ByteArray): WebPFeatures? {
        if (data.isEmpty()) return null
        if (webp_kmp_get_features(data.toInt8Array()) != 0) return null
        return WebPFeatures(
            width = r32(0),
            height = r32(1),
            hasAlpha = r32(2) != 0,
            hasAnimation = r32(3) != 0,
            format = WebPFormat.fromValue(r32(4)),
        )
    }

    actual fun decode(
        data: ByteArray,
        options: WebPDecoderOptions,
    ): WebPImage? {
        if (data.isEmpty()) return null
        val out = webp_kmp_decode(data.toInt8Array(), options.toOptionArray().toInt32Array())
        if (out == 0) return null
        val width = r32(0)
        val height = r32(1)
        if (width <= 0 || height <= 0) return null
        return WebPImage(width, height, options.colorMode, resultBytes())
    }

    actual fun encode(
        pixels: ByteArray,
        width: Int,
        height: Int,
        config: WebPConfig,
        pixelFormat: WebPPixelFormat,
    ): ByteArray? {
        checkPixelBuffer(pixels, width, height, pixelFormat.bytesPerPixel)
        val ok = webp_kmp_encode(
            pixels.toInt8Array(),
            width,
            height,
            pixelFormat.value,
            config.toOptionArray().toInt32Array(),
        )
        return if (ok != 0) resultBytes() else null
    }

    actual fun validateConfig(config: WebPConfig): Boolean =
        webp_kmp_validate_config(config.toOptionArray().toInt32Array()) != 0

    actual fun createAnimEncoder(
        width: Int,
        height: Int,
        options: WebPAnimEncoderOptions,
    ): WebPAnimEncoder? {
        if (width !in 1..WEBP_MAX_DIMENSION || height !in 1..WEBP_MAX_DIMENSION) return null
        val handle = webp_kmp_anim_encoder_new(
            width,
            height,
            options.toOptionArray().toInt32Array(),
        )
        if (handle == 0) return null
        return WasmWebPAnimEncoder(handle, width, height)
    }

    actual fun createAnimDecoder(
        data: ByteArray,
        options: WebPAnimDecoderOptions,
    ): WebPAnimDecoder? {
        if (data.isEmpty()) return null
        val handle = webp_kmp_anim_decoder_new(
            data.toInt8Array(),
            options.toOptionArray().toInt32Array(),
        )
        if (handle == 0) return null
        if (webp_kmp_anim_decoder_info(handle) == 0) {
            webp_kmp_anim_decoder_delete(handle)
            return null
        }
        val info = WebPAnimInfo(
            canvasWidth = r32(0),
            canvasHeight = r32(1),
            loopCount = r32(2),
            backgroundColor = r32(3),
            frameCount = r32(4),
        )
        return WasmWebPAnimDecoder(handle, info, options.colorMode)
    }

    actual fun createDemuxer(data: ByteArray): WebPDemuxer? {
        if (data.isEmpty()) return null
        val handle = webp_kmp_demuxer_new(data.toInt8Array())
        if (handle == 0) return null
        if (webp_kmp_demuxer_info(handle) == 0) {
            webp_kmp_demuxer_delete(handle)
            return null
        }
        val info = WebPContainerInfo(
            formatFlags = r32(0),
            canvasWidth = r32(1),
            canvasHeight = r32(2),
            loopCount = r32(3),
            backgroundColor = r32(4),
            frameCount = r32(5),
        )
        val frames = ArrayList<WebPFrameInfo>(info.frameCount.coerceAtLeast(0))
        for (number in 1..info.frameCount) {
            if (webp_kmp_demuxer_frame_info(handle, number) == 0) break
            frames += WebPFrameInfo(
                frameNumber = number,
                x = r32(0),
                y = r32(1),
                width = r32(2),
                height = r32(3),
                durationMs = r32(4),
                dispose = WebPAnimDispose.fromValue(r32(5)),
                blend = WebPAnimBlend.fromValue(r32(6)),
                hasAlpha = r32(7) != 0,
                complete = r32(8) != 0,
            )
        }
        return WasmWebPDemuxer(handle, info, frames)
    }
}

private class WasmWebPAnimEncoder(
    private var handle: Int,
    private val width: Int,
    private val height: Int,
) : WebPAnimEncoder {

    private fun openHandle(): Int {
        check(handle != 0) { "WebPAnimEncoder is closed" }
        return handle
    }

    override fun addFrame(
        pixels: ByteArray,
        timestampMs: Int,
        config: WebPConfig?,
        pixelFormat: WebPPixelFormat,
    ): Boolean {
        checkPixelBuffer(pixels, width, height, pixelFormat.bytesPerPixel)
        val result = webp_kmp_anim_encoder_add_frame(
            openHandle(),
            pixels.toInt8Array(),
            width,
            height,
            pixelFormat.value,
            timestampMs,
            (config ?: WebPConfig()).toOptionArray().toInt32Array(),
        )
        return result != 0
    }

    override fun finish(endTimestampMs: Int): Boolean =
        webp_kmp_anim_encoder_finish(openHandle(), endTimestampMs) != 0

    override fun assemble(): ByteArray? {
        val ok = webp_kmp_anim_encoder_assemble(openHandle())
        return if (ok != 0) resultBytes() else null
    }

    override fun setChunk(fourcc: String, data: ByteArray): Boolean {
        require(fourcc.length == 4) { "fourcc must be exactly 4 characters: '$fourcc'" }
        val result = webp_kmp_anim_encoder_set_chunk(
            openHandle(),
            fourcc,
            data.toInt8Array(),
        )
        return result != 0
    }

    override fun error(): String? = webp_kmp_anim_encoder_error(handle)

    override fun close() {
        val current = handle
        if (current != 0) {
            webp_kmp_anim_encoder_delete(current)
            handle = 0
        }
    }
}

private class WasmWebPAnimDecoder(
    private var handle: Int,
    override val info: WebPAnimInfo,
    override val colorMode: WebPColorMode,
) : WebPAnimDecoder {

    private fun openHandle(): Int {
        check(handle != 0) { "WebPAnimDecoder is closed" }
        return handle
    }

    override fun hasMoreFrames(): Boolean =
        webp_kmp_anim_decoder_has_more(openHandle()) != 0

    override fun nextFrame(): WebPAnimationFrame? {
        if (webp_kmp_anim_decoder_next(openHandle()) == 0) return null
        return WebPAnimationFrame(r32(0), resultBytes())
    }

    override fun reset() {
        webp_kmp_anim_decoder_reset(openHandle())
    }

    override fun close() {
        val current = handle
        if (current != 0) {
            webp_kmp_anim_decoder_delete(current)
            handle = 0
        }
    }
}

private class WasmWebPDemuxer(
    private var handle: Int,
    override val info: WebPContainerInfo,
    override val frames: List<WebPFrameInfo>,
) : WebPDemuxer {

    private fun openHandle(): Int {
        check(handle != 0) { "WebPDemuxer is closed" }
        return handle
    }

    override fun chunk(fourcc: String): ByteArray? {
        require(fourcc.length == 4) { "fourcc must be exactly 4 characters: '$fourcc'" }
        if (webp_kmp_demuxer_chunk(openHandle(), fourcc) == 0) return null
        return resultBytes()
    }

    override fun close() {
        val current = handle
        if (current != 0) {
            webp_kmp_demuxer_delete(current)
            handle = 0
        }
    }
}
