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

#include "webp_kmp_bridge.h"

#include <stdlib.h>
#include <string.h>

#include "webp/decode.h"
#include "webp/demux.h"
#include "webp/encode.h"
#include "webp/mux.h"
#include "webp/types.h"

/* ========================================================================= */
/* Helpers                                                                   */
/* ========================================================================= */

static int64_t kmp_to_handle(const void* ptr) {
    return (int64_t)(uintptr_t)ptr;
}

static void* kmp_from_handle(int64_t handle) {
    return (void*)(uintptr_t)handle;
}

static float kmp_bits_to_float(int32_t bits) {
    float value;
    memcpy(&value, &bits, sizeof(value));
    return value;
}

static int kmp_mode_bpp(int mode) {
    switch (mode) {
        case MODE_RGB:
        case MODE_BGR:
            return 3;
        case MODE_RGBA:
        case MODE_BGRA:
        case MODE_ARGB:
        case MODE_rgbA:
        case MODE_bgrA:
        case MODE_Argb:
            return 4;
        case MODE_RGBA_4444:
        case MODE_RGB_565:
        case MODE_rgbA_4444:
            return 2;
        default:
            return 0;
    }
}

static int kmp_pixel_bpp(int pixel_format) {
    switch (pixel_format) {
        case WEBP_KMP_PIXEL_RGB:
        case WEBP_KMP_PIXEL_BGR:
            return 3;
        case WEBP_KMP_PIXEL_RGBA:
        case WEBP_KMP_PIXEL_BGRA:
        case WEBP_KMP_PIXEL_RGBX:
        case WEBP_KMP_PIXEL_BGRX:
            return 4;
        default:
            return 0;
    }
}

static int kmp_import_picture(WebPPicture* picture, const uint8_t* pixels,
                              int pixel_format) {
    const int stride = picture->width * kmp_pixel_bpp(pixel_format);
    switch (pixel_format) {
        case WEBP_KMP_PIXEL_RGB:
            return WebPPictureImportRGB(picture, pixels, stride);
        case WEBP_KMP_PIXEL_RGBA:
            return WebPPictureImportRGBA(picture, pixels, stride);
        case WEBP_KMP_PIXEL_BGR:
            return WebPPictureImportBGR(picture, pixels, stride);
        case WEBP_KMP_PIXEL_BGRA:
            return WebPPictureImportBGRA(picture, pixels, stride);
        case WEBP_KMP_PIXEL_RGBX:
            return WebPPictureImportRGBX(picture, pixels, stride);
        case WEBP_KMP_PIXEL_BGRX:
            return WebPPictureImportBGRX(picture, pixels, stride);
        default:
            return 0;
    }
}

static int kmp_apply_config(WebPConfig* config, const int32_t* o) {
    if (!WebPConfigInitInternal(config, WEBP_PRESET_DEFAULT, 75.f,
                                WEBP_ENCODER_ABI_VERSION)) {
        return 0;
    }
    config->lossless = o[WEBP_KMP_CFG_LOSSLESS];
    config->quality = kmp_bits_to_float(o[WEBP_KMP_CFG_QUALITY]);
    config->method = o[WEBP_KMP_CFG_METHOD];
    config->image_hint = (WebPImageHint)o[WEBP_KMP_CFG_IMAGE_HINT];
    config->target_size = o[WEBP_KMP_CFG_TARGET_SIZE];
    config->target_PSNR = kmp_bits_to_float(o[WEBP_KMP_CFG_TARGET_PSNR]);
    config->segments = o[WEBP_KMP_CFG_SEGMENTS];
    config->sns_strength = o[WEBP_KMP_CFG_SNS_STRENGTH];
    config->filter_strength = o[WEBP_KMP_CFG_FILTER_STRENGTH];
    config->filter_sharpness = o[WEBP_KMP_CFG_FILTER_SHARPNESS];
    config->filter_type = o[WEBP_KMP_CFG_FILTER_TYPE];
    config->autofilter = o[WEBP_KMP_CFG_AUTOFILTER];
    config->alpha_compression = o[WEBP_KMP_CFG_ALPHA_COMPRESSION];
    config->alpha_filtering = o[WEBP_KMP_CFG_ALPHA_FILTERING];
    config->alpha_quality = o[WEBP_KMP_CFG_ALPHA_QUALITY];
    config->pass = o[WEBP_KMP_CFG_PASS];
    config->show_compressed = o[WEBP_KMP_CFG_SHOW_COMPRESSED];
    config->preprocessing = o[WEBP_KMP_CFG_PREPROCESSING];
    config->partitions = o[WEBP_KMP_CFG_PARTITIONS];
    config->partition_limit = o[WEBP_KMP_CFG_PARTITION_LIMIT];
    config->emulate_jpeg_size = o[WEBP_KMP_CFG_EMULATE_JPEG_SIZE];
    config->thread_level = o[WEBP_KMP_CFG_THREAD_LEVEL];
    config->low_memory = o[WEBP_KMP_CFG_LOW_MEMORY];
    config->near_lossless = o[WEBP_KMP_CFG_NEAR_LOSSLESS];
    config->exact = o[WEBP_KMP_CFG_EXACT];
    config->use_delta_palette = o[WEBP_KMP_CFG_USE_DELTA_PALETTE];
    config->use_sharp_yuv = o[WEBP_KMP_CFG_USE_SHARP_YUV];
    config->qmin = o[WEBP_KMP_CFG_QMIN];
    config->qmax = o[WEBP_KMP_CFG_QMAX];
    return WebPValidateConfig(config);
}

