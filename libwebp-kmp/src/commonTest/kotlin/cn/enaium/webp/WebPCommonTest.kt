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

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebPCommonTest {

    private fun gradientRgba(width: Int, height: Int, withAlpha: Boolean = true): ByteArray {
        val out = ByteArray(width * height * 4)
        var i = 0
        for (y in 0 until height) {
            for (x in 0 until width) {
                out[i++] = ((x * 255) / maxOf(1, width - 1)).toByte()
                out[i++] = ((y * 255) / maxOf(1, height - 1)).toByte()
                out[i++] = (((x + y) * 255) / maxOf(1, width + height - 2)).toByte()
                out[i++] = if (withAlpha) ((x * 7 + y * 13) % 256).toByte() else 0xFF.toByte()
            }
        }
        return out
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

    private fun animFrame(canvas: Int, index: Int): ByteArray {
        val out = ByteArray(canvas * canvas * 4)
        val startX = index * 4
        for (y in 0 until canvas) {
            for (x in 0 until canvas) {
                val i = (y * canvas + x) * 4
                if (x in startX until (startX + 8) && y in 4 until 12) {
                    out[i] = 255.toByte()
                    out[i + 1] = (index * 60).toByte()
                    out[i + 2] = 40.toByte()
                    out[i + 3] = 255.toByte()
                }
            }
        }
        return out
    }

    @Test
    fun versions() {
        assertEquals(WebPVersion(1, 6, 0), WebP.decoderVersion())
        assertEquals(WebPVersion(1, 6, 0), WebP.encoderVersion())
        assertEquals(WebPVersion(1, 6, 0), WebP.demuxVersion())
        assertEquals(WebPVersion(1, 6, 0), WebP.muxVersion())
        assertEquals("1.6.0", WebP.decoderVersion().toString())
        assertEquals(WebPVersion(2, 5, 7), WebPVersion.fromPacked(0x020507))
    }

    @Test
    fun encodeDecodeLosslessRoundTrip() {
        val width = 32
        val height = 24
        val rgba = gradientRgba(width, height)
        val encoded = WebP.encode(
            rgba,
            width,
            height,
            WebPConfig(lossless = true, quality = 100f, method = 6, exact = true),
        )
        assertNotNull(encoded)

        val info = WebP.getInfo(encoded)
        assertNotNull(info)
        assertEquals(width, info.width)
        assertEquals(height, info.height)
        assertTrue(info.hasAlpha)
        assertFalse(info.hasAnimation)
        assertEquals(WebPFormat.LOSSLESS, info.format)
        assertTrue(info.isLossless)

        val decoded = WebP.decode(encoded)
        assertNotNull(decoded)
        assertEquals(width, decoded.width)
        assertEquals(height, decoded.height)
        assertEquals(WebPColorMode.RGBA, decoded.colorMode)
        assertEquals(width * 4, decoded.stride)
        assertContentEquals(rgba, decoded.data)
    }

    @Test
    fun encodeDecodeLossy() {
        val width = 32
        val height = 24
        val rgba = gradientRgba(width, height, withAlpha = false)
        val encoded = WebP.encode(rgba, width, height, WebPConfig(quality = 80f))
        assertNotNull(encoded)

        val info = WebP.getInfo(encoded)
        assertNotNull(info)
        assertEquals(width, info.width)
        assertEquals(height, info.height)
        assertEquals(WebPFormat.LOSSY, info.format)

        val decoded = WebP.decode(encoded)
        assertNotNull(decoded)
        assertEquals(width, decoded.width)
        assertEquals(height, decoded.height)
        var sum = 0L
        for (i in rgba.indices) {
            sum += abs(rgba[i].toInt() - decoded.data[i].toInt())
        }
        val meanAbsError = sum.toDouble() / rgba.size
        assertTrue(meanAbsError < 20.0, "lossy decode error too high: $meanAbsError")
    }

    @Test
    fun encodeFromPixelFormats() {
        val width = 16
        val height = 12
        val rgba = gradientRgba(width, height)
        val bgra = toBgra(rgba)
        val config = WebPConfig(lossless = true, quality = 100f, exact = true)

        val rgbaEncoded = WebP.encode(rgba, width, height, config, WebPPixelFormat.RGBA)
        val bgraEncoded = WebP.encode(bgra, width, height, config, WebPPixelFormat.BGRA)
        assertNotNull(rgbaEncoded)
        assertNotNull(bgraEncoded)
        val bgraDecoded = WebP.decode(bgraEncoded)
        assertNotNull(bgraDecoded)
        assertContentEquals(rgba, bgraDecoded.data)

        // Decode with BGRA output directly.
        val bgraOut = WebP.decode(rgbaEncoded, WebPDecoderOptions(colorMode = WebPColorMode.BGRA))
        assertNotNull(bgraOut)
        assertEquals(WebPColorMode.BGRA, bgraOut.colorMode)
        assertContentEquals(bgra, bgraOut.data)

        // RGB ignores alpha.
        val rgb = ByteArray(width * height * 3)
        val rgbx = ByteArray(width * height * 4)
        val bgrx = ByteArray(width * height * 4)
        var src = 0
        var dst3 = 0
        var dst4 = 0
        while (src < rgba.size) {
            rgb[dst3++] = rgba[src]
            rgb[dst3++] = rgba[src + 1]
            rgb[dst3++] = rgba[src + 2]
            rgbx[dst4] = rgba[src]
            rgbx[dst4 + 1] = rgba[src + 1]
            rgbx[dst4 + 2] = rgba[src + 2]
            rgbx[dst4 + 3] = 0
            bgrx[dst4] = rgba[src + 2]
            bgrx[dst4 + 1] = rgba[src + 1]
            bgrx[dst4 + 2] = rgba[src]
            bgrx[dst4 + 3] = 0
            dst4 += 4
            src += 4
        }
        val rgbEncoded = WebP.encode(rgb, width, height, config, WebPPixelFormat.RGB)
        val rgbxEncoded = WebP.encode(rgbx, width, height, config, WebPPixelFormat.RGBX)
        val bgrxEncoded = WebP.encode(bgrx, width, height, config, WebPPixelFormat.BGRX)
        assertNotNull(rgbEncoded)
        assertNotNull(rgbxEncoded)
        assertNotNull(bgrxEncoded)
        val rgbDecoded = WebP.decode(rgbEncoded, WebPDecoderOptions(colorMode = WebPColorMode.RGB))
        assertNotNull(rgbDecoded)
        assertContentEquals(rgb, rgbDecoded.data)
        val rgbxDecoded = WebP.decode(rgbxEncoded, WebPDecoderOptions(colorMode = WebPColorMode.RGB))
        assertNotNull(rgbxDecoded)
        assertContentEquals(rgb, rgbxDecoded.data)
        val bgrxDecoded = WebP.decode(bgrxEncoded, WebPDecoderOptions(colorMode = WebPColorMode.RGB))
        assertNotNull(bgrxDecoded)
        assertContentEquals(rgb, bgrxDecoded.data)
    }

    @Test
    fun decoderOptionsCropScaleFlip() {
        val width = 32
        val height = 24
        val rgba = gradientRgba(width, height)
        val encoded = WebP.encode(
            rgba,
            width,
            height,
            WebPConfig(lossless = true, quality = 100f, exact = true),
        )
        assertNotNull(encoded)

        val cropX = 4
        val cropY = 6
        val cropW = 16
        val cropH = 12
        val cropped = WebP.decode(
            encoded,
            WebPDecoderOptions(crop = WebPRect(cropX, cropY, cropW, cropH)),
        )
        assertNotNull(cropped)
        assertEquals(cropW, cropped.width)
        assertEquals(cropH, cropped.height)
        for (y in 0 until cropH) {
            val srcRow = (cropY + y) * width * 4 + cropX * 4
            val dstRow = y * cropW * 4
            assertContentEquals(
                rgba.copyOfRange(srcRow, srcRow + cropW * 4),
                cropped.data.copyOfRange(dstRow, dstRow + cropW * 4),
            )
        }

        val scaled = WebP.decode(
            encoded,
            WebPDecoderOptions(scaledWidth = 16, scaledHeight = 12),
        )
        assertNotNull(scaled)
        assertEquals(16, scaled.width)
        assertEquals(12, scaled.height)
        assertEquals(16 * 12 * 4, scaled.data.size)

        val flipped = WebP.decode(encoded, WebPDecoderOptions(flip = true))
        assertNotNull(flipped)
        assertEquals(width, flipped.width)
        assertEquals(height, flipped.height)
        for (y in 0 until height) {
            val srcRow = (height - 1 - y) * width * 4
            val dstRow = y * width * 4
            assertContentEquals(
                rgba.copyOfRange(srcRow, srcRow + width * 4),
                flipped.data.copyOfRange(dstRow, dstRow + width * 4),
            )
        }
    }

    @Test
    fun configValidationAndInvalidInputs() {
        assertTrue(WebP.validateConfig(WebPConfig()))
        assertFalse(WebP.validateConfig(WebPConfig(quality = 101f)))
        assertFalse(WebP.validateConfig(WebPConfig(method = 7)))
        assertFalse(WebP.validateConfig(WebPConfig(segments = 0)))
        assertFalse(WebP.validateConfig(WebPConfig(qmin = 80, qmax = 20)))

        val rgba = gradientRgba(8, 8)
        assertNull(WebP.encode(rgba, 8, 8, WebPConfig(quality = 200f)))
        assertFailsWith<IllegalArgumentException> { WebP.encode(rgba, 9, 8) }
        assertFailsWith<IllegalArgumentException> { WebP.encode(ByteArray(3), 2, 2) }

        val garbage = "not a webp file".encodeToByteArray()
        assertNull(WebP.getInfo(garbage))
        assertNull(WebP.getInfo(ByteArray(0)))
        assertNull(WebP.decode(garbage))
        assertNull(WebP.decode(ByteArray(0)))
        assertNull(WebP.createDemuxer(garbage))
        assertNull(WebP.createAnimDecoder(garbage))
        assertNull(
            WebP.decode(
                WebP.encode(rgba, 8, 8, WebPConfig(lossless = true))!!,
                WebPDecoderOptions(crop = WebPRect(0, 0, 0, 4)),
            ),
        )
        assertNull(WebP.createAnimEncoder(0, 8))
        assertNull(WebP.createAnimEncoder(WEBP_MAX_DIMENSION + 1, 8))
    }

    @Test
    fun animationEncodeDemuxDecode() {
        val canvas = 24
        val frames = List(4) { animFrame(canvas, it) }
        val xmp = "<x:xmpmeta>webp-kmp</x:xmpmeta>".encodeToByteArray()
        val encoded = run {
            val encoder = WebP.createAnimEncoder(
                canvas,
                canvas,
                WebPAnimEncoderOptions(loopCount = 2, allowMixed = false),
            )
            assertNotNull(encoder)
            encoder.use { enc ->
                assertTrue(enc.setChunk("XMP ", xmp))
                frames.forEachIndexed { index, frame ->
                    assertTrue(
                        enc.addFrame(
                            frame,
                            timestampMs = index * 100,
                            config = WebPConfig(lossless = true, quality = 100f, exact = true),
                        ),
                        "addFrame failed: ${enc.error()}",
                    )
                }
                assertTrue(enc.finish(400), "finish failed: ${enc.error()}")
                val bytes = enc.assemble()
                assertNotNull(bytes, "assemble failed: ${enc.error()}")
                bytes
            }
        }

        val info = WebP.getInfo(encoded)
        assertNotNull(info)
        assertEquals(canvas, info.width)
        assertEquals(canvas, info.height)
        assertTrue(info.hasAnimation)

        val demuxer = WebP.createDemuxer(encoded)
        assertNotNull(demuxer)
        demuxer.use { dmux ->
            val container = dmux.info
            assertEquals(canvas, container.canvasWidth)
            assertEquals(canvas, container.canvasHeight)
            assertEquals(2, container.loopCount)
            assertEquals(4, container.frameCount)
            assertTrue(container.hasAnimation)
            assertTrue(container.hasXmp)
            assertEquals(4, dmux.frames.size)
            dmux.frames.forEachIndexed { index, frame ->
                assertEquals(index + 1, frame.frameNumber)
                assertEquals(100, frame.durationMs)
                assertTrue(frame.complete)
                assertTrue(frame.width in 1..canvas)
                assertTrue(frame.height in 1..canvas)
                assertTrue(frame.x >= 0 && frame.y >= 0)
            }
            val metadata = dmux.metadata()
            assertContentEquals(xmp, metadata.xmp)
            assertNull(metadata.exif)
            assertNull(metadata.iccProfile)
            assertNull(dmux.chunk("EXIF"))
            assertFailsWith<IllegalArgumentException> { dmux.chunk("TOOLONG") }
        }

        val decoder = WebP.createAnimDecoder(
            encoded,
            WebPAnimDecoderOptions(colorMode = WebPColorMode.RGBA),
        )
        assertNotNull(decoder)
        decoder.use { dec ->
            assertEquals(canvas, dec.info.canvasWidth)
            assertEquals(canvas, dec.info.canvasHeight)
            assertEquals(2, dec.info.loopCount)
            assertEquals(4, dec.info.frameCount)
            assertEquals(WebPColorMode.RGBA, dec.colorMode)
            val timestamps = mutableListOf<Int>()
            var firstFrame: ByteArray? = null
            while (dec.hasMoreFrames()) {
                val frame = dec.nextFrame()
                assertNotNull(frame)
                timestamps += frame.timestampMs
                if (firstFrame == null) firstFrame = frame.data
                assertEquals(canvas * canvas * 4, frame.data.size)
            }
            assertEquals(listOf(100, 200, 300, 400), timestamps)
            assertContentEquals(frames[0], firstFrame)
            assertNull(dec.nextFrame())

            dec.reset()
            assertTrue(dec.hasMoreFrames())
            val restarted = dec.nextFrame()
            assertNotNull(restarted)
            assertEquals(100, restarted.timestampMs)
            assertContentEquals(frames[0], restarted.data)
        }

        val bgraDecoder = WebP.createAnimDecoder(
            encoded,
            WebPAnimDecoderOptions(colorMode = WebPColorMode.BGRA),
        )
        assertNotNull(bgraDecoder)
        bgraDecoder.use { dec ->
            assertEquals(WebPColorMode.BGRA, dec.colorMode)
            val frame = dec.nextFrame()
            assertNotNull(frame)
            assertContentEquals(toBgra(frames[0]), frame.data)
        }
    }

    @Test
    fun singleImageDemuxerAndLifecycle() {
        val rgba = gradientRgba(8, 8)
        val encoded = WebP.encode(
            rgba,
            8,
            8,
            WebPConfig(lossless = true, quality = 100f, exact = true),
        )
        assertNotNull(encoded)
        val demuxer = WebP.createDemuxer(encoded)
        assertNotNull(demuxer)
        assertEquals(1, demuxer.info.frameCount)
        assertEquals(8, demuxer.info.canvasWidth)
        assertEquals(8, demuxer.info.canvasHeight)
        assertFalse(demuxer.info.hasAnimation)
        assertEquals(1, demuxer.frames.size)
        val metadata = demuxer.metadata()
        assertNull(metadata.iccProfile)
        assertNull(metadata.exif)
        assertNull(metadata.xmp)
        demuxer.close()
        demuxer.close() // idempotent
        // Accessing methods after close is rejected by the Kotlin wrapper.
        assertFailsWith<IllegalStateException> { demuxer.chunk("EXIF") }

        val singleDecoder = WebP.createAnimDecoder(encoded)
        assertNotNull(singleDecoder)
        singleDecoder.use { dec ->
            assertEquals(1, dec.info.frameCount)
            val frame = dec.nextFrame()
            assertNotNull(frame)
            assertContentEquals(rgba, frame.data)
            assertNull(dec.nextFrame())
        }

        val encoder = WebP.createAnimEncoder(8, 8)
        assertNotNull(encoder)
        assertTrue(encoder.error().isNullOrEmpty())
        encoder.close()
        encoder.close()
        assertFailsWith<IllegalStateException> {
            encoder.addFrame(ByteArray(8 * 8 * 4), 0)
        }
    }
}
