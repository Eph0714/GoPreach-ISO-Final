package com.emfitsolutions.gopreach.ui.screens.findlocation

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Assignment
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.PersonAddAlt
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.SatelliteAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.emfitsolutions.gopreach.data.model.PipelineStage
import com.emfitsolutions.gopreach.data.model.RecordStatus
import com.emfitsolutions.gopreach.data.model.SavedLocation
import com.emfitsolutions.gopreach.platform.AppPermission
import com.emfitsolutions.gopreach.platform.rememberPermissionRequester
import com.emfitsolutions.gopreach.ui.components.ActionButton
import com.emfitsolutions.gopreach.ui.components.ActionKind
import com.emfitsolutions.gopreach.ui.components.AlertDialog
import com.emfitsolutions.gopreach.ui.components.CoordinatesValue
import com.emfitsolutions.gopreach.ui.components.copyCoordinates
import com.emfitsolutions.gopreach.ui.components.formatRecordTimestamp
import com.emfitsolutions.gopreach.ui.components.rememberActionToast
import com.emfitsolutions.gopreach.ui.screens.coordinate.AddressLookup
import com.emfitsolutions.gopreach.ui.screens.coordinate.CapturedCoordinate
import com.emfitsolutions.gopreach.ui.screens.coordinate.CoordinateCaptureState
import com.emfitsolutions.gopreach.ui.screens.coordinate.CoordinateCaptureViewModel
import com.emfitsolutions.gopreach.ui.screens.coordinate.CoordinateSource
import com.emfitsolutions.gopreach.ui.screens.coordinate.GpsQuality
import com.emfitsolutions.gopreach.ui.screens.coordinate.MESSAGE_PERMISSION_DENIED
import com.emfitsolutions.gopreach.ui.screens.coordinate.MESSAGE_SERVICE_OFF
import com.emfitsolutions.gopreach.ui.screens.coordinate.formatAccuracy
import com.emfitsolutions.gopreach.ui.screens.coordinate.gpsQualityOf
import com.emfitsolutions.gopreach.ui.screens.pipeline.PipelinePersonDialog
import com.emfitsolutions.gopreach.ui.screens.pipeline.PipelineViewModel
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

// The Ministry Coordinates Tracker's capture palette, kept in GoPreach's own theme (cards, type and shapes come from MaterialTheme).
private val GpsBlue = Color(0xFF1E6FD9)
private val Ok = Color(0xFF1E8449)
private val Warn = Color(0xFFA86400)
private val Danger = Color(0xFFC62828)
private val Lavender = Color(0xFF6B55A3)
private val Gold = Color(0xFFF5C542)
private val OnGold = Color(0xFF2A1F00)
private val CameraBrown = Color(0xFFA86400)
private val GalleryIndigo = Color(0xFF4F4A8C)
private val KeyboardGreen = Color(0xFF2E7D32)
private val CopySlate = Color(0xFF475569)
private val EditBlue = Color(0xFF2563EB)
private val DeleteRed = Color(0xFFDC2626)
private val ReturnVisitGreen = Color(0xFF2E7D32)
private val BibleStudyBlue = Color(0xFF1565C0)
private val EaseOutCubic = CubicBezierEasing(0.33f, 1f, 0.68f, 1f)

/** The palette colour, lifted for a dark surface so it keeps its contrast there. */
@Composable
private fun Color.onTheme(): Color = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) lerp(this, Color.White, 0.35f) else this

/**
 * Capture Coordinate: the Coordinate tab of the Main Form, and the Find Location screen (the same content under its own top bar).
 *
 * It opens on four choices, as in the Ministry Coordinates Tracker: Capture Coordinate (camera), Choose Image (gallery), Capture GPS
 * Location (one fix where you are; no background tracking) and Input GPS Manually (coordinates or an address). The place found then
 * shows on its own card: latitude, longitude, GPS accuracy and status, capture time and Province / Municipality / Barangay, with three
 * actions (Add to Householder Record, Save Location, Use Location Only); Copy, Explore, Navigate and attaching it to an existing record
 * are in its menu, and its close button goes back to the four choices. Saved Locations (search, use, edit, delete) open from a link.
 *
 * Every enrolment and saved location goes through the same view models and permission rules as before ([FindLocationEnrollmentAccess]);
 * the Householder form opens filled in, and cancelling it keeps the coordinate here.
 */
