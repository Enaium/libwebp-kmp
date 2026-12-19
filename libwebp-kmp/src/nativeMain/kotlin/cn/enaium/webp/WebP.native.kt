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

@file:OptIn(ExperimentalForeignApi::class)

package cn.enaium.webp

import kotlinx.cinterop.*
import platform.posix.memcpy
import webp.*

private fun copyBytes(ptr: CPointer<UByteVar>?, length: Int): ByteArray? {
    if (ptr == null) return null
    if (length <= 0) return ByteArray(0)
    val result = ByteArray(length)
    result.usePinned { pinned ->
        memcpy(pinned.addressOf(0), ptr, length.convert())
    }
    return result
}

private fun copyBytesAndFree(ptr: CPointer<UByteVar>?, length: Int): ByteArray? {
    if (ptr == null) return null
    val result = copyBytes(ptr, length)
    webp_kmp_free(ptr)
    return result
}

private inline fun <T> ByteArray.pinBytesOrNull(
    block: (CPointer<UByteVar>?) -> T,
): T {
    if (isEmpty()) return block(null)
    return usePinned { pinned -> block(pinned.addressOf(0).reinterpret()) }
}

private fun <T> pinFourcc(fourcc: String, block: (CPointer<ByteVar>) -> T): T {
    require(fourcc.length == 4) { "fourcc must be exactly 4 characters: '$fourcc'" }
    val bytes = ByteArray(4) { index -> fourcc[index].code.toByte() }
    return bytes.usePinned { pinned -> block(pinned.addressOf(0)) }
}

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
        return memScoped {
            val width = alloc<IntVar>()
            val height = alloc<IntVar>()
            val hasAlpha = alloc<IntVar>()
            val hasAnimation = alloc<IntVar>()
            val format = alloc<IntVar>()
            val status = data.usePinned { pinned ->
                webp_kmp_get_features(
                    pinned.addressOf(0).reinterpret(),
                    data.size.convert(),
                    width.ptr,
                    height.ptr,
                    hasAlpha.ptr,
                    hasAnimation.ptr,
                    format.ptr,
                )
            }
            if (status != 0) {
                null
            } else {
                WebPFeatures(
                    width = width.value,
                    height = height.value,
                    hasAlpha = hasAlpha.value != 0,
                    hasAnimation = hasAnimation.value != 0,
                    format = WebPFormat.fromValue(format.value),
                )
            }
        }
    }

    actual fun decode(
        data: ByteArray,
        options: WebPDecoderOptions,
    ): WebPImage? {
        if (data.isEmpty()) return null
        val optionArray = options.toOptionArray()
        return memScoped {
            val width = alloc<IntVar>()
            val height = alloc<IntVar>()
            val size = alloc<ULongVar>()
            val result = data.usePinned { dataPinned ->
                optionArray.usePinned { optionsPinned ->
                    webp_kmp_decode(
                        dataPinned.addressOf(0).reinterpret(),
                        data.size.convert(),
                        optionsPinned.addressOf(0),
                        width.ptr,
                        height.ptr,
                        size.ptr,
                    )
                }
            }
            val bytes = copyBytesAndFree(result, size.value.toInt())
            if (bytes == null || width.value <= 0 || height.value <= 0) {
                null
            } else {
                WebPImage(width.value, height.value, options.colorMode, bytes)
            }
        }
    }

    actual fun encode(
        pixels: ByteArray,
        width: Int,
        height: Int,
        config: WebPConfig,
        pixelFormat: WebPPixelFormat,
    ): ByteArray? {
        checkPixelBuffer(pixels, width, height, pixelFormat.bytesPerPixel)
        val optionArray = config.toOptionArray()
        return memScoped {
            val size = alloc<ULongVar>()
            val error = alloc<IntVar>()
            val result = pixels.usePinned { pixelsPinned ->
                optionArray.usePinned { optionsPinned ->
                    webp_kmp_encode(
                        pixelsPinned.addressOf(0).reinterpret(),
                        pixels.size.convert(),
                        width,
                        height,
                        pixelFormat.value,
                        optionsPinned.addressOf(0),
                        size.ptr,
                        error.ptr,
                    )
                }
            }
            copyBytesAndFree(result, size.value.toInt())
        }
    }

    actual fun validateConfig(config: WebPConfig): Boolean {
        val optionArray = config.toOptionArray()
        return optionArray.usePinned { ptr ->
            webp_kmp_validate_config(ptr.addressOf(0))
        } != 0
    }

    actual fun createAnimEncoder(
        width: Int,
        height: Int,
        options: WebPAnimEncoderOptions,
    ): WebPAnimEncoder? {
        if (width !in 1..WEBP_MAX_DIMENSION || height !in 1..WEBP_MAX_DIMENSION) return null
        val optionArray = options.toOptionArray()
        val handle = optionArray.usePinned { ptr ->
            webp_kmp_anim_encoder_new(width, height, ptr.addressOf(0))
        }
        if (handle == 0L) return null
        return NativeWebPAnimEncoder(handle, width, height)
    }

    actual fun createAnimDecoder(
        data: ByteArray,
        options: WebPAnimDecoderOptions,
    ): WebPAnimDecoder? {
        if (data.isEmpty()) return null
        val optionArray = options.toOptionArray()
        val handle = data.usePinned { dataPinned ->
            optionArray.usePinned { optionsPinned ->
                webp_kmp_anim_decoder_new(
                    dataPinned.addressOf(0).reinterpret(),
                    data.size.convert(),
                    optionsPinned.addressOf(0),
                )
            }
        }
        if (handle == 0L) return null

        val info = memScoped {
            val canvasWidth = alloc<IntVar>()
            val canvasHeight = alloc<IntVar>()
            val loopCount = alloc<IntVar>()
            val backgroundColor = alloc<IntVar>()
            val frameCount = alloc<IntVar>()
            if (webp_kmp_anim_decoder_get_info(
                    handle,
                    canvasWidth.ptr,
                    canvasHeight.ptr,
                    loopCount.ptr,
                    backgroundColor.ptr,
                    frameCount.ptr,
                ) == 0
            ) {
                null
            } else {
                WebPAnimInfo(
                    canvasWidth = canvasWidth.value,
                    canvasHeight = canvasHeight.value,
                    loopCount = loopCount.value,
                    backgroundColor = backgroundColor.value,
                    frameCount = frameCount.value,
                )
            }
        }
        if (info == null) {
            webp_kmp_anim_decoder_delete(handle)
            return null
        }
        return NativeWebPAnimDecoder(handle, info, options.colorMode)
    }

    actual fun createDemuxer(data: ByteArray): WebPDemuxer? {
        if (data.isEmpty()) return null
        val handle = data.usePinned { pinned ->
            webp_kmp_demuxer_new(
                pinned.addressOf(0).reinterpret(),
                data.size.convert(),
            )
        }
        if (handle == 0L) return null

        val info = memScoped {
            val formatFlags = alloc<IntVar>()
            val canvasWidth = alloc<IntVar>()
            val canvasHeight = alloc<IntVar>()
            val loopCount = alloc<IntVar>()
            val backgroundColor = alloc<IntVar>()
            val frameCount = alloc<IntVar>()
            if (webp_kmp_demuxer_info(
                    handle,
                    formatFlags.ptr,
                    canvasWidth.ptr,
                    canvasHeight.ptr,
                    loopCount.ptr,
                    backgroundColor.ptr,
                    frameCount.ptr,
                ) == 0
            ) {
                null
            } else {
                WebPContainerInfo(
                    formatFlags = formatFlags.value,
                    canvasWidth = canvasWidth.value,
                    canvasHeight = canvasHeight.value,
                    loopCount = loopCount.value,
                    backgroundColor = backgroundColor.value,
                    frameCount = frameCount.value,
                )
            }
        }
        if (info == null) {
            webp_kmp_demuxer_delete(handle)
            return null
        }

        val frames = ArrayList<WebPFrameInfo>(info.frameCount.coerceAtLeast(0))
        memScoped {
            val x = alloc<IntVar>()
            val y = alloc<IntVar>()
            val width = alloc<IntVar>()
            val height = alloc<IntVar>()
            val durationMs = alloc<IntVar>()
            val dispose = alloc<IntVar>()
            val blend = alloc<IntVar>()
            val hasAlpha = alloc<IntVar>()
            val complete = alloc<IntVar>()
            for (number in 1..info.frameCount) {
                val ok = webp_kmp_demuxer_frame_info(
                    handle,
                    number,
                    x.ptr,
                    y.ptr,
                    width.ptr,
                    height.ptr,
                    durationMs.ptr,
                    dispose.ptr,
                    blend.ptr,
                    hasAlpha.ptr,
                    complete.ptr,
                )
                if (ok == 0) break
                frames += WebPFrameInfo(
                    frameNumber = number,
                    x = x.value,
                    y = y.value,
                    width = width.value,
                    height = height.value,
                    durationMs = durationMs.value,
                    dispose = WebPAnimDispose.fromValue(dispose.value),
                    blend = WebPAnimBlend.fromValue(blend.value),
                    hasAlpha = hasAlpha.value != 0,
                    complete = complete.value != 0,
                )
            }
        }
        return NativeWebPDemuxer(handle, info, frames)
    }
}

