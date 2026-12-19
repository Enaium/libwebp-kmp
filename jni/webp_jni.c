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
 * JNI bridge for the JVM / Android-JVM targets. Every function maps 1:1 to an
 * `external fun` on the Kotlin `cn.enaium.webp.Jni` object and forwards to the
 * flat C bridge (bridge/webp_kmp_bridge.h).
 */

#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

#include "webp_kmp_bridge.h"

_Static_assert(sizeof(jint) == sizeof(int32_t), "jint must be 32-bit");

#define WEBP_JNI_FUNC(ret) JNIEXPORT ret JNICALL
#define WEBP_JNI_NAME(name) Java_cn_enaium_webp_Jni_##name

/* ========================================================================= */
/* Marshaling helpers                                                        */
/* ========================================================================= */

static int jni_check_int_array(JNIEnv* env, jintArray array, jsize count) {
    return array != NULL && (*env)->GetArrayLength(env, array) >= count;
}

static int jni_read_options(JNIEnv* env, jintArray array, jint* out,
                            jsize count) {
    memset(out, 0, sizeof(jint) * (size_t)count);
    if (!jni_check_int_array(env, array, count)) return 0;
    (*env)->GetIntArrayRegion(env, array, 0, count, out);
    return !(*env)->ExceptionCheck(env);
}

typedef struct JniBytes {
    jbyteArray array;
    jbyte* data;
    jsize size;
} JniBytes;

static int jni_get_bytes(JNIEnv* env, jbyteArray array, JniBytes* out) {
    out->array = array;
    if (array == NULL) {
        out->data = NULL;
        out->size = 0;
        return 1;
    }
    out->size = (*env)->GetArrayLength(env, array);
    if (out->size == 0) {
        out->data = NULL;
        return 1;
    }
    out->data = (*env)->GetByteArrayElements(env, array, NULL);
    return out->data != NULL;
}

static void jni_release_bytes(JNIEnv* env, JniBytes* bytes) {
    if (bytes->array != NULL && bytes->data != NULL) {
        (*env)->ReleaseByteArrayElements(env, bytes->array, bytes->data,
                                         JNI_ABORT);
    }
}

static jbyteArray jni_new_bytes(JNIEnv* env, const uint8_t* data,
                                size_t size) {
    if (size > 0x7FFFFFFFu) return NULL;
    const jsize length = (jsize)size;
    jbyteArray array = (*env)->NewByteArray(env, length);
    if (array != NULL && length > 0 && data != NULL) {
        (*env)->SetByteArrayRegion(env, array, 0, length,
                                   (const jbyte*)data);
    }
    return array;
}

static int jni_set_ints(JNIEnv* env, jintArray array, const jint* values,
                        jsize count) {
    if (!jni_check_int_array(env, array, count)) return 0;
    (*env)->SetIntArrayRegion(env, array, 0, count, values);
    return !(*env)->ExceptionCheck(env);
}

static int jni_read_fourcc(JNIEnv* env, jstring string, char out[4]) {
    if (string == NULL) return 0;
    const char* const utf = (*env)->GetStringUTFChars(env, string, NULL);
    if (utf == NULL) return 0;
    const size_t len = strlen(utf);
    int ok = 0;
    if (len == 4) {
        memcpy(out, utf, 4);
        ok = 1;
    }
    (*env)->ReleaseStringUTFChars(env, string, utf);
    return ok;
}

