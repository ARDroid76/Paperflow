package com.paperflow.app

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.paperflow.app.compare.CompareScreen
import com.paperflow.app.pdf.PdfPagePreview
import org.json.JSONArray

private data class RecentPdf(val uri: String, val name: String, val opened: Long, val starred: Boolean)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { PaperFlowApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PaperFlowApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("paperflow_home", 0) }
    var selectedPdf by remember { mutableStateOf<Uri?>(null) }
    var selectedName by remember { mutableStateOf("") }
    var activeTab by remember { mutableStateOf("Home") }
    var homeFilter by remember { mutableStateOf("Recent") }
    var recent by remember { mutableStateOf(loadRecent(prefs)) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val name = runCatching {
                context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "PDF document"
            selectedPdf = uri
            selectedName = name
            recent = rememberRecent(recent, uri.toString(), name)
            saveRecent(prefs, recent)
            activeTab = "Reader"
        }
    }

    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val scheme = if (dark) darkColorScheme(
        primary = Color(0xFFB9A2FF), secondary = Color(0xFFB7A5E8), background = Color(0xFF101116), surface = Color(0xFF171920)
    ) else lightColorScheme(
        primary = Color(0xFF6846B8), secondary = Color(0xFF7357B7), background = Color(0xFFF7F6FA), surface = Color(0xFFFFFFFF)
    )

    MaterialTheme(colorScheme = scheme) {
        if (activeTab == "Reader" && selectedPdf != null) {
            PdfPagePreview(selectedPdf!!, selectedName, onBack = { activeTab = "Home" })
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    if (activeTab == "Compare") {
                        TopAppBar(
                            title = { Text("Compare PDFs", fontWeight = FontWeight.Bold) },
                            navigationIcon = {
                                IconButton(onClick = { activeTab = "Home" }) {
                                    Icon(Icons.Default.ArrowBack, contentDescription = "Back to Home")
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                        )
                    } else {
                        TopAppBar(
                            title = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.AutoStories, null, tint = MaterialTheme.colorScheme.primary)
                                    Spacer(Modifier.width(10.dp))
                                    Text("PaperFlow", fontWeight = FontWeight.Bold)
                                }
                            },
                            actions = {
                                IconButton(onClick = { picker.launch(arrayOf("application/pdf")) }) { Icon(Icons.Default.Search, "Find or open PDF") }
                                IconButton(onClick = { picker.launch(arrayOf("application/pdf")) }) { Icon(Icons.Default.Add, "Import PDF") }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
                        )
                    }
                },
                bottomBar = {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        val tabs = listOf(Triple("Home", Icons.Default.Home, "Home"), Triple("Compare", Icons.Default.CompareArrows, "Compare"), Triple("AI", Icons.Default.AutoAwesome, "AI"), Triple("Library", Icons.Default.Folder, "Library"))
                        tabs.forEach { (label, icon, key) ->
                            NavigationBarItem(selected = activeTab == key, onClick = { activeTab = key }, icon = { Icon(icon, null) }, label = { Text(label) })
                        }
                    }
                }
            ) { padding ->
                when (activeTab) {
                    "Compare" -> CompareScreen(Modifier.padding(padding))
                    "AI" -> FeatureScreen("Your AI reading assistant", "AI tools will be optional. Choose a document when you are ready to summarise it or ask questions.", "Open a PDF") { picker.launch(arrayOf("application/pdf")) }
                    else -> HomeScreen(
                        modifier = Modifier.padding(padding), recent = recent, filter = homeFilter,
                        onFilter = { homeFilter = it }, onImport = { picker.launch(arrayOf("application/pdf")) },
                        onOpen = { item -> selectedPdf = Uri.parse(item.uri); selectedName = item.name; recent = rememberRecent(recent, item.uri, item.name); saveRecent(prefs, recent); activeTab = "Reader" },
                        onStar = { item -> recent = recent.map { if (it.uri == item.uri) it.copy(starred = !it.starred) else it }; saveRecent(prefs, recent) }
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(modifier: Modifier, recent: List<RecentPdf>, filter: String, onFilter: (String) -> Unit, onImport: () -> Unit, onOpen: (RecentPdf) -> Unit, onStar: (RecentPdf) -> Unit) {
    val shown = when (filter) { "Starred" -> recent.filter { it.starred }; "All Files" -> recent; else -> recent }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Your documents", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("Pick up where you left off.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("Recent", "All Files", "Starred").forEachIndexed { index, label ->
                    SegmentedButton(selected = filter == label, onClick = { onFilter(label) }, shape = SegmentedButtonDefaults.itemShape(index, 3)) { Text(label) }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (filter == "Starred") "Starred documents" else "Recent documents", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onImport) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(4.dp)); Text("Import") }
            }
        }
        if (shown.isEmpty()) {
            item {
                Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.PictureAsPdf, null, modifier = Modifier.size(42.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(10.dp)); Text("No documents yet", fontWeight = FontWeight.SemiBold)
                        Text("Import a PDF to see it here.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(12.dp)); Button(onClick = onImport) { Text("Import PDF") }
                    }
                }
            }
        } else {
            items(shown, key = { it.uri }) { item ->
                Card(onClick = { onOpen(item) }, shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), elevation = CardDefaults.cardElevation(1.dp)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(46.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.PictureAsPdf, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                            Text("PDF document · Recently opened", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onStar(item) }) { Icon(if (item.starred) Icons.Default.Star else Icons.Default.StarBorder, "Star document", tint = if (item.starred) Color(0xFFE4B341) else MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
        item {
            Spacer(Modifier.height(4.dp))
            OutlinedCard(onClick = onImport, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AddCircleOutline, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp)); Text("Import another PDF", fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun FeatureScreen(title: String, description: String, action: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Default.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(54.dp))
        Spacer(Modifier.height(18.dp)); Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp)); Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(22.dp)); Button(onClick = onClick) { Text(action) }
    }
}

private fun loadRecent(prefs: android.content.SharedPreferences): List<RecentPdf> = runCatching {
    val array = JSONArray(prefs.getString("recent", "[]"))
    (0 until array.length()).map { i -> array.getJSONObject(i).let { RecentPdf(it.getString("uri"), it.getString("name"), it.optLong("opened"), it.optBoolean("starred")) } }.sortedByDescending { it.opened }
}.getOrDefault(emptyList())

private fun saveRecent(prefs: android.content.SharedPreferences, items: List<RecentPdf>) {
    val array = JSONArray()
    items.forEach { item -> array.put(org.json.JSONObject().put("uri", item.uri).put("name", item.name).put("opened", item.opened).put("starred", item.starred)) }
    prefs.edit().putString("recent", array.toString()).apply()
}

private fun rememberRecent(items: List<RecentPdf>, uri: String, name: String): List<RecentPdf> {
    val old = items.firstOrNull { it.uri == uri }
    return (listOf(RecentPdf(uri, name, System.currentTimeMillis(), old?.starred ?: false)) + items.filterNot { it.uri == uri }).take(50)
}
