package com.ismartcoding.plain.ui.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ismartcoding.plain.i18n.Res
import com.ismartcoding.plain.i18n.files_choose_folder
import com.ismartcoding.plain.i18n.files_choose_folder_help
import com.ismartcoding.plain.ui.base.PFilledButton
import com.ismartcoding.plain.ui.components.ButtonSize
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun FilesFolderAccessPrompt(choosingFolder: Boolean, onChooseFolder: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PFilledButton(
            text = stringResource(Res.string.files_choose_folder),
            onClick = onChooseFolder,
            modifier = Modifier.fillMaxWidth(),
            buttonSize = ButtonSize.LARGE,
            enabled = !choosingFolder,
        )
        Text(
            text = stringResource(Res.string.files_choose_folder_help),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
