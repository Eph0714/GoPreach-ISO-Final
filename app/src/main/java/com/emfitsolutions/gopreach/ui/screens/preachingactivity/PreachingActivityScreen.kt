package com.emfitsolutions.gopreach.ui.screens.preachingactivity

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.emfitsolutions.gopreach.data.model.CreditHourCategory
import com.emfitsolutions.gopreach.data.model.PreachingActivity
import com.emfitsolutions.gopreach.data.repository.ActivityInput
import com.emfitsolutions.gopreach.domain.DailyRecord
import com.emfitsolutions.gopreach.domain.DayBounds
import com.emfitsolutions.gopreach.domain.HistoryPart
import com.emfitsolutions.gopreach.domain.HistoryPartSource
import com.emfitsolutions.gopreach.domain.MonthBounds
import com.emfitsolutions.gopreach.domain.formatDuration
import com.emfitsolutions.gopreach.ui.components.ActionButton
import com.emfitsolutions.gopreach.ui.components.ActionIconButton
import com.emfitsolutions.gopreach.ui.components.ActionKind
import com.emfitsolutions.gopreach.ui.components.AlertDialog
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Date
import java.util.Locale

private val Green = Color(0xFF2E7D32)
private val Red = Color(0xFFC62828)

private fun monthLabel(month: Long) = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(month))

/** "Dec. 10" (May has no dot), as Ministry Coordinates Tracker shows a date of Preaching History. */
fun historyDate(dayStart: Long): String {
    val d = Instant.ofEpochMilli(dayStart).atZone(ZoneId.systemDefault()).toLocalDate()
    val m = SimpleDateFormat("MMM", Locale.ENGLISH).format(Date(dayStart))
    return (if (m == "May") m else "$m.") + " ${d.dayOfMonth}"
}

private fun fullDate(dayStart: Long) = SimpleDateFormat("EEEE, MMMM d, yyyy", Locale.getDefault()).format(Date(dayStart))

private fun today(): Long = DayBounds.of(System.currentTimeMillis()).startInclusive

private fun shiftMonth(month: Long, by: Int): Long {
    val d = Instant.ofEpochMilli(month).atZone(ZoneId.systemDefault()).toLocalDate().withDayOfMonth(1).plusMonths(by.toLong())
    return d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
}

