package com.emfitsolutions.gopreach.ui.screens.householders

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emfitsolutions.gopreach.data.model.PipelineStage
import com.emfitsolutions.gopreach.data.report.HouseholderRecordFilter
import com.emfitsolutions.gopreach.data.report.HouseholderReportEntry
import com.emfitsolutions.gopreach.data.report.HouseholderReportPdf
import com.emfitsolutions.gopreach.data.report.HouseholderReportSort
import com.emfitsolutions.gopreach.data.report.PlaceFilterBy
import com.emfitsolutions.gopreach.data.report.PlaceOption
import com.emfitsolutions.gopreach.data.report.TerritoryScope
import com.emfitsolutions.gopreach.data.report.barangayOptions
import com.emfitsolutions.gopreach.data.report.municipalityOptions
import com.emfitsolutions.gopreach.data.report.normalizePlace
import com.emfitsolutions.gopreach.data.report.placeOptionKey
import com.emfitsolutions.gopreach.data.report.LOCATION_NOT_RECORDED
import com.emfitsolutions.gopreach.data.report.LastVisitFilter
import com.emfitsolutions.gopreach.data.report.VisitRecordsFilter
import com.emfitsolutions.gopreach.data.report.formatReportDate
import com.emfitsolutions.gopreach.data.report.householderLocation
import com.emfitsolutions.gopreach.data.report.reportCoordinates
import com.emfitsolutions.gopreach.data.report.reportLabel
import com.emfitsolutions.gopreach.data.report.reportName
import com.emfitsolutions.gopreach.data.report.reportStages
import com.emfitsolutions.gopreach.data.report.statusFilterLabel
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

internal fun stageColor(stage: PipelineStage) = Color(HouseholderReportPdf.statusColor(stage))

internal fun plural(n: Int, one: String, many: String = "${one}s") = "$n ${if (n == 1) one else many}"

@Composable
internal fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(Locale.ROOT),
        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
        color = MaterialTheme.colorScheme.primary, modifier = modifier.padding(start = 4.dp, top = 6.dp, bottom = 4.dp),
    )
}

