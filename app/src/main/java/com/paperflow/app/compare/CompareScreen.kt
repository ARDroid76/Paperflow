package com.paperflow.app.compare

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.rendering.PDFRenderer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class PageText(val number: Int, val text: String, val reliable: Boolean)
private data class PageDifference(val page: Int, val kind: String, val excerpt: String)
private data class DiffLine(val kind: String, val oldText: String = "", val newText: String = "", val context: String = "")

@Composable
fun CompareScreen(modifier: Modifier = Modifier, onBack: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var firstUri by remember { mutableStateOf<Uri?>(null) }
    var secondUri by remember { mutableStateOf<Uri?>(null) }
    var firstName by remember { mutableStateOf("No first PDF selected") }
    var secondName by remember { mutableStateOf("No second PDF selected") }
    var differences by remember { mutableStateOf<List<PageDifference>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var comparing by remember { mutableStateOf(false) }
    var showDocumentControls by remember { mutableStateOf(true) }
    var compareView by remember { mutableStateOf("Differences") }
    var previewLayout by remember { mutableStateOf("Original") }
    var previewPage by remember { mutableIntStateOf(0) }
    var previewBitmaps by remember { mutableStateOf<Pair<Bitmap?, Bitmap?>>(null to null) }
    var syncZoom by remember { mutableStateOf(true) }
    var sharedZoom by remember { mutableFloatStateOf(1f) }
    var sharedPanX by remember { mutableFloatStateOf(0f) }
    var sharedPanY by remember { mutableFloatStateOf(0f) }
    val reportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                val bytes = withContext(Dispatchers.IO) { createChangeReport(firstName, secondName, differences.orEmpty()) }
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("Could not create report file.")
            }.onSuccess { android.widget.Toast.makeText(context, "Change report saved", android.widget.Toast.LENGTH_SHORT).show() }
             .onFailure { android.widget.Toast.makeText(context, it.message ?: "Could not save report", android.widget.Toast.LENGTH_LONG).show() }
        }
    }

    val firstPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            firstUri = uri
            firstName = uri.lastPathSegment?.substringAfterLast('/') ?: "First PDF"
            differences = null
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
    }
    val secondPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            secondUri = uri
            secondName = uri.lastPathSegment?.substringAfterLast('/') ?: "Second PDF"
            differences = null
            runCatching { context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
    }

    Column(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars)) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.Default.ChevronLeft, contentDescription = "Back to Home") }
            Text("Compare PDFs", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 4.dp)) {
        if (differences == null || showDocumentControls) {
        Text("Compare two PDFs on this device.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { firstPicker.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.CompareArrows, null); Spacer(Modifier.width(8.dp)); Text("Choose first PDF")
        }
        Text(firstName, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 4.dp, top = 2.dp), maxLines = 1)
        Spacer(Modifier.height(6.dp))
        OutlinedButton(onClick = { secondPicker.launch(arrayOf("application/pdf")) }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.CompareArrows, null); Spacer(Modifier.width(8.dp)); Text("Choose second PDF")
        }
        Text(secondName, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 4.dp, top = 2.dp), maxLines = 1)
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                val a = firstUri
                val b = secondUri
                if (a != null && b != null) {
                    comparing = true
                    error = null
                    differences = null
                    scope.launch {
                        try {
                            differences = withContext(Dispatchers.IO) { comparePdfs(context, a, b) }
                            showDocumentControls = false
                        } catch (t: Throwable) {
                            error = t.message ?: "Unable to compare these PDFs."
                        } finally { comparing = false }
                    }
                }
            },
            enabled = firstUri != null && secondUri != null && !comparing,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (comparing) "Comparing…" else "Compare documents") }

        if (comparing) {
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
            Text("Extracting PDF text locally…", style = MaterialTheme.typography.bodySmall)
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 12.dp)) }
        } else {
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("$firstName  ↔  $secondName", style = MaterialTheme.typography.labelSmall, maxLines = 1, modifier = Modifier.weight(1f))
                TextButton(onClick = { showDocumentControls = true }) { Text("Change PDFs") }
            }
        }

        differences?.let { results ->
            Spacer(Modifier.height(18.dp))
            val changedPages = results.map { it.page }.distinct().size
            Text(if (results.isEmpty()) "No text differences found" else "$changedPages page${if (changedPages == 1) "" else "s"} with changes · ${results.size} change${if (results.size == 1) "" else "s"}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                FilterChip(selected = compareView == "Differences", onClick = { compareView = "Differences" }, label = { Text("Differences") })
                Spacer(Modifier.width(6.dp))
                FilterChip(selected = compareView == "Side by side", onClick = { compareView = "Side by side" }, label = { Text("Side by side") })
                Spacer(Modifier.weight(1f))
                FilledTonalButton(onClick = { reportLauncher.launch("PaperFlow-change-report.pdf") }, enabled = results.isNotEmpty()) { Icon(Icons.Default.Download, null); Text("Export") }
            }
            if (compareView == "Side by side") {
                val maxPage = maxOf(0, results.maxOfOrNull { it.page } ?: 0)
                LaunchedEffect(firstUri, secondUri, previewPage) {
                    val a = firstUri; val b = secondUri
                    if (a != null && b != null) previewBitmaps = withContext(Dispatchers.IO) { renderPair(context, a, b, previewPage, results) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    IconButton(onClick = { previewPage = (previewPage - 1).coerceAtLeast(0) }, enabled = previewPage > 0) { Icon(Icons.Default.ChevronLeft, "Previous page") }
                    Text("Page " + (previewPage + 1), modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                    IconButton(onClick = { previewPage = (previewPage + 1).coerceAtMost(maxPage) }, enabled = previewPage < maxPage) { Icon(Icons.Default.ChevronRight, "Next page") }
                }
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("Original", "Revised", "Side by side").forEachIndexed { index, label ->
                        SegmentedButton(selected = previewLayout == label, onClick = { previewLayout = label }, shape = SegmentedButtonDefaults.itemShape(index, 3)) { Text(label, maxLines = 1) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (previewLayout == "Side by side") {
                    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Pinch to zoom · drag to pan", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f), maxLines = 1)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Sync", style = MaterialTheme.typography.labelSmall)
                            Switch(checked = syncZoom, onCheckedChange = { syncZoom = it; sharedZoom = 1f; sharedPanX = 0f; sharedPanY = 0f })
                        }
                        TextButton(onClick = { sharedZoom = 1f; sharedPanX = 0f; sharedPanY = 0f }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) { Text("Reset") }
                    }
                    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Original" to previewBitmaps.first, "Revised" to previewBitmaps.second).forEach { (label, bitmap) ->
                            ElevatedCard(Modifier.weight(1f).fillMaxHeight(), colors = CardDefaults.elevatedCardColors(containerColor = Color.White, contentColor = Color.Black)) {
                                Text(label, modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                                if (bitmap != null) {
                                    var localZoom by remember(label) { mutableFloatStateOf(1f) }
                                    var localPanX by remember(label) { mutableFloatStateOf(0f) }
                                    var localPanY by remember(label) { mutableFloatStateOf(0f) }
                                    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
                                        if (syncZoom) {
                                            sharedZoom = (sharedZoom * zoomChange).coerceIn(1f, 5f)
                                            sharedPanX += panChange.x
                                            sharedPanY += panChange.y
                                        } else {
                                            localZoom = (localZoom * zoomChange).coerceIn(1f, 5f)
                                            localPanX += panChange.x
                                            localPanY += panChange.y
                                        }
                                    }
                                    val scale = if (syncZoom) sharedZoom else localZoom
                                    val panX = if (syncZoom) sharedPanX else localPanX
                                    val panY = if (syncZoom) sharedPanY else localPanY
                                    Box(Modifier.fillMaxWidth().weight(1f).clipToBounds().transformable(transformState).padding(1.dp), contentAlignment = Alignment.TopCenter) {
                                        Image(bitmap.asImageBitmap(), contentDescription = "$label PDF page", contentScale = ContentScale.Fit,
                                            modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale, translationX = panX, translationY = panY))
                                    }
                                } else Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { Text("Page unavailable") }
                            }
                        }
                    }
                    
                } else {
                    val bitmap = if (previewLayout == "Original") previewBitmaps.first else previewBitmaps.second
                    ElevatedCard(Modifier.weight(1f).fillMaxWidth()) {
                        Text(if (previewLayout == "Original") "Original document" else "Revised document", modifier = Modifier.padding(10.dp), fontWeight = FontWeight.SemiBold)
                        if (bitmap != null) Image(bitmap.asImageBitmap(), contentDescription = "$previewLayout PDF page", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 6.dp, vertical = 4.dp))
                        else Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { Text("Page unavailable") }
                    }
                    Text("Switch between Original and Revised for a larger, easier-to-read page.", style = MaterialTheme.typography.bodySmall)
                }
            } else {
            if (results.any { it.kind == "TEXT EXTRACTION UNRELIABLE" }) {
                Text("Some pages could not be read reliably as text. They may be scanned or use unsupported font encoding. Those pages are flagged for visual review.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (results.isEmpty()) {
                Text("The extracted text is the same in both PDFs.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text("Green = added in the second PDF. Red = removed from the first PDF. Original PDFs are not changed.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(results) { item ->
                        ElevatedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                val changeColor = when {
                                    item.kind.startsWith("ADDED") -> MaterialTheme.colorScheme.tertiary
                                    item.kind.startsWith("REMOVED") -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.primary
                                }
                                Text("Page ${item.page} · ${item.kind}", fontWeight = FontWeight.SemiBold, color = changeColor)
                                Text(item.excerpt, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
            }
        }
        if (firstUri == null && secondUri == null) {
            Spacer(Modifier.weight(1f))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Select two PDF files to see page-by-page text changes.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.weight(1f))
        }
        }
    }
}

