# AGENTS.md — project & build guide

Repository facts, build system, publishing and CI for maintainers and coding
agents. User-facing documentation lives in [README.md](README.md).

## Layout

```
libwebp-kmp/              the library
  src/commonMain          public API (cn.enaium.webp), expect WebP object
  src/jvmMain             JNI actuals (cn.enaium.webp.Jni) + NativeLoader
  src/nativeMain          cinterop actuals calling the flat bridge
  src/wasmJsMain          JS-glue actuals (WebP.wasm.kt, WasmBridge.kt)
  src/nativeInterop       cinterop definition (webp.def)
  src/commonTest          shared tests (encode/decode/animation/demux)
  src/jvmTest             JVM concurrency / lifecycle tests
bridge/                   flat C bridge shared by JNI, native and wasm
  webp_kmp_bridge.h/.c    int32 option arrays, int64 handles, byte buffers
native/                   CMake build of libwebp + bridge -> libwebp_kmp.a
  CMakeLists.txt          merged archive for cinterop embedding
  merge_archives.cmake    extracts libwebp archives into one static library
jni/                      JNI bridge (C), CMakeLists.txt, per-OS Gradle modules
  webp_jni.c              Java_cn_enaium_webp_Jni_<name> exports
  jvm/<classifier>/       libwebp-kmp-jni-jvm-{os}-{arch} projects
  android-jvm/            libwebp-kmp-android-jvm AAR (per-ABI .so)
wasm/                     webp_wasm_shim.c (int-handle exports) + JS glue
examples/                 standalone KMP example modules (all targets)
  webp_decode/            header inspection, decode, crop/scale/flip/BGRA
  webp_encode/            lossy/lossless/near-lossless, pixel formats
  webp_animation/         anim encoder, demuxer/metadata, anim decoder
  <example>/android-jvm-app  pure-JVM Android app running the example
libwebp/                  libwebp submodule (pinned tag v1.6.0, unmodified)
```

Four implementations of one common API:

- **JVM** — `jni/webp_jni.c` calls the flat bridge and is compiled into
  `libwebp_jni` per OS/arch by the `jni/jvm/*` modules
  (`libwebp-kmp-jni-jvm-{os}-{arch}`). `libwebp-kmp`'s jvmMain depends on all
  five at runtime; `NativeLoader` extracts and loads the matching binary.
- **Android JVM** — `src/androidMain` reuses `src/jvmMain`; the `:android-jvm`
  AAR bundles `libwebp_jni.so` for all four ABIs and `NativeLoader` falls back
  to `System.loadLibrary("webp_jni")`.
- **Native** — `native/CMakeLists.txt` builds libwebp (`webp`, `sharpyuv`,
  `webpdemux`, `libwebpmux`) plus `bridge/webp_kmp_bridge.c`, merges them into
  one `libwebp_kmp.a`, and `libwebp-kmp/build.gradle.kts` embeds it in the
  cinterop klib via `-staticLibrary`. The def file also carries the linker
  options (`-lm`, `-lpthread` on Linux).
- **wasmJs** — libwebp + bridge are built with Emscripten into
  `webp_wasm.js`/`webp_wasm.wasm`; `wasm/webp_wasm_shim.c` exposes
  `webp_wasm_*` wrappers with 32-bit int handles; `wasm/webp_kmp_glue.js`
  marshals typed arrays/strings and installs global functions for Kotlin/Wasm.
  The module + glue ship as the `@enaium/webp-kmp` npm package.

## Versioning

`<this binding>-fixed.<pinned libwebp release>`, e.g. `1.0.0-fixed.1.6.0`, in
`build.gradle.kts`. The `libwebp` submodule pointer is the exact upstream
commit for tag `v1.6.0`; the binding version changes independently. The same
version string is used for Maven artifacts and the npm package.

## Toolchains

| Target | Built on | Requirement |
|---|---|---|
| macOS/iOS/tvOS/watchOS | macOS | Xcode command line tools |
| linuxX64 | Linux | C compiler, make, CMake |
| linuxArm64 | Linux aarch64, or x86_64 with `aarch64-linux-gnu-gcc` | |
| mingwX64 | Linux with `x86_64-w64-mingw32-gcc`, or macOS with Homebrew `mingw-w64` | |
| androidNative* | any host with an Android NDK | `$ANDROID_HOME/ndk/<ver>` (or `ANDROID_SDK_ROOT` / `local.properties` `sdk.dir`) |
| wasmJs runtime | any host with the Emscripten SDK | `-Pwasm.emsdk=<emsdk>` (e.g. `$HOME/emsdk`) |
| JVM/JNI | current host | CMake, C compiler, JDK 21 |
| Windows JNI | Windows x64 | CMake, MinGW (`gcc`, `mingw32-make` on PATH) |

