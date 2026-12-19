# libwebp-kmp

[![License](https://img.shields.io/github/license/Enaium/libwebp-kmp)](LICENSE)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org)
[![Platforms](https://img.shields.io/badge/platform-JVM%20%7C%20Native%20%7C%20Wasm%20%7C%20Android-6A4C93)]()

Kotlin Multiplatform bindings for [libwebp](https://chromium.googlesource.com/webm/libwebp).
One common API (`cn.enaium.webp`) for JVM, Kotlin/Native, Android and wasmJs,
wrapping upstream libwebp 1.6.0 unmodified.

- **Self-contained** — libwebp is built from the pinned `libwebp` submodule and
  shipped inside the artifacts. Nothing extra to install or link.
- **Native** — the merged libwebp static library is embedded in the published
  klibs, so a consumer binary has no dynamic libwebp dependency.
- **JVM** — a per-OS/arch `libwebp-kmp-jni-jvm-*` artifact carries
  `libwebp_jni`; `NativeLoader` extracts and loads it from the classpath
  automatically. On Android, `libwebp-kmp-android-jvm` packages the per-ABI
  `.so` files in the APK.
- **Web** — libwebp is compiled with Emscripten; initialize it with
  `initWebpKmp()` before starting your Kotlin/Wasm module.
- **Version scheme** — `<binding>-fixed.<libwebp release>`, e.g.
  `1.0.0-fixed.1.6.0`.

## Supported platforms

| Platform | Targets |
|---|---|
| JVM | `jvm` (Linux x64/arm64, macOS x64/arm64, Windows x64) |
| Android (JVM) | `android` (SDK 36 / minSdk 24; `libwebp-kmp-android` + `libwebp-kmp-android-jvm` AARs) |
| Android (native) | `androidNativeArm64`, `androidNativeArm32`, `androidNativeX64`, `androidNativeX86` |
| macOS | `macosArm64`, `macosX64` |
| iOS | `iosArm64`, `iosX64`, `iosSimulatorArm64` |
| tvOS | `tvosArm64`, `tvosX64`, `tvosSimulatorArm64` |
| watchOS | `watchosArm32`, `watchosArm64`, `watchosDeviceArm64`, `watchosSimulatorArm64`, `watchosX64` |
| Linux | `linuxX64`, `linuxArm64` |
| Windows | `mingwX64` |
| Web | `wasmJs` |

## Install

```kotlin
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation("cn.enaium.webp:libwebp-kmp:1.0.0-fixed.1.6.0")
        }
    }
}
```

The JVM variant resolves its `libwebp-kmp-jni-jvm-{os}-{arch}` runtime
dependency transitively; the Android variant brings the Kotlin bindings and the
per-ABI `libwebp_jni.so`; native klibs carry the libwebp static library and its
linker flags, so the final binary needs no extra link options. Keep your Kotlin
version in sync with the published klibs (built with Kotlin 2.4.21) — a
different Kotlin/Native version fails at the first libwebp call with
`IrLinkageError`.

For wasmJs also add the npm package that carries the Emscripten module and JS
glue:

```bash
npm install @enaium/webp-kmp
```

## Quick start

### Decode

```kotlin
import cn.enaium.webp.*

val info = WebP.getInfo(webpBytes)           // width, height, alpha, animation, format
val image = WebP.decode(webpBytes)           // RGBA by default
println("${image?.width}x${image?.height}, ${image?.data?.size} bytes")

// Crop, scale, flip or choose another output layout.
val cropped = WebP.decode(
    webpBytes,
    WebPDecoderOptions(crop = WebPRect(10, 10, 64, 64), colorMode = WebPColorMode.BGRA),
)
val scaled = WebP.decode(
    webpBytes,
    WebPDecoderOptions(scaledWidth = 128, scaledHeight = 0), // 0 keeps aspect ratio
)
```

### Encode

```kotlin
import cn.enaium.webp.*

// Lossy (quality 75, method 4 by default).
val lossy = WebP.encode(rgbaBytes, width, height, WebPConfig(quality = 80f))

// Lossless, preserving exact RGB values of transparent pixels.
val lossless = WebP.encode(
    rgbaBytes,
    width,
    height,
    WebPConfig(lossless = true, quality = 100f, method = 6, exact = true),
)

// Input layouts: RGB, RGBA, BGR, BGRA, RGBX, BGRX.
val fromBgra = WebP.encode(bgraBytes, width, height, WebPConfig(), WebPPixelFormat.BGRA)
```

`WebPConfig` mirrors libwebp's `WebPConfig` (quality, method, target size/PSNR,
segments, filter options, alpha options, near-lossless, sharp YUV, threading,
...). `WebP.validateConfig(config)` reports whether the field ranges are valid;
`WebP.encode` returns `null` for an invalid config or encoding error.

### Animation, mux and demux

```kotlin
import cn.enaium.webp.*

// Encode an animated WebP. Frames are full-canvas RGBA buffers.
val animation = WebP.createAnimEncoder(
    width,
    height,
    WebPAnimEncoderOptions(loopCount = 0, allowMixed = false),
)?.use { encoder ->
    encoder.setChunk("XMP ", xmpBytes) // optional metadata chunk (also ICCP/EXIF)
    frameBuffers.forEachIndexed { i, frame ->
        encoder.addFrame(
            frame,
            timestampMs = i * 100,
            config = WebPConfig(lossless = true, quality = 100f, exact = true),
        )
    }
    encoder.finish(frameBuffers.size * 100) // end timestamp of the last frame
    encoder.assemble()
} ?: error("animation encode failed")

// Inspect the container without decoding pixels.
WebP.createDemuxer(animation)?.use { demuxer ->
    val info = demuxer.info                 // canvas, loop count, frame count, flags
    val frames = demuxer.frames             // offsets, durations, dispose/blend
    val metadata = demuxer.metadata()       // ICC profile, EXIF, XMP chunks (ByteArray?)
}

// Decode the reconstructed canvas for each frame.
WebP.createAnimDecoder(
    animation,
    WebPAnimDecoderOptions(colorMode = WebPColorMode.RGBA),
)?.use { decoder ->
    val info = decoder.info
    while (decoder.hasMoreFrames()) {
        val frame = decoder.nextFrame() ?: break
        // frame.timestampMs is the frame's end timestamp in milliseconds;
        // frame.data is canvasWidth * canvasHeight * bytesPerPixel bytes.
    }
    decoder.reset() // restart from the first frame
}
```

The same `WebPAnimDecoder` API decodes single-frame WebP images as one frame.

## API overview

- `WebP` — entry point: `getInfo`, `decode`, `encode`, `validateConfig`,
  `createAnimEncoder`, `createAnimDecoder`, `createDemuxer`, and version
  queries (`decoderVersion`, `encoderVersion`, `demuxVersion`, `muxVersion`).
- `WebPDecoderOptions` — output color mode, cropping, scaling, flipping,
  fancy upsampling, dithering, threading.
- `WebPConfig` / `WebPImageHint` / `WebPPixelFormat` — encoder configuration
  and input layouts.
- `WebPFeatures` / `WebPFormat` / `WebPImage` / `WebPColorMode` — decode results.
  Packed RGB/RGBA output modes are supported; YUV output is not exposed.
- `WebPAnimEncoder` / `WebPAnimDecoder` / `WebPDemuxer` / `WebPMetadata` —
  animation and container support.
- `WebPAnimEncoder`, `WebPAnimDecoder` and `WebPDemuxer` are `AutoCloseable`
  and reject use after `close()`. They are not thread-safe; use separate
  instances per thread (parallel encode/decode of independent images works).

## Web (wasmJs)

Add the npm package and initialize libwebp before importing the Kotlin/Wasm
module:

```bash
npm install @enaium/webp-kmp
```

```html
<script type="module">
    import { initWebpKmp } from '@enaium/webp-kmp';
    await initWebpKmp();          // instantiate the Emscripten libwebp module
    await import('./index.mjs');  // your Kotlin/Wasm module; main() auto-runs
</script>
```

Bundlers resolve the bare specifier; a plain static page can use an import map.
`examples/webp_decode` is a complete runnable wasmJs app.

## Platform notes

- **JVM** — the matching native library is extracted to a temp directory on
  first use; no `-Djava.library.path` setup is needed. If no bundled binary
  matches the host, the bindings fall back to `System.loadLibrary("webp_jni")`.
- **Android** — the Android JVM target shares the JVM implementation; the
  `libwebp-kmp-android-jvm` AAR ships `libwebp_jni.so` for `arm64-v8a`,
  `armeabi-v7a`, `x86_64` and `x86`. Android native targets link the embedded
  static library directly.
- **Native** — libwebp is compiled with threading and SIMD enabled where
  supported. The klib's linked options add `-lm` (and `-lpthread` on Linux).
- **wasmJs** — libwebp is compiled without threads and SIMD for broad browser
  compatibility; the `useThreads` options are accepted and ignored.

## Examples

The `examples/` directory contains standalone Kotlin Multiplatform modules that
serve as API references and each declares every supported platform target:

- `examples/webp_decode` — header inspection, lossless decoding, crop, scale,
  flip and BGRA output.
- `examples/webp_encode` — lossy, lossless and near-lossless encoding, pixel
  formats, PSNR, and config validation.
- `examples/webp_animation` — animated WebP encoding, XMP chunk muxing,
  demuxer inspection and frame-by-frame decoding.

Each example also has an `android-jvm-app` module that runs it on Android.

## License

MIT. The bundled libwebp submodule is licensed under the
[BSD 3-Clause license](https://chromium.googlesource.com/webm/libwebp/+/refs/heads/main/COPYING).
