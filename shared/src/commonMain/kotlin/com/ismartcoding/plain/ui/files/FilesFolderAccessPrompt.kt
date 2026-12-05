package com.ismartcoding.plain.ui.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.files_choose_folder
import com.ismartcoding.plain.i18n.files_choose_folder_help
import com.ismartcoding.plain.platform.permissions.pickStorageDirectory
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.ui.state.launchSafe
import com.ismartcoding.plain.ui.base.PFilledButton
import com.ismartcoding.plain.ui.components.ButtonSize
import org.jetbrains.compose.resources.stringResource

internal class FolderPicker(val choosing: Boolean, val choose: () -> Unit)

@Composable
internal fun rememberFolderPicker(source: ContentSource, onPicked: (suspend (String) -> Unit)? = null): FolderPicker {
    val scope = rememberCoroutineScope()
    var choosing by remember(source) { mutableStateOf(false) }
    return FolderPicker(choosing) {
        if (!choosing) {
            choosing = true
            scope.launchSafe(onDone = { choosing = false }) {
                val path = pickStorageDirectory()
                if (path != null) onPicked?.invoke(path)
            }
        }
    }
}

@Composable
internal fun FilesFolderAccessPrompt(picker: FolderPicker) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PFilledButton(
            text = stringResource(Res.string.files_choose_folder),
            onClick = picker.choose,
            modifier = Modifier.fillMaxWidth(),
            buttonSize = ButtonSize.LARGE,
            enabled = !picker.choosing,
        )
        Text(
            text = stringResource(Res.string.files_choose_folder_help),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
