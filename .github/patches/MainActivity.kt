package com.leafai.leafdeck

import android.content.Intent
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.net.Uri
import android.app.DownloadManager
import android.os.Environment
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.ContextCompat
import com.google.gson.JsonParser
import com.google.gson.JsonObject
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leafai.leafdeck.data.KaggleRepository
import com.leafai.leafdeck.data.SecureStorage
import com.leafai.leafdeck.data.NotebookStore
import com.leafai.leafdeck.data.DeckNotebook
import com.leafai.leafdeck.data.NotebookCell
import com.leafai.leafdeck.data.KaggleBackgroundMonitor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.launch
import java.util.UUID

private val Bg = Color(0xFF0D1511)
private val Panel = Color(0xFF17231C)
private val Green = Color(0xFF9BE7B0)
private val Muted = Color(0xFF9BAAA0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val storage = SecureStorage(this)
        val repo = KaggleRepository(storage)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Green, background = Bg, surface = Panel, onSurface = Color.White)) {
                LeafDeckApp(storage, repo, NotebookStore(this))
            }
        }
    }
}

private enum class Page(val label: String) { Home("Home"), Notebook("Notebook"), Live("Live"), Jobs("Jobs"), Data("Data"), Compute("Compute") }

@Composable
private fun LeafDeckApp(storage: SecureStorage, repo: KaggleRepository, notebookStore: NotebookStore) {
    var page by remember { mutableStateOf(Page.Home) }
    var showAuth by remember { mutableStateOf(!storage.hasCredentials()) }
    var token by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Connect your Kaggle account to begin.") }
    var kernels by remember { mutableStateOf("Not loaded yet.") }
    var datasets by remember { mutableStateOf("Not loaded yet.") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Scaffold(
        containerColor = Bg,
        bottomBar = {
            NavigationBar(containerColor = Panel) {
                Page.entries.forEach { p ->
                    val icon = when (p) {
                        Page.Home -> Icons.Default.Home
                        Page.Notebook -> Icons.Default.Code
                        Page.Live -> Icons.Default.Web
                        Page.Jobs -> Icons.Default.Terminal
                        Page.Data -> Icons.Default.Storage
                        Page.Compute -> Icons.Default.Memory
                    }
                    NavigationBarItem(selected = page == p, onClick = { page = p }, icon = { Icon(icon, null) }, label = { Text(p.label) })
                }
            }
        }
    ) { insets ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(insets).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("LEAF DECK", fontWeight = FontWeight.Black, letterSpacing = 2.sp, fontSize = 19.sp, modifier = Modifier.weight(1f))
                IconButton(onClick = { showAuth = true }) { Icon(Icons.Default.AccountCircle, null, tint = Green) }
            }
            when (page) {
                Page.Home -> {
                    Text("Your ML workspace.", fontSize = 27.sp, fontWeight = FontWeight.Bold)
                    Text("Kaggle notebooks and training, redesigned for Android.", color = Muted)
                    Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (storage.hasCredentials()) "KAGGLE CREDENTIALS SAVED" else "KAGGLE NOT CONNECTED", color = Green, fontWeight = FontWeight.Bold)
                            Text(status, color = Muted)
                            Button(enabled = !busy, onClick = { scope.launch { busy = true; status = repo.testConnection().fold({ it }, { "Connection failed: ${it.message}" }); busy = false } }) { Text(if (busy) "Testing…" else "Test connection") }
                        }
                    }
                    Text("Quick access", fontWeight = FontWeight.Bold)
                    Page.entries.drop(1).forEach { p ->
                        Card(Modifier.fillMaxWidth().clickable { page = p }, colors = CardDefaults.cardColors(containerColor = Panel)) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(p.label, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                                Icon(Icons.Default.ChevronRight, null, tint = Green)
                            }
                        }
                    }
                }
                Page.Notebook -> NotebookEditor(notebookStore, repo, storage)
                Page.Live -> KaggleLiveEditor(storage.lastNotebookRef(), storage)
                Page.Jobs -> {
                    Text("Training & jobs", fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    Text("Kaggle notebook versions and run information.", color = Muted)
                    Button(enabled = !busy, onClick = { scope.launch { busy = true; kernels = repo.kernels().fold({ it }, { "Kaggle error: ${it.message}" }); busy = false } }) { Icon(Icons.Default.Refresh, null); Text(" Refresh notebooks") }
                    KernelListPanel(kernels, repo)
                }
                Page.Data -> {
                    Text("Datasets & outputs", fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    Button(enabled = !busy, onClick = { scope.launch { busy = true; datasets = repo.datasets().fold({ it }, { "Kaggle error: ${it.message}" }); busy = false } }) { Icon(Icons.Default.Refresh, null); Text(" Refresh datasets") }
                    DataPanel(datasets)
                }
                Page.Compute -> {
                    Text("Compute", fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    Text("Choose the accelerator for each notebook before submitting a run.", color = Muted)
                    Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Available Kaggle machine shapes", color = Green, fontWeight = FontWeight.Bold)
                            Text("CPU · no accelerator", color = Muted)
                            Text("NvidiaTeslaT4 · GPU (account quota and availability apply)", color = Muted)
                            Text("TpuV5E8 · TPU (account quota and availability apply)", color = Muted)
                            Text("The server decides whether your account can receive the selected machine. A successful submission does not guarantee accelerator availability.", color = Muted, fontSize = 12.sp)
                        }
                    }
                    Text("Background training", fontWeight = FontWeight.Bold)
                    Text("Kaggle runs execute remotely, so leaving Leaf Deck does not stop a submitted run. Open a linked notebook in the Notebook tab and enable background monitoring to receive a completion notification.", color = Muted)
                    OutlinedButton(onClick = { page = Page.Notebook }, modifier = Modifier.fillMaxWidth()) { Text("Open notebook workspace") }
                }
            }
        }
    }
    if (showAuth) AlertDialog(
        onDismissRequest = { showAuth = false },
        title = { Text("Kaggle API token") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Your token is stored using the app's encrypted credential storage.", color = Muted)
            OutlinedTextField(token, { token = it }, label = { Text("KGAT access token") }, singleLine = true)
        } },
        confirmButton = { TextButton(onClick = { if (token.isNotBlank()) { storage.saveToken(token.trim()); token = ""; showAuth = false; status = "Token saved. Test the connection to verify it." } }) { Text("Save securely") } },
        dismissButton = { TextButton(onClick = { showAuth = false }) { Text("Cancel") } }
    )
}

