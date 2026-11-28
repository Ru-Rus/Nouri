package com.nouri.app
import androidx.core.content.edit

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async

@Entity(tableName = "capture_submissions")
data class CaptureSubmission(@PrimaryKey val id: String)

internal class DeletedEntryUndo(val entry: Entry, val revision: Long) {
    var consumed = false
}

@Entity(tableName = "profile")
data class Profile(
    @PrimaryKey val id: Int = 1,
    val name: String = "", val age: Int = 25, val heightCm: Double = 170.0,
    val weightKg: Double = 70.0, val activity: String = "Moderate",
    val goal: String = "Build awareness", val preferences: String = "",
    val trackCalories: Boolean = false, val calories: Int = 2000,
    val protein: Int = 100, val carbs: Int = 230, val fat: Int = 67
)

@Entity(tableName = "foods")
data class Food(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String, val serving: String, val calories: Int,
    val protein: Double, val carbs: Double, val fat: Double,
    val source: String = "User supplied",
    @ColumnInfo(defaultValue = "0") val favorite: Boolean = false,
    @ColumnInfo(defaultValue = "NULL") val basisQuantity: Double? = null,
    @ColumnInfo(defaultValue = "NULL") val basisUnit: String? = null
)

@Entity(tableName = "entries", indices = [Index("date")])
data class Entry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String, val name: String, val serving: String,
    val calories: Int, val protein: Double, val carbs: Double, val fat: Double,
    val servings: Double = 1.0, val meal: String = "Snack",
    @ColumnInfo(defaultValue = "'User supplied'") val source: String = "User supplied",
    @ColumnInfo(defaultValue = "NULL") val basisQuantity: Double? = null,
    @ColumnInfo(defaultValue = "NULL") val basisUnit: String? = null
)

@Dao
interface NouriDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun claimSubmission(submission: CaptureSubmission): Long
    @Transaction suspend fun saveCapture(id: String, entries: List<Entry>): Boolean {
        if (claimSubmission(CaptureSubmission(id)) == -1L) return false
        saveEntries(entries)
        return true
    }
    @Query("SELECT * FROM profile WHERE id = 1") fun profile(): Flow<Profile?>
    @Query("SELECT * FROM foods ORDER BY name COLLATE NOCASE") fun foods(): Flow<List<Food>>
    @Query("SELECT * FROM foods") suspend fun libraryFoods(): List<Food>
    @Query("SELECT * FROM profile WHERE id = 1") suspend fun backupProfile(): Profile?
    @Query("SELECT * FROM entries ORDER BY id") suspend fun backupEntries(): List<Entry>
    @Transaction suspend fun snapshot(): JournalBackup = JournalBackup(requireNotNull(backupProfile()), libraryFoods(), backupEntries())
    @Transaction suspend fun restore(backup: JournalBackup) {
        erase()
        saveProfile(backup.profile)
        backup.foods.forEach { addFood(it.copy(id = 0)) }
        saveEntries(backup.entries.map { it.copy(id = 0) })
    }
    @Query("SELECT * FROM entries ORDER BY date DESC, id DESC") fun entries(): Flow<List<Entry>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveProfile(profile: Profile)
    @Insert suspend fun addFood(food: Food): Long
    @Update suspend fun updateFood(food: Food)
    @Delete suspend fun deleteFood(food: Food)
    @Transaction suspend fun saveLibraryFood(food: Food): Boolean {
        if (libraryFoods().any { it.copy(id = 0, favorite = false) == food.copy(id = 0, favorite = false) }) return false
        addFood(food.copy(id = 0))
        return true
    }
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveEntry(entry: Entry)
    @Insert suspend fun saveEntries(entries: List<Entry>)
    @Delete suspend fun deleteEntry(entry: Entry)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun restoreDeletedEntry(entry: Entry): Long
    @Query("DELETE FROM entries") suspend fun clearEntries()
    @Query("DELETE FROM foods") suspend fun clearFoods()
    @Query("DELETE FROM profile") suspend fun clearProfile()
    @Query("DELETE FROM capture_submissions") suspend fun clearSubmissions()
    @Transaction suspend fun erase() { clearEntries(); clearFoods(); clearProfile(); clearSubmissions() }
}

val migration1To2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE entries ADD COLUMN source TEXT NOT NULL DEFAULT 'User supplied'")
    }
}
val migration2To3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS capture_submissions (id TEXT NOT NULL, PRIMARY KEY(id))")
        db.execSQL("ALTER TABLE foods ADD COLUMN favorite INTEGER NOT NULL DEFAULT 0")
        listOf("foods", "entries").forEach { table ->
            db.execSQL("ALTER TABLE $table ADD COLUMN basisQuantity REAL DEFAULT NULL")
            db.execSQL("ALTER TABLE $table ADD COLUMN basisUnit TEXT DEFAULT NULL")
        }
    }
}

