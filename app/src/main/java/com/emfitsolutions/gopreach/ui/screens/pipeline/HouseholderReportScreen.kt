package com.emfitsolutions.gopreach.ui.screens.pipeline

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.ListAlt
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.RemoveDone
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.emfitsolutions.gopreach.data.model.PipelineStage
import com.emfitsolutions.gopreach.data.report.HouseholderExportScope
import com.emfitsolutions.gopreach.data.report.HouseholderRecordFilter
import com.emfitsolutions.gopreach.data.report.HouseholderReportData
import com.emfitsolutions.gopreach.data.report.HouseholderReportFiles
import com.emfitsolutions.gopreach.data.report.HouseholderReportFormat
import com.emfitsolutions.gopreach.data.report.HouseholderReportSort
import com.emfitsolutions.gopreach.data.report.HouseholderReportType
import com.emfitsolutions.gopreach.data.report.buildHouseholderReport
import com.emfitsolutions.gopreach.data.report.comparator
import com.emfitsolutions.gopreach.data.report.coordinatesForCopy
import com.emfitsolutions.gopreach.data.report.householderLocation
import com.emfitsolutions.gopreach.data.report.matchesReportSearch
import com.emfitsolutions.gopreach.data.report.pickForExport
import com.emfitsolutions.gopreach.data.report.reportFileName
import com.emfitsolutions.gopreach.data.report.reportLabel
import com.emfitsolutions.gopreach.data.report.reportName
import com.emfitsolutions.gopreach.data.report.reportStages
import com.emfitsolutions.gopreach.domain.HouseholderRecordAccess
import com.emfitsolutions.gopreach.ui.screens.householders.HouseholderFilterPanel
import com.emfitsolutions.gopreach.ui.screens.householders.HouseholderRecordsState
import com.emfitsolutions.gopreach.ui.screens.householders.HouseholderRecordsViewModel
import com.emfitsolutions.gopreach.ui.screens.householders.HouseholderTile
import com.emfitsolutions.gopreach.ui.screens.householders.InfoRow
import com.emfitsolutions.gopreach.ui.screens.householders.PrivacyNote
import com.emfitsolutions.gopreach.ui.screens.householders.SectionLabel
import com.emfitsolutions.gopreach.ui.screens.householders.plural
import com.emfitsolutions.gopreach.ui.screens.householders.stageColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.koin.compose.viewmodel.koinViewModel
import java.io.File

/** What the person asked to do with the report once it is made. */
private enum class ReportDestination { PRINT, SAVE, SHARE }

