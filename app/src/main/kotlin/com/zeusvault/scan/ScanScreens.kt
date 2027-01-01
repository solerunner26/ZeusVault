package com.zeusvault.ui.screens

import androidx.compose.runtime.mutableIntStateOf
import androidx.core.graphics.createBitmap
import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.zeusvault.core.data.AttachmentEntity
import com.zeusvault.core.data.SearchEntity
import com.zeusvault.core.crypto.Crypto
import com.zeusvault.core.schema.Fmt
import com.zeusvault.scan.EdgeDetector
import com.zeusvault.scan.ImageOps
import com.zeusvault.scan.OcrFields
import com.zeusvault.scan.Quad
import com.zeusvault.scan.ScanFilter
import com.zeusvault.scan.ShareDoc
import com.zeusvault.ui.LocalApp
import com.zeusvault.ui.LocalAuth
import com.zeusvault.ui.LocalNav
import com.zeusvault.ui.LocalSession
import com.zeusvault.ui.components.ChipRow
import com.zeusvault.ui.components.ClayButton
import com.zeusvault.ui.components.ClayCard
import com.zeusvault.ui.components.ClayField
import com.zeusvault.ui.components.EmptyState
import com.zeusvault.ui.components.LocalSnacks
import com.zeusvault.ui.components.Pill
import com.zeusvault.ui.components.Screen
import com.zeusvault.ui.components.SwitchRow
import com.zeusvault.ui.components.ZIcons
import com.zeusvault.ui.theme.Clay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.net.URLEncoder
import java.util.concurrent.Executors
import kotlin.coroutines.resume

data class ScanPage(val raw: Bitmap, var quad: Quad, var filter: ScanFilter, var side: String, val cvv: MutableList<RectF> = mutableListOf())

/** On-phone text reading; waits for the model if it is still loading after app start. */
internal suspend fun ocr(b: Bitmap): com.google.mlkit.vision.text.Text? = com.zeusvault.scan.OcrEngine.read(b)

/** On a card back, the CVV is a lone 3 or 4 digit group: find it and cover it, with a box you can move. */
internal suspend fun findCvv(b: Bitmap): List<RectF> {
    val t = ocr(b) ?: return emptyList()
    return t.textBlocks.flatMap { it.lines }.flatMap { it.elements }
        .filter { Regex("^\\d{3,4}$").matches(it.text) }
        .mapNotNull { it.boundingBox }
        .map { r -> RectF((r.left - 6f) / b.width, (r.top - 6f) / b.height, (r.right + 6f) / b.width, (r.bottom + 6f) / b.height) }
        .sortedByDescending { it.left }.take(1)
        .ifEmpty { listOf(RectF(0.68f, 0.40f, 0.92f, 0.58f)) }
}

