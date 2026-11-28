package com.nouri.app

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface DiaryDao {

    // --- Stamps ("who fed you") ---
    @Query("SELECT * FROM stamps ORDER BY name COLLATE NOCASE")
    fun stamps(): Flow<List<StampEntity>>

    @Query("SELECT * FROM stamps WHERE id = :id")
    suspend fun stampById(id: Long): StampEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStamp(stamp: StampEntity): Long

    @Update
    suspend fun updateStamp(stamp: StampEntity)

    @Delete
    suspend fun deleteStamp(stamp: StampEntity)

    // --- Places ("where you were" + Nouri Edge Want-to-Try Wishlist) ---
    @Query("SELECT * FROM places ORDER BY name COLLATE NOCASE")
    fun places(): Flow<List<PlaceEntity>>

    @Query("SELECT * FROM places WHERE status = 'VISITED' ORDER BY name COLLATE NOCASE")
    fun visitedPlaces(): Flow<List<PlaceEntity>>

    @Query("SELECT * FROM places WHERE status = 'WANT_TO_TRY' ORDER BY createdAt DESC")
    fun wishlistPlaces(): Flow<List<PlaceEntity>>

    @Query("SELECT * FROM places WHERE id = :id")
    suspend fun placeById(id: Long): PlaceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlace(place: PlaceEntity): Long

    @Update
    suspend fun updatePlace(place: PlaceEntity)

    @Delete
    suspend fun deletePlace(place: PlaceEntity)

    @Query("UPDATE places SET status = 'VISITED', defaultStampId = COALESCE(:stampId, defaultStampId) WHERE id = :placeId")
    suspend fun promoteWishlistPlace(placeId: Long, stampId: Long? = null)

    // --- Moments ---
    @Transaction
    @Query("SELECT * FROM moments ORDER BY capturedAt DESC, id DESC")
    fun momentsFull(): Flow<List<MomentFull>>

    @Transaction
    @Query("SELECT * FROM moments WHERE id = :id")
    suspend fun momentFullById(id: Long): MomentFull?

    @Transaction
    @Query("SELECT * FROM moments WHERE placeId = :placeId ORDER BY capturedAt DESC")
    suspend fun momentsAtPlace(placeId: Long): List<MomentFull>

    @Transaction
    @Query("SELECT * FROM moments WHERE capturedAt BETWEEN :startMs AND :endMs ORDER BY capturedAt DESC")
    suspend fun momentsInWindow(startMs: Long, endMs: Long): List<MomentFull>

    @Transaction
    @Query("SELECT * FROM moments WHERE placeId IS NULL ORDER BY capturedAt DESC")
    fun unplacedMoments(): Flow<List<MomentFull>>

    @Query("SELECT * FROM moments WHERE placeId = :placeId AND stampId IS NULL ORDER BY capturedAt DESC")
    suspend fun unstampedMomentsAtPlace(placeId: Long): List<MomentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMoment(moment: MomentEntity): Long

    @Update
    suspend fun updateMoment(moment: MomentEntity)

    @Delete
    suspend fun deleteMoment(moment: MomentEntity)

    @Query("UPDATE moments SET stampId = :stampId WHERE id IN (:momentIds)")
    suspend fun bulkAssignStamp(momentIds: List<Long>, stampId: Long?)

    // --- Dish Saves ---
    @Transaction
    @Query("SELECT * FROM dish_saves ORDER BY createdAt DESC, id DESC")
    fun allDishesFull(): Flow<List<DishSaveFull>>

    @Query("SELECT * FROM dish_saves WHERE momentId = :momentId ORDER BY id ASC")
    suspend fun dishesForMoment(momentId: Long): List<DishSaveEntity>

    @Query("SELECT DISTINCT name FROM dish_saves WHERE name != '' ORDER BY name COLLATE NOCASE")
    fun distinctDishNames(): Flow<List<String>>

    @Query("""
        SELECT DISTINCT d.name FROM dish_saves d
        INNER JOIN moments m ON d.momentId = m.id
        WHERE m.placeId = :placeId AND d.name != ''
        ORDER BY d.createdAt DESC
    """)
    suspend fun dishNamesAtPlace(placeId: Long): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDish(dish: DishSaveEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDishes(dishes: List<DishSaveEntity>): List<Long>

    @Update
    suspend fun updateDish(dish: DishSaveEntity)

    @Delete
    suspend fun deleteDish(dish: DishSaveEntity)

    // --- Companions ---
    @Query("SELECT * FROM companions ORDER BY name COLLATE NOCASE")
    fun companions(): Flow<List<CompanionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCompanion(companion: CompanionEntity): Long

    @Update
    suspend fun updateCompanion(companion: CompanionEntity)

    @Delete
    suspend fun deleteCompanion(companion: CompanionEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMomentCompanions(refs: List<MomentCompanionCrossRef>)

    @Query("DELETE FROM moment_companions WHERE momentId = :momentId")
    suspend fun clearMomentCompanions(momentId: Long)

    // --- Tags ---
    @Query("SELECT * FROM tags ORDER BY name COLLATE NOCASE")
    fun tags(): Flow<List<TagEntity>>

    @Query("SELECT * FROM tags WHERE name = :normalizedName LIMIT 1")
    suspend fun tagByName(normalizedName: String): TagEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTag(tag: TagEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDishTags(refs: List<DishTagCrossRef>)

    @Query("DELETE FROM dish_tags WHERE dishSaveId = :dishSaveId")
    suspend fun clearDishTags(dishSaveId: Long)

    // --- Collections (Pantry Jars & Smart Collections) ---
    @Transaction
    @Query("SELECT * FROM collections ORDER BY sortOrder ASC, createdAt DESC")
    fun collectionsWithDishes(): Flow<List<CollectionWithDishes>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCollection(collection: CollectionEntity): Long

    @Update
    suspend fun updateCollection(collection: CollectionEntity)

    @Delete
    suspend fun deleteCollection(collection: CollectionEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCollectionItem(ref: CollectionItemCrossRef)

    @Delete
    suspend fun deleteCollectionItem(ref: CollectionItemCrossRef)

    // --- Craving Wheels ---
    @Query("SELECT * FROM craving_wheels ORDER BY sortOrder ASC, id ASC")
    fun cravingWheels(): Flow<List<CravingWheelEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCravingWheel(wheel: CravingWheelEntity): Long

    @Update
    suspend fun updateCravingWheel(wheel: CravingWheelEntity)

    @Delete
    suspend fun deleteCravingWheel(wheel: CravingWheelEntity)

    // --- Studio Designs ---
    @Query("SELECT * FROM studio_designs ORDER BY updatedAt DESC")
    fun studioDesigns(): Flow<List<StudioDesignEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStudioDesign(design: StudioDesignEntity): Long

    @Delete
    suspend fun deleteStudioDesign(design: StudioDesignEntity)

    // --- Live Tabletop Split-Bill (Nouri Edge) ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMomentBill(bill: MomentBillEntity)

    @Query("DELETE FROM moment_bills WHERE momentId = :momentId")
    suspend fun deleteMomentBill(momentId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSplitAssignments(assignments: List<DishSplitAssignmentEntity>)

    @Query("DELETE FROM dish_split_assignments WHERE dishSaveId IN (SELECT id FROM dish_saves WHERE momentId = :momentId)")
    suspend fun clearSplitAssignmentsForMoment(momentId: Long)

    // --- Referenced Media Paths (for MediaVault orphan pruning) ---
    @Query("SELECT tablePhotoPath FROM moments WHERE tablePhotoPath IS NOT NULL")
    suspend fun tablePhotoPaths(): List<String>

    @Query("SELECT cutoutPath FROM dish_saves WHERE cutoutPath IS NOT NULL")
    suspend fun cutoutPaths(): List<String>

    @Query("SELECT thumbnailPath FROM dish_saves WHERE thumbnailPath IS NOT NULL")
    suspend fun thumbnailPaths(): List<String>

    @Query("SELECT artworkPath FROM stamps WHERE artworkPath IS NOT NULL")
    suspend fun stampArtworkPaths(): List<String>

    @Query("SELECT previewPath FROM studio_designs WHERE previewPath IS NOT NULL")
    suspend fun studioPreviewPaths(): List<String>

    @Query("SELECT avatarPath FROM companions WHERE avatarPath IS NOT NULL")
    suspend fun companionAvatarPaths(): List<String>

    @Transaction
    suspend fun allReferencedMediaPaths(): Set<String> = buildSet {
        addAll(tablePhotoPaths())
        addAll(cutoutPaths())
        addAll(thumbnailPaths())
        addAll(stampArtworkPaths())
        addAll(studioPreviewPaths())
        addAll(companionAvatarPaths())
    }

    // --- Transactional Helpers ---
    @Transaction
    suspend fun getOrCreateTagId(rawName: String): Long? {
        val normalized = rawName.trim().removePrefix("#").lowercase()
        if (normalized.isEmpty()) return null
        val existing = tagByName(normalized)
        if (existing != null) return existing.id
        val inserted = insertTag(TagEntity(name = normalized))
        return if (inserted != -1L) inserted else tagByName(normalized)?.id
    }

    @Transaction
    suspend fun replaceDishTags(dishSaveId: Long, rawTagNames: List<String>) {
        clearDishTags(dishSaveId)
        val tagIds = rawTagNames.mapNotNull { getOrCreateTagId(it) }.distinct()
        if (tagIds.isNotEmpty()) {
            insertDishTags(tagIds.map { DishTagCrossRef(dishSaveId = dishSaveId, tagId = it) })
        }
    }

    @Transaction
    suspend fun replaceMomentCompanions(momentId: Long, companionIds: List<Long>) {
        clearMomentCompanions(momentId)
        val unique = companionIds.distinct()
        if (unique.isNotEmpty()) {
            insertMomentCompanions(unique.map { MomentCompanionCrossRef(momentId = momentId, companionId = it) })
        }
    }

    @Transaction
    suspend fun saveMomentWithDishes(
        moment: MomentEntity,
        dishes: List<DishSaveEntity>,
        companionIds: List<Long> = emptyList(),
        tagsByDishIndex: Map<Int, List<String>> = emptyMap()
    ): Long {
        val momentId = if (moment.id == 0L) insertMoment(moment) else {
            updateMoment(moment)
            moment.id
        }
        val dishIds = dishes.map { dish -> insertDish(dish.copy(momentId = momentId)) }
        if (companionIds.isNotEmpty()) {
            replaceMomentCompanions(momentId, companionIds)
        }
        tagsByDishIndex.forEach { (index, rawTags) ->
            val dishId = dishIds.getOrNull(index) ?: return@forEach
            replaceDishTags(dishId, rawTags)
        }
        return momentId
    }

    @Transaction
    suspend fun saveSplitBill(bill: MomentBillEntity, assignments: List<DishSplitAssignmentEntity>) {
        upsertMomentBill(bill)
        clearSplitAssignmentsForMoment(bill.momentId)
        if (assignments.isNotEmpty()) {
            upsertSplitAssignments(assignments)
        }
    }

    // --- Full Visual Diary Snapshot & Restore (ZIP Backup v3) ---
    @Query("SELECT * FROM stamps ORDER BY id ASC") suspend fun allStampsOnce(): List<StampEntity>
    @Query("SELECT * FROM places ORDER BY id ASC") suspend fun allPlacesOnce(): List<PlaceEntity>
    @Query("SELECT * FROM moments ORDER BY id ASC") suspend fun allMomentsOnce(): List<MomentEntity>
    @Query("SELECT * FROM dish_saves ORDER BY id ASC") suspend fun allDishesOnce(): List<DishSaveEntity>
    @Query("SELECT * FROM companions ORDER BY id ASC") suspend fun allCompanionsOnce(): List<CompanionEntity>
    @Query("SELECT * FROM moment_companions") suspend fun allMomentCompanionsOnce(): List<MomentCompanionCrossRef>
    @Query("SELECT * FROM tags ORDER BY id ASC") suspend fun allTagsOnce(): List<TagEntity>
    @Query("SELECT * FROM dish_tags") suspend fun allDishTagsOnce(): List<DishTagCrossRef>
    @Query("SELECT * FROM collections ORDER BY id ASC") suspend fun allCollectionsOnce(): List<CollectionEntity>
    @Query("SELECT * FROM collection_items") suspend fun allCollectionItemsOnce(): List<CollectionItemCrossRef>
    @Query("SELECT * FROM craving_wheels ORDER BY id ASC") suspend fun allCravingWheelsOnce(): List<CravingWheelEntity>
    @Query("SELECT * FROM studio_designs ORDER BY id ASC") suspend fun allStudioDesignsOnce(): List<StudioDesignEntity>
    @Query("SELECT * FROM moment_bills") suspend fun allMomentBillsOnce(): List<MomentBillEntity>
    @Query("SELECT * FROM dish_split_assignments") suspend fun allSplitAssignmentsOnce(): List<DishSplitAssignmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertStampsBulk(items: List<StampEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertPlacesBulk(items: List<PlaceEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertMomentsBulk(items: List<MomentEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertCompanionsBulk(items: List<CompanionEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertTagsBulk(items: List<TagEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertCollectionsBulk(items: List<CollectionEntity>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertCollectionItemsBulk(items: List<CollectionItemCrossRef>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertCravingWheelsBulk(items: List<CravingWheelEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertStudioDesignsBulk(items: List<StudioDesignEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertMomentBillsBulk(items: List<MomentBillEntity>)

    @Transaction
    suspend fun snapshotDiary(): DiarySnapshot = DiarySnapshot(
        stamps = allStampsOnce(),
        places = allPlacesOnce(),
        moments = allMomentsOnce(),
        dishes = allDishesOnce(),
        companions = allCompanionsOnce(),
        momentCompanions = allMomentCompanionsOnce(),
        tags = allTagsOnce(),
        dishTags = allDishTagsOnce(),
        collections = allCollectionsOnce(),
        collectionItems = allCollectionItemsOnce(),
        cravingWheels = allCravingWheelsOnce(),
        studioDesigns = allStudioDesignsOnce(),
        momentBills = allMomentBillsOnce(),
        splitAssignments = allSplitAssignmentsOnce()
    )

    @Transaction
    suspend fun restoreDiarySnapshot(snapshot: DiarySnapshot) {
        clearAllDiaryData()
        if (snapshot.stamps.isNotEmpty()) insertStampsBulk(snapshot.stamps)
        if (snapshot.places.isNotEmpty()) insertPlacesBulk(snapshot.places)
        if (snapshot.moments.isNotEmpty()) insertMomentsBulk(snapshot.moments)
        if (snapshot.dishes.isNotEmpty()) insertDishes(snapshot.dishes)
        if (snapshot.companions.isNotEmpty()) insertCompanionsBulk(snapshot.companions)
        if (snapshot.momentCompanions.isNotEmpty()) insertMomentCompanions(snapshot.momentCompanions)
        if (snapshot.tags.isNotEmpty()) insertTagsBulk(snapshot.tags)
        if (snapshot.dishTags.isNotEmpty()) insertDishTags(snapshot.dishTags)
        if (snapshot.collections.isNotEmpty()) insertCollectionsBulk(snapshot.collections)
        if (snapshot.collectionItems.isNotEmpty()) insertCollectionItemsBulk(snapshot.collectionItems)
        if (snapshot.cravingWheels.isNotEmpty()) insertCravingWheelsBulk(snapshot.cravingWheels)
        if (snapshot.studioDesigns.isNotEmpty()) insertStudioDesignsBulk(snapshot.studioDesigns)
        if (snapshot.momentBills.isNotEmpty()) insertMomentBillsBulk(snapshot.momentBills)
        if (snapshot.splitAssignments.isNotEmpty()) upsertSplitAssignments(snapshot.splitAssignments)
    }

    // --- Cleanup ---
    @Query("DELETE FROM dish_split_assignments") suspend fun clearSplitAssignments()
    @Query("DELETE FROM moment_bills") suspend fun clearMomentBills()
    @Query("DELETE FROM studio_designs") suspend fun clearStudioDesigns()
    @Query("DELETE FROM craving_wheels") suspend fun clearCravingWheels()
    @Query("DELETE FROM collection_items") suspend fun clearCollectionItems()
    @Query("DELETE FROM collections") suspend fun clearCollections()
    @Query("DELETE FROM dish_tags") suspend fun clearAllDishTags()
    @Query("DELETE FROM tags") suspend fun clearTags()
    @Query("DELETE FROM moment_companions") suspend fun clearAllMomentCompanions()
    @Query("DELETE FROM companions") suspend fun clearCompanions()
    @Query("DELETE FROM dish_saves") suspend fun clearDishes()
    @Query("DELETE FROM moments") suspend fun clearMoments()
    @Query("DELETE FROM places") suspend fun clearPlaces()
    @Query("DELETE FROM stamps") suspend fun clearStamps()

    @Transaction
    suspend fun clearAllDiaryData() {
        clearSplitAssignments()
        clearMomentBills()
        clearStudioDesigns()
        clearCravingWheels()
        clearCollectionItems()
        clearCollections()
        clearAllDishTags()
        clearTags()
        clearAllMomentCompanions()
        clearCompanions()
        clearDishes()
        clearMoments()
        clearPlaces()
        clearStamps()
    }
}
