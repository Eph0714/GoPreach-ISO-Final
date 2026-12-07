package com.emfitsolutions.gopreach.ui.screens.pipeline

import com.emfitsolutions.gopreach.ui.components.ActionButton
import com.emfitsolutions.gopreach.ui.components.StandardSearchField
import com.emfitsolutions.gopreach.ui.components.ActionKind
import com.emfitsolutions.gopreach.ui.components.ActionIconButton
import com.emfitsolutions.gopreach.platform.rememberPermissionRequester
import com.emfitsolutions.gopreach.ui.components.RecordViewToggle
import com.emfitsolutions.gopreach.ui.components.UniversalColumn
import com.emfitsolutions.gopreach.ui.components.recordItems
import com.emfitsolutions.gopreach.ui.components.rememberRecordViewMode
import com.emfitsolutions.gopreach.platform.AppPermission
import com.emfitsolutions.gopreach.ui.components.RecordFound
import com.emfitsolutions.gopreach.ui.components.stageColor
import com.emfitsolutions.gopreach.ui.components.stageWeight
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Forward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Streetview
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.RestoreFromTrash
import kotlinx.coroutines.flow.catch
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.SwapHoriz
import com.emfitsolutions.gopreach.ui.components.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import com.emfitsolutions.gopreach.ui.components.Scaffold
import com.emfitsolutions.gopreach.ui.components.HideInFullScreen
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.koin.compose.viewmodel.koinViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.emfitsolutions.gopreach.data.location.LatLng
import com.emfitsolutions.gopreach.data.model.Congregation
import com.emfitsolutions.gopreach.data.model.ForwardRequest
import com.emfitsolutions.gopreach.data.model.ForwardRequestStatus
import com.emfitsolutions.gopreach.data.model.Gender
import com.emfitsolutions.gopreach.data.model.InterestedPerson
import com.emfitsolutions.gopreach.data.model.Person
import com.emfitsolutions.gopreach.data.model.PipelineStage
import com.emfitsolutions.gopreach.data.model.PublisherForwardRequest
import com.emfitsolutions.gopreach.data.model.RecordStatus
import com.emfitsolutions.gopreach.data.model.SupportingImage
import com.emfitsolutions.gopreach.data.model.Visit
import com.emfitsolutions.gopreach.data.repository.DuplicateMatch
import com.emfitsolutions.gopreach.data.model.VisitOutcome
import com.emfitsolutions.gopreach.ui.components.CoordinatesValue
import com.emfitsolutions.gopreach.ui.components.ClickableCoordinatesText
import com.emfitsolutions.gopreach.ui.components.rememberActionToast
import com.emfitsolutions.gopreach.ui.components.DateOnlyField
import com.emfitsolutions.gopreach.ui.components.DateTimeField
import com.emfitsolutions.gopreach.ui.components.TimeOnlyField
import com.emfitsolutions.gopreach.ui.components.DeleteChoiceDialog
import com.emfitsolutions.gopreach.ui.components.EditSectionHeader
import com.emfitsolutions.gopreach.ui.components.FormDialog
import com.emfitsolutions.gopreach.ui.components.ManualCoordinatesDialog
import com.emfitsolutions.gopreach.ui.components.ReadOnlyField
import com.emfitsolutions.gopreach.ui.components.SupportingImageSection
import com.emfitsolutions.gopreach.ui.components.formatRecordTimestamp
import com.emfitsolutions.gopreach.ui.components.requiredFieldsMessage
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.ui.window.DialogProperties

private fun PipelineStage.label(): String = when (this) {
    PipelineStage.SEARCHING -> "Searching"
    PipelineStage.RETURN_VISIT -> "Return Visit"
    PipelineStage.BIBLE_STUDY -> "Bible Study"
    PipelineStage.UNASSIGNED_HH -> "Unassigned HH"
}

/** "Searching Interested Person / Return Visit / Bible Study" — the full
 * spec wording for the reverse-status-movement confirmation dialog and
 * success message specifically, kept separate from [label] (used
 * everywhere else in this screen as the shorter "Searching") so this one
 * feature's exact required copy doesn't change any other screen's wording. */
private fun PipelineStage.fullLabel(): String = if (this == PipelineStage.SEARCHING) "Searching Interested Person" else label()

/** The single stage one step *forward* of [this] in the Searching → Return
 * Visit → Bible Study sequence, or null from Bible Study (the end of the
 * line). */
private fun PipelineStage.nextStage(): PipelineStage? = when (this) {
    PipelineStage.SEARCHING -> PipelineStage.RETURN_VISIT
    PipelineStage.RETURN_VISIT -> PipelineStage.BIBLE_STUDY
    PipelineStage.BIBLE_STUDY -> null
    // An Unassigned House Holder has no single next step: it goes to Searching, Return Visit or Bible Study once assigned (see [PipelineActionButtons]).
    PipelineStage.UNASSIGNED_HH -> null
}

/** "Add Reverse Status Movement" — the single stage one step *backward* of
 * [this], or null from Searching (nothing precedes it). Only Return Visit ↔
 * Searching Interested Person and Bible Study ↔ Return Visit are ever
 * reachable in one move either direction — never Searching ↔ Bible Study
 * directly, in either direction. */
private fun PipelineStage.previousStage(): PipelineStage? = when (this) {
    PipelineStage.SEARCHING -> null
    PipelineStage.RETURN_VISIT -> PipelineStage.SEARCHING
    PipelineStage.BIBLE_STUDY -> PipelineStage.RETURN_VISIT
    PipelineStage.UNASSIGNED_HH -> null
}

/** "Visited by" for a Return Visit, "Studied by" for a Bible Study (spec's
 * own wording for each module's Visit History). */
private fun PipelineStage.visitorLabel(): String = if (this == PipelineStage.BIBLE_STUDY) "Studied by" else "Visited by"

/**
 * "Redesign the Publisher Dashboard" spec — one screen for all three
 * pipeline stages (Searching / Return Visit / Bible Study), since a record at
 * any of them is the same [InterestedPerson] entity (see [PipelineStage]).
 * Only [stage] and the derived [PipelineStage.label]/[PipelineStage.visitorLabel]
 * differ what's shown: full create/edit fields + [MOVE TO RETURN VISIT] only
 * at Searching; [MOVE TO BIBLE STUDY] only at Return Visit; visit logging at
 * Return Visit/Bible Study. [FORWARD TO OTHER CONGREGATION] and [FORWARD TO
 * OTHER PUBLISHER] (same-congregation hand-off, accept/decline by the
 * target publisher, no Service Overseer step) are both available at every
 * stage, Searching included — the same transfer logic Return Visit/Bible
 * Study already had.
 */
@Composable
fun PipelineScreen(
    publisherPersonId: String,
    currentPersonId: String,
    congregationId: String,
    stage: PipelineStage,
    canPermanentlyDelete: Boolean,
    // "Only an administrator or explicitly authorized role may manage
    // another Publisher's Visit History" (spec §8) — every route reaching
    // this screen already scopes [publisherPersonId] to the signed-in
    // session's own records (see GoPreachNavGraph), so this is false at every
    // one of those call sites and only true for [SuperAdminInterestedRecordsScreen]'s
    // cross-congregation, cross-publisher view; kept as its own parameter
    // (default false) rather than re-deriving a role here, same pattern as
    // [canPermanentlyDelete].
    canManageAllVisitHistory: Boolean = false,
    // My Planner record rows deep-link straight to one person's detail
    // (see Destinations.returnVisitPerson/bibleStudyPerson). Back from that
    // detail returns to wherever the user came from (the planner), not to
    // this screen's list they never saw.
    initialPersonId: String? = null,
    /** Hosted as a Main Form tab (Ministry): the list drops its own title bar. */
    embedded: Boolean = false,
    /** Ministry tab "My ..." choice: list only this publisher's own records (otherwise everything visible to them). */
    mineOnly: Boolean = false,
    /** Ministry tab: the list follows the House Holder Visit History rules (all of the congregation's records, each with its assigned publisher). */
    householderHistory: Boolean = false,
    /** When the host (the Ministry tab) owns the recycle-bin toggle it passes the state here and the list shows no toggle of its own. */
    showInactive: Boolean = false,
    onShowInactiveChange: ((Boolean) -> Unit)? = null,
    /** Ministry tab: whose records to list - 0 My, 1 My FS Group, 2 Congregation. */
    ministryScope: Int? = null,
    /** Show Maps: opens the Territory Map on a record's saved spot. Without it the spot opens in the phone's map app. */
    onOpenMap: ((lat: Double, lng: Double, name: String) -> Unit)? = null,
    onBack: () -> Unit,
    viewModel: PipelineViewModel = koinViewModel(),
) {
    var selectedPerson by remember { mutableStateOf<InterestedPerson?>(null) }
    var initialPersonResolved by remember { mutableStateOf(initialPersonId == null) }
    if (!initialPersonResolved) {
        val people by remember(publisherPersonId, congregationId, stage) { viewModel.visibleFor(publisherPersonId, congregationId, stage) }
            .collectAsStateWithLifecycle(initialValue = null)
        LaunchedEffect(people) {
            val loaded = people ?: return@LaunchedEffect
            selectedPerson = loaded.firstOrNull { it.id == initialPersonId }
            initialPersonResolved = true
        }
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        return
    }
    val current = selectedPerson
    if (current == null) {
        PipelineListScreen(
            publisherPersonId = publisherPersonId,
            currentPersonId = currentPersonId,
            congregationId = congregationId,
            stage = stage,
            canPermanentlyDelete = canPermanentlyDelete,
            embedded = embedded,
            mineOnly = mineOnly,
            householderHistory = householderHistory,
            ministryScope = ministryScope,
            onHostShowInactiveChange = onShowInactiveChange,
            hostShowInactive = showInactive,
            hostControlsInactive = onShowInactiveChange != null,
            onOpenMap = onOpenMap,
            onBack = onBack,
            onOpenPerson = { selectedPerson = it },
            viewModel = viewModel,
        )
    } else {
        val congregationName by remember(current.congregationId) { viewModel.congregationName(current.congregationId) }.collectAsStateWithLifecycle(initialValue = null)
        PipelinePersonDetailScreen(
            person = current,
            currentPersonId = currentPersonId,
            congregationName = congregationName ?: "—",
            stage = current.pipelineStage,
            canManageAllVisitHistory = canManageAllVisitHistory,
            canPermanentlyDelete = canPermanentlyDelete,
            onBack = { if (initialPersonId != null && current.id == initialPersonId) onBack() else selectedPerson = null },
            viewModel = viewModel,
        )
    }
}

/**
 * The Ministry toolbar: Add [category], then Export (Print / PDF / Excel / Word of every record matching the filters, not just a page), then a Recycle Bin button
 * with a visible label. One row that wraps instead of overlapping; the same on all three tabs.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun MinistryToolbar(
    kind: String,
    hasRecords: Boolean,
    recordCount: Int,
    showInactive: Boolean,
    favoritesOnly: Boolean,
    onAdd: () -> Unit,
    onFavorites: (Boolean) -> Unit,
    onRecycle: () -> Unit,
    sortAscending: Boolean,
    onSortChange: (Boolean) -> Unit,
    onExport: (String) -> Unit,
    /** Opens the House Holder Records report (Searching / Return Visit / Bible Study together); null hides it. */
    onHouseholderReport: (() -> Unit)? = null,
) {
    var menu by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    // The House Holder Records report comes first in the Export menu; the quick table exports below it are unchanged.
    val reportItem: @Composable () -> Unit = {
        if (onHouseholderReport != null) {
            androidx.compose.material3.DropdownMenuItem(
                text = { Text("House Holder Records report…", fontWeight = FontWeight.SemiBold) },
                leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, contentDescription = null) },
                onClick = { menu = false; onHouseholderReport() },
            )
            androidx.compose.material3.HorizontalDivider()
        }
    }
    val gap = com.emfitsolutions.gopreach.ui.components.ActionSpacing.Gap
    // Add (for the open tab) on the left; Export, Name A-Z, Favorites and the Recycle Bin together on the right. On a phone the two groups stack: Add, then the rest.
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        val wide = maxWidth >= 640.dp
        val addItem: @Composable (Modifier) -> Unit = { m -> ActionButton(ActionKind.Add, onClick = onAdd, label = "Add $kind", modifier = m) }
        val exportItem: @Composable () -> Unit = {
            androidx.compose.foundation.layout.Box {
                ActionButton(ActionKind.Export, onClick = { menu = true }, label = "Export", enabled = hasRecords || onHouseholderReport != null)
                androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    reportItem()
                    if (hasRecords) listOf("print" to "Print", "pdf" to "PDF", "excel" to "Excel", "word" to "Word").forEach { (key, label) ->
                        androidx.compose.material3.DropdownMenuItem(text = { Text(label) }, onClick = { menu = false; onExport(key) })
                    }
                    Text(
                        "Exports all $recordCount records matching the filters.",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
            }
        }
        val sortItem: @Composable () -> Unit = {
            // Sort by name: A to Z (ascending) or Z to A (descending).
            androidx.compose.foundation.layout.Box {
                androidx.compose.material3.OutlinedButton(
                    onClick = { sortMenu = true },
                    modifier = Modifier.heightIn(min = com.emfitsolutions.gopreach.ui.components.ActionSpacing.ButtonHeight),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                ) { Text(if (sortAscending) "Name A-Z" else "Name Z-A", maxLines = 1) }
                androidx.compose.material3.DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                    androidx.compose.material3.DropdownMenuItem(text = { Text("Name: Ascending (A-Z)") }, onClick = { sortMenu = false; onSortChange(true) })
                    androidx.compose.material3.DropdownMenuItem(text = { Text("Name: Descending (Z-A)") }, onClick = { sortMenu = false; onSortChange(false) })
                }
            }
        }
        val favoritesItem: @Composable () -> Unit = {
            // Favorites: a visible labelled button (gold and filled while only the starred records are shown).
            val gold = androidx.compose.ui.graphics.Color(0xFFE6B800)
            androidx.compose.material3.Button(
                onClick = { onFavorites(!favoritesOnly) },
                modifier = Modifier.heightIn(min = com.emfitsolutions.gopreach.ui.components.ActionSpacing.ButtonHeight),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = if (favoritesOnly) gold else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (favoritesOnly) androidx.compose.ui.graphics.Color(0xFF231B05) else MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Icon(if (favoritesOnly) Icons.Rounded.Star else Icons.Rounded.StarBorder, contentDescription = null, tint = if (favoritesOnly) androidx.compose.ui.graphics.Color(0xFF231B05) else gold, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Favorites", maxLines = 1)
            }
        }
        val recycleItem: @Composable () -> Unit = {
            // The label never changes; an outline shows that inactive records are listed.
            ActionButton(
                ActionKind.Recycle, onClick = onRecycle, label = "Recycle Bin",
                modifier = if (showInactive) Modifier.background(androidx.compose.ui.graphics.Color.Transparent).border(2.dp, MaterialTheme.colorScheme.primary, androidx.compose.foundation.shape.RoundedCornerShape(12.dp)) else Modifier,
            )
        }
        val others: @Composable (Modifier, Arrangement.Horizontal) -> Unit = { m, arrangement ->
            androidx.compose.foundation.layout.FlowRow(modifier = m, horizontalArrangement = arrangement, verticalArrangement = Arrangement.spacedBy(gap)) {
                exportItem(); sortItem(); favoritesItem(); recycleItem()
            }
        }
        if (wide) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                addItem(Modifier)
                Spacer(Modifier.weight(1f))
                others(Modifier, Arrangement.spacedBy(gap, Alignment.End))
            }
        } else {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                addItem(Modifier.fillMaxWidth())
                // Export, sort, Favorites and the Recycle Bin: one tidy row of four equal tiles (icon over a short label) instead of loose buttons.
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val gold = androidx.compose.ui.graphics.Color(0xFFE6B800)
                    androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                        MinistryToolTile(Icons.Rounded.FileDownload, "Export", enabled = hasRecords || onHouseholderReport != null) { menu = true }
                        androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            reportItem()
                            if (hasRecords) listOf("print" to "Print", "pdf" to "PDF", "excel" to "Excel", "word" to "Word").forEach { (key, label) ->
                                androidx.compose.material3.DropdownMenuItem(text = { Text(label) }, onClick = { menu = false; onExport(key) })
                            }
                            Text(
                                "Exports all $recordCount records matching the filters.",
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                            )
                        }
                    }
                    androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                        MinistryToolTile(Icons.Rounded.SortByAlpha, if (sortAscending) "A–Z" else "Z–A") { sortMenu = true }
                        androidx.compose.material3.DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            androidx.compose.material3.DropdownMenuItem(text = { Text("Name: Ascending (A-Z)") }, onClick = { sortMenu = false; onSortChange(true) })
                            androidx.compose.material3.DropdownMenuItem(text = { Text("Name: Descending (Z-A)") }, onClick = { sortMenu = false; onSortChange(false) })
                        }
                    }
                    androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                        MinistryToolTile(
                            if (favoritesOnly) Icons.Rounded.Star else Icons.Rounded.StarBorder, "Favorites",
                            active = favoritesOnly, activeColor = gold, iconTint = gold,
                        ) { onFavorites(!favoritesOnly) }
                    }
                    androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                        MinistryToolTile(Icons.Rounded.RestoreFromTrash, "Recycle Bin", active = showInactive, onClick = onRecycle)
                    }
                }
            }
        }
    }
}

