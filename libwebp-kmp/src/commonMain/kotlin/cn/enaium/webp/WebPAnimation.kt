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

/** Dispose method of an animation frame (`WebPMuxAnimDispose`). */
enum class WebPAnimDispose(val value: Int) {
    NONE(0),
    BACKGROUND(1);

    companion object {
        fun fromValue(value: Int): WebPAnimDispose =
            entries.firstOrNull { it.value == value } ?: NONE
    }
}

/** Blend operation of an animation frame (`WebPMuxAnimBlend`). */
enum class WebPAnimBlend(val value: Int) {
    BLEND(0),
    NO_BLEND(1);

    companion object {
        fun fromValue(value: Int): WebPAnimBlend =
            entries.firstOrNull { it.value == value } ?: BLEND
    }
}

/** Global information about a decoded animation. */
data class WebPAnimInfo(
    val canvasWidth: Int,
    val canvasHeight: Int,
    val loopCount: Int,
    val backgroundColor: Int,
    val frameCount: Int,
)

/**
 * One fully reconstructed animation frame; [data] is canvas-sized.
 *
 * [timestampMs] is the frame's end timestamp in milliseconds (the cumulative
 * duration up to and including this frame), matching libwebp's
 * `WebPAnimDecoderGetNext` convention.
 */
class WebPAnimationFrame(
    val timestampMs: Int,
    val data: ByteArray,
) {
    override fun equals(other: Any?): Boolean =
        other is WebPAnimationFrame &&
            timestampMs == other.timestampMs &&
            data.contentEquals(other.data)

    override fun hashCode(): Int = 31 * timestampMs + data.contentHashCode()

    override fun toString(): String =
        "WebPAnimationFrame(timestampMs=$timestampMs, bytes=${data.size})"
}

/**
 * Encodes an animated WebP image.
 *
 * Frames are full-canvas images in the pixel format passed to [addFrame].
 * Call [finish] with the end timestamp to fix the last frame's duration, then
 * [assemble]. If [finish] is not called, libwebp estimates the last duration.
 * Close the encoder when done.
 */
interface WebPAnimEncoder : AutoCloseable {
    /** Adds a full-canvas frame at [timestampMs]. Returns false on error. */
    fun addFrame(
        pixels: ByteArray,
        timestampMs: Int,
        config: WebPConfig? = null,
        pixelFormat: WebPPixelFormat = WebPPixelFormat.RGBA,
    ): Boolean

    /**
     * Signals that no more frames follow; [endTimestampMs] is the end time of
     * the last frame. Returns false on error.
     */
    fun finish(endTimestampMs: Int): Boolean

    /** Assembles all added frames into a WebP bitstream, or null on error. */
    fun assemble(): ByteArray?

    /**
     * Attaches a non-image chunk such as `"ICCP"`, `"EXIF"` or `"XMP "`.
     * Any existing chunk with the same fourcc is replaced.
     */
    fun setChunk(fourcc: String, data: ByteArray): Boolean

    /** The most recent encoder error message, or null/empty when none. */
    fun error(): String?

    override fun close()
}

/**
 * Decodes a (possibly animated) WebP image frame by frame. Each frame is a
 * fully reconstructed canvas in [colorMode]. Close the decoder when done.
 */
interface WebPAnimDecoder : AutoCloseable {
    /** Global animation information. */
    val info: WebPAnimInfo

    /** Pixel layout of the buffers returned by [nextFrame]. */
    val colorMode: WebPColorMode

    /** Whether more frames remain in the current pass. */
    fun hasMoreFrames(): Boolean

    /** Decodes the next frame, or null when no frames remain / on error. */
    fun nextFrame(): WebPAnimationFrame?

    /** Restarts decoding from the first frame. */
    fun reset()

    override fun close()
}

/** Container-level information from a `VP8X`/`VP8`/`VP8L` header. */
data class WebPContainerInfo(
    val formatFlags: Int,
    val canvasWidth: Int,
    val canvasHeight: Int,
    val loopCount: Int,
    val backgroundColor: Int,
    val frameCount: Int,
) {
    val hasAnimation: Boolean get() = formatFlags and WebPFeatureFlags.ANIMATION != 0
    val hasAlpha: Boolean get() = formatFlags and WebPFeatureFlags.ALPHA != 0
    val hasIccProfile: Boolean get() = formatFlags and WebPFeatureFlags.ICCP != 0
    val hasExif: Boolean get() = formatFlags and WebPFeatureFlags.EXIF != 0
    val hasXmp: Boolean get() = formatFlags and WebPFeatureFlags.XMP != 0
}

/** Feature flag bits stored in the `VP8X` chunk. */
object WebPFeatureFlags {
    const val ANIMATION = 0x00000002
    const val XMP = 0x00000004
    const val EXIF = 0x00000008
    const val ALPHA = 0x00000010
    const val ICCP = 0x00000020
    const val ALL_VALID = 0x0000003E
}

/**
 * Per-frame container information reported by the demuxer; [frameNumber] is
 * 1-based.
 */
data class WebPFrameInfo(
    val frameNumber: Int,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val durationMs: Int,
    val dispose: WebPAnimDispose,
    val blend: WebPAnimBlend,
    val hasAlpha: Boolean,
    val complete: Boolean,
)

/** Non-image metadata chunks extracted from a WebP container. */
class WebPMetadata(
    val iccProfile: ByteArray?,
    val exif: ByteArray?,
    val xmp: ByteArray?,
) {
    override fun equals(other: Any?): Boolean =
        other is WebPMetadata &&
            iccProfile.contentEqualsNullable(other.iccProfile) &&
            exif.contentEqualsNullable(other.exif) &&
            xmp.contentEqualsNullable(other.xmp)

    override fun hashCode(): Int {
        var result = iccProfile.contentHashCodeNullable()
        result = 31 * result + exif.contentHashCodeNullable()
        result = 31 * result + xmp.contentHashCodeNullable()
        return result
    }

    override fun toString(): String =
        "WebPMetadata(iccProfile=${iccProfile?.size}, exif=${exif?.size}, xmp=${xmp?.size})"

    private companion object {
        fun ByteArray?.contentEqualsNullable(other: ByteArray?): Boolean = when {
            this === other -> true
            this == null || other == null -> false
            else -> contentEquals(other)
        }

        fun ByteArray?.contentHashCodeNullable(): Int = this?.contentHashCode() ?: 0
    }
}

/**
 * Parses the WebP container without decoding pixels. Close when done.
 *
 * [info], [frames] and [chunk] remain valid until [close]; the returned byte
 * arrays are copies.
 */
interface WebPDemuxer : AutoCloseable {
    val info: WebPContainerInfo

    val frames: List<WebPFrameInfo>

    /**
     * Returns the first chunk payload for [fourcc] (e.g. `"ICCP"`, `"EXIF"`,
     * `"XMP "`), or null when the chunk is absent.
     */
    fun chunk(fourcc: String): ByteArray?

    /** Convenience accessors for the ICC/EXIF/XMP chunks. */
    fun metadata(): WebPMetadata = WebPMetadata(
        iccProfile = chunk("ICCP"),
        exif = chunk("EXIF"),
        xmp = chunk("XMP "),
    )

    override fun close()
}
