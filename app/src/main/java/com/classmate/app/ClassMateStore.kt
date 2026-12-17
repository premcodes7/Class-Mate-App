package com.classmate.app

import android.content.ContentResolver
import android.net.Uri
import androidx.room.withTransaction
import java.io.IOException
import java.io.Writer
import java.text.Normalizer
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext

class InputIssue(message: String) : Exception(message)

class ClassMateStore(private val db: ClassMateDatabase) {
    private val dao = db.dao()

    fun classes() = dao.watchClasses().distinctUntilChanged()
    fun activity() = dao.watchActivity().distinctUntilChanged()
    fun settings() = dao.watchSettings().map { it ?: SettingsRow() }.distinctUntilChanged()
    fun students(classId: Long) =
        (if (classId == 0L) dao.watchDirectory() else dao.watchRoster(classId))
            .distinctUntilChanged()

    fun editor(classId: Long, day: String) =
        dao.watchEditor(classId, day).distinctUntilChanged()

    fun report(classId: Long, day: String) =
        dao.watchReport(classId, day).distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun today(): Flow<TodayOverview> = flow {
        while (true) {
            emit(LocalDate.now().toString())
            delay(30_000)
        }
    }.distinctUntilChanged().flatMapLatest { day ->
        dao.watchToday(day).distinctUntilChanged().map { TodayOverview(day, it) }
    }

    suspend fun putClass(id: Long, name: String, section: String): Long =
        db.withTransaction {
            val room = Classroom(
                id, clean(name, "Class name", 80), clean(section, "Section", 40, optional = true)
            )
            val result = if (id == 0L) dao.insertClass(room) else {
                if (dao.updateClass(room) != 1) throw InputIssue("This class no longer exists.")
                id
            }
            log(if (id == 0L) "Class created" else "Class updated")
            result
        }

    suspend fun putStudent(id: Long, classId: Long, name: String, roll: String): Long =
        db.withTransaction {
            if (dao.classroom(classId) == null) throw InputIssue("Choose an existing class.")
            val n = clean(name, "Full name", 80)
            val r = clean(roll, "Roll number", 24)
            val key = Normalizer.normalize(r, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
            val owner = dao.rollOwner(classId, key)
            if (owner != null && owner != id) {
                throw InputIssue("That roll number is already used in this class.")
            }
            val result = if (id == 0L) dao.insertStudent(Student(0, classId, n, r, key)) else {
                if (dao.updateStudent(id, classId, n, r, key) != 1) {
                    throw InputIssue("This student no longer exists.")
                }
                id
            }
            log(if (id == 0L) "Student added" else "Student updated")
            result
        }

    suspend fun deleteClass(id: Long) = db.withTransaction {
        if (dao.deleteClass(id) != 1) throw InputIssue("This class no longer exists.")
        log("Class deleted")
    }

    suspend fun deleteStudent(id: Long) = db.withTransaction {
        if (dao.deleteStudent(id) != 1) throw InputIssue("This student no longer exists.")
        log("Student deleted")
    }

    suspend fun saveAttendance(classId: Long, day: String, edits: Map<Long, Mark>) =
        db.withTransaction {
            LocalDate.parse(day)
            if (dao.classroom(classId) == null) throw InputIssue("Choose an existing class.")
            val students = dao.roster(classId)
            if (students.isEmpty()) throw InputIssue("Add students before saving attendance.")
            val saved = dao.report(classId, day).associateBy { it.studentId }
            val rows = students.map { student ->
                val previous = saved[student.id]
                val mark = edits[student.id] ?: previous?.mark ?: Mark.UNMARKED
                previous?.copy(mark = mark)
                    ?: Attendance(classId, day, student.id, student.fullName, student.roll, mark)
            }
            dao.upsertAttendance(rows)
            log("Attendance saved", day)
        }

    suspend fun setTheme(mode: ThemeMode) = db.withTransaction {
        dao.putSettings((dao.settings() ?: SettingsRow()).copy(theme = mode))
    }

    suspend fun setTeacher(name: String) = db.withTransaction {
        val teacher = clean(name, "Teacher name", 60, optional = true)
        dao.putSettings((dao.settings() ?: SettingsRow()).copy(teacher = teacher))
    }

    suspend fun clearAttendance() = db.withTransaction {
        dao.clearAttendance()
        dao.clearAttendanceActivity()
        log("Attendance history cleared")
    }

    suspend fun eraseClassroomData() = db.withTransaction {
        dao.clearClasses() // Cascades through students and attendance.
        dao.clearActivity()
    }

    suspend fun exportCsv(
        resolver: ContentResolver, uri: Uri, classId: Long, day: String
    ) {
        val (room, rows) = db.withTransaction {
            val room = dao.classroom(classId) ?: throw InputIssue("This class no longer exists.")
            val rows = dao.report(classId, day)
            if (rows.isEmpty()) throw InputIssue("There is no saved report for that date.")
            room to rows
        }

        withContext(Dispatchers.IO) {
            val stream = resolver.openOutputStream(uri, "wt")
                ?: throw IOException("Document provider returned no output stream")
            stream.bufferedWriter(Charsets.UTF_8).use { output ->
                output.csvRow("Date", "Class", "Section", "Full name", "Roll number", "Status")
                rows.forEach { row ->
                    output.csvRow(row.day, room.name, room.section,
                        row.nameAtSave, row.rollAtSave, row.mark.label)
                }
            }
        }
    }

    private suspend fun log(label: String, detail: String = "") {
        dao.insertActivity(ActivityEntry(label = label, detail = detail))
        dao.trimActivity()
    }

    private fun clean(raw: String, label: String, limit: Int, optional: Boolean = false): String {
        val value = raw.trim()
        if (!optional && value.isEmpty()) throw InputIssue("$label is required.")
        if (value.length > limit) throw InputIssue("$label must be $limit characters or fewer.")
        if (value.any { Character.isISOControl(it) }) throw InputIssue("$label must be one line.")
        return value
    }
}

private fun Writer.csvRow(vararg values: String) {
    write(values.joinToString(",") { raw ->
        val first = Normalizer.normalize(raw, Normalizer.Form.NFKC).trimStart().firstOrNull()
        // Quoting alone does not prevent spreadsheets from interpreting a cell as a formula.
        val safe = if (first != null && first in "=+-@") "'$raw" else raw
        "\"${safe.replace("\"", "\"\"")}\""
    })
    write("\r\n")
}
