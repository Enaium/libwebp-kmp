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
 * Kotlin Multiplatform entry point for libwebp.
 *
 * The same API is backed by a JNI shared library on the JVM, statically linked
 * C interop on Kotlin/Native targets, and an Emscripten module on wasmJs.
 */
expect object WebP {

    /** Version of the libwebp decoder. */
    fun decoderVersion(): WebPVersion

    /** Version of the libwebp encoder. */
    fun encoderVersion(): WebPVersion

    /** Version of the libwebp demux library. */
    fun demuxVersion(): WebPVersion

    /** Version of the libwebp mux library. */
    fun muxVersion(): WebPVersion

    /**
     * Reads the width, height, alpha/animation flags and compression format
     * from the WebP header. Returns null for invalid or truncated input.
     */
    fun getInfo(data: ByteArray): WebPFeatures?

    /**
     * Decodes a WebP image to [WebPDecoderOptions.colorMode] pixels.
     * Returns null for invalid input or invalid options.
     */
    fun decode(
        data: ByteArray,
        options: WebPDecoderOptions = WebPDecoderOptions(),
    ): WebPImage?

    /**
     * Encodes a tightly packed [pixelFormat] image. [pixels] must contain
     * exactly `width * height * pixelFormat.bytesPerPixel` bytes.
     *
     * Returns the WebP bitstream, or null on encoding failure (e.g. an
     * invalid [config]).
     */
    fun encode(
        pixels: ByteArray,
        width: Int,
        height: Int,
        config: WebPConfig = WebPConfig(),
        pixelFormat: WebPPixelFormat = WebPPixelFormat.RGBA,
    ): ByteArray?

    /** Returns whether [config] has valid parameter ranges for libwebp. */
    fun validateConfig(config: WebPConfig): Boolean

    /** Creates an animated WebP encoder, or null on invalid arguments. */
    fun createAnimEncoder(
        width: Int,
        height: Int,
        options: WebPAnimEncoderOptions = WebPAnimEncoderOptions(),
    ): WebPAnimEncoder?

    /** Creates an animated WebP decoder, or null for invalid input/options. */
    fun createAnimDecoder(
        data: ByteArray,
        options: WebPAnimDecoderOptions = WebPAnimDecoderOptions(),
    ): WebPAnimDecoder?

    /** Creates a container demuxer, or null for invalid input. */
    fun createDemuxer(data: ByteArray): WebPDemuxer?
}
