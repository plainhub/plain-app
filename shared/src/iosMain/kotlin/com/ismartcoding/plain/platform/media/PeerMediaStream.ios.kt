@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.ismartcoding.plain.platform.media

import com.ismartcoding.plain.rust.graphql.peerResourceCredential
import kotlinx.cinterop.ObjCSignatureOverride
import platform.AVFoundation.*
import platform.Foundation.*
import platform.UniformTypeIdentifiers.UTType
import platform.darwin.NSObject
import platform.darwin.dispatch_get_main_queue

internal class PeerMediaStream(path: String, private val fingerprint: String, private val onError: (String) -> Unit) :
    NSObject(), AVAssetResourceLoaderDelegateProtocol, NSURLSessionDataDelegateProtocol {
    private val url = requireNotNull(NSURL.URLWithString(path)).also { require(it.scheme == "https") }
    private val requests = mutableMapOf<NSURLSessionDataTask, AVAssetResourceLoadingRequest>()
    private var session: NSURLSession? = NSURLSession.sessionWithConfiguration(
        NSURLSessionConfiguration.ephemeralSessionConfiguration.apply { HTTPCookieStorage = null; URLCache = null },
        this, NSOperationQueue.mainQueue,
    )

    // A custom scheme routes every AVFoundation read through the pinned session.
    private val asset = AVURLAsset(checkNotNull(NSURL.URLWithString("plain-media://peer/resource")), null)

    fun playerItem(): AVPlayerItem {
        asset.resourceLoader.setDelegate(this, dispatch_get_main_queue())
        return AVPlayerItem(asset = asset).apply { preferredForwardBufferDuration = 1.0 }
    }

    fun close() {
        asset.resourceLoader.setDelegate(null, null)
        requests.clear()
        session?.invalidateAndCancel()
        session = null
    }

    @ObjCSignatureOverride
    override fun resourceLoader(resourceLoader: AVAssetResourceLoader, shouldWaitForLoadingOfRequestedResource: AVAssetResourceLoadingRequest): Boolean {
        val loading = shouldWaitForLoadingOfRequestedResource
        val data = loading.dataRequest
        val start = data?.requestedOffset ?: 0L
        val end = if (data == null) "0" else if (data.requestsAllDataToEndOfResource) "" else (start + data.requestedLength - 1).toString()
        val request = NSMutableURLRequest.requestWithURL(url)
        request.setValue("bytes=$start-$end", forHTTPHeaderField = "Range")
        val task = session?.dataTaskWithRequest(request) ?: return false
        requests[task] = loading
        task.resume()
        return true
    }

    @ObjCSignatureOverride
    override fun resourceLoader(resourceLoader: AVAssetResourceLoader, didCancelLoadingRequest: AVAssetResourceLoadingRequest) {
        val task = requests.entries.firstOrNull { it.value == didCancelLoadingRequest }?.key ?: return
        requests.remove(task)
        task.cancel()
    }

    override fun URLSession(session: NSURLSession, task: NSURLSessionTask, didReceiveChallenge: NSURLAuthenticationChallenge, completionHandler: (NSURLSessionAuthChallengeDisposition, NSURLCredential?) -> Unit) {
        val credential = peerResourceCredential(didReceiveChallenge, url.host, fingerprint)
        if (credential == null) completionHandler(NSURLSessionAuthChallengeCancelAuthenticationChallenge, null)
        else completionHandler(NSURLSessionAuthChallengeUseCredential, credential)
    }

    override fun URLSession(session: NSURLSession, task: NSURLSessionTask, willPerformHTTPRedirection: NSHTTPURLResponse, newRequest: NSURLRequest, completionHandler: (NSURLRequest?) -> Unit) {
        completionHandler(null)
    }

    override fun URLSession(session: NSURLSession, dataTask: NSURLSessionDataTask, didReceiveResponse: NSURLResponse, completionHandler: (NSURLSessionResponseDisposition) -> Unit) {
        val loading = requests[dataTask]
        val response = didReceiveResponse as NSHTTPURLResponse
        val range = response.valueForHTTPHeaderField("Content-Range")
        val size = range?.substringAfter('/')?.toLongOrNull()
        val data = loading?.dataRequest
        val start = data?.requestedOffset ?: 0L
        val length = response.expectedContentLength
        if (loading == null || response.statusCode != 206L || size == null || start >= size ||
            length !in 1..(size - start) || range != "bytes $start-${start + length - 1}/$size" ||
            (data != null && !data.requestsAllDataToEndOfResource && length > data.requestedLength)) {
            completionHandler(NSURLSessionResponseCancel)
            return
        }
        loading.contentInformationRequest?.apply {
            contentType = response.MIMEType?.let { UTType.typeWithMIMEType(it)?.identifier }
            contentLength = size
            byteRangeAccessSupported = true
        }
        completionHandler(NSURLSessionResponseAllow)
    }

    override fun URLSession(session: NSURLSession, dataTask: NSURLSessionDataTask, didReceiveData: NSData) {
        requests[dataTask]?.dataRequest?.respondWithData(didReceiveData)
    }

    override fun URLSession(session: NSURLSession, task: NSURLSessionTask, didCompleteWithError: NSError?) {
        val loading = requests.remove(task as NSURLSessionDataTask) ?: return
        if (didCompleteWithError == null) loading.finishLoading()
        else {
            loading.finishLoadingWithError(didCompleteWithError)
            onError(didCompleteWithError.localizedDescription)
        }
    }
}