private fun comparePdfs(context: android.content.Context, first: Uri, second: Uri): List<PageDifference> {
    PDFBoxResourceLoader.init(context)
    val left = extractPages(context, first)
    val right = extractPages(context, second)
    val maxPages = maxOf(left.size, right.size)
    val results = mutableListOf<PageDifference>()
    for (index in 0 until maxPages) {
        val leftPage = left.getOrNull(index)
        val rightPage = right.getOrNull(index)
        when {
            leftPage == null -> results += PageDifference(index + 1, "ADDED PAGE IN SECOND", safeSnippet(rightPage))
            rightPage == null -> results += PageDifference(index + 1, "PAGE REMOVED FROM SECOND", safeSnippet(leftPage))
            !leftPage.reliable || !rightPage.reliable ->
                results += PageDifference(index + 1, "TEXT EXTRACTION UNRELIABLE", "Text could not be read reliably from one or both versions. Visual review is needed.")
            else -> results += diffPage(index + 1, leftPage.text, rightPage.text)
        }
    }
    return results
}

private fun diffPage(page: Int, oldText: String, newText: String): List<PageDifference> {
    val oldLines = comparisonLines(oldText)
    val newLines = comparisonLines(newText)
    if (oldLines == newLines) return emptyList()

    // LCS gives stable, ordered additions and removals without treating the whole page as one change.
    // Cap the input to keep memory use predictable on large PDFs.
    if (oldLines.size > 1400 || newLines.size > 1400) {
        return listOf(PageDifference(page, "PAGE MODIFIED", "This page contains many text lines. Open both pages to review the full content."))
    }
    val lcs = Array(oldLines.size + 1) { IntArray(newLines.size + 1) }
    for (i in oldLines.size - 1 downTo 0) {
        for (j in newLines.size - 1 downTo 0) {
            lcs[i][j] = if (oldLines[i] == newLines[j]) 1 + lcs[i + 1][j + 1]
                else maxOf(lcs[i + 1][j], lcs[i][j + 1])
        }
    }
    val edits = mutableListOf<DiffLine>()
    var i = 0
    var j = 0
    while (i < oldLines.size || j < newLines.size) {
        when {
            i < oldLines.size && j < newLines.size && oldLines[i] == newLines[j] -> { edits += DiffLine("SAME"); i++; j++ }
            j < newLines.size && (i == oldLines.size || lcs[i][j + 1] >= lcs[i + 1][j]) -> {
                edits += DiffLine("ADDED", newText = newLines[j], context = newLines.getOrNull(j - 1).orEmpty()); j++
            }
            i < oldLines.size -> { edits += DiffLine("REMOVED", oldText = oldLines[i], context = oldLines.getOrNull(i - 1).orEmpty()); i++ }
        }
    }

    // Pair adjacent removals/additions as modifications, leaving true insertions/deletions explicit.
    val output = mutableListOf<PageDifference>()
    var k = 0
    while (k < edits.size) {
        if (edits[k].kind == "SAME") { k++; continue }
        val block = mutableListOf<DiffLine>()
        while (k < edits.size && edits[k].kind != "SAME") { block += edits[k]; k++ }
        val removed = block.filter { it.kind == "REMOVED" }
        val added = block.filter { it.kind == "ADDED" }
        val paired = minOf(removed.size, added.size)
        for (n in 0 until paired) {
            val context = removed[n].context.ifBlank { added[n].context }
            output += PageDifference(page, "MODIFIED", (if (context.isNotBlank()) "$context\n" else "") + "Before: ${removed[n].oldText}\nAfter: ${added[n].newText}")
        }
        for (n in paired until removed.size) output += PageDifference(page, "REMOVED FROM FIRST", removed[n].oldText)
        for (n in paired until added.size) output += PageDifference(page, "ADDED IN SECOND", added[n].newText)
    }
    return output
}