@Composable
internal fun InfoRow(label: String, value: String) {
    Row(Modifier.padding(vertical = 3.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(120.dp))
        Text(value, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
    }
}

@Composable
internal fun StatusPill(stage: PipelineStage) {
    val color = stageColor(stage)
    Text(
        stage.reportLabel(),
        color = color, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall,
        modifier = Modifier.border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
internal fun PrivacyNote() {
    Row(verticalAlignment = Alignment.Top) {
        Icon(Icons.Rounded.Lock, contentDescription = null, tint = Color(0xFFB26A00), modifier = Modifier.size(16.dp).padding(top = 2.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            "Exported and printed files contain names, contact details, locations and visit notes, and are not protected by GoPreach once they leave the app. " +
                "Keep them safe and share them only with people who are authorized to see them.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * One householder in a list: name (in capitals), status, visits, location and — when [showPublisher] — the Assigned
 * Publisher. With [selected] it has a checkbox; [onOpen] opens its details when the row (not the box) is tapped.
 */
@Composable
internal fun HouseholderTile(
    e: HouseholderReportEntry,
    showPublisher: Boolean,
    selected: Boolean?,
    onSelect: (Boolean) -> Unit = {},
    onOpen: (() -> Unit)? = null,
    /** Opens the record at its Visit History; with [onOpen], the row gets "Details" and "Visit History" buttons. */
    onHistory: (() -> Unit)? = null,
) {
    val p = e.person
    val location = householderLocation(p)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
            .then(
                when {
                    onOpen != null -> Modifier.clickable(onClick = onOpen)
                    selected != null -> Modifier.clickable { onSelect(!selected) }
                    else -> Modifier
                },
            )
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        if (selected != null) Checkbox(checked = selected, onCheckedChange = onSelect)
        Column(Modifier.weight(1f)) {
            Text(reportName(p), fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 3.dp)) {
                StatusPill(p.pipelineStage)
                Text("  ${plural(e.visitCount, "visit")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (showPublisher) Text(
                "Assigned Publisher: ${e.assignedPublisher}", style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 2.dp),
            )
            Text(
                location, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp),
                color = if (location == LOCATION_NOT_RECORDED) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "GPS: ${reportCoordinates(p)}  ·  Last visit: ${e.lastVisitDate?.let { formatReportDate(it) } ?: "None"}",
                style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp),
            )
            if (onOpen != null && onHistory != null) Row(Modifier.padding(top = 2.dp)) {
                TextButton(onClick = onOpen, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp), modifier = Modifier.heightIn(min = 30.dp)) { Text("View Details", style = MaterialTheme.typography.labelMedium) }
                TextButton(onClick = onHistory, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp), modifier = Modifier.heightIn(min = 30.dp)) {
                    Text("Visit History (${e.visitCount})", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
internal fun HouseholderSearchField(query: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = query, onValueChange = onChange, singleLine = true,
        placeholder = { Text("Householder name, place or publisher") },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = if (query.isEmpty()) null else ({ IconButton(onClick = { onChange("") }) { Icon(Icons.Rounded.Close, contentDescription = "Clear search") } }),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** A labelled button that opens a list of [options]; "All" (null) clears it. */
@Composable
internal fun OptionDropdown(label: String, value: String?, options: List<String>, onSelect: (String?) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }, enabled = options.isNotEmpty() || value != null, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(value ?: "All", maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (value != null) FontWeight.Bold else FontWeight.Normal)
            }
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("All") }, onClick = { open = false; onSelect(null) })
            options.forEach { o -> DropdownMenuItem(text = { Text(o) }, onClick = { open = false; onSelect(o) }) }
        }
    }
}

/**
 * A labelled dropdown whose list can be searched: [allLabel] (null) first, then [options] as (key, label). A search box
 * appears at the top of a long list and narrows it as the person types.
 */
@Composable
internal fun SearchableDropdown(
    label: String,
    selectedKey: String?,
    allLabel: String,
    options: List<Pair<String, String>>,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    val current = options.firstOrNull { it.first == selectedKey }?.second
    Box(modifier) {
        OutlinedButton(onClick = { search = ""; open = true }, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Text(current ?: allLabel, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (current != null) FontWeight.Bold else FontWeight.Normal)
            }
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 360.dp)) {
            if (options.size > 7) {
                OutlinedTextField(
                    value = search, onValueChange = { search = it }, singleLine = true,
                    placeholder = { Text("Search $label".lowercase(Locale.ROOT).replaceFirstChar { it.uppercase() }) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    modifier = Modifier.padding(horizontal = 8.dp).width(260.dp),
                )
            }
            DropdownMenuItem(text = { Text(allLabel, fontWeight = if (selectedKey == null) FontWeight.Bold else FontWeight.Normal) }, onClick = { open = false; onSelect(null) })
            val words = search.lowercase(Locale.ROOT).split(' ').filter { it.isNotBlank() }
            options.filter { (_, l) -> words.all { l.lowercase(Locale.ROOT).contains(it) } }.forEach { (k, l) ->
                DropdownMenuItem(
                    text = { Text(l, fontWeight = if (k == selectedKey) FontWeight.Bold else FontWeight.Normal, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    onClick = { open = false; onSelect(k) },
                )
            }
        }
    }
}

/**
 * The filters of the Householder Records pages and of a Filtered Records export, all working together:
 * Filter By (All / Municipality / Barangay) with the Territory Scope and the cascading Municipality → Barangay lists
 * (the FS Group's assigned territory by default, or every place with a record), the assigned publisher (FS Group
 * officers), the status, the last visit date and whether there are visit records; and, where given, the sort order.
 * [entries] are the authorized records only, so no choice here can reach a record the person may not see.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HouseholderFilterPanel(
    filter: HouseholderRecordFilter,
    onChange: (HouseholderRecordFilter) -> Unit,
    entries: List<HouseholderReportEntry>,
    publishers: List<PublisherSummaryRow>?,
    showSearch: Boolean = true,
    sort: HouseholderReportSort? = null,
    onSort: ((HouseholderReportSort) -> Unit)? = null,
) {
    val people = entries.map { it.person }
    val hasTerritory = filter.assigned.isNotEmpty()
    val territory = if (hasTerritory) filter.territory else TerritoryScope.ALL
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (showSearch) HouseholderSearchField(filter.query) { onChange(filter.copy(query = it)) }

        // 1. Where: Province → Municipality → Barangay.
        FilterGroup("Location") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SearchableDropdown(
                    "Filter By", filter.filterBy.takeIf { it != PlaceFilterBy.ALL }?.name, PlaceFilterBy.ALL.label,
                    PlaceFilterBy.entries.drop(1).map { it.name to it.label },
                    { k -> onChange(filter.copy(filterBy = k?.let { PlaceFilterBy.valueOf(it) } ?: PlaceFilterBy.ALL, province = null, municipality = null, barangay = null)) },
                    Modifier.weight(1f),
                )
                if (filter.filterBy != PlaceFilterBy.ALL && hasTerritory) {
                    SearchableDropdown(
                        "Territory Scope", filter.territory.takeIf { it != TerritoryScope.ASSIGNED }?.name, TerritoryScope.ASSIGNED.label,
                        listOf(TerritoryScope.ALL.name to TerritoryScope.ALL.label),
                        { k -> onChange(filter.copy(territory = if (k == null) TerritoryScope.ASSIGNED else TerritoryScope.ALL, province = null, municipality = null, barangay = null)) },
                        Modifier.weight(1f),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
            }
            if (filter.filterBy != PlaceFilterBy.ALL) {
                val municipalities = municipalityOptions(filter.assigned, people, territory)
                val selectedMunicipality = municipalities.firstOrNull { filter.municipality != null && samePlaceOption(it, filter.province, filter.municipality, null) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SearchableDropdown(
                        "Municipality", selectedMunicipality?.key, "All Municipalities", municipalities.map { it.key to it.label },
                        { k ->
                            val o = municipalities.firstOrNull { it.key == k }
                            onChange(filter.copy(province = o?.province?.takeIf { it.isNotBlank() }, municipality = o?.municipality, barangay = null))
                        },
                        Modifier.weight(1f),
                    )
                    if (filter.filterBy == PlaceFilterBy.BARANGAY) {
                        val barangays = barangayOptions(filter.assigned, people, territory, selectedMunicipality)
                        val selectedBarangay = barangays.firstOrNull { filter.barangay != null && samePlaceOption(it, filter.province, filter.municipality ?: it.municipality, filter.barangay) }
                        SearchableDropdown(
                            "Barangay", selectedBarangay?.key, "All Barangays", barangays.map { it.key to it.label },
                            { k ->
                                val o = barangays.firstOrNull { it.key == k }
                                onChange(
                                    if (o == null) filter.copy(province = selectedMunicipality?.province?.takeIf { it.isNotBlank() }, municipality = selectedMunicipality?.municipality, barangay = null)
                                    else filter.copy(province = o.province.takeIf { it.isNotBlank() }, municipality = o.municipality, barangay = o.barangay),
                                )
                            },
                            Modifier.weight(1f),
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
                if (!hasTerritory) Text(
                    "No territory is assigned to your FS Group, so the places of your records are listed.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // 2. Status: one or more.
        FilterGroup("Status (choose one or more)") {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = filter.stages.isEmpty(),
                    onClick = { onChange(filter.copy(stages = emptySet())) },
                    label = { Text("All Statuses (${entries.size})") },
                )
                reportStages.forEach { s ->
                    val count = entries.count { it.person.pipelineStage == s }
                    FilterChip(
                        selected = s in filter.stages,
                        onClick = { onChange(filter.copy(stages = if (s in filter.stages) filter.stages - s else filter.stages + s)) },
                        label = { Text("${statusFilterLabel(s)} ($count)") },
                        leadingIcon = { Box(Modifier.size(10.dp).background(stageColor(s), RoundedCornerShape(5.dp))) },
                    )
                }
            }
        }

        // 3. Whose records, and their order.
        val withSort = sort != null && onSort != null
        if (publishers != null || withSort) {
            FilterGroup(if (publishers != null && withSort) "Publisher and Order" else if (publishers != null) "Publisher" else "Order") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (publishers != null) PublisherDropdown(filter, onChange, publishers, Modifier.weight(1f))
                    if (withSort) SortDropdown(sort!!, onSort!!, groupReport = publishers != null, Modifier.weight(1f)) else Spacer(Modifier.weight(1f))
                }
            }
        }

        // 4. Visits: how long ago, whether any, or a date range.
        FilterGroup("Visits") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OptionDropdown(
                    "Last Visit Date", filter.lastVisit.takeIf { it != LastVisitFilter.ANY }?.label,
                    LastVisitFilter.entries.drop(1).map { it.label },
                    { v -> onChange(filter.copy(lastVisit = LastVisitFilter.entries.firstOrNull { it.label == v } ?: LastVisitFilter.ANY)) },
                    Modifier.weight(1f),
                )
                OptionDropdown(
                    "Visit Records", filter.visitRecords.takeIf { it != VisitRecordsFilter.ANY }?.label,
                    VisitRecordsFilter.entries.drop(1).map { it.label },
                    { v -> onChange(filter.copy(visitRecords = VisitRecordsFilter.entries.firstOrNull { it.label == v } ?: VisitRecordsFilter.ANY)) },
                    Modifier.weight(1f),
                )
            }
            VisitRangeField(filter, onChange)
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            OutlinedButton(onClick = { onChange(filter.cleared()) }, enabled = filter.isActive) {
                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Reset Filters")
            }
        }
    }
}

/** How many kinds of filter are on (the search box is not counted: it shows itself). */
internal fun activeFilterCount(f: HouseholderRecordFilter): Int = listOf(
    f.stages.isNotEmpty(),
    f.filterBy != PlaceFilterBy.ALL || f.province != null || f.municipality != null || f.barangay != null,
    f.publisherId != null,
    f.lastVisit != LastVisitFilter.ANY,
    f.visitRecords != VisitRecordsFilter.ANY,
    f.visitedFrom != null || f.visitedTo != null,
).count { it }

/** One titled box of the filter panel. */
@Composable
private fun FilterGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

/** "Last Visited Between": a custom date range (both days included); the × clears it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VisitRangeField(filter: HouseholderRecordFilter, onChange: (HouseholderRecordFilter) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val has = filter.visitedFrom != null || filter.visitedTo != null
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
            Icon(Icons.Rounded.DateRange, contentDescription = null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text("Last Visited Between", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Text(
                    if (has) "${filter.visitedFrom?.let { formatReportDate(it) } ?: "…"} – ${filter.visitedTo?.let { formatReportDate(it) } ?: "…"}" else "Any date",
                    maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (has) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
        if (has) IconButton(onClick = { onChange(filter.copy(visitedFrom = null, visitedTo = null)) }) { Icon(Icons.Rounded.Close, contentDescription = "Clear the date range") }
    }
    if (open) {
        val state = rememberDateRangePickerState(
            initialSelectedStartDateMillis = filter.visitedFrom?.let(::utcMidnightOf),
            initialSelectedEndDateMillis = filter.visitedTo?.let(::utcMidnightOf),
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(enabled = state.selectedStartDateMillis != null, onClick = {
                    val start = state.selectedStartDateMillis
                    val end = state.selectedEndDateMillis ?: start
                    onChange(filter.copy(visitedFrom = start?.let { localDayBound(it, endOfDay = false) }, visitedTo = end?.let { localDayBound(it, endOfDay = true) }))
                    open = false
                }) { Text("Apply") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
        ) {
            DateRangePicker(
                state = state,
                title = { Text("Last visited between", modifier = Modifier.padding(start = 24.dp, top = 16.dp)) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** The picker's day (UTC midnight) of a local moment. */
private fun utcMidnightOf(localMillis: Long): Long {
    val local = Calendar.getInstance().apply { timeInMillis = localMillis }
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear(); set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
}

/** The start (or the last millisecond) of the picker's day [utcMillis] on this phone's clock. */
private fun localDayBound(utcMillis: Long, endOfDay: Boolean): Long {
    val day = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMillis }
    val local = Calendar.getInstance().apply {
        clear(); set(day.get(Calendar.YEAR), day.get(Calendar.MONTH), day.get(Calendar.DAY_OF_MONTH))
    }
    return if (endOfDay) local.timeInMillis + 86_400_000L - 1 else local.timeInMillis
}

private fun samePlaceOption(o: PlaceOption, province: String?, municipality: String?, barangay: String?): Boolean =
    o.key == placeOptionKey(province ?: o.province, municipality, barangay ?: o.barangay) ||
        (normalizePlace(o.municipality) == normalizePlace(municipality) && (barangay == null || normalizePlace(o.barangay) == normalizePlace(barangay)) &&
            (province == null || normalizePlace(province) == normalizePlace(o.province)))

@Composable
private fun PublisherDropdown(filter: HouseholderRecordFilter, onChange: (HouseholderRecordFilter) -> Unit, publishers: List<PublisherSummaryRow>, modifier: Modifier) {
    SearchableDropdown(
        "Publisher", filter.publisherId, "All Publishers", publishers.map { it.publisherId to it.name },
        { id -> onChange(filter.copy(publisherId = id)) }, modifier,
    )
}

@Composable
internal fun SortDropdown(sort: HouseholderReportSort, onSort: (HouseholderReportSort) -> Unit, groupReport: Boolean, modifier: Modifier) {
    val sorts = listOf(HouseholderReportSort.NAME, HouseholderReportSort.PUBLISHER, HouseholderReportSort.LOCATION, HouseholderReportSort.STATUS, HouseholderReportSort.LAST_VISIT)
        .filter { groupReport || !it.groupOnly }
    SearchableDropdown(
        "Sort By", sort.name.takeIf { sort != HouseholderReportSort.STATUS }, recordSortLabel(HouseholderReportSort.STATUS),
        sorts.filter { it != HouseholderReportSort.STATUS }.map { it.name to recordSortLabel(it) },
        { k -> onSort(k?.let { HouseholderReportSort.valueOf(it) } ?: HouseholderReportSort.STATUS) }, modifier,
    )
}

internal fun recordSortLabel(s: HouseholderReportSort): String = when (s) {
    HouseholderReportSort.NAME -> "Householder Name"
    HouseholderReportSort.PUBLISHER -> "Publisher Name"
    HouseholderReportSort.LOCATION -> "Location"
    HouseholderReportSort.STATUS -> "Status"
    HouseholderReportSort.LAST_VISIT -> "Most Recent Visit"
    HouseholderReportSort.DATE_CREATED -> s.label
}
