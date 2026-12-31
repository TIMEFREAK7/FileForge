package io.github.timefreak7.fileforge

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import io.github.timefreak7.fileforge.jobs.IncomingFile
import io.github.timefreak7.fileforge.jobs.JobQueue
import io.github.timefreak7.fileforge.ui.AppRoot
import io.github.timefreak7.fileforge.ui.FileForgeTheme
import io.github.timefreak7.fileforge.ui.filesFromStrings
import io.github.timefreak7.fileforge.ui.filesToStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The one activity: launcher, share target and Open-with target. */
class MainActivity : ComponentActivity() {
    private var incoming by mutableStateOf<List<IncomingFile>?>(null)
    private var shortcut by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handle(intent) else incoming = savedInstanceState.getStringArrayList(INCOMING)?.let(::filesFromStrings)
        setContent {
            FileForgeTheme {
                AppRoot(
                    incoming = incoming,
                    onIncomingHandled = { incoming = null },
                    shortcut = shortcut,
                    onShortcutHandled = { shortcut = null },
                    debugTools = BuildConfig.DEBUG,
                )
            }
        }
    }

    /** Shared files wait here until the first-run folder is chosen; Android may stop the app meanwhile. */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        incoming?.let { outState.putStringArrayList(INCOMING, ArrayList(filesToStrings(it))) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent) {
        intent.data?.takeIf { it.scheme == "fileforge" }?.let {
            // From the recent-apps list Android repeats the old link.
            if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) shortcut = it.lastPathSegment
            return
        }
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            Intent.ACTION_VIEW -> listOfNotNull(intent.data)
            else -> emptyList()
        }.filter { it.scheme == ContentResolver.SCHEME_CONTENT } // a file:// path could name FileForge's own private files
        if (uris.isEmpty()) return
        lifecycleScope.launch {
            incoming = withContext(Dispatchers.IO) { uris.map { JobQueue.describe(this@MainActivity, it) } }
        }
    }

    private companion object {
        const val INCOMING = "incoming"
    }
}