private fun comparisonLines(value: String): List<String> {
    val cleaned = value.lines()
        .map { it.replace(Regex("\\s+"), " ").trim() }
        .filter { it.isNotBlank() }
        // These are QR/barcode payloads, not report content; they change on every generated copy.
        .filterNot { it.matches(Regex("[A-Fa-f0-9]{24,}")) }
    // Some PDF generators store the same visible line more than once; suppress only adjacent duplicates.
    return cleaned.fold(mutableListOf<String>()) { acc, line ->
        if (acc.lastOrNull() != line) acc += line
        acc
    }
}

private fun extractPages(context: android.content.Context, uri: Uri): List<PageText> {
    val input = context.contentResolver.openInputStream(uri) ?: error("Could not open selected PDF.")
    input.use { stream ->
        PDDocument.load(stream).use { document ->
            val stripper = PDFTextStripper()
            return (1..document.numberOfPages).map { page ->
                stripper.startPage = page
                stripper.endPage = page
                val extracted = stripper.getText(document)
                PageText(page, extracted, isReliableExtractedText(extracted))
            }
        }
    }
}

private fun isReliableExtractedText(value: String): Boolean {
    if (value.isBlank()) return false
    val visible = value.count { !it.isISOControl() || it.isWhitespace() }
    val suspicious = value.count { it == '\uFFFD' || it in '\uE000'..'\uF8FF' || (it.isISOControl() && !it.isWhitespace()) }
    val useful = value.count { it.isLetterOrDigit() }
    val visibleRatio = visible.toFloat() / value.length.coerceAtLeast(1)
    val usefulRatio = useful.toFloat() / value.length.coerceAtLeast(1)
    return suspicious == 0 && visibleRatio > 0.96f && usefulRatio > 0.12f
}

