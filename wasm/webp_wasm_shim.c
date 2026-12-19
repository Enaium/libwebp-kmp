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

/*
 * Emscripten-facing wrappers around bridge/webp_kmp_bridge.c.
 *
 * wasm32 pointers fit in 32 bits and JS sees i32 as a Number, so object
 * handles are passed as `int` here (converted to/from the bridge's int64_t
 * handles) and size_t outputs are returned as `int`. All exported functions
 * are prefixed `webp_wasm_`; libwebp-kmp/build.gradle.kts discovers them for
 * emcc's EXPORTED_FUNCTIONS list.
 */

#include <stddef.h>
#include <stdint.h>

#include "webp_kmp_bridge.h"

static int kmp_handle_out(int64_t handle) {
    return (int)(uintptr_t)handle;
}

static int64_t kmp_handle_in(int handle) {
    return (int64_t)(uintptr_t)(uint32_t)handle;
}

/* ========================================================================= */
/* Versions / features                                                       */
/* ========================================================================= */

int webp_wasm_decoder_version(void) { return webp_kmp_decoder_version(); }
int webp_wasm_encoder_version(void) { return webp_kmp_encoder_version(); }
int webp_wasm_demux_version(void) { return webp_kmp_demux_version(); }
int webp_wasm_mux_version(void) { return webp_kmp_mux_version(); }

int webp_wasm_get_features(const uint8_t* data, int data_size,
                           int* out_width, int* out_height, int* out_has_alpha,
                           int* out_has_animation, int* out_format) {
    return webp_kmp_get_features(data, (size_t)data_size, out_width,
                                 out_height, out_has_alpha, out_has_animation,
                                 out_format);
}

/* ========================================================================= */
/* Decode / encode                                                           */
/* ========================================================================= */

uint8_t* webp_wasm_decode(const uint8_t* data, int data_size,
                          const int32_t* options, int* out_width,
                          int* out_height, int* out_size) {
    uint64_t size = 0;
    uint8_t* const result =
        webp_kmp_decode(data, (size_t)data_size, options, out_width,
                        out_height, &size);
    *out_size = (int)size;
    return result;
}

uint8_t* webp_wasm_encode(const uint8_t* pixels, int pixels_size, int width,
                          int height, int pixel_format, const int32_t* options,
                          int* out_size, int* out_error) {
    uint64_t size = 0;
    uint8_t* const result = webp_kmp_encode(
        pixels, (size_t)pixels_size, width, height, pixel_format, options,
        &size, out_error);
    *out_size = (int)size;
    return result;
}

int webp_wasm_validate_config(const int32_t* options) {
    return webp_kmp_validate_config(options);
}

void webp_wasm_free(void* ptr) { webp_kmp_free(ptr); }

/* ========================================================================= */
/* Animation encoder                                                         */
/* ========================================================================= */

int webp_wasm_anim_encoder_new(int width, int height,
                               const int32_t* options) {
    return kmp_handle_out(
        webp_kmp_anim_encoder_new(width, height, options));
}

int webp_wasm_anim_encoder_add_frame(int handle, const uint8_t* pixels,
                                     int pixels_size, int width, int height,
                                     int pixel_format, int timestamp_ms,
                                     const int32_t* config_options) {
    return webp_kmp_anim_encoder_add_frame(
        kmp_handle_in(handle), pixels, (size_t)pixels_size, width,
        height, pixel_format, timestamp_ms, config_options);
}

int webp_wasm_anim_encoder_finish(int handle, int end_timestamp_ms) {
    return webp_kmp_anim_encoder_finish(kmp_handle_in(handle),
                                        end_timestamp_ms);
}

uint8_t* webp_wasm_anim_encoder_assemble(int handle, int* out_size) {
    uint64_t size = 0;
    uint8_t* const result = webp_kmp_anim_encoder_assemble(
        kmp_handle_in(handle), &size);
    *out_size = (int)size;
    return result;
}

const char* webp_wasm_anim_encoder_error(int handle) {
    return webp_kmp_anim_encoder_error(kmp_handle_in(handle));
}

int webp_wasm_anim_encoder_set_chunk(int handle, const char* fourcc,
                                     const uint8_t* data, int data_size) {
    return webp_kmp_anim_encoder_set_chunk(kmp_handle_in(handle), fourcc,
                                           data, (size_t)data_size);
}

void webp_wasm_anim_encoder_delete(int handle) {
    webp_kmp_anim_encoder_delete(kmp_handle_in(handle));
}

/* ========================================================================= */
/* Animation decoder                                                         */
/* ========================================================================= */

int webp_wasm_anim_decoder_new(const uint8_t* data, int data_size,
                               const int32_t* options) {
    return kmp_handle_out(webp_kmp_anim_decoder_new(
        data, (size_t)data_size, options));
}

int webp_wasm_anim_decoder_get_info(int handle, int* out_canvas_width,
                                    int* out_canvas_height,
                                    int* out_loop_count, int* out_bgcolor,
                                    int* out_frame_count) {
    return webp_kmp_anim_decoder_get_info(
        kmp_handle_in(handle), out_canvas_width, out_canvas_height,
        out_loop_count, out_bgcolor, out_frame_count);
}

int webp_wasm_anim_decoder_has_more(int handle) {
    return webp_kmp_anim_decoder_has_more(kmp_handle_in(handle));
}

const uint8_t* webp_wasm_anim_decoder_next(int handle, int* out_timestamp,
                                           int* out_size) {
    uint64_t size = 0;
    const uint8_t* const result = webp_kmp_anim_decoder_next(
        kmp_handle_in(handle), out_timestamp, &size);
    *out_size = (int)size;
    return result;
}

void webp_wasm_anim_decoder_reset(int handle) {
    webp_kmp_anim_decoder_reset(kmp_handle_in(handle));
}

void webp_wasm_anim_decoder_delete(int handle) {
    webp_kmp_anim_decoder_delete(kmp_handle_in(handle));
}

/* ========================================================================= */
/* Demuxer                                                                   */
/* ========================================================================= */

int webp_wasm_demuxer_new(const uint8_t* data, int data_size) {
    return kmp_handle_out(
        webp_kmp_demuxer_new(data, (size_t)data_size));
}

int webp_wasm_demuxer_info(int handle, int* out_format_flags,
                           int* out_canvas_width, int* out_canvas_height,
                           int* out_loop_count, int* out_background_color,
                           int* out_frame_count) {
    return webp_kmp_demuxer_info(
        kmp_handle_in(handle), out_format_flags, out_canvas_width,
        out_canvas_height, out_loop_count, out_background_color,
        out_frame_count);
}

int webp_wasm_demuxer_frame_info(int handle, int frame_number, int* out_x,
                                 int* out_y, int* out_width, int* out_height,
                                 int* out_duration_ms, int* out_dispose,
                                 int* out_blend, int* out_has_alpha,
                                 int* out_complete) {
    return webp_kmp_demuxer_frame_info(
        kmp_handle_in(handle), frame_number, out_x, out_y, out_width,
        out_height, out_duration_ms, out_dispose, out_blend, out_has_alpha,
        out_complete);
}

const uint8_t* webp_wasm_demuxer_chunk(int handle, const char* fourcc,
                                       int* out_size) {
    uint64_t size = 0;
    const uint8_t* const result = webp_kmp_demuxer_chunk(
        kmp_handle_in(handle), fourcc, &size);
    *out_size = (int)size;
    return result;
}

void webp_wasm_demuxer_delete(int handle) {
    webp_kmp_demuxer_delete(kmp_handle_in(handle));
}