/**
 * Record Preaching Activity: the form (Section A), the month's summary (B) and Preaching History (C) on one page.
 * [editActivityId] opens an activity of the history in the form. Recorded once, it shows in My Planner, the Monthly
 * Report and Ministry Coordinates Tracker.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordPreachingActivityScreen(
    publisherPersonId: String,
    initialMonth: Long?,
    editActivityId: String?,
    onBack: () -> Unit,
    viewModel: PreachingActivityViewModel = koinViewModel(),
) {
    LaunchedEffect(publisherPersonId) { viewModel.start(publisherPersonId, initialMonth) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    fun say(text: String) { scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(text) } }

    // The form: a new activity, or one of the history being edited.
    var editing by remember { mutableStateOf<PreachingActivity?>(null) }
    var formKey by remember { mutableStateOf(0) }
    var showBin by remember { mutableStateOf(false) }
    var openedEdit by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(editActivityId, state.loading) {
        if (!openedEdit && editActivityId != null && !state.loading) {
            openedEdit = true
            val a = state.days.flatMap { it.parts }.firstOrNull { it.activity?.id == editActivityId }?.activity
            if (a != null) { editing = a; formKey++ }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (editing != null) "Edit Preaching Activity" else "Record Preaching Activity") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } },
                actions = {
                    IconButton(onClick = { showBin = true }, modifier = Modifier.testTag("activity-bin")) {
                        Icon(Icons.Rounded.RestoreFromTrash, contentDescription = "Recycle Bin")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .imePadding()
                .verticalScroll(scroll)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ActivityForm(
                key = formKey,
                state = state,
                editing = editing,
                onSave = { input ->
                    viewModel.save(input, editing?.dayStart) { why ->
                        if (why == null) {
                            say(if (editing != null) "Preaching activity updated." else "Preaching activity saved.")
                            editing = null
                            formKey++
                        } else {
                            say(why)
                        }
                    }
                },
                onCancel = {
                    if (editing != null) { editing = null; formKey++ } else onBack()
                },
                newId = viewModel::newId,
            )
            MonthBar(month = state.month, onMonth = viewModel::showMonth)
            MonthSummaryCard(state)
            PreachingHistorySection(
                state = state,
                onEdit = { a ->
                    editing = a
                    formKey++
                    scope.launch { scroll.animateScrollTo(0) }
                },
                onDeleted = ::say,
                viewModel = viewModel,
            )
        }
    }
    if (showBin) RecycleBinDialog(state = state, viewModel = viewModel, onDismiss = { showBin = false }, onResult = ::say)
}

/** Section A: the form. A Pioneer records time (and credit hours when needed); everyone else says whether they took part.
 * Bible Studies are never typed: they are counted from the Bible Study visits of the date. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActivityForm(
    key: Int,
    state: PreachingActivityUiState,
    editing: PreachingActivity?,
    onSave: (ActivityInput) -> Unit,
    onCancel: () -> Unit,
    newId: () -> String,
) {
    // Everything restarts when another activity is opened (or after a save).
    val id = remember(key) { editing?.id ?: newId() }
    var day by remember(key) { mutableStateOf(editing?.dayStart ?: today()) }
    var hours by remember(key) { mutableStateOf(editing?.let { (it.minutes / 60).toString() } ?: "") }
    var minutes by remember(key) { mutableStateOf(editing?.let { (it.minutes % 60).toString() } ?: "") }
    var withCredit by remember(key) { mutableStateOf((editing?.creditMinutes ?: 0) > 0) }
    var creditCategory by remember(key) { mutableStateOf(editing?.creditCategoryId) }
    var creditHours by remember(key) { mutableStateOf(editing?.let { (it.creditMinutes / 60).toString() } ?: "") }
    var creditMinutes by remember(key) { mutableStateOf(editing?.let { (it.creditMinutes % 60).toString() } ?: "") }
    var creditNote by remember(key) { mutableStateOf(editing?.creditNote.orEmpty()) }
    var participated by remember(key) { mutableStateOf(editing?.participated ?: true) }
    var remarks by remember(key) { mutableStateOf(editing?.remarks.orEmpty()) }
    var pickingDate by remember(key) { mutableStateOf(false) }

    val dayLocked = state.lockReason != null && MonthBounds.of(day).startInclusive == state.month
    val studiesOfDay = state.days.firstOrNull { it.dayStart == day }?.studyNames.orEmpty()

    Card(modifier = Modifier.fillMaxWidth().testTag("activity-form")) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { pickingDate = true }, modifier = Modifier.fillMaxWidth().testTag("activity-date")) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Date: ${fullDate(day)}", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (state.isPioneer) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("Hours", hours, { hours = it }, Modifier.weight(1f).testTag("activity-hours"))
                    NumberField("Minutes", minutes, { minutes = it }, Modifier.weight(1f).testTag("activity-minutes"))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Include Credit Hours", modifier = Modifier.weight(1f))
                    Switch(checked = withCredit, onCheckedChange = { withCredit = it }, modifier = Modifier.testTag("activity-credit-toggle"))
                }
                AnimatedVisibility(visible = withCredit) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CreditCategoryField(state.creditCategories, creditCategory) { creditCategory = it }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NumberField("Credit hours", creditHours, { creditHours = it }, Modifier.weight(1f))
                            NumberField("Credit minutes", creditMinutes, { creditMinutes = it }, Modifier.weight(1f))
                        }
                        OutlinedTextField(value = creditNote, onValueChange = { creditNote = it }, label = { Text("Credit hours note (optional)") }, modifier = Modifier.fillMaxWidth())
                    }
                }
            } else {
                Text("Participated in preaching", style = MaterialTheme.typography.titleSmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    YesNo("Yes", participated) { participated = true }
                    Spacer(Modifier.width(16.dp))
                    YesNo("No", !participated) { participated = false }
                }
            }
            Text(
                "Bible Studies: ${studiesOfDay.size}" + if (studiesOfDay.isEmpty()) " (counted from your Bible Study visits)" else " · " + studiesOfDay.joinToString(", "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("activity-bs"),
            )
            OutlinedTextField(value = remarks, onValueChange = { remarks = it }, label = { Text("Remarks (optional)") }, minLines = 2, modifier = Modifier.fillMaxWidth().testTag("activity-remarks"))
            if (dayLocked) Text(state.lockReason.orEmpty(), color = Red, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton(ActionKind.Cancel, onClick = onCancel, modifier = Modifier.weight(1f))
                ActionButton(
                    ActionKind.Save,
                    onClick = {
                        val m = (hours.toIntOrNull() ?: 0) * 60 + (minutes.toIntOrNull() ?: 0)
                        val c = if (withCredit) (creditHours.toIntOrNull() ?: 0) * 60 + (creditMinutes.toIntOrNull() ?: 0) else 0
                        onSave(
                            ActivityInput(
                                id = id, dayStart = day, minutes = m, creditMinutes = c,
                                creditCategoryId = if (withCredit) creditCategory else null, creditNote = if (withCredit) creditNote else "",
                                participated = participated, remarks = remarks,
                            ),
                        )
                    },
                    enabled = !dayLocked,
                    modifier = Modifier.weight(1f).testTag("activity-save"),
                )
            }
        }
    }

    if (pickingDate) {
        val zone = ZoneId.systemDefault()
        val utcOf = { local: Long -> Instant.ofEpochMilli(local).atZone(zone).toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }
        val maxUtc = utcOf(today())
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = utcOf(day),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= maxUtc
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    picker.selectedDateMillis?.let { utc ->
                        val d = Instant.ofEpochMilli(utc).atZone(ZoneOffset.UTC).toLocalDate()
                        day = d.atStartOfDay(zone).toInstant().toEpochMilli()
                    }
                    pickingDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text("Cancel") } },
        ) { DatePicker(state = picker) }
    }
}

@Composable
private fun NumberField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { v -> if (v.length <= 3 && v.all(Char::isDigit)) onChange(v) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

@Composable
private fun YesNo(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.selectable(selected = selected, onClick = onClick, role = Role.RadioButton).testTag("activity-participated-$label"),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, modifier = Modifier.padding(start = 4.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreditCategoryField(categories: List<CreditHourCategory>, selected: String?, onSelected: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val name = categories.firstOrNull { it.id == selected }?.name.orEmpty()
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
        OutlinedTextField(
            value = name,
            onValueChange = {},
            readOnly = true,
            label = { Text("Credit hours activity") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            categories.filter { it.active || it.id == selected }.forEach { c ->
                DropdownMenuItem(text = { Text(c.name) }, onClick = { onSelected(c.id); open = false })
            }
        }
    }
}

/** Previous / next month, current month by default; a month after the current one is never shown. */
@Composable
fun MonthBar(month: Long, onMonth: (Long) -> Unit) {
    val current = MonthBounds.of(System.currentTimeMillis()).startInclusive
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().testTag("activity-month-bar")) {
        IconButton(onClick = { onMonth(shiftMonth(month, -1)) }) { Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous month") }
        Text(monthLabel(month), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        IconButton(onClick = { onMonth(shiftMonth(month, 1)) }, enabled = month < current) { Icon(Icons.Rounded.ChevronRight, contentDescription = "Next month") }
    }
}

/** Section B: the month's totals, by role. Time is exact ("2h 30 min"). */
@Composable
fun MonthSummaryCard(state: PreachingActivityUiState) {
    val s = state.summary
    Card(modifier = Modifier.fillMaxWidth().testTag("activity-summary"), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Monthly Summary: ${monthLabel(state.month)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (state.isPioneer) {
                SummaryLine("Preaching time", formatDuration(s.preachingMinutes))
                SummaryLine("Credit hours", formatDuration(s.creditMinutes))
                SummaryLine("Total", formatDuration(s.totalMinutes), strong = true)
            } else {
                SummaryLine("Participated in preaching", if (s.participated) "Yes" else "No", strong = true)
            }
            SummaryLine("Bible Studies", s.bibleStudies.toString())
            state.lockReason?.let { why ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp), tint = Red)
                    Spacer(Modifier.width(4.dp))
                    Text(why, style = MaterialTheme.typography.bodySmall, color = Red)
                }
            }
        }
    }
}

