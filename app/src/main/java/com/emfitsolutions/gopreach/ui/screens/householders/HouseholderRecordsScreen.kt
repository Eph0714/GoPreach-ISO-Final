package com.emfitsolutions.gopreach.ui.screens.householders

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FilterList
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.emfitsolutions.gopreach.data.model.PipelineStage
import com.emfitsolutions.gopreach.data.report.HouseholderExportScope
import com.emfitsolutions.gopreach.data.report.HouseholderRecordFilter
import com.emfitsolutions.gopreach.data.report.HouseholderReportEntry
import com.emfitsolutions.gopreach.data.report.HouseholderReportSort
import com.emfitsolutions.gopreach.data.report.NOT_RECORDED
import com.emfitsolutions.gopreach.data.report.StatusCounts
import com.emfitsolutions.gopreach.ui.components.SyncStatusIndicator
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Checkbox
import com.emfitsolutions.gopreach.data.report.comparator
import com.emfitsolutions.gopreach.data.report.householderReportFields
import com.emfitsolutions.gopreach.data.report.reportName
import com.emfitsolutions.gopreach.data.report.visitHeading
import com.emfitsolutions.gopreach.data.report.visitReportFields
import com.emfitsolutions.gopreach.domain.HouseholderRecordAccess
import com.emfitsolutions.gopreach.ui.components.Scaffold
import com.emfitsolutions.gopreach.ui.screens.pipeline.FullScreenDialogWindow
import com.emfitsolutions.gopreach.ui.screens.pipeline.HouseholderReportScreen
import kotlinx.coroutines.flow.catch
import org.koin.compose.viewmodel.koinViewModel

/** What the export dialog starts with when it is opened from a Householder Records page. */
private data class ExportRequest(
    val scope: HouseholderExportScope,
    val householderIds: Set<String> = emptySet(),
    val publisherIds: Set<String> = emptySet(),
    val filter: HouseholderRecordFilter = HouseholderRecordFilter(),
)