@Composable
private fun NotebookEditor(store: NotebookStore, repo: KaggleRepository, storage: SecureStorage) {
    val context = LocalContext.current
    var notebooks by remember { mutableStateOf(store.list()) }
    var current by remember {
        mutableStateOf(notebooks.firstOrNull() ?: store.save(DeckNotebook()).also { notebooks = store.list() })
    }
    var menuExpanded by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("Saved on this device") }
    var kaggleOwner by remember { mutableStateOf(storage.kaggleUsername()) }
    var accelerator by remember { mutableStateOf("CPU") }
    var acceleratorMenu by remember { mutableStateOf(false) }
    var publishing by remember { mutableStateOf(false) }
    var remoteLog by remember { mutableStateOf("") }
    var remoteFiles by remember { mutableStateOf(emptyList<com.leafai.leafdeck.data.KaggleOutputFile>()) }
    var sessionMessage by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun persist(updated: DeckNotebook) {
        current = store.save(updated)
        updated.kaggleRef?.let { storage.saveLastNotebookRef(it) }
        notebooks = store.list()
        message = "Saved on this device"
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    ?: error("Unable to read selected notebook")
                val name = uri.lastPathSegment?.substringAfterLast('/') ?: "Imported notebook.ipynb"
                persist(store.fromIpynb(json, name))
            }.onFailure { message = "Import failed: ${it.message}" }
        }
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) current.kaggleRef?.let { ref -> KaggleBackgroundMonitor.start(context, ref); message = "Background run monitoring enabled for $ref" }
        else message = "Notification permission was not granted; monitoring can still run without alerts."
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-ipynb+json")) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(store.toIpynb(current)) }
                    ?: error("Unable to create export file")
                message = "Notebook exported"
            }.onFailure { message = "Export failed: ${it.message}" }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Notebook workspace", fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text("Native Jupyter notebook editor · local autosave", color = Muted)
        Box {
            OutlinedButton(onClick = { menuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text(current.title, modifier = Modifier.weight(1f), maxLines = 1)
                Icon(Icons.Default.ExpandMore, null)
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                notebooks.forEach { notebook ->
                    DropdownMenuItem(text = { Text(notebook.title) }, onClick = {
                        current = notebook
                        menuExpanded = false
                    })
                }
                DropdownMenuItem(text = { Text("+ New notebook") }, onClick = {
                    val created = store.save(DeckNotebook())
                    notebooks = store.list()
                    current = created
                    menuExpanded = false
                })
            }
        }
        OutlinedTextField(
            value = current.title,
            onValueChange = { persist(current.copy(title = it)) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Notebook title") },
            singleLine = true
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(onClick = { persist(current.copy(cells = current.cells + NotebookCell())) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.Add, null); Text(" Code")
            }
            OutlinedButton(onClick = { persist(current.copy(cells = current.cells + NotebookCell(type = "markdown"))) }, modifier = Modifier.weight(1f)) {
                Text("＋ Markdown")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { importLauncher.launch(arrayOf("application/json", "application/x-ipynb+json", "text/plain")) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.FileOpen, null); Text(" Import .ipynb")
            }
            OutlinedButton(onClick = { exportLauncher.launch(current.title.ifBlank { "notebook" }.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".ipynb") }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Default.FileDownload, null); Text(" Export")
            }
        }
        OutlinedTextField(value = kaggleOwner, onValueChange = { kaggleOwner = it; storage.saveKaggleUsername(it.trim()) }, modifier = Modifier.fillMaxWidth(), label = { Text("Kaggle username (for publishing)") }, singleLine = true)
        Box {
            OutlinedButton(onClick = { acceleratorMenu = true }, modifier = Modifier.fillMaxWidth()) { Text("Accelerator: $accelerator", modifier = Modifier.weight(1f)); Icon(Icons.Default.ExpandMore, null) }
            DropdownMenu(expanded = acceleratorMenu, onDismissRequest = { acceleratorMenu = false }) {
                listOf("CPU", "NvidiaTeslaT4", "TpuV5E8").forEach { choice -> DropdownMenuItem(text = { Text(choice) }, onClick = { accelerator = choice; acceleratorMenu = false }) }
            }
        }
        Button(enabled = !publishing && kaggleOwner.isNotBlank() && current.title.trim().length >= 5, onClick = {
            scope.launch {
                publishing = true
                message = "Submitting notebook version to Kaggle…"
                repo.pushNotebook(current, kaggleOwner, if (accelerator == "CPU") "" else accelerator).fold(
                    onSuccess = { result -> persist(current.copy(kaggleRef = result.ref)); storage.saveLastNotebookRef(result.ref); message = "Submitted " + result.ref + " · version " + result.version },
                    onFailure = { message = "Publish failed: " + it.message }
                )
                publishing = false
            }
        }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Bg)) { Icon(Icons.Default.CloudUpload, null); Text(if (publishing) "Submitting…" else " Save & run on Kaggle") }
        current.kaggleRef?.let { ref ->
            Text("Linked Kaggle notebook: $ref", color = Green, fontSize = 12.sp)
            OutlinedButton(enabled = !publishing, onClick = {
                scope.launch {
                    publishing = true
                    message = "Pulling notebook source from Kaggle…"
                    repo.pullNotebook(ref).fold(
                        onSuccess = { remote ->
                            val localCopy = remote.copy(id = UUID.randomUUID().toString())
                            persist(localCopy)
                            storage.saveLastNotebookRef(ref)
                            message = "Pulled remote notebook as a new local copy. Your previous draft was preserved."
                        },
                        onFailure = { message = "Pull failed: ${it.message}" }
                    )
                    publishing = false
                }
            }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.CloudDownload, null); Text(" Pull remote notebook as copy") }
            OutlinedButton(enabled = !publishing, onClick = {
                scope.launch {
                    publishing = true
                    message = "Fetching Kaggle run logs and output files…"
                    repo.notebookSessionOutput(ref).fold(
                        onSuccess = { output ->
                            remoteLog = output.log
                            remoteFiles = output.files
                            message = "Loaded logs and ${output.files.size} output file(s)."
                        },
                        onFailure = { message = "Output fetch failed: ${it.message}" }
                    )
                    publishing = false
                }
            }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.ReceiptLong, null); Text(" Refresh logs & output files") }
            if (remoteLog.isNotBlank()) {
                Text("RUN LOG", color = Green, fontWeight = FontWeight.Bold)
                Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                    Text(remoteLog, Modifier.fillMaxWidth().padding(12.dp), color = Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
            }
            if (remoteFiles.isNotEmpty()) {
                Text("OUTPUT FILES", color = Green, fontWeight = FontWeight.Bold)
                remoteFiles.forEach { file ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(file.name, Modifier.weight(1f), color = Muted, fontSize = 12.sp)
                        IconButton(enabled = file.url.startsWith("https://"), onClick = {
                            val request = DownloadManager.Request(Uri.parse(file.url))
                                .setTitle(file.name)
                                .setDescription("Downloading Kaggle notebook output")
                                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, file.name.substringAfterLast('/'))
                            (context.getSystemService(android.content.Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(request)
                            message = "Download queued: ${file.name}"
                        }) { Icon(Icons.Default.Download, null, tint = Green) }
                    }
                }
            }
            OutlinedButton(enabled = !publishing, onClick = {
                scope.launch {
                    publishing = true
                    sessionMessage = "Requesting a Kaggle interactive session…"
                    repo.startInteractiveSession(ref, if (accelerator == "CPU") "" else accelerator).fold(
                        onSuccess = { sessionMessage = "Kaggle accepted the interactive-session request. Open the notebook editor to interact with its live Jupyter session. Operation: " + it.take(500) },
                        onFailure = { sessionMessage = "Session request failed: ${it.message}" }
                    )
                    publishing = false
                }
            }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.PlayCircle, null); Text(" Start Kaggle interactive session") }
            if (sessionMessage.isNotBlank()) Text(sessionMessage, color = Muted, fontSize = 11.sp)
            OutlinedButton(enabled = !publishing, onClick = {
                scope.launch { publishing = true; repo.kernelStatus(ref).fold(onSuccess = { message = "Kaggle status: " + it }, onFailure = { message = "Status check failed: " + it.message }); publishing = false }
            }, modifier = Modifier.fillMaxWidth()) { Text("Refresh remote run status") }
            OutlinedButton(
                onClick = {
                    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        KaggleBackgroundMonitor.start(context, ref)
                        message = "Background monitoring enabled. Kaggle keeps the remote run running if you leave the app."
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Icon(Icons.Default.NotificationsActive, null); Text(" Monitor in background") }
        }
        Text(message, color = Green, fontSize = 12.sp)
        current.cells.forEachIndexed { index, cell ->
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (cell.type == "markdown") "MARKDOWN ${index + 1}" else "CODE ${index + 1}", color = Green, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        IconButton(onClick = {
                            if (current.cells.size > 1) persist(current.copy(cells = current.cells.filterIndexed { i, _ -> i != index }))
                        }) { Icon(Icons.Default.Delete, null, tint = Muted) }
                    }
                    OutlinedTextField(
                        value = cell.source,
                        onValueChange = { value ->
                            persist(current.copy(cells = current.cells.mapIndexed { i, old -> if (i == index) old.copy(source = value) else old }))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = if (cell.type == "markdown") 3 else 5,
                        textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                        placeholder = { Text(if (cell.type == "markdown") "Write Markdown…" else "Write Python…") }
                    )
                    if (cell.type == "code") {
                        Text("Runs this cell and all cells above it in a fresh Kaggle run.", color = Muted, fontSize = 11.sp)
                        OutlinedButton(
                            enabled = !publishing && kaggleOwner.isNotBlank() && current.title.trim().length >= 5,
                            onClick = {
                                scope.launch {
                                    publishing = true
                                    message = "Submitting cells 1–${index + 1} to Kaggle…"
                                    val executable = current.copy(cells = current.cells.take(index + 1))
                                    repo.pushNotebook(executable, kaggleOwner, if (accelerator == "CPU") "" else accelerator).fold(
                                        onSuccess = { result ->
                                            persist(current.copy(kaggleRef = result.ref))
                                            storage.saveLastNotebookRef(result.ref)
                                            message = "Cell range submitted · ${result.ref} · version ${result.version}"
                                        },
                                        onFailure = { message = "Cell run failed: ${it.message}" }
                                    )
                                    publishing = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Icon(Icons.Default.PlayArrow, null); Text(" Run through this cell on Kaggle") }
                    }
                }
            }
        }
        Button(
            onClick = { val url = current.kaggleRef?.let { "https://www.kaggle.com/code/$it" } ?: "https://www.kaggle.com/code"; context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Bg)
        ) {
            Icon(Icons.Default.OpenInBrowser, null); Text(" Open Kaggle interactive session")
        }
        Text("Cell runs submit a new Kaggle version containing all cells up to the selected cell. Kaggle executes that prefix from a clean session; this is not a persistent live Jupyter kernel. The full notebook remains saved locally.", color = Muted, fontSize = 12.sp)
    }
}