@Composable
private fun SummaryLine(label: String, value: String, strong: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = if (strong) FontWeight.Bold else FontWeight.Normal)
    }
}

/**
 * Section C: Preaching History of the month, newest first — one record per date, expandable to its entries, each
 * with Edit and Delete (an entry not recorded as an activity — the timer, the Day tab, a credit-hour record — is
 * changed in My Planner and can be deleted here). Collapsible. Nothing can change in a locked month.
 */
@Composable
fun PreachingHistorySection(
    state: PreachingActivityUiState,
    onEdit: (PreachingActivity) -> Unit,
    onDeleted: (String) -> Unit,
    viewModel: PreachingActivityViewModel,
    onAdd: (() -> Unit)? = null,
) {
    var open by rememberSaveable { mutableStateOf(true) }
    var confirmDay by remember { mutableStateOf<DailyRecord?>(null) }
    var confirmPart by remember { mutableStateOf<HistoryPart?>(null) }
    Card(modifier = Modifier.fillMaxWidth().animateContentSize().testTag("activity-history")) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { open = !open }.testTag("activity-history-toggle")) {
                Text("Preaching History (${state.days.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = if (open) "Collapse" else "Expand")
            }
            if (open) {
                if (onAdd != null && !state.locked) {
                    ActionButton(ActionKind.Add, onClick = onAdd, label = "Add Preaching Activity", modifier = Modifier.fillMaxWidth().testTag("activity-history-add"))
                }
                if (state.days.isEmpty()) {
                    Text("Nothing recorded in ${monthLabel(state.month)}.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                state.days.forEachIndexed { i, day ->
                    if (i > 0) HorizontalDivider()
                    DayRow(
                        index = i,
                        day = day,
                        pioneer = state.isPioneer,
                        locked = state.locked,
                        categories = state.creditCategories,
                        onEdit = onEdit,
                        onDeleteDay = { confirmDay = day },
                        onDeletePart = { confirmPart = it },
                    )
                }
            }
        }
    }
    confirmDay?.let { day ->
        ConfirmDelete(
            text = "Delete the record of ${historyDate(day.dayStart)}? Its time and credit hours stop counting. You can restore it from the Recycle Bin.",
            onConfirm = { confirmDay = null; viewModel.deleteDay(day) { why -> onDeleted(why ?: "Moved to the Recycle Bin.") } },
            onDismiss = { confirmDay = null },
        )
    }
    confirmPart?.let { part ->
        ConfirmDelete(
            text = "Delete this entry of ${historyDate(part.dayStart)}? You can restore it from the Recycle Bin.",
            onConfirm = { confirmPart = null; viewModel.delete(part) { why -> onDeleted(why ?: "Moved to the Recycle Bin.") } },
            onDismiss = { confirmPart = null },
        )
    }
}