/**
 * "My Householder Records" ([HouseholderRecordAccess.Mode.OWN]: a publisher's own Searching, Return Visit and Bible
 * Study records) and "Group Householder Records" ([HouseholderRecordAccess.Mode.GROUP]: the FS Group of its Overseer,
 * Servant or Assistant, publisher by publisher). Read-only: records are viewed, searched, filtered, selected and
 * exported here, and edited only where they always were (the Ministry tab).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HouseholderRecordsScreen(
    currentPersonId: String,
    congregationId: String?,
    mode: HouseholderRecordAccess.Mode,
    onBack: () -> Unit,
    viewModel: HouseholderRecordsViewModel = koinViewModel(),
) {
    LaunchedEffect(Unit) { viewModel.startVisitSync().catch { }.collect { } }
    val stateFlow = remember(currentPersonId, mode, congregationId) { viewModel.state(currentPersonId, mode, congregationId) }
    val state by stateFlow.collectAsStateWithLifecycle(initialValue = HouseholderRecordsState(HouseholderRecordAccess.own(currentPersonId)))
    val wantsGroup = mode == HouseholderRecordAccess.Mode.GROUP
    val isGroup = state.access.isGroup

    var filter by remember { mutableStateOf(HouseholderRecordFilter()) }
    var selected by rememberSaveable { mutableStateOf<Set<String>>(emptySet()) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var open by remember { mutableStateOf<HouseholderReportEntry?>(null) }
    var openAtHistory by remember { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(HouseholderReportSort.STATUS) }
    // The FS Group's territory is the default of the place filters; it follows the territory assignments as they sync.
    LaunchedEffect(state.assigned) { filter = filter.copy(assigned = state.assigned) }
    var export by remember { mutableStateOf<ExportRequest?>(null) }

    // A record that left this person's access (moved, deleted, a publisher transferred) is no longer selected.
    LaunchedEffect(state.authorizedIds) { if (state.loaded) selected = selected.filter { it in state.authorizedIds }.toSet() }

    val now = System.currentTimeMillis()
    val order = remember(isGroup, sort) {
        if (isGroup && sort == HouseholderReportSort.STATUS) compareBy<HouseholderReportEntry> { it.assignedPublisher.lowercase() }.then(sort.comparator())
        else sort.comparator()
    }
    val shown = state.entries.filter { filter.matches(it, now) }.sortedWith(order)
    val shownIds = shown.map { it.person.id }.toSet()
    // The summary is always of the records shown now: it follows every filter and search.
    val shownCounts = StatusCounts.of(shown.map { it.person })
    val title = if (wantsGroup) "Group Householder Records" else "My Householder Records"

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val sub = when {
                            isGroup -> "${state.groupName ?: "FS Group"} · ${state.access.officerLabel}"
                            state.generatedBy.isNotBlank() -> state.generatedBy
                            else -> null
                        }
                        if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } },
                actions = {
                    IconButton(onClick = { export = ExportRequest(HouseholderExportScope.ALL) }, enabled = state.entries.isNotEmpty()) {
                        Icon(Icons.Rounded.FileDownload, contentDescription = "Export")
                    }
                },
            )
        },
        bottomBar = {
            if (state.entries.isNotEmpty()) Surface(tonalElevation = 3.dp) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        if (selected.isEmpty()) "${plural(shown.size, "record")} shown" else "${plural(selected.size, "record")} selected",
                        fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f),
                    )
                    Button(onClick = {
                        export = when {
                            selected.isNotEmpty() -> ExportRequest(HouseholderExportScope.SELECTED_HOUSEHOLDERS, householderIds = selected)
                            filter.isActive -> ExportRequest(HouseholderExportScope.FILTERED, filter = filter)
                            else -> ExportRequest(HouseholderExportScope.ALL)
                        }
                    }) {
                        Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        Text(when { selected.isNotEmpty() -> "Export Selected"; filter.isActive -> "Export Filtered"; else -> "Export" })
                    }
                }
            }
        },
    ) { padding ->
        if (state.loaded && wantsGroup && !isGroup) {
            Column(Modifier.fillMaxSize().padding(padding).padding(24.dp)) {
                Text(
                    "Group Householder Records is for the Group Overseer, Group Servant and Group Assistant of an FS Group. " +
                        "Your own records are in My Householder Records.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (!state.loaded) item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Spacer(Modifier.width(12.dp)); Text("Loading householder records…")
                }
            }

            // Online / offline: offline, the records saved on this device are shown, filtered and exported.
            item { SyncStatusIndicator(Modifier.padding(start = 4.dp, bottom = 4.dp)) }

            // Summary of the records shown (follows every filter and search)
            item {
                SectionLabel(if (filter.isActive) "Summary of filtered records" else if (isGroup) "${state.groupName ?: "FS Group"} summary" else "Summary")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SummaryCard("Total Householders", shownCounts.total, MaterialTheme.colorScheme.primary)
                    SummaryCard("Searching", shownCounts[PipelineStage.SEARCHING], stageColor(PipelineStage.SEARCHING))
                    SummaryCard("Return Visits", shownCounts[PipelineStage.RETURN_VISIT], stageColor(PipelineStage.RETURN_VISIT))
                    SummaryCard("Bible Studies", shownCounts[PipelineStage.BIBLE_STUDY], stageColor(PipelineStage.BIBLE_STUDY))
                    SummaryCard("Recorded Visits", shown.sumOf { it.visitCount }, MaterialTheme.colorScheme.secondary)
                }
                Spacer(Modifier.height(8.dp))
            }

            // FS Group: per-publisher table; a row shows that publisher's records.
            if (isGroup) {
                item {
                    SectionLabel("Publishers")
                    PublisherTable(
                        rows = state.publishers,
                        selectedId = filter.publisherId,
                        onSelect = { id -> filter = filter.copy(publisherId = if (filter.publisherId == id) null else id) },
                        onExport = { id -> export = ExportRequest(HouseholderExportScope.SELECTED_PUBLISHERS, publisherIds = setOf(id)) },
                    )
                    Text(
                        "Tap a publisher to show only their records; tap again to show everyone.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 8.dp),
                    )
                }
            }

            // Search and filters
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel("Records", Modifier.weight(1f))
                    TextButton(onClick = { showFilters = !showFilters }) {
                        Icon(Icons.Rounded.FilterList, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(4.dp))
                        Text(if (showFilters) "Hide filters" else if (filter.isActive) "Filters (on)" else "Filters")
                    }
                }
                if (showFilters) {
                    HouseholderFilterPanel(filter, { filter = it }, state.entries, if (isGroup) state.publishers else null, sort = sort, onSort = { sort = it })
                } else {
                    HouseholderSearchField(filter.query) { filter = filter.copy(query = it) }
                    if (filter.isActive) TextButton(onClick = { filter = filter.cleared() }) { Text("Clear All Filters") }
                }
            }

            // Selection
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                    val all = shown.isNotEmpty() && selected.containsAll(shownIds)
                    Checkbox(checked = all, enabled = shown.isNotEmpty(), onCheckedChange = { v -> selected = if (v) selected + shownIds else selected - shownIds })
                    Text("Select All Records (${shown.size})", modifier = Modifier.weight(1f).clickable(enabled = shown.isNotEmpty()) { selected = if (all) selected - shownIds else selected + shownIds })
                    if (selected.isNotEmpty()) TextButton(onClick = { selected = emptySet() }) {
                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Clear")
                    }
                }
                Text(
                    "${plural(shown.size, "record")} shown · ${selected.size} selected",
                    style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )
            }

            if (state.loaded && shown.isEmpty()) item {
                Text(
                    if (state.entries.isEmpty()) {
                        if (isGroup) "No Searching, Return Visit or Bible Study records are assigned to the publishers of this FS Group yet."
                        else "No Searching, Return Visit or Bible Study records are assigned to you yet."
                    } else "No records match the search or filters.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp),
                )
            }

            items(shown, key = { it.person.id }) { e ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                    HouseholderTile(
                        e, showPublisher = isGroup, selected = e.person.id in selected,
                        onSelect = { v -> selected = if (v) selected + e.person.id else selected - e.person.id },
                        onOpen = { openAtHistory = false; open = e },
                        onHistory = { openAtHistory = true; open = e },
                    )
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    open?.let { e ->
        // Always the live copy: closes by itself if the record leaves this person's access.
        val live = state.entries.firstOrNull { it.person.id == e.person.id }
        if (live == null) open = null
        else RecordDetails(
            e = live, names = state.names, startAtHistory = openAtHistory,
            onExport = { export = ExportRequest(HouseholderExportScope.SELECTED_HOUSEHOLDERS, householderIds = setOf(live.person.id)) },
            onClose = { open = null },
        )
    }

    export?.let { req ->
        HouseholderReportScreen(
            currentPersonId = currentPersonId,
            congregationId = congregationId,
            mode = if (isGroup) HouseholderRecordAccess.Mode.GROUP else HouseholderRecordAccess.Mode.OWN,
            onClose = { export = null },
            initialScope = req.scope,
            initialHouseholderIds = req.householderIds,
            initialPublisherIds = req.publisherIds,
            initialFilter = req.filter,
        )
    }
}

@Composable
private fun SummaryCard(label: String, value: Int, color: Color) {
    Card(colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.10f))) {
        Column(Modifier.width(104.dp).padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(value.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = color)
            Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 2, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Publisher | Searching | RV | BS | Total HH, with the group's Total row. */
