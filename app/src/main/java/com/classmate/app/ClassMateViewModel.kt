package com.classmate.app

import android.app.Application
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data object Failed : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
}

fun <T> Load<T>.valueOrNull(): T? = when (this) {
    is Load.Ready -> value
    else -> null
}

data class AttendanceDraft(
    val classId: Long = 0,
    val day: String = LocalDate.now().toString(),
    val edits: Map<Long, Mark> = emptyMap()
)

@OptIn(ExperimentalCoroutinesApi::class)
class ClassMateViewModel(app: Application, private val saved: SavedStateHandle) :
    AndroidViewModel(app) {

    private val store by lazy {
        ClassMateStore(Room.databaseBuilder(app, ClassMateDatabase::class.java, "classmate.db").build())
    }

    private val refresh = MutableStateFlow(0)
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val notifications = Channel<String>(Channel.BUFFERED)
    val messages = notifications.receiveAsFlow()

    private val _draft = MutableStateFlow(restoreDraft(saved.get<Bundle>("attendanceDraft")))
    val draft = _draft.asStateFlow()

    val settings = shared { store.settings() }
    val classes = shared { store.classes() }
    val activity = shared { store.activity() }
    val today = shared { store.today() }

    fun students(classId: Long) = watch { store.students(classId) }
    fun editor(classId: Long, day: String) = watch { store.editor(classId, day) }
    fun report(classId: Long, day: String) = watch { store.report(classId, day) }

    fun retry() { refresh.update { it + 1 } }

    private fun <T> shared(query: () -> Flow<T>): StateFlow<Load<T>> =
        watch(query).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Load.Loading)

    private fun <T> watch(query: () -> Flow<T>): Flow<Load<T>> = refresh.flatMapLatest {
        flow<Load<T>> {
            emit(Load.Loading)
            query().collect { emit(Load.Ready(it)) }
        }.catch { error ->
            if (error is CancellationException || error !is Exception) throw error
            Log.e("ClassMate", "Could not read classroom data", error)
            emit(Load.Failed)
        }
    }

    fun saveClass(id: Long, name: String, section: String, result: (String?) -> Unit) =
        change("Class saved.", result) { store.putClass(id, name, section) }

    fun saveStudent(id: Long, classId: Long, name: String, roll: String, result: (String?) -> Unit) =
        change("Student saved.", result) { store.putStudent(id, classId, name, roll) }

    fun deleteClass(id: Long) = change("Class deleted.") {
        store.deleteClass(id)
        if (_draft.value.classId == id) writeDraft(_draft.value.copy(classId = 0, edits = emptyMap()))
    }

    fun deleteStudent(id: Long) = change("Student deleted.") {
        store.deleteStudent(id)
        writeDraft(_draft.value.copy(edits = _draft.value.edits - id))
    }

    fun selectClass(id: Long) {
        if (!_busy.value) writeDraft(_draft.value.copy(classId = id, edits = emptyMap()))
    }

    fun selectDay(day: String) {
        if (!_busy.value) writeDraft(_draft.value.copy(day = day, edits = emptyMap()))
    }

    fun mark(row: EditorRow, value: Mark) {
        if (_busy.value) return
        val current = _draft.value
        val edits = if (value == (row.savedMark ?: Mark.UNMARKED)) {
            current.edits - row.studentId
        } else {
            current.edits + (row.studentId to value)
        }
        writeDraft(current.copy(edits = edits))
    }

    fun discardMarks() {
        if (!_busy.value) writeDraft(_draft.value.copy(edits = emptyMap()))
    }

    fun saveMarks() {
        val current = _draft.value
        change("Attendance saved.") {
            store.saveAttendance(current.classId, current.day, current.edits)
            writeDraft(current.copy(edits = emptyMap()))
        }
    }

    fun setTheme(mode: ThemeMode) = change("Theme updated.") { store.setTheme(mode) }

    fun setTeacher(name: String, result: (String?) -> Unit) =
        change("Teacher name saved.", result) { store.setTeacher(name) }

    fun clearAttendance() = change("Attendance history cleared.") {
        store.clearAttendance()
        writeDraft(_draft.value.copy(edits = emptyMap()))
    }

    fun eraseClassroomData() = change("Classroom data erased.") {
        store.eraseClassroomData()
        writeDraft(AttendanceDraft())
    }

    fun export(uri: Uri, classId: Long, day: String) =
        change("CSV exported.", failure = "Could not write the CSV. Try another location.") {
            store.exportCsv(getApplication<Application>().contentResolver, uri, classId, day)
        }

    private fun change(
        success: String,
        result: ((String?) -> Unit)? = null,
        failure: String = "Could not complete the action. Please try again.",
        action: suspend () -> Unit
    ) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val error = try {
                action()
                null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (input: InputIssue) {
                input.message ?: failure
            } catch (unexpected: Exception) {
                Log.e("ClassMate", "Classroom action failed", unexpected)
                failure
            } finally {
                _busy.value = false
            }

            result?.invoke(error)
            if (error == null) notifications.trySend(success)
            else if (result == null) notifications.trySend(error)
        }
    }

    private fun writeDraft(value: AttendanceDraft) {
        saved["attendanceDraft"] = Bundle().apply {
            putLong("classId", value.classId)
            putString("day", value.day)
            putBundle("marks", Bundle().apply {
                value.edits.forEach { (id, mark) -> putString(id.toString(), mark.name) }
            })
        }
        _draft.value = value
    }
}

private fun restoreDraft(bundle: Bundle?): AttendanceDraft {
    val edits = bundle?.getBundle("marks")?.let { marks ->
        marks.keySet().mapNotNull { key ->
            val id = key.toLongOrNull()
            val mark = Mark.entries.firstOrNull { it.name == marks.getString(key) }
            if (id == null || mark == null) null else id to mark
        }.toMap()
    }.orEmpty()

    return AttendanceDraft(
        classId = bundle?.getLong("classId") ?: 0L,
        day = bundle?.getString("day") ?: LocalDate.now().toString(),
        edits = edits
    )
}
