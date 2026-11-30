package io.github.ismoy.imagepickerkmp.crop

import io.github.ismoy.imagepickerkmp.config.CropMetadata
import io.github.ismoy.imagepickerkmp.picker.ExifData
import io.github.ismoy.imagepickerkmp.picker.PhotoResult

/** How the platform EXIF readers describe orientation 1, which every crop is written with. */
private const val UPRIGHT_ORIENTATION = "Normal [1]"

/**
 * The EXIF of the original photo as it applies to its crop, following [metadata]: nothing for
 * [CropMetadata.NONE], without the GPS location for [CropMetadata.WITHOUT_LOCATION]. The crop is
 * upright and has its own size, and the original's thumbnail shows the uncropped photo, so the
 * orientation, size and thumbnail are updated.
 */
internal fun ExifData.forCrop(metadata: CropMetadata, width: Int?, height: Int?): ExifData? {
    val kept = when (metadata) {
        CropMetadata.NONE -> return null
        CropMetadata.WITHOUT_LOCATION -> withRedactedGps()
        CropMetadata.ALL -> this
    }
    return kept.copy(
        orientation = orientation?.let { UPRIGHT_ORIENTATION },
        imageWidth = width ?: imageWidth,
        imageHeight = height ?: imageHeight,
        thumbnail = null
    )
}

/**
 * This crop of [original] with [PhotoResult.exif] filled in from the original photo, following
 * [metadata]. The platform crops write the metadata into the file but return no [ExifData].
 */
internal fun PhotoResult.withExifOf(original: PhotoResult, metadata: CropMetadata): PhotoResult =
    if (exif != null) this else copy(exif = original.exif?.forCrop(metadata, width, height))