/* ========================================================================= */
/* Versions / features                                                       */
/* ========================================================================= */

int webp_kmp_decoder_version(void) { return WebPGetDecoderVersion(); }
int webp_kmp_encoder_version(void) { return WebPGetEncoderVersion(); }
int webp_kmp_demux_version(void) { return WebPGetDemuxVersion(); }
int webp_kmp_mux_version(void) { return WebPGetMuxVersion(); }

int webp_kmp_get_features(const uint8_t* data, size_t data_size,
                          int* out_width, int* out_height, int* out_has_alpha,
                          int* out_has_animation, int* out_format) {
    if (out_width) *out_width = 0;
    if (out_height) *out_height = 0;
    if (out_has_alpha) *out_has_alpha = 0;
    if (out_has_animation) *out_has_animation = 0;
    if (out_format) *out_format = 0;
    if (data == NULL || out_width == NULL || out_height == NULL ||
        out_has_alpha == NULL || out_has_animation == NULL ||
        out_format == NULL) {
        return VP8_STATUS_INVALID_PARAM;
    }
    WebPBitstreamFeatures features;
    const VP8StatusCode status = WebPGetFeaturesInternal(
        data, data_size, &features, WEBP_DECODER_ABI_VERSION);
    if (status != VP8_STATUS_OK) {
        return (int)status;
    }
    *out_width = features.width;
    *out_height = features.height;
    *out_has_alpha = features.has_alpha;
    *out_has_animation = features.has_animation;
    *out_format = features.format;
    return (int)VP8_STATUS_OK;
}

/* ========================================================================= */
/* Decode                                                                    */
/* ========================================================================= */