@Composable
fun CoordinateCaptureContent(
    currentPersonId: String,
    enrollmentAccess: FindLocationEnrollmentAccess,
    onLookAround: (lat: Double, lng: Double) -> Unit,
    onOpenRecord: (stage: PipelineStage, personId: String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: FindLocationViewModel = koinViewModel(),
    pipelineViewModel: PipelineViewModel = koinViewModel(),
    captureViewModel: CoordinateCaptureViewModel = koinViewModel(),
) {
    val context = LocalContext.current
    val showToast = rememberActionToast()
    val state by captureViewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { pipelineViewModel.errorEvents.collect { showToast(it) } }
    // The permission and the phone's Location setting are read again whenever the screen comes back (e.g. from the system settings).
    LifecycleResumeEffect(Unit) {
        captureViewModel.refreshReadiness()
        onPauseOrDispose { }
    }
    val permissionRequester = rememberPermissionRequester { granted -> captureViewModel.onPermissionResult(granted) }
    fun startCapture() {
        if (captureViewModel.hasLocationPermission()) captureViewModel.capture() else permissionRequester.launch(AppPermission.LOCATION)
    }

    var enrollRequest by remember { mutableStateOf<EnrollRequest?>(null) }
    var pendingSuperAdminStage by remember { mutableStateOf<PipelineStage?>(null) }
    var showManualInput by remember { mutableStateOf(false) }
    var showAddTo by remember { mutableStateOf(false) }
    var showSaved by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var showAssignDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SavedLocation?>(null) }
    var pendingDelete by remember { mutableStateOf<SavedLocation?>(null) }

    val availabilityFlow = remember(currentPersonId, enrollmentAccess.congregationId, enrollmentAccess.isSuperAdmin) {
        viewModel.savedLocationAvailability(currentPersonId, enrollmentAccess.congregationId.takeUnless { enrollmentAccess.isSuperAdmin })
    }
    val availability by availabilityFlow.collectAsStateWithLifecycle(initialValue = SavedLocationAvailability(emptyList(), emptyList()))
    val location = state.location
    val stages = if (!enrollmentAccess.canEnroll) emptyList() else PipelineStage.ministry.flatMap { s ->
        if (s == PipelineStage.SEARCHING && enrollmentAccess.canEncodeUnassigned) listOf(s, PipelineStage.UNASSIGNED_HH) else listOf(s)
    }

    fun enroll(stage: PipelineStage) {
        val l = location ?: return
        if (enrollmentAccess.isSuperAdmin) pendingSuperAdminStage = stage
        else enrollRequest = EnrollRequest(stage, l.lat, l.lng, enrollmentAccess.congregationId, l.label.takeIf { l.source == CoordinateSource.PHOTO })
    }

    // The four choices, or the place found: each keeps its own content while it fades, so nothing flickers.
    AnimatedContent(
        targetState = location,
        contentKey = { it != null },
        transitionSpec = { fadeIn(tween(220, easing = EaseOutCubic)) togetherWith fadeOut(tween(160)) },
        modifier = modifier,
        label = "coordinate",
    ) { shown ->
        if (shown == null) {
            CaptureChoices(
                state = state,
                savedCount = availability.available.size + availability.used.size,
                onCaptureGps = ::startCapture,
                onPhoto = { lat, lng, name -> captureViewModel.select(lat, lng, CoordinateSource.PHOTO, name) },
                onManual = { showManualInput = true },
                onSaved = { showSaved = true },
                onOpenLocationSettings = { openLocationSettings(context) },
                onOpenAppSettings = { openAppSettings(context) },
            )
        } else {
            val matchFlow = remember(shown.lat, shown.lng, enrollmentAccess.congregationId, enrollmentAccess.isSuperAdmin) {
                viewModel.recordAt(shown.lat, shown.lng, if (enrollmentAccess.isSuperAdmin) null else enrollmentAccess.congregationId)
            }
            val enrolledTo by matchFlow.collectAsStateWithLifecycle(initialValue = null)
            val savedMatch = (availability.available + availability.used).firstOrNull { it.lat == shown.lat && it.lng == shown.lng }
            CapturedLocationCard(
                location = shown,
                state = state,
                savedRemarks = savedMatch?.remarks,
                enrolledTo = enrolledTo?.let { rec -> EnrolledInfo(rec.name, rec.pipelineStage, rec.pipelineStage != PipelineStage.BIBLE_STUDY || rec.publisherPersonId == currentPersonId) },
                onOpenEnrolled = { enrolledTo?.let { onOpenRecord(it.pipelineStage, it.id) } },
                canAdd = stages.isNotEmpty(),
                canAttachToRecord = enrollmentAccess.isPublisher,
                onAdd = { showAddTo = true },
                onSave = { showSaveDialog = true },
                onUseOnly = {
                    captureViewModel.useOnly()
                    showToast("Using this location — not saved.")
                },
                onAttach = { showAssignDialog = true },
                onCopy = { copyCoordinates(context, shown.lat, shown.lng) },
                onLookAround = { onLookAround(shown.lat, shown.lng) },
                onNavigate = { openDirections(context, shown.lat, shown.lng) },
                onClose = captureViewModel::clear,
            )
        }
    }

    if (showManualInput) {
        ManualInputDialog(
            geocode = viewModel::geocode,
            onFound = { lat, lng ->
                captureViewModel.select(lat, lng, CoordinateSource.SEARCH)
                showManualInput = false
            },
            onDismiss = { showManualInput = false },
        )
    }

    if (showAddTo && location != null) {
        AddToDialog(
            stages = stages,
            onPick = { stage -> showAddTo = false; enroll(stage) },
            onDismiss = { showAddTo = false },
        )
    }

    if (showSaved) {
        SavedLocationsDialog(
            available = availability.available,
            used = availability.used,
            onUse = { saved ->
                captureViewModel.select(saved.lat, saved.lng, CoordinateSource.SAVED, saved.remarks)
                showSaved = false
            },
            onEdit = { editing = it },
            onDelete = { pendingDelete = it },
            onDismiss = { showSaved = false },
        )
    }

    if (showSaveDialog && location != null) {
        SaveLocationDialog(
            lat = location.lat,
            lng = location.lng,
            title = "Save Location",
            onSave = { remarks ->
                viewModel.saveLocation(currentPersonId, location.lat, location.lng, remarks)
                captureViewModel.markSaved(remarks)
                showToast("Location saved.")
                showSaveDialog = false
            },
            onCancel = { showSaveDialog = false },
        )
    }

    editing?.let { saved ->
        SaveLocationDialog(
            lat = saved.lat,
            lng = saved.lng,
            title = "Edit Saved Location",
            initialRemarks = saved.remarks,
            onSave = { remarks ->
                viewModel.updateSavedLocation(saved, remarks)
                if (location != null && location.lat == saved.lat && location.lng == saved.lng) captureViewModel.markSaved(remarks)
                showToast("Saved location updated.")
                editing = null
            },
            onCancel = { editing = null },
        )
    }

    if (showAssignDialog && location != null) {
        AssignToRecordDialog(
            currentPersonId = currentPersonId,
            lat = location.lat,
            lng = location.lng,
            onAssigned = { person ->
                viewModel.assignToRecord(person, location.lat, location.lng, currentPersonId)
                showToast("Location assigned to \"${person.name}\".")
                showAssignDialog = false
            },
            onDismiss = { showAssignDialog = false },
            viewModel = viewModel,
        )
    }

    // The Super Admin has no congregation of their own, so chooses one first.
    val superAdminStage = pendingSuperAdminStage
    if (superAdminStage != null && location != null) {
        val congregations by pipelineViewModel.congregations.collectAsStateWithLifecycle()
        SelectCongregationDialog(
            congregations = congregations.filter { it.status == RecordStatus.ACTIVE }.sortedBy { it.name },
            onSelected = { congregation ->
                enrollRequest = EnrollRequest(superAdminStage, location.lat, location.lng, congregation.id, location.label.takeIf { location.source == CoordinateSource.PHOTO })
                pendingSuperAdminStage = null
            },
            onDismiss = { pendingSuperAdminStage = null },
        )
    }

    // The existing Householder form, opened with the coordinate, its accuracy and its Province / Municipality / Barangay filled in.
    // Nothing is written until the form itself is saved; cancelling it leaves the coordinate on this screen.
    val request = enrollRequest
    if (request != null) {
        val congregationId = request.congregationId.orEmpty()
        val publishersFlow = remember(congregationId, enrollmentAccess.groupId) {
            pipelineViewModel.assignablePublishersFor(congregationId, enrollmentAccess.groupId)
        }
        val publishers by publishersFlow.collectAsStateWithLifecycle(initialValue = emptyList())
        val sameSpot = location != null && location.lat == request.lat && location.lng == request.lng
        PipelinePersonDialog(
            existingPerson = null,
            // A Publisher owns what they enroll; anyone else picks a publisher in ASSIGN PUBLISHER. An Unassigned House Holder has none yet.
            publisherPersonId = if (enrollmentAccess.isPublisher && request.stage != PipelineStage.UNASSIGNED_HH) currentPersonId else "",
            congregationId = congregationId,
            currentPersonId = currentPersonId,
            stage = request.stage,
            onSave = {
                pipelineViewModel.saveEnrolledRecord(it, currentPersonId)
                showToast("${request.stage.assignLabel()} record added.")
            },
            onDismiss = { enrollRequest = null },
            viewModel = pipelineViewModel,
            initialCoordinates = CoordinatesValue(request.lat, request.lng, location?.accuracyMeters.takeIf { sameSpot }),
            initialName = request.name,
            initialAddress = state.address.takeIf { sameSpot },
            onUseExisting = { existing -> onOpenRecord(existing.pipelineStage, existing.id) },
            assignablePublishers = if (enrollmentAccess.isPublisher || request.stage == PipelineStage.UNASSIGNED_HH) null else publishers,
        )
    }

    pendingDelete?.let { toDelete ->
        AlertDialog(
            properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = true),
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete Saved Location?") },
            text = { Text("This removes \"${toDelete.remarks.ifBlank { "this location" }}\" from your saved locations.") },
            confirmButton = {
                ActionButton(ActionKind.Delete, onClick = {
                    viewModel.deleteSavedLocation(toDelete.id)
                    showToast("Saved location deleted.")
                    pendingDelete = null
                }, label = "Delete")
            },
            dismissButton = { ActionButton(ActionKind.Cancel, onClick = { pendingDelete = null }, label = "Cancel") },
        )
    }
}