private class NativeWebPAnimEncoder(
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
        val optionArray = (config ?: WebPConfig()).toOptionArray()
        return pixels.usePinned { pixelsPinned ->
            optionArray.usePinned { optionsPinned ->
                webp_kmp_anim_encoder_add_frame(
                    openHandle(),
                    pixelsPinned.addressOf(0).reinterpret(),
                    pixels.size.convert(),
                    width,
                    height,
                    pixelFormat.value,
                    timestampMs,
                    optionsPinned.addressOf(0),
                )
            }
        } != 0
    }

    override fun finish(endTimestampMs: Int): Boolean =
        webp_kmp_anim_encoder_finish(openHandle(), endTimestampMs) != 0

    override fun assemble(): ByteArray? = memScoped {
        val size = alloc<ULongVar>()
        val result = webp_kmp_anim_encoder_assemble(openHandle(), size.ptr)
        copyBytesAndFree(result, size.value.toInt())
    }

    override fun setChunk(fourcc: String, data: ByteArray): Boolean {
        val handle = openHandle()
        return pinFourcc(fourcc) { fourccPtr ->
            data.pinBytesOrNull { dataPtr ->
                webp_kmp_anim_encoder_set_chunk(
                    handle,
                    fourccPtr,
                    dataPtr,
                    data.size.convert(),
                )
            }
        } != 0
    }

    override fun error(): String? =
        webp_kmp_anim_encoder_error(handle)?.toKString()

    override fun close() {
        val current = handle
        if (current != 0L) {
            webp_kmp_anim_encoder_delete(current)
            handle = 0L
        }
    }
}

