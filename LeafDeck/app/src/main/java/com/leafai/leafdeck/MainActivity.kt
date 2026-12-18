package com.leafai.leafdeck

import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.leafai.leafdeck.data.KaggleRepository
import com.leafai.leafdeck.data.QuotaLedger
import com.leafai.leafdeck.data.SecureStorage
import com.leafai.leafdeck.domain.CommandRouter
import com.leafai.leafdeck.domain.DeckTab
import kotlinx.coroutines.launch

private val LeafBg = Color(0xFF101713)
private val LeafSurface = Color(0xFF19231D)
private val LeafGreen = Color(0xFF9BE7B0)
private val LeafMuted = Color(0xFF9BAAA0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val storage = SecureStorage(this)
        val repository = KaggleRepository(storage)
        val ledger = QuotaLedger(this)
        setContent { MaterialTheme(colorScheme = darkColorScheme(primary = LeafGreen, background = LeafBg, surface = LeafSurface, onBackground = Color.White, onSurface = Color.White)) { LeafDeckScreen(storage, repository, ledger) } }
    }
}

@Composable
private fun LeafDeckScreen(storage: SecureStorage, repository: KaggleRepository, ledger: QuotaLedger) {
    var selected by remember { mutableStateOf(DeckTab.Dashboard) }
    var showAuth by remember { mutableStateOf(!storage.hasCredentials()) }
    var username by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var authMode by remember { mutableStateOf("Legacy API key") }
    var message by remember { mutableStateOf("Connect your Kaggle account to get started.") }
    var busy by remember { mutableStateOf(false) }
    var command by remember { mutableStateOf("") }
    var commandResult by remember { mutableStateOf("") }
    var showConfirm by remember { mutableStateOf(false) }
    var confirmText by remember { mutableStateOf("") }
    var kernels by remember { mutableStateOf("No notebook data loaded yet.") }
    var datasets by remember { mutableStateOf("No dataset data loaded yet.") }
    var weeklyCap by remember { mutableIntStateOf(30) }
    var usedMinutes by remember { mutableLongStateOf(0L) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(selected) {
        if (selected == DeckTab.Quota) {
            usedMinutes = ledger.usedMinutesSince(System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000)
            weeklyCap = (ledger.weeklyCapMinutes() / 60).toInt()
        }
    }

    Scaffold(
        containerColor = LeafBg,
        bottomBar = {
            NavigationBar(containerColor = LeafSurface, contentColor = LeafMuted) {
                DeckTab.entries.forEach { tab ->
                    val icon = when (tab) {
                        DeckTab.Dashboard -> Icons.Default.Dashboard
                        DeckTab.Jobs -> Icons.Default.Terminal
                        DeckTab.Datasets -> Icons.Default.Storage
                        DeckTab.Quota -> Icons.Default.Speed
                        DeckTab.Agent -> Icons.Default.AutoAwesome
                    }
                    NavigationBarItem(selected = selected == tab, onClick = { selected = tab }, icon = { Icon(icon, null) }, label = { Text(tab.label) }, colors = NavigationBarItemDefaults.colors(selectedIconColor = LeafGreen, selectedTextColor = LeafGreen, indicatorColor = Color(0xFF294333), unselectedIconColor = LeafMuted, unselectedTextColor = LeafMuted))
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).background(LeafGreen, RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Default.Eco, null, tint = LeafBg) }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text("LEAF DECK", color = Color.White, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    Text("KAGGLE CONTROL CENTER", color = LeafMuted, fontSize = 10.sp, letterSpacing = 1.4.sp)
                }
                IconButton(onClick = { showAuth = true }) { Icon(Icons.Default.AccountCircle, null, tint = LeafGreen) }
            }
            when (selected) {
                DeckTab.Dashboard -> DashboardContent(message, storage.hasCredentials(), onConnect = { showAuth = true }, onTest = {
                    scope.launch { busy = true; message = repository.testConnection().fold({ it }, { "Connection failed: ${it.message}" }); busy = false }
                }, busy)
                DeckTab.Jobs -> SimpleDataScreen("Jobs & Logs", "Notebook activity", kernels, onRefresh = {
                    scope.launch { busy = true; kernels = repository.kernels().fold({ it }, { "Unable to load kernels: ${it.message}" }); busy = false }
                }, busy)
                DeckTab.Datasets -> SimpleDataScreen("Datasets & Outputs", "Your Kaggle data", datasets, onRefresh = {
                    scope.launch { busy = true; datasets = repository.datasets().fold({ it }, { "Unable to load datasets: ${it.message}" }); busy = false }
                }, busy)
                DeckTab.Quota -> QuotaContent(usedMinutes, weeklyCap, onCapChange = { value -> weeklyCap = value; scope.launch { ledger.setWeeklyCapHours(value) } }, onLogRun = { kernel, accelerator, minutes ->
                    scope.launch {
                        val now = System.currentTimeMillis()
                        ledger.recordRun(kernel, accelerator, now - minutes * 60_000L, now)
                        usedMinutes = ledger.usedMinutesSince(now - 7L * 24 * 60 * 60 * 1000)
                    }
                })
                DeckTab.Agent -> AgentContent(command, { command = it }, commandResult, onSend = {
                    val routed = CommandRouter.route(command)
                    commandResult = "${routed.title}\n${routed.detail}"
                    when (routed.action) {
                        "kernels" -> scope.launch { kernels = repository.kernels().fold({ it }, { "Error: ${it.message}" }); selected = DeckTab.Jobs }
                        "datasets" -> scope.launch { datasets = repository.datasets().fold({ it }, { "Error: ${it.message}" }); selected = DeckTab.Datasets }
                        "quota" -> selected = DeckTab.Quota
                        "delete" -> { confirmText = routed.detail; showConfirm = true }
                    }
                })
            }
        }
    }

    if (showAuth) {
        AlertDialog(
            onDismissRequest = { showAuth = false },
            title = { Text("Connect Kaggle") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Credentials are encrypted on this device. They are never written to logs.", color = LeafMuted, fontSize = 13.sp)
                    Text("Authentication method", fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = authMode == "Legacy API key", onClick = { authMode = "Legacy API key" }, label = { Text("Legacy") })
                        FilterChip(selected = authMode == "API token", onClick = { authMode = "API token" }, label = { Text("Token") })
                    }
                    if (authMode == "Legacy API key") {
                        OutlinedTextField(username, { username = it }, label = { Text("Kaggle username") }, singleLine = true)
                        OutlinedTextField(secret, { secret = it }, label = { Text("API key") }, singleLine = true)
                    } else OutlinedTextField(secret, { secret = it }, label = { Text("KGAT access token") }, singleLine = true)
                }
            },
            confirmButton = { TextButton(onClick = {
                if (secret.isNotBlank()) {
                    if (authMode == "Legacy API key" && username.isNotBlank()) storage.saveLegacy(username.trim(), secret.trim()) else if (authMode == "API token") storage.saveToken(secret.trim())
                    secret = ""; showAuth = false
                }
            }) { Text("Save securely") } },
            dismissButton = { TextButton(onClick = { showAuth = false }) { Text("Cancel") } }
        )
    }
    if (showConfirm) AlertDialog(onDismissRequest = { showConfirm = false }, title = { Text("Confirm remote action") }, text = { Text(confirmText) }, confirmButton = { TextButton(onClick = { showConfirm = false }) { Text("Close") } }, dismissButton = { TextButton(onClick = { showConfirm = false }) { Text("Cancel") } })
}

