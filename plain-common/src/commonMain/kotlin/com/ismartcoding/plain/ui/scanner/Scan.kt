package com.ismartcoding.plain.ui.scanner

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Modifier

/** A frame freezes only when [onScanResult] stops detection after confirmation. */
@Composable
expect fun ScanCameraView(
    cameraDetecting: MutableState<Boolean>,
    freezeFrame: MutableState<ScannedFrame?>,
    modifier: Modifier = Modifier,
    onScanResult: (List<ScannedCode>) -> Unit,
)

/** Creates a decoder that can read image-picker URIs on the current platform. */
@Composable
expect fun rememberQrImageDecoder(): suspend (String) -> ScannedImage?
