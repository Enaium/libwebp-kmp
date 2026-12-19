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
 * Glue between the Emscripten-compiled libwebp module (webp_wasm.js) and
 * Kotlin/Wasm. Instantiates the module and exposes every webp_kmp_* bridge
 * operation as a global so Kotlin's external declarations can call them.
 *
 * Marshaling conventions:
 *   - Kotlin passes Int8Array/Int32Array views; the glue copies them into the
 *     Emscripten heap for the duration of the call and frees them afterwards;
 *   - scalar results and out-parameters are written into the global
 *     webpKmpResultI32 scratch array, read by Kotlin via webpKmpResultI32Get;
 *   - byte-array results are copied into the global webpKmpResultBytes slot,
 *     read by Kotlin via webpKmpResultBytesGet().
 */

export async function initWebpKmp(options = {}) {
    const mod = await import('./webp_wasm.js');
    const loadWebP = typeof mod.default === 'function' ? mod.default : mod;
    const Module = await loadWebP({});

    const malloc = Module._malloc;
    const free = Module._free;
    const scratch = malloc(64);
    const R32 = new Int32Array(16);
    let resultBytes = new Int8Array(0);

    globalThis.webpKmpResultI32Get = (index) => R32[index];
    globalThis.webpKmpResultBytesGet = () => resultBytes;

    const writeBytes = (bytes) => {
        if (!bytes || bytes.byteLength === 0) return 0;
        const p = malloc(bytes.byteLength);
        Module.HEAPU8.set(bytes, p);
        return p;
    };

    const writeI32 = (values) => {
        if (!values || values.length === 0) return 0;
        const p = malloc(values.byteLength);
        Module.HEAP32.set(values, p >> 2);
        return p;
    };

    const freePtr = (p) => {
        if (p) free(p);
    };

    const readOut = (offset) => Module.HEAP32[(scratch >> 2) + offset];

    const setResult = (ptr, size) => {
        if (ptr && size > 0) {
            const copy = Module.HEAPU8.slice(ptr, ptr + size);
            resultBytes = new Int8Array(copy.buffer, copy.byteOffset, copy.byteLength);
        } else {
            resultBytes = new Int8Array(0);
        }
    };

    const allocStr = (s) => {
        if (s === null || s === undefined) return 0;
        const bytes = Module.lengthBytesUTF8(s) + 1;
        const p = malloc(bytes);
        Module.stringToUTF8(s, p, bytes);
        return p;
    };

    /* ------------------------------------------------------------------
     * Versions / features
     * ------------------------------------------------------------------ */
    globalThis.webp_kmp_decoder_version = () => Module._webp_wasm_decoder_version();
    globalThis.webp_kmp_encoder_version = () => Module._webp_wasm_encoder_version();
    globalThis.webp_kmp_demux_version = () => Module._webp_wasm_demux_version();
    globalThis.webp_kmp_mux_version = () => Module._webp_wasm_mux_version();

    globalThis.webp_kmp_get_features = (data) => {
        const dp = writeBytes(data);
        const r = Module._webp_wasm_get_features(
            dp, data.byteLength, scratch, scratch + 4, scratch + 8,
            scratch + 12, scratch + 16,
        );
        if (r === 0) {
            R32[0] = readOut(0);
            R32[1] = readOut(1);
            R32[2] = readOut(2);
            R32[3] = readOut(3);
            R32[4] = readOut(4);
        }
        freePtr(dp);
        return r;
    };

    /* ------------------------------------------------------------------
     * Decode / encode
     * ------------------------------------------------------------------ */
    globalThis.webp_kmp_decode = (data, options) => {
        const dp = writeBytes(data);
        const op = writeI32(options);
        const p = Module._webp_wasm_decode(
            dp, data.byteLength, op, scratch, scratch + 4, scratch + 8,
        );
        let ok = 0;
        if (p) {
            const size = readOut(2);
            R32[0] = readOut(0);
            R32[1] = readOut(1);
            setResult(p, size);
            Module._webp_wasm_free(p);
            ok = 1;
        }
        freePtr(dp);
        freePtr(op);
        return ok;
    };

    globalThis.webp_kmp_encode = (pixels, width, height, pixelFormat, options) => {
        const pp = writeBytes(pixels);
        const op = writeI32(options);
        const p = Module._webp_wasm_encode(
            pp, pixels.byteLength, width, height, pixelFormat, op,
            scratch, scratch + 4,
        );
        const size = readOut(0);
        R32[0] = readOut(1);
        let ok = 0;
        if (p) {
            setResult(p, size);
            Module._webp_wasm_free(p);
            ok = 1;
        }
        freePtr(pp);
        freePtr(op);
        return ok;
    };

    globalThis.webp_kmp_validate_config = (options) => {
        const op = writeI32(options);
        const r = Module._webp_wasm_validate_config(op);
        freePtr(op);
        return r;
    };

    /* ------------------------------------------------------------------
     * Animation encoder
     * ------------------------------------------------------------------ */
    globalThis.webp_kmp_anim_encoder_new = (width, height, options) => {
        const op = writeI32(options);
        const handle = Module._webp_wasm_anim_encoder_new(width, height, op);
        freePtr(op);
        return handle;
    };

    globalThis.webp_kmp_anim_encoder_add_frame = (
        handle, pixels, width, height, pixelFormat, timestampMs, configOptions,
    ) => {
        const pp = writeBytes(pixels);
        const cp = writeI32(configOptions);
        const r = Module._webp_wasm_anim_encoder_add_frame(
            handle, pp, pixels.byteLength, width, height, pixelFormat,
            timestampMs, cp,
        );
        freePtr(pp);
        freePtr(cp);
        return r;
    };

    globalThis.webp_kmp_anim_encoder_finish = (handle, endTimestampMs) =>
        Module._webp_wasm_anim_encoder_finish(handle, endTimestampMs);

    globalThis.webp_kmp_anim_encoder_assemble = (handle) => {
        const p = Module._webp_wasm_anim_encoder_assemble(handle, scratch);
        if (!p) return 0;
        const size = readOut(0);
        setResult(p, size);
        Module._webp_wasm_free(p);
        return 1;
    };

    globalThis.webp_kmp_anim_encoder_error = (handle) => {
        const p = Module._webp_wasm_anim_encoder_error(handle);
        return p ? Module.UTF8ToString(p) : null;
    };

    globalThis.webp_kmp_anim_encoder_set_chunk = (handle, fourcc, data) => {
        const fp = allocStr(fourcc);
        const dp = writeBytes(data);
        const r = Module._webp_wasm_anim_encoder_set_chunk(
            handle, fp, dp, data.byteLength,
        );
        freePtr(fp);
        freePtr(dp);
        return r;
    };

    globalThis.webp_kmp_anim_encoder_delete = (handle) =>
        Module._webp_wasm_anim_encoder_delete(handle);

    /* ------------------------------------------------------------------
     * Animation decoder
     * ------------------------------------------------------------------ */
    globalThis.webp_kmp_anim_decoder_new = (data, options) => {
        const dp = writeBytes(data);
        const op = writeI32(options);
        const handle = Module._webp_wasm_anim_decoder_new(
            dp, data.byteLength, op,
        );
        freePtr(dp);
        freePtr(op);
        return handle;
    };

    globalThis.webp_kmp_anim_decoder_info = (handle) => {
        const ok = Module._webp_wasm_anim_decoder_get_info(
            handle, scratch, scratch + 4, scratch + 8, scratch + 12,
            scratch + 16,
        );
        if (ok) {
            R32[0] = readOut(0);
            R32[1] = readOut(1);
            R32[2] = readOut(2);
            R32[3] = readOut(3);
            R32[4] = readOut(4);
        }
        return ok;
    };

    globalThis.webp_kmp_anim_decoder_has_more = (handle) =>
        Module._webp_wasm_anim_decoder_has_more(handle);

    globalThis.webp_kmp_anim_decoder_next = (handle) => {
        const p = Module._webp_wasm_anim_decoder_next(
            handle, scratch, scratch + 4,
        );
        if (!p) return 0;
        const timestamp = readOut(0);
        const size = readOut(1);
        R32[0] = timestamp;
        setResult(p, size);
        return 1;
    };

    globalThis.webp_kmp_anim_decoder_reset = (handle) =>
        Module._webp_wasm_anim_decoder_reset(handle);

    globalThis.webp_kmp_anim_decoder_delete = (handle) =>
        Module._webp_wasm_anim_decoder_delete(handle);

    /* ------------------------------------------------------------------
     * Demuxer
     * ------------------------------------------------------------------ */
    globalThis.webp_kmp_demuxer_new = (data) => {
        const dp = writeBytes(data);
        const handle = Module._webp_wasm_demuxer_new(dp, data.byteLength);
        freePtr(dp);
        return handle;
    };

    globalThis.webp_kmp_demuxer_info = (handle) => {
        const ok = Module._webp_wasm_demuxer_info(
            handle, scratch, scratch + 4, scratch + 8, scratch + 12,
            scratch + 16, scratch + 20,
        );
        if (ok) {
            for (let i = 0; i < 6; i++) R32[i] = readOut(i);
        }
        return ok;
    };

    globalThis.webp_kmp_demuxer_frame_info = (handle, frameNumber) => {
        const ok = Module._webp_wasm_demuxer_frame_info(
            handle, frameNumber, scratch, scratch + 4, scratch + 8,
            scratch + 12, scratch + 16, scratch + 20, scratch + 24,
            scratch + 28, scratch + 32,
        );
        if (ok) {
            for (let i = 0; i < 9; i++) R32[i] = readOut(i);
        }
        return ok;
    };

    globalThis.webp_kmp_demuxer_chunk = (handle, fourcc) => {
        const fp = allocStr(fourcc);
        const p = Module._webp_wasm_demuxer_chunk(handle, fp, scratch);
        freePtr(fp);
        if (!p) return 0;
        setResult(p, readOut(0));
        return 1;
    };

    globalThis.webp_kmp_demuxer_delete = (handle) =>
        Module._webp_wasm_demuxer_delete(handle);
}
