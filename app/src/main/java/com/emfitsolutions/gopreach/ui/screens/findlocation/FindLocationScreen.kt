package com.emfitsolutions.gopreach.ui.screens.findlocation

import com.emfitsolutions.gopreach.ui.components.ActionButton
import com.emfitsolutions.gopreach.ui.components.ActionKind
import com.emfitsolutions.gopreach.ui.components.ActionIconButton
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DirectionsBike
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Assignment
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Save
import com.emfitsolutions.gopreach.ui.components.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.koin.compose.viewmodel.koinViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.emfitsolutions.gopreach.data.location.formatCoordinatesDms
import com.emfitsolutions.gopreach.data.model.Congregation
import com.emfitsolutions.gopreach.data.model.InterestedPerson
import com.emfitsolutions.gopreach.data.model.PipelineStage
import com.emfitsolutions.gopreach.data.model.RecordStatus
import com.emfitsolutions.gopreach.data.model.SavedLocation
import com.emfitsolutions.gopreach.ui.components.CoordinatesValue
import com.emfitsolutions.gopreach.ui.components.FormDialog
import com.emfitsolutions.gopreach.ui.screens.pipeline.PipelinePersonDialog
import com.emfitsolutions.gopreach.ui.screens.pipeline.PipelineViewModel
import com.emfitsolutions.gopreach.ui.components.RoundIconActionButton
import com.emfitsolutions.gopreach.ui.components.rememberActionToast
import com.emfitsolutions.gopreach.ui.components.requiredFieldsMessage
import kotlinx.coroutines.launch
import androidx.compose.ui.window.DialogProperties


/**
 * "Find Location" — a Publisher types in a destination's GPS coordinates by
 * hand, and picks a travel mode (walking, car, bicycle, or public transit) to
 * jump straight into Google Maps' own turn-by-turn navigation for the
 * fastest route there, starting from wherever the device currently is.
 *
 * There's no bundled Google Directions API key in this app, so the actual
 * route calculation/"fastest route" comparison across modes is deliberately
 * handed off to the Google Maps app (or its web fallback) already on the
 * device, the same way [com.emfitsolutions.gopreach.ui.screens.sharelocation
 * .ShareLocationScreen] already opens a bare `geo:` intent rather than
 * drawing its own map.
 */
/**
 * Who is using Find Location, as far as enrolling a found coordinate into a
 * Searching / Return Visit / Bible Study record goes.
 *
 * - [isPublisher]: the active role is Publisher — records they enroll are
 *   automatically assigned to themselves.
 * - Any other role with a congregation ([congregationId], plus [groupId] for
 *   a Regular Elder scoped to one Group) creates the record as themselves and
 *   then assigns it to a publisher of that congregation via ASSIGN PUBLISHER.
 * - [isSuperAdmin] has no fixed congregation, so picks one first.
 * - Anyone else (e.g. a Circuit Overseer/custom-grant user with no
 *   congregation of their own) can still find and look around, but isn't
 *   offered enrollment — same "no access outside your existing permissions"
 *   rule the rest of the app follows.
 */
data class FindLocationEnrollmentAccess(
    val isPublisher: Boolean,
    val isSuperAdmin: Boolean,
    val congregationId: String?,
    val groupId: String? = null,
    /** An FS Group's Overseer, Servant or Assistant, or a congregation-wide manager: may add the place as an Unassigned House Holder. */
    val canEncodeUnassigned: Boolean = false,
) {
    val canEnroll: Boolean get() = isSuperAdmin || !congregationId.isNullOrBlank()
}

/** A pending "Enroll to …" action: the stage chosen, the coordinate that was
 * on screen at that moment (so editing the search box afterwards can't shift
 * it), and — for Super-Admin — the congregation, filled in after their pick.
 * Purely form state: nothing is stored until the enrollment form is saved. */
internal data class EnrollRequest(val stage: PipelineStage, val lat: Double, val lng: Double, val congregationId: String?, val name: String? = null)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FindLocationScreen(
    currentPersonId: String,
    enrollmentAccess: FindLocationEnrollmentAccess,
    onLookAround: (lat: Double, lng: Double) -> Unit,
    onOpenRecord: (stage: PipelineStage, personId: String) -> Unit = { _, _ -> },
    onBack: () -> Unit,
) {
    // The same Capture Coordinate content as the Coordinate tab of the Publisher's Main Form, under its own top bar (opened from
    // Quick Access or the Side Panel).
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Capture Coordinate") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        CoordinateCaptureContent(
            currentPersonId = currentPersonId,
            enrollmentAccess = enrollmentAccess,
            onLookAround = onLookAround,
            onOpenRecord = onOpenRecord,
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp).imePadding(),
        )
    }
}

/**
 * "Result Found: Coordinate: Lat/Lng, Remarks: [ ], [Save] [Cancel]" — the
 * spec's exact worked example, shown right after a destination is found. The
 * remark is required (spec's example is descriptive, not optional — an
 * unlabeled saved coordinate is useless in a list of many).
 */
