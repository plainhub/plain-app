package com.ismartcoding.plain.platform.system

interface IosShareController {
    fun shareText(text: String)
    fun shareFiles(paths: List<String>)
    fun openFileExternal(path: String)
}
