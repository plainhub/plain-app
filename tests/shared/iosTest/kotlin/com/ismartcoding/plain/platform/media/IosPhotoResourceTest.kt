@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.ismartcoding.plain.platform.media

import com.ismartcoding.plain.lib.toByteArray
import com.ismartcoding.plain.lib.toNSData
import platform.CoreGraphics.CGDataProviderCopyData
import platform.CoreGraphics.CGImageGetDataProvider
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.CFBridgingRelease
import platform.Foundation.NSData
import platform.Photos.*
import platform.UIKit.UIColor
import platform.UIKit.UIGraphicsBeginImageContextWithOptions
import platform.UIKit.UIGraphicsEndImageContext
import platform.UIKit.UIGraphicsGetImageFromCurrentImageContext
import platform.UIKit.UIImage
import platform.UIKit.UIImageOrientation
import platform.UIKit.UIImagePNGRepresentation
import platform.UIKit.UIRectFill
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class IosPhotoResourceTest {
    @Test
    fun imagesPreferCurrentEditsAndNeverReadTheLivePhotoVideoInstead() {
        assertEquals(2, IosPhotoResource.resourceIndex(PHAssetMediaTypeImage,
            listOf(PHAssetResourceTypePairedVideo, PHAssetResourceTypePhoto, PHAssetResourceTypeFullSizePhoto)))
        assertEquals(1, IosPhotoResource.resourceIndex(PHAssetMediaTypeImage,
            listOf(PHAssetResourceTypePairedVideo, PHAssetResourceTypePhoto)))
    }

    @Test
    fun videosPreferCurrentEditsAndKeepTheOriginalWhenUnedited() {
        assertEquals(1, IosPhotoResource.resourceIndex(PHAssetMediaTypeVideo,
            listOf(PHAssetResourceTypeVideo, PHAssetResourceTypeFullSizeVideo)))
        assertEquals(0, IosPhotoResource.resourceIndex(PHAssetMediaTypeVideo,
            listOf(PHAssetResourceTypeVideo)))
    }

    @Test
    fun auxiliaryResourcesAndUnsupportedKindsCannotStandInForTheAsset() {
        assertFailsWith<IllegalStateException> {
            IosPhotoResource.resourceIndex(PHAssetMediaTypeImage, listOf(PHAssetResourceTypeAdjustmentData, PHAssetResourceTypePairedVideo))
        }
        assertFailsWith<IllegalStateException> {
            IosPhotoResource.resourceIndex(PHAssetMediaTypeUnknown, listOf(PHAssetResourceTypePhoto))
        }
    }

    @Test
    fun photoThumbnailEncodesLessDataWithIdenticalPixels() {
        for (width in listOf(256.0, 1024.0)) {
            val image = stripedImage(width)
            val baseline = assertNotNull(UIImagePNGRepresentation(image)).toByteArray()
            val png = assertNotNull(IosPhotoResource.encodeThumbnail(image))

            assertTrue(png.size < baseline.size, "Expected fewer bytes than UIKit PNG for width $width")
            assertContentEquals(decodedPixels(baseline), decodedPixels(png))
        }
    }

    @Test
    fun photoThumbnailPreservesUIKitRotation() {
        val bitmap = assertNotNull(stripedImage(256.0).CGImage)
        val rotated = UIImage.imageWithCGImage(bitmap, 1.0, UIImageOrientation.UIImageOrientationRight)
        assertContentEquals(
            assertNotNull(UIImagePNGRepresentation(rotated)).toByteArray(),
            IosPhotoResource.encodeThumbnail(rotated),
        )
    }

    private fun stripedImage(width: Double): UIImage {
        val stripeWidth = width / 256.0
        UIGraphicsBeginImageContextWithOptions(CGSizeMake(width, 256.0), false, 1.0)
        try {
            for (stripe in 0 until 256) {
                UIColor.colorWithRed(
                    (stripe * 97 % 256) / 255.0,
                    (stripe * 161 % 256) / 255.0,
                    (stripe * 211 % 256) / 255.0,
                    (stripe * 31 % 176 + 80) / 255.0,
                ).setFill()
                UIRectFill(CGRectMake(stripe * stripeWidth, 0.0, stripeWidth, 256.0))
            }
            return assertNotNull(UIGraphicsGetImageFromCurrentImageContext())
        } finally {
            UIGraphicsEndImageContext()
        }
    }

    private fun decodedPixels(png: ByteArray): ByteArray {
        val image = assertNotNull(UIImage.imageWithData(png.toNSData()))
        val bitmap = assertNotNull(image.CGImage)
        val bytes = assertNotNull(CGDataProviderCopyData(CGImageGetDataProvider(bitmap)))
        return (CFBridgingRelease(bytes) as NSData).toByteArray()
    }
}