/* Converts standard UTF-8 (including 4-byte sequences) to a Java String. */
static jstring jni_utf8_to_string(JNIEnv* env, const char* s) {
    if (s == NULL) return NULL;
    const size_t length = strlen(s);
    if (length > 0x3FFFFFFFu) return NULL;
    jchar* const out =
        (jchar*)malloc(sizeof(jchar) * (length + 1));
    if (out == NULL) return NULL;
    size_t count = 0;
    const unsigned char* p = (const unsigned char*)s;
    while (*p != 0) {
        uint32_t cp;
        const unsigned char c = *p++;
        if (c < 0x80u) {
            cp = c;
        } else if ((c & 0xE0u) == 0xC0u && p[0] != 0 &&
                   (p[0] & 0xC0u) == 0x80u) {
            cp = ((c & 0x1Fu) << 6) | (p[0] & 0x3Fu);
            p += 1;
        } else if ((c & 0xF0u) == 0xE0u && p[0] != 0 &&
                   (p[0] & 0xC0u) == 0x80u && p[1] != 0 &&
                   (p[1] & 0xC0u) == 0x80u) {
            cp = ((c & 0x0Fu) << 12) | ((p[0] & 0x3Fu) << 6) |
                 (p[1] & 0x3Fu);
            p += 2;
        } else if ((c & 0xF8u) == 0xF0u && p[0] != 0 &&
                   (p[0] & 0xC0u) == 0x80u && p[1] != 0 &&
                   (p[1] & 0xC0u) == 0x80u && p[2] != 0 &&
                   (p[2] & 0xC0u) == 0x80u) {
            cp = ((c & 0x07u) << 18) | ((p[0] & 0x3Fu) << 12) |
                 ((p[1] & 0x3Fu) << 6) | (p[2] & 0x3Fu);
            p += 3;
        } else {
            cp = 0xFFFDu;
        }
        if (cp >= 0xD800u && cp <= 0xDFFFu) {
            cp = 0xFFFDu;
        }
        if (cp <= 0xFFFFu) {
            out[count++] = (jchar)cp;
        } else {
            cp -= 0x10000u;
            out[count++] = (jchar)(0xD800u + (cp >> 10));
            out[count++] = (jchar)(0xDC00u + (cp & 0x3FFu));
        }
    }
    jstring result = (*env)->NewString(env, out, (jsize)count);
    free(out);
    return result;
}

/* ========================================================================= */
/* Versions / features                                                       */
/* ========================================================================= */

WEBP_JNI_FUNC(jint)
WEBP_JNI_NAME(decoderVersion)(JNIEnv* env, jclass cls) {
    (void)env;
    (void)cls;
    return (jint)webp_kmp_decoder_version();
}

WEBP_JNI_FUNC(jint)
WEBP_JNI_NAME(encoderVersion)(JNIEnv* env, jclass cls) {
    (void)env;
    (void)cls;
    return (jint)webp_kmp_encoder_version();
}

WEBP_JNI_FUNC(jint)
WEBP_JNI_NAME(demuxVersion)(JNIEnv* env, jclass cls) {
    (void)env;
    (void)cls;
    return (jint)webp_kmp_demux_version();
}

WEBP_JNI_FUNC(jint)
WEBP_JNI_NAME(muxVersion)(JNIEnv* env, jclass cls) {
    (void)env;
    (void)cls;
    return (jint)webp_kmp_mux_version();
}

WEBP_JNI_FUNC(jint)
WEBP_JNI_NAME(getFeatures)(JNIEnv* env, jclass cls, jbyteArray data,
                           jintArray out) {
    (void)cls;
    if (data == NULL || !jni_check_int_array(env, out, 5)) return 1;
    JniBytes bytes;
    if (!jni_get_bytes(env, data, &bytes)) return 1;
    int width = 0, height = 0, has_alpha = 0, has_animation = 0, format = 0;
    const int status = webp_kmp_get_features(
        (const uint8_t*)bytes.data, (size_t)bytes.size, &width, &height,
        &has_alpha, &has_animation, &format);
    jni_release_bytes(env, &bytes);
    if (status == 0) {
        const jint values[5] = {width, height, has_alpha, has_animation,
                                format};
        if (!jni_set_ints(env, out, values, 5)) return 1;
    }
    return (jint)status;
}

/* ========================================================================= */
/* Decode                                                                    */
/* ========================================================================= */

WEBP_JNI_FUNC(jbyteArray)
WEBP_JNI_NAME(decode)(JNIEnv* env, jclass cls, jbyteArray data,
                      jintArray options, jintArray out) {
    (void)cls;
    if (data == NULL || !jni_check_int_array(env, out, 3)) return NULL;
    jint opts[WEBP_KMP_DEC_OPTION_COUNT];
    if (!jni_read_options(env, options, opts, WEBP_KMP_DEC_OPTION_COUNT)) {
        return NULL;
    }
    JniBytes bytes;
    if (!jni_get_bytes(env, data, &bytes)) return NULL;

    int width = 0, height = 0;
    uint64_t size = 0;
    uint8_t* const result = webp_kmp_decode(
        (const uint8_t*)bytes.data, (size_t)bytes.size,
        (const int32_t*)opts, &width, &height, &size);
    jni_release_bytes(env, &bytes);
    if (result == NULL) return NULL;

    jbyteArray array = jni_new_bytes(env, result, (size_t)size);
    webp_kmp_free(result);
    if (array != NULL) {
        const jint values[3] = {width, height, (jint)size};
        if (!jni_set_ints(env, out, values, 3)) {
            (*env)->DeleteLocalRef(env, array);
            return NULL;
        }
    }
    return array;
}