@Composable
internal fun SaveLocationDialog(
    lat: Double,
    lng: Double,
    onSave: (remarks: String) -> Unit,
    onCancel: () -> Unit,
    /** Editing a saved location: its current remarks, and the dialog says "Edit Saved Location". */
    initialRemarks: String = "",
    title: String = "Result Found",
) {
    var remarks by remember { mutableStateOf(initialRemarks) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun submit() {
        val message = requiredFieldsMessage("Remarks" to remarks.isNotBlank())
        if (message != null) {
            errorMessage = message
            return
        }
        onSave(remarks)
    }

    FormDialog(
        onDismissRequest = onCancel,
        title = title,
        onConfirm = ::submit,
        confirmLabel = "Save",
        errorMessage = errorMessage,
        maxContentHeight = 320.dp,
        hasUnsavedChanges = remarks.trim() != initialRemarks.trim() && remarks.isNotBlank(),
    ) {
        Text("Coordinate: ${formatCoordinatesDms(lat, lng)}", style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(
            value = remarks,
            onValueChange = { remarks = it },
            label = { Text("Remarks") },
            placeholder = { Text("e.g. House of Emilio Aguinaldo") },
            visualTransformation = VisualTransformation.None,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** "The publisher can... assign a 'Searching Record', 'Return Visit' record
 * or 'Bible Study' Record" — pick which of the three stages, then which of
 * the Publisher's own active records at that stage, to write the found
 * coordinate onto (see [FindLocationViewModel.assignToRecord]). */
@Composable
internal fun AssignToRecordDialog(
    currentPersonId: String,
    lat: Double,
    lng: Double,
    onAssigned: (InterestedPerson) -> Unit,
    onDismiss: () -> Unit,
    viewModel: FindLocationViewModel,
) {
    var stage by remember { mutableStateOf(PipelineStage.SEARCHING) }
    val recordsFlow = remember(currentPersonId, stage) { viewModel.recordsFor(currentPersonId, stage) }
    val records by recordsFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    AlertDialog(
        properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = true),
        onDismissRequest = onDismiss,
        title = { Text("Assign to Record") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Coordinate: ${formatCoordinatesDms(lat, lng)}", style = MaterialTheme.typography.bodyMedium)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    PipelineStage.ministry.forEachIndexed { index, entry ->
                        SegmentedButton(
                            selected = stage == entry,
                            onClick = { stage = entry },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = PipelineStage.ministry.size),
                        ) { Text(entry.assignLabel()) }
                    }
                }
                if (records.isEmpty()) {
                    Text(
                        "No ${stage.assignLabel()} records yet under your name.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    records.forEach { person ->
                        Card(modifier = Modifier.fillMaxWidth().clickable { onAssigned(person) }) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(person.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(person.address, style = MaterialTheme.typography.bodySmall)
                                if (person.hasGpsLocation) {
                                    Text(
                                        "Already has a saved location — tapping will replace it.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { ActionButton(ActionKind.Cancel, onClick = onDismiss, label = "Cancel") },
    )
}

internal fun PipelineStage.assignLabel(): String = when (this) {
    PipelineStage.SEARCHING -> "Searching"
    PipelineStage.RETURN_VISIT -> "Return Visit"
    PipelineStage.BIBLE_STUDY -> "Bible Study"
    PipelineStage.UNASSIGNED_HH -> "Unassigned HH"
}

internal fun PipelineStage.enrollLabel(): String = when (this) {
    PipelineStage.SEARCHING -> "Enroll to Searching Record"
    PipelineStage.RETURN_VISIT -> "Enroll to Return Visit Record"
    PipelineStage.BIBLE_STUDY -> "Enroll to Bible Study Record"
    PipelineStage.UNASSIGNED_HH -> "Add to Unassigned HH"
}

/** Super-Admin's "which congregation is this record for?" step before the
 * enrollment form opens. */
@Composable
internal fun SelectCongregationDialog(
    congregations: List<Congregation>,
    onSelected: (Congregation) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = true),
        onDismissRequest = onDismiss,
        title = { Text("Select Congregation") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (congregations.isEmpty()) {
                    Text("No congregations available.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                congregations.forEach { congregation ->
                    Card(modifier = Modifier.fillMaxWidth().clickable { onSelected(congregation) }) {
                        Text(congregation.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(12.dp))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { ActionButton(ActionKind.Cancel, onClick = onDismiss, label = "Cancel") },
    )
}

/** Launches Google Maps (falling back to any browser if the app isn't
 * installed) already positioned on turn-by-turn directions for [mode] from
 * the device's current location to ([lat], [lng]) — the same
 * `ACTION_VIEW`-a-`Uri` pattern [com.emfitsolutions.gopreach.ui.screens
 * .sharelocation.ShareLocationScreen] already uses for its `geo:` links. */
internal fun openDirections(context: android.content.Context, lat: Double, lng: Double) {
    val uri = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$lat,$lng")
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (_: ActivityNotFoundException) {
        // No app/browser can handle it (e.g. a stripped-down test device) —
        // nothing sensible to fall back to short of a Toast; swallow rather
        // than crash the Main Form.
    }
}
