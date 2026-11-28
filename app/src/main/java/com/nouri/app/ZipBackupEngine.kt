package com.nouri.app

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.room.Room
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Complete Room v4 visual food memory snapshot included in open ZIP Backup v3. */
data class DiarySnapshot(
    val stamps: List<StampEntity> = emptyList(),
    val places: List<PlaceEntity> = emptyList(),
    val moments: List<MomentEntity> = emptyList(),
    val dishes: List<DishSaveEntity> = emptyList(),
    val companions: List<CompanionEntity> = emptyList(),
    val momentCompanions: List<MomentCompanionCrossRef> = emptyList(),
    val tags: List<TagEntity> = emptyList(),
    val dishTags: List<DishTagCrossRef> = emptyList(),
    val collections: List<CollectionEntity> = emptyList(),
    val collectionItems: List<CollectionItemCrossRef> = emptyList(),
    val cravingWheels: List<CravingWheelEntity> = emptyList(),
    val studioDesigns: List<StudioDesignEntity> = emptyList(),
    val momentBills: List<MomentBillEntity> = emptyList(),
    val splitAssignments: List<DishSplitAssignmentEntity> = emptyList()
) {
    fun referencedMediaPaths(): Set<String> = buildSet {
        moments.mapNotNullTo(this) { it.tablePhotoPath }
        dishes.mapNotNullTo(this) { it.cutoutPath }
        dishes.mapNotNullTo(this) { it.thumbnailPath }
        stamps.mapNotNullTo(this) { it.artworkPath }
        studioDesigns.mapNotNullTo(this) { it.previewPath }
        companions.mapNotNullTo(this) { it.avatarPath }
    }.filter { it.isNotBlank() }.toSet()
}

data class FullBackupV3(
    val journal: JournalBackup,
    val diary: DiarySnapshot = DiarySnapshot(),
    val mediaFiles: Map<String, ByteArray> = emptyMap(),
    val isZipArchive: Boolean = false
)

enum class StorageTargetKind {
    GOOGLE_DRIVE,
    LOCAL_DEVICE,
    OTHER_CLOUD
}

/**
 * Classifies an Android SAF document URI so Nouri can clearly warn the user
 * if they picked a local device folder instead of Google Drive (zero Google Sign-In required).
 */
object DriveUriInspector {
    fun classifyAuthority(authority: String?): StorageTargetKind {
        val auth = authority?.lowercase().orEmpty()
        return when {
            auth.contains("com.google.android.apps.docs") || auth.contains("gdrive") -> StorageTargetKind.GOOGLE_DRIVE
            auth.contains("externalstorage") ||
                auth.contains("providers.downloads") ||
                auth.contains("providers.media") ||
                auth.isBlank() -> StorageTargetKind.LOCAL_DEVICE
            else -> StorageTargetKind.OTHER_CLOUD
        }
    }

    fun classifyUri(uri: Uri?): StorageTargetKind = classifyAuthority(uri?.authority)
}

/**
 * Phase 9: Open, Human-Readable ZIP Backup v3 Engine (JSON + WebP Media + CSV Analytics)
 * with 100% backward compatibility for v1/v2 JSON backups.
 */
object ZipBackupEngine {
    private const val MAX_ZIP_UNCOMPRESSED_BYTES = 200L * 1024L * 1024L // 200 MB safety ceiling
    private const val MAX_ZIP_SINGLE_ENTRY_BYTES = 25L * 1024L * 1024L // 25 MB per-entry safety ceiling
    private const val MAX_ZIP_ENTRY_COUNT = 5000