/* ========================================================================= */
/* Encode                                                                    */
/* ========================================================================= */

WEBP_JNI_FUNC(jbyteArray)
WEBP_JNI_NAME(encode)(JNIEnv* env, jclass cls, jbyteArray pixels, jint width,
                      jint height, jint pixel_format, jintArray options,
                      jintArray out_error) {
    (void)cls;
    if (pixels == NULL || !jni_check_int_array(env, out_error, 1)) return NULL;
    jint opts[WEBP_KMP_CFG_OPTION_COUNT];
    if (!jni_read_options(env, options, opts, WEBP_KMP_CFG_OPTION_COUNT)) {
        return NULL;
    }
    JniBytes bytes;
    if (!jni_get_bytes(env, pixels, &bytes)) return NULL;

    uint64_t size = 0;
    int error = 0;
    uint8_t* const result = webp_kmp_encode(
        (const uint8_t*)bytes.data, (size_t)bytes.size, width, height,
        pixel_format, (const int32_t*)opts, &size, &error);
    jni_release_bytes(env, &bytes);

    const jint error_value = error;
    if (!jni_set_ints(env, out_error, &error_value, 1)) {
        if (result != NULL) webp_kmp_free(result);
        return NULL;
    }
    if (result == NULL) return NULL;

    jbyteArray array = jni_new_bytes(env, result, (size_t)size);
    webp_kmp_free(result);
    return array;
}

WEBP_JNI_FUNC(jboolean)
WEBP_JNI_NAME(validateConfig)(JNIEnv* env, jclass cls, jintArray options) {
    (void)cls;
    jint opts[WEBP_KMP_CFG_OPTION_COUNT];
    if (!jni_read_options(env, options, opts, WEBP_KMP_CFG_OPTION_COUNT)) {
        return JNI_FALSE;
    }
    return webp_kmp_validate_config((const int32_t*)opts) ? JNI_TRUE
                                                         : JNI_FALSE;
}

/* ========================================================================= */
/* Animation encoder                                                         */
/* ========================================================================= */

WEBP_JNI_FUNC(jlong)
WEBP_JNI_NAME(animEncoderNew)(JNIEnv* env, jclass cls, jint width,
                              jint height, jintArray options) {
    (void)cls;
    jint opts[WEBP_KMP_ENC_OPTION_COUNT];
    if (!jni_read_options(env, options, opts, WEBP_KMP_ENC_OPTION_COUNT)) {
        return 0;
    }
    return (jlong)webp_kmp_anim_encoder_new(width, height,
                                            (const int32_t*)opts);
}

WEBP_JNI_FUNC(jboolean)
WEBP_JNI_NAME(animEncoderAddFrame)(JNIEnv* env, jclass cls, jlong handle,
                                   jbyteArray pixels, jint width, jint height,
                                   jint pixel_format, jint timestamp_ms,
                                   jintArray config_options) {
    (void)cls;
    if (pixels == NULL) return JNI_FALSE;
    jint opts[WEBP_KMP_CFG_OPTION_COUNT];
    if (!jni_read_options(env, config_options, opts,
                          WEBP_KMP_CFG_OPTION_COUNT)) {
        return JNI_FALSE;
    }
    JniBytes bytes;
    if (!jni_get_bytes(env, pixels, &bytes)) return JNI_FALSE;
    const int ok = webp_kmp_anim_encoder_add_frame(
        (int64_t)handle, (const uint8_t*)bytes.data, (size_t)bytes.size,
        width, height, pixel_format, timestamp_ms, (const int32_t*)opts);
    jni_release_bytes(env, &bytes);
    return ok ? JNI_TRUE : JNI_FALSE;
}

WEBP_JNI_FUNC(jboolean)
WEBP_JNI_NAME(animEncoderFinish)(JNIEnv* env, jclass cls, jlong handle,
                                 jint end_timestamp_ms) {
    (void)env;
    (void)cls;
    return webp_kmp_anim_encoder_finish((int64_t)handle, end_timestamp_ms)
               ? JNI_TRUE
               : JNI_FALSE;
}

