package com.ismartcoding.plain.ui.files.documents

import androidx.lifecycle.viewModelScope
import com.ismartcoding.plain.ui.state.launchSafe
import com.ismartcoding.plain.features.media.mediaSearchQuery
import com.ismartcoding.plain.ui.components.DialogHelper
import com.ismartcoding.plain.rust.graphql.ContentSource
import com.ismartcoding.plain.ui.media.BaseMediaViewModel
import com.ismartcoding.plain.ui.state.VTabData

import com.ismartcoding.plain.models.Doc as Document
import com.ismartcoding.plain.i18n.*
import com.ismartcoding.plain.ui.i18n.LocaleHelper
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import com.ismartcoding.plain.platform.system.DataType

class DocsViewModel internal constructor(source: ContentSource = ContentSource.Local) : BaseMediaViewModel<Document>(source, DataType.DOC) {
    override val showFoldersAsList = true
    val scrollStateMap = mutableStateMapOf<Int, LazyListState>()
    val fileType = mutableStateOf("")
    override val fileExtension: String get() = fileType.value
    var tabs = mutableStateOf(listOf<VTabData>())

    fun prepareFile(path: String, onReady: (String) -> Unit) {
        if (source is ContentSource.Local) {
            onReady(path)
        } else {
            viewModelScope.launchSafe {
                DialogHelper.showLoading()
                try { onReady(source.fileForOpen(path)) }
                finally { DialogHelper.hideLoading() }
            }
        }
    }

    override suspend fun refreshCounts() {
        total.intValue = countMediaAsync(getTotalQuery())
        if (!trash.value) {
            val trashCount = countMediaAsync(mediaSearchQuery(trash = true, bucketId = bucketId.value))
            val extGroups = source.catalog.docExtGroups(getQuery(extension = ""))
            val trashTabs = listOf(VTabData(LocaleHelper.getStringAsync(Res.string.trash), "trash", trashCount))
            val extensions = extGroups.map { VTabData(it.first, it.first.lowercase(), it.second) }
            tabs.value = listOf(VTabData(LocaleHelper.getStringAsync(Res.string.all), "", total.intValue)) + trashTabs + extensions
        }
    }
}
