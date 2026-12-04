package com.emfitsolutions.gopreach.ui.screens.householders

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Checkbox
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
import com.emfitsolutions.gopreach.data.report.LOCATION_NOT_RECORDED
import com.emfitsolutions.gopreach.data.report.LastVisitFilter
import com.emfitsolutions.gopreach.data.report.VisitRecordsFilter
import com.emfitsolutions.gopreach.data.report.householderLocation
import com.emfitsolutions.gopreach.data.report.reportLabel
import com.emfitsolutions.gopreach.data.report.reportName
import com.emfitsolutions.gopreach.data.report.reportStages
import com.emfitsolutions.gopreach.data.report.statusFilterLabel
import java.util.Locale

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
) {
    val p = e.person
    val location = householderLocation(p)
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

private fun String?.cleanPlace(): String? = this?.trim()?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotEmpty() && !it.equals("null", true) }

private fun distinctPlaces(values: List<String?>): List<String> =
    values.mapNotNull { it.cleanPlace() }.distinctBy { it.lowercase(Locale.ROOT) }.sortedBy { it.lowercase(Locale.ROOT) }

private fun String?.samePlace(other: String?) = this.cleanPlace()?.lowercase(Locale.ROOT) == other.cleanPlace()?.lowercase(Locale.ROOT)

/**
 * The search and filters of the Householder Records pages and of a Filtered Records export: status, name, province,
 * municipality, barangay (each list only offers places of the records inside), last visit date, with / without visit
 * records, and — for an FS Group officer — the assigned publisher. [entries] are the authorized records only.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HouseholderFilterPanel(
    filter: HouseholderRecordFilter,
    onChange: (HouseholderRecordFilter) -> Unit,
    entries: List<HouseholderReportEntry>,
    publishers: List<PublisherSummaryRow>?,
    showSearch: Boolean = true,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showSearch) HouseholderSearchField(filter.query) { onChange(filter.copy(query = it)) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (listOf<PipelineStage?>(null) + reportStages).forEach { s ->
                val count = if (s == null) entries.size else entries.count { it.person.pipelineStage == s }
                FilterChip(
                    selected = filter.stage == s,
                    onClick = { onChange(filter.copy(stage = s)) },
                    label = { Text("${statusFilterLabel(s)} ($count)") },
                    leadingIcon = if (s == null) null else ({ Box(Modifier.size(10.dp).background(stageColor(s), RoundedCornerShape(5.dp))) }),
                )
            }
        }
        val people = entries.map { it.person }
        val provinces = distinctPlaces(people.map { it.province })
        val municipalities = distinctPlaces(people.filter { filter.province == null || it.province.samePlace(filter.province) }.map { it.cityMunicipality })
        val barangays = distinctPlaces(
            people.filter { (filter.province == null || it.province.samePlace(filter.province)) && (filter.municipality == null || it.cityMunicipality.samePlace(filter.municipality)) }
                .map { it.barangay },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OptionDropdown("Province", filter.province, provinces, { onChange(filter.copy(province = it, municipality = null, barangay = null)) }, Modifier.weight(1f))
            OptionDropdown("Municipality / City", filter.municipality, municipalities, { onChange(filter.copy(municipality = it, barangay = null)) }, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OptionDropdown("Barangay", filter.barangay, barangays, { onChange(filter.copy(barangay = it)) }, Modifier.weight(1f))
            OptionDropdown(
                "Last Visit Date", filter.lastVisit.takeIf { it != LastVisitFilter.ANY }?.label,
                LastVisitFilter.entries.drop(1).map { it.label },
                { v -> onChange(filter.copy(lastVisit = LastVisitFilter.entries.firstOrNull { it.label == v } ?: LastVisitFilter.ANY)) },
                Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OptionDropdown(
                "Visit Records", filter.visitRecords.takeIf { it != VisitRecordsFilter.ANY }?.label,
                VisitRecordsFilter.entries.drop(1).map { it.label },
                { v -> onChange(filter.copy(visitRecords = VisitRecordsFilter.entries.firstOrNull { it.label == v } ?: VisitRecordsFilter.ANY)) },
                Modifier.weight(1f),
            )
            if (publishers != null) {
                val names = publishers.map { it.name }
                OptionDropdown(
                    "Assigned Publisher", publishers.firstOrNull { it.publisherId == filter.publisherId }?.name, names,
                    { v -> onChange(filter.copy(publisherId = publishers.firstOrNull { it.name == v }?.publisherId)) },
                    Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
        }
        if (filter.isActive) TextButton(onClick = { onChange(HouseholderRecordFilter()) }) { Text("Clear all filters") }
    }
}
