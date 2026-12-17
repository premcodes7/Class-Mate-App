package com.classmate.app

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ClassMateStoreTest {
    private lateinit var db: ClassMateDatabase
    private lateinit var store: ClassMateStore

    @Before
    fun createDatabase() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, ClassMateDatabase::class.java).build()
        store = ClassMateStore(db)
    }

    @After
    fun closeDatabase() = db.close()

    @Test
    fun sameDateUpdatesInPlaceAndOtherDatesAreIndependent() = runBlocking {
        val room = store.putClass(0, "Mathematics", "8A")
        val first = store.putStudent(0, room, "Ava Patel", "01")
        store.putStudent(0, room, "Noah Martin", "02")

        store.saveAttendance(room, "2025-05-19", mapOf(first to Mark.PRESENT))
        store.saveAttendance(room, "2025-05-19", mapOf(first to Mark.ABSENT))
        store.saveAttendance(room, "2025-05-20", mapOf(first to Mark.PRESENT))

        val firstDay = db.dao().report(room, "2025-05-19")
        assertEquals(2, firstDay.size)
        assertEquals(Mark.ABSENT, firstDay.single { it.studentId == first }.mark)
        assertEquals(1, firstDay.count { it.mark == Mark.UNMARKED })
        assertEquals(Mark.PRESENT, db.dao().report(room, "2025-05-20").single { it.studentId == first }.mark)
    }

    @Test
    fun rollNumberIsUniqueWithinClassAndDeletionCascades() = runBlocking {
        val room = store.putClass(0, "Mathematics", "")
        val other = store.putClass(0, "History", "")
        val student = store.putStudent(0, room, "Ava Patel", "A01")
        store.putStudent(0, other, "Noah Martin", "a01")
        val duplicate = runCatching { store.putStudent(0, room, "Another Student", " a01 ") }
        assertTrue(duplicate.exceptionOrNull() is InputIssue)

        store.saveAttendance(room, "2025-05-19", emptyMap())
        store.deleteStudent(student)
        assertTrue(db.dao().roster(room).isEmpty())
        assertTrue(db.dao().report(room, "2025-05-19").isEmpty())
        assertEquals(1, db.dao().roster(other).size)

        store.saveAttendance(other, "2025-05-19", emptyMap())
        store.deleteClass(other)
        assertTrue(db.dao().report(other, "2025-05-19").isEmpty())
        assertTrue(db.dao().roster(other).isEmpty())
    }

    @Test
    fun reportsKeepSavedRosterAndThemeSurvivesClassroomWipe() = runBlocking {
        val room = store.putClass(0, "History", "7B")
        val student = store.putStudent(0, room, "Ava Patel", "001")
        store.saveAttendance(room, "2025-05-19", emptyMap())
        store.putStudent(student, room, "Ava P.", "003")
        store.putStudent(0, room, "Noah Martin", "002")

        val saved = db.dao().report(room, "2025-05-19").single()
        assertEquals("Ava Patel", saved.nameAtSave)
        assertEquals("001", saved.rollAtSave)

        store.setTheme(ThemeMode.DARK)
        store.eraseClassroomData()
        assertNull(db.dao().classroom(room))
        assertEquals(ThemeMode.DARK, db.dao().settings()?.theme)
    }
}
