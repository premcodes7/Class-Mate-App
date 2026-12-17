package com.classmate.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClassesScreen(
    vm: ClassMateViewModel,
    classes: Load<List<ClassSummary>>,
    openClass: (Long) -> Unit,
    openDirectory: () -> Unit
) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Classroom?>(null) }
    var removing by remember { mutableStateOf<Classroom?>(null) }
    val rooms = classes.valueOrNull()

    Page {
        item {
            GlassCard {
                Heading("Class management")
                Muted("Open a class to see its roster and manage students.")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { editing = Classroom(name = "") }, enabled = !busy && rooms != null) {
                        Text("Create class")
                    }
                    OutlinedButton(onClick = openDirectory) { Text("Student directory") }
                }
            }
        }
        when {
            rooms == null -> item { LoadPanel(classes, vm::retry) }
            rooms.isEmpty() -> item { Notice("No classes yet", "Create your first class to add students.") }
            else -> items(rooms, key = { "class-${it.room.id}" }) { summary ->
                val room = summary.room
                GlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Heading(room.label)
                            Muted("${summary.studentCount} students")
                        }
                        EditDelete(
                            room.label, busy, onEdit = { editing = room }, onDelete = { removing = room }
                        )
                    }
                    TextButton(onClick = { openClass(room.id) }) { Text("Open class") }
                }
            }
        }
    }

    editing?.let { room ->
        FormDialog(
            if (room.id == 0L) "Create class" else "Edit class",
            listOf(Field("Class name", room.name), Field("Section (optional)", room.section)),
            busy,
            onClose = { editing = null },
            onSave = { fields, done -> vm.saveClass(room.id, fields[0], fields[1], done) }
        )
    }

    removing?.let { room ->
        ConfirmDialog(
            "Delete class?",
            "“${room.label}” and all its students and attendance history will be deleted.",
            "Delete class",
            onClose = { removing = null },
            onConfirm = { removing = null; vm.deleteClass(room.id) }
        )
    }
}

@Composable
fun StudentScreen(vm: ClassMateViewModel, classes: Load<List<ClassSummary>>, fixedClass: Long? = null) {
    val busy by vm.busy.collectAsStateWithLifecycle()
    val choices = classes.valueOrNull()
    val byClass = remember(choices) { choices.orEmpty().associateBy { it.room.id } }
    var filter by rememberSaveable { mutableLongStateOf(0L) }
    var search by rememberSaveable { mutableStateOf("") }
    val classId = fixedClass ?: filter.takeIf { it in byClass } ?: 0L
    val roster by remember(vm, classId) { vm.students(classId) }.collectAsStateWithLifecycle(Load.Loading)
    var editing by remember { mutableStateOf<Student?>(null) }
    var removing by remember { mutableStateOf<Student?>(null) }

    if (choices == null) {
        Page { item { LoadPanel(classes, vm::retry) } }
        return
    }
    if (fixedClass != null && fixedClass !in byClass) {
        Page { item { Notice("Class not found", "This class may have been deleted.") } }
        return
    }

    val students = roster.valueOrNull()
    val results = remember(students, search) {
        val query = search.trim()
        students.orEmpty().filter { query.isEmpty() ||
            it.fullName.contains(query, ignoreCase = true) || it.roll.contains(query, ignoreCase = true) }
    }

    Page {
        item {
            GlassCard {
                if (fixedClass == null) {
                    Heading("Find a student")
                    ClassSelector(choices, classId, { filter = it }, allowAll = true)
                } else {
                    val summary = byClass.getValue(fixedClass)
                    Heading(summary.room.label)
                    Muted("${summary.studentCount} students")
                }
                OutlinedTextField(
                    value = search, onValueChange = { search = it }, singleLine = true,
                    label = { Text("Search name or roll number") }, modifier = Modifier.fillMaxWidth()
                )
                Button(onClick = {
                    val target = if (classId != 0L) classId else choices.first().room.id
                    editing = Student(classId = target, fullName = "", roll = "")
                }, enabled = !busy && choices.isNotEmpty()) { Text("Add student") }
            }
        }

        when {
            choices.isEmpty() -> item { Notice("No classes yet", "Create a class before adding students.") }
            students == null -> item { LoadPanel(roster, vm::retry) }
            results.isEmpty() -> item {
                if (search.isBlank()) Notice("No students yet", "Use Add student to build the roster.")
                else Notice("No matches", "Try another name or roll number.")
            }
            else -> items(results, key = { "student-${it.id}" }) { student ->
                GlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Heading(student.fullName)
                            val room = if (fixedClass == null) byClass[student.classId]?.room?.label else null
                            Muted(listOfNotNull("Roll ${student.roll}", room).joinToString(" · "))
                        }
                        EditDelete(student.fullName, busy,
                            onEdit = { editing = student }, onDelete = { removing = student })
                    }
                }
            }
        }
    }

    editing?.let { student ->
        var target by remember(student) { mutableLongStateOf(student.classId) }
        FormDialog(
            title = if (student.id == 0L) "Add student" else "Edit student",
            fields = listOf(Field("Full name", student.fullName), Field("Roll number", student.roll)),
            busy = busy,
            onClose = { editing = null },
            onSave = { fields, done -> vm.saveStudent(student.id, target, fields[0], fields[1], done) },
            extra = {
                if (student.id == 0L && fixedClass == null) {
                    ClassSelector(choices, target, { target = it }, enabled = !busy)
                }
            }
        )
    }

    removing?.let { student ->
        ConfirmDialog(
            "Delete student?",
            "“${student.fullName}” and their attendance records will be removed from this device.",
            "Delete student",
            onClose = { removing = null },
            onConfirm = { removing = null; vm.deleteStudent(student.id) }
        )
    }
}

@Composable
private fun EditDelete(label: String, busy: Boolean, onEdit: () -> Unit, onDelete: () -> Unit) {
    IconButton(onClick = onEdit, enabled = !busy) { Icon(Icons.Outlined.Edit, "Edit $label") }
    IconButton(onClick = onDelete, enabled = !busy) { Icon(Icons.Outlined.Delete, "Delete $label") }
}
