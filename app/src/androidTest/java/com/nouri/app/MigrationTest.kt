package com.nouri.app

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class MigrationTest {
    @get:Rule val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        NouriDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory()
    )
    @Test fun schemaThreeKeepsMealsAndAddsFavoriteAndSubmissionProtection() {
        helper.createDatabase("migration-three-test", 2).apply {
            execSQL("INSERT INTO entries (id,date,name,serving,calories,protein,carbs,fat,servings,meal,source) VALUES (1,'2026-10-21','Rice','1 cup',205,4,45,0.4,1,'Lunch','Label')")
            execSQL("INSERT INTO foods (id,name,serving,calories,protein,carbs,fat,source) VALUES (1,'Rice','1 cup',205,4,45,0.4,'Label')")
            close()
        }
        helper.runMigrationsAndValidate("migration-three-test", 3, true, migration2To3).use { db ->
            db.query("SELECT favorite FROM foods WHERE id=1").use { c -> assertTrue(c.moveToFirst()); assertEquals(0, c.getInt(0)) }
            db.query("SELECT calories FROM entries WHERE id=1").use { c -> assertTrue(c.moveToFirst()); assertEquals(205, c.getInt(0)) }
            db.execSQL("INSERT INTO capture_submissions (id) VALUES ('test')")
        }
    }
    @Test fun addsProvenanceWithoutLosingExistingMeals() {
        helper.createDatabase("migration-test", 1).apply {
            execSQL("INSERT INTO entries (id,date,name,serving,calories,protein,carbs,fat,servings,meal) VALUES (1,'2026-10-21','Rice','1 cup',205,4,45,0.4,1,'Lunch')")
            close()
        }
        helper.runMigrationsAndValidate("migration-test", 2, true, migration1To2).use { db ->
            db.query("SELECT name,calories,source FROM entries WHERE id=1").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("Rice", cursor.getString(0))
                assertEquals(205, cursor.getInt(1))
                assertEquals("User supplied", cursor.getString(2))
            }
        }
    }
}
