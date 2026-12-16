package com.zeusvault.ui.screens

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

internal suspend fun ocr(b: Bitmap): com.google.mlkit.vision.text.Text? = suspendCancellableCoroutine { cont ->
    TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(InputImage.fromBitmap(b, 0))
        .addOnSuccessListener { cont.resume(it) }.addOnFailureListener { cont.resume(null) }
}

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
                    val bmp = Bitmap.createBitmap(p.width * 2, p.height * 2, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(android.graphics.Color.WHITE)
                    p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp
                }
            }
        }
    } ?: emptyList()
}.getOrDefault(emptyList())

@Composable
fun ScannerScreen(recordId: Long, kind: String) {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val snacks = LocalSnacks.current
    val context = LocalContext.current
    val c = Clay.colors
    val scope = rememberCoroutineScope()
    val pages = remember { mutableStateListOf<ScanPage>() }
    var current by remember { mutableStateOf(0) }
    var capturing by remember { mutableStateOf(kind != "import") }
    var title by remember { mutableStateOf(if (kind == "card") "Card" else "Document") }
    var saving by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<List<OcrFields.Found>>(emptyList()) }
    var hasCam by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val camPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasCam = it }
    val record by remember(s) { s.records.observe(recordId) }.collectAsStateWithLifecycle(null)
    LaunchedEffect(record) { record?.let { title = it.title } }

    fun nextSide() = when {
        kind == "card" && pages.isEmpty() -> "front"
        kind == "card" && pages.size == 1 -> "back"
        else -> "page"
    }
    fun addPage(b: Bitmap, q: Quad?) {
        val p = ScanPage(b, q ?: Quad.FULL, ScanFilter.COLOUR, nextSide())
        pages += p
        current = pages.lastIndex
        if (p.side == "back") scope.launch(Dispatchers.Main) { val boxes = withContext(Dispatchers.Default) { findCvv(b) }; p.cvv.clear(); p.cvv.addAll(boxes); pages[pages.indexOf(p)] = p.copy() }
    }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris -> uris.forEach { u -> readBitmap(context, u)?.let { addPage(it, null) } }; if (uris.isNotEmpty()) capturing = false }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { renderPdf(context, it).forEach { b -> addPage(b, null) }; capturing = false } }

    LaunchedEffect(Unit) { app.autoLock.suspended = true }
    DisposableEffect(Unit) { onDispose { app.autoLock.suspended = false; app.autoLock.touch() } }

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
            subtitle = if (kind == "card") "${if (pages.isEmpty()) "Front" else "Back"} · page ${pages.size + 1}" else "Page ${pages.size + 1}",
            onCaptured = { b, q -> addPage(b, q); if (kind != "card" || pages.size >= 2) capturing = false },
            onGallery = { gallery.launch("image/*") },
            onPdf = { pdf.launch(arrayOf("application/pdf")) },
            onDone = { capturing = false },
            onClose = { nav.popBackStack() },
            showCvvNote = kind == "card",
        )
        return
    }
    if (kind == "import" && pages.isEmpty()) {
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
            if (page.side == "back") Text("CVV covered automatically. Drag the box to adjust.", style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(top = 6.dp))
        }
        if (page != null) item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChipRow(ScanFilter.entries.map { it.label }, page.filter.label) { l -> pages[current] = page.copy(filter = ScanFilter.entries.first { it.label == l }) }
                ChipRow(listOf("Front", "Back", "Page"), page.side.replaceFirstChar { it.uppercase() }) { l -> pages[current] = page.copy(side = l.lowercase()) }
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
            ClayField("Name", title, { title = it })
        }
        item {
            ClayButton(if (saving) "Saving…" else "Save scan", Modifier.fillMaxWidth(), enabled = pages.isNotEmpty() && !saving) {
                saving = true
                scope.launch(Dispatchers.Main) {
                    val group = Crypto.randomBytes(8).joinToString("") { "%02x".format(it) }
                    var allText = ""
                    withContext(Dispatchers.Default) {
                        pages.forEachIndexed { i, p ->
                            var b = ImageOps.warp(p.raw, p.quad)
                            b = ImageOps.filter(b, p.filter)
                            b = ImageOps.cover(b, p.cvv)
                            val text = runCatching { ocr(b)?.text }.getOrNull() ?: ""
                            allText += " " + text
                            val name = s.files.newName()
                            val size = s.files.write(name, ImageOps.jpeg(b))
                            s.db.attachments().insert(AttachmentEntity(
                                recordId = recordId.takeIf { it > 0 }, name = title.trim().ifBlank { "Scan" }, mime = "image/jpeg", fileName = name, kind = "scan",
                                side = p.side, pageIndex = i, groupId = group, ocrText = OcrFields.searchable(text),
                                expiry = if (i == 0) OcrFields.extract(text).firstOrNull { it.fieldKey == "expiry" }?.value else null, size = size, createdAt = System.currentTimeMillis(),
                            ))
                        }
                        OcrFields.searchable(allText).takeIf { it.isNotBlank() }?.let {
                            s.db.search().insert(SearchEntity("a:$group", "attachment", record?.type?.category?.name ?: "DOCUMENTS", title, it))
                        }
                    }
                    found = OcrFields.extract(allText)
                    saving = false
                    app.refreshAll()
                    snacks.show("Scan saved, encrypted")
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
    var drag by remember { mutableStateOf(-1) }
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
    var steady by remember { mutableStateOf(0) }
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
        if (first != null) item {
            ClayButton("Delete scan", Modifier.fillMaxWidth(), peach = true) {
                scope.launch(Dispatchers.Main) {
                    pages.forEach { (a, _) -> s.files.delete(a.fileName); s.db.attachments().delete(a) }
                    first.groupId?.let { s.db.search().remove("a:$it") }
                    snacks.show("Scan deleted"); nav.popBackStack()
                }
            }
        }
    }
}
