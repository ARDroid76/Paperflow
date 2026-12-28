package com.paperflow.app.pdf

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.paperflow.app.data.AnnotationStore
import com.paperflow.app.data.AnnotationRecord
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfPagePreview(uri: Uri, title: String, onBack: () -> Unit = {}) {
    val context = LocalContext.current
    val prefs = remember(uri) { context.getSharedPreferences("paperflow_reader", 0) }
    var pageCount by remember(uri) { mutableIntStateOf(0) }
    var showNoteDialog by remember { mutableStateOf(false) }
    var showPageDialog by remember { mutableStateOf(false) }
    var showPagesSheet by remember { mutableStateOf(false) }
    var pageInput by remember { mutableStateOf("") }
    var noteText by remember { mutableStateOf("") }
    var zoom by remember(uri) { mutableFloatStateOf(1f) }
    var showZoomControls by remember { mutableStateOf(true) }
    var highlightMode by remember { mutableStateOf(false) }
    val initialPage = remember(uri) { prefs.getInt("page_${uri}", 0).coerceAtLeast(0) }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialPage)
    val scope = rememberCoroutineScope()
    val annotationStore = remember(context) { AnnotationStore(context) }
    var notes by remember(uri) { mutableStateOf(annotationStore.getForDocument(uri.toString())) }
    val currentPage = (listState.firstVisibleItemIndex + 1).coerceIn(1, pageCount.coerceAtLeast(1))
    BackHandler { onBack() }

    LaunchedEffect(uri) {
        pageCount = withContext(Dispatchers.IO) {
            val descriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: error("Unable to open PDF")
            descriptor.use { pfd -> PdfRenderer(pfd).use { it.pageCount } }
        }
    }
    LaunchedEffect(uri, listState) {
        snapshotFlow { listState.firstVisibleItemIndex }.collect { prefs.edit().putInt("page_${uri}", it).apply() }
    }

    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars).background(MaterialTheme.colorScheme.background)) {
        Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                Icon(Icons.Default.Home, contentDescription = null, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(4.dp))
                Text("Home", fontWeight = FontWeight.SemiBold)
            }
            Column(Modifier.weight(1f)) {
                Text(title, maxLines = 1, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
                Text(if (pageCount == 0) "Loading PDF…" else "Page $currentPage of $pageCount", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            }
            IconButton(onClick = { showPageDialog = true; pageInput = currentPage.toString() }) { Icon(Icons.Default.FirstPage, "Go to page") }
            IconButton(onClick = { showZoomControls = !showZoomControls }) { Icon(Icons.Default.Tune, "Reader controls") }
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (pageCount > 0) {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 5.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), userScrollEnabled = !highlightMode) {
                    items((0 until pageCount).toList(), key = { it }) { index ->
                        val pageHighlights = notes.filter { it.pageIndex == index && it.kind.name == "HIGHLIGHT" }
                        PdfPageItem(uri = uri, pageIndex = index, zoom = zoom, highlights = pageHighlights, highlightMode = highlightMode, onZoomChange = { zoom = it }, onHighlight = { bounds ->
                            if (annotationStore.addHighlight(uri.toString(), index, bounds)) notes = annotationStore.getForDocument(uri.toString())
                        })
                    }
                }
            } else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }

            if (showZoomControls) {
                Surface(modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp), shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.inverseSurface, shadowElevation = 6.dp) {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { zoom = 1f }) { Icon(Icons.Default.FitScreen, "Fit width", tint = MaterialTheme.colorScheme.inverseOnSurface) }
                        Text("${(zoom * 100).roundToInt()}%", color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.labelLarge)
                        IconButton(onClick = { zoom = (zoom / 1.2f).coerceAtLeast(1f) }) { Icon(Icons.Default.Remove, "Zoom out", tint = MaterialTheme.colorScheme.inverseOnSurface) }
                        IconButton(onClick = { zoom = (zoom * 1.2f).coerceAtMost(4f) }) { Icon(Icons.Default.Add, "Zoom in", tint = MaterialTheme.colorScheme.inverseOnSurface) }
                        IconButton(onClick = { zoom = 0.85f }) { Icon(Icons.Default.FitScreen, "Fit page", tint = MaterialTheme.colorScheme.inverseOnSurface) }
                    }
                }
            }
        }

        val pageNotes = notes.filter { it.pageIndex == currentPage - 1 && it.kind.name == "NOTE" }
        if (pageNotes.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 14.dp, vertical = 6.dp)) {
                Text("NOTE ON THIS PAGE", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                pageNotes.forEach { note -> Text("• ${note.text}", style = MaterialTheme.typography.bodySmall) }
            }
        }
        NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            NavigationBarItem(selected = false, onClick = { showPagesSheet = true }, icon = { Icon(Icons.Default.GridView, null) }, label = { Text("Pages") })
            NavigationBarItem(selected = highlightMode, onClick = { highlightMode = !highlightMode }, icon = { Icon(Icons.Default.Highlight, null) }, label = { Text(if (highlightMode) "Done" else "Highlight") })
            NavigationBarItem(selected = false, onClick = { showNoteDialog = true }, icon = { Icon(Icons.Default.NoteAdd, null) }, label = { Text("Note") })
            NavigationBarItem(selected = false, onClick = { showPageDialog = true; pageInput = currentPage.toString() }, icon = { Icon(Icons.Default.Bookmark, null) }, label = { Text("Go to") })
            NavigationBarItem(selected = false, onClick = { showZoomControls = !showZoomControls }, icon = { Icon(Icons.Default.MoreHoriz, null) }, label = { Text("More") })
        }
    }

    if (showPageDialog) AlertDialog(
        onDismissRequest = { showPageDialog = false }, title = { Text("Go to page") },
        text = { OutlinedTextField(value = pageInput, onValueChange = { pageInput = it.filter(Char::isDigit).take(5) }, label = { Text("Page number (1–$pageCount)") }, singleLine = true) },
        confirmButton = { TextButton(onClick = { val target = pageInput.toIntOrNull(); if (target != null && target in 1..pageCount) scope.launch { listState.animateScrollToItem(target - 1) }; showPageDialog = false }) { Text("Go") } },
        dismissButton = { TextButton(onClick = { showPageDialog = false }) { Text("Cancel") } }
    )

    if (showNoteDialog) AlertDialog(
        onDismissRequest = { showNoteDialog = false; noteText = "" }, title = { Text("Add a note to page $currentPage") },
        text = { OutlinedTextField(value = noteText, onValueChange = { noteText = it }, label = { Text("Your note") }, placeholder = { Text("Capture an important thought…") }) },
        confirmButton = { TextButton(onClick = {
            if (noteText.isNotBlank()) {
                val saved = annotationStore.addNote(uri.toString(), currentPage - 1, noteText.trim())
                if (saved) {
                    notes = annotationStore.getForDocument(uri.toString())
                    Toast.makeText(context, "Note saved", Toast.LENGTH_SHORT).show()
                } else Toast.makeText(context, "Could not save note. Please try again.", Toast.LENGTH_LONG).show()
            }
            showNoteDialog = false; noteText = ""
        }) { Text("Save note") } },
        dismissButton = { TextButton(onClick = { showNoteDialog = false; noteText = "" }) { Text("Cancel") } }
    )

    if (showPagesSheet) ModalBottomSheet(onDismissRequest = { showPagesSheet = false }) {
        Text("Pages · $pageCount", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items((0 until pageCount).toList()) { index ->
                ListItem(headlineContent = { Text("Page ${index + 1}") }, leadingContent = { Icon(Icons.Default.Description, null) }, trailingContent = { if (index == currentPage - 1) Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary) }, modifier = Modifier.fillMaxWidth(), colors = ListItemDefaults.colors(containerColor = if (index == currentPage - 1) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface))
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) { TextButton(onClick = { scope.launch { listState.animateScrollToItem(index) }; showPagesSheet = false }) { Text("Open page ${index + 1}") } }
            }
        }
    }
}

