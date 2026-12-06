package com.emfitsolutions.gopreach.ui.screens.findlocation

import com.emfitsolutions.gopreach.ui.components.ActionKind
import com.emfitsolutions.gopreach.ui.components.ActionButton
import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.emfitsolutions.gopreach.domain.map.CoordinateCandidate
import com.emfitsolutions.gopreach.domain.map.CoordinateFormat
import com.emfitsolutions.gopreach.domain.map.CoordinateParser
import com.emfitsolutions.gopreach.domain.map.CoordinateSource
import com.emfitsolutions.gopreach.domain.map.UnresolvedReference
import com.emfitsolutions.gopreach.platform.AppPermission
import com.emfitsolutions.gopreach.platform.rememberPermissionRequester
import com.emfitsolutions.gopreach.ui.components.AlertDialog
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.emfitsolutions.gopreach.domain.map.NameParser
import kotlinx.serialization.json.put
import java.io.File

private const val TAG = "CoordinateImageCapture"

/** What reading one picture produced. [text] is everything the recognizer saw, shown only so the person can check it. */
private data class ImageReading(
    val candidates: List<CoordinateCandidate>,
    val readText: String,
    val name: String? = null,
    val aiNote: String? = null,
    /** A small copy of the picture, kept on the phone; sent to the AI reader only if the person asks for it. */
    val jpeg: ByteArray? = null,
    /** Location references that were recognised but could not be converted here (short Plus Code, short map link…). */
    val unresolved: List<UnresolvedReference> = emptyList(),
    val askingAi: Boolean = false,
)

/**
 * "Capture Coordinate" / "Choose Image" for Find Location. The picture is read on the phone (nothing is uploaded unless
 * the person taps "Ask the AI reader", which sends a small copy to the GoPreach server), the
 * coordinates found in the visible text and the GPS tags the camera stored in the photo are listed as SEPARATE kinds of
 * candidate, and the person picks one: it is only put into the search box (shown on the map, editable, saved or cancelled
 * there) and is never saved here. A picture with nothing usable says so; no coordinate is ever invented.
 */
@Composable
fun CoordinateImageCapture(
    onPicked: (CoordinateCandidate, String?) -> Unit,
    modifier: Modifier = Modifier,
    /** Draws the two choices; gets "open the camera" and "choose a picture" and whether a picture is being read. Defaults to the two buttons. */
    buttons: (@Composable (camera: () -> Unit, gallery: () -> Unit, busy: Boolean) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val api = org.koin.compose.koinInject<com.emfitsolutions.gopreach.data.remote.SyncApi>()
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    var permissionDenied by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf<ImageReading?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }

    fun process(uri: Uri) {
        busy = true; failure = null
        scope.launch {
            val result = withContext(Dispatchers.Default) { runCatching { readImage(context, uri) } }
            busy = false
            result.getOrNull()?.let { reading = it }
            result.onFailure { Log.e(TAG, "Could not read the picture", it); failure = "The picture could not be read. Try another one, or type the coordinates." }
        }
    }

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pendingUri
        if (ok && uri != null) process(uri)
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) process(uri) }

    fun launchCamera() {
        runCatching {
            val file = File(File(context.cacheDir, "camera").apply { mkdirs() }, "find_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            pendingUri = uri
            takePicture.launch(uri)
        }.onFailure { failure = "The camera could not be opened. Choose an existing picture instead, or type the coordinates." }
    }
    val requestCamera = rememberPermissionRequester { granted -> if (granted) launchCamera() else permissionDenied = true }

    val openCamera: () -> Unit = {
        if (!busy) {
            permissionDenied = false
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) launchCamera()
            else requestCamera.launch(AppPermission.CAMERA)
        }
    }
    val openGallery: () -> Unit = { if (!busy) pickImage.launch("image/*") }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (buttons != null) buttons(openCamera, openGallery, busy) else Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                enabled = !busy,
                modifier = Modifier.weight(1f),
                onClick = openCamera,
            ) {
                Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                Text("Capture Coordinate")
            }
            OutlinedButton(enabled = !busy, modifier = Modifier.weight(1f), onClick = openGallery) {
                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                Text("Choose Image")
            }
        }
        if (busy) Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Text("  Reading the picture on this phone…", style = MaterialTheme.typography.bodySmall)
        }
        if (permissionDenied) Text(
            "Camera permission was not given. Choose an existing picture instead, or type the coordinates.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
        )
        failure?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
    }

    reading?.let { r ->
        var readName by remember(r) { mutableStateOf(r.name.orEmpty().uppercase()) }
        AlertDialog(
            onDismissRequest = { reading = null },
            title = { Text(if (r.candidates.isEmpty()) "No coordinates found" else "Possible locations") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (r.candidates.isEmpty()) {
                        Text("No latitude and longitude could be read from this picture, and none is guessed. Try a clearer or closer picture, or type the coordinates yourself.")
                    } else {
                        Text(
                            if (r.candidates.size == 1) "Check this against the picture, then use it." else "More than one was found. Pick the right one.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    // The name found in the picture (never invented): kept only if the person uses a location, and editable here first.
                    r.aiNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    androidx.compose.material3.OutlinedTextField(
                        value = readName, onValueChange = { readName = it.uppercase() }, singleLine = true,
                        label = { Text(if (r.name == null) "Name (none found, optional)" else "Name read from the picture") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    r.candidates.forEach { c ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                CoordinateCandidateDetails(c)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { reading = null; onPicked(c, readName.trim().ifBlank { null }) }) { Text(if (c.needsConfirmation) "Confirm and use" else "Use this") }
                                    TextButton(onClick = {
                                        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                                            .setPrimaryClip(ClipData.newPlainText("Coordinates", "%.6f, %.6f".format(c.lat, c.lng)))
                                    }) { Text("Copy") }
                                }
                            }
                        }
                    }
                    r.unresolved.forEach { u ->
                        Text("Found “${u.text}” (${u.format.label}): ${u.reason}.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (r.jpeg != null) {
                        // Only with the person's say-so: the picture leaves the phone for the GoPreach server.
                        OutlinedButton(enabled = !r.askingAi, modifier = Modifier.fillMaxWidth(), onClick = {
                            reading = r.copy(askingAi = true)
                            scope.launch { reading = askAiReader(r, api).copy(askingAi = false) }
                        }) { Text(if (r.askingAi) "Asking the AI reader…" else "Ask the AI reader (sends this picture to GoPreach)") }
                    }
                    ActionButton(ActionKind.Cancel, onClick = { reading = null }, label = "Cancel", modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {},
        )
    }
}

/** Reads the text in the picture and the photo's own GPS tags. Heavy: call off the main thread. */
private fun readImage(context: Context, uri: Uri): ImageReading {
    val bitmap = decodeScaled(context, uri, 2048) ?: error("not an image")
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    val text = try {
        Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0))).text
    } finally {
        recognizer.close()
    }
    val parsed = CoordinateParser.read(text)
    val fromText = parsed.candidates
    val gps = runCatching {
        context.contentResolver.openInputStream(uri)?.use { ExifInterface(it).latLong }
    }.getOrNull()?.let { (lat, lng) ->
        if (lat == 0.0 && lng == 0.0) null
        else CoordinateCandidate(lat, lng, CoordinateFormat.PHOTO_GPS, CoordinateSource.PHOTO_GPS_METADATA, "GPS tags in the photo file")
    }
    val ratio = minOf(1f, 1280f / maxOf(bitmap.width, bitmap.height))
    val small = Bitmap.createScaledBitmap(bitmap, (bitmap.width * ratio).toInt().coerceAtLeast(1), (bitmap.height * ratio).toInt().coerceAtLeast(1), true)
    val jpeg = java.io.ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
    return ImageReading(listOfNotNull(gps) + fromText, text, name = NameParser.find(text), jpeg = jpeg, unresolved = parsed.unresolved)
}