uint8_t* webp_kmp_decode(const uint8_t* data, size_t data_size,
                         const int32_t* options,
                         int* out_width, int* out_height, uint64_t* out_size) {
    if (out_width) *out_width = 0;
    if (out_height) *out_height = 0;
    if (out_size) *out_size = 0;
    if (data == NULL || options == NULL || out_width == NULL ||
        out_height == NULL || out_size == NULL) {
        return NULL;
    }
    const int mode = options[WEBP_KMP_DEC_COLOR_MODE];
    const int bpp = kmp_mode_bpp(mode);
    if (bpp <= 0) {
        return NULL;
    }

    WebPDecoderConfig config;
    if (!WebPInitDecoderConfigInternal(&config, WEBP_DECODER_ABI_VERSION)) {
        return NULL;
    }
    config.output.colorspace = (WEBP_CSP_MODE)mode;

    WebPDecoderOptions* const opt = &config.options;
    opt->bypass_filtering = options[WEBP_KMP_DEC_BYPASS_FILTERING];
    opt->no_fancy_upsampling = options[WEBP_KMP_DEC_NO_FANCY_UPSAMPLING];
    if (options[WEBP_KMP_DEC_USE_CROPPING]) {
        opt->use_cropping = 1;
        opt->crop_left = options[WEBP_KMP_DEC_CROP_LEFT];
        opt->crop_top = options[WEBP_KMP_DEC_CROP_TOP];
        opt->crop_width = options[WEBP_KMP_DEC_CROP_WIDTH];
        opt->crop_height = options[WEBP_KMP_DEC_CROP_HEIGHT];
    }
    if (options[WEBP_KMP_DEC_USE_SCALING]) {
        opt->use_scaling = 1;
        opt->scaled_width = options[WEBP_KMP_DEC_SCALED_WIDTH];
        opt->scaled_height = options[WEBP_KMP_DEC_SCALED_HEIGHT];
    }
    opt->use_threads = options[WEBP_KMP_DEC_USE_THREADS];
    opt->dithering_strength = options[WEBP_KMP_DEC_DITHERING_STRENGTH];
    opt->flip = options[WEBP_KMP_DEC_FLIP];
    opt->alpha_dithering_strength =
        options[WEBP_KMP_DEC_ALPHA_DITHERING_STRENGTH];

    if (!WebPValidateDecoderConfig(&config)) {
        WebPFreeDecBuffer(&config.output);
        return NULL;
    }
    if (WebPDecode(data, data_size, &config) != VP8_STATUS_OK) {
        WebPFreeDecBuffer(&config.output);
        return NULL;
    }

    const int width = config.output.width;
    const int height = config.output.height;
    if (width <= 0 || height <= 0 || config.output.u.RGBA.rgba == NULL) {
        WebPFreeDecBuffer(&config.output);
        return NULL;
    }
    const size_t row_bytes = (size_t)width * (size_t)bpp;
    const size_t size = row_bytes * (size_t)height;
    uint8_t* const result = (uint8_t*)WebPMalloc(size);
    if (result == NULL) {
        WebPFreeDecBuffer(&config.output);
        return NULL;
    }
    const uint8_t* const src = config.output.u.RGBA.rgba;
    const int stride = config.output.u.RGBA.stride;
    if (stride == (int)row_bytes) {
        memcpy(result, src, size);
    } else {
        for (int y = 0; y < height; ++y) {
            memcpy(result + (size_t)y * row_bytes,
                   src + (size_t)y * (size_t)stride, row_bytes);
        }
    }
    WebPFreeDecBuffer(&config.output);

    *out_width = width;
    *out_height = height;
    *out_size = size;
    return result;
}

/* ========================================================================= */
/* Encode                                                                    */
/* ========================================================================= */

uint8_t* webp_kmp_encode(const uint8_t* pixels, size_t pixels_size,
                         int width, int height, int pixel_format,
                         const int32_t* options,
                         uint64_t* out_size, int* out_error) {
    if (out_size) *out_size = 0;
    if (out_error) *out_error = 0;
    if (pixels == NULL || options == NULL || width <= 0 || height <= 0) {
        if (out_error) *out_error = VP8_ENC_ERROR_INVALID_CONFIGURATION;
        return NULL;
    }
    const int bpp = kmp_pixel_bpp(pixel_format);
    if (bpp <= 0 ||
        pixels_size < (size_t)width * (size_t)height * (size_t)bpp) {
        if (out_error) *out_error = VP8_ENC_ERROR_BAD_DIMENSION;
        return NULL;
    }

    WebPConfig config;
    if (!kmp_apply_config(&config, options)) {
        if (out_error) *out_error = VP8_ENC_ERROR_INVALID_CONFIGURATION;
        return NULL;
    }

    WebPPicture picture;
    if (!WebPPictureInitInternal(&picture, WEBP_ENCODER_ABI_VERSION)) {
        if (out_error) *out_error = VP8_ENC_ERROR_INVALID_CONFIGURATION;
        return NULL;
    }
    picture.width = width;
    picture.height = height;
    picture.use_argb = 1;

    WebPMemoryWriter writer;
    WebPMemoryWriterInit(&writer);
    picture.writer = WebPMemoryWrite;
    picture.custom_ptr = &writer;

    int ok = kmp_import_picture(&picture, pixels, pixel_format);
    if (ok) {
        ok = WebPEncode(&config, &picture);
    }
    const int error = (int)picture.error_code;
    WebPPictureFree(&picture);
    if (!ok) {
        WebPMemoryWriterClear(&writer);
        if (out_error) *out_error = error;
        return NULL;
    }

    if (out_size) *out_size = writer.size;
    return writer.mem;
}

