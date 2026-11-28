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
    @Test fun schemaFourPreservesExistingDataAndCreatesDiaryTables() {
        helper.createDatabase("migration-four-test", 3).apply {
            execSQL("INSERT INTO profile (id,name,age,heightCm,weightKg,activity,goal,preferences,trackCalories,calories,protein,carbs,fat) VALUES (1,'Ana',28,165,60,'Moderate','Awareness','',0,2000,100,230,67)")
            execSQL("INSERT INTO foods (id,name,serving,calories,protein,carbs,fat,source,favorite) VALUES (1,'Rice','1 cup',205,4,45,0.4,'Label',1)")
            execSQL("INSERT INTO entries (id,date,name,serving,calories,protein,carbs,fat,servings,meal,source) VALUES (1,'2026-11-23','Rice','1 cup',205,4,45,0.4,1,'Lunch','Label')")
            close()
        }
        helper.runMigrationsAndValidate("migration-four-test", 4, true, migration3To4).use { db ->
            db.query("SELECT name,trackCalories FROM profile WHERE id=1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Ana", c.getString(0))
                assertEquals(0, c.getInt(1))
            }
            db.query("SELECT name,favorite FROM foods WHERE id=1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Rice", c.getString(0))
                assertEquals(1, c.getInt(1))
            }
            db.query("SELECT name FROM entries WHERE id=1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Rice", c.getString(0))
            }
            db.execSQL("INSERT INTO stamps (id,name,createdAt) VALUES (1,'Koya',1000)")
            db.execSQL("INSERT INTO places (id,name,defaultStampId,status,createdAt) VALUES (1,'Koya Soho',1,'VISITED',1000)")
            db.execSQL("INSERT INTO moments (id,placeId,stampId,capturedAt,date) VALUES (1,1,1,1000,'2026-11-23')")
            db.execSQL("INSERT INTO dish_saves (id,momentId,name,legacyEntryId,createdAt) VALUES (1,1,'Tuna steak',1,1000)")
            db.query("SELECT name,category,outlineStyle FROM dish_saves WHERE id=1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Tuna steak", c.getString(0))
                assertEquals("OTHER", c.getString(1))
                assertEquals("LIFT", c.getString(2))
            }
        }
    }

    @Test fun fullChainMigrationOneToFourPreservesUserMealsAndSupportsVisualDiary() {
        helper.createDatabase("migration-chain-1-4", 1).apply {
            execSQL("INSERT INTO profile (id,name,age,heightCm,weightKg,activity,goal,preferences,trackCalories,calories,protein,carbs,fat) VALUES (1,'Ruru',29,170,65,'Moderate','Awareness','',0,2000,100,230,67)")
            execSQL("INSERT INTO foods (id,name,serving,calories,protein,carbs,fat) VALUES (1,'Oats','1 bowl',300,10,50,6)")
            execSQL("INSERT INTO entries (id,date,name,serving,calories,protein,carbs,fat,servings,meal) VALUES (1,'2026-09-01','Oats','1 bowl',300,10,50,6,1,'Breakfast')")
            close()
        }
        helper.runMigrationsAndValidate("migration-chain-1-4", 4, true, migration1To2, migration2To3, migration3To4).use { db ->
            db.query("SELECT name,source FROM entries WHERE id=1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Oats", c.getString(0))
                assertEquals("User supplied", c.getString(1))
            }
            db.query("SELECT favorite FROM foods WHERE id=1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(0, c.getInt(0))
            }
            db.execSQL("INSERT INTO places (id,name,status,createdAt) VALUES (1,'Corner Cafe','WANT_TO_TRY',2000)")
            db.query("SELECT status FROM places WHERE id=1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("WANT_TO_TRY", c.getString(0))
            }
        }
    }
}
