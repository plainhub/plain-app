package com.ismartcoding.plain.tests

import java.util.UUID
import com.ismartcoding.plain.rust.graphql.GraphqlRequest
import com.ismartcoding.plain.rust.graphql.GraphqlApi

import android.os.Environment
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ismartcoding.plain.features.files.*
import com.ismartcoding.plain.Prefs
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import com.ismartcoding.plain.models.FileTask
import com.ismartcoding.plain.platform.files.scanFileTaskPaths

@RunWith(AndroidJUnit4::class)
class FileTaskRustHttpTest {
    private suspend fun awaitTask(id: String): FileTask {
        while (true) {
            val task = checkNotNull(TestFileTaskClient.list(0, Int.MAX_VALUE).find { it.id == id })
            if (task.status == FileTaskStatus.DONE || task.status == FileTaskStatus.ERROR) return task
            delay(100)
        }
    }

    @Test
    fun fileTasksCopyMoveTrackActualTargetsAndReportRealFailures() = runBlocking {
        val root = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,"file-task-${UUID.randomUUID()}").apply { mkdirs() }
        val external = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),"file-task-${UUID.randomUUID()}")
        val originalPermissions = Prefs.apiAccessFeatures.value
        try {
            val source = File(root,"source.txt").apply { writeText("synthetic") }
            val targetDir = File(root,"target").apply { mkdirs() }
            val target = File(targetDir,"source.txt").apply { writeText("existing") }
            val second = File(root,"second.txt").apply { writeText("two") }
            val copied = TestFileTaskClient.create(FileTaskType.COPY,listOf(source.path, second.path), targetDir.path)
            assertEquals(FileTaskStatus.QUEUED, copied.status)
            val done = withTimeout(20_000) { awaitTask(copied.id) }
            assertEquals(FileTaskStatus.DONE,done.status)
            assertEquals("existing",target.readText())
            assertEquals("synthetic",File(targetDir,"source (1).txt").readText())
            assertEquals(listOf(source.path, second.path), done.completedPaths)
            assertEquals(done.completedPaths,TestFileTaskClient.list(0, Int.MAX_VALUE).find { it.id == done.id }!!.completedPaths)
            assertFalse(File(targetDir,"source (2).txt").exists())
            assertTrue(TestFileTaskClient.list(0,0).isEmpty())
            val movedRoot = File(root,"moved").apply { mkdirs() }
            val moved = TestFileTaskClient.create(FileTaskType.MOVE,listOf(File(targetDir,"source (1).txt").path), movedRoot.path)
            assertEquals(FileTaskStatus.DONE,withTimeout(20_000) { awaitTask(moved.id) }.status)
            assertFalse(File(targetDir,"source (1).txt").exists())
            assertEquals("synthetic",File(movedRoot,"source (1).txt").readText())
            assertTrue(runCatching { TestFileTaskClient.create(FileTaskType.COPY, listOf(File(root,"missing").path), root.path) }.isFailure)
            assertFalse(File(root,"missing").exists())
            check(external.mkdirs())
            val externalCopy = TestFileTaskClient.create(FileTaskType.COPY,listOf(source.path), external.path)
            assertEquals(FileTaskStatus.DONE,withTimeout(25_000) { awaitTask(externalCopy.id) }.status)
            val externalSource = File(external,source.name)
            assertEquals("synthetic",externalSource.readText())
            val externalDestination = File(external,"moved").apply { mkdirs() }
            val externalTarget = File(externalDestination,source.name)
            val externalMove = TestFileTaskClient.create(FileTaskType.MOVE,listOf(externalSource.path), externalDestination.path)
            assertEquals(FileTaskStatus.DONE,withTimeout(25_000) { awaitTask(externalMove.id) }.status)
            assertFalse(externalSource.exists())
            assertEquals("synthetic",externalTarget.readText())
            var rejected = false
            try { TestFileTaskClient.create(FileTaskType.COPY,listOf("/system/test"), root.path) }
            catch (_: Exception) { rejected = true }
            assertTrue(rejected)
            val spoofedCaller = runCatching { GraphqlApi.execute(GraphqlRequest<JsonObject>("query { " + "fileTasks(query: ${JsonPrimitive("")}, clientId: ${JsonPrimitive("foreign-${UUID.randomUUID()}")}, offset: 0, limit: 1) { id }" + " }")) }
            assertTrue(spoofedCaller.isFailure)
            Prefs.setApiAccessFeatures(originalPermissions + com.ismartcoding.plain.features.web.AccessFeature.FILES)
            val publicDestination = File(root, "public").apply { mkdirs() }
            val publicCopy = GraphqlApi.execute(GraphqlRequest<FileTask>(
                """mutation { copyFiles(src:["${source.path}"],dstDir:"${publicDestination.path}") { id type status error completedPaths } }""",
                field = "copyFiles",
            ))
            assertEquals(FileTaskStatus.QUEUED, publicCopy.status)
            assertEquals(FileTaskStatus.DONE, withTimeout(20_000) { awaitTask(publicCopy.id) }.status)
            assertEquals("synthetic",File(publicDestination,source.name).readText())
            var publicFailed = false
            try { GraphqlApi.execute(GraphqlRequest<JsonObject>("mutation { " + """copyFiles(src:["/system/test"],dstDir:"${root.path}") {status error}""" + " }")) }
            catch (_: Exception) { publicFailed = true }
            assertTrue(publicFailed)
        } finally {
            Prefs.setApiAccessFeatures(originalPermissions)
            root.deleteRecursively()
            external.deleteRecursively()
            scanFileTaskPaths(listOf(File(external,"source.txt").path,File(external,"moved/source.txt").path))
        }
    }
}
