package com.nouri.app

import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneOffset

class PhotoMetadataTest {

    @Test
    fun parsesExifDateAndInfersMealTypeByHour() {
        val zone = ZoneOffset.UTC
        val breakfast = PhotoMetadata.buildMeta("2026:11:23 08:15:00", 35.68, 139.76, zone = zone)
        assertEquals("2026-11-23", breakfast.date)
        assertEquals("Breakfast", breakfast.mealType)
        assertEquals(35.68, breakfast.latitude!!, 0.0001)
        assertEquals(139.76, breakfast.longitude!!, 0.0001)

        val lunch = PhotoMetadata.buildMeta("2026:11:23 12:30:00", null, null, zone = zone)
        assertEquals("Lunch", lunch.mealType)

        val coffee = PhotoMetadata.buildMeta("2026:11:23 15:45:00", null, null, zone = zone)
        assertEquals("Coffee", coffee.mealType)

        val dinner = PhotoMetadata.buildMeta("2026:11:23 19:42:00", null, null, zone = zone)
        assertEquals("Dinner", dinner.mealType)

        val late = PhotoMetadata.buildMeta("2026:11:23 23:10:00", null, null, zone = zone)
        assertEquals("Drinks", late.mealType)
    }

    @Test
    fun ignoresZeroZeroAndOutOfBoundsGpsCoordinates() {
        val zero = PhotoMetadata.buildMeta(null, 0.0, 0.0, fallbackNowMs = 1_760_000_000_000L, zone = ZoneOffset.UTC)
        assertNull(zero.latitude)
        assertNull(zero.longitude)

        val invalid = PhotoMetadata.buildMeta(null, 99.0, 200.0, fallbackNowMs = 1_760_000_000_000L, zone = ZoneOffset.UTC)
        assertNull(invalid.latitude)
        assertNull(invalid.longitude)
    }

    @Test
    fun computesPowerOfTwoInSampleSize() {
        assertEquals(1, PhotoMetadata.computeInSampleSize(1200, 900, 1440))
        assertEquals(2, PhotoMetadata.computeInSampleSize(3000, 2000, 1440))
        assertEquals(4, PhotoMetadata.computeInSampleSize(6000, 4000, 1440))
    }
}