@Composable
private fun KaggleLiveEditor(defaultRef: String, storage: SecureStorage) {
    val context = LocalContext.current
    var ref by remember { mutableStateOf(defaultRef) }
    var target by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Live Kaggle notebook", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("Use Kaggle's own Jupyter editor inside Leaf Deck for a persistent session: cells share variables and outputs until the session ends.", color = Muted, fontSize = 12.sp)
        OutlinedTextField(
            value = ref,
            onValueChange = { ref = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Notebook reference · owner/slug") },
            singleLine = true
        )
        Button(
            enabled = ref.matches(Regex("[A-Za-z0-9_-]{2,50}/[A-Za-z0-9_-]{2,100}")),
            onClick = {
                storage.saveLastNotebookRef(ref.trim())
                target = "https://www.kaggle.com/code/${ref.trim()}"
                loading = true
            },
            modifier = Modifier.fillMaxWidth()
        ) { Icon(Icons.Default.OpenInBrowser, null); Text(" Open live notebook editor") }
        Text("Sign in to Kaggle inside the embedded browser if prompted. Kaggle controls the live kernel, accelerator allocation, and session lifetime.", color = Muted, fontSize = 11.sp)
        target?.let { url ->
            AndroidView(
                modifier = Modifier.fillMaxWidth().height(620.dp),
                factory = { viewContext ->
                    CookieManager.getInstance().setAcceptCookie(true)
                    WebView(viewContext).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.javaScriptCanOpenWindowsAutomatically = false
                        settings.setSupportMultipleWindows(false)
                        settings.safeBrowsingEnabled = true
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean {
                                val host = request.url.host.orEmpty()
                                return if (host == "kaggle.com" || host.endsWith(".kaggle.com")) {
                                    false
                                } else {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
                                    true
                                }
                            }
                            override fun onPageFinished(view: WebView, url: String) {
                                loading = false
                            }
                        }
                        loadUrl(url)
                    }
                },
                update = { view -> if (view.url != url && loading) view.loadUrl(url) }
            )
        }
    }
}


