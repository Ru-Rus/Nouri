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
class DiaryPersistenceTest {

    @Test
    fun momentWithDishesPlaceStampCompanionsTagsAndSplitBillRoundTrips(): Unit = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            NouriDatabase::class.java
        ).build()
        try {
            val diary = db.diaryDao()
            val stampId = diary.insertStamp(StampEntity(name = "Koya", designStyle = StampDesignStyle.POSTMARK))
            val placeId = diary.insertPlace(
                PlaceEntity(
                    name = "Koya Soho",
                    city = "London",
                    latitude = 51.5136,
                    longitude = -0.1355,
                    status = PlaceStatus.WANT_TO_TRY,
                    mustOrderDish = "Tuna steak"
                )
            )
            assertEquals(1, diary.wishlistPlaces().first().size)

            // Nouri Edge: promote Want-to-Try place to Visited when snapping first table
            diary.promoteWishlistPlace(placeId, stampId)
            assertTrue(diary.wishlistPlaces().first().isEmpty())
            assertEquals(stampId, diary.placeById(placeId)!!.defaultStampId)

            val anaId = diary.insertCompanion(CompanionEntity(name = "Ana", initials = "A"))
            val samId = diary.insertCompanion(CompanionEntity(name = "Sam", initials = "S"))

            val momentId = diary.saveMomentWithDishes(
                moment = MomentEntity(
                    placeId = placeId,
                    stampId = null,
                    title = "Friday at Koya",
                    date = "2026-11-23",
                    currencyCode = "GBP"
                ),
                dishes = listOf(
                    DishSaveEntity(
                        momentId = 0,
                        cutoutPath = "cutouts/tuna.webp",
                        category = DishCategory.FOOD,
                        name = "Tuna steak",
                        rating = 5,
                        priceMinorUnits = 2400,
                        currencyCode = "GBP",
                        favorite = true
                    ),
                    DishSaveEntity(
                        momentId = 0,
                        cutoutPath = "cutouts/matcha.webp",
                        category = DishCategory.DRINK,
                        name = "Iced matcha",
                        rating = 4,
                        priceMinorUnits = 600,
                        currencyCode = "GBP"
                    )
                ),
                companionIds = listOf(anaId, samId),
                tagsByDishIndex = mapOf(0 to listOf("#japanese", "seared", "JAPANESE"))
            )

            // PlateDiary 2.3: bulk stamp unstamped moments at a place
            val unstamped = diary.unstampedMomentsAtPlace(placeId)
            assertEquals(1, unstamped.size)
            diary.bulkAssignStamp(unstamped.map { it.id }, stampId)

            val loaded = diary.momentFullById(momentId)!!
            assertEquals("Koya Soho", loaded.place?.name)
            assertEquals("Koya", loaded.stamp?.name)
            assertEquals(2, loaded.dishes.size)
            assertEquals(2, loaded.companions.size)
            assertEquals(setOf("japanese", "seared"), loaded.dishes.first().tags.map { it.name }.toSet())

            // Nouri Edge: live tabletop split-bill persistence
            val tunaId = loaded.dishes.first { it.dish.name == "Tuna steak" }.dish.id
            val matchaId = loaded.dishes.first { it.dish.name == "Iced matcha" }.dish.id
            diary.saveSplitBill(
                MomentBillEntity(momentId = momentId, currencyCode = "GBP", servicePercent = 12.5),
                listOf(
                    DishSplitAssignmentEntity(tunaId, anaId, 1.0),
                    DishSplitAssignmentEntity(tunaId, samId, 1.0),
                    DishSplitAssignmentEntity(matchaId, anaId, 1.0)
                )
            )
            val withBill = diary.momentFullById(momentId)!!
            assertEquals(12.5, withBill.bill!!.servicePercent, 0.001)
            val breakdown = SplitBillCalculator.calculate(withBill.dishes, withBill.bill!!)
            assertEquals(3375L, breakdown.grandTotalMinor)
            assertEquals(3375L, breakdown.participants.sumOf { it.totalMinor })

            // Referenced media paths include both cutouts
            assertEquals(setOf("cutouts/tuna.webp", "cutouts/matcha.webp"), diary.allReferencedMediaPaths())

            // Collections & Pantry Jars
            val jarId = diary.insertCollection(CollectionEntity(name = "Date Nights", type = CollectionType.MANUAL))
            diary.insertCollectionItem(CollectionItemCrossRef(jarId, tunaId))
            val collections = diary.collectionsWithDishes().first()
            assertEquals(1, collections.single().dishes.size)

            // Deleting moment cascades dishes, tags, companions, and bill cleanly
            diary.deleteMoment(withBill.moment)
            assertTrue(diary.momentsFull().first().isEmpty())
            assertTrue(diary.allDishesFull().first().isEmpty())
        } finally {
            db.close()
        }
    }
}