int webp_kmp_validate_config(const int32_t* options) {
    if (options == NULL) return 0;
    WebPConfig config;
    return kmp_apply_config(&config, options) ? 1 : 0;
}

void webp_kmp_free(void* ptr) {
    if (ptr != NULL) {
        WebPFree(ptr);
    }
}

/* ========================================================================= */
/* Animation encoder                                                         */
/* ========================================================================= */

int64_t webp_kmp_anim_encoder_new(int width, int height,
                                  const int32_t* options) {
    if (options == NULL || width <= 0 || height <= 0 ||
        width > WEBP_MAX_DIMENSION || height > WEBP_MAX_DIMENSION) {
        return 0;
    }
    WebPAnimEncoderOptions enc_options;
    if (!WebPAnimEncoderOptionsInitInternal(&enc_options,
                                            WEBP_MUX_ABI_VERSION)) {
        return 0;
    }
    enc_options.anim_params.bgcolor =
        (uint32_t)options[WEBP_KMP_ENC_BGCOLOR];
    enc_options.anim_params.loop_count = options[WEBP_KMP_ENC_LOOP_COUNT];
    enc_options.minimize_size = options[WEBP_KMP_ENC_MINIMIZE_SIZE];
    enc_options.kmin = options[WEBP_KMP_ENC_KMIN];
    enc_options.kmax = options[WEBP_KMP_ENC_KMAX];
    enc_options.allow_mixed = options[WEBP_KMP_ENC_ALLOW_MIXED];
    enc_options.verbose = options[WEBP_KMP_ENC_VERBOSE];

    WebPAnimEncoder* const enc = WebPAnimEncoderNewInternal(
        width, height, &enc_options, WEBP_MUX_ABI_VERSION);
    return kmp_to_handle(enc);
}

int webp_kmp_anim_encoder_add_frame(int64_t handle, const uint8_t* pixels,
                                    size_t pixels_size, int width, int height,
                                    int pixel_format, int timestamp_ms,
                                    const int32_t* config_options) {
    WebPAnimEncoder* const enc =
        (WebPAnimEncoder*)kmp_from_handle(handle);
    if (enc == NULL || pixels == NULL || config_options == NULL ||
        width <= 0 || height <= 0) {
        return 0;
    }
    const int bpp = kmp_pixel_bpp(pixel_format);
    if (bpp <= 0 ||
        pixels_size < (size_t)width * (size_t)height * (size_t)bpp) {
        return 0;
    }

    WebPConfig config;
    if (!kmp_apply_config(&config, config_options)) {
        return 0;
    }
    WebPPicture picture;
    if (!WebPPictureInitInternal(&picture, WEBP_ENCODER_ABI_VERSION)) {
        return 0;
    }
    picture.width = width;
    picture.height = height;
    picture.use_argb = 1;

    int ok = kmp_import_picture(&picture, pixels, pixel_format);
    if (ok) {
        ok = WebPAnimEncoderAdd(enc, &picture, timestamp_ms, &config);
    }
    WebPPictureFree(&picture);
    return ok ? 1 : 0;
}

int webp_kmp_anim_encoder_finish(int64_t handle, int end_timestamp_ms) {
    WebPAnimEncoder* const enc =
        (WebPAnimEncoder*)kmp_from_handle(handle);
    if (enc == NULL) return 0;
    return WebPAnimEncoderAdd(enc, NULL, end_timestamp_ms, NULL) ? 1 : 0;
}

uint8_t* webp_kmp_anim_encoder_assemble(int64_t handle, uint64_t* out_size) {
    if (out_size) *out_size = 0;
    WebPAnimEncoder* const enc =
        (WebPAnimEncoder*)kmp_from_handle(handle);
    if (enc == NULL || out_size == NULL) return NULL;
    WebPData data;
    WebPDataInit(&data);
    if (!WebPAnimEncoderAssemble(enc, &data)) {
        return NULL;
    }
    if (data.bytes == NULL) {
        return NULL;
    }
    *out_size = data.size;
    return (uint8_t*)data.bytes;
}

const char* webp_kmp_anim_encoder_error(int64_t handle) {
    WebPAnimEncoder* const enc =
        (WebPAnimEncoder*)kmp_from_handle(handle);
    if (enc == NULL) return NULL;
    const char* const error = WebPAnimEncoderGetError(enc);
    return error != NULL ? error : "";
}