private data class EnrolledInfo(val name: String, val stage: PipelineStage, val canLog: Boolean)

// ---- The four choices ----------------------------------------------------------------------------------------------------------------

@Composable
private fun CaptureChoices(
    state: CoordinateCaptureState,
    savedCount: Int,
    onCaptureGps: () -> Unit,
    onPhoto: (lat: Double, lng: Double, name: String?) -> Unit,
    onManual: () -> Unit,
    onSaved: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onOpenAppSettings: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(
            Modifier.size(96.dp).border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(26.dp))
                .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(26.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.SatelliteAlt, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(54.dp))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Capture Coordinate", fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(4.dp))
            Text("Capture a householder location", fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }

        // Capture Coordinate / Choose Image read the coordinates in a picture (or its GPS tags); the picture is read on the phone first.
        CoordinateImageCapture(
            onPicked = { c, readName -> onPhoto(c.lat, c.lng, readName) },
            modifier = Modifier.fillMaxWidth(),
            buttons = { camera, gallery, reading ->
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ChoiceCard(Icons.Rounded.CameraAlt, CameraBrown, "Capture Coordinate", "Camera", Modifier.weight(1f), busy = reading, onClick = camera)
                        ChoiceCard(Icons.Rounded.PhotoLibrary, GalleryIndigo, "Choose Image", "Gallery", Modifier.weight(1f), busy = reading, onClick = gallery)
                    }
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ChoiceCard(
                            Icons.Rounded.MyLocation, GpsBlue, "Capture GPS Location",
                            if (state.capturing) "Waiting for GPS signal…" else "Where you are now",
                            Modifier.weight(1f), busy = state.capturing, pulse = state.capturing, onClick = onCaptureGps,
                        )
                        ChoiceCard(Icons.Rounded.Keyboard, KeyboardGreen, "Input GPS Manually", "Type or paste", Modifier.weight(1f), onClick = onManual)
                    }
                }
            },
        )

        state.message?.let { message ->
            Surface(shape = RoundedCornerShape(14.dp), color = Danger.copy(alpha = 0.08f), border = BorderStroke(1.dp, Danger.copy(alpha = 0.35f)), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(message, fontSize = 13.sp, color = Danger.onTheme())
                    when (message) {
                        MESSAGE_SERVICE_OFF -> TextButton(onClick = onOpenLocationSettings) {
                            Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Turn On Location")
                        }
                        MESSAGE_PERMISSION_DENIED -> TextButton(onClick = onOpenAppSettings) {
                            Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Open App Settings")
                        }
                        else -> {}
                    }
                }
            }
        }

        if (savedCount > 0) {
            TextButton(onClick = onSaved) {
                Icon(Icons.Rounded.Bookmarks, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Saved Locations ($savedCount)", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** One of the four choices: a soft round icon, a title and a short hint. While it works, a spinner takes the icon's place. */
@Composable
private fun ChoiceCard(
    icon: ImageVector,
    color: Color,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    busy: Boolean = false,
    pulse: Boolean = false,
    onClick: () -> Unit,
) {
    val tint = color.onTheme()
    Surface(
        onClick = onClick,
        enabled = !busy,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 1.dp,
        modifier = modifier.fillMaxHeight(),
    ) {
        Column(
            Modifier.padding(horizontal = 10.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(64.dp), contentAlignment = Alignment.Center) {
                if (pulse) {
                    val t = rememberInfiniteTransition(label = "pulse")
                    val scale by t.animateFloat(1f, 1.3f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "scale")
                    val alpha by t.animateFloat(0.3f, 0f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "alpha")
                    Box(Modifier.size(64.dp).scale(scale).graphicsLayer { this.alpha = alpha }.background(tint, CircleShape))
                }
                Box(Modifier.size(64.dp).background(tint.copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
                    if (busy) CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp, color = tint)
                    else Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(30.dp))
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(title, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = 19.sp, maxLines = 2)
            Spacer(Modifier.height(4.dp))
            Text(subtitle, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 2)
        }
    }
}

/** Input GPS Manually: "lat, lng" as typed or pasted, or an address to look up. */
@Composable
private fun ManualInputDialog(
    geocode: suspend (String) -> com.emfitsolutions.gopreach.data.location.LatLng?,
    onFound: (lat: Double, lng: Double) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var searching by remember { mutableStateOf(false) }
    // Readings of the text that need a look first (a corrected character, a guessed order, two possible hemispheres…).
    var choices by remember { mutableStateOf<List<com.emfitsolutions.gopreach.domain.map.CoordinateCandidate>>(emptyList()) }

    fun submit() {
        val query = text.trim()
        if (query.isBlank()) { error = "Enter coordinates or an address."; return }
        if (searching) return
        // "lat, lng" first; only text that is not a coordinate pair is looked up as an address.
        val parts = query.split(",").map { it.trim() }
        val lat = parts.getOrNull(0)?.toDoubleOrNull()
        val lng = parts.getOrNull(1)?.toDoubleOrNull()
        if (parts.size == 2 && lat != null && lng != null) {
            error = when {
                lat < -90.0 || lat > 90.0 -> "Latitude must be between -90 and 90."
                lng < -180.0 || lng > 180.0 -> "Longitude must be between -180 and 180."
                else -> null
            }
            if (error == null) onFound(lat, lng)
            return
        }
        // Every other written form: DMS, UTM, MGRS / USNG, PRS92, Plus Codes, geo: and map links… read on the phone.
        val reading = com.emfitsolutions.gopreach.domain.map.CoordinateParser.read(query)
        val sure = reading.candidates.singleOrNull()?.takeIf { !it.needsConfirmation }
        if (sure != null) { onFound(sure.lat, sure.lng); return }
        if (reading.candidates.isNotEmpty()) { choices = reading.candidates; return }
        reading.unresolved.firstOrNull()?.let { error = it.reason; return }
        searching = true
        scope.launch {
            val found = runCatching { geocode(query) }.getOrNull()
            searching = false
            if (found != null) onFound(found.lat, found.lng)
            else error = "No location found for \"$query\". Check the spelling or your connection, or enter GPS coordinates instead."
        }
    }

    AlertDialog(
        properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = true),
        onDismissRequest = onDismiss,
        title = { Text("Input GPS Manually") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it; error = null; choices = emptyList() },
                    label = { Text("Coordinates or Address") },
                    placeholder = { Text("e.g. 16.5197, 121.1810") },
                    singleLine = true,
                    enabled = !searching,
                    isError = error != null,
                    supportingText = { Text(error ?: "Latitude, longitude (also DMS, UTM, MGRS, PRS92, Plus Code or a map link) — or a place name to look up.") },
                    trailingIcon = { if (searching) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp) },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { submit() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (choices.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (choices.size == 1) "Please check this reading before using it." else "This can be read in more than one way. Pick the right one.", style = MaterialTheme.typography.bodySmall)
                    choices.forEach { c ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                CoordinateCandidateDetails(c, showSource = false)
                                TextButton(onClick = { onFound(c.lat, c.lng) }) { Text("Confirm and use") }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = ::submit, enabled = !searching) {
                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Find")
            }
        },
        dismissButton = { ActionButton(ActionKind.Cancel, onClick = onDismiss, label = "Cancel") },
    )
}

// ---- The place found -----------------------------------------------------------------------------------------------------------------

@Composable
private fun CapturedLocationCard(
    location: CapturedCoordinate,
    state: CoordinateCaptureState,
    savedRemarks: String?,
    enrolledTo: EnrolledInfo?,
    onOpenEnrolled: () -> Unit,
    canAdd: Boolean,
    canAttachToRecord: Boolean,
    onAdd: () -> Unit,
    onSave: () -> Unit,
    onUseOnly: () -> Unit,
    onAttach: () -> Unit,
    onCopy: () -> Unit,
    onLookAround: () -> Unit,
    onNavigate: () -> Unit,
    onClose: () -> Unit,
) {
    val quality = gpsQualityOf(location.accuracyMeters)
    val qualityColor = when (quality) {
        GpsQuality.STRONG -> Ok
        GpsQuality.FAIR -> Warn
        GpsQuality.WEAK -> Danger
        GpsQuality.UNKNOWN -> CopySlate
    }.onTheme()
    val isSaved = savedRemarks != null
    val inUse = state.inUse && state.location == location
    var menuOpen by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier.fillMaxWidth().animateContentSize(tween(220, easing = EaseOutCubic)),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.padding(start = 18.dp, end = 8.dp, top = 10.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).background(GpsBlue.onTheme().copy(alpha = 0.14f), CircleShape), contentAlignment = Alignment.Center) {
                    Icon(if (location.source == CoordinateSource.GPS) Icons.Rounded.GpsFixed else Icons.Rounded.LocationOn, contentDescription = null, tint = GpsBlue.onTheme(), modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (location.source == CoordinateSource.GPS) "Captured Location" else location.source.label, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    // The saved remarks while it is saved, or the name read from a photo.
                    val subtitle = savedRemarks?.ifBlank { null } ?: location.label.takeIf { location.source == CoordinateSource.PHOTO }
                    Text(subtitle ?: formatRecordTimestamp(location.capturedAtMillis), fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "More actions") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Copy coordinates") }, leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) }, onClick = { menuOpen = false; onCopy() })
                        DropdownMenuItem(text = { Text("Explore on the map") }, leadingIcon = { Icon(Icons.Rounded.Explore, null) }, onClick = { menuOpen = false; onLookAround() })
                        DropdownMenuItem(text = { Text("Navigate") }, leadingIcon = { Icon(Icons.Rounded.Directions, null) }, onClick = { menuOpen = false; onNavigate() })
                        if (canAttachToRecord) DropdownMenuItem(text = { Text("Attach to an existing record") }, leadingIcon = { Icon(Icons.Rounded.Assignment, null) }, onClick = { menuOpen = false; onAttach() })
                    }
                }
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = "Close and capture another") }
            }

            Column(Modifier.padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    CoordinateValue("LATITUDE", "%.6f".format(location.lat), Modifier.weight(1f))
                    CoordinateValue("LONGITUDE", "%.6f".format(location.lng), Modifier.weight(1f))
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (location.source == CoordinateSource.GPS) StatusPill("${formatAccuracy(location.accuracyMeters)} · ${quality.label}", qualityColor, Icons.Rounded.GpsFixed)
                    when {
                        inUse && isSaved -> StatusPill("IN USE · SAVED", Ok.onTheme(), Icons.Rounded.Bookmarks)
                        inUse -> StatusPill("IN USE · NOT SAVED", Lavender.onTheme(), Icons.Rounded.NearMe)
                        isSaved -> StatusPill("SAVED", Ok.onTheme(), Icons.Rounded.Bookmarks)
                    }
                }
                if (location.source == CoordinateSource.GPS && quality == GpsQuality.WEAK) {
                    Text("Weak signal: the spot may be off by more than 30 m. Step into the open, close this card and capture again.", fontSize = 12.5.sp, color = Danger.onTheme())
                }

                AddressBox(state.takeIf { it.location == location })

                if (enrolledTo != null) {
                    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f), border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Already enrolled to '${enrolledTo.name}' (${enrolledTo.stage.assignLabel()}).", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                            Button(onClick = onOpenEnrolled, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text(if (enrolledTo.canLog) "Add Visit Log" else "View Record") }
                        }
                    }
                } else if (canAdd) {
                    Button(onClick = onAdd, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Rounded.PersonAddAlt, contentDescription = null, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                        Text("Add to Householder Record", fontWeight = FontWeight.Bold)
                    }
                }

                // Save Location / Use Location Only, side by side (stacked on a narrow screen); each goes once it is done.
                val showSave = !isSaved
                val showUse = !inUse
                if (showSave || showUse) BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val stacked = maxWidth < 330.dp
                    val padding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                    val save: @Composable (Modifier) -> Unit = { m ->
                        Button(
                            onClick = onSave, modifier = m.heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = OnGold), contentPadding = padding,
                        ) { Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Save Location", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                    }
                    val use: @Composable (Modifier) -> Unit = { m ->
                        OutlinedButton(onClick = onUseOnly, modifier = m.heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp), contentPadding = padding) {
                            Icon(Icons.Rounded.NearMe, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Use Location Only", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                    if (stacked || !(showSave && showUse)) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (showSave) save(Modifier.fillMaxWidth())
                        if (showUse) use(Modifier.fillMaxWidth())
                    } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        save(Modifier.weight(1f))
                        use(Modifier.weight(1f))
                    }
                }
                if (location.source == CoordinateSource.GPS) {
                    Text("GPS-detected position — not a verified address.", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun AddressBox(state: CoordinateCaptureState?) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val lookup = state?.lookup ?: AddressLookup.IDLE
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("ADDRESS", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                if (lookup == AddressLookup.LOOKING_UP) CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
            }
            when (lookup) {
                AddressLookup.LOOKING_UP -> Text("Looking up…", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                AddressLookup.OFFLINE -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Update, contentDescription = null, tint = Warn.onTheme(), modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Offline — looked up when you are back online. You can still pick it in the form.", fontSize = 12.5.sp, color = Warn.onTheme())
                }
                AddressLookup.NOT_FOUND -> Text("No address suggestion for this spot — you can pick it in the form.", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> {}
            }
            state?.address?.let { a ->
                InfoLine("Province") { AddressValue(a.province) }
                InfoLine("Municipality") { AddressValue(a.cityMunicipality) }
                InfoLine("Barangay") { AddressValue(a.barangay) }
            }
        }
    }
}

