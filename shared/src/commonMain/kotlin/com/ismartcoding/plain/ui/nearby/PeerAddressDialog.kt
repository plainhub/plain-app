package com.ismartcoding.plain.ui.nearby

import androidx.compose.runtime.Composable
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.connect_by_address_hint
import com.ismartcoding.plain.i18n.connect_by_address_invalid
import com.ismartcoding.plain.ui.components.TextFieldDialog
import org.jetbrains.compose.resources.stringResource

internal fun parsePeerAddress(raw: String, defaultPort: Int = 8443): Pair<String, Int>? {
    val stripped = raw.trim()
        .removePrefix("https://")
        .removePrefix("http://")
        .trimEnd('/')
    if (stripped.isEmpty() || '/' in stripped || stripped.any(Char::isWhitespace)) return null

    val (host, port) = if (stripped.startsWith('[')) {
        val close = stripped.indexOf(']')
        if (close <= 1) return null
        val h = stripped.substring(1, close)
        val rest = stripped.substring(close + 1)
        val p = when {
            rest.isEmpty() -> defaultPort
            rest.startsWith(':') -> rest.substring(1).toIntOrNull() ?: return null
            else -> return null
        }
        h to p
    } else {
        val colonCount = stripped.count { it == ':' }
        when (colonCount) {
            0 -> stripped to defaultPort
            1 -> {
                val (h, pText) = stripped.split(':', limit = 2)
                h to (pText.toIntOrNull() ?: return null)
            }
            // Bare IPv6 literal without brackets
            else -> stripped to defaultPort
        }
    }
    if (host.isEmpty() || port !in 1..65535) return null
    return host to port
}

internal fun formatPeerAddress(host: String, port: Int): String =
    if (':' in host) "[$host]:$port" else "$host:$port"

@Composable
internal fun PeerAddressDialog(
    title: String,
    confirmText: String,
    initialHost: String = "",
    initialPort: Int = 8443,
    onDismiss: () -> Unit,
    onConfirm: (host: String, port: Int) -> Unit,
) {
    val initialValue = if (initialHost.isEmpty()) "" else formatPeerAddress(initialHost, initialPort)
    TextFieldDialog(
        title = title,
        value = initialValue,
        placeholder = stringResource(Res.string.connect_by_address_hint),
        confirmText = confirmText,
        validationErrorText = stringResource(Res.string.connect_by_address_invalid),
        validator = { parsePeerAddress(it, initialPort) != null },
        onDismissRequest = onDismiss,
        onConfirm = { raw ->
            parsePeerAddress(raw, initialPort)?.let { (host, port) -> onConfirm(host, port) }
        },
    )
}
