package io.github.timefreak7.fileforge.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.timefreak7.fileforge.core.DonutRing
import io.github.timefreak7.fileforge.core.Format
import io.github.timefreak7.fileforge.core.Limits
import io.github.timefreak7.fileforge.core.Preset
import io.github.timefreak7.fileforge.core.Targets
import io.github.timefreak7.fileforge.image.ImageEngineClient
import io.github.timefreak7.fileforge.jobs.AppSettings
import io.github.timefreak7.fileforge.jobs.IncomingFile
import io.github.timefreak7.fileforge.jobs.JobOp
import io.github.timefreak7.fileforge.pdf.PdfEngineClient
import io.github.timefreak7.fileforge.jobs.JobQueue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Tab(val label: String) { Home("Home"), Jobs("Jobs"), Settings("Settings") }

private data class DonutState(
    val files: List<IncomingFile>,
    val center: Offset?,
    val dragPosition: Offset?,
    /** The finger has moved since the long-press, so segments count. */
    val armed: Boolean = false,
    /** Which segment a point is on, and whether it is in the hole; null until the ring is on screen. */
    val slotAt: ((Offset) -> Format?)? = null,
    val inHole: ((Offset) -> Boolean)? = null,
)

private data class OptionsState(val files: List<IncomingFile>, val target: Format)

// A donut under a moving finger is not worth restoring; one waiting for a tap is.
private val DonutSaver: Saver<DonutState?, Any> = listSaver(
    save = { d -> filesToStrings(d?.takeIf { it.dragPosition == null }?.files.orEmpty()) },
    restore = { DonutState(filesFromStrings(it), center = null, dragPosition = null) },
)
private val OptionsSaver: Saver<OptionsState?, Any> = listSaver(
    save = { o -> if (o == null) emptyList() else filesToStrings(o.files) + o.target.name },
    restore = { OptionsState(filesFromStrings(it.dropLast(1)), Format.valueOf(it.last())) },
)

/** Documents folder as the picker's starting point, so "Documents/Converted" is one tap away. */
private val DocumentsFolder: Uri =
    DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Documents")

