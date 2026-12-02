package com.ismartcoding.plain.ui.chat.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.features.shares.ShareExpiry
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.models.ManagedStorageRoot
import com.ismartcoding.plain.ui.base.BottomActionButtons
import com.ismartcoding.plain.ui.base.PCard
import com.ismartcoding.plain.ui.base.PFilledButton
import com.ismartcoding.plain.ui.base.PFilterChip
import com.ismartcoding.plain.ui.base.PListItem
import com.ismartcoding.plain.ui.base.VerticalSpace
import com.ismartcoding.plain.ui.components.ClipboardTextField
import com.ismartcoding.plain.ui.components.FolderPickSheet
import com.ismartcoding.plain.ui.files.label
import com.ismartcoding.plain.ui.navigation.LocalContentSource
import com.ismartcoding.plain.ui.resources.Res as UiRes
import com.ismartcoding.plain.ui.resources.folder
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FolderShareSheet(
    onDismiss: () -> Unit,
    onConfirm: (dirPath: String, name: String, expiry: ShareExpiry) -> Unit,
) {
    val source = LocalContentSource.current
    var expiry by remember(source) { mutableStateOf(ShareExpiry.DAY_7) }
    var draft by remember(source) { mutableStateOf<ManagedStorageRoot?>(null) }
    FolderPickSheet(onDismiss = onDismiss, source = source) { location ->
        val folder = location.current
        val name = draft?.takeIf { it.path == folder.path }?.name ?: folder.name
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            PCard(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                PListItem(
                    title = folder.name,
                    subtitle = (listOf(location.root) + location.folders).joinToString(" / ") { it.name.ifBlank { it.path } },
                    icon = UiRes.drawable.folder,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            VerticalSpace(16.dp)
            ClipboardTextField(
                value = name,
                label = stringResource(Res.string.name),
                placeholder = stringResource(Res.string.share_name_placeholder),
                onValueChange = { draft = folder.copy(name = it) },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            VerticalSpace(8.dp)
            Text(
                text = stringResource(Res.string.share_expiry),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            VerticalSpace(8.dp)
            FlowRow(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ShareExpiry.entries.forEach { item ->
                    PFilterChip(
                        selected = expiry == item,
                        onClick = { expiry = item },
                        label = { Text(stringResource(item.label)) },
                    )
                }
            }
        }
        BottomActionButtons {
            PFilledButton(
                text = stringResource(Res.string.send_to_chat),
                onClick = { onConfirm(folder.path, name.trim().ifEmpty { folder.name }, expiry) },
                modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            )
        }
    }
}
