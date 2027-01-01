package com.ismartcoding.plain.rust.host.files

import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.Process
import androidx.annotation.Keep
import com.ismartcoding.plain.appContext
import com.ismartcoding.plain.platform.system.ShellProviderQuery
import com.ismartcoding.plain.platform.system.suPath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlin.system.exitProcess

internal object RootFiles {
    private val current = MutableStateFlow<IBinder?>(null)
    val service = current.asStateFlow()

    fun attach(binder: IBinder) {
        binder.linkToDeath({ current.compareAndSet(binder, null) }, 0)
        current.value = binder
    }

    suspend fun authorize(): Boolean = withContext(Dispatchers.IO) {
        if (current.value != null) return@withContext true
        val apk = appContext.applicationInfo.sourceDir
        val command = "CLASSPATH='$apk' exec /system/bin/app_process /system/bin ${RootFileProcess::class.java.name} ${appContext.packageName}.systemfolders"
        val child = ProcessBuilder(requireNotNull(suPath), "-c", command).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        child.inputStream.bufferedReader().use { it.readLine() == "ready" && current.value != null }
    }
}

@Keep
object RootFileProcess {
    @JvmStatic
    fun main(args: Array<String>) {
        check(Process.myUid() == 0)
        Looper.prepare()
        val service = Bundle().apply { putBinder("service", ShizukuFileService()) }
        val uri = Uri.Builder().scheme("content").authority(args.single()).build()
        val client = ShellProviderQuery.call(uri, "attach", service)
        requireNotNull(client.getBinder("client")).linkToDeath({ exitProcess(0) }, 0)
        println("ready")
        Looper.loop()
    }
}