WEBP_JNI_FUNC(jbyteArray)
WEBP_JNI_NAME(animEncoderAssemble)(JNIEnv* env, jclass cls, jlong handle) {
    (void)cls;
    uint64_t size = 0;
    uint8_t* const result =
        webp_kmp_anim_encoder_assemble((int64_t)handle, &size);
    if (result == NULL) return NULL;
    jbyteArray array = jni_new_bytes(env, result, (size_t)size);
    webp_kmp_free(result);
    return array;
}

WEBP_JNI_FUNC(jstring)
WEBP_JNI_NAME(animEncoderError)(JNIEnv* env, jclass cls, jlong handle) {
    (void)cls;
    const char* const error =
        webp_kmp_anim_encoder_error((int64_t)handle);
    return jni_utf8_to_string(env, error);
}

WEBP_JNI_FUNC(jboolean)
WEBP_JNI_NAME(animEncoderSetChunk)(JNIEnv* env, jclass cls, jlong handle,
                                   jstring fourcc, jbyteArray data) {
    (void)cls;
    char id[4];
    if (!jni_read_fourcc(env, fourcc, id)) return JNI_FALSE;
    JniBytes bytes;
    if (!jni_get_bytes(env, data, &bytes)) return JNI_FALSE;
    const int ok = webp_kmp_anim_encoder_set_chunk(
        (int64_t)handle, id, (const uint8_t*)bytes.data,
        (size_t)bytes.size);
    jni_release_bytes(env, &bytes);
    return ok ? JNI_TRUE : JNI_FALSE;
}

WEBP_JNI_FUNC(void)
WEBP_JNI_NAME(animEncoderDelete)(JNIEnv* env, jclass cls, jlong handle) {
    (void)env;
    (void)cls;
    webp_kmp_anim_encoder_delete((int64_t)handle);
}

/* ========================================================================= */
/* Animation decoder                                                         */
/* ========================================================================= */

WEBP_JNI_FUNC(jlong)
WEBP_JNI_NAME(animDecoderNew)(JNIEnv* env, jclass cls, jbyteArray data,
                              jintArray options) {
    (void)cls;
    if (data == NULL) return 0;
    jint opts[WEBP_KMP_DECOPT_OPTION_COUNT];
    if (!jni_read_options(env, options, opts,
                          WEBP_KMP_DECOPT_OPTION_COUNT)) {
        return 0;
    }
    JniBytes bytes;
    if (!jni_get_bytes(env, data, &bytes)) return 0;
    const int64_t handle = webp_kmp_anim_decoder_new(
        (const uint8_t*)bytes.data, (size_t)bytes.size,
        (const int32_t*)opts);
    jni_release_bytes(env, &bytes);
    return (jlong)handle;
}

WEBP_JNI_FUNC(jboolean)
WEBP_JNI_NAME(animDecoderInfo)(JNIEnv* env, jclass cls, jlong handle,
                               jintArray out) {
    (void)cls;
    if (!jni_check_int_array(env, out, 5)) return JNI_FALSE;
    int canvas_width = 0, canvas_height = 0, loop_count = 0, bgcolor = 0,
        frame_count = 0;
    if (!webp_kmp_anim_decoder_get_info(
            (int64_t)handle, &canvas_width, &canvas_height, &loop_count,
            &bgcolor, &frame_count)) {
        return JNI_FALSE;
    }
    const jint values[5] = {canvas_width, canvas_height, loop_count, bgcolor,
                            frame_count};
    return jni_set_ints(env, out, values, 5) ? JNI_TRUE : JNI_FALSE;
}

WEBP_JNI_FUNC(jboolean)
WEBP_JNI_NAME(animDecoderHasMore)(JNIEnv* env, jclass cls, jlong handle) {
    (void)env;
    (void)cls;
    return webp_kmp_anim_decoder_has_more((int64_t)handle) ? JNI_TRUE
                                                           : JNI_FALSE;
}

