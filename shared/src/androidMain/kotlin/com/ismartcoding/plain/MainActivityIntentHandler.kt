package com.ismartcoding.plain

import com.ismartcoding.plain.ui.app.MainViewModel

import com.ismartcoding.plain.ui.app.navControllerState
import com.ismartcoding.plain.app.AppIntents
import com.ismartcoding.plain.app.IntentExtras

import android.content.Intent
import androidx.navigation.NavDestination.Companion.hasRoute
import com.ismartcoding.plain.ui.navigation.LauncherShortcutTools
import com.ismartcoding.plain.ui.i18n.LocaleHelper
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.not_supported_error
import com.ismartcoding.plain.lib.extensions.isAudioFast
import com.ismartcoding.plain.ui.components.DialogHelper
import com.ismartcoding.plain.ui.navigation.Routing
import com.ismartcoding.plain.ui.navigation.navigatePdf
import com.ismartcoding.plain.ui.navigation.navigateShareImage
import com.ismartcoding.plain.ui.navigation.navigateTextFile
import com.ismartcoding.plain.app.InternalIntentOrigin
import com.ismartcoding.plain.platform.files.ExternalUriGuard
import com.ismartcoding.plain.lib.logcat.LogCat

internal fun MainActivity.handleIntent(intent: Intent) {
    LauncherShortcutTools.ALL.firstOrNull { intent.action == AppIntents.actionOpenShortcut(it) }
        ?.let { MainViewModel.openLauncherShortcut(it) }

    // Internal-only navigation extras are honored only when the intent carries the
    // per-install secret that PlainApp attaches to intents it creates itself.
    val internalOrigin = InternalIntentOrigin.isInternal(this, intent)

    if (internalOrigin) intent.getStringExtra(IntentExtras.CHAT_TARGET_ID)?.let { targetId ->
        val nav = navControllerState.value
        val alreadyThere = nav?.currentBackStackEntry?.destination?.hasRoute(Routing.Chat::class) == true
        if (!alreadyThere) nav?.navigate(Routing.Chat(targetId))
    }

    if (internalOrigin) intent.getStringExtra(IntentExtras.SHARE_IMAGE_PATH)?.let { path ->
        val nav = navControllerState.value
        nav?.navigateShareImage(path, intent.getStringExtra(IntentExtras.SHARE_IMAGE_NAME) ?: "")
    }

    if (intent.action == Intent.ACTION_VIEW) {
        val uri = intent.data ?: return
        // Reject other apps' attempts to make PlainApp open its own private files or
        // its own FileProvider. PlainApp's own intents (e.g. ShareActivity opening a
        // cached share copy) are marked as internal.
        if (!internalOrigin && !ExternalUriGuard.isAllowed(this, uri)) {
            LogCat.w("Rejected external VIEW intent for app-private URI")
            DialogHelper.showErrorMessage(LocaleHelper.getString(Res.string.not_supported_error))
            return
        }
        val mimeType = contentResolver.getType(uri) ?: intent.type
        if (mimeType != null) {
            if (mimeType.startsWith("text/")) navControllerState.value?.navigateTextFile(uri.toString())
            else if (mimeType == "application/pdf") navControllerState.value?.navigatePdf(uri.toString())
            else DialogHelper.showErrorMessage(LocaleHelper.getString(Res.string.not_supported_error))
        } else {
            DialogHelper.showErrorMessage(LocaleHelper.getString(Res.string.not_supported_error))
        }
    } else if (intent.action == AppIntents.ACTION_PLAY_MEDIA) {
        val path = intent.getStringExtra(Constants.EXTRA_MEDIA_PATH) ?: return
        // Pinned home-screen media shortcuts created before this check carry no marker,
        // so unmarked requests are still allowed for media outside app-private storage.
        if (!internalOrigin && !ExternalUriGuard.isAllowed(this, path)) {
            LogCat.w("Rejected external PLAY_MEDIA intent for app-private path")
            return
        }
        if (path.isAudioFast()) {
            navControllerState.value?.navigate(Routing.PlayMedia(path))
        } else {
            // Images/videos preview as an overlay above the app UI (no black route).
            MainViewModel.shortcutMediaPath.value = path
        }
    }
}