    /** Encodes a v3 JSON payload containing both legacy nutrition records and full Room v4 visual diary data. */
    fun encodeV3Json(journal: JournalBackup, diary: DiarySnapshot): String {
        val v2 = JSONObject(encodeBackup(journal))
        v2.put("version", 3)
        v2.put("included", JSONArray(listOf("profile", "foods", "entries", "diary", "media", "csv")))
        val counts = v2.getJSONObject("counts")
        counts.put("moments", diary.moments.size)
        counts.put("dishes", diary.dishes.size)
        counts.put("places", diary.places.size)
        counts.put("stamps", diary.stamps.size)
        counts.put("companions", diary.companions.size)
        counts.put("collections", diary.collections.size)

        val d = JSONObject()
        d.put("stamps", JSONArray().apply {
            diary.stamps.forEach { s ->
                put(JSONObject().put("id", s.id).put("name", s.name)
                    .put("artworkPath", s.artworkPath ?: JSONObject.NULL)
                    .put("artworkType", s.artworkType).put("designStyle", s.designStyle)
                    .put("inkColor", s.inkColor).put("notes", s.notes).put("createdAt", s.createdAt))
            }
        })
        d.put("places", JSONArray().apply {
            diary.places.forEach { p ->
                put(JSONObject().put("id", p.id).put("name", p.name).put("city", p.city)
                    .put("address", p.address)
                    .put("latitude", p.latitude ?: JSONObject.NULL)
                    .put("longitude", p.longitude ?: JSONObject.NULL)
                    .put("defaultStampId", p.defaultStampId ?: JSONObject.NULL)
                    .put("status", p.status).put("mustOrderDish", p.mustOrderDish)
                    .put("wishlistNotes", p.wishlistNotes).put("notes", p.notes)
                    .put("hereAgainSummary", p.hereAgainSummary ?: JSONObject.NULL)
                    .put("createdAt", p.createdAt))
            }
        })
        d.put("moments", JSONArray().apply {
            diary.moments.forEach { m ->
                put(JSONObject().put("id", m.id)
                    .put("placeId", m.placeId ?: JSONObject.NULL)
                    .put("stampId", m.stampId ?: JSONObject.NULL)
                    .put("title", m.title).put("capturedAt", m.capturedAt).put("date", m.date)
                    .put("mealType", m.mealType)
                    .put("tablePhotoPath", m.tablePhotoPath ?: JSONObject.NULL)
                    .put("note", m.note).put("currencyCode", m.currencyCode)
                    .put("landingAnimation", m.landingAnimation).put("isHomeCooked", m.isHomeCooked))
            }
        })
        d.put("dishes", JSONArray().apply {
            diary.dishes.forEach { dish ->
                put(JSONObject().put("id", dish.id).put("momentId", dish.momentId)
                    .put("cutoutPath", dish.cutoutPath ?: JSONObject.NULL)
                    .put("thumbnailPath", dish.thumbnailPath ?: JSONObject.NULL)
                    .put("category", dish.category).put("name", dish.name)
                    .put("aiSuggestedName", dish.aiSuggestedName ?: JSONObject.NULL)
                    .put("cuisine", dish.cuisine).put("rating", dish.rating).put("notes", dish.notes)
                    .put("priceMinorUnits", dish.priceMinorUnits ?: JSONObject.NULL)
                    .put("currencyCode", dish.currencyCode ?: JSONObject.NULL)
                    .put("favorite", dish.favorite)
                    .put("tableX", dish.tableX.toDouble()).put("tableY", dish.tableY.toDouble())
                    .put("tableScale", dish.tableScale.toDouble()).put("tableRotation", dish.tableRotation.toDouble())
                    .put("outlineStyle", dish.outlineStyle)
                    .put("calories", dish.calories ?: JSONObject.NULL)
                    .put("protein", dish.protein ?: JSONObject.NULL)
                    .put("carbs", dish.carbs ?: JSONObject.NULL)
                    .put("fat", dish.fat ?: JSONObject.NULL)
                    .put("legacyEntryId", dish.legacyEntryId ?: JSONObject.NULL)
                    .put("createdAt", dish.createdAt))
            }
        })
        d.put("companions", JSONArray().apply {
            diary.companions.forEach { c ->
                put(JSONObject().put("id", c.id).put("name", c.name).put("initials", c.initials)
                    .put("avatarColor", c.avatarColor)
                    .put("avatarPath", c.avatarPath ?: JSONObject.NULL)
                    .put("notes", c.notes).put("createdAt", c.createdAt))
            }
        })
        d.put("momentCompanions", JSONArray().apply {
            diary.momentCompanions.forEach { mc ->
                put(JSONObject().put("momentId", mc.momentId).put("companionId", mc.companionId))
            }
        })
        d.put("tags", JSONArray().apply {
            diary.tags.forEach { t -> put(JSONObject().put("id", t.id).put("name", t.name)) }
        })
        d.put("dishTags", JSONArray().apply {
            diary.dishTags.forEach { dt -> put(JSONObject().put("dishSaveId", dt.dishSaveId).put("tagId", dt.tagId)) }
        })
        d.put("collections", JSONArray().apply {
            diary.collections.forEach { col ->
                put(JSONObject().put("id", col.id).put("name", col.name).put("type", col.type)
                    .put("smartPrompt", col.smartPrompt)
                    .put("smartRuleJson", col.smartRuleJson ?: JSONObject.NULL)
                    .put("autoJoin", col.autoJoin).put("jarColor", col.jarColor)
                    .put("sortOrder", col.sortOrder).put("createdAt", col.createdAt))
            }
        })
        d.put("collectionItems", JSONArray().apply {
            diary.collectionItems.forEach { ci ->
                put(JSONObject().put("collectionId", ci.collectionId).put("dishSaveId", ci.dishSaveId).put("addedAt", ci.addedAt))
            }
        })
        d.put("cravingWheels", JSONArray().apply {
            diary.cravingWheels.forEach { w ->
                put(JSONObject().put("id", w.id).put("name", w.name).put("dishIdsJson", w.dishIdsJson)
                    .put("sortOrder", w.sortOrder).put("createdAt", w.createdAt))
            }
        })
        d.put("studioDesigns", JSONArray().apply {
            diary.studioDesigns.forEach { sd ->
                put(JSONObject().put("id", sd.id)
                    .put("momentId", sd.momentId ?: JSONObject.NULL)
                    .put("title", sd.title).put("template", sd.template).put("aspectRatio", sd.aspectRatio)
                    .put("designJson", sd.designJson)
                    .put("previewPath", sd.previewPath ?: JSONObject.NULL)
                    .put("updatedAt", sd.updatedAt))
            }
        })
        d.put("momentBills", JSONArray().apply {
            diary.momentBills.forEach { b ->
                put(JSONObject().put("momentId", b.momentId).put("currencyCode", b.currencyCode)
                    .put("servicePercent", b.servicePercent).put("taxPercent", b.taxPercent)
                    .put("tipPercent", b.tipPercent).put("calculationOrder", b.calculationOrder)
                    .put("notes", b.notes))
            }
        })
        d.put("splitAssignments", JSONArray().apply {
            diary.splitAssignments.forEach { a ->
                put(JSONObject().put("dishSaveId", a.dishSaveId).put("companionId", a.companionId).put("weight", a.weight))
            }
        })

        v2.put("diary", d)
        return v2.toString(2)
    }

