package com.classmate.app

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@Composable
fun AttendanceScreen(vm: ClassMateViewModel, classes: Load<List<ClassSummary>>, onBack: () -> Unit) {
    val draft by vm.draft.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val choices = classes.valueOrNull()
    val id = draft.classId.takeIf { candidate -> choices.orEmpty().any { it.room.id == candidate } } ?: 0L
    val editor by remember(vm, id, draft.day) {
        vm.editor(id, draft.day)
    }.collectAsStateWithLifecycle(Load.Loading)
    var dateOpen by remember { mutableStateOf(false) }
    var pendingChange by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun changeSelection(action: () -> Unit) {
        if (draft.edits.isEmpty()) action() else pendingChange = action
    }

    BackHandler(enabled = draft.edits.isNotEmpty() && !busy) {
        changeSelection { vm.discardMarks(); onBack() }
    }

    val rows = editor.valueOrNull()
    val marks = remember(rows, draft.edits) {
        rows.orEmpty().map { draft.edits[it.studentId] ?: it.savedMark ?: Mark.UNMARKED }
    }
    val saved = rows.orEmpty().any { it.savedMark != null }

    Page {
        item {
            GlassCard {
                Heading("Mark attendance")
                ClassSelector(choices.orEmpty(), id, onSelect = { newId ->
                    if (newId != id) changeSelection { vm.selectClass(newId) }
                }, enabled = !busy)
                DateButton(draft.day, enabled = !busy, onClick = { dateOpen = true })
            }
        }
        when {
            choices == null -> item { LoadPanel(classes, vm::retry) }
            choices.isEmpty() -> item { Notice("No classes yet", "Create a class in the Classes tab.") }
            id == 0L -> item { Notice("Select a class", "Choose a class to load the student roster.") }
            rows == null -> item { LoadPanel(editor, vm::retry) }
            rows.isEmpty() -> item { Notice("No students yet", "Add students from Class details or the directory.") }
            else -> {
                item {
                    GlassCard {
                        Heading(if (saved) "Saved attendance" else "Attendance summary")
                        MarkSummary(marks)
                        if (saved && rows.any { it.savedMark == null }) {
                            Muted("New roster members will be added to this date when you save.")
                        } else if (draft.edits.isNotEmpty()) {
                            Muted("You have unsaved changes.")
                        }
                        Button(
                            onClick = vm::saveMarks, enabled = !busy,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (busy) "Saving…" else if (saved) "Save changes" else "Save attendance") }
                    }
                }
                items(rows, key = { "mark-${it.studentId}" }) { row ->
                    GlassCard {
                        Heading(row.name)
                        Muted("Roll ${row.roll}")
                        MarkChoices(
                            selected = draft.edits[row.studentId] ?: row.savedMark ?: Mark.UNMARKED,
                            enabled = !busy,
                            onChange = { vm.mark(row, it) }
                        )
                    }
                }
                item {
                    Button(
                        onClick = vm::saveMarks, enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (busy) "Saving…" else if (saved) "Save changes" else "Save attendance") }
                }
            }
        }
    }

    if (dateOpen) DateDialog(
        day = draft.day, onClose = { dateOpen = false },
        onSelect = { day ->
            dateOpen = false
            if (day != draft.day) changeSelection { vm.selectDay(day) }
        }
    )

    pendingChange?.let { change ->
        ConfirmDialog(
            "Discard unsaved marks?",
            "The marks you changed for this class and date have not been saved.",
            "Discard changes",
            onClose = { pendingChange = null },
            onConfirm = { pendingChange = null; change() }
        )
    }
}