/** The Favorites filter: on = only the records this person starred. */
@Composable
internal fun FavoritesToggle(on: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val accent = androidx.compose.ui.graphics.Color(0xFFE6B800)
    IconButton(
        onClick = { onChange(!on) },
        modifier = modifier.size(40.dp).then(if (on) Modifier.background(accent.copy(alpha = 0.18f), androidx.compose.foundation.shape.CircleShape) else Modifier),
    ) {
        Icon(
            if (on) Icons.Rounded.Star else Icons.Rounded.StarBorder,
            contentDescription = if (on) "Favorites only: show all records" else "Show Favorites only",
            modifier = Modifier.size(22.dp),
            tint = if (on) accent else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The star on one record: filled = a Favorite. It changes only the bookmark, never the record. */
@Composable
internal fun FavoriteStar(isFavorite: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = { onChange(!isFavorite) }, modifier = modifier.size(40.dp)) {
        Icon(
            if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
            contentDescription = if (isFavorite) "Remove from Favorites" else "Add to Favorites",
            modifier = Modifier.size(22.dp),
            tint = if (isFavorite) androidx.compose.ui.graphics.Color(0xFFE6B800) else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A small recycle-bin icon: on = the list also shows the records that were moved to Inactive (each with a restore button); off = active records only. */
@Composable
internal fun RecycleBinToggle(on: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    IconButton(
        onClick = { onChange(!on) },
        modifier = modifier.size(40.dp).then(if (on) Modifier.background(primary.copy(alpha = 0.15f), androidx.compose.foundation.shape.CircleShape) else Modifier),
    ) {
        Icon(
            Icons.Rounded.RestoreFromTrash,
            contentDescription = if (on) "Recycle bin: hide inactive records" else "Recycle bin: show inactive records",
            modifier = Modifier.size(22.dp),
            tint = if (on) primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PipelineListScreen(
    publisherPersonId: String,
    currentPersonId: String,
    congregationId: String,
    stage: PipelineStage,
    canPermanentlyDelete: Boolean,
    embedded: Boolean,
    mineOnly: Boolean,
    householderHistory: Boolean,
    ministryScope: Int?,
    onHostShowInactiveChange: ((Boolean) -> Unit)?,
    hostShowInactive: Boolean,
    hostControlsInactive: Boolean,
    onOpenMap: ((Double, Double, String) -> Unit)?,
    onBack: () -> Unit,
    onOpenPerson: (InterestedPerson) -> Unit,
    viewModel: PipelineViewModel,
) {
    val peopleFlow = remember(publisherPersonId, congregationId, stage, householderHistory) {
        if (householderHistory) viewModel.congregationFor(congregationId, stage) else viewModel.visibleFor(publisherPersonId, congregationId, stage)
    }
    val allPeople by peopleFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    var localShowInactive by remember { mutableStateOf(false) }
    val showInactive = if (hostControlsInactive) hostShowInactive else localShowInactive
    // View: All Authorized Records (the default) / by municipality / by barangay. The choices come only from the person's authorized territory assignments.
    var areaMode by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(AreaFilterMode.ALL) }
    var areaMunicipality by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var areaBarangay by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var searchText by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    // Favorites: the star on each record and the Favorites filter. They narrow the list; they never widen what the person may see.
    var favoritesOnly by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var sortAscending by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(true) }
    val favoriteIds by remember(currentPersonId) { viewModel.favoriteIds(currentPersonId) }.collectAsStateWithLifecycle(initialValue = emptySet())
    LaunchedEffect(Unit) { viewModel.startFavoritesSync().catch { }.collect { } }
    val publisherNames by viewModel.personNames.collectAsStateWithLifecycle(initialValue = emptyMap())
    val territoryAreas by remember(currentPersonId, congregationId) { viewModel.authorizedAreasFor(currentPersonId, congregationId) }.collectAsStateWithLifecycle(initialValue = emptyList())
    // With no territory assignment at all, the places of the records the person can already see stand in (never anyone else's).
    val areaOptions = if (territoryAreas.isNotEmpty()) territoryAreas else allPeople.mapNotNull { p ->
        val m = p.cityMunicipality?.trim().orEmpty(); val b = p.barangay?.trim().orEmpty()
        if (m.isEmpty() || b.isEmpty()) null else AuthorizedArea(m, b)
    }.distinct()
    // Filtering happens here, before the count and the list are built.
    val groupMembers by remember(publisherPersonId) { viewModel.groupMembersOf(publisherPersonId) }.collectAsStateWithLifecycle(initialValue = setOf(publisherPersonId))
    val inScope = { p: InterestedPerson -> when (ministryScope) { 0 -> p.publisherPersonId == publisherPersonId; 1 -> p.publisherPersonId in groupMembers; 2 -> true; else -> !mineOnly || p.publisherPersonId == publisherPersonId } }
    // Recycle Bin on: only the deleted (Inactive) records, each restorable. Off: only the Active ones.
    val people = allPeople.filter { (if (showInactive) it.status == RecordStatus.INACTIVE else it.status == RecordStatus.ACTIVE) && inScope(it) }
        .filterByArea(areaMode, areaMunicipality, areaBarangay)
        .filter { it.matchesSearch(searchText, publisherNames[it.publisherPersonId]) }
        .filter { !favoritesOnly || it.id in favoriteIds }
        .let { list -> if (sortAscending) list.sortedBy { it.name.trim().lowercase() } else list.sortedByDescending { it.name.trim().lowercase() } }
    // Householder Records access: in the Publisher's Ministry tab (ministryScope set) every export — the House Holder Records
    // report and the quick Print / PDF / Excel / Word table — holds only the person's own records, or for an FS Group
    // officer their own FS Group's. Browsing the list (My / My FS Group / Congregation) is unchanged. Other hosts (the
    // admin modules) keep their own role permissions.
    val recordsVm: com.emfitsolutions.gopreach.ui.screens.householders.HouseholderRecordsViewModel = org.koin.compose.viewmodel.koinViewModel()
    val exportMode = if (ministryScope == 0 || (ministryScope == null && mineOnly)) com.emfitsolutions.gopreach.domain.HouseholderRecordAccess.Mode.OWN
    else com.emfitsolutions.gopreach.domain.HouseholderRecordAccess.Mode.GROUP
    val exportAccess by remember(currentPersonId, congregationId, exportMode) { recordsVm.access(currentPersonId, exportMode, congregationId) }
        .collectAsStateWithLifecycle(initialValue = com.emfitsolutions.gopreach.domain.HouseholderRecordAccess.own(currentPersonId))
    val scopedExports = ministryScope != null
    val canExport = { p: InterestedPerson -> !scopedExports || exportAccess.ownsRecord(p) }
    val exportPeople = if (scopedExports) people.filter(canExport) else people
    // Searching and Return Visit show which publisher the record is enrolled to (Bible Study stays as it was).
    val showPublisher = householderHistory || stage != PipelineStage.BIBLE_STUDY
    var showCreateDialog by remember { mutableStateOf(false) }
    // The inactive record whose "restore or delete permanently" choice is open
    var binTarget by remember { mutableStateOf<InterestedPerson?>(null) }
    // Show Street View / Show Maps: the record whose street photos are open, and the one that has no saved location to show
    var noLocationFor by remember { mutableStateOf<Pair<InterestedPerson, String>?>(null) }
    val localContext = androidx.compose.ui.platform.LocalContext.current
    val showToast = rememberActionToast()

    // House Holder Records report: the records of all three Ministry statuses this person may see here — the same
    // sources (visibleFor / congregationFor) and the same My / FS Group / Congregation scope as this list, active only.
    var showHouseholderReport by remember { mutableStateOf(false) }
    if (showHouseholderReport) {
        // The report's records come from the Householder Records access rule only (own, or the officer's FS Group),
        // starting filtered to the status of the open tab.
        HouseholderReportScreen(
            currentPersonId = currentPersonId,
            congregationId = congregationId,
            mode = exportMode,
            onClose = { showHouseholderReport = false },
            initialScope = com.emfitsolutions.gopreach.data.report.HouseholderExportScope.FILTERED,
            initialFilter = com.emfitsolutions.gopreach.data.report.HouseholderRecordFilter(stages = setOfNotNull(stage.takeIf { it in PipelineStage.ministry })),
        )
    }

    // Bug fix: surfaces a save failure (e.g. from a corrupt/oversized photo)
    // as a toast instead of the app silently closing — see
    // PipelineViewModel.errorEvents' doc comment.
    LaunchedEffect(Unit) { viewModel.errorEvents.collect { showToast(it) } }

    binTarget?.let { target ->
        RecycleBinChoiceDialog(
            recordLabel = target.name,
            canDeletePermanently = canPermanentlyDelete,
            onRestore = { viewModel.setStatus(target, RecordStatus.ACTIVE, currentPersonId); binTarget = null; showToast("\"${target.name}\" restored.") },
            onDeletePermanently = { viewModel.permanentlyDelete(target, currentPersonId); binTarget = null; showToast("\"${target.name}\" deleted permanently.") },
            onDismiss = { binTarget = null },
        )
    }

    Scaffold(
        topBar = {
            if (!embedded) TopAppBar(
                title = { Text(stage.label()) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } },
            )
        },
        // The add icon is at the upper left of the list (see the first row below), not in a corner button. A new record takes the stage of the open list:
        // "If it save under Return Visit Module then the status will be automatically 'Return Visit'" ([PipelinePersonDialog] reads [stage]).
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            // One slim toolbar: the drop-down (Ministry tab) on the left, then PDF, Excel and the recycle bin.
            val actions = com.emfitsolutions.gopreach.platform.rememberPlatformActions()
            val kind = when (stage) { PipelineStage.SEARCHING -> "Searching"; PipelineStage.RETURN_VISIT -> "Return Visit"; PipelineStage.BIBLE_STUDY -> "Bible Study"; PipelineStage.UNASSIGNED_HH -> "Unassigned HH" }
            val exportTable = remember(exportPeople, publisherNames) {
                com.emfitsolutions.gopreach.data.print.ReportTable(
                    title = (if (scopedExports) (if (exportAccess.isGroup) "My FS Group " else "My ") else if (ministryScope == 1) "My FS Group " else if (ministryScope == 0 || (ministryScope == null && mineOnly)) "My " else "Congregation ") + kind + " Record",
                    count = exportPeople.size,
                    countLabel = "Total Records",
                    columns = listOf("House Holder", "Place", "Province", "Municipality/City", "Barangay", "Contact", "Assigned Publisher", "Status"),
                    rows = exportPeople.map { p ->
                        listOf(
                            p.name, p.address, p.province.orEmpty(), p.cityMunicipality.orEmpty(), p.barangay.orEmpty(), p.contact.orEmpty(),
                            if (p.publisherPersonId.isBlank()) "Unassigned" else publisherNames[p.publisherPersonId] ?: "—",
                            if (p.status == RecordStatus.INACTIVE) "Inactive" else "Active",
                        )
                    },
                    totals = listOf("Total Records" to exportPeople.size.toString()),
                )
            }
            val exportLauncher = com.emfitsolutions.gopreach.platform.rememberFileCreator("text/csv") { uri ->
                if (uri != null) {
                    val wrote = runCatching { actions.writeCsv(uri.toString(), exportTable) }.getOrDefault(false)
                    if (wrote) { showToast("Exported to Excel (CSV)."); actions.openFile(uri.toString(), "text/csv") } else showToast("Couldn't write the file.")
                }
            }
            HideInFullScreen(true) {
                val toolbarContext = androidx.compose.ui.platform.LocalContext.current
                MinistryToolbar(
                    kind = kind,
                    hasRecords = exportPeople.isNotEmpty(),
                    recordCount = exportPeople.size,
                    showInactive = showInactive,
                    favoritesOnly = favoritesOnly,
                    onAdd = { showCreateDialog = true },
                    onFavorites = { favoritesOnly = it },
                    sortAscending = sortAscending,
                    onSortChange = { sortAscending = it },
                    onRecycle = { val next = !showInactive; if (hostControlsInactive) onHostShowInactiveChange?.invoke(next) else localShowInactive = next },
                    onHouseholderReport = if (stage in PipelineStage.ministry) ({ showHouseholderReport = true }) else null,
                    onExport = { choice ->
                        val data = com.emfitsolutions.gopreach.data.export.TableReportData(
                            title = exportTable.title,
                            details = listOf("Showing" to exportTable.title, "Search" to searchText.ifBlank { "—" }, "Records" to if (showInactive) "Deleted only (Recycle Bin)" else "Active"),
                            recordsFound = exportTable.count.toString(),
                            table = listOf(exportTable.columns) + exportTable.rows,
                            summary = listOf(listOf("Metric", "Value")) + exportTable.totals.map { listOf(it.first, it.second) },
                            generatedBy = "",
                            generatedAt = java.text.SimpleDateFormat("MMM d, yyyy h:mm a", java.util.Locale.getDefault()).format(java.util.Date()),
                        )
                        when (choice) {
                            "print" -> actions.print(exportTable)
                            "pdf" -> { showToast("In the print window choose \"Save as PDF\"."); actions.print(exportTable) }
                            "excel" -> com.emfitsolutions.gopreach.data.export.TableReportExporter.shareExcel(toolbarContext, data)
                            "word" -> com.emfitsolutions.gopreach.data.export.TableReportExporter.shareWord(toolbarContext, data)
                        }
                    },
                )
            }
            // Not hidden while typing: the keyboard opening used to remove the search box itself, so nothing could be typed.
            HideInFullScreen(false) {
                AreaFilterBar(
                    areas = areaOptions, mode = areaMode, municipality = areaMunicipality, barangay = areaBarangay,
                    onChange = { m, mun, bar -> areaMode = m; areaMunicipality = mun; areaBarangay = bar },
                    query = searchText, onQueryChange = { searchText = it },
                    actions = null,
                )
            }
            if (people.isEmpty()) {
                Column(modifier = Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    RecordFound(0)
                    Text(if (favoritesOnly && favoriteIds.isEmpty()) "No Favorites yet. Tap the star on a record to add it." else if (areaMode != AreaFilterMode.ALL || searchText.isNotBlank() || favoritesOnly) "No records match. Clear the search or the filter to see all your authorized records." else if (showInactive) "The recycle bin is empty." else "No records yet.", style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                val viewMode = rememberRecordViewMode("pipeline_people")
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // "Record Found" and the List / Table / Full Screen switch share one line.
                    item { Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { RecordFound(people.size) }; RecordViewToggle(viewMode) } }
                    recordItems(
                        viewMode, people, { it.id },
                        listOf<UniversalColumn<InterestedPerson>>(
                                UniversalColumn("Name", 200.dp) { it.name },
                                UniversalColumn("Address", 280.dp) { it.address },
                                UniversalColumn("Status", 90.dp) { if (it.status == RecordStatus.INACTIVE) "Inactive" else "Active" },
                        ) + (if (showPublisher) listOf<UniversalColumn<InterestedPerson>>(UniversalColumn("Publisher", 200.dp) { if (it.publisherPersonId.isBlank()) "Unassigned" else publisherNames[it.publisherPersonId] ?: "—" }) else emptyList<UniversalColumn<InterestedPerson>>()),
                        onRowClick = { onOpenPerson(it) },
                    ) { person ->
                        Card(modifier = Modifier.fillMaxWidth().clickable { onOpenPerson(person) }) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(person.name, style = MaterialTheme.typography.titleMedium, fontWeight = person.pipelineStage.stageWeight(), color = person.pipelineStage.stageColor(), maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    Text(person.address, style = MaterialTheme.typography.bodySmall)
                                    com.emfitsolutions.gopreach.domain.VisitedBy.stored(person.visitedByNames)?.let {
                                        Text("Visited By: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (showPublisher || person.publisherPersonId != publisherPersonId) {
                                        val ownerName = publisherNames[person.publisherPersonId]
                                        Text(
                                            if (person.publisherPersonId.isBlank()) "Unassigned" else if (showPublisher) "Publisher: ${ownerName ?: "—"}" else "Assigned to: ${ownerName ?: "—"}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                    if (person.status == RecordStatus.INACTIVE) {
                                        Text("Inactive", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                        if (person.publisherPersonId == currentPersonId || canPermanentlyDelete) androidx.compose.material3.OutlinedButton(onClick = { binTarget = person }, modifier = Modifier.padding(top = 4.dp)) {
                                            Icon(Icons.Rounded.RestoreFromTrash, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Text("Restore or delete", modifier = Modifier.padding(start = 6.dp))
                                        }
                                    }
                                    if (person.pendingForwardRequestId != null) {
                                        ForwardStatusBadge(person = person, viewModel = viewModel)
                                    }
                                    if (person.pendingPublisherForwardRequestId != null) {
                                        PublisherForwardStatusBadge(person = person, viewModel = viewModel)
                                    }
                                }
                                FavoriteStar(person.id in favoriteIds, onChange = { viewModel.setFavorite(currentPersonId, person, it) })
                                // Three clear actions beside the name. Edit and Delete live inside the details, never here.
                                RecordQuickActions(
                                    onDetails = { onOpenPerson(person) },
                                    onMap = {
                                        val c = person.validCoordinates()
                                        when {
                                            c == null -> noLocationFor = person to "it on the map"
                                            onOpenMap != null -> onOpenMap(c.first, c.second, person.name)
                                            else -> com.emfitsolutions.gopreach.ui.components.openCoordinatesInMaps(localContext, c.first, c.second, person.name)
                                        }
                                    },
                                    onStreetView = { person.validCoordinates().let { c -> if (c == null) noLocationFor = person to "Street View" else com.emfitsolutions.gopreach.ui.components.openStreetViewExternally(localContext, c.first, c.second) } },
                                    // Print only a record this person may export (their own, or their FS Group's for an officer).
                                    onPrint = if (!canExport(person)) null else ({
                                        actions.print(
                                            com.emfitsolutions.gopreach.data.print.ReportTable(
                                                title = person.name,
                                                count = 1,
                                                countLabel = "Total Records",
                                                columns = exportTable.columns,
                                                rows = listOf(listOf(
                                                    person.name, person.address, person.province.orEmpty(), person.cityMunicipality.orEmpty(), person.barangay.orEmpty(), person.contact.orEmpty(),
                                                    if (person.publisherPersonId.isBlank()) "Unassigned" else publisherNames[person.publisherPersonId] ?: "—",
                                                    if (person.status == RecordStatus.INACTIVE) "Inactive" else "Active",
                                                )),
                                                totals = emptyList(),
                                            ),
                                        )
                                    }),
                                )
                            }
                        }
                    }
                item(key = "end-summary") {
                    com.emfitsolutions.gopreach.ui.components.EndSummary(
                        listOf(
                            "Total Records" to people.size.toString(),
                            "Searching" to people.count { it.pipelineStage == com.emfitsolutions.gopreach.data.model.PipelineStage.SEARCHING }.toString(),
                            "Return Visits" to people.count { it.pipelineStage == com.emfitsolutions.gopreach.data.model.PipelineStage.RETURN_VISIT }.toString(),
                            "Bible Studies" to people.count { it.pipelineStage == com.emfitsolutions.gopreach.data.model.PipelineStage.BIBLE_STUDY }.toString(),
                        ),
                        Modifier.padding(top = 8.dp),
                    )
                }
                }
            }
        }
    }

    if (showCreateDialog) {
        PipelinePersonDialog(
            existingPerson = null,
            publisherPersonId = publisherPersonId,
            congregationId = congregationId,
            currentPersonId = currentPersonId,
            stage = stage,
            onSave = { viewModel.save(it); showToast("Record added.") },
            onDismiss = { showCreateDialog = false },
            viewModel = viewModel,
            onUseExisting = { onOpenPerson(it) },
        )
    }

    // A record with no usable coordinates: say so, and offer the details (where an owner can add or correct the location) - never a guessed spot
    noLocationFor?.let { (p, what) ->
        AlertDialog(
            onDismissRequest = { noLocationFor = null },
            title = { Text("No saved map location") },
            text = { Text("No saved map location is available for this record (${p.name}), so $what cannot be shown. Nothing was added to the map. Open the details to add or correct the location.") },
            confirmButton = { TextButton(onClick = { noLocationFor = null; onOpenPerson(p) }) { Text("Open details") } },
            dismissButton = { ActionButton(ActionKind.Cancel, onClick = { noLocationFor = null }, label = "Close") },
        )
    }
}

@Composable
private fun ForwardStatusBadge(person: InterestedPerson, viewModel: PipelineViewModel) {
    val requestFlow = remember(person.id) { viewModel.forwardRequestFor(person) }
    val request by requestFlow.collectAsStateWithLifecycle(initialValue = null)
    val r = request ?: return
    val (text, color) = when (r.status) {
        ForwardRequestStatus.PENDING -> "Forward status: Pending (${r.toCongregationNameSnapshot})" to MaterialTheme.colorScheme.tertiary
        ForwardRequestStatus.ACCEPTED -> "Forward status: Accepted (${r.toCongregationNameSnapshot})" to MaterialTheme.colorScheme.primary
        ForwardRequestStatus.DECLINED -> "Forward status: Declined" to MaterialTheme.colorScheme.error
        ForwardRequestStatus.CANCELLED -> "Forward status: Cancelled" to MaterialTheme.colorScheme.secondary
    }
    Text(text, style = MaterialTheme.typography.bodySmall, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = color)
}

@Composable
private fun PublisherForwardStatusBadge(person: InterestedPerson, viewModel: PipelineViewModel) {
    val requestFlow = remember(person.id) { viewModel.publisherForwardRequestFor(person) }
    val request by requestFlow.collectAsStateWithLifecycle(initialValue = null)
    val r = request ?: return
    val (text, color) = when (r.status) {
        ForwardRequestStatus.PENDING -> "Forward status: Pending (${r.toPublisherNameSnapshot})" to MaterialTheme.colorScheme.tertiary
        ForwardRequestStatus.ACCEPTED -> "Forward status: Accepted (${r.toPublisherNameSnapshot})" to MaterialTheme.colorScheme.primary
        ForwardRequestStatus.DECLINED -> "Forward status: Declined" to MaterialTheme.colorScheme.error
        ForwardRequestStatus.CANCELLED -> "Forward status: Cancelled" to MaterialTheme.colorScheme.secondary
    }
    Text(text, style = MaterialTheme.typography.bodySmall, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = color)
}

/** The same create/edit form (spec's full Searching field list) for every
 * stage — spec: "the Publisher can directly add from Return Visit and Bible
 * Study Module... use the same entity as the Searching Fields." A brand-new
 * record ([existingPerson] null) is created with [PipelineStage] set to
 * whichever [stage] this dialog was opened from — "if it save under Return
 * Visit Module then the status will be automatically 'Return Visit'" — so
 * adding from the Bible Study screen skips straight to Bible Study without
 * a separate [MOVE TO...] step, same for Return Visit. Editing an existing
 * record ([existingPerson] non-null) never changes its stage here — [stage]
 * is unused in that path — a record's stage still only ever advances via
 * [MOVE TO RETURN VISIT]/[MOVE TO BIBLE STUDY] on [PipelinePersonDetailScreen]. */
@Composable
internal fun PipelinePersonDialog(
    existingPerson: InterestedPerson?,
    publisherPersonId: String,
    congregationId: String,
    currentPersonId: String,
    stage: PipelineStage,
    onSave: (InterestedPerson) -> Unit,
    onDismiss: () -> Unit,
    viewModel: PipelineViewModel,
    /** Find Location hand-off: coordinates the form should open with on a
     * brand-new record. Held only as form state — nothing is written until
     * the user saves — so opening this form never creates a record by
     * itself. Ignored when editing ([existingPerson] non-null). */
    initialCoordinates: CoordinatesValue? = null,
    /** Name read from a Find Location picture; prefills a brand-new record only (the duplicate check runs on it like any typed name). */
    initialName: String? = null,
    /** Coordinate tab hand-off: the Province / Municipality / Barangay already found for [initialCoordinates], so a brand-new record
     * opens with them filled in even offline (the form still looks them up again itself). Ignored when editing. */
    initialAddress: com.emfitsolutions.gopreach.data.repository.PhilippineAddressSelection? = null,
    /** Non-null shows the "ASSIGN PUBLISHER" picker (an authorized non-
     * Publisher creating a record); null means the record is simply owned by
     * [publisherPersonId] as before, with no assignment step. */
    assignablePublishers: List<Person>? = null,
    /** "Use Existing Record" of the duplicate warning: opens the existing person instead of creating another. Null hides that button (View Details is always offered). */
    onUseExisting: ((InterestedPerson) -> Unit)? = null,
) {
    var name by remember { mutableStateOf(existingPerson?.name ?: initialName.orEmpty().uppercase()) }
    var spouse by remember { mutableStateOf(existingPerson?.spouse.orEmpty()) }
    // "Place of Origin" — still stored in [InterestedPerson.address]; see that
    // field's doc comment. An older record whose only value lives in the
    // legacy separate placeOrigin field opens with that value instead of blank.
    var address by remember { mutableStateOf(existingPerson?.address.orEmpty().ifBlank { existingPerson?.placeOrigin.orEmpty() }) }
    var assignedPublisherId by remember { mutableStateOf(publisherPersonId) }
    var isSubmitted by remember { mutableStateOf(false) }
    var locationDetection by remember { mutableStateOf(LocationDetection.NONE) }
    var connectivityRetried by remember { mutableStateOf(false) }
    val handedAddress = initialAddress.takeIf { existingPerson == null }
    var province by remember { mutableStateOf(existingPerson?.province ?: handedAddress?.province) }
    var cityMunicipality by remember { mutableStateOf(existingPerson?.cityMunicipality ?: handedAddress?.cityMunicipality) }
    var barangay by remember { mutableStateOf(existingPerson?.barangay ?: handedAddress?.barangay) }
    var children by remember { mutableStateOf(existingPerson?.children.orEmpty()) }
    var religion by remember { mutableStateOf(existingPerson?.religion.orEmpty()) }
    var ageText by remember { mutableStateOf(existingPerson?.ageYears?.toString().orEmpty()) }
    var language by remember { mutableStateOf(existingPerson?.language.orEmpty()) }
    var literaturePlace by remember { mutableStateOf(existingPerson?.literaturePlace.orEmpty()) }
    var remarks by remember { mutableStateOf(existingPerson?.remarks.orEmpty()) }
    var notes by remember { mutableStateOf(existingPerson?.notes.orEmpty()) }
    var contact by remember { mutableStateOf(existingPerson?.contact.orEmpty()) }
    var gender by remember { mutableStateOf(existingPerson?.gender) }
    var image by remember { mutableStateOf(existingPerson?.primarySupportingImage) }
    val originalCoordinates = remember(existingPerson) {
        existingPerson?.takeIf { it.hasGpsLocation }?.let { CoordinatesValue(it.gpsLat!!, it.gpsLng!!, it.gpsAccuracy) }
    }
    var coordinates by remember { mutableStateOf(originalCoordinates ?: initialCoordinates.takeIf { existingPerson == null }) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    // "Visited By": a new record starts with the signed-in publisher's full name (filled in once it is known, never over
    // typed text); an edit shows what was saved (an older record without it stays blank, nothing is filled in).
    var visitedBy by remember { mutableStateOf(existingPerson?.visitedByNames.orEmpty()) }
    var visitedByStart by remember { mutableStateOf(existingPerson?.visitedByNames.orEmpty()) }
    var visitedByTyped by remember { mutableStateOf(existingPerson != null) }
    val signedInName by remember(currentPersonId) { viewModel.personName(currentPersonId) }.collectAsStateWithLifecycle(initialValue = null)
    LaunchedEffect(signedInName) {
        val n = signedInName?.trim().orEmpty()
        if (!visitedByTyped && n.isNotEmpty()) { visitedBy = n; visitedByStart = n }
    }

    // Possible duplicate person (a NEW record only): the server compares the combined name with the geographic evidence across Searching, Return Visit and
    // Bible Study. Checked once when the entry has settled (never again for unchanged data), and once more just before saving. Never blocks: the person decides.
    var dupMatches by remember { mutableStateOf<List<DuplicateMatch>>(emptyList()) }
    var dupChecking by remember { mutableStateOf(false) }
    var dupAcknowledged by remember { mutableStateOf(false) }
    var dupViewing by remember { mutableStateOf<DuplicateMatch?>(null) }
    val dupKey = listOf(name.trim().lowercase(), province, cityMunicipality, barangay, coordinates?.lat, coordinates?.lng).joinToString("|")
    LaunchedEffect(dupKey, dupAcknowledged) {
        if (existingPerson != null || dupAcknowledged) return@LaunchedEffect
        if (name.count { it.isLetter() } < 4) { dupMatches = emptyList(); return@LaunchedEffect }
        kotlinx.coroutines.delay(700)   // typing settles first
        dupChecking = true
        dupMatches = viewModel.possibleDuplicates(name, province, cityMunicipality, barangay, coordinates?.lat, coordinates?.lng, congregationId)
        dupChecking = false
    }

    // "It can be automatic if the publisher will capture the coordinates,
    // the system will automatically fill-up the City, Municipalities, Town
    // and barangay" — fires every time [coordinates] changes (a fresh
    // capture, a manual lat/lng entry, or an edit of either), skipping the
    // very first composition when it's just re-loading an existing record's
    // already-saved coordinates unchanged. Only overwrites a level the
    // reverse-geocode actually resolved, per resolveAddressLevels' own doc
    // comment — never clears a level the publisher already picked by hand.
    //
    // Province/Municipality/Barangay/coordinates are all optional — a failed
    // or unavailable lookup only changes [locationDetection] (which drives the
    // message under CURRENT ADDRESS), it never blocks saving.
    // Looks the Current Address up from [c] and fills Province, Municipality,
    // Barangay and City. Shared by the automatic fill (a new capture) and the
    // "Update the Current Address" button (the record's existing coordinates).
    suspend fun detectCurrentAddress(c: CoordinatesValue) {
        locationDetection = LocationDetection.RESOLVING
        val resolved = viewModel.resolveAddressLevels(c.lat, c.lng)
        if (resolved == null || (resolved.province == null && resolved.cityMunicipality == null && resolved.barangay == null)) {
            locationDetection = LocationDetection.FAILED
            return
        }
        resolved.province?.let { province = it }
        // A barangay left over from a different municipality would be wrong, so
        // when the municipality changes the barangay follows the new lookup
        // (blank if it couldn't be determined).
        if (resolved.cityMunicipality != null && resolved.cityMunicipality != cityMunicipality) barangay = resolved.barangay
        resolved.cityMunicipality?.let { cityMunicipality = it }
        resolved.barangay?.let { barangay = it }
        locationDetection = LocationDetection.DETECTED
    }

    LaunchedEffect(coordinates) {
        val c = coordinates
        if (c == null) {
            locationDetection = LocationDetection.NONE
            return@LaunchedEffect
        }
        if (c == originalCoordinates) return@LaunchedEffect
        detectCurrentAddress(c)
    }
    // Captured with no internet and the offline place data had nothing (or no barangay): the coordinates are kept, and the
    // Current Address is looked up again the moment the phone is back online — while this form is still open.
    val connectivity = org.koin.compose.koinInject<com.emfitsolutions.gopreach.data.sync.ConnectivityObserver>()
    LaunchedEffect(coordinates, connectivity) {
        val c = coordinates ?: return@LaunchedEffect
        if (c == originalCoordinates) return@LaunchedEffect
        connectivity.observe().collect { online ->
            val incomplete = locationDetection == LocationDetection.FAILED || (locationDetection == LocationDetection.DETECTED && barangay.isNullOrBlank())
            if (online && incomplete && !connectivityRetried) {
                connectivityRetried = true
                detectCurrentAddress(c)
            }
            if (!online) connectivityRetried = false
        }
    }
    val addressScope = rememberCoroutineScope()

    fun submit() {
        if (isSubmitted) return
        // An Unassigned House Holder needs only its name; every other field is optional.
        val unassignedHh = (existingPerson?.pipelineStage ?: stage) == PipelineStage.UNASSIGNED_HH
        val message = requiredFieldsMessage(
            "Name" to name.isNotBlank(),
            "Gender" to (unassignedHh || gender != null),
        )
        if (message != null) {
            errorMessage = message
            return
        }
        if (existingPerson == null && !dupAcknowledged) {
            // the final check, for records created by other people while this form was open
            isSubmitted = true
            addressScope.launch {
                val found = viewModel.possibleDuplicates(name, province, cityMunicipality, barangay, coordinates?.lat, coordinates?.lng, congregationId)
                isSubmitted = false
                if (found.isNotEmpty()) {
                    dupMatches = found
                    errorMessage = "Possible duplicate person detected. Review it below before saving."
                } else {
                    dupAcknowledged = true
                    submit()
                }
            }
            return
        }
        isSubmitted = true
        val coordinatesChanged = coordinates != originalCoordinates
        val now = System.currentTimeMillis()
        val base = existingPerson ?: InterestedPerson(
            publisherPersonId = if (assignablePublishers != null) assignedPublisherId else publisherPersonId,
            congregationId = congregationId,
            createdAt = now,
            createdByPersonId = currentPersonId,
            // "If it save under Return Visit Module then the status will be
            // automatically in 'Return Visit'" — a brand-new record starts
            // at whichever stage this dialog was opened from, not always
            // Searching.
            pipelineStage = stage,
            stageEnteredAt = now,
        )
        onSave(
            base.copy(
                name = name.trim(),
                gender = gender,
                spouse = spouse.trim().ifBlank { null },
                address = address.trim(),
                province = province,
                cityMunicipality = cityMunicipality,
                barangay = barangay,
                children = children.trim().ifBlank { null },
                religion = religion.trim().ifBlank { null },
                ageYears = ageText.toIntOrNull(),
                language = language.trim().ifBlank { null },
                literaturePlace = literaturePlace.trim().ifBlank { null },
                remarks = remarks.trim().ifBlank { null },
                notes = notes.trim().ifBlank { null },
                contact = contact.trim().ifBlank { null },
                supportingImages = listOfNotNull(image),
                gpsLat = coordinates?.lat,
                gpsLng = coordinates?.lng,
                gpsAccuracy = coordinates?.accuracyMeters ?: existingPerson?.gpsAccuracy.takeIf { !coordinatesChanged },
                gpsCapturedAt = if (coordinatesChanged) coordinates?.let { now } else existingPerson?.gpsCapturedAt,
                gpsCapturedBy = if (coordinatesChanged) coordinates?.let { currentPersonId } else existingPerson?.gpsCapturedBy,
                gpsUpdatedAt = if (coordinatesChanged) coordinates?.let { now } else existingPerson?.gpsUpdatedAt,
                visitedByNames = com.emfitsolutions.gopreach.domain.VisitedBy.toSave(visitedBy, existingPerson?.visitedByNames),
            ),
        )
        onDismiss()
    }

    FormDialog(
        onDismissRequest = onDismiss,
        title = if (existingPerson == null) "New ${stage.label()} Record" else "Edit Record",
        onConfirm = ::submit,
        confirmLabel = if (existingPerson == null) "Add" else "Save",
        errorMessage = errorMessage,
        maxContentHeight = 620.dp,
        hasUnsavedChanges = name != existingPerson?.name.orEmpty() || spouse != existingPerson?.spouse.orEmpty() ||
            address != existingPerson?.address.orEmpty() || province != existingPerson?.province ||
            cityMunicipality != existingPerson?.cityMunicipality || barangay != existingPerson?.barangay ||
            children != existingPerson?.children.orEmpty() || religion != existingPerson?.religion.orEmpty() ||
            ageText != existingPerson?.ageYears?.toString().orEmpty() ||
            language != existingPerson?.language.orEmpty() || literaturePlace != existingPerson?.literaturePlace.orEmpty() ||
            remarks != existingPerson?.remarks.orEmpty() || notes != existingPerson?.notes.orEmpty() || contact != existingPerson?.contact.orEmpty() ||
            gender != existingPerson?.gender || image != existingPerson?.primarySupportingImage ||
            coordinates != originalCoordinates || assignedPublisherId != publisherPersonId || visitedBy != visitedByStart,
    ) {
                // "Move the capture coordinates in the upper part of the
                // enrollment" — captured (or manually entered) first, so the
                // City/Municipality/Barangay dropdowns just below already
                // have a best-effort fill-up by the time the publisher
                // reaches them (see the LaunchedEffect above this dialog's
                // submit() for the reverse-geocode-and-fill logic).
                EditSectionHeader("Coordinates")
                CoordinatesEditorField(
                    coordinates = coordinates,
                    onChange = { coordinates = it },
                    viewModel = viewModel,
                    saved = originalCoordinates,
                    // A name read from the picture fills the Name only while it is still empty; typed text is never replaced.
                    onNameRead = { read -> if (name.isBlank()) name = read.uppercase() },
                    mapLabel = name,
                )

                // "CURRENT ADDRESS" — grouped in one container, kept visibly
                // apart from PLACE OF ORIGIN below. Every level is optional.
                CurrentAddressGroup(
                    province = province,
                    cityMunicipality = cityMunicipality,
                    barangay = barangay,
                    detection = locationDetection,
                    // Editing a record that already has coordinates: re-derive the address from them.
                    onUpdateFromCoordinates = if (existingPerson != null) coordinates?.let { c -> { addressScope.launch { detectCurrentAddress(c) }; Unit } } else null,
                    onChanged = { p, c, b -> province = p; cityMunicipality = c; barangay = b },
                )

                EditSectionHeader("Personal Information")
                OutlinedTextField(value = name, onValueChange = { name = it.uppercase() }, label = { Text("Name") }, singleLine = true, visualTransformation = VisualTransformation.None, modifier = Modifier.fillMaxWidth())
                if (existingPerson == null) {
                    DuplicateWarningPanel(
                        matches = dupMatches,
                        checking = dupChecking,
                        onView = { dupViewing = it },
                        onUseExisting = onUseExisting?.let { use ->
                            { m: DuplicateMatch ->
                                addressScope.launch {
                                    val existing = viewModel.observePerson(m.id).first()
                                    if (existing != null) { use(existing); onDismiss() } else errorMessage = "That record is not on this device yet. Try again after it syncs."
                                }
                                Unit
                            }
                        },
                        onContinue = { dupAcknowledged = true; dupMatches = emptyList(); errorMessage = null; submit() },
                        onCancel = onDismiss,
                    )
                    dupViewing?.let { DuplicateRecordDialog(it, currentPersonId, viewModel) { dupViewing = null } }
                }
                Row {
                    Gender.entries.forEach { g ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = gender == g, onClick = { gender = g })
                            Text(g.name.lowercase().replaceFirstChar { it.uppercase() })
                        }
                    }
                }
                OutlinedTextField(value = spouse, onValueChange = { spouse = it.uppercase() }, label = { Text("Spouse (optional)") }, singleLine = true, visualTransformation = VisualTransformation.None, modifier = Modifier.fillMaxWidth())
                // "Add a dropdown for City, Municipalities, Town Barangay...
                // The publisher will browse manually, however it can be
                // automatic if the publisher will capture the coordinates" —
                // manual browsing lives in [CurrentAddressGroup] above; the
                // automatic half is the LaunchedEffect(coordinates) earlier
                // in this function, which reverse-geocodes whatever was
                // captured/entered in the Coordinates section and fills
                // those three in, still fully editable afterward.
                // GpsLocationSection on the record's own detail screen (used
                // to *update* an already-saved record's location later) does
                // the same auto-fill independently.
                EditSectionHeader("Place of Origin")
                OutlinedTextField(value = address, onValueChange = { address = it.uppercase() }, label = { Text("Place of Origin (optional)") }, visualTransformation = VisualTransformation.None, modifier = Modifier.fillMaxWidth())

                EditSectionHeader("Other Details")
                OutlinedTextField(value = children, onValueChange = { children = it.uppercase() }, label = { Text("Children (optional)") }, visualTransformation = VisualTransformation.None, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = religion, onValueChange = { religion = it.uppercase() }, label = { Text("Religion (optional)") }, singleLine = true, visualTransformation = VisualTransformation.None, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = ageText, onValueChange = { ageText = it.filter { c -> c.isDigit() } }, label = { Text("Age (optional)") }, singleLine = true, visualTransformation = VisualTransformation.None, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = language, onValueChange = { language = it.uppercase() }, label = { Text("Language (optional)") }, singleLine = true, visualTransformation = VisualTransformation.None, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = literaturePlace, onValueChange = { literaturePlace = it.uppercase() }, label = { Text("Literature Place (optional)") }, singleLine = true, visualTransformation = VisualTransformation.None, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = remarks, onValueChange = { remarks = it }, label = { Text("Remarks (optional)") }, visualTransformation = VisualTransformation.None, modifier = Modifier.fillMaxWidth())
                NotesDropdown(notes) { notes = it }
                OutlinedTextField(value = contact, onValueChange = { contact = it }, label = { Text("Contact (optional)") }, singleLine = true, visualTransformation = VisualTransformation.None, modifier = Modifier.fillMaxWidth())

                EditSectionHeader("Visited By")
                VisitedByField(visitedBy) { visitedBy = it; visitedByTyped = true }

                // Hidden entirely while the Super Admin's "Allow Capture Image" is off; an image already saved on the record stays untouched.
                val allowCaptureImage by org.koin.compose.koinInject<com.emfitsolutions.gopreach.data.repository.AppSettingsRepository>().observe()
                    .let { flow -> remember(flow) { flow.map { it.allowCaptureImage } } }
                    .collectAsStateWithLifecycle(initialValue = false)
                if (allowCaptureImage) {
                    EditSectionHeader("Supporting Information")
                    SupportingImageSection(currentImage = image, onImageConfirmed = { image = it }, onClear = { image = null })
                }

                // "ASSIGN PUBLISHER" — only for an authorized non-Publisher
                // creating a new record. Optional: left on "None" the record
                // is saved unassigned (and stays eligible for the House
                // Holder Assignment module). Never defaults to the creator.
                if (existingPerson == null && assignablePublishers != null) {
                    EditSectionHeader("ASSIGN PUBLISHER")
                    AssignPublisherPicker(
                        publishers = assignablePublishers,
                        selectedId = assignedPublisherId,
                        onSelected = { assignedPublisherId = it },
                    )
                }

                if (existingPerson != null) {
                    val createdByName by remember(existingPerson.createdByPersonId) { viewModel.personName(existingPerson.createdByPersonId) }.collectAsStateWithLifecycle(initialValue = null)
                    val assignedName by remember(existingPerson.publisherPersonId) { viewModel.personName(existingPerson.publisherPersonId) }.collectAsStateWithLifecycle(initialValue = null)
                    EditSectionHeader("System Information")
                    ReadOnlyField("Record ID", existingPerson.id)
                    ReadOnlyField("Status", existingPerson.status.name)
                    ReadOnlyField("Stage", existingPerson.pipelineStage.label())
                    ReadOnlyField("Date Created", formatRecordTimestamp(existingPerson.createdAt))
                    ReadOnlyField("Date Updated", formatRecordTimestamp(existingPerson.updatedAt))
                    ReadOnlyField("Created By", createdByName ?: existingPerson.createdByPersonId)
                    ReadOnlyField("Assigned Publisher", assignedName ?: existingPerson.publisherPersonId)
                }
    }
}

/** How far the automatic Current Address lookup got — drives the message under
 * CURRENT ADDRESS ([NONE] shows nothing, e.g. before any coordinates exist or
 * when just re-opening a saved record). */
private enum class LocationDetection { NONE, RESOLVING, DETECTED, FAILED }

/** The "CURRENT ADDRESS" container: Province / Municipality / Barangay in one
 * bordered card, plus the automatic-detection status line. All three levels
 * are optional and manually editable whether or not detection worked. */
@Composable
private fun CurrentAddressGroup(
    province: String?,
    cityMunicipality: String?,
    barangay: String?,
    detection: LocationDetection,
    onUpdateFromCoordinates: (() -> Unit)?,
    onChanged: (province: String?, cityMunicipality: String?, barangay: String?) -> Unit,
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("CURRENT ADDRESS", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            when (detection) {
                LocationDetection.RESOLVING -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text("Detecting location…", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 8.dp))
                }
                LocationDetection.DETECTED -> {
                    Text("✓ Location detected automatically", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    if (barangay.isNullOrBlank()) {
                        Text("Barangay could not be determined. You may enter it manually.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                LocationDetection.FAILED -> Text(
                    "Location could not be determined. You may enter the Current Address manually.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LocationDetection.NONE -> Unit
            }
            if (onUpdateFromCoordinates != null) {
                ActionButton(ActionKind.Edit, onClick = onUpdateFromCoordinates, label = "Update the Current Address", enabled = detection != LocationDetection.RESOLVING, modifier = Modifier.fillMaxWidth())
            }
            com.emfitsolutions.gopreach.ui.components.PhilippineAddressPicker(
                province = province,
                cityMunicipality = cityMunicipality,
                barangay = barangay,
                onChanged = onChanged,
                allowManualEntry = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Single-select publisher dropdown for [PipelinePersonDialog]'s ASSIGN
 * PUBLISHER section; "None" clears the selection (blank id = unassigned). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AssignPublisherPicker(publishers: List<Person>, selectedId: String, onSelected: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val selectedName = publishers.firstOrNull { it.id == selectedId }?.fullName ?: "None (leave unassigned)"
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selectedName,
            onValueChange = {},
            readOnly = true,
            label = { Text("Assigned Publisher") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            visualTransformation = VisualTransformation.None,
            modifier = Modifier.fillMaxWidth().menuAnchor(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text("None (leave unassigned)") }, onClick = { onSelected(""); expanded = false })
            publishers.forEach { publisher ->
                DropdownMenuItem(text = { Text(publisher.fullName) }, onClick = { onSelected(publisher.id); expanded = false })
            }
        }
    }
    publishers.firstOrNull { it.id == selectedId }?.remarks?.trim()?.takeIf { it.isNotEmpty() }?.let {
        Text("Remarks: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (publishers.isEmpty()) {
        Text("No publishers available in this congregation.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Why the last GPS capture did not give a point — each has its own way out. */
private enum class CaptureProblem { NO_FIX, SERVICES_OFF, PERMISSION_DENIED }

/**
 * The record form's Coordinates section. Everything here only changes the form: nothing is saved (and no record is
 * created) until the person presses Add / Save, and the other fields they already typed are never touched — except the
 * Name, which a photo fills only while it is still empty.
 *
 * - Capture Coordinate / Choose Image (as in the Ministry Coordinates Tracker and Find Location): a camera or gallery
 *   picture is read on the phone (its GPS tags and any coordinates written in it); the person picks the right point.
 * - Use Current GPS: the phone's own fix, with its accuracy. Works with no internet; the Current Address is then filled
 *   from the bundled offline place data, or once the phone is back online.
 * - Enter Location Manually, Verify on Map, Use Saved Coordinates (undo a recapture), Clear.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun CoordinatesEditorField(
    coordinates: CoordinatesValue?,
    onChange: (CoordinatesValue?) -> Unit,
    viewModel: PipelineViewModel,
    /** The record's saved coordinates (null for a new record): offered back after a recapture. */
    saved: CoordinatesValue? = null,
    /** A name read from a picture; the form uses it only while its own Name is empty. */
    onNameRead: (String) -> Unit = {},
    /** Shown on the map pin when verifying. */
    mapLabel: String = "",
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var isCapturing by remember { mutableStateOf(false) }
    var showManualEntry by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<CaptureProblem?>(null) }
    var pickedFromPhoto by remember { mutableStateOf(false) }

    // A successful capture is applied straight away — no "Confirm" step. (The
    // Current Address is then detected from it by the form's own effect.)
    fun runCapture() {
        problem = null
        if (!viewModel.isLocationServicesEnabled()) { problem = CaptureProblem.SERVICES_OFF; return }
        isCapturing = true
        coroutineScope.launch {
            // The fix is fetched off the main thread by the location tracker, so the form never freezes while waiting.
            val result = runCatching { viewModel.captureCurrentLocation() }.getOrNull()
            isCapturing = false
            if (result == null) problem = CaptureProblem.NO_FIX
            else { pickedFromPhoto = false; onChange(CoordinatesValue(result.lat, result.lng, result.accuracyMeters)) }
        }
    }

    val permissionLauncher = rememberPermissionRequester() { granted ->
        if (granted) runCapture() else problem = CaptureProblem.PERMISSION_DENIED
    }
    fun startCapture() {
        if (viewModel.hasLocationPermission()) runCapture() else permissionLauncher.launch(AppPermission.LOCATION)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Capture Coordinate (camera) / Choose Image (gallery): read the point from a picture.
        com.emfitsolutions.gopreach.ui.screens.findlocation.CoordinateImageCapture(
            onPicked = { candidate, readName ->
                problem = null
                pickedFromPhoto = true
                onChange(CoordinatesValue(candidate.lat, candidate.lng, null))
                readName?.trim()?.takeIf { it.isNotEmpty() }?.let(onNameRead)
            },
        )
        when {
            isCapturing -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp).size(24.dp), strokeWidth = 2.dp)
                Text("Getting current location… you can keep filling in the form.")
            }
            coordinates != null -> OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("✓ Coordinates captured", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text("Latitude: ${"%.6f".format(coordinates.lat)}", style = MaterialTheme.typography.bodyMedium)
                    Text("Longitude: ${"%.6f".format(coordinates.lng)}", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        when {
                            coordinates.accuracyMeters != null -> "GPS accuracy: ± ${coordinates.accuracyMeters.toInt()} meters"
                            pickedFromPhoto -> "Read from a picture — no GPS accuracy"
                            else -> "No GPS accuracy"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (coordinates.accuracyMeters != null && coordinates.accuracyMeters <= 30f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (coordinates.accuracyMeters != null && coordinates.accuracyMeters > 50f) Text(
                        "The accuracy is low. Move into the open and use the GPS again if this point looks wrong.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    )
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { com.emfitsolutions.gopreach.ui.components.openCoordinatesInMaps(context, coordinates.lat, coordinates.lng, mapLabel.ifBlank { "Householder" }) }) { Text("Verify on Map") }
                        OutlinedButton(onClick = { startCapture() }) { Text("Recapture GPS") }
                        if (saved != null && saved != coordinates) OutlinedButton(onClick = { pickedFromPhoto = false; onChange(saved) }) { Text("Use Saved Coordinates") }
                        OutlinedButton(onClick = { onChange(null) }, colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Clear") }
                    }
                }
            }
            else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { startCapture() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.LocationOn, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                    Text("Use Current GPS")
                }
                if (saved != null) OutlinedButton(onClick = { onChange(saved) }, modifier = Modifier.fillMaxWidth()) { Text("Use Saved Coordinates") }
                OutlinedButton(onClick = { showManualEntry = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                    Text("Enter Location Manually")
                }
            }
        }
        when (problem) {
            CaptureProblem.SERVICES_OFF -> Column {
                Text("Location (GPS) is turned off on this phone, so no coordinates can be captured.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = {
                    runCatching { context.startActivity(android.content.Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                }) { Text("Turn on Location") }
            }
            CaptureProblem.PERMISSION_DENIED -> Column {
                Text("Location permission was denied, so coordinates could not be captured. You may read them from a picture, or enter them manually.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = {
                    runCatching {
                        context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null)))
                    }
                }) { Text("Open App Settings") }
            }
            CaptureProblem.NO_FIX -> Text(
                "Could not get a GPS fix. Move into the open and try again, read the point from a picture, or enter it manually.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
            )
            null -> Unit
        }
    }
    if (showManualEntry) {
        ManualCoordinatesDialog(initial = coordinates, onConfirm = { pickedFromPhoto = false; onChange(it); showManualEntry = false }, onDismiss = { showManualEntry = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PipelinePersonDetailScreen(
    person: InterestedPerson,
    currentPersonId: String,
    congregationName: String,
    stage: PipelineStage,
    canManageAllVisitHistory: Boolean = false,
    /** Whether Delete may offer a permanent delete (it always offers Move to Inactive). */
    canPermanentlyDelete: Boolean = false,
    onBack: () -> Unit,
    viewModel: PipelineViewModel,
) {
    // Bug fix: startVisitSync() returns a cold Flow (a callbackFlow wrapping
    // the actual Firestore listener registration) — calling it without
    // collecting is a no-op, the listener never actually registers. Must be
    // .collect()ed to do anything.
    LaunchedEffect(person.id) { viewModel.startVisitSync(person.id).collect {} }
    val visitsFlow = remember(person.id) { viewModel.visitsFor(person.id) }
    val visits by visitsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val livePersonFlow = remember(person.id) {
        viewModel.observePerson(person.id).map { it ?: person }
    }
    val livePerson by livePersonFlow.collectAsStateWithLifecycle(initialValue = person)
    var showAddVisit by remember { mutableStateOf(false) }
    var showBinChoice by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showForwardDialog by remember { mutableStateOf(false) }
    var showForwardToPublisherDialog by remember { mutableStateOf(false) }
    var selectedVisit by remember { mutableStateOf<Visit?>(null) }
    var pendingEditVisit by remember { mutableStateOf<Visit?>(null) }
    var pendingDeleteVisit by remember { mutableStateOf<Visit?>(null) }
    // "Add Reverse Status Movement" — a tapped Move-to button only *requests*
    // the change here; the actual advanceStage() call waits for the
    // confirmation dialog below (see [pendingStageChange]'s own AlertDialog).
    var pendingStageChange by remember { mutableStateOf<PipelineStage?>(null) }
    var showRecordReport by remember { mutableStateOf(false) }
    // Export this one record: offered only when it is the person's own, or (for an FS Group officer) their group's.
    val recordsVm: com.emfitsolutions.gopreach.ui.screens.householders.HouseholderRecordsViewModel = org.koin.compose.viewmodel.koinViewModel()
    val recordAccess by remember(currentPersonId, livePerson.congregationId) {
        recordsVm.access(currentPersonId, com.emfitsolutions.gopreach.domain.HouseholderRecordAccess.Mode.GROUP, livePerson.congregationId)
    }.collectAsStateWithLifecycle(initialValue = com.emfitsolutions.gopreach.domain.HouseholderRecordAccess.own(currentPersonId))
    val canExportRecord = recordAccess.allows(livePerson)
    if (showRecordReport && canExportRecord) {
        HouseholderReportScreen(
            currentPersonId = currentPersonId,
            congregationId = livePerson.congregationId,
            mode = recordAccess.mode,
            onClose = { showRecordReport = false },
            initialScope = com.emfitsolutions.gopreach.data.report.HouseholderExportScope.SELECTED_HOUSEHOLDERS,
            initialHouseholderIds = setOf(livePerson.id),
        )
    }
    val dateFormat = remember { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }
    // Spec §44 — Visit History rows show the recorded date and time
    // together, compactly, e.g. "Sep 23, 2026 · 5:55 PM".
    val visitDateTimeFormat = remember { SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.getDefault()) }
    val sortedVisits = remember(visits) { visits.sortedByDescending { it.visitDate } }
    val createdByName by remember(livePerson.createdByPersonId) { viewModel.personName(livePerson.createdByPersonId) }.collectAsStateWithLifecycle(initialValue = null)
    val assignedPublisherName by remember(livePerson.publisherPersonId) { viewModel.personName(livePerson.publisherPersonId) }.collectAsStateWithLifecycle(initialValue = null)
    val forwardRequestFlow = remember(livePerson.pendingForwardRequestId) { viewModel.forwardRequestFor(livePerson) }
    val forwardRequest by forwardRequestFlow.collectAsStateWithLifecycle(initialValue = null)
    val publisherForwardRequestFlow = remember(livePerson.pendingPublisherForwardRequestId) { viewModel.publisherForwardRequestFor(livePerson) }
    val publisherForwardRequest by publisherForwardRequestFlow.collectAsStateWithLifecycle(initialValue = null)
    val showToast = rememberActionToast()

    // "Territory Map Return Visit Permissions" — opening this screen for a
    // record another Publisher owns (only possible via the Territory Map;
    // every other route into this screen already scopes to the caller's own
    // records) never grants edit/delete rights over the *parent* record
    // itself, only View + (for Return Visit) Add Visit History. A Bible
    // Study is stricter still: [canAddVisit] below excludes it entirely
    // unless [isOwner] — this permission is never shared with Bible Study,
    // per that spec's own explicit exclusion. [canManageAllVisitHistory] is
    // the pre-existing Super-Admin override (SuperAdminInterestedRecordsScreen)
    // and always wins regardless of stage/ownership. A hidden/disabled
    // button is never the real enforcement — see docs/legacy-firebase/firestore.rules'
    // `interestedPeople`/`visits` rules for the actual one; this only keeps
    // the UI from offering an action the backend would reject anyway.
    val isOwner = currentPersonId == livePerson.publisherPersonId
    val canManageParent = isOwner || canManageAllVisitHistory
    val canAddVisit = when (stage) {
        PipelineStage.SEARCHING -> true
        PipelineStage.BIBLE_STUDY -> canManageParent
        PipelineStage.RETURN_VISIT -> true
        PipelineStage.UNASSIGNED_HH -> canManageParent
    }

    if (showBinChoice) {
        RecycleBinChoiceDialog(
            recordLabel = livePerson.name,
            canDeletePermanently = canPermanentlyDelete,
            onRestore = { viewModel.setStatus(livePerson, RecordStatus.ACTIVE, currentPersonId); showBinChoice = false; showToast("\"${livePerson.name}\" restored.") },
            onDeletePermanently = { viewModel.permanentlyDelete(livePerson, currentPersonId); showBinChoice = false; onBack() },
            onDismiss = { showBinChoice = false },
        )
    }
    if (showDeleteDialog) {
        DeleteChoiceDialog(
            recordLabel = livePerson.name,
            canPermanentlyDelete = canPermanentlyDelete,
            onDismiss = { showDeleteDialog = false },
            onMoveToInactive = { viewModel.setStatus(livePerson, RecordStatus.INACTIVE, currentPersonId); showDeleteDialog = false; onBack() },
            onDeletePermanently = { viewModel.permanentlyDelete(livePerson, currentPersonId); showDeleteDialog = false; onBack() },
            binName = "Recycle Bin",
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(livePerson.name) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } },
                actions = {
                    // House Holder Records report of this one record: only for a record inside the person's Householder Records access.
                    if (canExportRecord) {
                        IconButton(onClick = { showRecordReport = true }) { Icon(Icons.Rounded.PictureAsPdf, contentDescription = "Export / Print this record") }
                    }
                    // "The Edit Return Visit button must not be available to
                    // Publisher B" — only the record's own owner (or the
                    // Super-Admin override) ever sees this, regardless of
                    // stage.
                    if (canManageParent) {
                        ActionIconButton(ActionKind.Edit, onClick = { showEditDialog = true }, contentDescription = "Edit")
                        // Delete lives here, inside the details, and asks first. A record already moved to Inactive offers Reactivate instead.
                        if (livePerson.status == RecordStatus.ACTIVE) {
                            ActionIconButton(ActionKind.Delete, onClick = { showDeleteDialog = true }, contentDescription = "Delete")
                        } else {
                            IconButton(onClick = { showBinChoice = true }) { Icon(Icons.Rounded.RestoreFromTrash, contentDescription = "Restore or delete permanently") }
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            // "Add Visit" only applies once there's an actual visit history to
            // keep — Searching has none yet (spec's own module description).
            if (canAddVisit) {
                ActionButton(ActionKind.Add, onClick = { showAddVisit = true }, label = "Log Visit")
            }
        },
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // "If necessary, display the parent record as: Return Visit —
            // View Only" — shown once, above every section, whenever the
            // signed-in Publisher isn't this record's owner.
            if (!canManageParent) {
                item {
                    Text(
                        "${stage.fullLabel()} — View Only",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            // Street View and the map right under the record's name: no scrolling down to the Location section to find them.
            item {
                val quickContext = androidx.compose.ui.platform.LocalContext.current
                val where = livePerson.validCoordinates()
                if (where != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        ActionButton(ActionKind.Map, onClick = { com.emfitsolutions.gopreach.ui.components.openStreetViewExternally(quickContext, where.first, where.second) }, label = "Street View", modifier = Modifier.weight(1f))
                        ActionButton(ActionKind.Map, onClick = { com.emfitsolutions.gopreach.ui.components.openCoordinatesInMaps(quickContext, where.first, where.second, livePerson.name) }, label = "Show Map", modifier = Modifier.weight(1f))
                    }
                } else {
                    Text("No saved location, so Street View and the map are not available. Edit the record to capture its coordinates.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item {
                EditSectionHeader("Personal Information")
                Text("Name: ${livePerson.name}", style = MaterialTheme.typography.bodyMedium)
                // "House Holder Visit History" spec §5/§20 — the current
                // status shown prominently alongside the rest of the
                // personal information, using the exact same PipelineStage
                // this screen is already scoped to (never a second,
                // independently-tracked status value).
                Text("Status: ${stage.fullLabel()}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                // "Assigned Publisher: Publisher A" — the record's owner,
                // shown to every viewer (Territory Map's whole point is
                // letting another Publisher see whose record this is), never
                // implied to change just because someone else opened it.
                Text("Assigned Publisher: ${assignedPublisherName ?: "—"}", style = MaterialTheme.typography.bodyMedium)
                val assignedRemarks by remember(livePerson.publisherPersonId) { viewModel.personRemarks(livePerson.publisherPersonId) }.collectAsStateWithLifecycle(initialValue = null)
                assignedRemarks?.let { Text("Publisher Remarks: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Text("Visited By: ${com.emfitsolutions.gopreach.domain.VisitedBy.stored(livePerson.visitedByNames) ?: "—"}", style = MaterialTheme.typography.bodyMedium)
                Text("Gender: ${livePerson.gender?.name?.lowercase()?.replaceFirstChar { it.uppercase() } ?: "—"}", style = MaterialTheme.typography.bodyMedium)
                Text("Spouse: ${livePerson.spouse ?: "—"}", style = MaterialTheme.typography.bodyMedium)
                // "Although the filter is simplified... the record must
                // still contain and display: Province / Municipality/City /
                // Barangay / Complete Address" (spec §3) — the same
                // structured fields [address] already sits alongside, shown
                // explicitly here rather than only ever driving the address
                // picker/filters behind the scenes.
                Text("Place of Origin: ${livePerson.address.ifBlank { "—" }}", style = MaterialTheme.typography.bodyMedium)
                // Records saved before the "Address → Place of Origin" rename
                // may carry a separate legacy Place Origin value; keep it
                // visible rather than silently hiding stored data.
                livePerson.placeOrigin?.takeIf { it.isNotBlank() && it != livePerson.address }?.let {
                    Text("Previously Recorded Place Origin: $it", style = MaterialTheme.typography.bodyMedium)
                }
                Text("CURRENT ADDRESS", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
                Text("Province: ${livePerson.province ?: "—"}", style = MaterialTheme.typography.bodyMedium)
                Text("Municipality/City: ${livePerson.cityMunicipality ?: "—"}", style = MaterialTheme.typography.bodyMedium)
                Text("Barangay: ${livePerson.barangay ?: "—"}", style = MaterialTheme.typography.bodyMedium)
                Text("Children: ${livePerson.children ?: "—"}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                Text("Religion: ${livePerson.religion ?: "—"}", style = MaterialTheme.typography.bodyMedium)
                Text("Age: ${livePerson.ageYears ?: "—"}", style = MaterialTheme.typography.bodyMedium)
                Text("Language: ${livePerson.language ?: "—"}", style = MaterialTheme.typography.bodyMedium)
                Text("Literature Place: ${livePerson.literaturePlace ?: "—"}", style = MaterialTheme.typography.bodyMedium)
                Text("Congregation: $congregationName", style = MaterialTheme.typography.bodyMedium)
                Text("Contact: ${livePerson.contact?.takeIf { it.isNotBlank() } ?: "—"}", style = MaterialTheme.typography.bodyMedium)
                Text("Remarks: ${livePerson.remarks ?: "—"}", style = MaterialTheme.typography.bodyMedium)
                SupportingImagePreview(livePerson.primarySupportingImage)
            }
            item {
                EditSectionHeader("Location", modifier = Modifier.padding(top = 16.dp))
                GpsLocationSection(person = livePerson, currentPersonId = currentPersonId, canEdit = canManageParent, viewModel = viewModel)
            }
            item {
                EditSectionHeader("Notes", modifier = Modifier.padding(top = 16.dp))
                Text(livePerson.notes ?: "No notes recorded.", style = MaterialTheme.typography.bodyMedium)
            }
            // Stage-advance / Forward actions — Searching module's spec:
            // "Every record saved were having a button next to their names
            // [MOVE TO RETURN VISIT MODULE, FORWARD TO OTHER CONGREGATION]".
            // "FORWARD TO OTHER CONGREGATION" (same [ForwardRequest] flow) is
            // offered at every stage; "FORWARD TO OTHER PUBLISHER" only at
            // Return Visit/Bible Study, per spec. Stacked full-width buttons
            // (not side-by-side) — two long labels in one Row used to overflow
            // past the screen edge on a normal phone width, which read as
            // "not presentable." "Territory Map Return Visit Permissions" —
            // every action here changes the *parent* record (status, owner,
            // congregation), so none of it is offered to a Publisher who
            // isn't this record's owner; they only ever get View + Add Visit
            // History (see [canAddVisit]/the FAB above).
            if (canManageParent) {
                item {
                    EditSectionHeader("Actions", modifier = Modifier.padding(top = 16.dp))
                    PipelineActionButtons(
                        stage = livePerson.pipelineStage,
                        isAssigned = livePerson.publisherPersonId.isNotBlank(),
                        forwardRequest = forwardRequest,
                        publisherForwardRequest = publisherForwardRequest,
                        onAdvanceStage = { newStage -> pendingStageChange = newStage },
                        onShowForwardDialog = { showForwardDialog = true },
                        onShowForwardToPublisherDialog = { showForwardToPublisherDialog = true },
                        onCancelForward = {
                            viewModel.cancelForward(forwardRequest!!, currentPersonId)
                            showToast("Forward request cancelled.")
                        },
                        onCancelPublisherForward = {
                            viewModel.cancelPublisherForward(publisherForwardRequest!!, currentPersonId)
                            showToast("Forward request cancelled.")
                        },
                    )
                }
            }
            run {
                item { EditSectionHeader("System Information", modifier = Modifier.padding(top = 16.dp))
                    Text("Date Created: ${formatRecordTimestamp(livePerson.createdAt)}", style = MaterialTheme.typography.bodyMedium)
                    Text("Date Updated: ${formatRecordTimestamp(livePerson.updatedAt)}", style = MaterialTheme.typography.bodyMedium)
                    Text("Created By: ${createdByName ?: "—"}", style = MaterialTheme.typography.bodyMedium)
                }
                item { EditSectionHeader("Visit History", modifier = Modifier.padding(top = 16.dp)) }
                if (sortedVisits.isEmpty()) {
                    item { Text("No visits logged yet.", style = MaterialTheme.typography.bodySmall) }
                }
                itemsIndexed(sortedVisits, key = { _, visit -> visit.id }) { index, visit ->
                    Card(modifier = Modifier.fillMaxWidth().clickable { selectedVisit = visit }) {
                        Row(modifier = Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(visitDateTimeFormat.format(Date(visit.visitDate)), style = MaterialTheme.typography.titleSmall)
                                    if (index == 0) Text("  •  Latest", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                                Text(visit.outcome.name.replace('_', ' '), style = MaterialTheme.typography.bodySmall)
                                if (visit.topicDiscussed != null) Text("Remarks/Topic: ${visit.topicDiscussed}", style = MaterialTheme.typography.bodySmall)
                                val visitorName by remember(visit.publisherPersonId) { viewModel.personName(visit.publisherPersonId) }.collectAsStateWithLifecycle(initialValue = null)
                                Text("${stage.visitorLabel()}: ${com.emfitsolutions.gopreach.domain.VisitedBy.stored(visit.visitedByNames) ?: visitorName ?: "—"}", style = MaterialTheme.typography.bodySmall)
                                val recordedByName by remember(visit.createdByPersonId) { viewModel.personName(visit.createdByPersonId) }.collectAsStateWithLifecycle(initialValue = null)
                                Text("Recorded by: ${recordedByName ?: "—"}", style = MaterialTheme.typography.bodySmall)
                                if (visit.hasVisitLocation) {
                                    ClickableCoordinatesText(lat = visit.visitLat!!, lng = visit.visitLng!!, style = MaterialTheme.typography.bodySmall, prefix = "Coordinates: ")
                                } else {
                                    Text("Coordinates: Not available", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            // "Each Publisher may edit or delete only the Visit
                            // History entries that they personally created"
                            // (spec §8) for a Return Visit/Searching record —
                            // a hidden button isn't the real enforcement (see
                            // saveVisit/deleteVisit's own doc comments for the
                            // backstop check, and docs/legacy-firebase/firestore.rules for the
                            // actual one), but another Publisher's entry shows
                            // no action controls at all rather than a
                            // disabled one, per spec §17. "Territory Map
                            // Return Visit Permissions" spec §3/§7 — a Bible
                            // Study has no such per-entry ownership: only that
                            // record's own enrolled Publisher may touch *any*
                            // of its visit history, regardless of who
                            // actually logged each entry.
                            val canManageThisVisit = canManageAllVisitHistory ||
                                if (stage == PipelineStage.BIBLE_STUDY) isOwner else visit.createdByPersonId == currentPersonId
                            if (canManageThisVisit) {
                                Row {
                                    ActionIconButton(ActionKind.Edit, onClick = { pendingEditVisit = visit }, contentDescription = "Edit visit")
                                    ActionIconButton(ActionKind.Delete, onClick = { pendingDeleteVisit = visit }, contentDescription = "Delete visit")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    selectedVisit?.let { visit ->
        // Same per-entry ownership rule as the row's own Edit/Delete icons
        // (see their own comment above): a Bible Study's entire visit
        // history is owner-only, a Return Visit's is per-entry-creator-only,
        // and the Super-Admin override always wins either way.
        val canManageThisVisit = canManageAllVisitHistory ||
            if (stage == PipelineStage.BIBLE_STUDY) isOwner else visit.createdByPersonId == currentPersonId
        VisitDetailDialog(
            visit = visit,
            stage = stage,
            dateFormat = dateFormat,
            canEdit = canManageThisVisit,
            onEdit = { selectedVisit = null; pendingEditVisit = visit },
            onDelete = { selectedVisit = null; pendingDeleteVisit = visit },
            onDismiss = { selectedVisit = null },
            viewModel = viewModel,
        )
    }

    val signedInName by remember(currentPersonId) { viewModel.personName(currentPersonId) }.collectAsStateWithLifecycle(initialValue = null)
    if (showAddVisit) {
        AddVisitDialog(
            existingVisit = null,
            defaultVisitedBy = signedInName,
            interestedPersonId = person.id,
            // "The new Return Visit history must automatically record:
            // Visited By: Publisher B" — the Publisher actually logging this
            // visit, never the parent record's own owner (that would be
            // [person.publisherPersonId], wrong for exactly the cross-
            // Publisher case this feature exists for).
            publisherPersonId = currentPersonId,
            currentPersonId = currentPersonId,
            stage = stage,
            onSave = {
                viewModel.saveVisit(it, currentPersonId, canManageAllVisitHistory, stage, livePerson.publisherPersonId)
                showToast("Visit logged.")
            },
            onDismiss = { showAddVisit = false },
        )
    }

    val toEditVisit = pendingEditVisit
    if (toEditVisit != null) {
        AddVisitDialog(
            existingVisit = toEditVisit,
            interestedPersonId = person.id,
            // Irrelevant for an edit — existingVisit != null preserves its
            // own already-stored publisherPersonId unchanged (see
            // AddVisitDialog's own submit()).
            publisherPersonId = toEditVisit.publisherPersonId,
            currentPersonId = currentPersonId,
            stage = stage,
            onSave = {
                viewModel.saveVisit(it, currentPersonId, canManageAllVisitHistory, stage, livePerson.publisherPersonId, existingVisit = toEditVisit)
                showToast("Visit updated.")
            },
            onDismiss = { pendingEditVisit = null },
        )
    }

    // "Delete (Permanently)" — deleteVisit has always been a real, hard
    // delete (Visit carries no RecordStatus/inactive concept to soft-delete
    // into); this was previously wired straight to the trash icon with no
    // confirmation at all, so a stray tap wiped a Visit History entry with
    // zero chance to back out. A confirmation now guards it, matching every
    // other permanent-delete flow in this app.
    val toDeleteVisit = pendingDeleteVisit
    if (toDeleteVisit != null) {
        AlertDialog(
            properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = true),
            onDismissRequest = { pendingDeleteVisit = null },
            title = { Text("Delete Visit?") },
            text = { Text("This will permanently delete the visit logged on ${dateFormat.format(Date(toDeleteVisit.visitDate))}. This cannot be undone.") },
            confirmButton = {
                ActionButton(ActionKind.Delete, onClick = {
                    viewModel.deleteVisit(person.id, toDeleteVisit, currentPersonId, canManageAllVisitHistory, stage, livePerson.publisherPersonId)
                    showToast("Visit deleted.")
                    pendingDeleteVisit = null
                }, label = "Delete")
            },
            dismissButton = { ActionButton(ActionKind.Cancel, onClick = { pendingDeleteVisit = null }, label = "Cancel") },
        )
    }

    // "Add Reverse Status Movement" — one confirmation dialog for every
    // stage move, forward or backward: "Move Bible Study to Return Visit?"
    // / "This record will be moved from Bible Study to Return Visit. Do you
    // want to continue?" for a forward move, and the spec's own "moved
    // back" wording for a backward one. Confirming reuses the exact same
    // advanceStage() the forward-only flow already used — see that
    // function's own doc comment for why nothing about the underlying
    // status-change/history/module-sync logic needed to change at all.
    val toStage = pendingStageChange
    if (toStage != null) {
        val movingBackward = toStage == livePerson.pipelineStage.previousStage()
        AlertDialog(
            properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = true),
            onDismissRequest = { pendingStageChange = null },
            title = { Text("Move ${livePerson.pipelineStage.fullLabel()} to ${toStage.fullLabel()}?") },
            text = {
                Text(
                    if (movingBackward) {
                        "This record will be moved back from ${livePerson.pipelineStage.fullLabel()} to ${toStage.fullLabel()}. Do you want to continue?"
                    } else {
                        "This record will be moved from ${livePerson.pipelineStage.fullLabel()} to ${toStage.fullLabel()}. Do you want to continue?"
                    },
                )
            },
            confirmButton = {
                ActionButton(ActionKind.Save, onClick = {
                    val fromLabel = livePerson.pipelineStage.fullLabel()
                    viewModel.advanceStage(livePerson, toStage, currentPersonId)
                    showToast("Status successfully changed from $fromLabel to ${toStage.fullLabel()}.")
                    pendingStageChange = null
                }, label = "Confirm")
            },
            dismissButton = { ActionButton(ActionKind.Cancel, onClick = { pendingStageChange = null }, label = "Cancel") },
        )
    }

    if (showEditDialog) {
        PipelinePersonDialog(
            existingPerson = livePerson,
            publisherPersonId = person.publisherPersonId,
            congregationId = livePerson.congregationId,
            currentPersonId = currentPersonId,
            // Irrelevant for an edit (existingPerson != null short-circuits
            // the new-record construction below) — passed only because
            // this stage-aware dialog now always needs one.
            stage = stage,
            onSave = { viewModel.save(it); showToast("Record saved.") },
            onDismiss = { showEditDialog = false },
            viewModel = viewModel,
        )
    }

    if (showForwardDialog) {
        ForwardToCongregationDialog(
            person = livePerson,
            ownCongregationName = congregationName,
            currentPersonId = currentPersonId,
            onDismiss = { showForwardDialog = false },
            viewModel = viewModel,
        )
    }

    if (showForwardToPublisherDialog) {
        ForwardToPublisherDialog(
            person = livePerson,
            currentPersonId = currentPersonId,
            onDismiss = { showForwardToPublisherDialog = false },
            viewModel = viewModel,
        )
    }
}

/** The Actions section's buttons — stacked full-width, each with a leading
 * icon and a mixed-case label, rather than the previous side-by-side
 * ALL-CAPS buttons ("FORWARD TO OTHER CONGREGATION" next to "FORWARD TO
 * OTHER PUBLISHER" in one Row) that overflowed past the screen edge on a
 * normal phone width. */
@Composable
private fun PipelineActionButtons(
    stage: PipelineStage,
    forwardRequest: ForwardRequest?,
    publisherForwardRequest: PublisherForwardRequest?,
    onAdvanceStage: (PipelineStage) -> Unit,
    onShowForwardDialog: () -> Unit,
    onShowForwardToPublisherDialog: () -> Unit,
    onCancelForward: () -> Unit,
    onCancelPublisherForward: () -> Unit,
    /** The record has a publisher (an Unassigned House Holder can only leave its list once it has one). */
    isAssigned: Boolean = true,
) {
    val iconModifier = Modifier.size(18.dp).padding(end = 8.dp)
    if (stage == PipelineStage.UNASSIGNED_HH) {
        // An Unassigned House Holder goes to Searching, Return Visit or Bible Study, and only after it is assigned to a publisher
        // (Publisher Assignment, by the FS Group's Overseer, Servant or Assistant). The server refuses the move otherwise too.
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!isAssigned) Text(
                "Assign this House Holder to a publisher first (Publisher Assignment). Then it can be moved to Searching, Return Visit or Bible Study.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            PipelineStage.ministry.forEach { target ->
                Button(onClick = { onAdvanceStage(target) }, enabled = isAssigned, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = iconModifier)
                    Text("Move to ${target.label()}")
                }
            }
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // "Add Reverse Status Movement" — Searching only ever offers the
        // forward move (nothing precedes it); Bible Study only the backward
        // one (nothing follows it); Return Visit is the one stage with
        // both, per the spec's own table:
        //   Searching Interested Person -> Return Visit
        //   Return Visit -> Searching Interested Person OR Bible Study
        //   Bible Study -> Return Visit
        // Never a direct Searching<->Bible Study jump — nextStage()/
        // previousStage() only ever return the immediately adjacent stage.
        val nextStage = stage.nextStage()
        val previousStage = stage.previousStage()
        if (nextStage != null) {
            Button(onClick = { onAdvanceStage(nextStage) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = iconModifier)
                Text("Move to ${nextStage.label()}")
            }
        }
        if (previousStage != null) {
            OutlinedButton(onClick = { onAdvanceStage(previousStage) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = iconModifier)
                Text("Move to ${previousStage.label()}")
            }
        }
        OutlinedButton(
            onClick = onShowForwardDialog,
            enabled = forwardRequest?.status != ForwardRequestStatus.PENDING,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = iconModifier)
            Text("Forward to Other Congregation")
        }
        // "Use the same logic in transferring to other publisher in Return
        // Visit and Bible Study" — Searching now offers the exact same
        // "Forward to Other Publisher" flow (receiving publisher accepts/
        // declines, no Service Overseer step) Return Visit/Bible Study
        // already had; forwardToPublisher()/the receiving side's accept
        // flow were already entirely stage-agnostic (never reads or
        // assumes pipelineStage), so this was purely a UI gate, not a data-
        // layer change.
        OutlinedButton(
            onClick = onShowForwardToPublisherDialog,
            enabled = publisherForwardRequest?.status != ForwardRequestStatus.PENDING,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.AutoMirrored.Rounded.Forward, contentDescription = null, modifier = iconModifier)
            Text("Forward to Other Publisher")
        }
        ForwardStatusLine(forwardRequest, onCancel = onCancelForward)
        PublisherForwardStatusLine(publisherForwardRequest, onCancel = onCancelPublisherForward)
    }
}

@Composable
private fun ForwardStatusLine(r: ForwardRequest?, onCancel: () -> Unit) {
    if (r == null) return
    Text(
        when (r.status) {
            ForwardRequestStatus.PENDING -> "Forward to congregation: Pending — sent to ${r.toCongregationNameSnapshot}"
            ForwardRequestStatus.ACCEPTED -> "Forward to congregation: Accepted by ${r.toCongregationNameSnapshot} — assigned to ${r.assignedToPublisherNameSnapshot ?: "—"}"
            ForwardRequestStatus.DECLINED -> "Forward to congregation: Declined by ${r.toCongregationNameSnapshot}"
            ForwardRequestStatus.CANCELLED -> "Forward to congregation: Cancelled"
        },
        style = MaterialTheme.typography.bodySmall,
    )
    // "Add a cancel request to all transfer[s]... applicable if the process
    // is not yet accepted by the receiving user" — only offered while the
    // receiving Service Overseer hasn't acted on it yet.
    if (r.status == ForwardRequestStatus.PENDING) {
        TextButton(onClick = onCancel, contentPadding = PaddingValues(0.dp)) { Text("Cancel Request") }
    }
}

@Composable
private fun PublisherForwardStatusLine(r: PublisherForwardRequest?, onCancel: () -> Unit) {
    if (r == null) return
    Text(
        when (r.status) {
            ForwardRequestStatus.PENDING -> "Forward to publisher: Pending — sent to ${r.toPublisherNameSnapshot}"
            ForwardRequestStatus.ACCEPTED -> "Forward to publisher: Accepted by ${r.toPublisherNameSnapshot}"
            ForwardRequestStatus.DECLINED -> "Forward to publisher: Declined by ${r.toPublisherNameSnapshot}"
            ForwardRequestStatus.CANCELLED -> "Forward to publisher: Cancelled"
        },
        style = MaterialTheme.typography.bodySmall,
    )
    if (r.status == ForwardRequestStatus.PENDING) {
        TextButton(onClick = onCancel, contentPadding = PaddingValues(0.dp)) { Text("Cancel Request") }
    }
}

/** "FORWARD TO OTHER CONGREGATION" spec flow — search field over
 * name/language, filtered client-side (the congregation list is already
 * app-wide mirrored, and never large enough to warrant a server-side query). */
@Composable
private fun ForwardToCongregationDialog(
    person: InterestedPerson,
    ownCongregationName: String,
    currentPersonId: String,
    onDismiss: () -> Unit,
    viewModel: PipelineViewModel,
) {
    val congregationsFlow = remember(person.congregationId) { viewModel.otherCongregations(person.congregationId) }
    val congregations by congregationsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val fromPublisherName by remember(person.publisherPersonId) { viewModel.personName(person.publisherPersonId) }.collectAsStateWithLifecycle(initialValue = null)
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Congregation?>(null) }
    val filtered = remember(congregations, query) {
        if (query.isBlank()) congregations
        else congregations.filter { c -> c.name.contains(query, ignoreCase = true) || c.languages.any { it.contains(query, ignoreCase = true) } }
    }
    val showToast = rememberActionToast()
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun submit() {
        val target = selected
        val message = requiredFieldsMessage("Congregation" to (target != null))
        if (message != null) {
            errorMessage = message
            return
        }
        viewModel.forward(person, target!!, ownCongregationName, fromPublisherName ?: "—", currentPersonId)
        showToast("Forward request sent to ${target.name}.")
        onDismiss()
    }

    FormDialog(
        onDismissRequest = onDismiss,
        title = "Forward to Other Congregation",
        onConfirm = ::submit,
        confirmLabel = "Send Request",
        errorMessage = errorMessage,
        maxContentHeight = 420.dp,
        hasUnsavedChanges = selected != null,
    ) {
        StandardSearchField(value = query, onValueChange = { query = it; selected = null }, placeholder = "Search by congregation name or language", modifier = Modifier.fillMaxWidth())
        LazyColumn(modifier = Modifier.heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(filtered, key = { it.id }) { c ->
                Card(
                    modifier = Modifier.fillMaxWidth().clickable { selected = c; query = c.name },
                    colors = if (selected?.id == c.id) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else CardDefaults.cardColors(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(c.name, style = MaterialTheme.typography.bodyMedium)
                        if (c.languages.isNotEmpty()) Text(c.languages.joinToString(", "), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (filtered.isEmpty()) item { Text("No matching congregation.", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

/** "FORWARD TO OTHER PUBLISHER" spec flow — search field over publisher
 * name, scoped to the record's own congregation (this flow never crosses
 * congregations); the receiving publisher themselves accepts/declines it
 * (see [PublisherForwardRequestsScreen]), so there's no "assign to" step
 * here — picking who to send it to *is* the whole dialog. */
@Composable
private fun ForwardToPublisherDialog(
    person: InterestedPerson,
    currentPersonId: String,
    onDismiss: () -> Unit,
    viewModel: PipelineViewModel,
) {
    val publishersFlow = remember(person.congregationId, person.publisherPersonId) {
        viewModel.otherPublishers(person.congregationId, person.publisherPersonId)
    }
    val publishers by publishersFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val fromPublisherName by remember(person.publisherPersonId) { viewModel.personName(person.publisherPersonId) }.collectAsStateWithLifecycle(initialValue = null)
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Person?>(null) }
    val filtered = remember(publishers, query) {
        if (query.isBlank()) publishers else publishers.filter { com.emfitsolutions.gopreach.domain.NameSearch.matches(query, it.fullName) }
    }
    val showToast = rememberActionToast()
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun submit() {
        val target = selected
        val message = requiredFieldsMessage("Publisher" to (target != null))
        if (message != null) {
            errorMessage = message
            return
        }
        viewModel.forwardToPublisher(person, target!!, fromPublisherName ?: "—", currentPersonId)
        showToast("Forward request sent to ${target.fullName}.")
        onDismiss()
    }

    FormDialog(
        onDismissRequest = onDismiss,
        title = "Forward to Other Publisher",
        onConfirm = ::submit,
        confirmLabel = "Send Request",
        errorMessage = errorMessage,
        maxContentHeight = 420.dp,
        hasUnsavedChanges = selected != null,
    ) {
        StandardSearchField(value = query, onValueChange = { query = it; selected = null }, placeholder = "Search by publisher name", modifier = Modifier.fillMaxWidth())
        LazyColumn(modifier = Modifier.heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(filtered, key = { it.id }) { p ->
                Card(
                    modifier = Modifier.fillMaxWidth().clickable { selected = p; query = p.fullName },
                    colors = if (selected?.id == p.id) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else CardDefaults.cardColors(),
                ) {
                    Text(p.fullName, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
                }
            }
            if (filtered.isEmpty()) item { Text("No other publisher available in your congregation.", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun SupportingImagePreview(image: SupportingImage?) {
    if (image == null || image.base64Jpeg.isBlank()) return
    val bitmap = remember(image.base64Jpeg) {
        runCatching {
            val bytes = android.util.Base64.decode(image.base64Jpeg, android.util.Base64.NO_WRAP)
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Supporting image",
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(160.dp).clip(RoundedCornerShape(8.dp)),
            contentScale = ContentScale.Crop,
        )
    }
}

@Composable
private fun GpsLocationSection(person: InterestedPerson, currentPersonId: String, canEdit: Boolean, viewModel: PipelineViewModel) {
    val coroutineScope = rememberCoroutineScope()
    var isCapturing by remember { mutableStateOf(false) }
    var captureError by remember { mutableStateOf<String?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showManualEntry by remember { mutableStateOf(false) }
    val showToast = rememberActionToast()

    fun runCapture() {
        captureError = null
        isCapturing = true
        coroutineScope.launch {
            val result = viewModel.captureCurrentLocation()
            isCapturing = false
            // Saved straight away — no "Confirm" step.
            if (result == null) captureError = "Could not get a GPS fix. Make sure location is turned on and try again, or enter the Current Address manually." else {
                viewModel.saveGpsLocation(person, result.lat, result.lng, result.accuracyMeters, currentPersonId)
                showToast("Location saved.")
            }
        }
    }

    val permissionLauncher = rememberPermissionRequester() { granted ->
        if (granted) runCapture() else captureError = "Location permission was denied, so coordinates could not be captured. You may enter the Current Address manually."
    }
    fun startCapture() {
        if (viewModel.hasLocationPermission()) runCapture() else permissionLauncher.launch(AppPermission.LOCATION)
    }

    Column(modifier = Modifier.padding(top = 16.dp)) {
        Text("Interested Person Location", style = MaterialTheme.typography.titleMedium)
        when {
            isCapturing -> Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp))
                Text("Getting current location…")
            }
            person.hasGpsLocation -> Card(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("GPS Location Captured", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 4.dp))
                    }
                    com.emfitsolutions.gopreach.ui.components.RecordLocationActions(lat = person.gpsLat!!, lng = person.gpsLng!!, name = person.name)
                    if (person.gpsAccuracy != null) Text("Accuracy: ${person.gpsAccuracy!!.toInt()} meters", style = MaterialTheme.typography.bodyMedium)
                    if (person.gpsCapturedAt != null) Text("Captured: ${formatRecordTimestamp(person.gpsCapturedAt!!)}", style = MaterialTheme.typography.bodySmall)
                    // "Cannot Change the parent address/location" — a
                    // Publisher who doesn't own this record sees the
                    // captured location above, never these mutation controls.
                    if (canEdit) {
                        Row(modifier = Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { startCapture() }) { Text("Recapture Coordinates") }
                            OutlinedButton(onClick = { showClearConfirm = true }, colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Clear Location") }
                        }
                    }
                }
            }
            else -> Column(modifier = Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (canEdit) "No location captured" else "No location captured yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (canEdit) {
                    Button(onClick = { startCapture() }) {
                        Icon(Icons.Rounded.LocationOn, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                        Text("Capture Coordinates")
                    }
                    OutlinedButton(onClick = { showManualEntry = true }) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                        Text("Enter Location Manually")
                    }
                }
            }
        }
        if (captureError != null) Text(captureError!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp))
    }

    if (showManualEntry) {
        ManualCoordinatesDialog(
            initial = person.takeIf { it.hasGpsLocation }?.let { CoordinatesValue(it.gpsLat!!, it.gpsLng!!, it.gpsAccuracy) },
            onConfirm = { value ->
                viewModel.saveGpsLocation(person, value.lat, value.lng, value.accuracyMeters, currentPersonId)
                showToast("Location saved.")
                showManualEntry = false
            },
            onDismiss = { showManualEntry = false },
        )
    }
    if (showClearConfirm) {
        AlertDialog(
            properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = true),
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear GPS Location?") },
            text = { Text("This will remove the saved GPS coordinates from this record.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearGpsLocation(person, currentPersonId)
                        showToast("Location cleared.")
                        showClearConfirm = false
                    },
                ) { Text("Clear") }
            },
            dismissButton = { ActionButton(ActionKind.Cancel, onClick = { showClearConfirm = false }, label = "Cancel") },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddVisitDialog(
    /** Non-null makes this an edit of an existing Visit History entry
     * (spec: "allow the publisher to Add, edit and delete... the Visit
     * History") — pre-fills every field from it and preserves its id/
     * createdAt/createdByPersonId on save, only ever changing the fields
     * this form actually edits. */
    existingVisit: Visit?,
    interestedPersonId: String,
    publisherPersonId: String,
    currentPersonId: String,
    stage: PipelineStage,
    onSave: (Visit) -> Unit,
    onDismiss: () -> Unit,
    /** The signed-in publisher's full name: what "Visited By" of a NEW visit starts with. */
    defaultVisitedBy: String? = null,
) {
    // "Visit Date"/"Visit Time" — two separate editable fields over one
    // underlying timestamp (spec §40/§47), defaulting to the device's
    // current date and time for a new entry (spec §41), or the existing
    // visit's own saved moment when editing (spec §49) — never a fixed
    // application date/time.
    var visitDateTime by remember { mutableStateOf(existingVisit?.visitDate ?: System.currentTimeMillis()) }
    var topic by remember { mutableStateOf(existingVisit?.topicDiscussed.orEmpty()) }
    var outcome by remember { mutableStateOf(existingVisit?.outcome ?: VisitOutcome.NOT_AT_HOME) }
    var followUpDate by remember { mutableStateOf(existingVisit?.followUpDate) }
    val initialVisitDateTime = remember { existingVisit?.visitDate ?: visitDateTime }
    // "Visited By" of this visit only. An older visit saved without it opens blank (its recorded visitor still shows in the details).
    var visitedBy by remember { mutableStateOf(existingVisit?.visitedByNames.orEmpty()) }
    var visitedByStart by remember { mutableStateOf(existingVisit?.visitedByNames.orEmpty()) }
    var visitedByTyped by remember { mutableStateOf(existingVisit != null) }
    LaunchedEffect(defaultVisitedBy) {
        val n = defaultVisitedBy?.trim().orEmpty()
        if (!visitedByTyped && n.isNotEmpty()) { visitedBy = n; visitedByStart = n }
    }

    fun submit() {
        val base = existingVisit ?: Visit(
            interestedPersonId = interestedPersonId,
            publisherPersonId = publisherPersonId,
            createdAt = System.currentTimeMillis(),
            createdByPersonId = currentPersonId,
        )
        onSave(
            base.copy(
                visitDate = visitDateTime,
                visitTime = visitDateTime,
                topicDiscussed = topic.trim().ifBlank { null },
                outcome = outcome,
                // "Time Consumed" is retired (spec §43) — never entered or
                // shown again, but an older entry's own already-stored value
                // (if any) is preserved rather than silently zeroed out.
                timeConsumedMinutes = existingVisit?.timeConsumedMinutes ?: 0,
                followUpDate = followUpDate,
                visitedByNames = com.emfitsolutions.gopreach.domain.VisitedBy.toSave(visitedBy, existingVisit?.visitedByNames),
            )
        )
        onDismiss()
    }

    FormDialog(
        onDismissRequest = onDismiss,
        title = if (existingVisit == null) "Log Visit" else "Edit Visit",
        onConfirm = ::submit,
        confirmLabel = if (existingVisit == null) "Save" else "Save Changes",
        maxContentHeight = 480.dp,
        hasUnsavedChanges = visitDateTime != initialVisitDateTime || topic != existingVisit?.topicDiscussed.orEmpty() ||
            outcome != (existingVisit?.outcome ?: VisitOutcome.NOT_AT_HOME) || followUpDate != existingVisit?.followUpDate ||
            visitedBy != visitedByStart,
    ) {
                DateOnlyField(label = "Visit Date", valueMillis = visitDateTime, onValueChange = { visitDateTime = it })
                TimeOnlyField(label = "Visit Time", valueMillis = visitDateTime, onValueChange = { visitDateTime = it })
                OutlinedTextField(value = topic, onValueChange = { topic = it.uppercase() }, label = { Text("Remarks / Topic Discussed (optional)") }, visualTransformation = VisualTransformation.None, modifier = Modifier.fillMaxWidth())
                VisitOutcomeDropdown(selected = outcome, onSelected = { outcome = it })
                VisitedByField(visitedBy) { visitedBy = it; visitedByTyped = true }
                DateTimeField(label = "Follow-up Date (optional)", valueMillis = followUpDate, onValueChange = { followUpDate = it })
                if (followUpDate != null) TextButton(onClick = { followUpDate = null }) { Text("Clear Follow-up Date") }
    }
}

/**
 * "Visited By": one or more names (publishers who visited together), separated by commas. Who is named here never
 * changes who the record is assigned to.
 */
@Composable
private fun VisitedByField(value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text("Visited By") },
        supportingText = { Text("One or more names, separated by commas.") },
        visualTransformation = VisualTransformation.None,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun VisitDetailDialog(
    visit: Visit,
    stage: PipelineStage,
    dateFormat: SimpleDateFormat,
    // Whether the signed-in Publisher may edit/delete this specific visit —
    // same rule the row's own Edit/Delete icons already use (see the call
    // site); false hides both actions here too, a disabled button is never
    // the real enforcement (see saveVisit/deleteVisit's own doc comments for
    // the backstop check, docs/legacy-firebase/firestore.rules for the actual one).
    canEdit: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    viewModel: PipelineViewModel,
) {
    val visitorName by remember(visit.publisherPersonId) { viewModel.personName(visit.publisherPersonId) }.collectAsStateWithLifecycle(initialValue = null)
    val recordedByName by remember(visit.createdByPersonId) { viewModel.personName(visit.createdByPersonId) }.collectAsStateWithLifecycle(initialValue = null)
    val visitDateFormat = remember { SimpleDateFormat("MMMM d, yyyy", Locale.getDefault()) }
    val visitTimeFormat = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    AlertDialog(
        properties = DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = true),
        onDismissRequest = onDismiss,
        title = { Text("Visit Details") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Spec §44 — Visit Date and Visit Time shown as their own
                // separate lines (matching the two separate fields they're
                // edited as), even though both read from the one
                // [Visit.visitDate] timestamp. Time Consumed is retired
                // (spec §43) — never shown here or anywhere else.
                ReadOnlyField("Visit Date", visitDateFormat.format(Date(visit.visitDate)))
                ReadOnlyField("Visit Time", visitTimeFormat.format(Date(visit.visitDate)))
                ReadOnlyField("Status", visit.outcome.name.replace('_', ' '))
                ReadOnlyField("Remarks / Topic Discussed", visit.topicDiscussed ?: "—")
                ReadOnlyField(stage.visitorLabel(), com.emfitsolutions.gopreach.domain.VisitedBy.stored(visit.visitedByNames) ?: visitorName ?: "—")
                ReadOnlyField("Follow-up Date", visit.followUpDate?.let { dateFormat.format(Date(it)) } ?: "—")
                // "House Holder Visit History" spec §7 — this visit's own
                // coordinates, clickable (same geo: intent every other
                // saved-coordinate display in this app already uses) when
                // present, plain "Not available" text when not — never the
                // parent record's own current GPS.
                if (visit.hasVisitLocation) {
                    Column {
                        Text("Coordinates", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        ClickableCoordinatesText(lat = visit.visitLat!!, lng = visit.visitLng!!, prefix = "")
                    }
                } else {
                    ReadOnlyField("Coordinates", "Not available")
                }
                ReadOnlyField("Recorded By", recordedByName ?: "—")
                ReadOnlyField("Logged", formatRecordTimestamp(visit.createdAt))
            }
        },
        confirmButton = {
            Row {
                if (canEdit) {
                    TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    ActionButton(ActionKind.Edit, onClick = onEdit, label = "Edit")
                }
                ActionButton(ActionKind.Cancel, onClick = onDismiss, label = "Close")
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VisitOutcomeDropdown(selected: VisitOutcome, onSelected: (VisitOutcome) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selected.name.replace('_', ' '),
            onValueChange = {},
            readOnly = true,
            label = { Text("Status") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            visualTransformation = VisualTransformation.None,
            modifier = Modifier.fillMaxWidth().menuAnchor(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            VisitOutcome.entries.forEach { s ->
                DropdownMenuItem(text = { Text(s.name.replace('_', ' ')) }, onClick = { onSelected(s); expanded = false })
            }
        }
    }
}

/** The coordinates a record can really be shown at: both present, finite, in range and not the (0, 0) of an unset position. Anything else is "no saved location". */
private fun InterestedPerson.validCoordinates(): Pair<Double, Double>? {
    val lat = gpsLat ?: return null
    val lng = gpsLng ?: return null
    if (!lat.isFinite() || !lng.isFinite() || lat !in -90.0..90.0 || lng !in -180.0..180.0 || (lat == 0.0 && lng == 0.0)) return null
    return lat to lng
}

/** Show Details, Show Maps, Show Street View and Print beside a record's name: same size and spacing, each in its own colour (violet, green, gold). */
@Composable
private fun RecordQuickActions(onDetails: () -> Unit, onMap: () -> Unit, onStreetView: () -> Unit, onPrint: (() -> Unit)?) {
    androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        ActionIconButton(ActionKind.View, onClick = onDetails, contentDescription = "Show Details")
        ActionIconButton(ActionKind.Map, onClick = onMap, contentDescription = "Show Maps")
        ActionIconButton(ActionKind.Map, onClick = onStreetView, contentDescription = "Show Street View", icon = Icons.Rounded.Streetview)
        if (onPrint != null) ActionIconButton(ActionKind.Print, onClick = onPrint, contentDescription = "Print")
    }
}


/**
 * A record in the recycle bin (Inactive): choose to restore it (Active again) or delete it permanently. A permanent delete asks once more, and the record
 * is kept whole in Deleted Records ([PipelineViewModel.permanentlyDelete]).
 */
@Composable
internal fun RecycleBinChoiceDialog(recordLabel: String, canDeletePermanently: Boolean, onRestore: () -> Unit, onDeletePermanently: () -> Unit, onDismiss: () -> Unit) {
    var confirming by remember { mutableStateOf(false) }
    if (!confirming) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("\"$recordLabel\" is in the recycle bin") },
            text = { Text("Restore it to make it active again, or delete it permanently.") },
            confirmButton = { ActionButton(ActionKind.Refresh, onClick = onRestore, label = "Restore") },
            dismissButton = {
                Row {
                    if (canDeletePermanently) TextButton(onClick = { confirming = true }) { Text("Delete permanently", color = MaterialTheme.colorScheme.error) }
                    ActionButton(ActionKind.Cancel, onClick = onDismiss, label = "Cancel")
                }
            },
        )
    } else {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Delete \"$recordLabel\" permanently?") },
            text = { Text("It leaves your lists for good, with all of its visits. A copy stays in Deleted Records.") },
            confirmButton = { TextButton(onClick = onDeletePermanently) { Text("Delete permanently", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { ActionButton(ActionKind.Cancel, onClick = onDismiss, label = "Cancel") },
        )
    }
}

/**
 * "Possible Duplicate Person Detected": shown inside the enrollment form of a NEW record when the server finds an existing person with a similar combined name
 * and matching or nearby geographic evidence (across Searching, Return Visit and Bible Study). Nothing is changed or merged; the person reviews the existing
 * record and decides: View Details, Use Existing Record, Continue Creating New Record, or Cancel Enrollment.
 */
@Composable
private fun DuplicateWarningPanel(
    matches: List<DuplicateMatch>,
    checking: Boolean,
    onView: (DuplicateMatch) -> Unit,
    onUseExisting: ((DuplicateMatch) -> Unit)?,
    onContinue: () -> Unit,
    onCancel: () -> Unit,
) {
    if (matches.isEmpty()) {
        if (checking) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Text("Checking for an existing record…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val warn = androidx.compose.ui.graphics.Color(0xFFE9A100)
    androidx.compose.animation.AnimatedVisibility(visible = true, enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically()) {
        androidx.compose.material3.Card(
            modifier = Modifier.fillMaxWidth(),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
            colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = warn.copy(alpha = 0.12f)),
            border = androidx.compose.foundation.BorderStroke(1.dp, warn.copy(alpha = 0.6f)),
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier.size(28.dp).background(warn, androidx.compose.foundation.shape.CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Text("!", color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.ExtraBold) }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Possible Duplicate Person Detected", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "The system found an existing person with a highly similar name and matching or nearby geographic location. Please review the existing record before creating a new entry.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                matches.forEach { m ->
                    androidx.compose.material3.Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(m.name, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.clickable { onView(m) })
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                DuplicateTag(m.stageLabel, MaterialTheme.colorScheme.primary)
                                DuplicateTag(if (m.isStrong) "Strong match" else "Possible match", if (m.isStrong) androidx.compose.ui.graphics.Color(0xFFD64545) else warn)
                            }
                            Text(m.place, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Name similarity: ${m.similarity}%" + (m.distanceMeters?.let { "  ·  Distance: $it meters" } ?: "") + (m.publisherName?.let { "  ·  Publisher: $it" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(m.reasonText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                                androidx.compose.material3.OutlinedButton(onClick = { onView(m) }, modifier = Modifier.weight(1f)) { Text("View Details", maxLines = 1) }
                                if (onUseExisting != null) Button(onClick = { onUseExisting(m) }, modifier = Modifier.weight(1f)) { Text("Use Existing", maxLines = 1) }
                            }
                        }
                    }
                }
                Button(onClick = onContinue, modifier = Modifier.fillMaxWidth()) { Text("Continue Creating New Record") }
                androidx.compose.material3.OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Cancel Enrollment") }
            }
        }
    }
}

@Composable
private fun DuplicateTag(text: String, color: androidx.compose.ui.graphics.Color) {
    androidx.compose.foundation.layout.Box(
        modifier = Modifier.background(color, androidx.compose.foundation.shape.RoundedCornerShape(999.dp)).padding(horizontal = 8.dp, vertical = 2.dp),
    ) { Text(text, color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold) }
}

/** View Details of the existing person, in the existing record screen (which applies the usual view / edit permissions); closing it returns to the untouched enrollment form. */
@Composable
private fun DuplicateRecordDialog(match: DuplicateMatch, currentPersonId: String, viewModel: PipelineViewModel, onClose: () -> Unit) {
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        androidx.compose.material3.Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            val person by remember(match.id) { viewModel.observePerson(match.id) }.collectAsStateWithLifecycle(initialValue = null)
            val p = person
            if (p == null) {
                Column(modifier = Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${match.name} (${match.stageLabel})", fontWeight = FontWeight.Bold)
                    Text(match.place, style = MaterialTheme.typography.bodyMedium)
                    Text("The full record is not on this device yet. Try again after it syncs.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                    androidx.compose.material3.OutlinedButton(onClick = onClose, modifier = Modifier.padding(top = 16.dp)) { Text("Back to the form") }
                }
            } else {
                val congregationName by remember(p.congregationId) { viewModel.congregationName(p.congregationId) }.collectAsStateWithLifecycle(initialValue = null)
                PipelinePersonDetailScreen(
                    person = p,
                    currentPersonId = currentPersonId,
                    congregationName = congregationName ?: "—",
                    stage = p.pipelineStage,
                    onBack = onClose,
                    viewModel = viewModel,
                )
            }
        }
    }
}

/** One of the four equal tools under Add on the Ministry tabs: an icon over a short label; filled while its filter is on, greyed when it has nothing to act on. */
@Composable
private fun MinistryToolTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    active: Boolean = false,
    activeColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary,
    iconTint: androidx.compose.ui.graphics.Color? = null,
    onClick: () -> Unit,
) {
    val container = if (active) activeColor.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceVariant
    val content = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    androidx.compose.material3.Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
        color = container,
        border = if (active) androidx.compose.foundation.BorderStroke(1.5.dp, activeColor) else null,
    ) {
        Column(modifier = Modifier.padding(vertical = 8.dp, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(icon, contentDescription = null, tint = if (enabled) (iconTint ?: content) else content, modifier = Modifier.size(22.dp))
            Text(label, color = content, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

/** The fixed choices for a record's Notes; "None" clears it. A value saved before this list existed stays selectable so editing never drops it. */
private val NOTE_CHOICES = listOf(
    "CA - Call again", "NH - Not at Home", "RV - Return Visit", "B - Busy", "C - Child",
    "MO - Move out", "LP - Literature Place", "NT - Next Topic", "BS - Bible Study",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NotesDropdown(selected: String, onSelected: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val choices = if (selected.isNotBlank() && selected !in NOTE_CHOICES) listOf(selected) + NOTE_CHOICES else NOTE_CHOICES
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = selected,
            onValueChange = {},
            readOnly = true,
            label = { Text("Notes (optional)") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            visualTransformation = VisualTransformation.None,
            modifier = Modifier.fillMaxWidth().menuAnchor(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text("None") }, onClick = { onSelected(""); expanded = false })
            choices.forEach { c -> DropdownMenuItem(text = { Text(c) }, onClick = { onSelected(c); expanded = false }) }
        }
    }
}
