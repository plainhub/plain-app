@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.ismartcoding.plain.ui.tools

import okio.Path
import platform.AVFoundation.AVAssetImageGenerator
import platform.AVFoundation.AVURLAsset
import platform.CoreMedia.CMTimeMake
import platform.Foundation.NSURL
import platform.Photos.PHAssetChangeRequest
import platform.Photos.PHPhotoLibrary
import platform.UIKit.UIImage
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine

internal actual suspend fun saveCameraMedia(movie: Path, photo: Boolean) {
    val url = NSURL.fileURLWithPath(movie.toString())
    val still = if (photo) suspendCoroutine<UIImage> { result ->
        val generator = AVAssetImageGenerator(AVURLAsset(url, null))
        generator.appliesPreferredTrackTransform = true
        generator.generateCGImageAsynchronouslyForTime(CMTimeMake(0, 1)) { image, _, error ->
            if (image != null) result.resume(UIImage.imageWithCGImage(image))
            else result.resumeWithException(IllegalStateException(error?.localizedDescription))
        }
    } else null
    suspendCoroutine<Unit> { result ->
        PHPhotoLibrary.sharedPhotoLibrary().performChanges({
            if (still != null) PHAssetChangeRequest.creationRequestForAssetFromImage(still)
            else PHAssetChangeRequest.creationRequestForAssetFromVideoAtFileURL(url)
        }) { ok, error ->
            if (ok) result.resume(Unit)
            else result.resumeWithException(IllegalStateException(error?.localizedDescription))
        }
    }
}