private fun normalize(value: String): String =
    value.filter { !it.isISOControl() || it.isWhitespace() }
        .replace(Regex("\\s+"), " ").trim()

private fun safeSnippet(page: PageText?): String {
    if (page == null || !page.reliable) return "Text could not be read reliably on this page."
    return normalize(page.text).take(420).ifBlank { "No selectable text found on this page." }
}

private fun renderPair(
    context: android.content.Context,
    first: Uri,
    second: Uri,
    index: Int,
    changes: List<PageDifference>
): Pair<Bitmap?, Bitmap?> {
    return renderHighlightedPage(context, first, index, changes, revised = false) to
        renderHighlightedPage(context, second, index, changes, revised = true)
}

private fun renderHighlightedPage(
    context: android.content.Context,
    uri: Uri,
    pageIndex: Int,
    changes: List<PageDifference>,
    revised: Boolean
): Bitmap? = runCatching {
    context.contentResolver.openInputStream(uri)?.use { input ->
        PDDocument.load(input).use { document ->
            if (pageIndex !in 0 until document.numberOfPages) return@use null
            val pageNumber = pageIndex + 1
            val targets = changes.filter { it.page == pageNumber }.flatMap { change ->
                when {
                    change.kind.startsWith("MODIFIED") -> {
                        val before = Regex("(?m)^Before: (.*)$").find(change.excerpt)?.groupValues?.getOrNull(1).orEmpty()
                        val after = Regex("(?m)^After: (.*)$").find(change.excerpt)?.groupValues?.getOrNull(1).orEmpty()
                        listOf(if (revised) after else before)
                    }
                    change.kind.startsWith("ADDED") && revised -> listOf(change.excerpt.substringAfterLast("\\n"))
                    change.kind.startsWith("REMOVED") && !revised -> listOf(change.excerpt.substringAfterLast("\\n"))
                    else -> emptyList()
                }
            }.map(::highlightNormalize).filter { it.isNotBlank() }.toSet()

            val bitmap = PDFRenderer(document).renderImage(pageIndex, 1f)
            if (targets.isEmpty()) return@use bitmap
            val pageWidth = document.getPage(pageIndex).mediaBox.width.coerceAtLeast(1f)
            val scale = bitmap.width.toFloat() / pageWidth
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (revised) android.graphics.Color.argb(105, 38, 190, 105)
                        else android.graphics.Color.argb(105, 230, 65, 65)
                style = Paint.Style.FILL
            }
            val stripper = object : PDFTextStripper() {
                override fun writeString(text: String, positions: MutableList<TextPosition>) {
                    val fragment = highlightNormalize(text)
                    // PDFBox may split one visible row into several writeString fragments
                    // (for example, the label and the Hb result value). Match fragments
                    // contained within the changed line as well as complete-line matches.
                    val belongsToChangedLine = fragment.length >= 2 && targets.any { target ->
                        target == fragment || target.contains(fragment) || fragment.contains(target)
                    }
                    if (belongsToChangedLine && positions.isNotEmpty()) {
                        val left = positions.minOf { it.xDirAdj } * scale
                        val top = positions.minOf { it.yDirAdj } * scale
                        val right = positions.maxOf { it.xDirAdj + it.widthDirAdj } * scale
                        val bottom = positions.maxOf { it.yDirAdj + it.heightDir } * scale
                        Canvas(bitmap).drawRoundRect(RectF(left, top, right, bottom), 3f, 3f, paint)
                    }
                    super.writeString(text, positions)
                }
            }
            stripper.startPage = pageNumber
            stripper.endPage = pageNumber
            stripper.getText(document)
            bitmap
        }
    }
}.getOrNull()

