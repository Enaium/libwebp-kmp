pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories {
        google()
        mavenLocal()
        mavenCentral()
    }
}

rootProject.name = "libwebp-kmp"

include(":libwebp-kmp")

// Per-OS/arch JNI artifacts that bundle the prebuilt libwebp_jni shared
// library as a classpath resource. NativeLoader extracts the matching one at
// runtime.
listOf(
    "linux-x86_64",
    "linux-aarch64",
    "darwin-x86_64",
    "darwin-aarch64",
    "windows-x86_64",
).forEach { classifier ->
    val name = ":jni-jvm-$classifier"
    include(name)
    project(name).projectDir = file("jni/jvm/$classifier")
}

// Android AAR packaging the per-ABI libwebp_jni.so so the pure-JVM Android
// target of :libwebp-kmp works out of the box.
include(":android-jvm")
project(":android-jvm").projectDir = file("jni/android-jvm")

include(":examples:webp_decode")
include(":examples:webp_encode")
include(":examples:webp_animation")

include(":examples:webp_decode:android-jvm-app")
include(":examples:webp_encode:android-jvm-app")
include(":examples:webp_animation:android-jvm-app")