@Composable
private fun PdfPageItem(uri: Uri, pageIndex: Int, zoom: Float, highlights: List<AnnotationRecord>, highlightMode: Boolean, onZoomChange: (Float) -> Unit, onHighlight: (String) -> Unit) {
    val context = LocalContext.current
    var bitmap by remember(uri, pageIndex) { mutableStateOf<Bitmap?>(null) }
    var pageError by remember(uri, pageIndex) { mutableStateOf<String?>(null) }
    var dragStart by remember(uri, pageIndex) { mutableStateOf<Offset?>(null) }
    var dragEnd by remember(uri, pageIndex) { mutableStateOf<Offset?>(null) }
    LaunchedEffect(uri, pageIndex) {
        try {
            bitmap = withContext(Dispatchers.IO) {
                val descriptor: ParcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: error("Unable to open PDF")
                descriptor.use { pfd -> PdfRenderer(pfd).use { renderer -> renderer.openPage(pageIndex).use { page ->
                    val width = (page.width * 2f).roundToInt().coerceAtLeast(1)
                    val height = (page.height * 2f).roundToInt().coerceAtLeast(1)
                    Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { image -> image.eraseColor(android.graphics.Color.WHITE); page.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
                } } }
            }
        } catch (t: Throwable) { pageError = t.message ?: "Could not render page" }
    }
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(5.dp), colors = CardDefaults.cardColors(containerColor = Color.White), elevation = CardDefaults.cardElevation(1.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            when {
                pageError != null -> Text(pageError!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(20.dp))
                bitmap != null -> {
                    val transformState = rememberTransformableState { zoomChange, _, _ -> onZoomChange((zoom * zoomChange).coerceIn(1f, 4f)) }
                    Box(Modifier.fillMaxWidth().aspectRatio(bitmap!!.width.toFloat() / bitmap!!.height.toFloat()).graphicsLayer(scaleX = zoom, scaleY = zoom).transformable(state = transformState, canPan = { false })) {
                        Image(bitmap!!.asImageBitmap(), contentDescription = "PDF page ${pageIndex + 1}", modifier = Modifier.fillMaxSize())
                        Canvas(Modifier.fillMaxSize().then(if (highlightMode) Modifier.pointerInput(highlightMode, pageIndex) {
                            detectDragGestures(
                                onDragStart = { dragStart = it; dragEnd = it },
                                onDrag = { change, _ -> change.consume(); dragEnd = change.position },
                                onDragEnd = {
                                    val start = dragStart
                                    val end = dragEnd
                                    if (start != null && end != null) {
                                        val left = minOf(start.x, end.x) / size.width
                                        val top = minOf(start.y, end.y) / size.height
                                        val right = maxOf(start.x, end.x) / size.width
                                        val bottom = maxOf(start.y, end.y) / size.height
                                        if (right - left > 0.008f && bottom - top > 0.004f) onHighlight(JSONObject().put("left", left).put("top", top).put("right", right).put("bottom", bottom).toString())
                                    }
                                    dragStart = null; dragEnd = null
                                }
                            )
                        } else Modifier)) {
                            highlights.forEach { record ->
                                runCatching {
                                    val rect = JSONObject(record.boundsJson)
                                    val left = rect.optDouble("left").toFloat() * size.width
                                    val top = rect.optDouble("top").toFloat() * size.height
                                    val right = rect.optDouble("right").toFloat() * size.width
                                    val bottom = rect.optDouble("bottom").toFloat() * size.height
                                    drawRect(Color(record.colorArgb.toInt()), Offset(left, top), androidx.compose.ui.geometry.Size((right-left).coerceAtLeast(0f), (bottom-top).coerceAtLeast(0f)))
                                }
                            }
                            val start = dragStart; val end = dragEnd
                            if (highlightMode && start != null && end != null) drawRect(Color(0x66FFEB3B), Offset(minOf(start.x,end.x), minOf(start.y,end.y)), androidx.compose.ui.geometry.Size(kotlin.math.abs(end.x-start.x), kotlin.math.abs(end.y-start.y)))
                        }
                    }
                }
                else -> Box(Modifier.fillMaxWidth().height(320.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
        }
    }
}