@Composable
private fun KernelListPanel(raw: String, repo: KaggleRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val root = remember(raw) { runCatching { JsonParser.parseString(raw) }.getOrNull() }
    val array = remember(root) {
        when {
            root == null -> null
            root.isJsonArray -> root.asJsonArray
            root.isJsonObject -> {
                val obj = root.asJsonObject
                listOf("kernels", "data", "results", "items").firstNotNullOfOrNull { key ->
                    obj.get(key)?.takeIf { it.isJsonArray }?.asJsonArray
                }
            }
            else -> null
        }
    }
    if (array == null || array.size() == 0) {
        DataPanel(if (raw == "Not loaded yet.") raw else "No notebook entries could be parsed from this response.\n\n$raw")
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${array.size()} notebooks", color = Green, fontWeight = FontWeight.Bold)
            array.forEach { element ->
                val item = element.asJsonObject
                val ref = item.stringValue("ref") ?: item.stringValue("kernelRef") ?: ""
                val title = item.stringValue("title") ?: ref.ifBlank { "Untitled Kaggle notebook" }
                val language = item.stringValue("language") ?: "Python"
                var remoteStatus by remember(ref) { mutableStateOf("Status not checked") }
                Card(
                    modifier = Modifier.fillMaxWidth().clickable {
                        if (ref.isNotBlank()) context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.kaggle.com/code/$ref")))
                    },
                    colors = CardDefaults.cardColors(containerColor = Panel),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(title, fontWeight = FontWeight.SemiBold)
                        Text(ref.ifBlank { "Notebook reference unavailable" }, color = Green, fontSize = 12.sp)
                        Text(language, color = Muted, fontSize = 11.sp)
                        Text(remoteStatus, color = Muted, fontSize = 11.sp)
                        if (ref.isNotBlank()) {
                            OutlinedButton(onClick = {
                                scope.launch {
                                    remoteStatus = "Checking…"
                                    repo.kernelStatus(ref).fold(
                                        onSuccess = { remoteStatus = it },
                                        onFailure = { remoteStatus = "Status error: " + it.message }
                                    )
                                }
                            }) { Icon(Icons.Default.Refresh, null); Text(" Check run status") }
                        }
                    }
                }
            }
        }
    }
}

private fun JsonObject.stringValue(key: String): String? =
    get(key)?.takeIf { !it.isJsonNull }?.let { runCatching { it.asString }.getOrNull() }

@Composable
private fun DataPanel(value: String) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
        Text(value, Modifier.fillMaxWidth().padding(16.dp), color = Muted, fontSize = 12.sp)
    }
}