@Composable
fun AppRoot(
    incoming: List<IncomingFile>?,
    onIncomingHandled: () -> Unit,
    shortcut: String?,
    onShortcutHandled: () -> Unit,
    debugTools: Boolean,
) {
    val context = LocalContext.current
    val settings = remember { AppSettings(context) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val density = LocalDensity.current
    val useList = rememberUseListInsteadOfDonut()

    var outputTree by remember { mutableStateOf(settings.outputTree) }
    // Saved: which screen is open and on which files. Edits made in the editor or organiser are not.
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var donut by rememberSaveable(stateSaver = DonutSaver) { mutableStateOf(null) }
    var options by rememberSaveable(stateSaver = OptionsSaver) { mutableStateOf(null) }
    var selfTest by rememberSaveable { mutableStateOf(false) }
    var pdfPages by rememberSaveable(stateSaver = FilesSaver) { mutableStateOf(null) }
    var editorFiles by rememberSaveable(stateSaver = FilesSaver) { mutableStateOf(null) }
    var signaturesOpen by rememberSaveable { mutableStateOf(false) }
    val jobs by remember { JobQueue.observe(context) }.collectAsStateWithLifecycle(emptyList())
    // Password prompts open by themselves for jobs started in this session; older ones via their Jobs card.
    val sessionStart = remember { System.currentTimeMillis() }
    var promptDismissed by remember { mutableStateOf(setOf<String>()) }
    var promptAsked by remember { mutableStateOf<String?>(null) }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            settings.outputTree = uri
            outputTree = uri
        }
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    fun openDonut(files: List<IncomingFile>) {
        if (files.isEmpty()) return
        snackbar.currentSnackbarData?.dismiss()
        donut = DonutState(files.take(Limits.MAX_FILES_PER_JOB), center = null, dragPosition = null)
        if (files.size > Limits.MAX_FILES_PER_JOB) {
            scope.launch { snackbar.showSnackbar("Only the first ${Limits.MAX_FILES_PER_JOB} of ${files.size} files will be used.") }
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        scope.launch {
            openDonut(withContext(Dispatchers.IO) { uris.map { JobQueue.describe(context, it) } })
        }
    }
    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch { pdfPages = withContext(Dispatchers.IO) { uris.map { JobQueue.describe(context, it) } } }
    }
    val editorPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { editorFiles = withContext(Dispatchers.IO) { listOf(JobQueue.describe(context, uri)) } }
    }

    // Shared or opened-with files go straight to the donut once an output folder exists.
    LaunchedEffect(incoming, outputTree) {
        if (incoming != null && outputTree != null) {
            openDonut(incoming)
            onIncomingHandled()
        }
    }

    // The long-press menu opens the matching file picker. With a PDF already open it does nothing: picking another would drop unsaved edits.
    LaunchedEffect(shortcut, outputTree) {
        if (shortcut == null || outputTree == null) return@LaunchedEffect
        if (editorFiles == null && pdfPages == null) {
            when (shortcut) {
                "photos" -> filePicker.launch(arrayOf("image/*"))
                "merge" -> pdfPicker.launch(arrayOf("application/pdf"))
                "sign" -> editorPicker.launch(arrayOf("application/pdf"))
                "compress" -> filePicker.launch(arrayOf("application/pdf"))
            }
        }
        onShortcutHandled()
    }

    suspend fun showQueued(what: String) {
        val result = snackbar.showSnackbar(what, actionLabel = "View")
        if (result == SnackbarResult.ActionPerformed) tab = Tab.Jobs
    }

    fun convert(files: List<IncomingFile>, target: Format, preset: Preset) {
        donut = null
        options = null
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        scope.launch {
            JobQueue.enqueue(context, files, target, preset)
            val what = if (files.size == 1) "1 file" else "${files.size} files"
            showQueued("${actionText(target, Targets.action(files.map { it.format }, target))}: $what")
        }
    }

    if (outputTree == null) {
        OutputFolderScreen(onChoose = { folderPicker.launch(DocumentsFolder) })
        return
    }
    editorFiles?.let { (start) ->
        PdfEditorScreen(start, onQueued = { scope.launch { showQueued(it) } }, onClose = { editorFiles = null })
        return
    }
    if (signaturesOpen) {
        SignaturesScreen(onClose = { signaturesOpen = false })
        return
    }
    pdfPages?.let { start ->
        PdfPagesScreen(start, onQueued = { scope.launch { showQueued(it) } }, onClose = { pdfPages = null })
        return
    }
    if (selfTest) {
        BackHandler { selfTest = false }
        SelfTestScreen(onClose = { selfTest = false })
        return
    }

    val order = settings.donutOrder
    BackHandler(enabled = donut != null) { donut = null }
    BackHandler(enabled = donut == null && tab != Tab.Home) { tab = Tab.Home }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                // The list's bottom padding is this bar's measured height, so the last recent file always clears the button.
                Column {
                    if (tab == Tab.Home) PickFilesBar { filePicker.launch(arrayOf("image/*", "application/pdf")) }
                    NavigationBar {
                        Tab.entries.forEach { t ->
                            NavigationBarItem(
                                selected = tab == t,
                                onClick = { tab = t },
                                label = { Text(t.label) },
                                icon = {
                                    Icon(
                                        when (t) {
                                            Tab.Home -> Icons.Filled.Home
                                            Tab.Jobs -> Icons.AutoMirrored.Filled.List
                                            Tab.Settings -> Icons.Filled.Settings
                                        },
                                        contentDescription = null,
                                    )
                                },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            when (tab) {
                Tab.Home -> HomeScreen(
                    recents = remember(jobs) { recentOutputs(jobs) },
                    contentPadding = padding,
                    onEditPdf = { pdfPicker.launch(arrayOf("application/pdf")) },
                    onMarkUpPdf = { editorPicker.launch(arrayOf("application/pdf")) },
                    drag = DonutDrag(
                        onStart = { file, p ->
                            snackbar.currentSnackbarData?.dismiss()
                            donut = if (useList) DonutState(listOf(file), null, null) else DonutState(listOf(file), p, p)
                        },
                        onMove = { p ->
                            donut?.takeIf { it.dragPosition != null }?.let { d ->
                                val from = d.center ?: p
                                val moved = DonutRing.hasMoved(from.x, from.y, p.x, p.y, with(density) { 24.dp.toPx() })
                                donut = d.copy(dragPosition = p, armed = d.armed || moved)
                            }
                        },
                        onEnd = {
                            val d = donut
                            val lifted = d?.dragPosition
                            if (d != null && lifted != null) {
                                val slot = if (d.armed) d.slotAt?.invoke(lifted) else null
                                when {
                                    slot != null -> convert(d.files, slot, settings.defaultPreset(slot))
                                    !d.armed || d.inHole?.invoke(lifted) != false -> donut = d.copy(dragPosition = null) // stays open: tap a format
                                    else -> donut = null // lifted outside the ring = cancel
                                }
                            }
                        },
                        onCancel = { if (donut?.dragPosition != null) donut = null },
                    ),
                )
                Tab.Jobs -> JobsScreen(jobs, padding, onEnterPassword = { id ->
                    promptDismissed = promptDismissed - id
                    promptAsked = id
                })
                Tab.Settings -> SettingsScreen(
                    settings = settings,
                    contentPadding = padding,
                    onChooseFolder = { folderPicker.launch(outputTree ?: DocumentsFolder) },
                    onSelfTest = if (debugTools) ({ selfTest = true }) else null,
                    onSignatures = { signaturesOpen = true },
                )
            }
        }

        donut?.let { d ->
            val formats = d.files.map { it.format }
            val enabled = Targets.forInputs(formats, order, ImageEngineClient.heicEncodeAvailable).toSet()
            val label = { f: Format -> Targets.action(formats, f) }
            val actions = buildList<Pair<String, () -> Unit>> {
                if (formats.all { it == Format.PDF }) add("Edit pages" to { donut = null; pdfPages = d.files })
                if (formats == listOf(Format.PDF)) add("Sign & mark up" to { donut = null; editorFiles = d.files })
            }
            if (useList) {
                TargetListDialog(
                    targets = order.filter { it in enabled },
                    fileCount = d.files.size,
                    label = label,
                    actions = actions,
                    onConvert = { convert(d.files, it, settings.defaultPreset(it)) },
                    onOptions = { options = OptionsState(d.files, it); donut = null },
                    onDismiss = { donut = null },
                )
            } else {
                DonutOverlay(
                    slots = order,
                    enabled = enabled,
                    center = d.center,
                    dragPosition = d.dragPosition,
                    onPlaced = { slotAt, inHole -> donut = donut?.copy(slotAt = slotAt, inHole = inHole) },
                    onConvert = { convert(d.files, it, settings.defaultPreset(it)) },
                    onOptions = { options = OptionsState(d.files, it); donut = null },
                    onDismiss = { donut = null },
                    label = label,
                    actions = actions,
                    armed = d.armed,
                )
            }
        }
        jobs.firstOrNull { job ->
            val r = job.record
            !job.running && r.id !in promptDismissed && (r.createdAt >= sessionStart || r.id == promptAsked) &&
                r.inputs.any { it.needsPassword && it.error != null }
        }?.let { job ->
            val r = job.record
            val locked = r.inputs.withIndex().filter { it.value.needsPassword && it.value.error != null }
            PasswordDialog(
                files = locked.map { PasswordRequest(it.value.name, it.value.error?.takeIf { e -> e != PdfEngineClient.PASSWORD_NEEDED_MESSAGE }) },
                offerRemove = r.op != JobOp.PDF_TO_IMAGES,
                note = if (r.op == JobOp.PDF_TO_IMAGES) "The pages are saved as images, which cannot have a password." else null,
                onSubmit = { passwords, remove ->
                    JobQueue.retry(context, r.id, locked.mapIndexed { k, it -> it.index to passwords[k] }.toMap(), remove)
                },
                onDismiss = { promptDismissed = promptDismissed + r.id },
            )
        }
        options?.let { o ->
            OptionsSheet(
                target = o.target,
                inputs = o.files.map { it.format },
                defaults = settings.defaultPreset(o.target),
                onConvert = { preset -> convert(o.files, o.target, preset) },
                onDismiss = { options = null },
            )
        }
    }
}

/** First run: the one folder all outputs go to (spec: Donut behaviour). */
@Composable
private fun OutputFolderScreen(onChoose: () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("FileForge", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
            Text("Your Files, Your Way.", style = MaterialTheme.typography.titleMedium)
            Text(
                "Choose the folder where converted files will go. We suggest making a folder called " +
                    "\"Converted\" inside Documents. Your original files are never changed.",
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onChoose, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text("Choose folder")
            }
        }
    }
}