private fun renderPdf(context: android.content.Context, uri: Uri): List<Bitmap> = runCatching {
    context.contentResolver.openFileDescriptor(uri, "r")?.use { fd: ParcelFileDescriptor ->
        PdfRenderer(fd).use { r ->
            (0 until minOf(r.pageCount, 20)).map { i ->
                r.openPage(i).use { p ->
                    val bmp = createBitmap(p.width * 2, p.height * 2, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }
        }
    } ?: emptyList()
}.getOrDefault(emptyList())

@Composable
fun ScannerScreen(recordId: Long, kindArg: String) {
    // "newdoc_import" = make a new document from a photo or PDF; "import" = add a file to a record.
    val importing = kindArg == "import" || kindArg.endsWith("_import")
    val kind = if (kindArg == "import") "import" else kindArg.removeSuffix("_import")
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val snacks = LocalSnacks.current
    val context = LocalContext.current
    val c = Clay.colors
    val scope = rememberCoroutineScope()
    val pages = remember { mutableStateListOf<ScanPage>() }
    var current by remember { mutableIntStateOf(0) }
    // "newdoc" and "newcert" make their record on save; the person first picks what it is.
    val makesRecord = recordId == 0L && (kind == "newdoc" || kind == "newcert")
    var picked by remember { mutableStateOf<com.zeusvault.core.smart.DocCatalog.Entry?>(null) }
    var prevPick by remember { mutableStateOf<com.zeusvault.core.smart.DocCatalog.Entry?>(null) }
    var adjust by remember { mutableStateOf(false) }
    var capturing by remember { mutableStateOf(!importing && !makesRecord) }
    var title by remember { mutableStateOf(when (kind) { "card" -> "Card"; "newcert" -> "Certificate"; else -> "Document" }) }
    // Two sides (cards and IDs like Aadhaar): front, then back.
    val twoSided = kind == "card" || kind == "id" || picked?.sides == 2
    var saving by remember { mutableStateOf(false) }
    var createdId by remember { mutableStateOf<Long?>(null) }
    var found by remember { mutableStateOf<List<OcrFields.Found>>(emptyList()) }
    var hasCam by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val camPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasCam = it }
    val record by remember(s) { s.records.observe(recordId) }.collectAsStateWithLifecycle(null)
    LaunchedEffect(record) { record?.let { title = it.title } }

    fun nextSide() = when {
        twoSided && pages.isEmpty() -> "front"
        twoSided && pages.size == 1 -> "back"
        else -> "page"
    }
    fun addPage(b: Bitmap, q: Quad?) {
        val p = ScanPage(b, q ?: Quad.FULL, ScanFilter.COLOUR, nextSide())
        pages += p
        current = pages.lastIndex
        if (p.side == "back" && kind == "card") scope.launch(Dispatchers.Main) { val boxes = withContext(Dispatchers.Default) { findCvv(b) }; p.cvv.clear(); p.cvv.addAll(boxes); pages[pages.indexOf(p)] = p.copy() }
    }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris -> uris.forEach { u -> readBitmap(context, u)?.let { addPage(it, null) } }; if (uris.isNotEmpty()) capturing = false }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { renderPdf(context, it).forEach { b -> addPage(b, null) }; capturing = false } }

    LaunchedEffect(Unit) { app.autoLock.suspended = true }
    DisposableEffect(Unit) { onDispose { app.autoLock.suspended = false; app.autoLock.touch() } }

    if (makesRecord && picked == null) {
        DocTypePicker(kind == "newcert", onBack = { if (prevPick != null) picked = prevPick else nav.popBackStack() }) { e ->
            picked = e; title = if (e.label == "Something else") (if (kind == "newcert") "Certificate" else "Document") else e.label
            if (pages.isEmpty() && !importing) capturing = true
        }
        return
    }
    if (capturing) {
        if (!hasCam) {
            Screen("Scan", onBack = { nav.popBackStack() }) {
                item { EmptyState(ZIcons.Camera, "Camera needed", "The camera opens inside the app, so photos skip your gallery.", "Allow camera") { camPerm.launch(Manifest.permission.CAMERA) } }
                item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Gallery", onClick = { gallery.launch("image/*") }); Pill("PDF", onClick = { pdf.launch(arrayOf("application/pdf")) }) } }
            }
            return
        }
        CameraCapture(
            title = "Scan $title",
            subtitle = if (twoSided) (if (pages.isEmpty()) "Front side first, then the back" else "Now the back side") else "Page ${pages.size + 1}. Tap Done when all pages are in.",
            onCaptured = { b, q -> addPage(b, q); if (!twoSided || pages.size >= 2) capturing = false },
            onGallery = { gallery.launch("image/*") },
            onPdf = { pdf.launch(arrayOf("application/pdf")) },
            onDone = { capturing = false },
            onClose = { nav.popBackStack() },
            showCvvNote = kind == "card",
        )
        return
    }
    if (importing && pages.isEmpty()) {
        Screen("Add photo or PDF", onBack = { nav.popBackStack() }) {
            item { ClayButton("Choose photos", Modifier.fillMaxWidth()) { gallery.launch("image/*") } }
            item { ClayButton("Choose a PDF", Modifier.fillMaxWidth(), secondary = true) { pdf.launch(arrayOf("application/pdf")) } }
            item { ClayButton("Use the camera", Modifier.fillMaxWidth(), secondary = true) { capturing = true } }
        }
        return
    }
    val page = pages.getOrNull(current)
    Screen("Scan $title", "${pages.size} page${if (pages.size == 1) "" else "s"} · encrypted on save", onBack = { nav.popBackStack() }, bottomPadding = false) {
        if (page != null) item {
            QuadEditor(page) { q -> pages[current] = page.copy(quad = q) }
            if (page.side == "back" && kind == "card") Text("CVV covered automatically. Drag the box to adjust.", style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(top = 6.dp))
        }
        if (makesRecord) picked?.let { e ->
            item {
                ClayCard(Modifier.fillMaxWidth().testTag("scan_kind"), tone = com.zeusvault.ui.components.Tone.VIOLET_TINT) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(e.label, style = MaterialTheme.typography.titleMedium, color = c.text)
                            Text(if (twoSided) "Front and back, saved together" else "Saved as one ${if (kind == "newcert") "certificate" else "document"}", style = MaterialTheme.typography.bodySmall, color = c.muted)
                        }
                        Pill("Change", onClick = { prevPick = picked; picked = null })
                    }
                }
            }
        }
        if (page != null) item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!adjust) Pill("Adjust colour or side", onClick = { adjust = true })
                else {
                    ChipRow(ScanFilter.entries.map { it.label }, page.filter.label) { l -> pages[current] = page.copy(filter = ScanFilter.entries.first { it.label == l }) }
                    ChipRow(listOf("Front", "Back", "Page"), page.side.replaceFirstChar { it.uppercase() }) { l -> pages[current] = page.copy(side = l.lowercase()) }
                }
            }
        }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(pages) { i, p -> Pill("${i + 1}. ${p.side}", selected = i == current, onClick = { current = i }) }
                item { Pill("+ Page", onClick = { capturing = true }) }
                if (pages.size > 1) item { Pill("Remove page", peach = true, onClick = { pages.removeAt(current); current = (current - 1).coerceAtLeast(0) }) }
            }
        }
        if (found.isNotEmpty()) item {
            ClayCard(Modifier.fillMaxWidth()) {
                Text("Read from the scan, on this phone", style = MaterialTheme.typography.titleSmall, color = c.muted)
                found.forEach { f -> FieldLine(f.label, f.display) {} }
                record?.let { r ->
                    val fill = found.filter { f -> f.fieldKey != null && r.type.field(f.fieldKey) != null }
                    if (fill.isNotEmpty()) ClayButton("Fill the ${r.type.title.lowercase()} record", secondary = true) {
                        nav.navigate("edit/${r.type.id}/${r.id}?prefill=" + com.zeusvault.ui.NavArgs.prefill(fill.associate { it.fieldKey!! to it.value }))
                    }
                }
            }
        }
        item {
            val ocrReady by com.zeusvault.scan.OcrEngine.ready.collectAsStateWithLifecycle()
            if (!ocrReady) Text("Getting the text reader ready on this phone. Saving waits for it, a few seconds at most.", style = MaterialTheme.typography.bodySmall, color = c.muted)
            ClayField("Name", title, { title = it })
        }
        item {
            ClayButton(if (saving) "Saving…" else "Save scan", Modifier.fillMaxWidth(), enabled = pages.isNotEmpty() && !saving) {
                saving = true
                scope.launch(Dispatchers.Main) {
                    val group = Crypto.randomBytes(8).joinToString("") { "%02x".format(it) }
                    var allText = ""
                    val saved = mutableListOf<AttachmentEntity>()
                    withContext(Dispatchers.Default) {
                        pages.forEachIndexed { i, p ->
                            var b = ImageOps.warp(p.raw, p.quad)
                            b = ImageOps.filter(b, p.filter)
                            b = ImageOps.cover(b, p.cvv)
                            val text = runCatching { ocr(b)?.text }.getOrNull() ?: ""
                            allText += " " + text
                            val name = s.files.newName()
                            val size = s.files.write(name, ImageOps.jpeg(b))
                            val a = AttachmentEntity(
                                recordId = recordId.takeIf { it > 0 }, name = title.trim().ifBlank { "Scan" }, mime = "image/jpeg", fileName = name, kind = "scan",
                                side = p.side, pageIndex = i, groupId = group, ocrText = OcrFields.searchable(text),
                                expiry = if (i == 0) OcrFields.extract(text).firstOrNull { it.fieldKey == "expiry" }?.value else null, size = size, createdAt = System.currentTimeMillis(),
                            )
                            saved += a.copy(id = s.db.attachments().insert(a))
                        }
                        when {
                            // A new document or certificate: the app files it, then opens it to check.
                            makesRecord -> {
                                val newId = com.zeusvault.core.smart.SmartFiling.fileNew(s, kind, allText, picked)
                                saved.forEach { s.db.attachments().update(it.copy(recordId = newId)) }
                                s.records.reindex(newId)
                                // The person's pick is a label the model can learn from.
                                if (picked != null) com.zeusvault.core.smart.SmartFiling.learnFrom(s, newId)
                                createdId = newId
                            }
                            recordId > 0 -> com.zeusvault.core.smart.SmartFiling.fillEmpty(s, recordId, allText)
                            else -> OcrFields.searchable(allText).takeIf { it.isNotBlank() }?.let {
                                s.db.search().insert(SearchEntity("a:$group", "attachment", "DOCUMENTS", title, it))
                            }
                        }
                    }
                    found = OcrFields.extract(allText)
                    saving = false
                    app.refreshAll()
                    snacks.show("Scan saved, encrypted")
                    createdId?.let { nid -> nav.popBackStack(); nav.navigate("record/$nid"); return@launch }
                    if (found.isEmpty()) nav.popBackStack()
                }
            }
        }
    }
}

@Composable
private fun QuadEditor(page: ScanPage, onChange: (Quad) -> Unit) {
    val c = Clay.colors
    var size by remember { mutableStateOf(IntSize.Zero) }
    val img = remember(page.raw, page.filter) { ImageOps.filter(page.raw, page.filter).asImageBitmap() }
    var quad by remember(page) { mutableStateOf(page.quad) }
    var drag by remember { mutableIntStateOf(-1) }
    Box(Modifier.fillMaxWidth().aspectRatio(page.raw.width / page.raw.height.toFloat()).clip(RoundedCornerShape(18.dp)).onSizeChanged { size = it }) {
        Image(img, "Scanned page", Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        Canvas(Modifier.fillMaxSize().pointerInput(page) {
            detectDragGestures(
                onDragStart = { o ->
                    val pts = quad.points()
                    drag = pts.indices.minByOrNull { i -> kotlin.math.hypot(pts[i].x * size.width - o.x, pts[i].y * size.height - o.y) } ?: -1
                },
                onDragEnd = { drag = -1; onChange(quad) },
            ) { ch, d ->
                ch.consume()
                val pts = quad.points().map { PointF(it.x, it.y) }.toMutableList()
                if (drag >= 0) {
                    pts[drag] = PointF((pts[drag].x + d.x / size.width).coerceIn(0f, 1f), (pts[drag].y + d.y / size.height).coerceIn(0f, 1f))
                    quad = Quad(pts[0], pts[1], pts[2], pts[3])
                }
            }
        }) {
            val pts = quad.points().map { Offset(it.x * this.size.width, it.y * this.size.height) }
            val path = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close() }
            drawPath(path, c.violet5, style = Stroke(5f))
            pts.forEach { drawCircle(Color.White, 22f, it); drawCircle(c.violet5, 14f, it) }
            page.cvv.forEach { r -> drawRect(Color.Black, Offset(r.left * this.size.width, r.top * this.size.height), Size(r.width() * this.size.width, r.height() * this.size.height)) }
        }
        if (page.cvv.isNotEmpty()) {
            Box(Modifier.fillMaxSize().pointerInput(page.cvv) {
                detectDragGestures { ch, d ->
                    ch.consume()
                    page.cvv.replaceAll { r -> RectF(r).apply { offset(d.x / size.width, d.y / size.height) } }
                    quad = quad.copy()
                }
            })
            Text("CVV hidden", Modifier.align(Alignment.TopEnd).padding(8.dp).background(Color.Black, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp), color = Color.White, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun CameraCapture(
    title: String, subtitle: String, onCaptured: (Bitmap, Quad?) -> Unit, onGallery: () -> Unit, onPdf: () -> Unit,
    onDone: () -> Unit, onClose: () -> Unit, showCvvNote: Boolean,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val c = Clay.colors
    val executor = remember { Executors.newSingleThreadExecutor() }
    val capture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build() }
    var rect by remember { mutableStateOf<RectF?>(null) }
    var steady by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }

    fun shoot() {
        if (busy) return
        busy = true
        val lastRect = rect
        capture.takePicture(executor, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val b = ImageOps.rotate(image.toBitmap(), image.imageInfo.rotationDegrees)
                image.close()
                ContextCompat.getMainExecutor(context).execute { busy = false; steady = 0; onCaptured(b, lastRect?.let { Quad.of(it) }) }
            }
            override fun onError(exception: ImageCaptureException) { ContextCompat.getMainExecutor(context).execute { busy = false } }
        })
    }
    // Auto-capture when the page is steady for about a second.
    LaunchedEffect(steady) { if (steady >= 12) shoot() }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { ctx ->
            val view = PreviewView(ctx)
            val providerFuture = ProcessCameraProvider.getInstance(ctx)
            providerFuture.addListener({
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
                val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                analysis.setAnalyzer(executor) { img ->
                    val plane = img.planes[0]
                    val buf = plane.buffer
                    val bytes = ByteArray(buf.remaining()).also { buf.get(it) }
                    var r = EdgeDetector.detect(bytes, img.width, img.height, plane.rowStride)
                    if (r != null && (img.imageInfo.rotationDegrees == 90 || img.imageInfo.rotationDegrees == 270)) r = RectF(1 - r.bottom, r.left, 1 - r.top, r.right)
                    val prev = rect
                    ContextCompat.getMainExecutor(ctx).execute {
                        steady = if (EdgeDetector.similar(prev, r)) steady + 1 else 0
                        rect = r
                    }
                    img.close()
                }
                runCatching {
                    provider.unbindAll()
                    provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture, analysis)
                }
            }, ContextCompat.getMainExecutor(ctx))
            view
        }, modifier = Modifier.fillMaxSize())
        Canvas(Modifier.fillMaxSize()) {
            rect?.let { r -> drawRect(if (steady > 4) c.peach5 else c.violet3, Offset(r.left * size.width, r.top * size.height), Size(r.width() * size.width, r.height() * size.height), style = Stroke(6f)) }
        }
        Column(Modifier.align(Alignment.TopStart).padding(top = 48.dp, start = 18.dp, end = 18.dp)) {
            Text(title, color = Color.White, style = MaterialTheme.typography.headlineMedium)
            Text(subtitle, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium)
        }
        Column(Modifier.align(Alignment.BottomCenter).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (rect != null) "Edges found · hold still" else "Fit the page inside the frame", color = Color.White, style = MaterialTheme.typography.titleMedium)
            if (showCvvNote) Text("CVV covered automatically.", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Pill("Gallery", onClick = onGallery)
                ClayButton(if (busy) "…" else "Capture", icon = ZIcons.Camera) { shoot() }
                Pill("PDF", onClick = onPdf)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Pill("Done", onClick = onDone); Pill("Close", peach = true, onClick = onClose) }
        }
    }
    DisposableEffect(Unit) { onDispose { executor.shutdown() } }
}

/** Opening a scan full screen asks for fingerprint or PIN again; screenshots stay blocked. */
@Composable
fun ViewerScreen(attachmentId: Long) {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val auth = LocalAuth.current
    val snacks = LocalSnacks.current
    val c = Clay.colors
    val scope = rememberCoroutineScope()
    var unlocked by remember { mutableStateOf(false) }
    var pages by remember { mutableStateOf<List<Pair<AttachmentEntity, Bitmap?>>>(emptyList()) }
    var expiryOn by remember { mutableStateOf(false) }
    var expiry by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        auth.request("Open the scan") { u ->
            if (u == null) { nav.popBackStack(); return@request }
            Crypto.wipe(u.vaultKey); u.wipeFieldKey()
            unlocked = true
        }
    }
    LaunchedEffect(unlocked) {
        if (!unlocked) return@LaunchedEffect
        val first = s.db.attachments().get(attachmentId) ?: return@LaunchedEffect
        val group = if (first.groupId != null) s.db.attachments().all().filter { it.groupId == first.groupId }.sortedBy { it.pageIndex } else listOf(first)
        pages = withContext(Dispatchers.IO) { group.map { a -> a to if (a.mime.startsWith("image")) runCatching { s.files.read(a.fileName).let { BitmapFactory.decodeByteArray(it, 0, it.size) } }.getOrNull() else null } }
        expiry = first.expiry ?: ""
        expiryOn = first.expiry != null
    }
    val first = pages.firstOrNull()?.first
    Screen(first?.name ?: "Scan", "${pages.size} page${if (pages.size == 1) "" else "s"} · encrypted · opened with fingerprint or PIN", onBack = { nav.popBackStack() }) {
        if (!unlocked) { item { Text("Waiting for your fingerprint or PIN…", color = c.muted) }; return@Screen }
        pages.forEach { (a, b) ->
            item {
                Column {
                    if (b != null) Image(b.asImageBitmap(), "${a.name} ${a.side ?: ""}", Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)), contentScale = ContentScale.FillWidth)
                    else Text("${a.name} (${a.mime})", color = c.text)
                    Text(a.side?.replaceFirstChar { it.uppercase() } ?: "", style = MaterialTheme.typography.labelMedium, color = c.muted)
                }
            }
        }
        val fields = pages.joinToString(" ") { it.first.ocrText ?: "" }.let { OcrFields.extract(it) }
        if (fields.isNotEmpty()) item {
            ClayCard(Modifier.fillMaxWidth()) {
                Text("Read from the scan, on this phone", style = MaterialTheme.typography.titleSmall, color = c.muted)
                fields.forEach { f -> FieldLine(f.label, f.display) {} }
            }
        }
        if (first != null) item {
            ClayCard(Modifier.fillMaxWidth()) {
                SwitchRow("Expiry reminder", if (expiryOn && Fmt.date(expiry) != null) "60 days before ${Fmt.full(expiry)}" else "Remind 60 days before it expires", expiryOn) { expiryOn = it }
                if (expiryOn) com.zeusvault.ui.components.DateField("Expiry date", expiry, { expiry = it }, error = Fmt.dateError(expiry))
                Spacer(Modifier.height(8.dp))
                ClayButton("Save", secondary = true) {
                    scope.launch(Dispatchers.Main) {
                        s.db.attachments().update(first.copy(expiry = if (expiryOn) expiry.takeIf { Fmt.date(it) != null } else null))
                        app.refreshAll(); snacks.show("Saved")
                    }
                }
            }
        }
        if (first != null && pages.any { it.second != null }) item {
            val context = LocalContext.current
            val sides = pages.count { it.first.side == "front" || it.first.side == "back" } >= 2
            val looksLikeId = remember(pages) { pages.any { p -> OcrFields.extract(p.first.ocrText ?: "").isNotEmpty() } || first.name.contains("aadhaar", true) || sides }
            var asPdf by remember { mutableStateOf(false) }
            var hideIds by remember(looksLikeId) { mutableStateOf(true) }
            var sharing by remember { mutableStateOf(false) }
            ClayCard(Modifier.fillMaxWidth().testTag("share_doc")) {
                Text("Share", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text(if (pages.size > 1) "All ${pages.size} pages go together, ${if (sides) "front and back " else ""}as one file." else "Shared as a copy; your vault keeps the original.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                Spacer(Modifier.height(8.dp))
                ChipRow(listOf("One image", "PDF"), if (asPdf) "PDF" else "One image") { asPdf = it == "PDF" }
                SwitchRow("Hide Aadhaar and ID numbers", "Covers all but the last 4 digits, like a masked Aadhaar", hideIds) { hideIds = it }
                Spacer(Modifier.height(6.dp))
                ClayButton(if (sharing) "Preparing…" else "Share", Modifier.fillMaxWidth(), enabled = !sharing) {
                    sharing = true
                    scope.launch(Dispatchers.Main) {
                        var covered = 0
                        val out = withContext(Dispatchers.Default) {
                            val bmps = pages.mapNotNull { it.second }.map { b -> if (hideIds) ShareDoc.mask(b).also { covered += it.second }.first else b }
                            if (asPdf) ShareDoc.pdf(bmps, sidesOnOnePage = sides && bmps.size == 2) else ShareDoc.jpeg(ShareDoc.combine(bmps))
                        }
                        sharing = false
                        if (hideIds && covered == 0 && looksLikeId) snacks.show("No ID number found to cover. Check before sending.")
                        com.zeusvault.ui.screens.shareFile(context, app, out, first.name + if (hideIds && covered > 0) " masked" else "", if (asPdf) "pdf" else "jpg", if (asPdf) "application/pdf" else "image/jpeg")
                    }
                }
            }
        }
        if (first != null) item {
            var name by remember(first.name) { mutableStateOf(first.name) }
            ClayCard(Modifier.fillMaxWidth()) {
                ClayField("Name", name, { name = it }, testTag = "scan_name")
                if (name.isNotBlank() && name != first.name) {
                    Spacer(Modifier.height(8.dp))
                    ClayButton("Rename", secondary = true) {
                        scope.launch(Dispatchers.Main) {
                            pages.forEach { (a, _) -> s.db.attachments().update(a.copy(name = name.trim())) }
                            pages = pages.map { (a, b) -> a.copy(name = name.trim()) to b }
                            snacks.show("Renamed")
                        }
                    }
                }
            }
        }
        if (first != null) item {
            ClayButton("Delete scan", Modifier.fillMaxWidth(), peach = true) {
                scope.launch(Dispatchers.Main) {
                    pages.forEach { (a, _) -> s.files.delete(a.fileName); s.db.attachments().delete(a) }
                    first.groupId?.let { s.db.search().remove("a:$it") }
                    first.recordId?.let { s.records.reindex(it) }
                    snacks.show("Scan deleted"); nav.popBackStack()
                }
            }
        }
    }
}


/** "What are you adding?": a searchable, grouped list, so the app asks for the right sides and files it right. */
@Composable
private fun DocTypePicker(certificates: Boolean, onBack: () -> Unit, onPick: (com.zeusvault.core.smart.DocCatalog.Entry) -> Unit) {
    val c = Clay.colors
    var q by remember { mutableStateOf("") }
    val all = if (certificates) com.zeusvault.core.smart.DocCatalog.certificates else com.zeusvault.core.smart.DocCatalog.documents
    val list = com.zeusvault.core.smart.DocCatalog.search(all, q)
    Screen(if (certificates) "Which certificate?" else "What are you adding?", "Pick one. The app asks for the right sides and files it for you.", onBack = onBack) {
        item { ClayField("Search", q, { q = it }, testTag = "doc_search") }
        list.groupBy { it.group }.forEach { (group, entries) ->
            item { com.zeusvault.ui.components.SectionHeader(group) }
            entries.chunked(2).forEach { pair ->
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { e ->
                            ClayCard(Modifier.weight(1f).heightIn(min = 72.dp).testTag("pick_${e.label}"), onClick = { onPick(e) }, clickLabel = "Pick ${e.label}") {
                                Text(e.label, style = MaterialTheme.typography.titleSmall, color = c.text, maxLines = 2)
                                Text(if (e.sides == 2) "Front and back" else "One side or pages", style = MaterialTheme.typography.bodySmall, color = c.muted)
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        if (list.isEmpty()) item { Pill("Not listed: add it as something else", onClick = { onPick(all.last()) }) }
    }
}