@Composable
private fun AddressValue(value: String?) {
    Text(
        value?.ifBlank { null } ?: "Not detected",
        fontSize = 13.5.sp,
        fontWeight = if (value.isNullOrBlank()) FontWeight.Normal else FontWeight.SemiBold,
        color = if (value.isNullOrBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.End,
    )
}

/** Add to Householder Record: which list the new record goes into (the existing form opens next, filled in). */
@Composable
private fun AddToDialog(stages: List<PipelineStage>, onPick: (PipelineStage) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        properties = DialogProperties(dismissOnClickOutside = true, dismissOnBackPress = true),
        onDismissRequest = onDismiss,
        title = { Text("Add this place to") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                stages.forEach { stage -> TileAction(stage.icon(), stage.addLabel(), stage.tone().onTheme(), Modifier.fillMaxWidth()) { onPick(stage) } }
            }
        },
        confirmButton = {},
        dismissButton = { ActionButton(ActionKind.Cancel, onClick = onDismiss, label = "Cancel") },
    )
}

// ---- Saved Locations -----------------------------------------------------------------------------------------------------------------

@Composable
private fun SavedLocationsDialog(
    available: List<SavedLocation>,
    used: List<SavedLocation>,
    onUse: (SavedLocation) -> Unit,
    onEdit: (SavedLocation) -> Unit,
    onDelete: (SavedLocation) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var showUsed by remember { mutableStateOf(false) }
    fun matches(s: SavedLocation): Boolean {
        val q = query.trim()
        return q.isBlank() || s.remarks.contains(q, ignoreCase = true) || "%.6f, %.6f".format(s.lat, s.lng).contains(q)
    }
    AlertDialog(
        properties = DialogProperties(dismissOnClickOutside = true, dismissOnBackPress = true),
        onDismissRequest = onDismiss,
        title = { Text("Saved Locations") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (available.size + used.size > 3) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search saved locations") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, contentDescription = "Clear search") } },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                val shown = available.filter(::matches)
                when {
                    available.isEmpty() && used.isEmpty() -> Text("Nothing saved yet.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    available.isEmpty() -> Text("Every saved location is already used by a record. Capture a new coordinate to save another.", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    shown.isEmpty() -> Text("No saved location matches \"${query.trim()}\".", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                shown.forEach { saved -> SavedRow(saved, used = false, onUse = { onUse(saved) }, onEdit = { onEdit(saved) }, onDelete = { onDelete(saved) }) }
                // A saved location a record now uses can still be looked at here, never offered for a new record.
                if (used.isNotEmpty()) {
                    TextButton(onClick = { showUsed = !showUsed }) {
                        Text(if (showUsed) "Hide used locations" else "Already used by a record (${used.size})")
                    }
                    if (showUsed) used.filter(::matches).forEach { saved -> SavedRow(saved, used = true, onUse = { onUse(saved) }, onEdit = { onEdit(saved) }, onDelete = { onDelete(saved) }) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { ActionButton(ActionKind.Cancel, onClick = onDismiss, label = "Close") },
    )
}

@Composable
private fun SavedRow(saved: SavedLocation, used: Boolean, onUse: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(saved.remarks.ifBlank { "Saved Location" }, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("%.6f, %.6f".format(saved.lat, saved.lng), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, style = TextStyle(fontFeatureSettings = "tnum"))
                Text((if (used) "Used · " else "") + "Saved " + formatRecordTimestamp(saved.createdAt), fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            RowIconAction(Icons.Rounded.NearMe, if (used) "View saved location" else "Use saved location", Lavender.onTheme(), onUse)
            if (!used) {
                RowIconAction(Icons.Rounded.Edit, "Edit remarks", EditBlue.onTheme(), onEdit)
                RowIconAction(Icons.Rounded.Delete, "Delete saved location", DeleteRed.onTheme(), onDelete)
            }
        }
    }
}

// ---- Small building blocks -----------------------------------------------------------------------------------------------------------

@Composable
private fun StatusPill(label: String, color: Color, icon: ImageVector? = null) {
    Surface(shape = RoundedCornerShape(50), color = color.copy(alpha = 0.16f), border = BorderStroke(1.dp, color.copy(alpha = 0.55f))) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(13.dp)); Spacer(Modifier.width(4.dp)) }
            Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
        }
    }
}

@Composable
private fun CoordinateValue(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.semantics(mergeDescendants = true) { contentDescription = "$label $value" }) {
        Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = TextStyle(fontSize = 21.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
    }
}

@Composable
private fun InfoLine(label: String, value: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(104.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { value() }
    }
}

/** An "Add to …" choice: the list's colour, its icon and its name. */
@Composable
private fun TileAction(icon: ImageVector, label: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick, shape = RoundedCornerShape(14.dp), color = color.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)), modifier = modifier.heightIn(min = 52.dp),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Text(label, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
        }
    }
}