WEBP_JNI_FUNC(jbyteArray)
WEBP_JNI_NAME(animDecoderNext)(JNIEnv* env, jclass cls, jlong handle,
                               jintArray out) {
    (void)cls;
    if (!jni_check_int_array(env, out, 2)) return NULL;
    int timestamp = 0;
    uint64_t size = 0;
    const uint8_t* const buffer = webp_kmp_anim_decoder_next(
        (int64_t)handle, &timestamp, &size);
    if (buffer == NULL) return NULL;
    jbyteArray array = jni_new_bytes(env, buffer, (size_t)size);
    if (array != NULL) {
        const jint values[2] = {timestamp, (jint)size};
        if (!jni_set_ints(env, out, values, 2)) {
            (*env)->DeleteLocalRef(env, array);
            return NULL;
        }
    }
    return array;
}

WEBP_JNI_FUNC(void)
WEBP_JNI_NAME(animDecoderReset)(JNIEnv* env, jclass cls, jlong handle) {
    (void)env;
    (void)cls;
    webp_kmp_anim_decoder_reset((int64_t)handle);
}

WEBP_JNI_FUNC(void)
WEBP_JNI_NAME(animDecoderDelete)(JNIEnv* env, jclass cls, jlong handle) {
    (void)env;
    (void)cls;
    webp_kmp_anim_decoder_delete((int64_t)handle);
}

/* ========================================================================= */
/* Demuxer                                                                   */
/* ========================================================================= */

WEBP_JNI_FUNC(jlong)
WEBP_JNI_NAME(demuxerNew)(JNIEnv* env, jclass cls, jbyteArray data) {
    (void)cls;
    if (data == NULL) return 0;
    JniBytes bytes;
    if (!jni_get_bytes(env, data, &bytes)) return 0;
    const int64_t handle = webp_kmp_demuxer_new(
        (const uint8_t*)bytes.data, (size_t)bytes.size);
    jni_release_bytes(env, &bytes);
    return (jlong)handle;
}

WEBP_JNI_FUNC(jboolean)
WEBP_JNI_NAME(demuxerInfo)(JNIEnv* env, jclass cls, jlong handle,
                           jintArray out) {
    (void)cls;
    if (!jni_check_int_array(env, out, 6)) return JNI_FALSE;
    int format_flags = 0, canvas_width = 0, canvas_height = 0, loop_count = 0,
        background_color = 0, frame_count = 0;
    if (!webp_kmp_demuxer_info(
            (int64_t)handle, &format_flags, &canvas_width, &canvas_height,
            &loop_count, &background_color, &frame_count)) {
        return JNI_FALSE;
    }
    const jint values[6] = {format_flags, canvas_width, canvas_height,
                            loop_count, background_color, frame_count};
    return jni_set_ints(env, out, values, 6) ? JNI_TRUE : JNI_FALSE;
}

WEBP_JNI_FUNC(jboolean)
WEBP_JNI_NAME(demuxerFrameInfo)(JNIEnv* env, jclass cls, jlong handle,
                                jint frame_number, jintArray out) {
    (void)cls;
    if (!jni_check_int_array(env, out, 9)) return JNI_FALSE;
    int x = 0, y = 0, width = 0, height = 0, duration_ms = 0, dispose = 0,
        blend = 0, has_alpha = 0, complete = 0;
    if (!webp_kmp_demuxer_frame_info(
            (int64_t)handle, frame_number, &x, &y, &width, &height,
            &duration_ms, &dispose, &blend, &has_alpha, &complete)) {
        return JNI_FALSE;
    }
    const jint values[9] = {x, y, width, height, duration_ms, dispose, blend,
                            has_alpha, complete};
    return jni_set_ints(env, out, values, 9) ? JNI_TRUE : JNI_FALSE;
}

WEBP_JNI_FUNC(jbyteArray)
WEBP_JNI_NAME(demuxerChunk)(JNIEnv* env, jclass cls, jlong handle,
                            jstring fourcc) {
    (void)cls;
    char id[4];
    if (!jni_read_fourcc(env, fourcc, id)) return NULL;
    uint64_t size = 0;
    const uint8_t* const data =
        webp_kmp_demuxer_chunk((int64_t)handle, id, &size);
    if (data == NULL) return NULL;
    return jni_new_bytes(env, data, (size_t)size);
}

WEBP_JNI_FUNC(void)
WEBP_JNI_NAME(demuxerDelete)(JNIEnv* env, jclass cls, jlong handle) {
    (void)env;
    (void)cls;
    webp_kmp_demuxer_delete((int64_t)handle);
}
