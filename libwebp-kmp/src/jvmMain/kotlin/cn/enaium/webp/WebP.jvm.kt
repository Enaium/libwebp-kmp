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

actual object WebP {

    actual fun decoderVersion(): WebPVersion =
        WebPVersion.fromPacked(Jni.decoderVersion())

    actual fun encoderVersion(): WebPVersion =
        WebPVersion.fromPacked(Jni.encoderVersion())

    actual fun demuxVersion(): WebPVersion =
        WebPVersion.fromPacked(Jni.demuxVersion())

    actual fun muxVersion(): WebPVersion =
        WebPVersion.fromPacked(Jni.muxVersion())

    actual fun getInfo(data: ByteArray): WebPFeatures? {
        if (data.isEmpty()) return null
        val out = IntArray(5)
        if (Jni.getFeatures(data, out) != 0) return null
        return WebPFeatures(
            width = out[0],
            height = out[1],
            hasAlpha = out[2] != 0,
            hasAnimation = out[3] != 0,
            format = WebPFormat.fromValue(out[4]),
        )
    }

    actual fun decode(
        data: ByteArray,
        options: WebPDecoderOptions,
    ): WebPImage? {
        if (data.isEmpty()) return null
        val out = IntArray(3)
        val pixels = Jni.decode(data, options.toOptionArray(), out) ?: return null
        val width = out[0]
        val height = out[1]
        if (width <= 0 || height <= 0) return null
        return WebPImage(width, height, options.colorMode, pixels)
    }

    actual fun encode(
        pixels: ByteArray,
        width: Int,
        height: Int,
        config: WebPConfig,
        pixelFormat: WebPPixelFormat,
    ): ByteArray? {
        checkPixelBuffer(pixels, width, height, pixelFormat.bytesPerPixel)
        val outError = IntArray(1)
        return Jni.encode(
            pixels,
            width,
            height,
            pixelFormat.value,
            config.toOptionArray(),
            outError,
        )
    }

    actual fun validateConfig(config: WebPConfig): Boolean =
        Jni.validateConfig(config.toOptionArray())

    actual fun createAnimEncoder(
        width: Int,
        height: Int,
        options: WebPAnimEncoderOptions,
    ): WebPAnimEncoder? {
        if (width !in 1..WEBP_MAX_DIMENSION || height !in 1..WEBP_MAX_DIMENSION) return null
        val handle = Jni.animEncoderNew(width, height, options.toOptionArray())
        if (handle == 0L) return null
        return JvmWebPAnimEncoder(handle, width, height)
    }

    actual fun createAnimDecoder(
        data: ByteArray,
        options: WebPAnimDecoderOptions,
    ): WebPAnimDecoder? {
        if (data.isEmpty()) return null
        val handle = Jni.animDecoderNew(data, options.toOptionArray())
        if (handle == 0L) return null
        val out = IntArray(5)
        if (!Jni.animDecoderInfo(handle, out)) {
            Jni.animDecoderDelete(handle)
            return null
        }
        val info = WebPAnimInfo(
            canvasWidth = out[0],
            canvasHeight = out[1],
            loopCount = out[2],
            backgroundColor = out[3],
            frameCount = out[4],
        )
        return JvmWebPAnimDecoder(handle, info, options.colorMode)
    }

    actual fun createDemuxer(data: ByteArray): WebPDemuxer? {
        if (data.isEmpty()) return null
        val handle = Jni.demuxerNew(data)
        if (handle == 0L) return null
        val out = IntArray(6)
        if (!Jni.demuxerInfo(handle, out)) {
            Jni.demuxerDelete(handle)
            return null
        }
        val info = WebPContainerInfo(
            formatFlags = out[0],
            canvasWidth = out[1],
            canvasHeight = out[2],
            loopCount = out[3],
            backgroundColor = out[4],
            frameCount = out[5],
        )
        val frames = ArrayList<WebPFrameInfo>(info.frameCount.coerceAtLeast(0))
        val frameOut = IntArray(9)
        for (number in 1..info.frameCount) {
            if (!Jni.demuxerFrameInfo(handle, number, frameOut)) break
            frames += WebPFrameInfo(
                frameNumber = number,
                x = frameOut[0],
                y = frameOut[1],
                width = frameOut[2],
                height = frameOut[3],
                durationMs = frameOut[4],
                dispose = WebPAnimDispose.fromValue(frameOut[5]),
                blend = WebPAnimBlend.fromValue(frameOut[6]),
                hasAlpha = frameOut[7] != 0,
                complete = frameOut[8] != 0,
            )
        }
        return JvmWebPDemuxer(handle, info, frames)
    }
}

private class JvmWebPAnimEncoder(
    private var handle: Long,
    private val width: Int,
    private val height: Int,
) : WebPAnimEncoder {

    private fun openHandle(): Long {
        check(handle != 0L) { "WebPAnimEncoder is closed" }
        return handle
    }

    override fun addFrame(
        pixels: ByteArray,
        timestampMs: Int,
        config: WebPConfig?,
        pixelFormat: WebPPixelFormat,
    ): Boolean {
        checkPixelBuffer(pixels, width, height, pixelFormat.bytesPerPixel)
        return Jni.animEncoderAddFrame(
            openHandle(),
            pixels,
            width,
            height,
            pixelFormat.value,
            timestampMs,
            (config ?: WebPConfig()).toOptionArray(),
        )
    }

    override fun finish(endTimestampMs: Int): Boolean =
        Jni.animEncoderFinish(openHandle(), endTimestampMs)

    override fun assemble(): ByteArray? =
        Jni.animEncoderAssemble(openHandle())

    override fun setChunk(fourcc: String, data: ByteArray): Boolean {
        require(fourcc.length == 4) { "fourcc must be exactly 4 characters: '$fourcc'" }
        return Jni.animEncoderSetChunk(openHandle(), fourcc, data)
    }

    override fun error(): String? = Jni.animEncoderError(handle)

    override fun close() {
        val current = handle
        if (current != 0L) {
            Jni.animEncoderDelete(current)
            handle = 0L
        }
    }
}

private class JvmWebPAnimDecoder(
    private var handle: Long,
    override val info: WebPAnimInfo,
    override val colorMode: WebPColorMode,
) : WebPAnimDecoder {

    private fun openHandle(): Long {
        check(handle != 0L) { "WebPAnimDecoder is closed" }
        return handle
    }

    override fun hasMoreFrames(): Boolean =
        Jni.animDecoderHasMore(openHandle())

    override fun nextFrame(): WebPAnimationFrame? {
        val out = IntArray(2)
        val pixels = Jni.animDecoderNext(openHandle(), out) ?: return null
        return WebPAnimationFrame(out[0], pixels)
    }

    override fun reset() {
        Jni.animDecoderReset(openHandle())
    }

    override fun close() {
        val current = handle
        if (current != 0L) {
            Jni.animDecoderDelete(current)
            handle = 0L
        }
    }
}

private class JvmWebPDemuxer(
    private var handle: Long,
    override val info: WebPContainerInfo,
    override val frames: List<WebPFrameInfo>,
) : WebPDemuxer {

    private fun openHandle(): Long {
        check(handle != 0L) { "WebPDemuxer is closed" }
        return handle
    }

    override fun chunk(fourcc: String): ByteArray? {
        require(fourcc.length == 4) { "fourcc must be exactly 4 characters: '$fourcc'" }
        return Jni.demuxerChunk(openHandle(), fourcc)
    }

    override fun close() {
        val current = handle
        if (current != 0L) {
            Jni.demuxerDelete(current)
            handle = 0L
        }
    }
}