@Composable
private fun RowIconAction(icon: ImageVector, description: String, color: Color, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
        Box(Modifier.size(32.dp).background(color.copy(alpha = 0.14f), RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = description, tint = color, modifier = Modifier.size(18.dp))
        }
    }
}

private fun PipelineStage.addLabel(): String = when (this) {
    PipelineStage.SEARCHING -> "Searching"
    PipelineStage.RETURN_VISIT -> "Return Visit"
    PipelineStage.BIBLE_STUDY -> "Bible Study"
    PipelineStage.UNASSIGNED_HH -> "Unassigned HH"
}

private fun PipelineStage.icon(): ImageVector = when (this) {
    PipelineStage.SEARCHING -> Icons.Rounded.PersonSearch
    PipelineStage.RETURN_VISIT -> Icons.Rounded.PersonAddAlt
    PipelineStage.BIBLE_STUDY -> Icons.Rounded.MenuBook
    PipelineStage.UNASSIGNED_HH -> Icons.Rounded.Groups
}

/** The colours the Ministry tab gives each list (Searching takes the theme colour there; here the GPS blue reads the same in both themes). */
private fun PipelineStage.tone(): Color = when (this) {
    PipelineStage.SEARCHING -> GpsBlue
    PipelineStage.RETURN_VISIT -> ReturnVisitGreen
    PipelineStage.BIBLE_STUDY -> BibleStudyBlue
    PipelineStage.UNASSIGNED_HH -> Lavender
}

private fun openLocationSettings(context: Context) {
    runCatching { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
}

private fun openAppSettings(context: Context) {
    runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) }
}