`canBuildNativeTarget()` in `libwebp-kmp/build.gradle.kts` gates per-host
libwebp builds; cinterop tasks for targets that cannot be built still produce
bindings-only klibs (for publishing), while CI publishes each target from a
runner that embeds the real static library.

- `linuxX64` requires an x86_64 Linux host; `linuxArm64` uses the host compiler
  on aarch64 Linux or `aarch64-linux-gnu-gcc` cross-compilation on x86_64.
- `mingwX64` static libraries are cross-compiled on Linux/macOS with
  `x86_64-w64-mingw32-gcc`. Windows hosts intentionally skip the native archive
  build (CMake defaults to MSVC there, whose archives are incompatible with
  Kotlin/Native's MinGW linker); the klib is published from the Linux/macOS
  jobs.

`watchosArm32` passes `-DCMAKE_TRY_COMPILE_TARGET_TYPE=STATIC_LIBRARY` because
newer Xcode linkers no longer link armv7k executables; only the static archive
is needed for cinterop. The example modules still declare `watchosArm32()` and
compile a klib for it, but do not declare an executable binary for that target
for the same linker reason.

## Build & test

```bash
./gradlew :libwebp-kmp:compileKotlinJvm :libwebp-kmp:compileKotlinMacosArm64
./gradlew :libwebp-kmp:compileKotlinWasmJs
./gradlew :libwebp-kmp:assembleWasmNpm       # stages build/npm (needs emsdk)

# Tests (host platform)
./gradlew :libwebp-kmp:jvmTest
./gradlew :libwebp-kmp:macosArm64Test         # macOS
./gradlew :libwebp-kmp:linuxX64Test           # Linux

# All native klibs (cross-compiles where the toolchain is installed)
./gradlew :libwebp-kmp:compileKotlinMingwX64
./gradlew :libwebp-kmp:compileKotlinAndroidNativeArm64 \
          :libwebp-kmp:compileKotlinAndroidNativeArm32 \
          :libwebp-kmp:compileKotlinAndroidNativeX64 \
          :libwebp-kmp:compileKotlinAndroidNativeX86
```

### Examples

Each example module declares every target the library supports (JVM, Android
JVM, macOS/iOS/tvOS/watchOS, Linux, MinGW, Android native, wasmJs).

```bash
# JVM
./gradlew :examples:webp_decode:jvmRun
./gradlew :examples:webp_encode:jvmRun
./gradlew :examples:webp_animation:jvmRun

# Native (macosArm64; swap the task suffix for macosX64/linuxX64/etc.)
./gradlew :examples:webp_decode:runDebugExecutableMacosArm64
./gradlew :examples:webp_encode:runDebugExecutableMacosArm64
./gradlew :examples:webp_animation:runDebugExecutableMacosArm64

# wasmJs headless (Node)
./gradlew :examples:webp_decode:runWasmApp -Pwasm.emsdk="$HOME/emsdk"
./gradlew :examples:webp_encode:runWasmApp -Pwasm.emsdk="$HOME/emsdk"
./gradlew :examples:webp_animation:runWasmApp -Pwasm.emsdk="$HOME/emsdk"

# Android JVM apps (SDK + NDK)
./gradlew :examples:webp_decode:android-jvm-app:assembleDebug
./gradlew :examples:webp_encode:android-jvm-app:assembleDebug
./gradlew :examples:webp_animation:android-jvm-app:assembleDebug

# Android native shared libraries (for consumer APKs)
./gradlew :examples:webp_decode:linkMainDebugSharedAndroidNativeArm64
```

The wasm runner task stages `build/wasmApp` with the compiled Kotlin/Wasm
executable, `run-wasm.mjs`, and `node_modules/@enaium/webp-kmp` copied from
`:libwebp-kmp:assembleWasmNpm`; no registry access or npm install is needed.

## Publishing

Maven Central artifacts: metadata + JVM + all Apple klibs
(`libwebp-kmp`), per-OS JNI artifacts
(`libwebp-kmp-jni-jvm-{linux-x86_64,linux-aarch64,darwin-x86_64,darwin-aarch64,windows-x86_64}`),
linuxX64/linuxArm64/mingwX64 klibs, four androidNative klibs, the Android KMP
AAR, `libwebp-kmp-android-jvm`, and the wasmJs klib. The npm package
`@enaium/webp-kmp` is staged by `:libwebp-kmp:assembleWasmNpm` and published
manually with `:libwebp-kmp:publishWasmNpm -Pnpm.publish.key=<token>` (not
published from CI).

Local publishing (signing properties optional for local-only checks):

```bash
./gradlew :libwebp-kmp:publishToMavenLocal \
          :jni-jvm-darwin-aarch64:publishToMavenLocal \
          :jni-jvm-darwin-x86_64:publishToMavenLocal      # macOS

./gradlew :libwebp-kmp:publishKotlinMultiplatformPublicationToMavenLocal \
          :libwebp-kmp:publishLinuxX64PublicationToMavenLocal \
          :libwebp-kmp:publishLinuxArm64PublicationToMavenLocal \
          :libwebp-kmp:publishMingwX64PublicationToMavenLocal \
          :jni-jvm-linux-x86_64:publishToMavenLocal \
          :jni-jvm-linux-aarch64:publishToMavenLocal      # Linux

./gradlew :jni-jvm-windows-x86_64:publishToMavenLocal      # Windows/MinGW
./gradlew :android-jvm:publishToMavenLocal                 # SDK + NDK
```

Credentials:

- Maven Central: `mavenCentralUsername` / `mavenCentralPassword` (Gradle
  properties or `ORG_GRADLE_PROJECT_*` env vars), signing via
  `signing.keyId`, `signing.secretKeyRingFile`, `signing.password`.
- npm: `npm.publish.key` in `~/.gradle/gradle.properties` (or
  `-Pnpm.publish.key=<token>`).

## CI

- `.github/workflows/test.yml` (manual `workflow_dispatch`) — publishes each
  platform's artifacts to Maven Local with signing (signing test), runs JVM +
  macOS/Linux native tests, runs all examples on JVM, macosArm64, linuxX64 and
  Node (wasmJs), links Apple/Mingw/Android-native examples, and assembles the
  three Android JVM APKs:
  - macOS runner: metadata/JVM/Apple klibs + darwin JNI artifacts.
  - Linux runner: linuxX64/linuxArm64/mingwX64 klibs + linux JNI artifacts.
  - Windows runner: windows-x86_64 JNI artifact + JVM tests.
  - Android runner: four androidNative klibs, example native shared libs and
    APKs, Android AAR publications.
  - Web runner: wasmJs klib publication, npm staging, wasm example runs.
- `.github/workflows/publish.yml` (manual `workflow_dispatch`) — Maven Central
  only; each publication is produced by exactly one runner (macOS for
  metadata/JVM/Apple/darwin JNI; Linux for linuxX64/linuxArm64/mingwX64 +
  linux JNI; Windows for windows-x86_64 JNI; Android for androidNative/Android
  AARs; Web for wasmJs).

Secrets: `MAVEN_CENTRAL_USERNAME`, `MAVEN_CENTRAL_PASSWORD`, `SIGNING_KEY`
(base64 keyring), `SIGNING_KEY_ID`, `SIGNING_PASSWORD`.

## Invariants & gotchas

- The `libwebp` submodule is built unmodified; there are no local libwebp
  patches. Keep it pinned to the release recorded in the Gradle version suffix.
- `bridge/webp_kmp_bridge.h` is the single contract between C, Kotlin common
  `toOptionArray()` builders, JNI, native cinterop and the wasm shim. If you
  add or reorder a `WebPConfig`/decoder option field, update the enum in the
  header, `kmp_apply_config`/`webp_kmp_decode`, the Kotlin data class and its
  `toOptionArray()` together.
- Bridge functions use `int32_t*` option arrays (floats as IEEE-754 bits),
  `uint64_t*` out-sizes, and `int64_t` opaque handles (0 = invalid). The wasm
  shim converts handles to 32-bit `int` because JS sees i64 as BigInt otherwise.
- `WebPAnimDecoder` and `WebPDemuxer` keep pointers into their input bitstream;
  the bridge copies the input bytes into libwebp-managed memory and owns the
  copy until delete. Returned frame/chunk buffers are borrowed until the next
  call/delete and must not be freed through `webp_kmp_free`.
- Static archive merging (`native/merge_archives.cmake`) extracts members by
  basename; libwebp's source basenames are unique. Renaming or adding C files
  with colliding basenames across targets would need unique member names.
- JNI: every `external fun` in `libwebp-kmp/src/jvmMain/.../Jni.kt` must have a
  matching `Java_cn_enaium_webp_Jni_<name>` export in `jni/webp_jni.c` with the
  same arity/types (`jint` option arrays mirror the bridge int32 layout).
- wasm: `libwebp-kmp/build.gradle.kts` discovers exports from
  `wasm/webp_wasm_shim.c` with `Regex("webp_wasm_\\w+(?=\\()")`; internal
  helpers must not use the `webp_wasm_` prefix. The glue exposes
  `webpKmpResultI32Get` / `webpKmpResultBytesGet` for Kotlin/Wasm because
  Kotlin/Wasm cannot index JS typed arrays directly.
- Kotlin/Native executable entry points must live in the root package
  (`examples/*/src/nativeMain/.../Main.native.kt` has no `package` line);
  package-qualified `fun main()` links with "Could not find '/main' function".
- Examples' `androidNative` targets build `libmain.so` via
  `binaries.sharedLib("main")`; the Android app wrappers exercise the Android
  JVM target (JNI) instead.
- User-facing facts (platform support, install, API contracts, wasm init)
  belong in README.md; build/publishing/CI details belong here.
