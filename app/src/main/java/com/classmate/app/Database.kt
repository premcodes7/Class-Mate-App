package com.classmate.app

import androidx.room.*
import kotlinx.coroutines.flow.Flow

enum class Mark(val label: String) {
    PRESENT("Present"), ABSENT("Absent"), UNMARKED("Not marked")
}

enum class ThemeMode(val label: String) {
    LIGHT("Light"), DARK("Dark"), SYSTEM("Follow system")
}

@Entity(tableName = "classes")
data class Classroom(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val section: String = ""
) {
    val label: String get() = if (section.isBlank()) name else "$name · $section"
}

@Entity(
    tableName = "students",
    foreignKeys = [
        ForeignKey(
            entity = Classroom::class,
            parentColumns = ["id"],
            childColumns = ["classId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["classId", "id"], unique = true),
        Index(value = ["classId", "rollKey"], unique = true)
    ]
)
data class Student(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val classId: Long,
    val fullName: String,
    val roll: String,
    val rollKey: String = ""
)

@Entity(
    tableName = "attendance",
    primaryKeys = ["classId", "day", "studentId"],
    foreignKeys = [
        ForeignKey(
            entity = Student::class,
            parentColumns = ["classId", "id"],
            childColumns = ["classId", "studentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["classId", "studentId"])]
)
data class Attendance(
    val classId: Long,
    val day: String,
    val studentId: Long,
    val nameAtSave: String,
    val rollAtSave: String,
    val mark: Mark
)

@Entity(tableName = "settings")
data class SettingsRow(
    @PrimaryKey val id: Int = 1,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val teacher: String = ""
)

@Entity(tableName = "activity_log")
data class ActivityEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String,
    val detail: String = "",
    val happenedAt: Long = System.currentTimeMillis()
)

data class ClassSummary(@Embedded val room: Classroom, val studentCount: Int)
data class EditorRow(
    val studentId: Long,
    val name: String,
    val roll: String,
    val savedMark: Mark?
)
data class TodayCounts(val total: Int, val present: Int, val absent: Int)
data class TodayOverview(val day: String, val counts: TodayCounts)

@Dao
interface ClassMateDao {
    @Query("""
        SELECT c.*,
          (SELECT COUNT(*) FROM students s WHERE s.classId = c.id) AS studentCount
        FROM classes c
        ORDER BY c.name COLLATE NOCASE, c.section COLLATE NOCASE, c.id
    """)
    fun watchClasses(): Flow<List<ClassSummary>>

    @Query("SELECT * FROM classes WHERE id = :id")
    suspend fun classroom(id: Long): Classroom?

    @Insert suspend fun insertClass(room: Classroom): Long
    @Update suspend fun updateClass(room: Classroom): Int

    @Query("DELETE FROM classes WHERE id = :id")
    suspend fun deleteClass(id: Long): Int

    @Query("DELETE FROM classes")
    suspend fun clearClasses()

    @Query("""
        SELECT * FROM students
        ORDER BY fullName COLLATE NOCASE, roll COLLATE NOCASE, id
    """)
    fun watchDirectory(): Flow<List<Student>>

    @Query("""
        SELECT * FROM students WHERE classId = :classId
        ORDER BY fullName COLLATE NOCASE, roll COLLATE NOCASE, id
    """)
    fun watchRoster(classId: Long): Flow<List<Student>>

    @Query("SELECT * FROM students WHERE classId = :classId")
    suspend fun roster(classId: Long): List<Student>

    @Query("SELECT id FROM students WHERE classId = :classId AND rollKey = :key")
    suspend fun rollOwner(classId: Long, key: String): Long?

    @Insert suspend fun insertStudent(student: Student): Long

    @Query("""
        UPDATE students SET fullName = :name, roll = :roll, rollKey = :key
        WHERE id = :id AND classId = :classId
    """)
    suspend fun updateStudent(id: Long, classId: Long, name: String, roll: String, key: String): Int

    @Query("DELETE FROM students WHERE id = :id")
    suspend fun deleteStudent(id: Long): Int

    @Query("""
        SELECT s.id AS studentId, COALESCE(a.nameAtSave, s.fullName) AS name,
            COALESCE(a.rollAtSave, s.roll) AS roll, a.mark AS savedMark
        FROM students s LEFT JOIN attendance a
            ON a.classId = s.classId AND a.studentId = s.id AND a.day = :day
        WHERE s.classId = :classId
        ORDER BY name COLLATE NOCASE, roll COLLATE NOCASE, studentId
    """)
    fun watchEditor(classId: Long, day: String): Flow<List<EditorRow>>

    @Query("""
        SELECT * FROM attendance WHERE classId = :classId AND day = :day
        ORDER BY nameAtSave COLLATE NOCASE, rollAtSave COLLATE NOCASE, studentId
    """)
    fun watchReport(classId: Long, day: String): Flow<List<Attendance>>

    @Query("""
        SELECT * FROM attendance WHERE classId = :classId AND day = :day
        ORDER BY nameAtSave COLLATE NOCASE, rollAtSave COLLATE NOCASE, studentId
    """)
    suspend fun report(classId: Long, day: String): List<Attendance>

    @Upsert suspend fun upsertAttendance(rows: List<Attendance>)

    @Query("DELETE FROM attendance")
    suspend fun clearAttendance()

    @Query("""
        SELECT COUNT(*) AS total,
            COALESCE(SUM(CASE WHEN a.mark = 'PRESENT' THEN 1 ELSE 0 END), 0) AS present,
            COALESCE(SUM(CASE WHEN a.mark = 'ABSENT' THEN 1 ELSE 0 END), 0) AS absent
        FROM students s LEFT JOIN attendance a
            ON a.classId = s.classId AND a.studentId = s.id AND a.day = :day
    """)
    fun watchToday(day: String): Flow<TodayCounts>

    @Query("SELECT * FROM settings WHERE id = 1")
    fun watchSettings(): Flow<SettingsRow?>

    @Query("SELECT * FROM settings WHERE id = 1")
    suspend fun settings(): SettingsRow?

    @Upsert suspend fun putSettings(settings: SettingsRow)

    @Query("SELECT * FROM activity_log ORDER BY id DESC LIMIT 6")
    fun watchActivity(): Flow<List<ActivityEntry>>

    @Insert suspend fun insertActivity(entry: ActivityEntry)

    @Query("""
        DELETE FROM activity_log
        WHERE id NOT IN (SELECT id FROM activity_log ORDER BY id DESC LIMIT 50)
    """)
    suspend fun trimActivity()

    @Query("DELETE FROM activity_log WHERE label = 'Attendance saved'")
    suspend fun clearAttendanceActivity()

    @Query("DELETE FROM activity_log")
    suspend fun clearActivity()
}

@Database(
    entities = [Classroom::class, Student::class, Attendance::class,
        SettingsRow::class, ActivityEntry::class],
    version = 1,
    exportSchema = true
)
abstract class ClassMateDatabase : RoomDatabase() {
    abstract fun dao(): ClassMateDao
}