@Composable
private fun DashboardContent(message: String, connected: Boolean, onConnect: () -> Unit, onTest: () -> Unit, busy: Boolean) {
    Text("Good morning, Youssef.", fontSize = 25.sp, fontWeight = FontWeight.Bold)
    Text("Your machine-learning workspace, at a glance.", color = LeafMuted, fontSize = 13.sp)
    Spacer(Modifier.height(20.dp))
    Card(colors = CardDefaults.cardColors(containerColor = LeafSurface), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.Cloud, null, tint = LeafGreen); Spacer(Modifier.width(9.dp)); Text("KAGGLE CONNECTION", color = LeafMuted, fontSize = 11.sp, letterSpacing = 1.sp); Spacer(Modifier.weight(1f)); Text(if (connected) "Configured" else "Not connected", color = if (connected) LeafGreen else Color(0xFFFFC078), fontSize = 12.sp) }
            Spacer(Modifier.height(12.dp))
            Text(message, color = Color.White, fontSize = 14.sp)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Button(onClick = onConnect, colors = ButtonDefaults.buttonColors(containerColor = LeafGreen, contentColor = LeafBg)) { Text("Credentials") }
                OutlinedButton(onClick = onTest, enabled = connected && !busy) { if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("Test connection") }
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        MetricCard("NOTEBOOKS", "—", "Refresh in Jobs", Modifier.weight(1f))
        MetricCard("GPU HOURS", "Local", "Estimated ledger", Modifier.weight(1f))
    }
    Spacer(Modifier.height(12.dp))
    MetricCard("QUICK START", "Talk to Kaggle", "Open Agent to run commands such as /kernels and /datasets", Modifier.fillMaxWidth())
    Spacer(Modifier.height(16.dp))
    Text("RECENT ACTIVITY", color = LeafMuted, fontSize = 11.sp, letterSpacing = 1.4.sp)
    Spacer(Modifier.height(8.dp))
    Text("No activity recorded yet.", color = LeafMuted, fontSize = 13.sp)
}

