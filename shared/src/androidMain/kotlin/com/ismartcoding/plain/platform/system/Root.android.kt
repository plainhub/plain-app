package com.ismartcoding.plain.platform.system

import java.io.File

internal val suPath: String? get() = System.getenv("PATH")?.split(File.pathSeparatorChar)
    ?.firstNotNullOfOrNull { dir -> File(dir, "su").takeIf { it.isAbsolute && it.canExecute() }?.path }
