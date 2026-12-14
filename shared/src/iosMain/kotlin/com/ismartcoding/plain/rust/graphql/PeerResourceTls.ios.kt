@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.ismartcoding.plain.rust.graphql

import com.ismartcoding.plain.lib.crypto.sha256
import kotlinx.cinterop.readBytes
import platform.CoreFoundation.CFDataGetBytePtr
import platform.CoreFoundation.CFDataGetLength
import platform.CoreFoundation.CFRelease
import platform.Foundation.*
import platform.Security.SecCertificateCopyData
import platform.Security.SecTrustGetCertificateAtIndex

internal fun peerSessionConfiguration() = NSURLSessionConfiguration.ephemeralSessionConfiguration.apply {
    HTTPCookieStorage = null
    URLCache = null
}

internal fun completePeerChallenge(
    challenge: NSURLAuthenticationChallenge,
    host: String?,
    fingerprint: String,
    complete: (NSURLSessionAuthChallengeDisposition, NSURLCredential?) -> Unit,
) {
    val credential = peerResourceCredential(challenge, host, fingerprint)
    if (credential == null) complete(NSURLSessionAuthChallengeCancelAuthenticationChallenge, null)
    else complete(NSURLSessionAuthChallengeUseCredential, credential)
}

private fun peerResourceCredential(challenge: NSURLAuthenticationChallenge, host: String?, fingerprint: String): NSURLCredential? {
    val space = challenge.protectionSpace
    if (space.authenticationMethod != NSURLAuthenticationMethodServerTrust || space.host != host) return null
    val trust = space.serverTrust ?: return null
    val leaf = SecTrustGetCertificateAtIndex(trust, 0) ?: return null
    val data = SecCertificateCopyData(leaf) ?: return null
    val digest = try {
        CFDataGetBytePtr(data)?.readBytes(CFDataGetLength(data).toInt())?.let(::sha256)
    } finally { CFRelease(data) }
    return if (digest?.toHexString() == fingerprint) NSURLCredential.credentialForTrust(trust) else null
}