int webp_kmp_anim_encoder_set_chunk(int64_t handle, const char* fourcc,
                                    const uint8_t* data, size_t data_size) {
    WebPAnimEncoder* const enc =
        (WebPAnimEncoder*)kmp_from_handle(handle);
    if (enc == NULL || fourcc == NULL || (data == NULL && data_size != 0)) {
        return 0;
    }
    WebPData chunk;
    chunk.bytes = data;
    chunk.size = data_size;
    const WebPMuxError err =
        WebPAnimEncoderSetChunk(enc, fourcc, &chunk, 1);
    return err == WEBP_MUX_OK ? 1 : 0;
}

void webp_kmp_anim_encoder_delete(int64_t handle) {
    WebPAnimEncoder* const enc =
        (WebPAnimEncoder*)kmp_from_handle(handle);
    if (enc != NULL) {
        WebPAnimEncoderDelete(enc);
    }
}

/* ========================================================================= */
/* Animation decoder                                                         */
/* ========================================================================= */

typedef struct KmpAnimDecoder {
    WebPAnimDecoder* decoder;
    uint8_t* data;
    int width;
    int height;
    int color_mode;
} KmpAnimDecoder;

int64_t webp_kmp_anim_decoder_new(const uint8_t* data, size_t data_size,
                                  const int32_t* options) {
    if (data == NULL || data_size == 0) return 0;

    WebPAnimDecoderOptions dec_options;
    if (!WebPAnimDecoderOptionsInitInternal(&dec_options,
                                            WEBP_DEMUX_ABI_VERSION)) {
        return 0;
    }
    if (options != NULL) {
        dec_options.color_mode =
            (WEBP_CSP_MODE)options[WEBP_KMP_DECOPT_COLOR_MODE];
        dec_options.use_threads = options[WEBP_KMP_DECOPT_USE_THREADS];
    }

    uint8_t* const copy = (uint8_t*)WebPMalloc(data_size);
    if (copy == NULL) return 0;
    memcpy(copy, data, data_size);

    WebPData webp_data;
    webp_data.bytes = copy;
    webp_data.size = data_size;

    WebPAnimDecoder* const decoder = WebPAnimDecoderNewInternal(
        &webp_data, &dec_options, WEBP_DEMUX_ABI_VERSION);
    if (decoder == NULL) {
        WebPFree(copy);
        return 0;
    }
    WebPAnimInfo info;
    if (!WebPAnimDecoderGetInfo(decoder, &info)) {
        WebPAnimDecoderDelete(decoder);
        WebPFree(copy);
        return 0;
    }
    KmpAnimDecoder* const wrapper =
        (KmpAnimDecoder*)malloc(sizeof(KmpAnimDecoder));
    if (wrapper == NULL) {
        WebPAnimDecoderDelete(decoder);
        WebPFree(copy);
        return 0;
    }
    wrapper->decoder = decoder;
    wrapper->data = copy;
    wrapper->width = (int)info.canvas_width;
    wrapper->height = (int)info.canvas_height;
    wrapper->color_mode = (int)dec_options.color_mode;
    return kmp_to_handle(wrapper);
}

int webp_kmp_anim_decoder_get_info(int64_t handle, int* out_canvas_width,
                                   int* out_canvas_height, int* out_loop_count,
                                   int* out_bgcolor, int* out_frame_count) {
    if (out_canvas_width) *out_canvas_width = 0;
    if (out_canvas_height) *out_canvas_height = 0;
    if (out_loop_count) *out_loop_count = 0;
    if (out_bgcolor) *out_bgcolor = 0;
    if (out_frame_count) *out_frame_count = 0;
    KmpAnimDecoder* const wrapper =
        (KmpAnimDecoder*)kmp_from_handle(handle);
    if (wrapper == NULL || wrapper->decoder == NULL ||
        out_canvas_width == NULL || out_canvas_height == NULL ||
        out_loop_count == NULL || out_bgcolor == NULL ||
        out_frame_count == NULL) {
        return 0;
    }
    WebPAnimInfo info;
    if (!WebPAnimDecoderGetInfo(wrapper->decoder, &info)) {
        return 0;
    }
    *out_canvas_width = (int)info.canvas_width;
    *out_canvas_height = (int)info.canvas_height;
    *out_loop_count = (int)info.loop_count;
    *out_bgcolor = (int)info.bgcolor;
    *out_frame_count = (int)info.frame_count;
    return 1;
}