@Composable
fun ReportsScreen(vm: ClassMateViewModel, classes: Load<List<ClassSummary>>) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val choices = classes.valueOrNull()
    var selected by rememberSaveable { mutableLongStateOf(0L) }
    var day by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var dateOpen by remember { mutableStateOf(false) }
    val classId = selected.takeIf { candidate -> choices.orEmpty().any { it.room.id == candidate } } ?: 0L
    val report by remember(vm, classId, day) {
        vm.report(classId, day)
    }.collectAsStateWithLifecycle(Load.Loading)
    val rows = report.valueOrNull()
    // Keep the original request if the system picker recreates the activity.
    var exportClass by rememberSaveable { mutableLongStateOf(0L) }
    var exportDay by rememberSaveable { mutableStateOf("") }
    val createDocument = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        val requestedClass = exportClass
        val requestedDay = exportDay
        exportClass = 0L
        exportDay = ""
        if (uri != null && requestedClass != 0L) vm.export(uri, requestedClass, requestedDay)
    }

    Page {
        item {
            GlassCard {
                Heading("Daily attendance report")
                ClassSelector(choices.orEmpty(), classId, { selected = it }, enabled = !busy)
                DateButton(day, enabled = !busy, onClick = { dateOpen = true })
                OutlinedButton(
                    enabled = !busy && classId != 0L && !rows.isNullOrEmpty(),
                    onClick = {
                        exportClass = classId
                        exportDay = day
                        createDocument.launch("classmate-$classId-$day.csv")
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.FileDownload, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Export CSV")
                }
            }
        }
        when {
            choices == null -> item { LoadPanel(classes, vm::retry) }
            choices.isEmpty() -> item { Notice("No classes yet", "Create a class before generating reports.") }
            classId == 0L -> item { Notice("Select a class", "Choose a class and date to view its report.") }
            rows == null -> item { LoadPanel(report, vm::retry) }
            rows.isEmpty() -> item {
                Notice("No saved report", "Save attendance for this class and date first.")
            }
            else -> {
                item {
                    GlassCard {
                        Heading("Summary · ${displayDate(day)}")
                        Muted("${rows.size} students in this saved report")
                        MarkSummary(remember(rows) { rows.map { it.mark } })
                    }
                }
                items(rows, key = { "report-${it.studentId}" }) { row ->
                    GlassCard {
                        Heading(row.nameAtSave)
                        Muted("Roll ${row.rollAtSave}")
                        StatusBadge(row.mark)
                    }
                }
            }
        }
    }

    if (dateOpen) DateDialog(
        day, onClose = { dateOpen = false },
        onSelect = { day = it; dateOpen = false }
    )
}

@Composable
private fun DateButton(day: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Outlined.CalendarToday, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Date: ${displayDate(day)}", Modifier.weight(1f))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateDialog(day: String, onClose: () -> Unit, onSelect: (String) -> Unit) {
    val date = LocalDate.parse(day)
    // Material's picker uses UTC midnight, even when the device is in a different time zone.
    val millis = date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
    val mode = if (LocalConfiguration.current.screenHeightDp < 560) DisplayMode.Input else DisplayMode.Picker
    val state = rememberDatePickerState(initialSelectedDateMillis = millis, initialDisplayMode = mode)
    DatePickerDialog(
        onDismissRequest = onClose,
        confirmButton = {
            TextButton(enabled = state.selectedDateMillis != null, onClick = {
                state.selectedDateMillis?.let {
                    onSelect(Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).toLocalDate().toString())
                }
            }) { Text("Select date") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } }
    ) {
        DatePicker(state, modifier = Modifier.verticalScroll(rememberScrollState()))
    }
}

@Composable
private fun markTone(mark: Mark): Tone = when (mark) {
    Mark.PRESENT -> LocalGlass.current.present
    Mark.ABSENT -> LocalGlass.current.absent
    Mark.UNMARKED -> Tone(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun StatusBadge(mark: Mark, count: Int? = null) {
    val tone = markTone(mark)
    Surface(color = tone.fill, contentColor = tone.ink, shape = MaterialTheme.shapes.small) {
        Text(
            if (count == null) mark.label else "${mark.label}: $count",
            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatusSummary(present: Int, absent: Int, unmarked: Int) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        StatusBadge(Mark.PRESENT, present)
        StatusBadge(Mark.ABSENT, absent)
        StatusBadge(Mark.UNMARKED, unmarked)
    }
}

@Composable
private fun MarkSummary(marks: List<Mark>) {
    val present = marks.count { it == Mark.PRESENT }
    val absent = marks.count { it == Mark.ABSENT }
    StatusSummary(present, absent, marks.size - present - absent)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarkChoices(selected: Mark, enabled: Boolean, onChange: (Mark) -> Unit) {
    FlowRow(
        modifier = Modifier.selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Mark.entries.forEach { mark ->
            val active = selected == mark
            val tone = markTone(mark)
            val target = if (active) tone.fill else MaterialTheme.colorScheme.surface
            val fill = if (LocalMotion.current) {
                animateColorAsState(target, tween(160), label = "Attendance status").value
            } else target
            FilterChip(
                selected = active, enabled = enabled, onClick = { onChange(mark) },
                label = { Text(if (active) "${mark.label} ✓" else mark.label) },
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = fill, selectedContainerColor = fill,
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    selectedLabelColor = tone.ink
                )
            )
        }
    }
}
