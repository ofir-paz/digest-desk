package com.ofirpaz.digestdesk.core.reader

import java.io.File

/** Finds files in the repository from a unit test, whatever directory Gradle runs it in. */
internal fun repoFile(path: String): File {
    var dir: File? = File("").absoluteFile
    while (dir != null && !File(dir, "settings.gradle.kts").exists()) dir = dir.parentFile
    return File(checkNotNull(dir) { "repository root not found" }, path)
}

internal val readerAssets = "core/reader/src/main/assets/reader"