/** Sends the picture to the server's AI reader. Failure never loses the text reader's result: the name is simply left for the person to type. */
private suspend fun askAiReader(r: ImageReading, api: com.emfitsolutions.gopreach.data.remote.SyncApi): ImageReading {
    val bytes = r.jpeg ?: return r
    return try {
        val reply = api.postJson("/v1/vision/read-place", kotlinx.serialization.json.buildJsonObject { put("imageBase64", android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)) })
        if (reply.status != 200) return r.copy(jpeg = null, aiNote = "The AI reader could not read this picture.")
        fun prim(k: String) = (reply.body?.get(k) as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it !is kotlinx.serialization.json.JsonNull }?.content
        val la = prim("lat")?.toDoubleOrNull(); val lo = prim("lng")?.toDoubleOrNull()
        val ai = if (la != null && lo != null && r.candidates.none { kotlin.math.abs(it.lat - la) < 0.0001 && kotlin.math.abs(it.lng - lo) < 0.0001 })
            CoordinateCandidate(la, lo, CoordinateFormat.DECIMAL, CoordinateSource.VISIBLE_TEXT, "read by the AI reader") else null
        r.copy(candidates = r.candidates + listOfNotNull(ai), name = prim("name")?.trim()?.takeIf { it.isNotEmpty() } ?: r.name, jpeg = null)
    } catch (e: kotlin.coroutines.cancellation.CancellationException) { throw e
    } catch (e: Exception) { r.copy(jpeg = null, aiNote = "The AI reader could not be reached. Check the connection, or type the name.") }
}

/**
 * One reading, for the person to check against the picture: where it came from and in what form, the WGS 84 coordinates,
 * how far off they can be, the system it was written in, what was read, and why it needs a look (never hidden).
 */
@Composable
internal fun CoordinateCandidateDetails(c: CoordinateCandidate, showSource: Boolean = true) {
    Text(
        when {
            c.source == CoordinateSource.PHOTO_GPS_METADATA -> "From the photo's GPS data (where it was taken)"
            showSource -> "Read from text in the picture (${c.format.label})"
            else -> c.format.label
        },
        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
    )
    Text("%.6f, %.6f".format(c.lat, c.lng), style = MaterialTheme.typography.titleMedium)
    val extra = listOfNotNull(
        c.uncertaintyMeters?.let { "± ${formatMeters(it)}" },
        c.datum.takeIf { it != "WGS 84" }?.let { "written in $it" },
    )
    if (extra.isNotEmpty()) Text(extra.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (c.source == CoordinateSource.VISIBLE_TEXT) Text("Read as: ${c.matchedText}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    c.notes.forEach {
        Text("⚠ $it", style = MaterialTheme.typography.bodySmall, color = if (c.needsConfirmation) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun formatMeters(m: Double): String = when {
    m < 1 -> "under 1 m"
    m < 1000 -> "${kotlin.math.round(m).toInt()} m"
    else -> "%.1f km".format(m / 1000)
}

private fun decodeScaled(context: Context, uri: Uri, maxDimension: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= maxDimension || bounds.outHeight / (sample * 2) >= maxDimension) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val raw = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
    // Honour the camera's rotation so the text is upright for the recognizer.
    val rotation = runCatching {
        context.contentResolver.openInputStream(uri)?.use {
            when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }
    }.getOrNull() ?: 0f
    if (rotation == 0f) return raw
    return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, android.graphics.Matrix().apply { postRotate(rotation) }, true)
}
