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
import com.ismartcoding.plain.i18n.manage_photo_access
import com.ismartcoding.plain.i18n.no_accessible_photos
import com.ismartcoding.plain.i18n.no_accessible_videos
import com.ismartcoding.plain.platform.system.DataType
import com.ismartcoding.plain.ui.base.NoDataColumn
import com.ismartcoding.plain.ui.base.PFilledButton
import org.jetbrains.compose.resources.stringResource

internal expect fun hasLimitedPhotoLibraryAccess(): Boolean

@Composable
internal expect fun rememberPhotoLibraryPicker(): (() -> Unit)?

@Composable
internal fun MediaEmptyState(dataType: DataType, loading: Boolean, managePhotoAccess: (() -> Unit)?) {
    if (loading || managePhotoAccess == null) {
        NoDataColumn(loading = loading)
        return
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(
            text = stringResource(if (dataType == DataType.IMAGE) Res.string.no_accessible_photos else Res.string.no_accessible_videos),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        PFilledButton(text = stringResource(Res.string.manage_photo_access), onClick = managePhotoAccess)
    }
}
