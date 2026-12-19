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
 * Flat, language-neutral bridge over libwebp shared by the JNI, Kotlin/Native
 * (cinterop) and Kotlin/Wasm backends.
 *
 * Conventions:
 *   - Byte buffers are passed as pointer + size; output buffers are allocated
 *     by libwebp (WebPMalloc) and released with webp_kmp_free().
 *   - Scalar option structs are passed as fixed-size int32_t arrays; floats
 *     are stored as IEEE-754 bit patterns (see the *_OPTION_COUNT enums).
 *   - Stateful objects (animation encoder/decoder, demuxer) are opaque int64
 *     handles (0 = invalid); 0 is also returned on failure.
 *   - Buffers returned by anim_decoder_next/demuxer_chunk are owned by the
 *     handle and stay valid until the next call/delete as documented by
 *     libwebp; all other returned buffers are owned by the caller.
 */

#ifndef WEBP_KMP_BRIDGE_H
#define WEBP_KMP_BRIDGE_H

#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/* ------------------------------------------------------------------------- */
/* Versions / features                                                       */
/* ------------------------------------------------------------------------- */

int webp_kmp_decoder_version(void);
int webp_kmp_encoder_version(void);
int webp_kmp_demux_version(void);
int webp_kmp_mux_version(void);

/* Returns VP8StatusCode (0 == VP8_STATUS_OK). */
int webp_kmp_get_features(const uint8_t* data, size_t data_size,
                          int* out_width, int* out_height, int* out_has_alpha,
                          int* out_has_animation, int* out_format);

/* ------------------------------------------------------------------------- */
/* Decode                                                                    */
/* ------------------------------------------------------------------------- */

enum {
    WEBP_KMP_DEC_COLOR_MODE = 0,
    WEBP_KMP_DEC_BYPASS_FILTERING = 1,
    WEBP_KMP_DEC_NO_FANCY_UPSAMPLING = 2,
    WEBP_KMP_DEC_USE_CROPPING = 3,
    WEBP_KMP_DEC_CROP_LEFT = 4,
    WEBP_KMP_DEC_CROP_TOP = 5,
    WEBP_KMP_DEC_CROP_WIDTH = 6,
    WEBP_KMP_DEC_CROP_HEIGHT = 7,
    WEBP_KMP_DEC_USE_SCALING = 8,
    WEBP_KMP_DEC_SCALED_WIDTH = 9,
    WEBP_KMP_DEC_SCALED_HEIGHT = 10,
    WEBP_KMP_DEC_USE_THREADS = 11,
    WEBP_KMP_DEC_DITHERING_STRENGTH = 12,
    WEBP_KMP_DEC_FLIP = 13,
    WEBP_KMP_DEC_ALPHA_DITHERING_STRENGTH = 14,
    WEBP_KMP_DEC_OPTION_COUNT = 16
};

/* Decodes into a tightly packed RGB(A) buffer (color modes 0..10). */
uint8_t* webp_kmp_decode(const uint8_t* data, size_t data_size,
                         const int32_t* options,
                         int* out_width, int* out_height, uint64_t* out_size);

/* ------------------------------------------------------------------------- */
/* Encode                                                                    */
/* ------------------------------------------------------------------------- */

enum {
    WEBP_KMP_CFG_LOSSLESS = 0,
    WEBP_KMP_CFG_QUALITY = 1, /* float bits */
    WEBP_KMP_CFG_METHOD = 2,
    WEBP_KMP_CFG_IMAGE_HINT = 3,
    WEBP_KMP_CFG_TARGET_SIZE = 4,
    WEBP_KMP_CFG_TARGET_PSNR = 5, /* float bits */
    WEBP_KMP_CFG_SEGMENTS = 6,
    WEBP_KMP_CFG_SNS_STRENGTH = 7,
    WEBP_KMP_CFG_FILTER_STRENGTH = 8,
    WEBP_KMP_CFG_FILTER_SHARPNESS = 9,
    WEBP_KMP_CFG_FILTER_TYPE = 10,
    WEBP_KMP_CFG_AUTOFILTER = 11,
    WEBP_KMP_CFG_ALPHA_COMPRESSION = 12,
    WEBP_KMP_CFG_ALPHA_FILTERING = 13,
    WEBP_KMP_CFG_ALPHA_QUALITY = 14,
    WEBP_KMP_CFG_PASS = 15,
    WEBP_KMP_CFG_SHOW_COMPRESSED = 16,
    WEBP_KMP_CFG_PREPROCESSING = 17,
    WEBP_KMP_CFG_PARTITIONS = 18,
    WEBP_KMP_CFG_PARTITION_LIMIT = 19,
    WEBP_KMP_CFG_EMULATE_JPEG_SIZE = 20,
    WEBP_KMP_CFG_THREAD_LEVEL = 21,
    WEBP_KMP_CFG_LOW_MEMORY = 22,
    WEBP_KMP_CFG_NEAR_LOSSLESS = 23,
    WEBP_KMP_CFG_EXACT = 24,
    WEBP_KMP_CFG_USE_DELTA_PALETTE = 25,
    WEBP_KMP_CFG_USE_SHARP_YUV = 26,
    WEBP_KMP_CFG_QMIN = 27,
    WEBP_KMP_CFG_QMAX = 28,
    WEBP_KMP_CFG_OPTION_COUNT = 29
};

