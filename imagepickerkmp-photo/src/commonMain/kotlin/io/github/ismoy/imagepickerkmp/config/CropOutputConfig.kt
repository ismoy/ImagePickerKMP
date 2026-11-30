package io.github.ismoy.imagepickerkmp.config

/** File format of the cropped image. */
enum class CropOutputFormat {
    /** PNG when the result needs transparency (e.g. a circular crop), JPEG otherwise. */
    AUTO,
    JPEG,
    PNG,

    /** WebP on Android. iOS cannot encode WebP and falls back to [AUTO]. */
    WEBP
}

/** Which metadata (EXIF) of the original photo the cropped image keeps. */
enum class CropMetadata {
    /** No metadata. */
    NONE,

    /** Date, camera, lens, exposure and other details, but not the location. The default. */
    WITHOUT_LOCATION,

    /** Everything, including the GPS location. */
    ALL
}

/**
 * Size, format and quality of the cropped image.
 *
 * The result is scaled down, keeping its aspect ratio, to fit [maxWidth] × [maxHeight]; it is never
 * scaled up. For a 512 × 512 avatar, combine `maxWidth = 512, maxHeight = 512` with a locked 1:1
 * aspect ratio. JPEG has no transparency, so a circular crop saved as JPEG gets a black background.
 */
data class CropOutputConfig(
    /**
     * Exact width of the result in pixels, scaling up or down. With [height] too, the result is
     * exactly [width] × [height]: the editor locks to that aspect ratio, and [cropImage][io.github.ismoy.imagepickerkmp.crop.cropImage]
     * fills that size and trims the rest, centered. Takes precedence over [maxWidth]/[maxHeight].
     */
    val width: Int? = null,
    /** Exact height of the result in pixels; see [width]. */
    val height: Int? = null,
    /** Largest width of the result in pixels. Null means no limit. */
    val maxWidth: Int? = null,
    /** Largest height of the result in pixels. Null means no limit. */
    val maxHeight: Int? = null,
    val format: CropOutputFormat = CropOutputFormat.AUTO,
    /**
     * Compression quality from 1 to 100 for JPEG and WebP. Null keeps the platform default
     * (95 on Android, 90 on iOS). PNG is lossless and ignores it.
     */
    val quality: Int? = null,
    /**
     * Metadata copied from the original photo on Android and iOS. Orientation is reset (the crop
     * is already upright) and the size is updated. Desktop and web crops have no metadata.
     */
    val metadata: CropMetadata = CropMetadata.WITHOUT_LOCATION
)
