package com.ismartcoding.plain.ui.components

import com.ismartcoding.plain.i18n.*

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import org.jetbrains.compose.resources.stringResource
import com.ismartcoding.plain.lib.withIO
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun FileRenameDialog(
    path: String,
    onDismiss: () -> Unit,
    onRename: suspend (path: String, newName: String) -> String?,
    onRenamed: suspend (newPath: String) -> Unit,
) {
    val oldName = path.substringAfterLast("/")
    FileNameDialog(
        title = stringResource(Res.string.rename),
        value = oldName,
        placeholder = oldName,
        confirmText = stringResource(Res.string.save),
        onDismiss = onDismiss,
        submit = { name -> onRename(path, name) },
        onSuccess = onRenamed,
    )
}

@Composable
internal fun <T : Any> FileNameDialog(
    title: String,
    onDismiss: () -> Unit,
    submit: suspend (String) -> T?,
    onSuccess: suspend (T) -> Unit,
    value: String = "",
    placeholder: String = stringResource(Res.string.name),
    confirmText: String = stringResource(Res.string.confirm),
    showLoading: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    var submitting by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    TextFieldDialog(
        title = title,
        value = value,
        placeholder = placeholder,
        confirmText = confirmText,
        readOnly = submitting,
        validator = { it.isNotBlank() && it != "." && it != ".." && '/' !in it && '\\' !in it },
        validationErrorText = stringResource(Res.string.invalid_value),
        errorText = if (failed) stringResource(Res.string.failed) else "",
        onValueChange = { failed = false },
        onDismissRequest = onDismiss,
        onConfirm = { name ->
            if (!submitting) {
                submitting = true
                scope.launch {
                    if (showLoading) DialogHelper.showLoading()
                    val result = try {
                        withIO { submit(name) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    } finally {
                        if (showLoading) DialogHelper.hideLoading()
                    }
                    if (result == null) {
                        submitting = false
                        failed = true
                    } else {
                        onSuccess(result)
                        onDismiss()
                    }
                }
            }
        },
    )
}
