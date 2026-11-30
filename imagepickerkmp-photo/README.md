# imagepickerkmp — Photo Module

Camera capture and gallery image picking for Kotlin Multiplatform.

[![Maven Central](https://img.shields.io/maven-central/v/io.github.ismoy/imagepickerkmp.svg?label=Maven%20Central)](https://search.maven.org/artifact/io.github.ismoy/imagepickerkmp)
[![License](https://img.shields.io/badge/License-MIT-blue.svg)](https://opensource.org/licenses/MIT)

Part of the [ImagePickerKMP ecosystem](../README.md).

---

## Installation

```kotlin
// commonMain
implementation("io.github.ismoy:imagepickerkmp-photo:1.1.0")
```

### iOS — `Info.plist`

```xml
<key>NSCameraUsageDescription</key>
<string>Required to capture photos.</string>
<key>NSPhotoLibraryUsageDescription</key>
<string>Required to select photos from your library.</string>
```

---

## Basic Usage

`rememberImagePickerKMP` is the primary API. It returns a single state holder you call `launchCamera()` or `launchGallery()` on.

```kotlin
@Composable
fun MyScreen() {
    val picker = rememberImagePickerKMP()

    Row {
        Button(onClick = { picker.launchCamera() })  { Text("Camera") }
        Button(onClick = { picker.launchGallery() }) { Text("Gallery") }
    }

    when (val result = picker.result) {
        is ImagePickerResult.Idle      -> Text("Press a button to start.")
        is ImagePickerResult.Loading   -> CircularProgressIndicator()
        is ImagePickerResult.Success   -> {
            result.photos.forEach { photo ->
                Image(painter = photo.loadPainter(), contentDescription = null,
                      modifier = Modifier.fillMaxWidth())
            }
        }
        is ImagePickerResult.Dismissed -> Text("Cancelled.")
        is ImagePickerResult.Error     -> Text("Error: ${result.exception.message}")
    }
}
```

---

## Configuration

Pass `ImagePickerKMPConfig` to customise behaviour globally. Every field has a sensible default.

```kotlin
val picker = rememberImagePickerKMP(
    config = ImagePickerKMPConfig(
        galleryConfig = GalleryConfig(
            allowMultiple    = true,
            selectionLimit   = 10,
            mimeTypes        = listOf(MimeType.IMAGE_JPEG, MimeType.IMAGE_PNG),
            includeExif      = true,
            redactGpsData    = true  // strip GPS before returning
        ),
        cameraCaptureConfig = CameraCaptureConfig(
            compressionLevel = CompressionLevel.HIGH,
            includeExif      = true,
            redactGpsData    = false
        ),
        cropConfig = CropConfig(
            enabled          = true,
            squareCrop       = true,
            circularCrop     = false
        )
    )
)
```

### Per-launch overrides

Any parameter can be overridden for a single launch without changing the global config:

```kotlin
// Override gallery options once
picker.launchGallery(
    allowMultiple  = true,
    selectionLimit = 5,
    mimeTypes      = listOf(MimeType.IMAGE_JPEG),
    includeExif    = true
)

// Override camera options once
picker.launchCamera(
    cameraCaptureConfig = CameraCaptureConfig(
        compressionLevel = CompressionLevel.LOW
    ),
    onDismiss = { /* user cancelled */ },
    onError   = { exception -> /* handle error */ }
)
```

---

## `ImagePickerResult`

| State | When |
|-------|------|
| `Idle` | Initial state, or after `reset()` |
| `Loading` | Picker is open and waiting for user input |
| `Success(photos)` | User selected one or more photos |
| `Dismissed` | User cancelled without selecting |
| `Error(exception)` | Something went wrong |

```kotlin
when (val result = picker.result) {
    is ImagePickerResult.Success -> {
        val first: PhotoResult? = result.first   // shortcut for single picks
        val all: List<PhotoResult> = result.photos
    }
    else -> Unit
}
```

---

## `PhotoResult`

Every selected or captured image is returned as a `PhotoResult`.

```kotlin
data class PhotoResult(
    val uri      : String,
    val width    : Int?,
    val height   : Int?,
    val fileName : String?,
    val fileSize : Long?,    // bytes
    val mimeType : String?,
    val exif     : ExifData?
)
```

### Extension functions

```kotlin
val photo: PhotoResult = result.photos.first()

// Compose
val painter = photo.loadPainter()       // Painter  — use in Image()
val bitmap  = photo.loadImageBitmap()  // ImageBitmap — use in Canvas

// Raw data
val bytes  = photo.loadBytes()         // ByteArray
val base64 = photo.loadBase64()        // Base64 string (for APIs, uploads)

// File system (kotlinx-io)
val path   = photo.asPath()            // kotlinx.io.files.Path
val exists = photo.exists()            // Boolean
val source = photo.asSource()          // Buffered Source for reading

// Transfer
val sink = SystemFileSystem.sink(Path("copy.jpg"))
photo.transferToSink(sink)
```

---

## EXIF Metadata

Enable `includeExif = true` in `GalleryConfig` or `CameraCaptureConfig`. GPS data is **redacted by default** (`redactGpsData = true`); opt in explicitly.

```kotlin
val exif: ExifData? = photo.exif

exif?.let {
    println("Camera : ${it.cameraModel} by ${it.cameraManufacturer}")
    println("Taken  : ${it.dateTaken}")
    println("ISO    : ${it.iso}  f/${it.aperture}  ${it.shutterSpeed}")
    println("GPS    : ${it.latitude}, ${it.longitude}")  // null if redacted
    println("Size   : ${it.imageWidth}×${it.imageHeight}")
}
```

Available on Android and iOS only.

---

## Compression

Default is **no compression** (`compressionLevel = null`). Pass a level to enable it.

```kotlin
// Camera
CameraCaptureConfig(
    compressionLevel = CompressionLevel.HIGH  // LOW | MEDIUM | HIGH | null (default, no compression)
)

// Gallery — use GalleryConfig, not CameraCaptureConfig
GalleryConfig(
    compressionLevel = CompressionLevel.MEDIUM
)
```

| Level | JPEG Quality | Max Dimension | Use case |
|-------|-------------|---------------|----------|
| `null` (default) | — | original | Preserve original quality |
| `LOW` | 85% | 3840 px | Near-lossless, large files |
| `MEDIUM` | 70% | 1920 px | Balanced — recommended |
| `HIGH` | 50% | 1280 px | Small files, upload-friendly |

`compressionLevel = null` skips all resizing and re-encoding on both Android and iOS — `PhotoResult.fileSize` will reflect the original file size.

---

## Crop

```kotlin
CropConfig(
    enabled            = true,
    // Shapes
    squareCrop         = true,    // rectangular crop with aspect ratio presets
    circularCrop       = true,    // circular crop
    initialShape       = null,    // CropShape.RECTANGLE / CIRCLE; null = circle when offered
    // Aspect ratios
    freeformCrop       = true,    // offer the free aspect ratio
    aspectRatios       = CropConfig.DefaultAspectRatios, // e.g. listOf(CropConfig.FREE, "1:1", "16:9")
    initialAspectRatio = null,    // e.g. "4:5"; null starts free
    aspectRatioLocked  = false,   // true keeps initialAspectRatio and hides the selector
    // Limits
    initialZoom        = 1f,
    minZoom            = 1f,
    maxZoom            = 3f,      // up to 10, useful for very large photos
    minCropSize        = 0,       // smallest crop side in photo pixels, e.g. 256 for avatars
    constrainCropToImageBounds = true,
    // Look and behavior
    grid               = CropGrid.ALWAYS, // WHILE_ADJUSTING or NONE
    allowSkip          = false,
    cropMultiplePhotos = false,   // crop each photo of a multiple selection in turn
    colors             = CropColors.Dark, // or CropColors.Light, or your own colors
    // Re-editing
    initialCrop        = null,    // a CropRequest to open with, e.g. one saved from onCropApplied
    onCropApplied      = null     // receives the applied crop as a CropRequest
)
```

`output`, `tools`, `texts`, `header` and `bottomBar` are described below.

Aspect ratios are written as `"width:height"`, plus `CropConfig.FREE` and `CropConfig.ORIGINAL` (the image's own ratio). The editor also offers straightening, 90° rotation, horizontal flip, pinch zoom and panning the image when zoomed.

Editor gestures and shortcuts:

| Action | Touch | Keyboard |
|--------|-------|----------|
| Undo / redo | Toolbar buttons | ⌘/Ctrl+Z · ⇧⌘/Ctrl+Shift+Z or Ctrl+Y |
| Zoom | Pinch, slider, double tap (2× ⇄ initial) | `+` / `-` |
| Move the image when zoomed | Drag outside the crop or with two fingers | — |
| Rotate 90° / flip | Toolbar buttons | `R` / `F` |
| Apply / cancel | Header buttons | Enter / Esc |
| Stop applying the crop | Cancel button under the progress indicator | Esc |
| Move the crop | Drag inside it | Arrow keys (Shift: 4× faster) |
| Resize the crop | Drag its corners and edges | Alt/Option + ↑ / ↓ |

While resizing or straightening, the editor shows the pixel size of the result.

**Accessibility.** With TalkBack or VoiceOver, the crop area is announced as "Crop area" with the size of the result, and offers actions to move it up, down, left and right, enlarge it and shrink it (each one can be undone). The straighten ruler is an adjustable control, and every button has a description. All of these texts are translated and can be replaced through `CropTexts`.

Profile picture example, a square crop the user cannot change:

```kotlin
CropConfig(enabled = true, circularCrop = false, aspectRatioLocked = true, initialAspectRatio = "1:1")
```

`CropColors(background, panel, content, accent)` styles the editor. When `accent` is null, the editor uses your Material `primary` color if it contrasts well with the panel.

### Cropping several photos

With `cropMultiplePhotos = true` and `launchGallery(allowMultiple = true)`, the editor opens for each picked photo in turn. A bar under the top bar shows the position ("2 / 5") and two actions: keep the current photo uncropped, or **Apply to all**, which crops the current photo and then gives the remaining ones the same shape, centered, with the same rotation and mirroring. `picker.result` receives all the photos, in the order they were picked. Cancelling discards the selection. Without this option, multiple selections are returned uncropped, as before.

```kotlin
rememberImagePickerKMP(
    config = ImagePickerKMPConfig(
        cropConfig = CropConfig(enabled = true, cropMultiplePhotos = true, initialAspectRatio = "4:5")
    )
).launchGallery(allowMultiple = true)
```

### Using the editor directly

`ImageCropView` shows the same editor for a `PhotoResult` you already have. Give it a `modifier` to place it inside your own layout, and `onError` to know when a crop fails:

```kotlin
ImageCropView(
    photoResult = photo,
    cropConfig = CropConfig(enabled = true),
    onAccept = { cropped -> /* use it */ },
    onCancel = { /* close */ },
    onError = { error -> /* show error; the editor stays open */ },
    modifier = Modifier.fillMaxSize()
)
```

Without `onError`, a failed crop returns the original photo through `onAccept` (the previous behavior). In the picker, a failed crop is reported as `ImagePickerResult.Error`.

### Re-editing a crop

`onCropApplied` gives you what the user chose as a `CropRequest` (with a relative area, so it works at any resolution of the same photo). Save it to apply the same crop again with `cropImage`, or pass it as `initialCrop` to let the user adjust it later:

```kotlin
var savedCrop by remember { mutableStateOf<CropRequest?>(null) }

ImageCropView(
    photoResult = originalPhoto,
    cropConfig = CropConfig(
        enabled = true,
        initialCrop = savedCrop,               // reopens with the previous crop; Reset returns to it
        onCropApplied = { savedCrop = it }
    ),
    onAccept = { cropped -> /* use it */ },
    onCancel = { /* close */ }
)
```

### Customizing the editor

```kotlin
CropConfig(
    enabled = true,
    // Hide tools (their keyboard shortcuts are disabled too). CropTools.Minimal hides them all.
    tools = CropTools(straighten = false, flip = false),
    // Replace any text; null keeps the built-in translation.
    texts = CropTexts(title = "Crop your avatar", apply = "Done"),
    // Replace the top bar and/or the bottom panel with your own composables.
    header = { editor ->
        MyTopBar(onClose = editor::cancel, onDone = editor::apply)
    },
    bottomBar = { editor ->
        Row {
            Button(onClick = editor::rotateLeft) { Text("Rotate") }
            Button(onClick = editor::undo, enabled = editor.canUndo) { Text("Undo") }
        }
    }
)
```

Custom texts are not translated by the library; see [Internationalization](#internationalization-i18n). `CropTools` controls `straighten`, `zoom` (slider, pinch, double tap and keys), `aspectRatio`, `shape`, `rotate`, `flip`, `undoRedo` and `reset`. The slots receive a `CropEditorController` with the editor's state (`canUndo`, `canRedo`, `canReset`, `aspectRatio`, `aspectRatios`, `isCircularCrop`, `zoom`, `straightenAngle`, `isApplying`) and actions (`apply`, `cancel`, `skip`, `undo`, `redo`, `reset`, `rotateLeft`, `flip`, `setAspectRatio`, `setCircularCrop`, `setZoom`, `setStraightenAngle`). Custom slots handle system bar insets themselves.

### Crop without the editor

`cropImage` crops a `PhotoResult` in code, with the same memory-safe pipeline as the editor. It is a `suspend` function that runs off the main thread and can be cancelled with its coroutine.

```kotlin
// Centered 512 × 512 avatar
val avatar = cropImage(
    photo,
    CropRequest(area = CropArea.Centered("1:1"), output = CropOutputConfig(maxWidth = 512, maxHeight = 512))
).getOrElse { error -> /* show error */ return }

// Re-apply a saved crop (fractions of the photo work at any resolution), turned 90° clockwise
cropImage(photo, CropRequest(area = CropArea.Relative(0.1f, 0.2f, 0.9f, 0.8f), quarterTurnsClockwise = 1))
```

| `CropRequest` field | Meaning |
|---------------------|---------|
| `area` | `CropArea.Centered(ratio)`, `CropArea.Pixels(left, top, width, height)` or `CropArea.Relative(left, top, right, bottom)`, in the photo as displayed (EXIF applied) |
| `flipHorizontal`, `quarterTurnsClockwise`, `straightenDegrees` | Mirror, then turn by 90° steps plus a fine angle (−45° to 45°, like the editor's straighten ruler) |
| `circular` | Mask the result to a circle (use a square area) |
| `output` | Size, format and quality, as in `CropOutputConfig` |

It returns `Result.failure` with an `IllegalArgumentException` for an invalid request, or a `CropException` when the photo cannot be read or cropped. Cancelling its coroutine stops the work between steps and throws `CancellationException` instead of returning a result.

### Crop output

```kotlin
CropConfig(
    enabled = true,
    output = CropOutputConfig(
        maxWidth  = 1080,                   // scale the result down to fit (never up)
        maxHeight = 1080,
        format    = CropOutputFormat.WEBP,  // AUTO (default), JPEG, PNG or WEBP
        quality   = 80,                     // 1–100 for JPEG/WebP; null keeps the platform default
        metadata  = CropMetadata.WITHOUT_LOCATION // ALL or NONE
    )
)
```

| Option | Default | Notes |
|--------|---------|-------|
| `width` / `height` | `null` | Exact size, scaling up or down. With both (e.g. 1080 × 1350 for a portrait post), the editor locks to that shape, and `cropImage` fills it and trims the rest, centered, without stretching. With only one, the other follows the crop's shape. Takes precedence over the maximums. |
| `maxWidth` / `maxHeight` | `null` | Scale down to fit, keeping the aspect ratio; never scales up. For a 512 × 512 avatar, use both with a locked `"1:1"` ratio. |
| `format` | `AUTO` | PNG when the result needs transparency (circular crop), JPEG otherwise. iOS cannot encode WebP and uses `AUTO` instead. A circular crop saved as JPEG gets a black background. |
| `quality` | `null` | 95 on Android, 90 on iOS. PNG ignores it. |
| `metadata` | `WITHOUT_LOCATION` | EXIF copied from the original photo: date, camera, lens, exposure… `ALL` also keeps the GPS location, `NONE` keeps nothing. Orientation is reset (the crop is upright) and the size is updated. Android and iOS only; Desktop and web crops have no metadata. The cropped `PhotoResult.exif` follows the same choice. |

The crop is exported from the original photo at full resolution. To keep memory bounded with 4K/8K photos, Android decodes only the part of the photo the crop needs (subsampled when the output is smaller), iOS decodes at the resolution the output needs within a budget based on the device's memory, and running out of memory retries at a lower resolution instead of crashing.

### Changes to the crop API

- `freeformCrop` now defaults to `true` (the editor always offered the free ratio); set it to `false` to remove it.
- Implementation details are no longer public: `ApplyCrop`, `CropImageCanvas`, `CropHeaderControls`, `CropControlsPanel`, `CropHandle` and `saveCroppedImageIOS`. Use `ImageCropView` for the editor, `cropImage` to crop in code, and `header`/`bottomBar` to replace the editor's bars.

The crop UI is built with Compose and works on Android, iOS, Desktop (JVM) and the web (JS and Wasm). On Desktop and the web the editor opens after picking a single image when crop is enabled; the cropped image is a temporary file (`file:` URI) on Desktop and a `data:` URL on the web.

---

## PDF Support

Include `MimeType.APPLICATION_PDF` in `mimeTypes` to allow PDF selection alongside images:

```kotlin
picker.launchGallery(
    mimeTypes = listOf(
        MimeType.IMAGE_JPEG,
        MimeType.IMAGE_PNG
    )
)
```

On Android, the library automatically opens the appropriate system picker (gallery for images).

---

## `ImagePickerKMPState` API reference

| Method | Description |
|--------|-------------|
| `launchCamera(...)` | Open the camera picker |
| `launchGallery(...)` | Open the gallery picker |
| `reset()` | Reset result to `Idle` and close any active picker |
| `result` | Current `ImagePickerResult` — observe this in your UI |
| `isCropActive` | `true` while the crop screen is visible |

---

## Internationalization (i18n)

`imagepickerkmp-photo` includes built-in translations powered by `i18nKonfig`. It automatically detects the device language (via `getLanguageDevice()`) and translates all camera, gallery, crop, permissions, and error strings.

Supported out of the box for 14 languages: `en`, `es`, `fr`, `zh`, `ko`, `ja`, `hi`, `th`, `it`, `de`, `ru`, `uk`, `pl`, `nl`.

Texts you set in `CropTexts` replace these translations and are shown as written, in every language. To keep them localized, pass strings your app already translates, for example `CropTexts(title = stringResource(Res.string.crop_title))` built inside a composable. Texts left `null` keep the built-in translations.

---

## Platform support

| Feature | Android | iOS | Desktop | Web |
|---------|:-------:|:---:|:-------:|:---:|
| Camera capture | ✅ | ✅ |    ❌    | ❌ |
| Gallery picking | ✅ | ✅ |    ✅    | ✅ |
| Multiple selection | ✅ | ✅ |    ✅    | ✅ |
| Crop | ✅ | ✅ |❌| ❌ |
| EXIF | ✅ | ✅ |    ❌    | ❌ |
| Compression | ✅ | ✅ |    ❌    | ❌ |