enum {
    WEBP_KMP_PIXEL_RGB = 0,
    WEBP_KMP_PIXEL_RGBA = 1,
    WEBP_KMP_PIXEL_BGR = 2,
    WEBP_KMP_PIXEL_BGRA = 3,
    WEBP_KMP_PIXEL_RGBX = 4,
    WEBP_KMP_PIXEL_BGRX = 5
};

uint8_t* webp_kmp_encode(const uint8_t* pixels, size_t pixels_size,
                         int width, int height, int pixel_format,
                         const int32_t* options,
                         uint64_t* out_size, int* out_error);

int webp_kmp_validate_config(const int32_t* options);

/* Releases any buffer returned by libwebp through this bridge. */
void webp_kmp_free(void* ptr);

/* ------------------------------------------------------------------------- */
/* Animation encoder                                                         */
/* ------------------------------------------------------------------------- */

enum {
    WEBP_KMP_ENC_BGCOLOR = 0,
    WEBP_KMP_ENC_LOOP_COUNT = 1,
    WEBP_KMP_ENC_MINIMIZE_SIZE = 2,
    WEBP_KMP_ENC_KMIN = 3,
    WEBP_KMP_ENC_KMAX = 4,
    WEBP_KMP_ENC_ALLOW_MIXED = 5,
    WEBP_KMP_ENC_VERBOSE = 6,
    WEBP_KMP_ENC_OPTION_COUNT = 7
};

int64_t webp_kmp_anim_encoder_new(int width, int height,
                                  const int32_t* options);
int webp_kmp_anim_encoder_add_frame(int64_t handle, const uint8_t* pixels,
                                    size_t pixels_size, int width, int height,
                                    int pixel_format, int timestamp_ms,
                                    const int32_t* config_options);
int webp_kmp_anim_encoder_finish(int64_t handle, int end_timestamp_ms);
uint8_t* webp_kmp_anim_encoder_assemble(int64_t handle, uint64_t* out_size);
const char* webp_kmp_anim_encoder_error(int64_t handle);
int webp_kmp_anim_encoder_set_chunk(int64_t handle, const char* fourcc,
                                    const uint8_t* data, size_t data_size);
void webp_kmp_anim_encoder_delete(int64_t handle);

/* ------------------------------------------------------------------------- */
/* Animation decoder                                                         */
/* ------------------------------------------------------------------------- */

enum {
    WEBP_KMP_DECOPT_COLOR_MODE = 0,
    WEBP_KMP_DECOPT_USE_THREADS = 1,
    WEBP_KMP_DECOPT_OPTION_COUNT = 2
};

int64_t webp_kmp_anim_decoder_new(const uint8_t* data, size_t data_size,
                                  const int32_t* options);
int webp_kmp_anim_decoder_get_info(int64_t handle, int* out_canvas_width,
                                   int* out_canvas_height, int* out_loop_count,
                                   int* out_bgcolor, int* out_frame_count);
int webp_kmp_anim_decoder_has_more(int64_t handle);
const uint8_t* webp_kmp_anim_decoder_next(int64_t handle, int* out_timestamp,
                                          uint64_t* out_size);
void webp_kmp_anim_decoder_reset(int64_t handle);
void webp_kmp_anim_decoder_delete(int64_t handle);

/* ------------------------------------------------------------------------- */
/* Demuxer                                                                   */
/* ------------------------------------------------------------------------- */

int64_t webp_kmp_demuxer_new(const uint8_t* data, size_t data_size);
int webp_kmp_demuxer_info(int64_t handle, int* out_format_flags,
                          int* out_canvas_width, int* out_canvas_height,
                          int* out_loop_count, int* out_background_color,
                          int* out_frame_count);
int webp_kmp_demuxer_frame_info(int64_t handle, int frame_number,
                                int* out_x, int* out_y, int* out_width,
                                int* out_height, int* out_duration_ms,
                                int* out_dispose, int* out_blend,
                                int* out_has_alpha, int* out_complete);
const uint8_t* webp_kmp_demuxer_chunk(int64_t handle, const char* fourcc,
                                      uint64_t* out_size);
void webp_kmp_demuxer_delete(int64_t handle);

#ifdef __cplusplus
}
#endif

#endif /* WEBP_KMP_BRIDGE_H */
