@file:OptIn(ExperimentalForeignApi::class)

package com.ismartcoding.plain.platform.system

import coil3.PlatformContext
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.ismartcoding.plain.platform.files.writeBytesToPath
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.test.runTest
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUUID
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue

class IosFileThumbnailTest {
    @Test
    fun loadsHeicThumbnailFromLocalPath() = runTest {
        assertFileThumbnail("heic", heicFixture)
    }

    @Test
    fun loadsMovThumbnailFromLocalPath() = runTest {
        assertFileThumbnail("mov", movFixture)
    }

    private suspend fun assertFileThumbnail(extension: String, fixture: String) {
        val path = NSTemporaryDirectory() + NSUUID().UUIDString + "." + extension
        val context = PlatformContext.INSTANCE
        val loader = platformImageLoaderBuilder(context).build()
        try {
            assertTrue(writeBytesToPath(path, Base64.Mime.decode(fixture)))
            val result = loader.execute(ImageRequest.Builder(context).data(path).size(96).build())
            val image = assertIs<SuccessResult>(result, (result as? ErrorResult)?.throwable?.toString()).image
            assertTrue(image.width in 1..96, "Unexpected thumbnail width: ${image.width}")
            assertTrue(image.height in 1 until image.width, "Unexpected thumbnail height: ${image.height}")
        } finally {
            loader.shutdown()
            NSFileManager.defaultManager.removeItemAtPath(path, null)
        }
    }
}

// Synthetic 128 × 64 solid-color fixtures encoded by sips (HEIC) and FFmpeg (QuickTime H.264).
private const val heicFixture = """
    AAAAJGZ0eXBoZWljAAAAAG1pZjFNaVBybWlhZk1pSEJoZWljAAABhW1ldGEAAAAAAAAAIWhkbHIAAAAAAAAAAHBpY3QAAAAA
    AAAAAAAAAAAAAAAAJGRpbmYAAAAcZHJlZgAAAAAAAAABAAAADHVybCAAAAABAAAADnBpdG0AAAAAAAEAAAAjaWluZgAAAAAA
    AQAAABVpbmZlAgAAAAABAABodmMxAAAAAOVpcHJwAAAAxGlwY28AAAATY29scm5jbHgAAgACAAaAAAAADGNsbGkAywBAAAAA
    FGlzcGUAAAAAAAAAgAAAAEAAAAAJaXJvdAAAAAAQcGl4aQAAAAADCAgIAAAAcGh2Y0MBA3AAAACwAAAAAAAe8AD8/fj4AAAL
    A6AAAQAXQAEMAf//A3AAAAMAsAAAAwAAAwAecCShAAEAIkIBAQNwAAADALAAAAMAAAMAHqAUIEHCPiHuRZVNwICBgCCiAAEA
    CUQBwGFyyERTZAAAABlpcG1hAAAAAAAAAAEAAQaBAgMFhoQAAAAeaWxvYwAAAABEAAABAAEAAAABAAABuQAAADAAAAABbWRh
    dAAAAAAAAABAAAAALCgBr6L6RsV//qNv/wA8h5Vh4z+2fMxSX//V0jf/hkj//c+/QD5txfznNrP8
"""

private const val movFixture = """
    AAAAFGZ0eXBxdCAgAAACAHF0ICAAAALlbW9vdgAAAGxtdmhkAAAAAAAAAAAAAAAAAAAD6AAAA+gAAQAAAQAAAAAAAAAAAAAA
    AAEAAAAAAAAAAAAAAAAAAAABAAAAAAAAAAAAAAAAAABAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAgAAAlF0cmFr
    AAAAXHRraGQAAAADAAAAAAAAAAAAAAABAAAAAAAAA+gAAAAAAAAAAAAAAAAAAAAAAAEAAAAAAAAAAAAAAAAAAAABAAAAAAAA
    AAAAAAAAAABAAAAAAIAAAABAAAAAAAAkZWR0cwAAABxlbHN0AAAAAAAAAAEAAAPoAAAAAAABAAAAAAHJbWRpYQAAACBtZGhk
    AAAAAAAAAAAAAAAAAABAAAAAQAB//wAAAAAALWhkbHIAAAAAbWhscnZpZGUAAAAAAAAAAAAAAAAMVmlkZW9IYW5kbGVyAAAB
    dG1pbmYAAAAUdm1oZAAAAAEAAAAAAAAAAAAAACxoZGxyAAAAAGRobHJ1cmwgAAAAAAAAAAAAAAAAC0RhdGFIYW5kbGVyAAAA
    JGRpbmYAAAAcZHJlZgAAAAAAAAABAAAADHVybCAAAAABAAABCHN0YmwAAACkc3RzZAAAAAAAAAABAAAAlGF2YzEAAAAAAAAA
    AQAAAABGRk1QAAACAAAAAgAAgABAAEgAAABIAAAAAAAAAAEMTGF2YyBsaWJ4MjY0AAAAAAAAAAAAAAAAAAAAAAAAAAAY//8A
    AAAuYXZjQwFCwAr/4QAXZ0LACtoIJsBEAAADAAQAAAMACDxImoABAARozg/IAAAAEHBhc3AAAAABAAAAAQAAABhzdHRzAAAA
    AAAAAAEAAAABAABAAAAAABxzdHNjAAAAAAAAAAEAAAABAAAAAQAAAAEAAAAUc3RzegAAAAAAAAAwAAAAAQAAABRzdGNvAAAA
    AAAAAAEAAAMJAAAAIHVkdGEAAAAYqXN3cgAMVcRMYXZmNjMuMS4xMDEAAAAId2lkZQAAADhtZGF0AAAALGWIhDoRigACGPHA
    AED2OAAIeUnJycnJycnXXXXXXXXXXXXXXXXXXXXXXXXg
"""
