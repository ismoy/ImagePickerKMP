package io.github.ismoy.imagepickerkmp.crop

import io.github.ismoy.imagepickerkmp.camera.ImageProcessor
import io.github.ismoy.imagepickerkmp.config.CropOutputConfig
import io.github.ismoy.imagepickerkmp.config.CropOutputFormat
import io.github.ismoy.imagepickerkmp.picker.PhotoResult
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.useContents
import platform.Foundation.NSDate
import platform.Foundation.NSUUID
import platform.Foundation.timeIntervalSince1970
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePNGRepresentation
import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi

private const val DEFAULT_JPEG_QUALITY = 90

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class, NativeRuntimeApi::class)
internal fun saveCroppedImageIOS(
    image: UIImage,
    originalPhotoResult: PhotoResult,
    preserveAlpha: Boolean,
    output: CropOutputConfig = CropOutputConfig(),
    sourcePath: String? = null
): PhotoResult {
    var result: PhotoResult = originalPhotoResult
    try {
        autoreleasepool {
            // UIKit has no WebP encoder, so WebP falls back to the automatic format.
            val format = output.encodedFormat(needsAlpha = preserveAlpha, webpSupported = false)
            val quality = output.qualityOr(DEFAULT_JPEG_QUALITY) / 100.0
            val imageData = encodeWithMetadata(image, format, quality, output.metadata, sourcePath)
                ?: if (format == CropOutputFormat.PNG) {
                    UIImagePNGRepresentation(image)
                } else {
                    UIImageJPEGRepresentation(image, quality)
                }

            if (imageData != null) {
                val extension = format.fileExtension()
                val mimeType = format.mimeType()
                val fileName = "cropped_image_${NSDate().timeIntervalSince1970}.$extension"
                val fileURL = ImageProcessor.saveDataToTempDirectory(imageData, "${NSUUID().UUIDString}.$extension")

                if (fileURL != null) {
                    val fileSizeInBytes = imageData.length.toLong()

                    result = PhotoResult(
                        uri = fileURL.absoluteString ?: originalPhotoResult.uri,
                        width = image.size.useContents { width.toInt() },
                        height = image.size.useContents { height.toInt() },
                        fileName = fileURL.lastPathComponent ?: fileName,
                        fileSize = fileSizeInBytes,
                        mimeType = mimeType
                    )
                }
            }
        }
    } catch (_: Exception) {
    } finally {
        GC.collect()
    }
    return result
}