private fun highlightNormalize(value: String): String =
    value.replace(Regex("\\s+"), " ").trim().lowercase()

private fun createChangeReport(firstName: String, secondName: String, changes: List<PageDifference>): ByteArray {
    PDDocument().use { doc ->
        var page = PDPage(PDRectangle.LETTER); doc.addPage(page)
        var stream = PDPageContentStream(doc, page); var y = 740f
        fun newPage() { stream.close(); page = PDPage(PDRectangle.LETTER); doc.addPage(page); stream = PDPageContentStream(doc, page); y = 740f }
        fun line(value: String, size: Float = 10f) {
            value.chunked(88).forEach { chunk ->
                if (y < 55f) newPage()
                stream.beginText(); stream.setFont(PDType1Font.HELVETICA, size); stream.newLineAtOffset(48f, y)
                stream.showText(chunk.filter { it.code in 32..126 }); stream.endText(); y -= size + 6f
            }
        }
        line("PaperFlow - PDF Change Report", 18f); y -= 8f
        line("Original: " + firstName); line("Revised: " + secondName); line("Detected changes: " + changes.size); y -= 12f
        changes.forEachIndexed { i, item -> line((i + 1).toString() + ". Page " + item.page + " - " + item.kind, 12f); line(item.excerpt); y -= 8f }
        stream.close()
        val out = java.io.ByteArrayOutputStream(); doc.save(out); return out.toByteArray()
    }
}