int webp_kmp_anim_decoder_has_more(int64_t handle) {
    KmpAnimDecoder* const wrapper =
        (KmpAnimDecoder*)kmp_from_handle(handle);
    if (wrapper == NULL || wrapper->decoder == NULL) return 0;
    return WebPAnimDecoderHasMoreFrames(wrapper->decoder) ? 1 : 0;
}

const uint8_t* webp_kmp_anim_decoder_next(int64_t handle, int* out_timestamp,
                                          uint64_t* out_size) {
    if (out_timestamp) *out_timestamp = 0;
    if (out_size) *out_size = 0;
    KmpAnimDecoder* const wrapper =
        (KmpAnimDecoder*)kmp_from_handle(handle);
    if (wrapper == NULL || wrapper->decoder == NULL ||
        out_timestamp == NULL || out_size == NULL) {
        return NULL;
    }
    const int bpp = kmp_mode_bpp(wrapper->color_mode);
    if (bpp <= 0) return NULL;
    uint8_t* buffer = NULL;
    int timestamp = 0;
    if (!WebPAnimDecoderGetNext(wrapper->decoder, &buffer, &timestamp)) {
        return NULL;
    }
    if (buffer == NULL) return NULL;
    *out_timestamp = timestamp;
    *out_size = (size_t)wrapper->width * (size_t)wrapper->height *
                (size_t)bpp;
    return buffer;
}

void webp_kmp_anim_decoder_reset(int64_t handle) {
    KmpAnimDecoder* const wrapper =
        (KmpAnimDecoder*)kmp_from_handle(handle);
    if (wrapper != NULL && wrapper->decoder != NULL) {
        WebPAnimDecoderReset(wrapper->decoder);
    }
}

void webp_kmp_anim_decoder_delete(int64_t handle) {
    KmpAnimDecoder* const wrapper =
        (KmpAnimDecoder*)kmp_from_handle(handle);
    if (wrapper == NULL) return;
    if (wrapper->decoder != NULL) {
        WebPAnimDecoderDelete(wrapper->decoder);
    }
    if (wrapper->data != NULL) {
        WebPFree(wrapper->data);
    }
    free(wrapper);
}

/* ========================================================================= */
/* Demuxer                                                                   */
/* ========================================================================= */

typedef struct KmpDemuxer {
    WebPDemuxer* demuxer;
    uint8_t* data;
} KmpDemuxer;

int64_t webp_kmp_demuxer_new(const uint8_t* data, size_t data_size) {
    if (data == NULL || data_size == 0) return 0;
    uint8_t* const copy = (uint8_t*)WebPMalloc(data_size);
    if (copy == NULL) return 0;
    memcpy(copy, data, data_size);

    WebPData webp_data;
    webp_data.bytes = copy;
    webp_data.size = data_size;

    WebPDemuxer* const demuxer = WebPDemuxInternal(
        &webp_data, 0, NULL, WEBP_DEMUX_ABI_VERSION);
    if (demuxer == NULL) {
        WebPFree(copy);
        return 0;
    }
    KmpDemuxer* const wrapper = (KmpDemuxer*)malloc(sizeof(KmpDemuxer));
    if (wrapper == NULL) {
        WebPDemuxDelete(demuxer);
        WebPFree(copy);
        return 0;
    }
    wrapper->demuxer = demuxer;
    wrapper->data = copy;
    return kmp_to_handle(wrapper);
}

