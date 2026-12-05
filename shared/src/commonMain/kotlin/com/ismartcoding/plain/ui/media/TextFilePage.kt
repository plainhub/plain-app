package com.ismartcoding.plain.ui.media

import com.ismartcoding.plain.ui.navigation.LocalContentSource
import com.ismartcoding.plain.rust.graphql.ContentSource
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import com.ismartcoding.plain.lib.extensions.isOfficeFile
import com.ismartcoding.plain.lib.extensions.getFilenameFromPath
import com.ismartcoding.plain.features.files.TextFileType
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.ui.navigation.PBackHandler
import com.ismartcoding.plain.ui.i18n.LocaleHelper
import com.ismartcoding.plain.ui.components.NavigationBackIcon
import com.ismartcoding.plain.ui.components.NavigationCloseIcon
import com.ismartcoding.plain.ui.base.PCircularProgressIndicator
import com.ismartcoding.plain.ui.base.PScaffold
import com.ismartcoding.plain.ui.base.PTopAppBar
import com.ismartcoding.plain.ui.components.codeeditor.CodeEditor
import com.ismartcoding.plain.ui.components.codeeditor.EditorLoadState
import com.ismartcoding.plain.ui.files.text.TextFileViewModel
import com.ismartcoding.plain.ui.components.DialogHelper
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextFilePage(
    navController: NavHostController,
    path: String,
    title: String,
    mediaId: String = "",
    type: String = TextFileType.DEFAULT.name,
    source: ContentSource = LocalContentSource.current,
    textFileVM: TextFileViewModel = viewModel { TextFileViewModel(source) },
) {
    val isDocument = (title.ifEmpty { path.getFilenameFromPath() }).isOfficeFile()
    var isSaving by remember { mutableStateOf(false) }
    // Close affordances in edit mode (X / back) exit edit mode, not the page.
    fun requestClose() {
        if (textFileVM.controller.isDirty.value) {
            DialogHelper.showConfirmDialog(
                title = LocaleHelper.getString(Res.string.discard_changes),
                message = LocaleHelper.getString(Res.string.discard_changes_text),
                confirmButton = Pair(LocaleHelper.getString(Res.string.ok)) {
                    textFileVM.exitEditMode(discard = true)
                },
                dismissButton = Pair(LocaleHelper.getString(Res.string.cancel)) {},
            )
        } else textFileVM.exitEditMode(discard = false)
    }
    val rotation by animateFloatAsState(
        targetValue = if (isSaving) 360f else 0f,
        animationSpec = tween(durationMillis = 600),
        label = "save_rotation",
    )

    LaunchedEffect(Unit) {
        textFileVM.loadConfigAsync()
        if (isDocument) textFileVM.loadDocumentAsync(path)
        else textFileVM.loadFileAsync(path, mediaId, gotoEnd = type == TextFileType.APP_LOG.name)
    }

    if (textFileVM.showMoreActions.value) {
        ViewTextFileBottomSheet(textFileVM, path, textFileVM.file.value, onDeleted = {
            navController.navigateUp()
        })
    }

    PBackHandler(enabled = !textFileVM.controller.readOnly.value) {
        requestClose()
    }

    PScaffold(
        topBar = {
            PTopAppBar(
                title = title.ifEmpty { path.getFilenameFromPath() },
                onNavigateBack = { navController.navigateUp() },
                navigationIcon = {
                    if (textFileVM.controller.readOnly.value) {
                        NavigationBackIcon { navController.navigateUp() }
                    } else {
                        NavigationCloseIcon { requestClose() }
                    }
                },
                actions = {
                    TextFilePageActions(
                        textFileVM = textFileVM,
                        documentPreview = isDocument,
                        type = type,
                        path = path,
                        isSaving = isSaving,
                        rotation = rotation,
                        onSavingChanged = { isSaving = it },
                    )
                },
            )
        },
        content = { paddingValues ->
            val loadState = textFileVM.controller.loadState.value
            Box(
                modifier = Modifier
                    .padding(top = paddingValues.calculateTopPadding())
                    .padding(bottom = paddingValues.calculateBottomPadding())
                    .fillMaxSize(),
            ) {
                if (isDocument) {
                    val markdown = textFileVM.documentPreview.value
                    val error = textFileVM.documentError.value
                    when {
                        error.isNotEmpty() -> Text(text = error, modifier = Modifier.align(Alignment.Center).padding(16.dp))
                        markdown != null -> com.ismartcoding.plain.ui.editor.markdown.MarkdownText(
                            text = markdown,
                            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                        )
                        else -> PCircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    }
                } else if (loadState is EditorLoadState.Error) {
                    Text(
                        text = loadState.message,
                        modifier = Modifier.align(Alignment.Center).padding(16.dp),
                    )
                } else {
                    if (loadState is EditorLoadState.Ready) {
                        CodeEditor(
                            controller = textFileVM.controller,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            PCircularProgressIndicator()
                        }
                    }
                }
            }
        },
    )
}
