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

import org.khronos.webgl.Int32Array
import org.khronos.webgl.Int8Array
import kotlin.js.ExperimentalJsExport

/*
 * Declarations for the JS glue (webp_kmp_glue.js, shipped in the
 * @enaium/webp-kmp npm package) wrapping the Emscripten-compiled libwebp
 * module. The glue is loaded and initialized by the host page BEFORE the
 * Kotlin module runs, so these globals always exist.
 */

@OptIn(ExperimentalJsExport::class)
internal external fun webpKmpResultI32Get(index: Int): Int

@OptIn(ExperimentalJsExport::class)
internal external fun webpKmpResultBytesGet(): Int8Array

// =========================================================================
// Versions / features
// =========================================================================

internal external fun webp_kmp_decoder_version(): Int
internal external fun webp_kmp_encoder_version(): Int
internal external fun webp_kmp_demux_version(): Int
internal external fun webp_kmp_mux_version(): Int
internal external fun webp_kmp_get_features(data: Int8Array): Int

// =========================================================================
// Decode / encode
// =========================================================================

internal external fun webp_kmp_decode(data: Int8Array, options: Int32Array): Int
internal external fun webp_kmp_encode(
    pixels: Int8Array,
    width: Int,
    height: Int,
    pixelFormat: Int,
    options: Int32Array,
): Int

internal external fun webp_kmp_validate_config(options: Int32Array): Int

// =========================================================================
// Animation encoder
// =========================================================================

internal external fun webp_kmp_anim_encoder_new(
    width: Int,
    height: Int,
    options: Int32Array,
): Int

internal external fun webp_kmp_anim_encoder_add_frame(
    handle: Int,
    pixels: Int8Array,
    width: Int,
    height: Int,
    pixelFormat: Int,
    timestampMs: Int,
    configOptions: Int32Array,
): Int

internal external fun webp_kmp_anim_encoder_finish(handle: Int, endTimestampMs: Int): Int
internal external fun webp_kmp_anim_encoder_assemble(handle: Int): Int
internal external fun webp_kmp_anim_encoder_error(handle: Int): String?
internal external fun webp_kmp_anim_encoder_set_chunk(handle: Int, fourcc: String, data: Int8Array): Int
internal external fun webp_kmp_anim_encoder_delete(handle: Int)

// =========================================================================
// Animation decoder
// =========================================================================

internal external fun webp_kmp_anim_decoder_new(data: Int8Array, options: Int32Array): Int
internal external fun webp_kmp_anim_decoder_info(handle: Int): Int
internal external fun webp_kmp_anim_decoder_has_more(handle: Int): Int
internal external fun webp_kmp_anim_decoder_next(handle: Int): Int
internal external fun webp_kmp_anim_decoder_reset(handle: Int)
internal external fun webp_kmp_anim_decoder_delete(handle: Int)

// =========================================================================
// Demuxer
// =========================================================================

internal external fun webp_kmp_demuxer_new(data: Int8Array): Int
internal external fun webp_kmp_demuxer_info(handle: Int): Int
internal external fun webp_kmp_demuxer_frame_info(handle: Int, frameNumber: Int): Int
internal external fun webp_kmp_demuxer_chunk(handle: Int, fourcc: String): Int
internal external fun webp_kmp_demuxer_delete(handle: Int)
