package com.leafai.leafdeck

import android.content.Intent
import android.net.Uri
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leafai.leafdeck.data.KaggleRepository
import com.leafai.leafdeck.data.SecureStorage
import kotlinx.coroutines.launch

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
                LeafDeckApp(storage, repo)
            }
        }
    }
}

private enum class Page(val label: String) { Home("Home"), Notebook("Notebook"), Jobs("Jobs"), Data("Data"), Compute("Compute") }

@Composable
private fun LeafDeckApp(storage: SecureStorage, repo: KaggleRepository) {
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
                Page.Notebook -> NotebookEditor()
                Page.Jobs -> {
                    Text("Training & jobs", fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    Text("Kaggle notebook versions and run information.", color = Muted)
                    Button(enabled = !busy, onClick = { scope.launch { busy = true; kernels = repo.kernels().fold({ it }, { "Kaggle error: ${it.message}" }); busy = false } }) { Icon(Icons.Default.Refresh, null); Text(" Refresh notebooks") }
                    DataPanel(kernels)
                }
                Page.Data -> {
                    Text("Datasets & outputs", fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    Button(enabled = !busy, onClick = { scope.launch { busy = true; datasets = repo.datasets().fold({ it }, { "Kaggle error: ${it.message}" }); busy = false } }) { Icon(Icons.Default.Refresh, null); Text(" Refresh datasets") }
                    DataPanel(datasets)
                }
                Page.Compute -> {
                    Text("Compute", fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    Text("Configure accelerators in Kaggle notebook settings before submitting a version.", color = Muted)
                    Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Accelerator options", color = Green, fontWeight = FontWeight.Bold)
                            listOf("CPU", "GPU (availability depends on Kaggle account)", "TPU (availability depends on notebook and account)").forEach { Text("• $it", color = Muted) }
                            Text("Leaf Deck will show the selected setting when Kaggle exposes it. This screen does not claim to change remote settings yet.", color = Muted, fontSize = 12.sp)
                            OutlinedButton(onClick = { openKaggle() }) { Text("Open Kaggle settings") }
                        }
                    }
                    Text("Background execution", fontWeight = FontWeight.Bold)
                    Text("Training runs execute on Kaggle after a version is submitted. Closing Leaf Deck does not stop a remote run. Background status monitoring and notifications are a next implementation phase.", color = Muted)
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
private fun NotebookEditor() {
    val context = LocalContext.current
    var name by remember { mutableStateOf("Untitled notebook") }
    var cells by remember { mutableStateOf(listOf("import torch\nimport numpy as np\n\nprint('Hello Kaggle')")) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Notebook workspace", fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text("A custom mobile notebook draft editor.", color = Muted)
        OutlinedTextField(name, { name = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Notebook name") }, singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { cells = cells + "" }, colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Bg)) { Icon(Icons.Default.Add, null); Text(" Code cell") }
            OutlinedButton(onClick = { cells = cells + "# Markdown cell\n" }) { Text("Markdown") }
        }
        cells.forEachIndexed { i, code ->
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("CELL ${i + 1}", color = Green, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        IconButton(onClick = { if (cells.size > 1) cells = cells.filterIndexed { index, _ -> index != i } }) { Icon(Icons.Default.Delete, null, tint = Muted) }
                    }
                    OutlinedTextField(code, { value -> cells = cells.toMutableList().also { it[i] = value } }, modifier = Modifier.fillMaxWidth(), minLines = 5, textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp), placeholder = { Text("Write Python…") })
                    Text("Draft cell · not executed", color = Muted, fontSize = 11.sp)
                }
            }
        }
        Button(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.kaggle.com/code"))) }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Green, contentColor = Bg)) {
            Icon(Icons.Default.OpenInBrowser, null); Text(" Open Kaggle interactive notebook")
        }
        Text("This editor currently drafts cells locally. Live cell execution requires an interactive Kaggle session connection; it is not simulated.", color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun DataPanel(value: String) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
        Text(value, Modifier.fillMaxWidth().padding(16.dp), color = Muted, fontSize = 12.sp)
    }
}

private fun openKaggle() {
}

