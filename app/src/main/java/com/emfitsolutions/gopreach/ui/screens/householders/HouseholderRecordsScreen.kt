package com.emfitsolutions.gopreach.ui.screens.householders

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import com.emfitsolutions.gopreach.data.report.comparator
import com.emfitsolutions.gopreach.data.report.householderReportFields
import com.emfitsolutions.gopreach.data.report.reportName
import com.emfitsolutions.gopreach.data.report.visitHeading
import com.emfitsolutions.gopreach.data.report.visitReportFields
import com.emfitsolutions.gopreach.domain.HouseholderRecordAccess
import com.emfitsolutions.gopreach.ui.components.Scaffold
import com.emfitsolutions.gopreach.ui.components.SyncStatusIndicator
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

/** The short label of a view on the View Records buttons. */
private fun HouseholderRecordAccess.Mode.shortLabel(): String = when (this) {
    HouseholderRecordAccess.Mode.OWN -> "My Records"
    HouseholderRecordAccess.Mode.GROUP -> "FS Group"
    HouseholderRecordAccess.Mode.CONGREGATION -> "Congregation"
}

/**
 * Householder Records, in three views (View Records):
 *  - My House Holder Records ([HouseholderRecordAccess.Mode.OWN]): the person's own Searching, Return Visit and Bible
 *    Study records;
 *  - FS Group House Holder Records ([HouseholderRecordAccess.Mode.GROUP]): the FS Group of its Overseer, Servant or
 *    Assistant, publisher by publisher;
 *  - Congregation House Holder Records ([HouseholderRecordAccess.Mode.CONGREGATION]): every assigned record of the
 *    congregation, for the Admin, Coordinator Elder, Service Overseer, Secretary and the Super Admin.
 * Only the views the person may have are offered, and the access is worked out again from the live roles each time.
 * Read-only: records are viewed, searched, filtered, selected and exported here, and edited only where they always were
 * (the Ministry tab). The page is laid out top to bottom: View Records, Summary, Publishers, Search and Filters, the list.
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
    var view by rememberSaveable(mode) { mutableStateOf(mode) }
    val stateFlow = remember(currentPersonId, view, congregationId) { viewModel.state(currentPersonId, view, congregationId) }
    val state by stateFlow.collectAsStateWithLifecycle(initialValue = HouseholderRecordsState(HouseholderRecordAccess.own(currentPersonId)))
    // Records of several publishers: the FS Group or the whole congregation.
    val shared = state.access.isShared
    val isCongregation = state.access.isCongregation
    // The view asked for is not this person's (a stale entry point): say so instead of showing other records.
    val unavailable = state.loaded && state.access.mode != view

    var filter by remember { mutableStateOf(HouseholderRecordFilter()) }
    var selected by rememberSaveable { mutableStateOf<Set<String>>(emptySet()) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var showPublishers by rememberSaveable(view) { mutableStateOf(view == HouseholderRecordAccess.Mode.GROUP) }
    var open by remember { mutableStateOf<HouseholderReportEntry?>(null) }
    var openAtHistory by remember { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf(HouseholderReportSort.STATUS) }
    // The FS Group's territory is the default of the place filters; it follows the territory assignments as they sync.
    LaunchedEffect(state.assigned) { filter = filter.copy(assigned = state.assigned) }
    var export by remember { mutableStateOf<ExportRequest?>(null) }

    // A chosen publisher and the ticked records belong to the view they were chosen in.
    LaunchedEffect(view) { filter = filter.copy(publisherId = null); selected = emptySet() }
    // A record that left this person's access (moved, deleted, a publisher transferred) is no longer selected.
    LaunchedEffect(state.authorizedIds) { if (state.loaded) selected = selected.filter { it in state.authorizedIds }.toSet() }
    LaunchedEffect(shared) { if (!shared && sort.groupOnly) sort = HouseholderReportSort.STATUS }

    val now = System.currentTimeMillis()
    val order = remember(shared, sort) {
        if (shared && sort == HouseholderReportSort.STATUS) compareBy<HouseholderReportEntry> { it.assignedPublisher.lowercase() }.then(sort.comparator())
        else sort.comparator()
    }
    val shown = state.entries.filter { filter.matches(it, now) }.sortedWith(order)
    val shownIds = shown.map { it.person.id }.toSet()
    // The summary is always of the records shown now: it follows every filter and search.
    val shownCounts = StatusCounts.of(shown.map { it.person })
    val filterCount = activeFilterCount(filter)
    val placeName = if (isCongregation) state.congregationName ?: "Congregation" else state.groupName ?: "FS Group"

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(view.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val sub = when {
                            isCongregation -> "$placeName · every FS Group"
                            shared -> "$placeName · ${state.access.officerLabel}"
                            state.generatedBy.isNotBlank() -> state.generatedBy
                            else -> null
                        }
                        if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } },
            )
        },
        bottomBar = {
            // The one Export button: the ticked records, else the filtered ones, else all of this view.
            if (state.entries.isNotEmpty() && !unavailable) Surface(tonalElevation = 3.dp) {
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
                        Text(when { selected.isNotEmpty() -> "Export Selected"; filter.isActive -> "Export Filtered"; else -> "Export / Print" })
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // 1. View Records: only the views this person may have.
            if (state.available.size > 1 || unavailable) item {
                SectionLabel("View Records")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val views = (state.available + listOfNotNull(view.takeIf { it !in state.available })).distinct()
                    views.forEachIndexed { i, m ->
                        SegmentedButton(
                            selected = view == m,
                            onClick = { view = m },
                            shape = SegmentedButtonDefaults.itemShape(i, views.size),
                        ) { Text(m.shortLabel(), maxLines = 1) }
                    }
                }
            }

            if (unavailable) {
                item {
                    Text(
                        when (view) {
                            HouseholderRecordAccess.Mode.GROUP -> "FS Group House Holder Records is for the Group Overseer, Group Servant and Group Assistant of an FS Group. "
                            HouseholderRecordAccess.Mode.CONGREGATION -> "Congregation House Holder Records is for the Admin, Coordinator Elder, Service Overseer and Secretary of the congregation. "
                            HouseholderRecordAccess.Mode.OWN -> ""
                        } + "Your own records are under My Records.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp),
                    )
                }
                return@LazyColumn
            }

            if (!state.loaded) item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Spacer(Modifier.width(12.dp)); Text("Loading householder records…")
                }
            }

            // Online / offline: offline, the records saved on this device are shown, filtered and exported.
            item { SyncStatusIndicator(Modifier.padding(start = 4.dp)) }

            // 2. Summary of the records shown (follows every filter and search).
            item {
                SectionLabel(if (filter.isActive) "Summary of filtered records" else if (shared) "$placeName summary" else "Summary")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SummaryCard("Total Householders", shownCounts.total, MaterialTheme.colorScheme.primary)
                    SummaryCard("Searching", shownCounts[PipelineStage.SEARCHING], stageColor(PipelineStage.SEARCHING))
                    SummaryCard("Return Visits", shownCounts[PipelineStage.RETURN_VISIT], stageColor(PipelineStage.RETURN_VISIT))
                    SummaryCard("Bible Studies", shownCounts[PipelineStage.BIBLE_STUDY], stageColor(PipelineStage.BIBLE_STUDY))
                    SummaryCard("Recorded Visits", shown.sumOf { it.visitCount }, MaterialTheme.colorScheme.secondary)
                }
            }

            // 3. Publishers (FS Group / Congregation): folds away; a row shows that publisher's records.
            if (shared) item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { showPublishers = !showPublishers }) {
                    SectionLabel("Publishers (${state.publishers.size})", Modifier.weight(1f))
                    Text(if (showPublishers) "Hide" else "Show", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Icon(if (showPublishers) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
                if (showPublishers) {
                    PublisherTable(
                        rows = state.publishers,
                        selectedId = filter.publisherId,
                        onSelect = { id -> filter = filter.copy(publisherId = if (filter.publisherId == id) null else id) },
                        onExport = { id -> export = ExportRequest(HouseholderExportScope.SELECTED_PUBLISHERS, publisherIds = setOf(id)) },
                    )
                    Text(
                        "Tap a publisher to show only their records; tap again to show everyone.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                    )
                }
            }

            // 4. Search and filters, in one card: search, then Filters and Sort side by side, then the filter boxes.
            item {
                SectionLabel("Search and Filters")
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        HouseholderSearchField(filter.query) { filter = filter.copy(query = it) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            val filtersButton: @Composable () -> Unit = {
                                BadgedBox(badge = { if (filterCount > 0) Badge { Text("$filterCount") } }) {
                                    Icon(Icons.Rounded.FilterList, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(if (showFilters) "Hide Filters" else "Filters", maxLines = 1)
                            }
                            if (showFilters || filterCount > 0) FilledTonalButton(onClick = { showFilters = !showFilters }, modifier = Modifier.weight(1f)) { filtersButton() }
                            else OutlinedButton(onClick = { showFilters = true }, modifier = Modifier.weight(1f)) { filtersButton() }
                            SortDropdown(sort, { sort = it }, groupReport = shared, Modifier.weight(1f))
                        }
                        if (showFilters) {
                            HouseholderFilterPanel(filter, { filter = it }, state.entries, if (shared) state.publishers else null, showSearch = false)
                        } else if (filter.isActive) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    filter.describe(state.names), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { filter = filter.cleared() }) {
                                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Reset Filters")
                                }
                            }
                        }
                    }
                }
            }

            // 5. Records: select all, then the list.
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    val all = shown.isNotEmpty() && selected.containsAll(shownIds)
                    Checkbox(checked = all, enabled = shown.isNotEmpty(), onCheckedChange = { v -> selected = if (v) selected + shownIds else selected - shownIds })
                    Column(Modifier.weight(1f).clickable(enabled = shown.isNotEmpty()) { selected = if (all) selected - shownIds else selected + shownIds }) {
                        Text("Select All Records (${shown.size})")
                        Text(
                            "${plural(shown.size, "record")} shown · ${selected.size} selected",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (selected.isNotEmpty()) TextButton(onClick = { selected = emptySet() }) {
                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Clear")
                    }
                }
            }

            if (state.loaded && shown.isEmpty()) item {
                Text(
                    if (state.entries.isEmpty()) when {
                        isCongregation -> "No Searching, Return Visit or Bible Study records are assigned in this congregation yet."
                        shared -> "No Searching, Return Visit or Bible Study records are assigned to the publishers of this FS Group yet."
                        else -> "No Searching, Return Visit or Bible Study records are assigned to you yet."
                    } else "No records match the search or filters.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp),
                )
            }

            items(shown, key = { it.person.id }) { e ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                    HouseholderTile(
                        e, showPublisher = shared, selected = e.person.id in selected,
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
            mode = state.access.mode,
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
