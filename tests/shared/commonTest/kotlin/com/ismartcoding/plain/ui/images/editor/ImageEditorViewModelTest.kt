package com.ismartcoding.plain.ui.images.editor

import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewModelScope
import com.ismartcoding.plain.features.images.editor.ImageEditorProjectsClient
import com.ismartcoding.plain.lib.JsonHelper
import com.ismartcoding.plain.rust.graphql.GraphqlClient
import com.ismartcoding.plain.rust.graphql.GraphqlResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class ImageEditorViewModelTest {
    @Test
    fun deletionRefreshesTheProjectListWithoutAnExternalEvent() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val store = ViewModelStore()
        try {
            var reads = 0
            var deleted = false
            val client = GraphqlClient { operation ->
                val data = when {
                    "deleteImageEditorProject" in operation.query -> {
                        deleted = true
                        """{"deleteImageEditorProject":true}"""
                    }
                    "imageEditorProjects" in operation.query -> {
                        reads++
                        if (deleted) """{"imageEditorProjects":[]}"""
                        else """{"imageEditorProjects":[{"id":"project","thumbnail":null,"canvasWidth":32,"canvasHeight":24,"updatedAt":"2026-01-01T00:00:00Z"}]}"""
                    }
                    else -> error("Unexpected operation")
                }
                GraphqlResponse(data = JsonHelper.jsonDecode(data))
            }
            val model = ImageEditorViewModel(ImageEditorProjectsClient(client))
            store.put("projects", model)
            model.loadAsync()
            assertEquals("project", model.itemsFlow.value.single().id)
            model.deleteProject("project")
            model.viewModelScope.coroutineContext.job.children.forEach { it.join() }
            assertEquals(emptyList(), model.itemsFlow.value)
            assertEquals(2, reads)
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }
}