private class NativeWebPAnimDecoder(
    private var handle: Long,
    override val info: WebPAnimInfo,
    override val colorMode: WebPColorMode,
) : WebPAnimDecoder {

    private fun openHandle(): Long {
        check(handle != 0L) { "WebPAnimDecoder is closed" }
        return handle
    }

    override fun hasMoreFrames(): Boolean =
        webp_kmp_anim_decoder_has_more(openHandle()) != 0

    override fun nextFrame(): WebPAnimationFrame? = memScoped {
        val timestamp = alloc<IntVar>()
        val size = alloc<ULongVar>()
        val buffer = webp_kmp_anim_decoder_next(openHandle(), timestamp.ptr, size.ptr)
            ?: return@memScoped null
        val bytes = copyBytes(buffer, size.value.toInt()) ?: return@memScoped null
        WebPAnimationFrame(timestamp.value, bytes)
    }

    override fun reset() {
        webp_kmp_anim_decoder_reset(openHandle())
    }

    override fun close() {
        val current = handle
        if (current != 0L) {
            webp_kmp_anim_decoder_delete(current)
            handle = 0L
        }
    }
}

private class NativeWebPDemuxer(
    private var handle: Long,
    override val info: WebPContainerInfo,
    override val frames: List<WebPFrameInfo>,
) : WebPDemuxer {

    private fun openHandle(): Long {
        check(handle != 0L) { "WebPDemuxer is closed" }
        return handle
    }

    override fun chunk(fourcc: String): ByteArray? {
        val handle = openHandle()
        return pinFourcc(fourcc) { fourccPtr ->
            memScoped {
                val size = alloc<ULongVar>()
                val data = webp_kmp_demuxer_chunk(handle, fourccPtr, size.ptr)
                copyBytes(data, size.value.toInt())
            }
        }
    }

    override fun close() {
        val current = handle
        if (current != 0L) {
            webp_kmp_demuxer_delete(current)
            handle = 0L
        }
    }
}