    /** Decodes v1, v2, or v3 JSON transparently (100% backward compatible with legacy JSON backups). */
    fun decodeAnyJson(text: String): FullBackupV3 {
        val root = JSONObject(text)
        require(root.opt("format") == "nouri-journal") { "This is not a Nouri journal backup." }
        val versionNum = (root.opt("version") as? Number)?.toDouble()
            ?: throw IllegalArgumentException("Unsupported backup version.")
        if (versionNum in listOf(1.0, 2.0)) {
            return FullBackupV3(journal = decodeBackup(text), diary = DiarySnapshot(), isZipArchive = false)
        }
        require(versionNum == 3.0) { "Unsupported backup version. Update Nouri or choose a version 1, 2, or 3 backup." }

        // Validate core profile/foods/entries by delegating to v2 validator on a shallow clone
        val v2Compat = JSONObject(text).apply { put("version", 2); remove("diary") }
        val baseJournal = decodeBackup(v2Compat.toString()).copy(formatVersion = 3)

        val d = root.optJSONObject("diary") ?: return FullBackupV3(journal = baseJournal, diary = DiarySnapshot())
        fun JSONObject.optStrOrNull(k: String): String? = if (!has(k) || isNull(k)) null else optString(k)
        fun JSONObject.optLongOrNull(k: String): Long? = if (!has(k) || isNull(k)) null else optLong(k)
        fun JSONObject.optIntOrNull(k: String): Int? = if (!has(k) || isNull(k)) null else optInt(k)
        fun JSONObject.optDoubleOrNull(k: String): Double? = if (!has(k) || isNull(k)) null else optDouble(k)
        fun arr(k: String) = d.optJSONArray(k) ?: JSONArray()

        val stamps = arr("stamps").let { a ->
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                StampEntity(
                    id = o.getLong("id"), name = o.getString("name"),
                    artworkPath = o.optStrOrNull("artworkPath"),
                    artworkType = o.optString("artworkType", StampArtworkType.MONOGRAM),
                    designStyle = o.optString("designStyle", StampDesignStyle.POSTMARK),
                    inkColor = o.optInt("inkColor", 0xFF1F4ED8.toInt()),
                    notes = o.optString("notes", ""),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis())
                )
            }
        }
        val places = arr("places").let { a ->
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                PlaceEntity(
                    id = o.getLong("id"), name = o.getString("name"),
                    city = o.optString("city", ""), address = o.optString("address", ""),
                    latitude = o.optDoubleOrNull("latitude"), longitude = o.optDoubleOrNull("longitude"),
                    defaultStampId = o.optLongOrNull("defaultStampId"),
                    status = o.optString("status", PlaceStatus.VISITED),
                    mustOrderDish = o.optString("mustOrderDish", ""),
                    wishlistNotes = o.optString("wishlistNotes", ""),
                    notes = o.optString("notes", ""),
                    hereAgainSummary = o.optStrOrNull("hereAgainSummary"),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis())
                )
            }
        }
        val moments = arr("moments").let { a ->
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                MomentEntity(
                    id = o.getLong("id"),
                    placeId = o.optLongOrNull("placeId"),
                    stampId = o.optLongOrNull("stampId"),
                    title = o.optString("title", ""),
                    capturedAt = o.optLong("capturedAt", System.currentTimeMillis()),
                    date = o.getString("date"),
                    mealType = o.optString("mealType", "Dinner"),
                    tablePhotoPath = o.optStrOrNull("tablePhotoPath"),
                    note = o.optString("note", ""),
                    currencyCode = o.optString("currencyCode", ""),
                    landingAnimation = o.optString("landingAnimation", LandingAnimation.CLASSIC_SNAP),
                    isHomeCooked = o.optBoolean("isHomeCooked", false)
                )
            }
        }
        val dishes = arr("dishes").let { a ->
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                DishSaveEntity(
                    id = o.getLong("id"), momentId = o.getLong("momentId"),
                    cutoutPath = o.optStrOrNull("cutoutPath"),
                    thumbnailPath = o.optStrOrNull("thumbnailPath"),
                    category = o.optString("category", DishCategory.OTHER),
                    name = o.optString("name", ""),
                    aiSuggestedName = o.optStrOrNull("aiSuggestedName"),
                    cuisine = o.optString("cuisine", ""),
                    rating = o.optInt("rating", 0),
                    notes = o.optString("notes", ""),
                    priceMinorUnits = o.optLongOrNull("priceMinorUnits"),
                    currencyCode = o.optStrOrNull("currencyCode"),
                    favorite = o.optBoolean("favorite", false),
                    tableX = o.optDouble("tableX", 0.5).toFloat(),
                    tableY = o.optDouble("tableY", 0.5).toFloat(),
                    tableScale = o.optDouble("tableScale", 1.0).toFloat(),
                    tableRotation = o.optDouble("tableRotation", 0.0).toFloat(),
                    outlineStyle = o.optString("outlineStyle", CutoutOutline.LIFT),
                    calories = o.optIntOrNull("calories"),
                    protein = o.optDoubleOrNull("protein"),
                    carbs = o.optDoubleOrNull("carbs"),
                    fat = o.optDoubleOrNull("fat"),
                    legacyEntryId = o.optLongOrNull("legacyEntryId"),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis())
                )
            }
        }
        val companions = arr("companions").let { a ->
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                CompanionEntity(
                    id = o.getLong("id"), name = o.getString("name"),
                    initials = o.optString("initials", "??"),
                    avatarColor = o.optInt("avatarColor", 0xFF1F4ED8.toInt()),
                    avatarPath = o.optStrOrNull("avatarPath"),
                    notes = o.optString("notes", ""),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis())
                )
            }
        }
        val momentCompanions = arr("momentCompanions").let { a ->
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                MomentCompanionCrossRef(o.getLong("momentId"), o.getLong("companionId"))
            }
        }
        val tags = arr("tags").let { a ->
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                TagEntity(o.getLong("id"), o.getString("name"))
            }
        }
        val dishTags = arr("dishTags").let { a ->
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                DishTagCrossRef(o.getLong("dishSaveId"), o.getLong("tagId"))
            }
        }
        val collections = arr("collections").let { a ->
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                CollectionEntity(
                    id = o.getLong("id"), name = o.getString("name"),
                    type = o.optString("type", CollectionType.MANUAL),
                    smartPrompt = o.optString("smartPrompt", ""),
                    smartRuleJson = o.optStrOrNull("smartRuleJson"),
                    autoJoin = o.optBoolean("autoJoin", true),
                    jarColor = o.optInt("jarColor", 0xFF1F4ED8.toInt()),
                    sortOrder = o.optInt("sortOrder", 0),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis())
                )
            }
        }
        val collectionItems = arr("collectionItems").let { a ->
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                CollectionItemCrossRef(o.getLong("collectionId"), o.getLong("dishSaveId"), o.optLong("addedAt", System.currentTimeMillis()))
            }
        }
        val cravingWheels = arr("cravingWheels").let { a ->
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                CravingWheelEntity(
                    id = o.getLong("id"), name = o.getString("name"),
                    dishIdsJson = o.optString("dishIdsJson", "[]"),
                    sortOrder = o.optInt("sortOrder", 0),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis())
                )
            }
        }
        val studioDesigns = arr("studioDesigns").let { a ->
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                StudioDesignEntity(
                    id = o.getLong("id"), momentId = o.optLongOrNull("momentId"),
                    title = o.optString("title", ""), template = o.optString("template", "DEFAULT"),
                    aspectRatio = o.optString("aspectRatio", "STORY"),
                    designJson = o.getString("designJson"),
                    previewPath = o.optStrOrNull("previewPath"),
                    updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
                )
            }
        }
        val momentBills = arr("momentBills").let { a ->
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                MomentBillEntity(
                    momentId = o.getLong("momentId"),
                    currencyCode = o.optString("currencyCode", ""),
                    servicePercent = o.optDouble("servicePercent", 0.0),
                    taxPercent = o.optDouble("taxPercent", 0.0),
                    tipPercent = o.optDouble("tipPercent", 0.0),
                    calculationOrder = o.optString("calculationOrder", BillCalculationOrder.SERVICE_THEN_TAX_THEN_TIP),
                    notes = o.optString("notes", "")
                )
            }
        }
        val splitAssignments = arr("splitAssignments").let { a ->
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                DishSplitAssignmentEntity(o.getLong("dishSaveId"), o.getLong("companionId"), o.optDouble("weight", 1.0))
            }
        }

        return FullBackupV3(
            journal = baseJournal,
            diary = DiarySnapshot(
                stamps = stamps, places = places, moments = moments, dishes = dishes,
                companions = companions, momentCompanions = momentCompanions,
                tags = tags, dishTags = dishTags, collections = collections,
                collectionItems = collectionItems, cravingWheels = cravingWheels,
                studioDesigns = studioDesigns, momentBills = momentBills,
                splitAssignments = splitAssignments
            ),
            isZipArchive = false
        )
    }

    /** Nouri Edge: Spreadsheet-safe CSV analytics of visual food moments & dining spend. */
    fun diningDiaryCsv(diary: DiarySnapshot): String {
        fun cell(value: String): String {
            val safe = if (value.trimStart().firstOrNull() in listOf('=', '+', '-', '@', '\t', '\r')) "'$value" else value
            return "\"${safe.replace("\"", "\"\"")}\""
        }
        val placesById = diary.places.associateBy { it.id }
        val stampsById = diary.stamps.associateBy { it.id }
        val momentsById = diary.moments.associateBy { it.id }
        val header = "date,meal_type,place,city,stamp,home_cooked,dish_name,category,cuisine,rating,favorite,price,currency,calories,notes"
        val rows = diary.dishes.mapNotNull { dish ->
            val m = momentsById[dish.momentId] ?: return@mapNotNull null
            val p = m.placeId?.let { placesById[it] }
            val s = m.stampId?.let { stampsById[it] }
            val cur = dish.currencyCode ?: m.currencyCode
            val priceStr = dish.priceMinorUnits?.let { String.format(java.util.Locale.US, "%.2f", it / 100.0) }.orEmpty()
            listOf(
                m.date, m.mealType, p?.name.orEmpty(), p?.city.orEmpty(), s?.name.orEmpty(),
                m.isHomeCooked.toString(), dish.name, dish.category, dish.cuisine,
                dish.rating.toString(), dish.favorite.toString(), priceStr, cur,
                dish.calories?.toString().orEmpty(), dish.notes
            ).joinToString(",", transform = ::cell)
        }
        return header + "\r\n" + rows.joinToString("\r\n")
    }

    /**
     * Writes an open, human-readable ZIP Backup v3 archive:
     * - `journal.json` (v3 JSON with profile, foods, entries, and full Room v4 diary)
     * - `analytics/meals.csv` & `analytics/dining_diary.csv`
     * - `media/<relativePath>` (all referenced WebP cutouts, tables, stamps, studio previews)
     *
     * When [passphrase] is non-blank, the entire ZIP archive is encrypted with AES-256-GCM
     * (`NOURENC1` header + 16-byte PBKDF2 salt + 12-byte IV + ciphertext).
     */
    fun writeZipV3(
        outputStream: OutputStream,
        journal: JournalBackup,
        diary: DiarySnapshot,
        mediaRootDir: File,
        passphrase: String? = null
    ): Int {
        val cleanPassphrase = passphrase?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanPassphrase != null) {
            val plainBuffer = ByteArrayOutputStream()
            val count = writePlainZipV3(plainBuffer, journal, diary, mediaRootDir)
            val encrypted = BackupCrypto.encrypt(plainBuffer.toByteArray(), cleanPassphrase)
            outputStream.write(encrypted)
            return count
        }
        return writePlainZipV3(outputStream, journal, diary, mediaRootDir)
    }

    private fun writePlainZipV3(
        outputStream: OutputStream,
        journal: JournalBackup,
        diary: DiarySnapshot,
        mediaRootDir: File
    ): Int {
        var mediaCount = 0
        ZipOutputStream(outputStream).use { zos ->
            fun putText(entryName: String, content: String) {
                zos.putNextEntry(ZipEntry(entryName))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            putText("journal.json", encodeV3Json(journal, diary))
            putText("analytics/meals.csv", journalCsv(journal.entries))
            putText("analytics/dining_diary.csv", diningDiaryCsv(diary))

            val canonicalRoot = mediaRootDir.canonicalFile
            diary.referencedMediaPaths().forEach { rel ->
                val clean = normalizeSafeRelativePath(rel) ?: return@forEach
                val file = File(canonicalRoot, clean)
                if (file.exists() && file.isFile && file.canonicalFile.path.startsWith(canonicalRoot.path + File.separator)) {
                    zos.putNextEntry(ZipEntry("media/$clean"))
                    file.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                    mediaCount++
                }
            }
        }
        return mediaCount
    }

    /**
     * Reads either a ZIP Backup v3 archive (plain or `NOURENC1` passphrase-encrypted) OR a legacy v1/v2/v3 plain JSON file transparently.
     * Enforces zip-slip protection and safe size limits.
     */
    fun readBackupStream(inputStream: InputStream, passphrase: String? = null): FullBackupV3 {
        val buffered = BufferedInputStream(inputStream)
        buffered.mark(16)
        val header = ByteArray(8)
        val read = buffered.read(header)
        buffered.reset()

        val isEncrypted = read == BackupCrypto.MAGIC.size &&
            BackupCrypto.MAGIC.indices.all { header[it] == BackupCrypto.MAGIC[it] }
        if (isEncrypted) {
            val encBytes = readBounded(buffered, MAX_ZIP_UNCOMPRESSED_BYTES.toInt())
            val plainBytes = BackupCrypto.decrypt(encBytes, passphrase.orEmpty())
            return readPlainBackupStream(plainBytes.inputStream())
        }
        return readPlainBackupStream(buffered)
    }

    private fun readPlainBackupStream(inputStream: InputStream): FullBackupV3 {
        val buffered = if (inputStream is BufferedInputStream) inputStream else BufferedInputStream(inputStream)
        buffered.mark(4)
        val header = ByteArray(4)
        val read = buffered.read(header)
        buffered.reset()

        val isZip = read >= 2 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()
        if (!isZip) {
            val bytes = readBounded(buffered, MAX_BACKUP_BYTES)
            return decodeAnyJson(bytes.toString(Charsets.UTF_8))
        }

        var journalJson: String? = null
        val mediaMap = LinkedHashMap<String, ByteArray>()
        var totalBytes = 0L
        var entryCount = 0

        ZipInputStream(buffered).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryCount++
                require(entryCount <= MAX_ZIP_ENTRY_COUNT) { "Backup archive has too many entries." }
                val name = entry.name
                if (!entry.isDirectory) {
                    val baos = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var entryBytes = 0L
                    while (true) {
                        val n = zis.read(buf)
                        if (n <= 0) break
                        entryBytes += n
                        totalBytes += n
                        require(entryBytes <= MAX_ZIP_SINGLE_ENTRY_BYTES) { "A single file in the backup archive exceeds the 25 MB safety limit." }
                        require(totalBytes <= MAX_ZIP_UNCOMPRESSED_BYTES) { "Backup archive exceeds the 200 MB safety limit." }
                        baos.write(buf, 0, n)
                    }
                    val data = baos.toByteArray()
                    when {
                        name == "journal.json" -> journalJson = data.toString(Charsets.UTF_8)
                        name.startsWith("media/") -> {
                            val rel = normalizeSafeRelativePath(name.removePrefix("media/"))
                                ?: throw IllegalArgumentException("Unsafe media path in backup archive.")
                            mediaMap[rel] = data
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val json = requireNotNull(journalJson) { "ZIP archive is missing journal.json." }
        return decodeAnyJson(json).copy(mediaFiles = mediaMap, isZipArchive = true)
    }

    /** Safely extracts restored WebP media files into the MediaVault root directory. */
    fun restoreMediaFiles(mediaRootDir: File, mediaFiles: Map<String, ByteArray>): Int {
        if (mediaFiles.isEmpty()) return 0
        val canonicalRoot = mediaRootDir.canonicalFile
        canonicalRoot.mkdirs()
        var written = 0
        mediaFiles.forEach { (rel, bytes) ->
            val safe = normalizeSafeRelativePath(rel) ?: return@forEach
            val dest = File(canonicalRoot, safe)
            val canonicalDest = dest.canonicalFile
            if (!canonicalDest.path.startsWith(canonicalRoot.path + File.separator)) return@forEach
            canonicalDest.parentFile?.mkdirs()
            canonicalDest.writeBytes(bytes)
            written++
        }
        return written
    }

    internal fun normalizeSafeRelativePath(raw: String): String? {
        val cleaned = raw.trim().replace('\\', '/')
        if (cleaned.isEmpty() || cleaned.startsWith("/") || cleaned.contains("..")) return null
        val segments = cleaned.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) return null
        return segments.joinToString("/")
    }
}

/**
 * WorkManager worker for Daily Automatic Local ZIP v3 Backup (+ automatic Google Drive SAF mirror when configured).
 */
class DailyBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefs = applicationContext.getSharedPreferences("backup_status", Context.MODE_PRIVATE)
        val db = NouriDatabase.getInstance(applicationContext)
        try {
            val journal = runCatching { db.dao().snapshot() }.getOrNull() ?: return@withContext Result.success()
            val diary = db.diaryDao().snapshotDiary()
            val mediaRoot = File(applicationContext.filesDir, "media")
            val backupDir = File(applicationContext.filesDir, "backups").apply { mkdirs() }
            val dailyFile = File(backupDir, "nouri-daily-${LocalDate.now()}.zip")
            val passphrase = SecureKeyVault.loadBackupPassphrase(applicationContext)

            dailyFile.outputStream().use { out ->
                ZipBackupEngine.writeZipV3(out, journal, diary, mediaRoot, passphrase)
            }
            // Rotate local backups — keep latest 3 days
            backupDir.listFiles { f -> f.name.startsWith("nouri-daily-") && f.name.endsWith(".zip") }
                ?.sortedByDescending { it.name }
                ?.drop(3)
                ?.forEach { it.delete() }

            val now = Instant.now().toString()
            prefs.edit { putString("last_auto_local_backup", now) }

            // If user picked a persistent Google Drive SAF URI, mirror automatically (zero sign-in!)
            val driveUriStr = prefs.getString("drive_backup_uri", null)
            if (!driveUriStr.isNullOrBlank()) {
                runCatching {
                    val uri = driveUriStr.toUri()
                    applicationContext.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        dailyFile.inputStream().use { it.copyTo(out) }
                    }
                    prefs.edit { putString("last_drive_sync", now) }
                }
            }
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

object DailyBackupScheduler {
    private const val WORK_NAME = "nouri_daily_local_zip_backup"

    fun setDailyBackupEnabled(context: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (enabled) {
            val req = PeriodicWorkRequestBuilder<DailyBackupWorker>(24, TimeUnit.HOURS).build()
            wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        } else {
            wm.cancelUniqueWork(WORK_NAME)
        }
        context.getSharedPreferences("backup_status", Context.MODE_PRIVATE).edit {
            putBoolean("daily_backup_enabled", enabled)
        }
    }

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences("backup_status", Context.MODE_PRIVATE)
            .getBoolean("daily_backup_enabled", false)
}
