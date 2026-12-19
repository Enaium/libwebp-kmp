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

/**
 * JNI declarations for the JVM / Android-JVM targets.
 *
 * Every `external fun` maps 1:1 to a `Java_cn_enaium_webp_Jni_<name>` function
 * in `jni/webp_jni.c`. Members are public so their JVM names are not mangled.
 */
internal object Jni {

    init {
        NativeLoader.load()
    }

    // =========================================================================
    // Versions / features
    // =========================================================================

    external fun decoderVersion(): Int
    external fun encoderVersion(): Int
    external fun demuxVersion(): Int
    external fun muxVersion(): Int

    /**
     * Fills [out] with `[width, height, hasAlpha, hasAnimation, format]`.
     * Returns 0 (VP8_STATUS_OK) on success.
     */
    external fun getFeatures(data: ByteArray, out: IntArray): Int

    // =========================================================================
    // Decode / encode
    // =========================================================================

    /**
     * Fills [out] with `[width, height, byteSize]` and returns the decoded
     * tightly packed pixels, or null on failure.
     */
    external fun decode(data: ByteArray, options: IntArray, out: IntArray): ByteArray?

    /**
     * Fills `outError[0]` with the libwebp encoding error code and returns the
     * encoded WebP bitstream, or null on failure.
     */
    external fun encode(
        pixels: ByteArray,
        width: Int,
        height: Int,
        pixelFormat: Int,
        options: IntArray,
        outError: IntArray,
    ): ByteArray?

    external fun validateConfig(options: IntArray): Boolean

    // =========================================================================
    // Animation encoder
    // =========================================================================

    external fun animEncoderNew(width: Int, height: Int, options: IntArray): Long
    external fun animEncoderAddFrame(
        handle: Long,
        pixels: ByteArray,
        width: Int,
        height: Int,
        pixelFormat: Int,
        timestampMs: Int,
        configOptions: IntArray,
    ): Boolean

    external fun animEncoderFinish(handle: Long, endTimestampMs: Int): Boolean
    external fun animEncoderAssemble(handle: Long): ByteArray?
    external fun animEncoderError(handle: Long): String?
    external fun animEncoderSetChunk(handle: Long, fourcc: String, data: ByteArray): Boolean
    external fun animEncoderDelete(handle: Long)

    // =========================================================================
    // Animation decoder
    // =========================================================================

    external fun animDecoderNew(data: ByteArray, options: IntArray): Long

    /** Fills [out] with `[canvasWidth, canvasHeight, loopCount, bgcolor, frameCount]`. */
    external fun animDecoderInfo(handle: Long, out: IntArray): Boolean
    external fun animDecoderHasMore(handle: Long): Boolean

    /** Fills [out] with `[timestampMs, byteSize]`. */
    external fun animDecoderNext(handle: Long, out: IntArray): ByteArray?
    external fun animDecoderReset(handle: Long)
    external fun animDecoderDelete(handle: Long)

    // =========================================================================
    // Demuxer
    // =========================================================================

    external fun demuxerNew(data: ByteArray): Long

    /** Fills [out] with `[formatFlags, canvasWidth, canvasHeight, loopCount, bgColor, frameCount]`. */
    external fun demuxerInfo(handle: Long, out: IntArray): Boolean

    /** Fills [out] with `[x, y, width, height, durationMs, dispose, blend, hasAlpha, complete]`. */
    external fun demuxerFrameInfo(handle: Long, frameNumber: Int, out: IntArray): Boolean
    external fun demuxerChunk(handle: Long, fourcc: String): ByteArray?
    external fun demuxerDelete(handle: Long)
}
