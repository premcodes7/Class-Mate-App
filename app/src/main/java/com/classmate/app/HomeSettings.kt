package com.classmate.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    vm: ClassMateViewModel,
    settings: Load<SettingsRow>,
    classes: Load<List<ClassSummary>>,
    navigate: (String) -> Unit
) {
    val today by vm.today.collectAsStateWithLifecycle()
    val activity by vm.activity.collectAsStateWithLifecycle()
    val overview = today.valueOrNull()
    val log = activity.valueOrNull()
    val teacher = settings.valueOrNull()?.teacher.orEmpty().ifBlank { "Teacher" }

    Page {
        item {
            EnterCard {
                GlassCard {
                    Text("Welcome, $teacher", style = MaterialTheme.typography.headlineSmall)
                    Muted(displayDate(overview?.day ?: LocalDate.now().toString()))
                    classes.valueOrNull()?.let { rooms ->
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("${rooms.size} classes")
                            Text("${rooms.sumOf { it.studentCount }} students")
                        }
                    }
                }
            }
        }
        if (classes !is Load.Ready) item { LoadPanel(classes, vm::retry) }
        item {
            if (overview == null) LoadPanel(today, vm::retry) else GlassCard {
                Heading("Today’s attendance")
                val count = overview.counts
                StatusSummary(count.present, count.absent, count.total - count.present - count.absent)
                Muted("Based on saved marks across your current student roster.")
            }
        }
        item {
            GlassCard {
                Heading("Quick actions")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { navigate("attendance") }) { Text("Mark attendance") }
                    OutlinedButton(onClick = { navigate("classes") }) { Text("Manage classes") }
                    OutlinedButton(onClick = { navigate("reports") }) { Text("View reports") }
                }
            }
        }
        item { Heading("Recent activity") }
        when {
            log == null -> item { LoadPanel(activity, vm::retry) }
            log.isEmpty() -> item { Notice("No activity yet", "Create a class to get started.") }
            else -> items(log, key = { "activity-${it.id}" }) { entry ->
                GlassCard {
                    Text(entry.label, style = MaterialTheme.typography.titleSmall)
                    val time = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
                        .format(Instant.ofEpochMilli(entry.happenedAt).atZone(ZoneId.systemDefault()))
                    val detail = if (entry.detail.isBlank()) time else "${displayDate(entry.detail)} · $time"
                    Muted(detail)
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(vm: ClassMateViewModel, settings: Load<SettingsRow>) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val row = settings.valueOrNull()
    var editTeacher by remember { mutableStateOf(false) }
    var confirmation by remember { mutableStateOf<String?>(null) }

    Page {
        item {
            if (row == null) LoadPanel(settings, vm::retry) else GlassCard {
                Heading("Appearance")
                Muted("ClassMate remembers this choice after you close the app.")
                Column(Modifier.selectableGroup()) {
                    ThemeMode.entries.forEach { mode ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(
                                selected = row.theme == mode, enabled = !busy,
                                role = Role.RadioButton,
                                onClick = { if (row.theme != mode) vm.setTheme(mode) }
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            RadioButton(selected = row.theme == mode, onClick = null, enabled = !busy)
                            Text(mode.label)
                        }
                    }
                }
            }
        }
        if (row != null) item {
            GlassCard {
                Heading("Teacher profile")
                Muted(row.teacher.ifBlank { "No name set" })
                OutlinedButton(onClick = { editTeacher = true }, enabled = !busy) {
                    Text("Edit welcome name")
                }
            }
        }
        item {
            GlassCard {
                Heading("Data management")
                Muted("Classroom data is stored on this device. Export a daily CSV from Reports.")
                OutlinedButton(onClick = { confirmation = "attendance" }, enabled = !busy) {
                    Text("Clear attendance history")
                }
                TextButton(
                    onClick = { confirmation = "all" },
                    enabled = !busy,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Erase classroom data") }
            }
        }
        item {
            GlassCard {
                Heading("About ClassMate")
                Text("Teacher & Classroom Management System")
                Muted("Version ${BuildConfig.VERSION_NAME} · Works offline")
            }
        }
    }

    if (editTeacher && row != null) FormDialog(
        "Edit welcome name", listOf(Field("Teacher name (optional)", row.teacher)), busy,
        onClose = { editTeacher = false },
        onSave = { values, done -> vm.setTeacher(values[0], done) }
    )

    confirmation?.let { option ->
        val eraseAll = option == "all"
        ConfirmDialog(
            title = if (eraseAll) "Erase classroom data?" else "Clear attendance history?",
            detail = if (eraseAll) {
                "Deletes all classes, students, attendance, and recent activity. Your theme and teacher name are kept."
            } else {
                "Deletes saved attendance for every date and discards the current draft. Classes and students are kept."
            },
            action = if (eraseAll) "Erase data" else "Clear history",
            onClose = { confirmation = null },
            onConfirm = {
                confirmation = null
                if (eraseAll) vm.eraseClassroomData() else vm.clearAttendance()
            }
        )
    }
}

fun displayDate(day: String): String =
    LocalDate.parse(day).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