/**
 * The Householder Records export: scope (All Records, Selected Publishers, Selected Householders or Filtered Records),
 * report type (records only, or with visit records), sort order and output (PDF or Excel), then preview, print, save or
 * share. Used by My Householder Records, Group Householder Records, the Ministry tab and a record's details.
 *
 * The records come only from [HouseholderRecordsViewModel.state]: the person's own records, or — for the Overseer,
 * Servant or Assistant of an FS Group in [HouseholderRecordAccess.Mode.GROUP] — their FS Group's. The prefilled
 * selections and filters are only starting points: whatever is passed in is intersected with those authorized records,
 * and every report is checked against the access rule once more before its file is written.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HouseholderReportScreen(
    currentPersonId: String,
    congregationId: String?,
    mode: HouseholderRecordAccess.Mode,
    onClose: () -> Unit,
    initialScope: HouseholderExportScope = HouseholderExportScope.ALL,
    initialHouseholderIds: Set<String> = emptySet(),
    initialPublisherIds: Set<String> = emptySet(),
    initialFilter: HouseholderRecordFilter = HouseholderRecordFilter(),
    viewModel: HouseholderRecordsViewModel = koinViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { viewModel.startVisitSync().catch { }.collect { } }
    // Temporary report files are removed when the screen closes.
    DisposableEffect(Unit) { onDispose { HouseholderReportFiles.clear(context) } }

    val stateFlow = remember(currentPersonId, mode, congregationId) { viewModel.state(currentPersonId, mode, congregationId) }
    val state by stateFlow.collectAsStateWithLifecycle(initialValue = HouseholderRecordsState(HouseholderRecordAccess.own(currentPersonId)))
    // FS Group or Congregation: records of several publishers.
    val isGroup = state.access.isShared
    val isCongregation = state.access.isCongregation
    val sharedName = if (isCongregation) state.congregationName ?: "your congregation" else state.groupName ?: "your FS Group"

    var exportScope by remember { mutableStateOf(initialScope) }
    var selectedHouseholders by remember { mutableStateOf(initialHouseholderIds) }
    var selectedPublishers by remember { mutableStateOf(initialPublisherIds) }
    var filter by remember { mutableStateOf(initialFilter) }
    // The FS Group's territory: the default places of the Filtered Records choice.
    LaunchedEffect(state.assigned) { filter = filter.copy(assigned = state.assigned) }
    var query by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(HouseholderReportType.RECORDS_ONLY) }
    var sort by remember { mutableStateOf(HouseholderReportSort.STATUS) }
    var format by remember { mutableStateOf(HouseholderReportFormat.PDF) }
    var busy by remember { mutableStateOf(false) }
    var showDestination by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Pair<File, HouseholderReportData>?>(null) }
    var pendingSave by remember { mutableStateOf<File?>(null) }

    // Only what this person may see can stay selected: a record or publisher that left their access is dropped.
    LaunchedEffect(state.authorizedIds, state.access.publisherIds, state.loaded) {
        if (!state.loaded) return@LaunchedEffect
        selectedHouseholders = selectedHouseholders.filter { it in state.authorizedIds }.toSet()
        selectedPublishers = selectedPublishers.filter { state.access.allowsPublisher(it) }.toSet()
        if (!isGroup && exportScope.groupOnly) exportScope = HouseholderExportScope.ALL
        if (!isGroup && sort.groupOnly) sort = HouseholderReportSort.STATUS
    }

    fun draft(now: Long = System.currentTimeMillis()): HouseholderReportData = buildHouseholderReport(
        generatedBy = state.generatedBy,
        generatedAt = now,
        scope = exportScope,
        type = type,
        sort = sort,
        picked = pickForExport(state.entries, exportScope, filter, selectedPublishers, selectedHouseholders, now),
        names = state.names,
        congregationName = state.congregationName,
        groupName = state.groupName,
        groupReport = isGroup,
        congregationReport = isCongregation,
        filterText = filter.describe(state.names),
        generatedById = currentPersonId,
        publisherInfo = state.publisherInfo,
    )
    val current = draft()
    val canAct = state.loaded && !current.isEmpty && !busy && state.generatedBy.isNotBlank()

    // The system "Save" picker: the person chooses the folder; an existing file is never replaced silently.
    val onSaved: (String?) -> Unit = { uri ->
        val file = pendingSave
        pendingSave = null
        if (uri != null && file != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { HouseholderReportFiles.saveTo(context, file, uri) }
                Toast.makeText(context, if (ok) "Saved ${file.name}" else "The file could not be saved.", Toast.LENGTH_LONG).show()
            }
        }
    }
    val savePdf = com.emfitsolutions.gopreach.platform.rememberFileCreator(HouseholderReportFormat.PDF.mimeType, onSaved)
    val saveExcel = com.emfitsolutions.gopreach.platform.rememberFileCreator(HouseholderReportFormat.EXCEL.mimeType, onSaved)
    val saveWord = com.emfitsolutions.gopreach.platform.rememberFileCreator(HouseholderReportFormat.WORD.mimeType, onSaved)

    /** Makes the report fresh (the records and visits as they are now), checks it once more, and writes its file. */
    suspend fun make(): Pair<File, HouseholderReportData>? {
        busy = true
        return try {
            val data = draft()
            // Backstop: never write a file holding a record outside this person's access.
            if (data.entries.any { !state.access.allows(it.person) }) {
                Toast.makeText(context, "This report includes records you are not allowed to export.", Toast.LENGTH_LONG).show()
                return null
            }
            val file = withContext(Dispatchers.IO) { HouseholderReportFiles.write(context, data, format) }
            file to data
        } catch (e: Exception) {
            Toast.makeText(context, "Could not make the report: ${e.message ?: "unknown error"}", Toast.LENGTH_LONG).show()
            null
        } finally {
            busy = false
        }
    }

    fun deliver(file: File, data: HouseholderReportData, destination: ReportDestination) {
        val fileFormat = HouseholderReportFormat.entries.firstOrNull { it.extension == file.extension } ?: HouseholderReportFormat.PDF
        viewModel.logExport(state, data, fileFormat, destination.name)
        when (destination) {
            // Word and Excel print the same report laid out as the PDF.
            ReportDestination.PRINT -> scope.launch {
                val printable = if (fileFormat == HouseholderReportFormat.PDF) file
                else runCatching { withContext(Dispatchers.IO) { HouseholderReportFiles.writePrintable(context, data) } }.getOrNull()
                if (printable == null || !HouseholderReportFiles.print(context, printable)) Toast.makeText(context, "Printing isn't available on this device.", Toast.LENGTH_LONG).show()
            }
            ReportDestination.SHARE -> runCatching { HouseholderReportFiles.share(context, file, fileFormat.mimeType) }
                .onFailure { Toast.makeText(context, "No app can share this file.", Toast.LENGTH_LONG).show() }
            ReportDestination.SAVE -> {
                pendingSave = file
                when (fileFormat) {
                    HouseholderReportFormat.EXCEL -> saveExcel.launch(file.name)
                    HouseholderReportFormat.WORD -> saveWord.launch(file.name)
                    HouseholderReportFormat.PDF -> savePdf.launch(file.name)
                }
            }
        }
    }

    Dialog(onDismissRequest = { if (!busy) onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        FullScreenDialogWindow()
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("Export Householder Records", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (isCongregation) "${state.congregationName ?: "Congregation"} · every FS Group" else if (isGroup) "${state.groupName ?: "FS Group"} · ${state.access.officerLabel}" else "My records only",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    navigationIcon = { IconButton(onClick = onClose, enabled = !busy) { Icon(Icons.Rounded.Close, contentDescription = "Close") } },
                )
            },
            bottomBar = {
                Surface(tonalElevation = 3.dp) {
                    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(
                            "${plural(current.householderCount, "householder")} in this report" + if (current.withVisits) " · ${plural(current.visitCount, "visit record")}" else "",
                            fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 6.dp),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = onClose, enabled = !busy, modifier = Modifier.weight(1f)) { Text("Cancel") }
                            OutlinedButton(
                                onClick = { scope.launch { make()?.let { preview = it } } },
                                enabled = canAct,
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp),
                            ) { Text("Preview", maxLines = 1) }
                            Button(onClick = { showDestination = true }, enabled = canAct, modifier = Modifier.weight(2f)) {
                                if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                else Icon(Icons.Rounded.IosShare, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Export / Print", maxLines = 1)
                            }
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
                if (!state.loaded) item {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp); Spacer(Modifier.width(12.dp)); Text("Loading your householder records…")
                    }
                }

                // A — scope
                item { SectionLabel("Export scope") }
                item {
                    Card {
                        HouseholderExportScope.entries.filter { isGroup || !it.groupOnly }.forEach { s ->
                            val hint = when (s) {
                                HouseholderExportScope.ALL -> if (isGroup) "Every householder of $sharedName (${plural(state.entries.size, "record")})" else "All your householders (${plural(state.entries.size, "record")})"
                                HouseholderExportScope.SELECTED_PUBLISHERS -> if (isCongregation) "One or more publishers of the congregation" else "One or more publishers of your FS Group"
                                HouseholderExportScope.SELECTED_HOUSEHOLDERS -> "Only the householders you tick"
                                HouseholderExportScope.FILTERED -> "Only the householders matching the filters"
                            }
                            ListItem(
                                headlineContent = { Text(s.label, fontWeight = if (exportScope == s) FontWeight.Bold else FontWeight.Medium) },
                                supportingContent = { Text(hint) },
                                trailingContent = { RadioButton(selected = exportScope == s, onClick = { exportScope = s }) },
                                modifier = Modifier.clickable { exportScope = s },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                when (exportScope) {
                    HouseholderExportScope.SELECTED_PUBLISHERS -> {
                        item {
                            SectionLabel("Publishers")
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${selectedPublishers.size} of ${state.publishers.size} selected", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                                TextButton(onClick = { selectedPublishers = state.publishers.map { it.publisherId }.toSet() }) { Text("Select All") }
                                TextButton(onClick = { selectedPublishers = emptySet() }, enabled = selectedPublishers.isNotEmpty()) { Text("Clear") }
                            }
                        }
                        items(state.publishers, key = { "pub-" + it.publisherId }) { row ->
                            val on = row.publisherId in selectedPublishers
                            ListItem(
                                headlineContent = { Text(row.name, fontWeight = FontWeight.SemiBold) },
                                supportingContent = {
                                    Text(reportStages.joinToString(" · ") { "${it.reportLabel()} ${row.counts[it]}" } + " · Total ${row.counts.total}")
                                },
                                leadingContent = { Checkbox(checked = on, onCheckedChange = { v -> selectedPublishers = if (v) selectedPublishers + row.publisherId else selectedPublishers - row.publisherId }) },
                                modifier = Modifier.clickable { selectedPublishers = if (on) selectedPublishers - row.publisherId else selectedPublishers + row.publisherId },
                            )
                        }
                    }
                    HouseholderExportScope.SELECTED_HOUSEHOLDERS -> {
                        val matching = state.entries.filter { matchesReportSearch(it.person, query, it.assignedPublisher) }
                            .sortedWith(HouseholderReportSort.NAME.comparator())
                        item {
                            SectionLabel("Householders")
                            OutlinedTextField(
                                value = query, onValueChange = { query = it }, singleLine = true,
                                placeholder = { Text("Name, place, status or publisher") },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                trailingIcon = if (query.isEmpty()) null else ({ IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, contentDescription = "Clear search") } }),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                                OutlinedButton(onClick = { selectedHouseholders = state.authorizedIds }, enabled = state.entries.isNotEmpty()) {
                                    Icon(Icons.Rounded.DoneAll, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Select All (${state.entries.size})")
                                }
                                if (query.isNotBlank()) OutlinedButton(onClick = { selectedHouseholders = selectedHouseholders + matching.map { it.person.id } }, enabled = matching.isNotEmpty()) {
                                    Text("Select All Filtered (${matching.size})")
                                }
                                OutlinedButton(onClick = { selectedHouseholders = emptySet() }, enabled = selectedHouseholders.isNotEmpty()) {
                                    Icon(Icons.Rounded.RemoveDone, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Clear")
                                }
                            }
                            Text(
                                if (selectedHouseholders.isEmpty()) "Nothing selected yet" else "${plural(selectedHouseholders.size, "householder")} selected",
                                fontWeight = FontWeight.Bold,
                                color = if (selectedHouseholders.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 4.dp, top = 6.dp),
                            )
                        }
                        items(matching, key = { "hh-" + it.person.id }) { e ->
                            val on = e.person.id in selectedHouseholders
                            HouseholderTile(e, showPublisher = isGroup, selected = on, onSelect = { v -> selectedHouseholders = if (v) selectedHouseholders + e.person.id else selectedHouseholders - e.person.id })
                        }
                    }
                    HouseholderExportScope.FILTERED -> item {
                        SectionLabel("Filters")
                        HouseholderFilterPanel(filter, { filter = it }, state.entries, if (isGroup) state.publishers else null)
                        Text(
                            "${plural(current.householderCount, "householder")} match",
                            fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 6.dp),
                        )
                    }
                    HouseholderExportScope.ALL -> Unit
                }

                // B — report type
                item { Spacer(Modifier.height(6.dp)); SectionLabel("Report type") }
                item {
                    Card {
                        HouseholderReportType.entries.forEach { t ->
                            ListItem(
                                headlineContent = { Text(t.label, fontWeight = if (type == t) FontWeight.Bold else FontWeight.Medium) },
                                supportingContent = { Text(t.description) },
                                leadingContent = { Icon(if (t == HouseholderReportType.RECORDS_ONLY) Icons.Rounded.ListAlt else Icons.Rounded.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                trailingContent = { RadioButton(selected = type == t, onClick = { type = t }) },
                                modifier = Modifier.clickable { type = t },
                            )
                        }
                    }
                }

                // C — sort and output
                item {
                    SectionLabel("Sort by")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HouseholderReportSort.entries.filter { isGroup || !it.groupOnly }.forEach { s ->
                            FilterChip(selected = sort == s, onClick = { sort = s }, label = { Text(s.label) })
                        }
                    }
                    if (isGroup && current.publishers.size > 1) Text(
                        "An FS Group report is arranged publisher by publisher; this order applies within each publisher.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp),
                    )
                    SectionLabel("Output", Modifier.padding(top = 8.dp))
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        HouseholderReportFormat.entries.forEachIndexed { i, f ->
                            SegmentedButton(
                                selected = format == f, onClick = { format = f },
                                shape = SegmentedButtonDefaults.itemShape(i, HouseholderReportFormat.entries.size),
                            ) { Text(f.label, maxLines = 1) }
                        }
                    }
                    Text(
                        when (format) {
                            HouseholderReportFormat.PDF -> "Print, save or share a formatted PDF report."
                            HouseholderReportFormat.WORD -> "Save or share an editable Word document laid out like the PDF (repeated table headers, page numbers)."
                            HouseholderReportFormat.EXCEL -> "Save or share an Excel workbook (Summary, Householders" + (if (type == HouseholderReportType.WITH_VISITS) " and Visit Records" else "") + " sheets)."
                        },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                }

                // D — summary
                item { SectionLabel("Summary") }
                item {
                    Card { Column(Modifier.padding(14.dp)) { SummaryView(current) } }
                    if (current.isEmpty && state.loaded) Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                        Text(
                            when (exportScope) {
                                HouseholderExportScope.ALL -> "There are no householder records to export yet."
                                HouseholderExportScope.SELECTED_PUBLISHERS -> "Select at least one publisher who has householder records."
                                HouseholderExportScope.SELECTED_HOUSEHOLDERS -> "Select at least one householder to export."
                                HouseholderExportScope.FILTERED -> "No householders match these filters."
                            },
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                }

                // E — file
                item { SectionLabel("File") }
                item {
                    Card {
                        Column(Modifier.padding(14.dp)) {
                            InfoRow("Generated by", state.generatedBy.ifBlank { "Loading your name…" })
                            InfoRow("File type", format.label)
                            InfoRow("File name", reportFileName(current, format))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    PrivacyNote()
                    Spacer(Modifier.height(24.dp))
                }
            }
        }

        if (showDestination) DestinationSheet(
            draft = current,
            format = format,
            onDismiss = { showDestination = false },
            onChoose = { destination ->
                showDestination = false
                scope.launch { make()?.let { (file, data) -> deliver(file, data, destination) } }
            },
        )

        preview?.let { (file, data) ->
            ReportPreview(file = file, data = data, onBack = { preview = null }, onClose = { preview = null; onClose() }, onDeliver = { deliver(file, data, it) })
        }
    }
}

/** The totals of what the report includes, as on the printed summary, with the per-publisher table of an FS Group report. */
@Composable
private fun SummaryView(d: HouseholderReportData) {
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
        Text("Classification", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text("Total", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    reportStages.forEach { s ->
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(stageColor(s), RoundedCornerShape(5.dp)))
            Text(s.reportLabel(), modifier = Modifier.weight(1f).padding(start = 8.dp))
            Text(d.included[s].toString(), fontWeight = FontWeight.SemiBold)
        }
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text("Total Householders", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text(d.included.total.toString(), fontWeight = FontWeight.Bold)
    }
    if (d.withVisits) Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text("Total Visit Records", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text(d.visitCount.toString(), fontWeight = FontWeight.Bold)
    }
    if (d.groupReport && d.publishers.size > 1) {
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        Text("Per publisher", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        d.publishers.forEach { s ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                Text(s.name, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                Text(
                    "S ${s.counts[PipelineStage.SEARCHING]} · RV ${s.counts[PipelineStage.RETURN_VISIT]} · BS ${s.counts[PipelineStage.BIBLE_STUDY]} · ${s.counts.total}",
                    style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
    HorizontalDivider(Modifier.padding(vertical = 8.dp))
    InfoRow("Report type", d.type.label)
    InfoRow("Export scope", d.scope.label)
    d.filterText?.let { InfoRow("Filters", it) }
    InfoRow("Sorted by", d.sort.label)
}

/** The last step: what will be exported, the privacy notice, and where it goes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DestinationSheet(draft: HouseholderReportData, format: HouseholderReportFormat, onDismiss: () -> Unit, onChoose: (ReportDestination) -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 8.dp).navigationBarsPadding()) {
            Text(
                "${draft.scope.label}: ${plural(draft.householderCount, "householder")}",
                fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
            Text(draft.type.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 12.dp))
            if (draft.scope != HouseholderExportScope.ALL) {
                Column(Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp)) {
                    draft.entries.forEach { e -> Text("• ${reportName(e.person)}  (${e.person.pipelineStage.reportLabel()})", style = MaterialTheme.typography.bodySmall) }
                }
            }
            Surface(
                color = Color(0x14B26A00), shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().padding(12.dp).border(1.dp, Color(0x66B26A00), RoundedCornerShape(10.dp)),
            ) { Box(Modifier.padding(10.dp)) { PrivacyNote() } }
            ListItem(
                headlineContent = { Text("Print") },
                leadingContent = { Icon(Icons.Rounded.Print, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                modifier = Modifier.clickable { onChoose(ReportDestination.PRINT) },
            )
            ListItem(
                headlineContent = { Text("Export ${format.label} (Save to Device)") },
                leadingContent = { Icon(Icons.Rounded.SaveAlt, contentDescription = null, tint = Color(0xFF2E7D32)) },
                modifier = Modifier.clickable { onChoose(ReportDestination.SAVE) },
            )
            ListItem(
                headlineContent = { Text("Share…") },
                leadingContent = { Icon(Icons.Rounded.Share, contentDescription = null, tint = Color(0xFF1565C0)) },
                modifier = Modifier.clickable { onChoose(ReportDestination.SHARE) },
            )
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
        }
    }
}

/**
 * The report exactly as it will be exported: the real PDF pages, or for Excel the rows of its Householders sheet, with
 * Print (PDF), Save and Share, and Copy Coordinates. Back returns to the options.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReportPreview(file: File, data: HouseholderReportData, onBack: () -> Unit, onClose: () -> Unit, onDeliver: (ReportDestination) -> Unit) {
    val context = LocalContext.current
    val format = HouseholderReportFormat.entries.firstOrNull { it.extension == file.extension } ?: HouseholderReportFormat.PDF
    val coordinates = remember(data) { coordinatesForCopy(data) }
    // A Word file is previewed as its PDF layout (the same title, header, sections, tables and summary).
    val pages by produceState<File?>(if (format == HouseholderReportFormat.PDF) file else null, file) {
        if (format == HouseholderReportFormat.WORD) value = runCatching { withContext(Dispatchers.IO) { HouseholderReportFiles.writePrintable(context, data) } }.getOrNull()
    }
    var fullScreen by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = { if (fullScreen) fullScreen = false else onBack() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        FullScreenDialogWindow()
        Scaffold(
            topBar = {
                if (!fullScreen) TopAppBar(
                    title = { Text(if (format == HouseholderReportFormat.EXCEL) "Excel preview" else data.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to options") } },
                    actions = {
                        if (coordinates.isNotEmpty()) IconButton(onClick = {
                            (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Coordinates", coordinates))
                            Toast.makeText(context, "Coordinates copied", Toast.LENGTH_SHORT).show()
                        }) { Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy coordinates") }
                        if (format != HouseholderReportFormat.EXCEL) IconButton(onClick = { fullScreen = true }) { Icon(Icons.Rounded.Fullscreen, contentDescription = "Full screen") }
                        IconButton(onClick = { onDeliver(ReportDestination.PRINT) }) { Icon(Icons.Rounded.Print, contentDescription = "Print") }
                        IconButton(onClick = { onDeliver(ReportDestination.SAVE) }) { Icon(Icons.Rounded.SaveAlt, contentDescription = "Export ${format.label}") }
                        IconButton(onClick = { onDeliver(ReportDestination.SHARE) }) { Icon(Icons.Rounded.Share, contentDescription = "Share") }
                        IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, contentDescription = "Close") }
                    },
                )
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                Column(Modifier.fillMaxSize()) {
                    if (!fullScreen) Surface(color = Color(0x14B26A00), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Text(file.name, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(4.dp))
                            PrivacyNote()
                        }
                    }
                    when {
                        format == HouseholderReportFormat.EXCEL -> ExcelRows(data, Modifier.weight(1f))
                        pages != null -> PdfPageViewer(pages!!, Modifier.weight(1f))
                        else -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    }
                }
                if (fullScreen) FilledTonalIconButton(
                    onClick = { fullScreen = false },
                    modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp),
                ) { Icon(Icons.Rounded.FullscreenExit, contentDescription = "Exit full screen") }
            }
        }
    }
}

/** The Householders sheet of an Excel export, row by row (the workbook itself opens in any spreadsheet app). */
@Composable
private fun ExcelRows(d: HouseholderReportData, modifier: Modifier) {
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            Text(
                "Sheets: Summary, Householders" + (if (d.withVisits) ", Visit Records" else "") + " · ${plural(d.householderCount, "householder")}" +
                    if (d.withVisits) " · ${plural(d.visitCount, "visit record")}" else "",
                style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
            )
        }
        items(d.entries.size) { i ->
            val e = d.entries[i]
            Card {
                Column(Modifier.fillMaxWidth().padding(10.dp)) {
                    Text("${i + 1}. ${reportName(e.person)}", fontWeight = FontWeight.Bold)
                    Text("${e.person.pipelineStage.reportLabel()} · Assigned Publisher: ${e.assignedPublisher}", style = MaterialTheme.typography.bodySmall)
                    Text(householderLocation(e.person), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(plural(e.visitCount, "visit"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/**
 * Makes this full-screen dialog's window really cover the whole screen, behind the status and navigation bars. Without it some phones
 * (seen on Android 17) limit the window to the area between the bars while Compose sizes the content to the full display height, so the
 * bottom of the dialog - the Cancel / Preview / Print / Export bar - is cut off below the screen. The content keeps clear of the bars
 * itself (TopAppBar and navigationBarsPadding read the window insets).
 */
@Composable
internal fun FullScreenDialogWindow() {
    val window = (androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
    // The bars now sit over this dialog's own background: dark icons on a light theme, light icons on a dark one.
    val lightBackground = MaterialTheme.colorScheme.background.luminance() > 0.5f
    LaunchedEffect(window, lightBackground) {
        val w = window ?: return@LaunchedEffect
        androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).apply {
            isAppearanceLightStatusBars = lightBackground
            isAppearanceLightNavigationBars = lightBackground
        }
        w.attributes = w.attributes.apply {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                fitInsetsTypes = 0
                fitInsetsSides = 0
                layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }
}