@Composable
private fun MetricCard(title: String, value: String, subtitle: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = LeafSurface), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, color = LeafMuted, fontSize = 10.sp, letterSpacing = 1.sp)
            Spacer(Modifier.height(8.dp))
            Text(value, color = LeafGreen, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Text(subtitle, color = LeafMuted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun SimpleDataScreen(title: String, subtitle: String, content: String, onRefresh: () -> Unit, busy: Boolean) {
    Text(title, fontSize = 25.sp, fontWeight = FontWeight.Bold)
    Text(subtitle, color = LeafMuted, fontSize = 13.sp)
    Spacer(Modifier.height(16.dp))
    Button(onClick = onRefresh, enabled = !busy, colors = ButtonDefaults.buttonColors(containerColor = LeafGreen, contentColor = LeafBg)) {
        if (busy) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Icon(Icons.Default.Refresh, null)
        Spacer(Modifier.width(8.dp)); Text("Refresh from Kaggle")
    }
    Spacer(Modifier.height(14.dp))
    Card(colors = CardDefaults.cardColors(containerColor = LeafSurface), shape = RoundedCornerShape(18.dp)) {
        Text(content, Modifier.fillMaxWidth().padding(16.dp), color = LeafMuted, fontSize = 13.sp)
    }
}

@Composable
private fun QuotaContent(usedMinutes: Long, weeklyCap: Int, onCapChange: (Int) -> Unit, onLogRun: (String, String, Long) -> Unit) {
    var showLogDialog by remember { mutableStateOf(false) }
    var kernel by remember { mutableStateOf("") }
    var accelerator by remember { mutableStateOf("T4 x1") }
    var duration by remember { mutableFloatStateOf(60f) }
    val remaining = (weeklyCap * 60L - usedMinutes).coerceAtLeast(0)
    Text("GPU quota", fontSize = 25.sp, fontWeight = FontWeight.Bold)
    Text("Estimated (Local Ledger)", color = LeafGreen, fontSize = 12.sp)
    Spacer(Modifier.height(18.dp))
    Card(colors = CardDefaults.cardColors(containerColor = LeafSurface), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(18.dp)) {
            Text("ESTIMATED REMAINING", color = LeafMuted, fontSize = 10.sp, letterSpacing = 1.2.sp)
            Text("${remaining / 60}h ${remaining % 60}m", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = LeafGreen)
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(progress = { (usedMinutes.toFloat() / (weeklyCap * 60f)).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = LeafGreen, trackColor = Color(0xFF34443A))
            Spacer(Modifier.height(8.dp))
            Text("Used: ${usedMinutes / 60}h ${usedMinutes % 60}m of ${weeklyCap}h", color = LeafMuted, fontSize = 12.sp)
            Spacer(Modifier.height(18.dp))
            Text("Weekly cap: ${weeklyCap} hours", fontWeight = FontWeight.SemiBold)
            Slider(value = weeklyCap.toFloat(), onValueChange = { onCapChange(it.toInt()) }, valueRange = 5f..100f, steps = 18)
        }
    }
    Spacer(Modifier.height(14.dp))
    Text("Local run history", color = LeafMuted, fontSize = 11.sp, letterSpacing = 1.3.sp)
    Spacer(Modifier.height(7.dp))
    OutlinedButton(onClick = { showLogDialog = true }) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(7.dp)); Text("Log completed run") }
    Spacer(Modifier.height(18.dp))
    Text("Estimated weekly reset: ${weeklyResetCountdown()}", color = LeafMuted, fontSize = 12.sp)
    Spacer(Modifier.height(18.dp))
    Text("SERVER-SIDE CHECK", color = LeafMuted, fontSize = 11.sp, letterSpacing = 1.3.sp)
    Spacer(Modifier.height(8.dp))
    Text("Exact limits are not inferred from this ledger. Check Kaggle directly when you need authoritative quota and session information.", color = LeafMuted, fontSize = 12.sp)
    Spacer(Modifier.height(10.dp))
    AndroidView(factory = { context -> WebView(context).apply { webViewClient = WebViewClient(); settings.javaScriptEnabled = false; loadUrl("https://www.kaggle.com/settings") } }, modifier = Modifier.fillMaxWidth().height(190.dp))
    if (showLogDialog) AlertDialog(
        onDismissRequest = { showLogDialog = false },
        title = { Text("Log a completed run") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(kernel, { kernel = it }, label = { Text("Kernel ref") }, singleLine = true)
                Text("Accelerator", color = LeafMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf("T4 x1", "T4 x2", "P100", "TPU").forEach { item -> FilterChip(selected = accelerator == item, onClick = { accelerator = item }, label = { Text(item) }) }
                }
                Text("Duration: ${duration.toInt()} minutes", color = LeafMuted)
                Slider(value = duration, onValueChange = { duration = it }, valueRange = 1f..720f)
            }
        },
        confirmButton = { TextButton(onClick = { if (kernel.isNotBlank()) { onLogRun(kernel.trim(), accelerator, duration.toLong()); showLogDialog = false; kernel = "" } }) { Text("Save run") } },
        dismissButton = { TextButton(onClick = { showLogDialog = false }) { Text("Cancel") } }
    )
}

