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
