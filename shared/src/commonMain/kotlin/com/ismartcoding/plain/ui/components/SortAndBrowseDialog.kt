package com.ismartcoding.plain.ui.components

import androidx.compose.runtime.Composable
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.models.MediaSortBy
import com.ismartcoding.plain.ui.files.getTextId
import org.jetbrains.compose.resources.stringResource

@Composable
fun SortAndBrowseDialog(
    sortBy: MediaSortBy,
    sortByEntries: List<MediaSortBy>,
    onSortSelected: (MediaSortBy) -> Unit = {},
    onDismiss: () -> Unit = {},
) {
    RadioDialog(
        title = stringResource(Res.string.sort),
        options = sortByEntries.map { entry ->
            RadioDialogOption(
                text = stringResource(entry.getTextId()),
                selected = sortBy == entry,
                onClick = { onSortSelected(entry) },
            )
        },
        dismissOnSelect = false,
        onDismissRequest = onDismiss,
    )
}