int webp_kmp_demuxer_info(int64_t handle, int* out_format_flags,
                          int* out_canvas_width, int* out_canvas_height,
                          int* out_loop_count, int* out_background_color,
                          int* out_frame_count) {
    if (out_format_flags) *out_format_flags = 0;
    if (out_canvas_width) *out_canvas_width = 0;
    if (out_canvas_height) *out_canvas_height = 0;
    if (out_loop_count) *out_loop_count = 0;
    if (out_background_color) *out_background_color = 0;
    if (out_frame_count) *out_frame_count = 0;
    KmpDemuxer* const wrapper = (KmpDemuxer*)kmp_from_handle(handle);
    if (wrapper == NULL || wrapper->demuxer == NULL ||
        out_format_flags == NULL || out_canvas_width == NULL ||
        out_canvas_height == NULL || out_loop_count == NULL ||
        out_background_color == NULL || out_frame_count == NULL) {
        return 0;
    }
    *out_format_flags =
        (int)WebPDemuxGetI(wrapper->demuxer, WEBP_FF_FORMAT_FLAGS);
    *out_canvas_width =
        (int)WebPDemuxGetI(wrapper->demuxer, WEBP_FF_CANVAS_WIDTH);
    *out_canvas_height =
        (int)WebPDemuxGetI(wrapper->demuxer, WEBP_FF_CANVAS_HEIGHT);
    *out_loop_count =
        (int)WebPDemuxGetI(wrapper->demuxer, WEBP_FF_LOOP_COUNT);
    *out_background_color =
        (int)WebPDemuxGetI(wrapper->demuxer, WEBP_FF_BACKGROUND_COLOR);
    *out_frame_count =
        (int)WebPDemuxGetI(wrapper->demuxer, WEBP_FF_FRAME_COUNT);
    return 1;
}

int webp_kmp_demuxer_frame_info(int64_t handle, int frame_number,
                                int* out_x, int* out_y, int* out_width,
                                int* out_height, int* out_duration_ms,
                                int* out_dispose, int* out_blend,
                                int* out_has_alpha, int* out_complete) {
    if (out_x) *out_x = 0;
    if (out_y) *out_y = 0;
    if (out_width) *out_width = 0;
    if (out_height) *out_height = 0;
    if (out_duration_ms) *out_duration_ms = 0;
    if (out_dispose) *out_dispose = 0;
    if (out_blend) *out_blend = 0;
    if (out_has_alpha) *out_has_alpha = 0;
    if (out_complete) *out_complete = 0;
    KmpDemuxer* const wrapper = (KmpDemuxer*)kmp_from_handle(handle);
    if (wrapper == NULL || wrapper->demuxer == NULL || out_x == NULL ||
        out_y == NULL || out_width == NULL || out_height == NULL ||
        out_duration_ms == NULL || out_dispose == NULL || out_blend == NULL ||
        out_has_alpha == NULL || out_complete == NULL) {
        return 0;
    }
    WebPIterator iter;
    memset(&iter, 0, sizeof(iter));
    if (!WebPDemuxGetFrame(wrapper->demuxer, frame_number, &iter)) {
        return 0;
    }
    *out_x = iter.x_offset;
    *out_y = iter.y_offset;
    *out_width = iter.width;
    *out_height = iter.height;
    *out_duration_ms = iter.duration;
    *out_dispose = (int)iter.dispose_method;
    *out_blend = (int)iter.blend_method;
    *out_has_alpha = iter.has_alpha;
    *out_complete = iter.complete;
    WebPDemuxReleaseIterator(&iter);
    return 1;
}

const uint8_t* webp_kmp_demuxer_chunk(int64_t handle, const char* fourcc,
                                      uint64_t* out_size) {
    if (out_size) *out_size = 0;
    KmpDemuxer* const wrapper = (KmpDemuxer*)kmp_from_handle(handle);
    if (wrapper == NULL || wrapper->demuxer == NULL || fourcc == NULL ||
        out_size == NULL) {
        return NULL;
    }
    char id[4];
    memcpy(id, fourcc, 4);
    WebPChunkIterator iter;
    memset(&iter, 0, sizeof(iter));
    if (!WebPDemuxGetChunk(wrapper->demuxer, id, 1, &iter)) {
        return NULL;
    }
    const uint8_t* const bytes = iter.chunk.bytes;
    *out_size = iter.chunk.size;
    WebPDemuxReleaseChunkIterator(&iter);
    return bytes;
}

void webp_kmp_demuxer_delete(int64_t handle) {
    KmpDemuxer* const wrapper = (KmpDemuxer*)kmp_from_handle(handle);
    if (wrapper == NULL) return;
    if (wrapper->demuxer != NULL) {
        WebPDemuxDelete(wrapper->demuxer);
    }
    if (wrapper->data != NULL) {
        WebPFree(wrapper->data);
    }
    free(wrapper);
}