@Composable
private fun ConfirmDelete(text: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete") },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm, modifier = Modifier.testTag("activity-confirm-delete")) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun partLabel(p: HistoryPart, categories: List<CreditHourCategory>): String = when (p.source) {
    HistoryPartSource.ACTIVITY -> if (p.activity?.source == "MCT") "Recorded in Ministry Coordinates Tracker" else "Recorded activity"
    HistoryPartSource.PLANNER_TIME -> "My Planner time"
    HistoryPartSource.CREDIT -> "Credit hours" + (categories.firstOrNull { it.id == p.creditCategoryId }?.name?.let { ": $it" } ?: "")
    HistoryPartSource.TYPED_STUDIES -> "Bible Studies typed in My Planner"
}

private fun partSummary(p: HistoryPart, pioneer: Boolean): String = buildList {
    if (pioneer) {
        if (p.minutes > 0) add("Preaching ${formatDuration(p.minutes)}")
        if (p.creditMinutes > 0) add("Credit ${formatDuration(p.creditMinutes)}")
    } else if (p.source == HistoryPartSource.ACTIVITY || p.source == HistoryPartSource.PLANNER_TIME) {
        add("Participated: ${if (p.participated || p.minutes > 0) "Yes" else "No"}")
    }
    if (p.source == HistoryPartSource.TYPED_STUDIES) add("Bible Studies: ${p.bibleStudies}")
}.joinToString(" · ").ifBlank { "—" }

