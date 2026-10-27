package com.nouri.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PersistenceTest {
    @Test fun undoPreservesSnapshotAndCannotOverwriteAnExistingRow(): Unit = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), NouriDatabase::class.java).build()
        try {
            val dao = db.dao()
            val entry = Entry(id = 42, date = "2026-10-27", name = "Synthetic food", serving = "100 g",
                calories = 200, protein = 4.0, carbs = 40.0, fat = 2.0, servings = .5,
                source = "Package label", basisQuantity = 100.0, basisUnit = "g")
            dao.saveEntry(entry)
            dao.deleteEntry(entry)
            assertTrue(dao.entries().first().isEmpty())
            assertEquals(42L, dao.restoreDeletedEntry(entry))
            assertEquals(entry, dao.entries().first().single())
            assertEquals(-1L, dao.restoreDeletedEntry(entry.copy(name = "Must not overwrite")))
            assertEquals(entry, dao.entries().first().single())
        } finally { db.close() }
    }
    @Test fun repeatedSubmissionLogsOnceAndLibraryChangesKeepHistory(): Unit = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), NouriDatabase::class.java).build()
        try {
            val dao = db.dao()
            val f = Food(name = "Rice", serving = "cup", calories = 205, protein = 4.0, carbs = 45.0, fat = .4)
            val id = dao.addFood(f)
            val entry = f.entry(java.time.LocalDate.of(2026, 10, 26), .5, "Lunch")
            assertTrue(dao.saveCapture("one-confirmation", listOf(entry)))
            assertFalse(dao.saveCapture("one-confirmation", listOf(entry)))
            assertEquals(1, dao.entries().first().size)
            db.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_capture BEFORE INSERT ON entries BEGIN SELECT RAISE(ABORT, 'test failure'); END")
            try { dao.saveCapture("retry-after-failure", listOf(entry)); fail("Expected insertion failure") }
            catch (_: android.database.sqlite.SQLiteException) { }
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_capture")
            assertTrue(dao.saveCapture("retry-after-failure", listOf(entry)))
            assertFalse(dao.saveCapture("retry-after-failure", listOf(entry)))
            dao.updateFood(f.copy(id = id, calories = 999, favorite = true))
            assertTrue(dao.libraryFoods().single().favorite)
            assertFalse(dao.saveLibraryFood(f.copy(calories = 999)))
            dao.deleteFood(dao.libraryFoods().single())
            assertTrue(dao.entries().first().all { it.calories == 205 })
        } finally { db.close() }
    }
    @Test fun backupRestoreReplacesJournalAndPreservesPortions(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NouriDatabase::class.java).build()
        try {
            val dao = db.dao()
            dao.saveProfile(Profile(name = "Original"))
            val food = Food(name = "Rice", serving = "cup", calories = 205, protein = 4.0, carbs = 45.0, fat = .4)
            dao.addFood(food)
            dao.saveEntry(food.entry(java.time.LocalDate.of(2026, 10, 26), .5, "Lunch"))
            val backup = decodeBackup(encodeBackup(dao.snapshot()))
            dao.erase()
            dao.saveProfile(Profile(name = "Replacement"))
            dao.restore(backup)
            assertEquals("Original", dao.profile().first()!!.name)
            assertEquals(1, dao.libraryFoods().size)
            assertEquals(.5, dao.entries().first().single().servings, .001)
            dao.restore(backup)
            assertEquals(1, dao.entries().first().size)
            val invalid = backup.copy(foods = listOf(food.copy(id = 7), food.copy(id = 7)))
            // Restore assigns fresh IDs, including when an external snapshot contains IDs.
            dao.restore(invalid)
            assertEquals(2, dao.libraryFoods().size)
            db.openHelper.writableDatabase.execSQL("CREATE TRIGGER reject_food BEFORE INSERT ON foods BEGIN SELECT RAISE(ABORT, 'test failure'); END")
            try {
                dao.restore(backup.copy(profile = Profile(name = "Must roll back")))
                fail("Expected insertion failure")
            } catch (_: android.database.sqlite.SQLiteException) { }
            assertEquals("Original", dao.profile().first()!!.name)
            assertEquals(2, dao.libraryFoods().size)
            assertEquals(1, dao.entries().first().size)
        } finally { db.close() }
    }
    @Test fun reuseKeepsOriginalAndDoesNotDuplicateLibraryFoods(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, NouriDatabase::class.java).build()
        try {
            val original = Entry(date = "2026-10-17", name = "Rice", serving = "1 cup", calories = 205,
                protein = 4.0, carbs = 45.0, fat = .4, servings = 2.0, meal = "Lunch", source = "AI chat estimate")
            db.dao().saveEntry(original)
            val saved = db.dao().entries().first().single()
            db.dao().saveEntry(saved.repeatedOn(java.time.LocalDate.of(2026, 10, 22)))
            assertEquals(2, db.dao().entries().first().size)
            assertEquals(saved, db.dao().entries().first().single { it.date == "2026-10-17" })
            assertTrue(db.dao().saveLibraryFood(saved.libraryFood()))
            assertFalse(db.dao().saveLibraryFood(saved.libraryFood()))
            assertEquals(1, db.dao().libraryFoods().size)
            assertEquals(205, db.dao().libraryFoods().single().calories)
        } finally { db.close() }
    }
    @Test fun journalSurvivesReopeningAndCanBeEditedAndErased() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "persistence-test.db"
        context.deleteDatabase(name)
        fun open() = Room.databaseBuilder(context, NouriDatabase::class.java, name).build()
        var db = open()
        try {
            db.dao().saveProfile(Profile(name = "Tester"))
            db.dao().addFood(Food(name = "Test food", serving = "1 cup", calories = 100, protein = 2.0, carbs = 20.0, fat = 1.0))
            db.dao().saveEntry(Entry(date = "2026-10-20", name = "Test food", serving = "1 cup", calories = 100, protein = 2.0, carbs = 20.0, fat = 1.0))
            db.close()
            db = open()
            assertEquals("Tester", db.dao().profile().first()!!.name)
            assertEquals(1, db.dao().foods().first().size)
            val entry = db.dao().entries().first().single()
            db.dao().saveEntry(entry.copy(servings = 2.0, meal = "Lunch"))
            assertEquals(200, db.dao().entries().first().calories())
            db.dao().deleteEntry(entry)
            assertTrue(db.dao().entries().first().isEmpty())
            db.dao().erase()
            assertNull(db.dao().profile().first())
            assertTrue(db.dao().foods().first().isEmpty())
        } finally { db.close(); context.deleteDatabase(name) }
    }
}