@Composable
private fun PublisherTable(rows: List<PublisherSummaryRow>, selectedId: String?, onSelect: (String) -> Unit, onExport: (String) -> Unit) {
    val numW = 52.dp
    @Composable
    fun Line(name: String, nums: List<Int>, bold: Boolean, highlighted: Boolean, modifier: Modifier, trailing: @Composable () -> Unit) {
        Row(
            modifier.fillMaxWidth().background(if (highlighted) MaterialTheme.colorScheme.primaryContainer else Color.Transparent).padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(name, modifier = Modifier.weight(1f), fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            nums.forEach { Text(it.toString(), modifier = Modifier.width(numW), textAlign = TextAlign.End, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, style = MaterialTheme.typography.bodySmall) }
            Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) { trailing() }
        }
    }
    Card {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 8.dp, vertical = 6.dp)) {
                Text("Publisher", modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                listOf("Searching", "RV", "BS", "Total HH").forEach { Text(it, modifier = Modifier.width(numW), textAlign = TextAlign.End, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1) }
                Spacer(Modifier.width(40.dp))
            }
            rows.forEach { r ->
                Line(
                    r.name, listOf(r.counts[PipelineStage.SEARCHING], r.counts[PipelineStage.RETURN_VISIT], r.counts[PipelineStage.BIBLE_STUDY], r.counts.total),
                    bold = false, highlighted = r.publisherId == selectedId, modifier = Modifier.clickable { onSelect(r.publisherId) },
                ) {
                    IconButton(onClick = { onExport(r.publisherId) }, enabled = r.counts.total > 0, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.FileDownload, contentDescription = "Export ${r.name}'s records", modifier = Modifier.size(18.dp))
                    }
                }
                HorizontalDivider()
            }
            val total = { s: PipelineStage -> rows.sumOf { it.counts[s] } }
            Line(
                "Total", listOf(total(PipelineStage.SEARCHING), total(PipelineStage.RETURN_VISIT), total(PipelineStage.BIBLE_STUDY), rows.sumOf { it.counts.total }),
                bold = true, highlighted = false, modifier = Modifier.background(MaterialTheme.colorScheme.surfaceVariant),
            ) {}
        }
    }
}

/** A householder's complete record and Visit History, read-only, with "Export this record". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecordDetails(e: HouseholderReportEntry, names: Map<String, String>, onExport: () -> Unit, onClose: () -> Unit, startAtHistory: Boolean = false) {
    val listState = rememberLazyListState()
    LaunchedEffect(startAtHistory) { if (startAtHistory) listState.scrollToItem(2) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        FullScreenDialogWindow()
        androidx.compose.material3.Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(reportName(e.person), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } },
                    actions = { IconButton(onClick = onExport) { Icon(Icons.Rounded.FileDownload, contentDescription = "Export this record") } },
                )
            },
        ) { padding ->
            LazyColumn(Modifier.fillMaxSize().padding(padding), state = listState, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item { StatusPill(e.person.pipelineStage) }
                item {
                    Card {
                        Column(Modifier.padding(14.dp)) {
                            householderReportFields(e).forEach { f -> InfoRow(f.label, f.value) }
                        }
                    }
                }
                item { SectionLabel("Visit History (${e.visitCount})", Modifier.padding(top = 8.dp)) }
                if (e.visits.isEmpty()) item { Text("No visit records.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                items(e.visits.size) { i ->
                    val v = e.visits[i]
                    Card {
                        Column(Modifier.padding(14.dp)) {
                            Text(visitHeading(v, e.visits.size - i), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(4.dp))
                            visitReportFields(v, names).forEach { f -> InfoRow(f.label, f.value.ifBlank { NOT_RECORDED }) }
                        }
                    }
                }
                item {
                    OutlinedButton(onClick = onExport, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).navigationBarsPadding()) {
                        Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Export this record")
                    }
                }
            }
        }
    }
}