val migration3To4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `stamps` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `artworkPath` TEXT DEFAULT NULL,
                `artworkType` TEXT NOT NULL DEFAULT 'MONOGRAM',
                `designStyle` TEXT NOT NULL DEFAULT 'POSTMARK',
                `inkColor` INTEGER NOT NULL DEFAULT -14725416,
                `notes` TEXT NOT NULL DEFAULT '',
                `createdAt` INTEGER NOT NULL
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_stamps_name` ON `stamps` (`name`)")

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `places` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `city` TEXT NOT NULL DEFAULT '',
                `address` TEXT NOT NULL DEFAULT '',
                `latitude` REAL DEFAULT NULL,
                `longitude` REAL DEFAULT NULL,
                `defaultStampId` INTEGER DEFAULT NULL,
                `status` TEXT NOT NULL DEFAULT 'VISITED',
                `mustOrderDish` TEXT NOT NULL DEFAULT '',
                `wishlistNotes` TEXT NOT NULL DEFAULT '',
                `notes` TEXT NOT NULL DEFAULT '',
                `hereAgainSummary` TEXT DEFAULT NULL,
                `createdAt` INTEGER NOT NULL,
                FOREIGN KEY(`defaultStampId`) REFERENCES `stamps`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_places_name` ON `places` (`name`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_places_defaultStampId` ON `places` (`defaultStampId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_places_status` ON `places` (`status`)")

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `moments` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `placeId` INTEGER DEFAULT NULL,
                `stampId` INTEGER DEFAULT NULL,
                `title` TEXT NOT NULL DEFAULT '',
                `capturedAt` INTEGER NOT NULL,
                `date` TEXT NOT NULL,
                `mealType` TEXT NOT NULL DEFAULT 'Dinner',
                `tablePhotoPath` TEXT DEFAULT NULL,
                `note` TEXT NOT NULL DEFAULT '',
                `currencyCode` TEXT NOT NULL DEFAULT '',
                `landingAnimation` TEXT NOT NULL DEFAULT 'CLASSIC_SNAP',
                `isHomeCooked` INTEGER NOT NULL DEFAULT 0,
                FOREIGN KEY(`placeId`) REFERENCES `places`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                FOREIGN KEY(`stampId`) REFERENCES `stamps`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_moments_date` ON `moments` (`date`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_moments_capturedAt` ON `moments` (`capturedAt`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_moments_placeId` ON `moments` (`placeId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_moments_stampId` ON `moments` (`stampId`)")

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `dish_saves` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `momentId` INTEGER NOT NULL,
                `cutoutPath` TEXT DEFAULT NULL,
                `thumbnailPath` TEXT DEFAULT NULL,
                `category` TEXT NOT NULL DEFAULT 'OTHER',
                `name` TEXT NOT NULL DEFAULT '',
                `aiSuggestedName` TEXT DEFAULT NULL,
                `cuisine` TEXT NOT NULL DEFAULT '',
                `rating` INTEGER NOT NULL DEFAULT 0,
                `notes` TEXT NOT NULL DEFAULT '',
                `priceMinorUnits` INTEGER DEFAULT NULL,
                `currencyCode` TEXT DEFAULT NULL,
                `favorite` INTEGER NOT NULL DEFAULT 0,
                `tableX` REAL NOT NULL DEFAULT 0.5,
                `tableY` REAL NOT NULL DEFAULT 0.5,
                `tableScale` REAL NOT NULL DEFAULT 1.0,
                `tableRotation` REAL NOT NULL DEFAULT 0.0,
                `outlineStyle` TEXT NOT NULL DEFAULT 'LIFT',
                `calories` INTEGER DEFAULT NULL,
                `protein` REAL DEFAULT NULL,
                `carbs` REAL DEFAULT NULL,
                `fat` REAL DEFAULT NULL,
                `legacyEntryId` INTEGER DEFAULT NULL,
                `createdAt` INTEGER NOT NULL,
                FOREIGN KEY(`momentId`) REFERENCES `moments`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`legacyEntryId`) REFERENCES `entries`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_dish_saves_momentId` ON `dish_saves` (`momentId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_dish_saves_name` ON `dish_saves` (`name`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_dish_saves_category` ON `dish_saves` (`category`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_dish_saves_favorite` ON `dish_saves` (`favorite`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_dish_saves_legacyEntryId` ON `dish_saves` (`legacyEntryId`)")

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `companions` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `initials` TEXT NOT NULL,
                `avatarColor` INTEGER NOT NULL DEFAULT -14725416,
                `avatarPath` TEXT DEFAULT NULL,
                `notes` TEXT NOT NULL DEFAULT '',
                `createdAt` INTEGER NOT NULL
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_companions_name` ON `companions` (`name`)")

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `moment_companions` (
                `momentId` INTEGER NOT NULL,
                `companionId` INTEGER NOT NULL,
                PRIMARY KEY(`momentId`, `companionId`),
                FOREIGN KEY(`momentId`) REFERENCES `moments`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`companionId`) REFERENCES `companions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_moment_companions_companionId` ON `moment_companions` (`companionId`)")

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `tags` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL
            )
        """.trimIndent())
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_tags_name` ON `tags` (`name`)")

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `dish_tags` (
                `dishSaveId` INTEGER NOT NULL,
                `tagId` INTEGER NOT NULL,
                PRIMARY KEY(`dishSaveId`, `tagId`),
                FOREIGN KEY(`dishSaveId`) REFERENCES `dish_saves`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`tagId`) REFERENCES `tags`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_dish_tags_tagId` ON `dish_tags` (`tagId`)")

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `collections` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `type` TEXT NOT NULL DEFAULT 'MANUAL',
                `smartPrompt` TEXT NOT NULL DEFAULT '',
                `smartRuleJson` TEXT DEFAULT NULL,
                `autoJoin` INTEGER NOT NULL DEFAULT 1,
                `jarColor` INTEGER NOT NULL DEFAULT -14725416,
                `sortOrder` INTEGER NOT NULL DEFAULT 0,
                `createdAt` INTEGER NOT NULL
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_collections_sortOrder` ON `collections` (`sortOrder`)")

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `collection_items` (
                `collectionId` INTEGER NOT NULL,
                `dishSaveId` INTEGER NOT NULL,
                `addedAt` INTEGER NOT NULL,
                PRIMARY KEY(`collectionId`, `dishSaveId`),
                FOREIGN KEY(`collectionId`) REFERENCES `collections`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`dishSaveId`) REFERENCES `dish_saves`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_collection_items_dishSaveId` ON `collection_items` (`dishSaveId`)")

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `craving_wheels` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `dishIdsJson` TEXT NOT NULL DEFAULT '[]',
                `sortOrder` INTEGER NOT NULL DEFAULT 0,
                `createdAt` INTEGER NOT NULL
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `studio_designs` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `momentId` INTEGER DEFAULT NULL,
                `title` TEXT NOT NULL DEFAULT '',
                `template` TEXT NOT NULL DEFAULT 'DEFAULT',
                `aspectRatio` TEXT NOT NULL DEFAULT 'STORY',
                `designJson` TEXT NOT NULL,
                `previewPath` TEXT DEFAULT NULL,
                `updatedAt` INTEGER NOT NULL,
                FOREIGN KEY(`momentId`) REFERENCES `moments`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_studio_designs_momentId` ON `studio_designs` (`momentId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_studio_designs_updatedAt` ON `studio_designs` (`updatedAt`)")

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `moment_bills` (
                `momentId` INTEGER NOT NULL,
                `currencyCode` TEXT NOT NULL DEFAULT '',
                `servicePercent` REAL NOT NULL DEFAULT 0.0,
                `taxPercent` REAL NOT NULL DEFAULT 0.0,
                `tipPercent` REAL NOT NULL DEFAULT 0.0,
                `calculationOrder` TEXT NOT NULL DEFAULT 'SERVICE_THEN_TAX_THEN_TIP',
                `notes` TEXT NOT NULL DEFAULT '',
                PRIMARY KEY(`momentId`),
                FOREIGN KEY(`momentId`) REFERENCES `moments`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())

        db.execSQL("""
            CREATE TABLE IF NOT EXISTS `dish_split_assignments` (
                `dishSaveId` INTEGER NOT NULL,
                `companionId` INTEGER NOT NULL,
                `weight` REAL NOT NULL DEFAULT 1.0,
                PRIMARY KEY(`dishSaveId`, `companionId`),
                FOREIGN KEY(`dishSaveId`) REFERENCES `dish_saves`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                FOREIGN KEY(`companionId`) REFERENCES `companions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_dish_split_assignments_companionId` ON `dish_split_assignments` (`companionId`)")
    }
}

@Database(
    entities = [
        Profile::class,
        Food::class,
        Entry::class,
        CaptureSubmission::class,
        StampEntity::class,
        PlaceEntity::class,
        MomentEntity::class,
        DishSaveEntity::class,
        CompanionEntity::class,
        MomentCompanionCrossRef::class,
        TagEntity::class,
        DishTagCrossRef::class,
        CollectionEntity::class,
        CollectionItemCrossRef::class,
        CravingWheelEntity::class,
        StudioDesignEntity::class,
        MomentBillEntity::class,
        DishSplitAssignmentEntity::class
    ],
    version = 4,
    exportSchema = true
)
abstract class NouriDatabase : RoomDatabase() {
    abstract fun dao(): NouriDao
    abstract fun diaryDao(): DiaryDao

    companion object {
        @Volatile
        private var instance: NouriDatabase? = null

        fun getInstance(context: android.content.Context): NouriDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NouriDatabase::class.java,
                    "nouri.db"
                ).addMigrations(migration1To2, migration2To3, migration3To4)
                    .build()
                    .also { instance = it }
            }
    }
}

data class AppState(val loading: Boolean = true, val profile: Profile? = null,
    val foods: List<Food> = emptyList(), val entries: List<Entry> = emptyList(), val failure: String? = null)

@OptIn(ExperimentalCoroutinesApi::class)
class NouriViewModel(application: Application) : AndroidViewModel(application) {
    private val mutations = Mutex()
    private val revision = AtomicLong(0)
    private val clearingDraft = AtomicBoolean(false)
    val restoring = MutableStateFlow(false)
    val captureDraft = MutableStateFlow<CaptureDraft?>(null)
    val draftLoading = MutableStateFlow(true)
    val draftError = MutableStateFlow<String?>(null)
    private data class DraftWrite(val draft: CaptureDraft?, val done: CompletableDeferred<Unit>? = null)
    private val draftWrites = Channel<DraftWrite>(Channel.UNLIMITED)
    init {
        viewModelScope.launch(Dispatchers.IO) {
            val store = CaptureDraftStore(application)
            var persisted: CaptureDraft? = null
            val photoDirectory = application.filesDir.resolve("draft_photos")
            val photoAuthority = "${application.packageName}.photos"
            try {
                persisted = store.read()
                captureDraft.value = persisted
            }
            catch (_: Exception) { draftError.value = "Your saved draft could not be read. Discard it to start again; your journal is unchanged." }
            finally { draftLoading.value = false }
            if (draftError.value == null) try { cleanupDraftPhotos(photoDirectory, null, persisted, photoAuthority) }
            catch (_: Exception) { draftError.value = "Your draft is available, but unused private photo cleanup failed. Retry discard or Delete all local data to finish cleanup." }
            for (request in draftWrites) {
                try {
                    if (request.draft == null) store.clear() else store.write(request.draft)
                    val previous = persisted
                    persisted = request.draft
                    draftError.value = null
                    try { cleanupDraftPhotos(photoDirectory, previous, persisted, photoAuthority) }
                    catch (_: Exception) { draftError.value = "Draft saved, but some unused private photos could not be removed. Retry discard or Delete all local data to finish cleanup." }
                    request.done?.complete(Unit)
                } catch (e: Exception) {
                    draftError.value = "Draft could not be saved. Keep this form open and free some storage before leaving."
                    request.done?.completeExceptionally(e)
                }
            }
        }
    }
    fun updateDraft(draft: CaptureDraft) {
        if (restoring.value || clearingDraft.get() || draftLoading.value) return
        val updated = draft.copy(updatedAt = System.currentTimeMillis())
        captureDraft.value = updated
        draftWrites.trySend(DraftWrite(updated))
    }
    fun beginDraft(date: LocalDate, mode: String) { updateDraft(CaptureDraft(date = date.toString(), mode = mode)) }
    private suspend fun clearDraft(expectedId: String? = null) {
        if (expectedId != null && captureDraft.value?.id != expectedId) return
        check(clearingDraft.compareAndSet(false, true)) { "Draft cleanup is already running." }
        try {
            val done = CompletableDeferred<Unit>()
            draftWrites.send(DraftWrite(null, done))
            done.await()
            captureDraft.value = null
            // Only app-private draft images are removed; gallery originals stay untouched.
            withContext(Dispatchers.IO) {
                getApplication<Application>().filesDir.resolve("draft_photos").listFiles()?.forEach {
                    check(!it.exists() || it.delete()) { "A private draft photo could not be removed." }
                }
            }
        } finally { clearingDraft.set(false) }
    }
    fun discardDraft(preserveReply: Boolean = false, onDone: () -> Unit = {}) = write {
        clearDraft()
        if (!preserveReply) getApplication<Application>().getSharedPreferences("chat_draft", 0).edit { remove("reply") }
        onDone()
    }
    val mediaVault = MediaVault(application)
    private val database = NouriDatabase.getInstance(application)
    private val dao = database.dao()
    internal val diaryDao = database.diaryDao()
    private val reload = MutableStateFlow(0)
    val state = reload.flatMapLatest {
        combine(dao.profile(), dao.foods(), dao.entries()) { p, f, e -> AppState(false, p, f, e) }
            .catch { emit(AppState(loading = false, failure = "Unable to open your journal. Please retry.")) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppState())
    val moments = reload.flatMapLatest { diaryDao.momentsFull().catch { emit(emptyList()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val places = reload.flatMapLatest { diaryDao.places().catch { emit(emptyList()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val wishlistPlaces = reload.flatMapLatest { diaryDao.wishlistPlaces().catch { emit(emptyList()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val stamps = reload.flatMapLatest { diaryDao.stamps().catch { emit(emptyList()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val companions = reload.flatMapLatest { diaryDao.companions().catch { emit(emptyList()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val collections = reload.flatMapLatest { diaryDao.collectionsWithDishes().catch { emit(emptyList()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val cravingWheels = reload.flatMapLatest { diaryDao.cravingWheels().catch { emit(emptyList()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val studioDesigns = reload.flatMapLatest { diaryDao.studioDesigns().catch { emit(emptyList()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val tags = reload.flatMapLatest { diaryDao.tags().catch { emit(emptyList()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val dishNames = reload.flatMapLatest { diaryDao.distinctDishNames().catch { emit(emptyList()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    fun retry() { reload.value += 1 }
    suspend fun exportJournal(): String = encodeBackup(dao.snapshot())
    suspend fun exportCsv(): String = journalCsv(dao.backupEntries())
    suspend fun exportDiningDiaryCsv(): String = ZipBackupEngine.diningDiaryCsv(diaryDao.snapshotDiary())
    suspend fun exportZipV3(
        outputStream: java.io.OutputStream,
        passphrase: String? = SecureKeyVault.loadBackupPassphrase(getApplication())
    ): Int = withContext(Dispatchers.IO) {
        val journal = dao.snapshot()
        val diary = diaryDao.snapshotDiary()
        val mediaRoot = java.io.File(getApplication<Application>().filesDir, "media")
        ZipBackupEngine.writeZipV3(outputStream, journal, diary, mediaRoot, passphrase)
    }
    // Restoring the first profile removes onboarding from composition. Keep the committed
    // operation and its cleanup alive in the ViewModel instead of the outgoing screen scope.
    suspend fun restoreJournal(backup: JournalBackup) = viewModelScope.async {
        check(restoring.compareAndSet(false, true)) { "A restore is already running." }
        revision.incrementAndGet()
        try {
            mutations.withLock {
                dao.restore(backup)
                try {
                    clearDraft()
                    getApplication<Application>().getSharedPreferences("chat_draft", 0).edit { clear() }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { draftError.value = "Journal restored, but old draft cleanup failed. Discard the saved draft before starting another capture." }
            }
        } finally { restoring.value = false }
    }.await()
    suspend fun restoreFullBackupV3(backup: FullBackupV3) = viewModelScope.async {
        check(restoring.compareAndSet(false, true)) { "A restore is already running." }
        revision.incrementAndGet()
        try {
            mutations.withLock {
                dao.restore(backup.journal)
                if (backup.journal.formatVersion >= 3 || backup.isZipArchive) {
                    diaryDao.restoreDiarySnapshot(backup.diary)
                    if (backup.mediaFiles.isNotEmpty()) {
                        withContext(Dispatchers.IO) {
                            val mediaRoot = java.io.File(getApplication<Application>().filesDir, "media")
                            ZipBackupEngine.restoreMediaFiles(mediaRoot, backup.mediaFiles)
                        }
                    }
                }
                try {
                    clearDraft()
                    getApplication<Application>().getSharedPreferences("chat_draft", 0).edit { clear() }
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { draftError.value = "Journal restored, but old draft cleanup failed. Discard the saved draft before starting another capture." }
            }
        } finally { restoring.value = false }
    }.await()
    var error = MutableStateFlow<String?>(null)
        private set
    private fun write(action: suspend () -> Unit): kotlinx.coroutines.Job {
        val expectedRevision = revision.get()
        return viewModelScope.launch {
            try {
                mutations.withLock {
                    check(!restoring.value && revision.get() == expectedRevision) { "Journal changed during this operation." }
                    action()
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { error.value = "Could not save your change. Please try again." }
        }
    }
    fun saveProfile(profile: Profile) = write { dao.saveProfile(profile) }
    fun saveProfileConfirmed(profile: Profile, onSaved: () -> Unit) = write { dao.saveProfile(profile); onSaved() }
    fun saveEntry(entry: Entry) = write { dao.saveEntry(entry) }
    fun saveEntryConfirmed(entry: Entry, onSaved: () -> Unit) = write { dao.saveEntry(entry); onSaved() }
    fun logEntry(entry: Entry, submissionId: String, onSaved: () -> Unit) = write {
        dao.saveCapture(submissionId, listOf(entry))
        onSaved()
    }
    fun copyMeal(entries: List<Entry>, submissionId: String, onSaved: () -> Unit) = write {
        require(entries.isNotEmpty())
        dao.saveCapture(submissionId, entries)
        onSaved()
    }
    fun saveReviewedEntries(entries: List<Entry>, onSaved: () -> Unit) = write {
        dao.saveEntries(entries)
        onSaved()
    }
    fun saveCapture(draft: CaptureDraft, onSaved: () -> Unit) = write {
        val entries = requireNotNull(draft.entries())
        dao.saveCapture(draft.id, entries)
        // A receipt prevents duplicate logging even if cleanup is interrupted after commit.
        try { clearDraft(expectedId = draft.id) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { draftError.value = "Meal saved, but draft cleanup failed. Retrying this draft will not log it again." }
        getApplication<Application>().getSharedPreferences("chat_draft", 0).edit { remove("reply") }
        onSaved()
    }
    fun deleteEntry(entry: Entry) = write { dao.deleteEntry(entry) }
    internal fun deleteEntryWithUndo(entry: Entry, onDeleted: (DeletedEntryUndo) -> Unit) = write {
        dao.deleteEntry(entry)
        onDeleted(DeletedEntryUndo(entry, revision.get()))
    }
    internal fun undoDeletion(ticket: DeletedEntryUndo, onRestored: () -> Unit) = write {
        check(!ticket.consumed && ticket.revision == revision.get()) { "This deletion can no longer be undone." }
        check(dao.restoreDeletedEntry(ticket.entry) != -1L) { "The original row ID is already in use." }
        ticket.consumed = true
        onRestored()
    }
    fun addFood(food: Food) = write { dao.saveLibraryFood(food) }
    fun addFoodConfirmed(food: Food, onSaved: () -> Unit) = write { dao.saveLibraryFood(food); onSaved() }
    fun updateFood(food: Food) = write { dao.updateFood(food) }
    fun updateFoodConfirmed(food: Food, onSaved: () -> Unit) = write { dao.updateFood(food); onSaved() }
    fun deleteFood(food: Food) = write { dao.deleteFood(food) }
    fun deleteFoodConfirmed(food: Food, onDeleted: () -> Unit) = write { dao.deleteFood(food); onDeleted() }
    fun saveToLibrary(entry: Entry, onSaved: (Boolean) -> Unit) = write {
        val food = entry.libraryFood()
        val added = dao.saveLibraryFood(food)
        onSaved(added)
    }
    fun repeatEntry(entry: Entry, date: LocalDate, onSaved: () -> Unit) = write {
        dao.saveEntry(entry.repeatedOn(date))
        onSaved()
    }
    fun saveMomentWithDishes(
        moment: MomentEntity,
        dishes: List<DishSaveEntity>,
        companionIds: List<Long> = emptyList(),
        tagsByDishIndex: Map<Int, List<String>> = emptyMap(),
        onSaved: (Long) -> Unit = {}
    ) = write {
        val id = diaryDao.saveMomentWithDishes(moment, dishes, companionIds, tagsByDishIndex)
        onSaved(id)
    }
    fun updateDishSave(dish: DishSaveEntity, rawTags: List<String>? = null, onSaved: () -> Unit = {}) = write {
        diaryDao.updateDish(dish)
        if (rawTags != null) diaryDao.replaceDishTags(dish.id, rawTags)
        onSaved()
    }
    fun deleteDishSave(dish: DishSaveEntity, onDeleted: () -> Unit = {}) = write {
        diaryDao.deleteDish(dish)
        val referenced = diaryDao.allReferencedMediaPaths()
        withContext(Dispatchers.IO) { mediaVault.pruneOrphans(referenced) }
        onDeleted()
    }
    fun updateMoment(moment: MomentEntity, companionIds: List<Long>? = null, onSaved: () -> Unit = {}) = write {
        diaryDao.updateMoment(moment)
        if (companionIds != null) diaryDao.replaceMomentCompanions(moment.id, companionIds)
        onSaved()
    }
    fun deleteMoment(moment: MomentEntity, onDeleted: () -> Unit = {}) = write {
        diaryDao.deleteMoment(moment)
        val referenced = diaryDao.allReferencedMediaPaths()
        withContext(Dispatchers.IO) { mediaVault.pruneOrphans(referenced) }
        onDeleted()
    }
    fun pruneUnusedMedia(onDone: (Int) -> Unit = {}) = write {
        val referenced = diaryDao.allReferencedMediaPaths()
        val removed = withContext(Dispatchers.IO) { mediaVault.pruneOrphans(referenced) }
        BitmapMemoryPool.clear()
        onDone(removed)
    }
    fun assignPlaceToMoment(moment: MomentEntity, placeId: Long?, newPlaceName: String? = null, onDone: () -> Unit = {}) = write {
        val resolvedId = when {
            placeId != null -> {
                val place = diaryDao.placeById(placeId)
                if (place != null && place.status == PlaceStatus.WANT_TO_TRY) {
                    diaryDao.promoteWishlistPlace(placeId, place.defaultStampId)
                }
                placeId
            }
            !newPlaceName.isNullOrBlank() -> diaryDao.insertPlace(PlaceEntity(name = newPlaceName.trim()))
            else -> null
        }
        val stampId = resolvedId?.let { diaryDao.placeById(it)?.defaultStampId } ?: moment.stampId
        diaryDao.updateMoment(moment.copy(placeId = resolvedId, stampId = stampId))
        onDone()
    }
    fun savePlace(place: PlaceEntity, onSaved: (Long) -> Unit = {}) = write {
        val id = diaryDao.insertPlace(place)
        onSaved(id)
    }
    fun promoteWishlistPlace(placeId: Long, stampId: Long? = null, onDone: () -> Unit = {}) = write {
        diaryDao.promoteWishlistPlace(placeId, stampId)
        onDone()
    }
    fun saveStamp(stamp: StampEntity, onSaved: (Long) -> Unit = {}) = write {
        val id = if (stamp.id == 0L) diaryDao.insertStamp(stamp) else {
            diaryDao.updateStamp(stamp)
            stamp.id
        }
        onSaved(id)
    }
    fun deleteStamp(stamp: StampEntity, onDeleted: () -> Unit = {}) = write {
        diaryDao.deleteStamp(stamp)
        onDeleted()
    }
    fun bulkAssignStamp(momentIds: List<Long>, stampId: Long?, placeIdToSetDefault: Long? = null, onDone: () -> Unit = {}) = write {
        if (momentIds.isNotEmpty()) {
            diaryDao.bulkAssignStamp(momentIds, stampId)
        }
        if (placeIdToSetDefault != null && stampId != null) {
            diaryDao.placeById(placeIdToSetDefault)?.let { place ->
                if (place.defaultStampId == null) {
                    diaryDao.updatePlace(place.copy(defaultStampId = stampId))
                }
            }
        }
        onDone()
    }
    fun saveCompanion(companion: CompanionEntity, onSaved: (Long) -> Unit = {}) = write {
        val id = diaryDao.insertCompanion(companion)
        onSaved(id)
    }
    fun deleteCompanion(companion: CompanionEntity, onDeleted: () -> Unit = {}) = write {
        diaryDao.deleteCompanion(companion)
        onDeleted()
    }
    fun saveCollection(collection: CollectionEntity, onSaved: (Long) -> Unit = {}) = write {
        val id = if (collection.id == 0L) diaryDao.insertCollection(collection) else {
            diaryDao.updateCollection(collection)
            collection.id
        }
        onSaved(id)
    }
    fun deleteCollection(collection: CollectionEntity, onDeleted: () -> Unit = {}) = write {
        diaryDao.deleteCollection(collection)
        onDeleted()
    }
    fun toggleCollectionItem(collectionId: Long, dishSaveId: Long, add: Boolean) = write {
        val ref = CollectionItemCrossRef(collectionId, dishSaveId)
        if (add) diaryDao.insertCollectionItem(ref) else diaryDao.deleteCollectionItem(ref)
    }
    fun saveCravingWheel(wheel: CravingWheelEntity, onSaved: (Long) -> Unit = {}) = write {
        val id = if (wheel.id == 0L) diaryDao.insertCravingWheel(wheel) else {
            diaryDao.updateCravingWheel(wheel)
            wheel.id
        }
        onSaved(id)
    }
    fun deleteCravingWheel(wheel: CravingWheelEntity, onDeleted: () -> Unit = {}) = write {
        diaryDao.deleteCravingWheel(wheel)
        onDeleted()
    }
    fun saveStudioDesign(design: StudioDesignEntity, onSaved: (Long) -> Unit = {}) = write {
        val id = diaryDao.insertStudioDesign(design)
        onSaved(id)
    }
    fun deleteStudioDesign(design: StudioDesignEntity, onDeleted: () -> Unit = {}) = write {
        diaryDao.deleteStudioDesign(design)
        onDeleted()
    }
    fun applyReadTableResults(
        moment: MomentFull,
        results: List<DishReadResult>,
        trackCalories: Boolean,
        onDone: () -> Unit = {}
    ) = write {
        val byId = results.associateBy { it.dishId }
        moment.dishes.forEach { df ->
            val r = byId[df.dish.id] ?: return@forEach
            val updated = AiKitchenEngine.applyReadResult(df.dish, r, trackCalories)
            diaryDao.updateDish(updated)
            val mergedTags = AiKitchenEngine.mergeSuggestedTags(df.tags.map { it.name }, r.tags)
            if (mergedTags.isNotEmpty()) {
                diaryDao.replaceDishTags(df.dish.id, mergedTags)
            }
        }
        onDone()
    }
    fun updatePlaceHereAgainSummary(placeId: Long, summary: String, onDone: () -> Unit = {}) = write {
        diaryDao.placeById(placeId)?.let { place ->
            diaryDao.updatePlace(place.copy(hereAgainSummary = summary.trim()))
        }
        onDone()
    }
    fun saveSplitBill(bill: MomentBillEntity, assignments: List<DishSplitAssignmentEntity>, onSaved: () -> Unit = {}) = write {
        diaryDao.saveSplitBill(bill, assignments)
        onSaved()
    }
    fun applyReceiptPrices(
        moment: MomentEntity,
        currencyCode: String,
        dishUpdates: List<DishSaveEntity>,
        newDishes: List<DishSaveEntity>,
        bill: MomentBillEntity?,
        onSaved: () -> Unit = {}
    ) = write {
        val cleanCurrency = currencyCode.trim().uppercase()
        if (cleanCurrency.isNotEmpty() && moment.currencyCode != cleanCurrency) {
            diaryDao.updateMoment(moment.copy(currencyCode = cleanCurrency))
        }
        dishUpdates.forEach { diaryDao.updateDish(it) }
        if (newDishes.isNotEmpty()) {
            diaryDao.insertDishes(newDishes.map { it.copy(momentId = moment.id) })
        }
        if (bill != null) {
            diaryDao.upsertMomentBill(bill.copy(momentId = moment.id, currencyCode = cleanCurrency))
        }
        onSaved()
    }
    fun commitTableCapture(
        tableBitmap: android.graphics.Bitmap?,
        cutouts: List<DetectedCutout>,
        meta: PhotoMeta,
        existingPlaceId: Long?,
        newPlaceName: String?,
        mergeIntoMomentId: Long?,
        landingAnimation: String,
        isHomeCooked: Boolean,
        note: String = "",
        onCommitted: (Long) -> Unit
    ) = write {
        val activeCutouts = cutouts.filter { it.included }
        require(activeCutouts.isNotEmpty()) { "Include at least one dish save." }

        val (tablePath, dishMedia) = withContext(Dispatchers.IO) {
            val savedTable = tableBitmap?.let { bmp ->
                mediaVault.saveBitmap(MediaBucket.TABLES, bmp, lossless = false, quality = 84)
            }
            val savedDishes = activeCutouts.map { c ->
                val cutoutPath = mediaVault.saveBitmap(MediaBucket.CUTOUTS, c.bitmap, lossless = true)
                val thumbPath = mediaVault.saveBitmap(MediaBucket.THUMBS, c.thumbnail, lossless = true)
                c to (cutoutPath to thumbPath)
            }
            savedTable to savedDishes
        }

        val resolvedPlaceId = when {
            existingPlaceId != null -> {
                val place = diaryDao.placeById(existingPlaceId)
                if (place != null && place.status == PlaceStatus.WANT_TO_TRY) {
                    diaryDao.promoteWishlistPlace(existingPlaceId, place.defaultStampId)
                }
                existingPlaceId
            }
            !newPlaceName.isNullOrBlank() -> {
                diaryDao.insertPlace(
                    PlaceEntity(
                        name = newPlaceName.trim(),
                        latitude = meta.latitude,
                        longitude = meta.longitude,
                        status = PlaceStatus.VISITED
                    )
                )
            }
            else -> null
        }

        val resolvedStampId = resolvedPlaceId?.let { diaryDao.placeById(it)?.defaultStampId }

        val targetMomentId = if (mergeIntoMomentId != null) {
            val existing = diaryDao.momentFullById(mergeIntoMomentId)?.moment
            if (existing != null) {
                val updated = existing.copy(
                    placeId = existing.placeId ?: resolvedPlaceId,
                    stampId = existing.stampId ?: resolvedStampId,
                    tablePhotoPath = existing.tablePhotoPath ?: tablePath,
                    note = if (note.isNotBlank() && existing.note.isBlank()) note.trim() else existing.note,
                    landingAnimation = landingAnimation
                )
                diaryDao.updateMoment(updated)
                existing.id
            } else {
                diaryDao.insertMoment(
                    MomentEntity(
                        placeId = resolvedPlaceId,
                        stampId = resolvedStampId,
                        capturedAt = meta.capturedAtMs,
                        date = meta.date,
                        mealType = meta.mealType,
                        tablePhotoPath = tablePath,
                        note = note.trim(),
                        landingAnimation = landingAnimation,
                        isHomeCooked = isHomeCooked
                    )
                )
            }
        } else {
            diaryDao.insertMoment(
                MomentEntity(
                    placeId = resolvedPlaceId,
                    stampId = resolvedStampId,
                    capturedAt = meta.capturedAtMs,
                    date = meta.date,
                    mealType = meta.mealType,
                    tablePhotoPath = tablePath,
                    note = note.trim(),
                    landingAnimation = landingAnimation,
                    isHomeCooked = isHomeCooked
                )
            )
        }

        val entities = dishMedia.map { (cutout, paths) ->
            DishSaveEntity(
                momentId = targetMomentId,
                cutoutPath = paths.first,
                thumbnailPath = paths.second,
                category = cutout.category,
                name = cutout.name.trim(),
                tableX = cutout.box.centerX.coerceIn(0.05f, 0.95f),
                tableY = cutout.box.centerY.coerceIn(0.05f, 0.95f),
                tableScale = cutout.box.width.coerceIn(0.45f, 1.35f)
            )
        }
        diaryDao.insertDishes(entities)
        onCommitted(targetMomentId)
    }
    fun pruneOrphanMedia() = viewModelScope.launch(Dispatchers.IO) {
        runCatching {
            val referenced = diaryDao.allReferencedMediaPaths()
            mediaVault.pruneOrphans(referenced)
        }
    }
    fun erase() = write {
        diaryDao.clearAllDiaryData()
        dao.erase()
        revision.incrementAndGet() // Old undo actions must never repopulate a deleted journal.
        getApplication<Application>().getSharedPreferences("capture_settings", 0).edit { clear() }
        getApplication<Application>().getSharedPreferences("chat_draft", 0).edit { clear() }
        getApplication<Application>().getSharedPreferences("energy_settings", 0).edit { clear() }
        getApplication<Application>().getSharedPreferences("backup_status", 0).edit { clear() }
        getApplication<Application>().getSharedPreferences("diary_prefs", 0).edit { clear() }
        try {
            clearDraft()
            withContext(Dispatchers.IO) {
                check(mediaVault.eraseAll()) { "Private diary media could not be removed." }
                getApplication<Application>().cacheDir.resolve("meal_photos").listFiles()?.forEach {
                    check(!it.exists() || it.delete())
                }
                // Backups, Drive grant, BYOK keys, widget snapshot, map tiles (audit H-1).
                check(PrivateDataWiper.wipeAuxiliaryData(getApplication())) { "Some auxiliary private data could not be removed." }
            }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { error.value = "Your journal was deleted, but some private photo/draft cleanup failed. Retry Delete all local data to finish cleanup." }
    }
    override fun onCleared() {
        super.onCleared()
    }
}

fun validNumber(value: String, min: Double, max: Double): Boolean =
    value.toDoubleOrNull()?.let { it.isFinite() && it in min..max } == true

fun Food.entry(date: LocalDate, servings: Double, meal: String) = Entry(
    date = date.toString(), name = name, serving = serving, calories = calories,
    protein = protein, carbs = carbs, fat = fat, servings = servings, meal = meal, source = source, basisQuantity = basisQuantity, basisUnit = basisUnit
)
fun List<Entry>.calories() = sumOf { it.calories * it.servings }.roundToInt()

// Keep the original per-serving values: the library's serving count is chosen at logging time.
fun Entry.libraryFood() = Food(name = name, serving = serving, calories = calories,
    protein = protein, carbs = carbs, fat = fat, source = source, basisQuantity = basisQuantity, basisUnit = basisUnit)

fun Entry.repeatedOn(date: LocalDate) = copy(id = 0, date = date.toString())
