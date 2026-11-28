package com.nouri.app

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

class Phase9EcosystemTest {

    @Test
    fun zipV3BackupRoundTripsDiaryMediaCsvAndBlocksZipSlip() {
        val mediaRoot = Files.createTempDirectory("nouri_p9_media_src").toFile()
        val restoreRoot = Files.createTempDirectory("nouri_p9_media_dst").toFile()
        try {
            val cutoutFile = File(mediaRoot, "cutouts/dish_1.webp").apply {
                parentFile?.mkdirs()
                writeBytes(byteArrayOf(0x52, 0x49, 0x46, 0x46, 1, 2, 3, 4))
            }
            val tableFile = File(mediaRoot, "tables/table_1.webp").apply {
                parentFile?.mkdirs()
                writeBytes(byteArrayOf(0x52, 0x49, 0x46, 0x46, 9, 8, 7, 6))
            }
            assertTrue(cutoutFile.exists() && tableFile.exists())

            val profile = Profile(name = "Ruru", age = 28, heightCm = 170.0, weightKg = 64.0, trackCalories = false)
            val food = Food(name = "Oats", serving = "1 bowl", calories = 300, protein = 10.0, carbs = 50.0, fat = 6.0, source = "Label")
            val entry = food.entry(LocalDate.of(2026, 11, 10), 1.0, "Breakfast")
            val journal = JournalBackup(profile, listOf(food), listOf(entry), exportedAt = "2026-11-28T00:00:00Z", appVersion = "0.9.0", formatVersion = 2)

            val diary = DiarySnapshot(
                stamps = listOf(StampEntity(id = 1, name = "Koya")),
                places = listOf(PlaceEntity(id = 1, name = "Koya Soho", city = "London", defaultStampId = 1, hereAgainSummary = "Order pork udon")),
                moments = listOf(MomentEntity(id = 1, placeId = 1, stampId = 1, date = "2026-11-10", mealType = "Dinner", tablePhotoPath = "tables/table_1.webp", currencyCode = "GBP")),
                dishes = listOf(
                    DishSaveEntity(id = 1, momentId = 1, cutoutPath = "cutouts/dish_1.webp", category = DishCategory.FOOD, name = "=FormulaDish", rating = 5, favorite = true, priceMinorUnits = 1650, currencyCode = "GBP")
                ),
                companions = listOf(CompanionEntity(id = 1, name = "Ana", initials = "AN")),
                momentCompanions = listOf(MomentCompanionCrossRef(1, 1)),
                tags = listOf(TagEntity(id = 1, name = "udon")),
                dishTags = listOf(DishTagCrossRef(1, 1)),
                collections = listOf(CollectionEntity(id = 1, name = "Date Nights", type = CollectionType.SMART, smartPrompt = "with Ana")),
                cravingWheels = listOf(CravingWheelEntity(id = 1, name = "Noodles", dishIdsJson = "[1]")),
                studioDesigns = listOf(StudioDesignEntity(id = 1, momentId = 1, title = "Friday Night", designJson = "{}")),
                momentBills = listOf(MomentBillEntity(momentId = 1, currencyCode = "GBP", servicePercent = 12.5)),
                splitAssignments = listOf(DishSplitAssignmentEntity(dishSaveId = 1, companionId = 1, weight = 1.0))
            )

            val baos = ByteArrayOutputStream()
            val packedMediaCount = ZipBackupEngine.writeZipV3(baos, journal, diary, mediaRoot)
            assertEquals(2, packedMediaCount)

            // Verify open human-readable ZIP entries exist
            val zipBytes = baos.toByteArray()
            val entryNames = mutableSetOf<String>()
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                var e: ZipEntry? = zis.nextEntry
                while (e != null) {
                    entryNames += e.name
                    e = zis.nextEntry
                }
            }
            assertTrue("journal.json" in entryNames)
            assertTrue("analytics/meals.csv" in entryNames)
            assertTrue("analytics/dining_diary.csv" in entryNames)
            assertTrue("media/cutouts/dish_1.webp" in entryNames)
            assertTrue("media/tables/table_1.webp" in entryNames)

            // Verify CSV formula neutralization
            val csv = ZipBackupEngine.diningDiaryCsv(diary)
            assertTrue(csv.contains("\"'=FormulaDish\""))

            // Round-trip restore
            val restored = ZipBackupEngine.readBackupStream(ByteArrayInputStream(zipBytes))
            assertTrue(restored.isZipArchive)
            assertEquals(3, restored.journal.formatVersion)
            assertEquals("Ruru", restored.journal.profile.name)
            assertEquals(1, restored.diary.places.size)
            assertEquals("Order pork udon", restored.diary.places.first().hereAgainSummary)
            assertEquals(1, restored.diary.momentBills.size)
            assertEquals(12.5, restored.diary.momentBills.first().servicePercent, 0.001)
            assertEquals(2, restored.mediaFiles.size)

            val writtenMedia = ZipBackupEngine.restoreMediaFiles(restoreRoot, restored.mediaFiles)
            assertEquals(2, writtenMedia)
            assertArrayEquals(cutoutFile.readBytes(), File(restoreRoot, "cutouts/dish_1.webp").readBytes())

            // Zip-slip path traversal protection
            assertNull(ZipBackupEngine.normalizeSafeRelativePath("../escape.webp"))
            assertNull(ZipBackupEngine.normalizeSafeRelativePath("/abs/path.webp"))
            assertEquals("cutouts/safe.webp", ZipBackupEngine.normalizeSafeRelativePath("cutouts/safe.webp"))
        } finally {
            mediaRoot.deleteRecursively()
            restoreRoot.deleteRecursively()
        }
    }

    @Test
    fun zipBackupStreamRemainsBackwardCompatibleWithLegacyV2JsonAndClassifiesDriveUris() {
        val profile = Profile(name = "Legacy", age = 30, heightCm = 175.0, weightKg = 70.0)
        val food = Food(name = "Rice", serving = "1 cup", calories = 200, protein = 4.0, carbs = 44.0, fat = 0.5, source = "Manual")
        val legacyJson = encodeBackup(JournalBackup(profile, listOf(food), emptyList(), exportedAt = "2026-01-01T00:00:00Z", appVersion = "0.8.0", formatVersion = 2))

        val decoded = ZipBackupEngine.readBackupStream(ByteArrayInputStream(legacyJson.toByteArray(Charsets.UTF_8)))
        assertFalse(decoded.isZipArchive)
        assertEquals(2, decoded.journal.formatVersion)
        assertEquals("Legacy", decoded.journal.profile.name)
        assertEquals(1, decoded.journal.foods.size)

        assertEquals(StorageTargetKind.GOOGLE_DRIVE, DriveUriInspector.classifyAuthority("com.google.android.apps.docs.storage"))
        assertEquals(StorageTargetKind.LOCAL_DEVICE, DriveUriInspector.classifyAuthority("com.android.externalstorage.documents"))
        assertEquals(StorageTargetKind.LOCAL_DEVICE, DriveUriInspector.classifyAuthority("com.android.providers.downloads.documents"))
        assertEquals(StorageTargetKind.OTHER_CLOUD, DriveUriInspector.classifyAuthority("com.dropbox.android.provider"))
    }

    @Test
    fun widgetSnapshotPrioritizesAnniversariesExcludesOtherAndRoundTripsJson() {
        val today = LocalDate.of(2026, 11, 28)
        val koya = PlaceEntity(id = 1, name = "Koya")
        val moments = listOf(
            MomentFull(
                moment = MomentEntity(id = 1, placeId = 1, capturedAt = 1_700_000_000_000L, date = "2025-11-28", mealType = "Dinner"),
                place = koya,
                dishes = listOf(
                    DishSaveFull(DishSaveEntity(id = 1, momentId = 1, name = "Anniversary Udon", category = DishCategory.FOOD, rating = 5, favorite = true)),
                    DishSaveFull(DishSaveEntity(id = 2, momentId = 1, name = "Chopsticks", category = DishCategory.OTHER))
                )
            ),
            MomentFull(
                moment = MomentEntity(id = 2, placeId = 1, capturedAt = 1_760_000_000_000L, date = "2026-11-27", mealType = "Lunch"),
                place = koya,
                dishes = listOf(
                    DishSaveFull(DishSaveEntity(id = 3, momentId = 2, name = "Matcha", category = DishCategory.DRINK, rating = 4))
                )
            )
        )

        val snap = WidgetSnapshotEngine.buildSnapshot(moments, emptyList(), selectedJarId = null, today = today)
        assertEquals("1 year ago today", snap.memoryLaneLabel)
        assertEquals("Anniversary Udon", snap.memoryLaneDish?.name)
        assertEquals(2, snap.cravingPool.size) // excludes DishCategory.OTHER
        assertTrue(snap.cravingPool.none { it.category == DishCategory.OTHER })
        assertEquals("Anniversary Udon", WidgetSnapshotEngine.pickCravingShuffle(snap.cravingPool, 0)?.name)
        assertEquals("Matcha", WidgetSnapshotEngine.pickCravingShuffle(snap.cravingPool, 1)?.name)

        val encoded = WidgetSnapshotEngine.encode(snap)
        val decoded = WidgetSnapshotEngine.decode(encoded)
        assertEquals(snap.memoryLaneLabel, decoded.memoryLaneLabel)
        assertEquals(snap.cravingPool.size, decoded.cravingPool.size)
        assertEquals(snap.latestMomentTitle, decoded.latestMomentTitle)
    }

    @Test
    fun languageCatalogSupportsExactFourteenLanguagesAndNormalizesLegacyCodes() {
        assertEquals(14, LanguageCatalog.supportedLanguages.size)
        assertEquals("id", LanguageCatalog.normalizeTag("in"))
        assertEquals("zh-TW", LanguageCatalog.normalizeTag("zh-TW"))
        assertEquals("zh-HK", LanguageCatalog.normalizeTag("zh-HK"))
        assertEquals("pt-BR", LanguageCatalog.normalizeTag("pt-BR"))
        assertEquals("", LanguageCatalog.normalizeTag(""))
        assertEquals("System default", LanguageCatalog.displayLabel(""))
        assertEquals("日本語", LanguageCatalog.displayLabel("ja"))
    }
}
