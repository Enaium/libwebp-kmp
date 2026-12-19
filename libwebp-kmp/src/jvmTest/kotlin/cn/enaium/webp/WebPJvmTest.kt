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

import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WebPJvmTest {

    @Test
    fun concurrentEncodeDecode() {
        val width = 64
        val height = 48
        val rgba = ByteArray(width * height * 4)
        var i = 0
        for (y in 0 until height) {
            for (x in 0 until width) {
                rgba[i++] = (x * 4).toByte()
                rgba[i++] = (y * 5).toByte()
                rgba[i++] = ((x + y) * 2).toByte()
                rgba[i++] = 0xFF.toByte()
            }
        }
        val config = WebPConfig(lossless = true, quality = 100f, exact = true)

        val pool = Executors.newFixedThreadPool(4)
        try {
            val tasks = List(16) { taskIndex ->
                Callable {
                    repeat(5) {
                        val encoded = WebP.encode(rgba, width, height, config)
                        assertNotNull(encoded, "encode failed in task $taskIndex")
                        val decoded = WebP.decode(encoded)
                        assertNotNull(decoded, "decode failed in task $taskIndex")
                        assertContentEquals(rgba, decoded.data, "mismatch in task $taskIndex")
                    }
                    true
                }
            }
            val results = pool.invokeAll(tasks).map { it.get() }
            assertTrue(results.all { it })
        } finally {
            pool.shutdownNow()
        }
    }

    @Test
    fun decoderMethodsRejectUseAfterClose() {
        val rgba = ByteArray(4 * 4 * 4) { 0x7F }
        val encoded = WebP.encode(rgba, 4, 4, WebPConfig(lossless = true, quality = 100f))
        assertNotNull(encoded)
        val decoder = WebP.createAnimDecoder(encoded)
        assertNotNull(decoder)
        assertEquals(WebPColorMode.RGBA, decoder.colorMode)
        decoder.close()
        decoder.close()
        var failed = false
        try {
            decoder.hasMoreFrames()
        } catch (e: IllegalStateException) {
            failed = true
        }
        assertTrue(failed)
    }
}