@Composable
private fun DayRow(
    index: Int,
    day: DailyRecord,
    pioneer: Boolean,
    locked: Boolean,
    categories: List<CreditHourCategory>,
    onEdit: (PreachingActivity) -> Unit,
    onDeleteDay: () -> Unit,
    onDeletePart: (HistoryPart) -> Unit,
) {
    var expanded by rememberSaveable(day.dayStart) { mutableStateOf(false) }
    val single = day.parts.singleOrNull()
    val expandable = day.parts.size > 1 || day.remarks.isNotEmpty() || day.studyNames.isNotEmpty()
    Column(modifier = Modifier.fillMaxWidth().testTag("activity-day-$index"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f).clickable(enabled = expandable) { expanded = !expanded }) {
                Text(historyDate(day.dayStart), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                val line = buildList {
                    if (pioneer) {
                        add("Preaching ${formatDuration(day.preachingMinutes)}")
                        if (day.creditMinutes > 0) add("Credit ${formatDuration(day.creditMinutes)}")
                        add("Total ${formatDuration(day.totalMinutes)}")
                    } else {
                        add("Participated: ${if (day.participated) "Yes" else "No"}")
                    }
                    add("BS ${day.bibleStudies}")
                }.joinToString(" · ")
                Text(line, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("activity-day-$index-line"))
                if (day.parts.size > 1) Text("${day.parts.size} entries", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (locked) {
                Icon(Icons.Rounded.Lock, contentDescription = "Locked", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                if (single?.editable == true) {
                    ActionIconButton(ActionKind.Edit, onClick = { single.activity?.let(onEdit) }, modifier = Modifier.testTag("activity-day-$index-edit"))
                    Spacer(Modifier.width(6.dp))
                }
                if (day.parts.any { it.source != HistoryPartSource.TYPED_STUDIES }) {
                    ActionIconButton(ActionKind.Delete, onClick = onDeleteDay, modifier = Modifier.testTag("activity-day-$index-delete"))
                }
            }
            if (expandable) {
                IconButton(onClick = { expanded = !expanded }, modifier = Modifier.testTag("activity-day-$index-expand")) {
                    Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = if (expanded) "Hide entries" else "Show entries")
                }
            }
        }
        if (expanded) {
            day.parts.forEachIndexed { j, p ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 12.dp).testTag("activity-part-$index-$j")) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(partLabel(p, categories), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(partSummary(p, pioneer), style = MaterialTheme.typography.bodyMedium)
                        if (p.remarks.isNotBlank()) Text(p.remarks, style = MaterialTheme.typography.bodySmall)
                    }
                    if (!locked && day.parts.size > 1) {
                        if (p.editable) {
                            ActionIconButton(ActionKind.Edit, onClick = { p.activity?.let(onEdit) }, modifier = Modifier.testTag("activity-part-$index-$j-edit"))
                            Spacer(Modifier.width(6.dp))
                        }
                        if (p.source != HistoryPartSource.TYPED_STUDIES) {
                            ActionIconButton(ActionKind.Delete, onClick = { onDeletePart(p) }, modifier = Modifier.testTag("activity-part-$index-$j-delete"))
                        }
                    }
                }
            }
            if (day.studyNames.isNotEmpty()) {
                Text("Bible Studies: ${day.studyNames.joinToString(", ")}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 12.dp))
            }
        }
    }
}

/** The Recycle Bin: deleted activities and GoPreach entries (also listed in Ministry Coordinates Tracker). Restore
 * counts them again; Delete Forever removes them for good. */
@Composable
private fun RecycleBinDialog(state: PreachingActivityUiState, viewModel: PreachingActivityViewModel, onDismiss: () -> Unit, onResult: (String) -> Unit) {
    var purging by remember { mutableStateOf<PreachingActivity?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        scrollBody = true,
        title = { Text("Recycle Bin") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.bin.isEmpty()) Text("The Recycle Bin is empty.")
                state.bin.forEach { a ->
                    Column(modifier = Modifier.fillMaxWidth().testTag("activity-bin-${a.id}")) {
                        Text(historyDate(a.dayStart) + " " + Instant.ofEpochMilli(a.dayStart).atZone(ZoneId.systemDefault()).year, fontWeight = FontWeight.Bold)
                        val what = buildList {
                            if (a.minutes > 0) add("Preaching ${formatDuration(a.minutes)}")
                            if (a.creditMinutes > 0) add("Credit ${formatDuration(a.creditMinutes)}")
                            if (a.minutes == 0 && a.creditMinutes == 0) add("Participated: ${if (a.participated) "Yes" else "No"}")
                        }.joinToString(" · ")
                        Text(what, style = MaterialTheme.typography.bodyMedium)
                        a.remarks?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { viewModel.restore(a.id) { why -> onResult(why ?: "Restored.") } }, modifier = Modifier.testTag("activity-bin-${a.id}-restore")) { Text("Restore", color = Green) }
                            TextButton(onClick = { purging = a }) { Text("Delete Forever", color = Red) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
    purging?.let { a ->
        ConfirmDelete(
            text = "Delete this record of ${historyDate(a.dayStart)} for good? It cannot be restored.",
            onConfirm = { purging = null; viewModel.purge(a.id); onResult("Deleted for good.") },
            onDismiss = { purging = null },
        )
    }
}