private fun weeklyResetCountdown(): String {
    val now = java.time.ZonedDateTime.now()
    var next = now.toLocalDate().with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.MONDAY)).atStartOfDay(now.zone)
    if (now.dayOfWeek == java.time.DayOfWeek.MONDAY && now.hour == 0 && now.minute == 0) next = now
    val seconds = java.time.Duration.between(now, next).seconds.coerceAtLeast(0)
    val days = seconds / 86400
    val hours = (seconds % 86400) / 3600
    return "${days}d ${hours}h (local estimate)"
}

@Composable
private fun AgentContent(command: String, onCommandChange: (String) -> Unit, result: String, onSend: () -> Unit) {
    Text("Leaf Agent", fontSize = 25.sp, fontWeight = FontWeight.Bold)
    Text("A command layer for your Kaggle workspace.", color = LeafMuted, fontSize = 13.sp)
    Spacer(Modifier.height(16.dp))
    Card(colors = CardDefaults.cardColors(containerColor = LeafSurface), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text("Try a command", color = LeafGreen, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            listOf("/kernels", "/datasets", "/status owner/notebook", "/quota").forEach { sample ->
                Text(sample, color = LeafMuted, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().clickable { onCommandChange(sample) }.padding(vertical = 5.dp))
            }
        }
    }
    Spacer(Modifier.height(14.dp))
    OutlinedTextField(value = command, onValueChange = onCommandChange, modifier = Modifier.fillMaxWidth(), label = { Text("Talk to Kaggle or enter a command") }, minLines = 2)
    Spacer(Modifier.height(8.dp))
    Button(onClick = onSend, enabled = command.isNotBlank(), modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = LeafGreen, contentColor = LeafBg)) { Icon(Icons.Default.Send, null); Spacer(Modifier.width(8.dp)); Text("Run command") }
    if (result.isNotBlank()) {
        Spacer(Modifier.height(14.dp))
        Card(colors = CardDefaults.cardColors(containerColor = LeafSurface)) { Text(result, Modifier.padding(16.dp), color = Color.White, fontSize = 13.sp) }
    }
    Spacer(Modifier.height(12.dp))
    Text("Agent commands are routed locally. No generative AI service is connected in this build.", color = LeafMuted, fontSize = 11.sp)
}
