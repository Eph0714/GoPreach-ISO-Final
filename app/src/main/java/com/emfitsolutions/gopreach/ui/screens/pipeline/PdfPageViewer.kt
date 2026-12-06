package com.emfitsolutions.gopreach.ui.screens.pipeline

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FitScreen
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.WidthFull
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.emfitsolutions.gopreach.data.report.PdfLink
import com.emfitsolutions.gopreach.data.report.PdfLinks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private enum class PdfFit { WIDTH, PAGE, FREE }

private class RenderedPage(val index: Int, val bitmap: Bitmap, val widthPt: Float, val heightPt: Float)

/**
 * The real PDF, one page at a time: pinch or − / + to zoom, Fit to Width (the start), Fit to Page, Reset, and page
 * navigation. Tapping a link (a householder's coordinates) opens it in Google Maps. Zooming only changes the view: the
 * file that is printed, saved or shared stays exactly as it was made.
 */
@Composable
fun PdfPageViewer(file: File, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val renderer = remember(file) { runCatching { PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)) }.getOrNull() }
    DisposableEffect(renderer) { onDispose { runCatching { renderer?.close() } } }
    if (renderer == null) {
        Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Text("The preview could not be shown. The file can still be printed, saved or shared.", modifier = Modifier.padding(24.dp)) }
        return
    }
    val links: List<PdfLink> = remember(file) { runCatching { PdfLinks.read(file.readBytes()) }.getOrDefault(emptyList()) }
    val lock = remember(renderer) { Mutex() }
    val count = renderer.pageCount
    var index by remember(file) { mutableIntStateOf(0) }
    var fit by remember(file) { mutableStateOf(PdfFit.WIDTH) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    // Screen pixels per PDF point, and where the page's top-left corner is in the view.
    var scale by remember(file) { mutableFloatStateOf(0f) }
    var offset by remember(file) { mutableStateOf(Offset.Zero) }
    val vw = viewport.width.toFloat()
    val vh = viewport.height.toFloat()
    val pad = with(density) { 8.dp.toPx() }

    val page by produceState<RenderedPage?>(null, renderer, index, viewport.width) {
        if (viewport.width == 0) return@produceState
        value = withContext(Dispatchers.IO) {
            lock.withLock {
                runCatching {
                    renderer.openPage(index).use { p ->
                        // Sharp when zoomed in a few times; one page in memory at a time.
                        val w = (viewport.width * 2.5f).roundToInt().coerceIn(1200, 3300)
                        val bmp = Bitmap.createBitmap(w, (w.toFloat() * p.height / p.width).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(android.graphics.Color.WHITE)
                        p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        RenderedPage(index, bmp, p.width.toFloat(), p.height.toFloat())
                    }
                }.getOrNull()
            }
        }
    }
    val current = page
    val pw = current?.widthPt ?: 1f
    val ph = current?.heightPt ?: 1f
    val fitWidth = (vw - pad * 2) / pw
    val fitPage = min((vw - pad * 2) / pw, (vh - pad * 2) / ph)
    val minScale = fitPage * 0.5f
    val maxScale = fitPage * 12f

    /** Keeps the page in view: centred when smaller than the view, otherwise no gap at an edge. */
    fun clamp(o: Offset, s: Float): Offset {
        val cw = pw * s
        val ch = ph * s
        val x = if (cw + pad * 2 <= vw) (vw - cw) / 2 else o.x.coerceIn(vw - cw - pad, pad)
        val y = if (ch + pad * 2 <= vh) (vh - ch) / 2 else o.y.coerceIn(vh - ch - pad, pad)
        return Offset(x, y)
    }
    fun apply(f: PdfFit) {
        if (current == null || vw <= 0f) return
        val s = if (f == PdfFit.PAGE) fitPage else fitWidth
        scale = s
        offset = clamp(Offset((vw - pw * s) / 2, pad), s)
        fit = f
    }
    fun zoomBy(k: Float, centre: Offset = Offset(vw / 2, vh / 2)) {
        if (current == null || scale <= 0f) return
        val s = (scale * k).coerceIn(minScale, maxScale)
        offset = clamp(centre + (offset - centre) * (s / scale), s)
        scale = s
        fit = PdfFit.FREE
    }
    // A new page or a new view size: back to the chosen fit (Fit to Width at the start).
    LaunchedEffect(current, viewport) { apply(if (fit == PdfFit.FREE) PdfFit.WIDTH else fit) }

    Column(modifier.fillMaxWidth()) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color(0xFFE0E0E0))
                .clipToBounds()
                .onSizeChanged { viewport = it }
                .pointerInput(current, viewport) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        if (scale <= 0f) return@detectTransformGestures
                        val s = (scale * zoom).coerceIn(minScale, maxScale)
                        offset = clamp(centroid + (offset - centroid) * (s / scale) + pan, s)
                        scale = s
                        if (zoom != 1f) fit = PdfFit.FREE
                    }
                }
                .pointerInput(current, links) {
                    detectTapGestures(
                        onDoubleTap = { at -> if (fit == PdfFit.WIDTH) zoomBy(2f, at) else apply(PdfFit.WIDTH) },
                        onTap = { at ->
                            val p = current ?: return@detectTapGestures
                            val x = (at.x - offset.x) / scale
                            val y = (at.y - offset.y) / scale
                            links.firstOrNull { it.page == p.index && it.contains(x, y) }?.let { link ->
                                try {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                } catch (_: ActivityNotFoundException) {
                                }
                            }
                        },
                    )
                },
        ) {
            if (current == null || scale <= 0f) {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            } else {
                Image(
                    current.bitmap.asImageBitmap(),
                    contentDescription = "Page ${current.index + 1} of $count",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier
                        .wrapContentSize(Alignment.TopStart, unbounded = true)
                        .offset { IntOffset(offset.x.roundToInt(), offset.y.roundToInt()) }
                        .requiredSize(with(density) { (pw * scale).toDp() }, with(density) { (ph * scale).toDp() })
                        .background(Color.White),
                )
            }
        }
        ViewerBar(
            index = index, count = count,
            onPage = { if (it in 0 until count) index = it },
            onZoomOut = { zoomBy(1f / 1.25f) }, onZoomIn = { zoomBy(1.25f) },
            fit = fit, onFit = { apply(it) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ViewerBar(
    index: Int,
    count: Int,
    onPage: (Int) -> Unit,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    fit: PdfFit,
    onFit: (PdfFit) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(tonalElevation = 3.dp, shadowElevation = 3.dp, modifier = modifier.fillMaxWidth().navigationBarsPadding()) {
        FlowRow(
            horizontalArrangement = Arrangement.Center,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        ) {
            IconButton(onClick = { onPage(index - 1) }, enabled = index > 0) { Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous page") }
            Text(
                "Page ${index + 1} of $count",
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.CenterVertically).padding(horizontal = 2.dp),
            )
            IconButton(onClick = { onPage(index + 1) }, enabled = index < count - 1) { Icon(Icons.Rounded.ChevronRight, contentDescription = "Next page") }
            IconButton(onClick = onZoomOut) { Icon(Icons.Rounded.ZoomOut, contentDescription = "Zoom out") }
            IconButton(onClick = onZoomIn) { Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom in") }
            IconToggleButton(checked = fit == PdfFit.WIDTH, onCheckedChange = { onFit(PdfFit.WIDTH) }) { Icon(Icons.Rounded.WidthFull, contentDescription = "Fit to width") }
            IconToggleButton(checked = fit == PdfFit.PAGE, onCheckedChange = { onFit(PdfFit.PAGE) }) { Icon(Icons.Rounded.FitScreen, contentDescription = "Fit to page") }
            IconButton(onClick = { onFit(PdfFit.WIDTH) }) { Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset zoom") }
        }
    }
}
