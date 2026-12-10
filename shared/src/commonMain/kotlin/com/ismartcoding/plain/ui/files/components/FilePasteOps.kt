package com.ismartcoding.plain.ui.files.components

import com.ismartcoding.plain.features.files.*
import com.ismartcoding.plain.ui.files.*
import com.ismartcoding.plain.ui.components.DialogHelper
import com.ismartcoding.plain.ui.files.FilesViewModel
import kotlinx.coroutines.CancellationException

internal suspend fun executeCutFiles(filesVM: FilesViewModel, onComplete: () -> Unit) =
    executePaste(filesVM,FileTaskType.MOVE,onComplete)

internal suspend fun executeCopyFiles(filesVM: FilesViewModel, onComplete: () -> Unit) =
    executePaste(filesVM,FileTaskType.COPY,onComplete)

private suspend fun executePaste(filesVM: FilesViewModel, type: FileTaskType, onComplete: () -> Unit) {
    val pending = if (type == FileTaskType.MOVE) filesVM.cutFiles else filesVM.copyFiles
    val files = pending.toList()
    if (files.isEmpty()) return
    DialogHelper.showLoading()
    try {
        val tasks = filesVM.source.tasks
        val task = tasks.awaitCompletion(tasks.execute(type, files.map { it.path }, filesVM.selectedPath))
        val completed = task.completedPaths.toSet()
        pending.removeAll { it.path in completed }
        if (task.status == FileTaskStatus.ERROR) DialogHelper.showErrorMessage(task.error)
    } catch (canceled: CancellationException) { throw canceled }
    catch (error: Exception) { DialogHelper.showErrorMessage(error.message ?: error.toString()) }
    finally {
        DialogHelper.hideLoading()
        filesVM.showPasteBar.value = pending.isNotEmpty()
        onComplete()
    }
}
