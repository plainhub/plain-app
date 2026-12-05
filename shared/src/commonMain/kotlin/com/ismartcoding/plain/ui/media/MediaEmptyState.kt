package com.ismartcoding.plain.ui.media

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.photo_access_settings
import com.ismartcoding.plain.i18n.photo_full_access_hint
import com.ismartcoding.plain.platform.system.AppFeatureType
import com.ismartcoding.plain.ui.base.NoDataColumn
import com.ismartcoding.plain.ui.base.PFilledButton
import org.jetbrains.compose.resources.stringResource

internal expect fun hasLimitedPhotoLibraryAccess(): Boolean
internal expect fun photoLibrarySettingsAction(feature: AppFeatureType): (() -> Unit)?

@Composable
internal fun MediaEmptyState(loading: Boolean, openPhotoSettings: (() -> Unit)?) {
    if (loading || openPhotoSettings == null) {
        NoDataColumn(loading = loading)
        return
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(
            text = stringResource(Res.string.photo_full_access_hint),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        PFilledButton(text = stringResource(Res.string.photo_access_settings), onClick = openPhotoSettings)
    }
}
