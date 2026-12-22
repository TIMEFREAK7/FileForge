package io.github.timefreak7.fileforge.ui

import android.net.Uri
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import io.github.timefreak7.fileforge.core.Format
import io.github.timefreak7.fileforge.jobs.IncomingFile

/** Files as plain strings, so an open screen or shared files survive Android stopping the app. */
fun filesToStrings(files: List<IncomingFile>): List<String> = files.flatMap { listOf(it.uri.toString(), it.name, it.format?.name.orEmpty()) }

fun filesFromStrings(strings: List<String>): List<IncomingFile> =
    strings.chunked(3).map { (uri, name, format) -> IncomingFile(Uri.parse(uri), name, Format.entries.firstOrNull { it.name == format }) }

val FilesSaver: Saver<List<IncomingFile>?, Any> = listSaver(save = { filesToStrings(it.orEmpty()) }, restore = ::filesFromStrings)
