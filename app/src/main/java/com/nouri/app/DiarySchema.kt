package com.nouri.app

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Junction
import androidx.room.PrimaryKey
import androidx.room.Relation

object DishCategory {
    const val FOOD = "FOOD"
    const val DRINK = "DRINK"
    const val OTHER = "OTHER"
    val all = listOf(FOOD, DRINK, OTHER)
}

object PlaceStatus {
    const val VISITED = "VISITED"
    const val WANT_TO_TRY = "WANT_TO_TRY"
    val all = listOf(VISITED, WANT_TO_TRY)
}

object StampArtworkType {
    const val MONOGRAM = "MONOGRAM"
    const val LOGO = "LOGO"
    const val STOREFRONT = "STOREFRONT"
    const val DISH_SAVE = "DISH_SAVE"
    val all = listOf(MONOGRAM, LOGO, STOREFRONT, DISH_SAVE)
}

object StampDesignStyle {
    const val POSTMARK = "POSTMARK"
    const val TICKET = "TICKET"
    const val SEAL = "SEAL"
    const val BADGE = "BADGE"
    val all = listOf(POSTMARK, TICKET, SEAL, BADGE)
}

object LandingAnimation {
    const val CLASSIC_SNAP = "CLASSIC_SNAP"
    const val LAZY_SUSAN = "LAZY_SUSAN"
    const val HOP_HOME = "HOP_HOME"
    const val TABLECLOTH_PULL = "TABLECLOTH_PULL"
    const val SHEET_PEEL = "SHEET_PEEL"
    const val PANCAKE_FLIP = "PANCAKE_FLIP"
    const val CONFETTI_POP = "CONFETTI_POP"
    const val SURPRISE_ME = "SURPRISE_ME"
    val all = listOf(
        CLASSIC_SNAP, LAZY_SUSAN, HOP_HOME, TABLECLOTH_PULL,
        SHEET_PEEL, PANCAKE_FLIP, CONFETTI_POP, SURPRISE_ME
    )
}

object CutoutOutline {
    const val NONE = "NONE"
    const val LIFT = "LIFT"
    const val POP = "POP"
    const val LINE = "LINE"
    const val DASH = "DASH"
    const val HOLO = "HOLO"
    const val GLITTER = "GLITTER"
    const val NEON = "NEON"
    const val SKETCH = "SKETCH"
    const val RETRO = "RETRO"
    const val HALFTONE = "HALFTONE"
    val all = listOf(NONE, LIFT, POP, LINE, DASH, HOLO, GLITTER, NEON, SKETCH, RETRO, HALFTONE)
}

object CollectionType {
    const val MANUAL = "MANUAL"
    const val SMART = "SMART"
    val all = listOf(MANUAL, SMART)
}

object BillCalculationOrder {
    const val SERVICE_THEN_TAX_THEN_TIP = "SERVICE_THEN_TAX_THEN_TIP"
    const val TAX_THEN_SERVICE_THEN_TIP = "TAX_THEN_SERVICE_THEN_TIP"
    const val PARALLEL_ON_SUBTOTAL = "PARALLEL_ON_SUBTOTAL"
    val all = listOf(SERVICE_THEN_TAX_THEN_TIP, TAX_THEN_SERVICE_THEN_TIP, PARALLEL_ON_SUBTOTAL)
}

/** Brand/restaurant/café/stall identity ("who fed you"), shared across branches. */
@Entity(
    tableName = "stamps",
    indices = [Index("name")]
)
data class StampEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(defaultValue = "NULL") val artworkPath: String? = null,
    @ColumnInfo(defaultValue = "'MONOGRAM'") val artworkType: String = StampArtworkType.MONOGRAM,
    @ColumnInfo(defaultValue = "'POSTMARK'") val designStyle: String = StampDesignStyle.POSTMARK,
    @ColumnInfo(defaultValue = "-14725416") val inkColor: Int = 0xFF1F4ED8.toInt(),
    @ColumnInfo(defaultValue = "''") val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

/** Physical venue/branch ("where you were"), also supporting Nouri's Want-to-Try wishlist pins. */
@Entity(
    tableName = "places",
    foreignKeys = [
        ForeignKey(
            entity = StampEntity::class,
            parentColumns = ["id"],
            childColumns = ["defaultStampId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("name"), Index("defaultStampId"), Index("status")]
)
data class PlaceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(defaultValue = "''") val city: String = "",
    @ColumnInfo(defaultValue = "''") val address: String = "",
    @ColumnInfo(defaultValue = "NULL") val latitude: Double? = null,
    @ColumnInfo(defaultValue = "NULL") val longitude: Double? = null,
    @ColumnInfo(defaultValue = "NULL") val defaultStampId: Long? = null,
    @ColumnInfo(defaultValue = "'VISITED'") val status: String = PlaceStatus.VISITED,
    @ColumnInfo(defaultValue = "''") val mustOrderDish: String = "",
    @ColumnInfo(defaultValue = "''") val wishlistNotes: String = "",
    @ColumnInfo(defaultValue = "''") val notes: String = "",
    @ColumnInfo(defaultValue = "NULL") val hereAgainSummary: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

/** A meal/table event grouping dishes snapped together at the same place & time window. */
@Entity(
    tableName = "moments",
    foreignKeys = [
        ForeignKey(
            entity = PlaceEntity::class,
            parentColumns = ["id"],
            childColumns = ["placeId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = StampEntity::class,
            parentColumns = ["id"],
            childColumns = ["stampId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("date"), Index("capturedAt"), Index("placeId"), Index("stampId")]
)
data class MomentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(defaultValue = "NULL") val placeId: Long? = null,
    @ColumnInfo(defaultValue = "NULL") val stampId: Long? = null,
    @ColumnInfo(defaultValue = "''") val title: String = "",
    val capturedAt: Long = System.currentTimeMillis(),
    val date: String,
    @ColumnInfo(defaultValue = "'Dinner'") val mealType: String = "Dinner",
    @ColumnInfo(defaultValue = "NULL") val tablePhotoPath: String? = null,
    @ColumnInfo(defaultValue = "''") val note: String = "",
    @ColumnInfo(defaultValue = "''") val currencyCode: String = "",
    @ColumnInfo(defaultValue = "'CLASSIC_SNAP'") val landingAnimation: String = LandingAnimation.CLASSIC_SNAP,
    @ColumnInfo(defaultValue = "0") val isHomeCooked: Boolean = false
)

/** An individual cut-out dish or drink save; every metadata field is optional. */
@Entity(
    tableName = "dish_saves",
    foreignKeys = [
        ForeignKey(
            entity = MomentEntity::class,
            parentColumns = ["id"],
            childColumns = ["momentId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Entry::class,
            parentColumns = ["id"],
            childColumns = ["legacyEntryId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index("momentId"),
        Index("name"),
        Index("category"),
        Index("favorite"),
        Index("legacyEntryId")
    ]
)
data class DishSaveEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val momentId: Long,
    @ColumnInfo(defaultValue = "NULL") val cutoutPath: String? = null,
    @ColumnInfo(defaultValue = "NULL") val thumbnailPath: String? = null,
    @ColumnInfo(defaultValue = "'OTHER'") val category: String = DishCategory.OTHER,
    @ColumnInfo(defaultValue = "''") val name: String = "",
    @ColumnInfo(defaultValue = "NULL") val aiSuggestedName: String? = null,
    @ColumnInfo(defaultValue = "''") val cuisine: String = "",
    @ColumnInfo(defaultValue = "0") val rating: Int = 0,
    @ColumnInfo(defaultValue = "''") val notes: String = "",
    @ColumnInfo(defaultValue = "NULL") val priceMinorUnits: Long? = null,
    @ColumnInfo(defaultValue = "NULL") val currencyCode: String? = null,
    @ColumnInfo(defaultValue = "0") val favorite: Boolean = false,
    @ColumnInfo(defaultValue = "0.5") val tableX: Float = 0.5f,
    @ColumnInfo(defaultValue = "0.5") val tableY: Float = 0.5f,
    @ColumnInfo(defaultValue = "1.0") val tableScale: Float = 1.0f,
    @ColumnInfo(defaultValue = "0.0") val tableRotation: Float = 0.0f,
    @ColumnInfo(defaultValue = "'LIFT'") val outlineStyle: String = CutoutOutline.LIFT,
    @ColumnInfo(defaultValue = "NULL") val calories: Int? = null,
    @ColumnInfo(defaultValue = "NULL") val protein: Double? = null,
    @ColumnInfo(defaultValue = "NULL") val carbs: Double? = null,
    @ColumnInfo(defaultValue = "NULL") val fat: Double? = null,
    @ColumnInfo(defaultValue = "NULL") val legacyEntryId: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

/** Someone who sits across the table from you. */
@Entity(
    tableName = "companions",
    indices = [Index("name")]
)
data class CompanionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val initials: String,
    @ColumnInfo(defaultValue = "-14725416") val avatarColor: Int = 0xFF1F4ED8.toInt(),
    @ColumnInfo(defaultValue = "NULL") val avatarPath: String? = null,
    @ColumnInfo(defaultValue = "''") val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "moment_companions",
    primaryKeys = ["momentId", "companionId"],
    foreignKeys = [
        ForeignKey(
            entity = MomentEntity::class,
            parentColumns = ["id"],
            childColumns = ["momentId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CompanionEntity::class,
            parentColumns = ["id"],
            childColumns = ["companionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("companionId")]
)
data class MomentCompanionCrossRef(
    val momentId: Long,
    val companionId: Long
)

@Entity(
    tableName = "tags",
    indices = [Index(value = ["name"], unique = true)]
)
data class TagEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String
)

@Entity(
    tableName = "dish_tags",
    primaryKeys = ["dishSaveId", "tagId"],
    foreignKeys = [
        ForeignKey(
            entity = DishSaveEntity::class,
            parentColumns = ["id"],
            childColumns = ["dishSaveId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TagEntity::class,
            parentColumns = ["id"],
            childColumns = ["tagId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("tagId")]
)
data class DishTagCrossRef(
    val dishSaveId: Long,
    val tagId: Long
)

/** Pantry Jar manual albums and sentence-driven Smart Collections. */
@Entity(
    tableName = "collections",
    indices = [Index("sortOrder")]
)
data class CollectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(defaultValue = "'MANUAL'") val type: String = CollectionType.MANUAL,
    @ColumnInfo(defaultValue = "''") val smartPrompt: String = "",
    @ColumnInfo(defaultValue = "NULL") val smartRuleJson: String? = null,
    @ColumnInfo(defaultValue = "1") val autoJoin: Boolean = true,
    @ColumnInfo(defaultValue = "-14725416") val jarColor: Int = 0xFF1F4ED8.toInt(),
    @ColumnInfo(defaultValue = "0") val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "collection_items",
    primaryKeys = ["collectionId", "dishSaveId"],
    foreignKeys = [
        ForeignKey(
            entity = CollectionEntity::class,
            parentColumns = ["id"],
            childColumns = ["collectionId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = DishSaveEntity::class,
            parentColumns = ["id"],
            childColumns = ["dishSaveId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("dishSaveId")]
)
data class CollectionItemCrossRef(
    val collectionId: Long,
    val dishSaveId: Long,
    val addedAt: Long = System.currentTimeMillis()
)

/** Custom named Craving Wheels (up to 12 wheels, >= 5 saves each). */
@Entity(tableName = "craving_wheels")
data class CravingWheelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    @ColumnInfo(defaultValue = "'[]'") val dishIdsJson: String = "[]",
    @ColumnInfo(defaultValue = "0") val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

/** Saved Share Studio scrapbook / video designs shown on the You tab. */
@Entity(
    tableName = "studio_designs",
    foreignKeys = [
        ForeignKey(
            entity = MomentEntity::class,
            parentColumns = ["id"],
            childColumns = ["momentId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("momentId"), Index("updatedAt")]
)
data class StudioDesignEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(defaultValue = "NULL") val momentId: Long? = null,
    @ColumnInfo(defaultValue = "''") val title: String = "",
    @ColumnInfo(defaultValue = "'DEFAULT'") val template: String = "DEFAULT",
    @ColumnInfo(defaultValue = "'STORY'") val aspectRatio: String = "STORY",
    val designJson: String,
    @ColumnInfo(defaultValue = "NULL") val previewPath: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

/** Nouri Edge: Live tabletop Split-Bill configuration per Moment. */
@Entity(
    tableName = "moment_bills",
    foreignKeys = [
        ForeignKey(
            entity = MomentEntity::class,
            parentColumns = ["id"],
            childColumns = ["momentId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class MomentBillEntity(
    @PrimaryKey val momentId: Long,
    @ColumnInfo(defaultValue = "''") val currencyCode: String = "",
    @ColumnInfo(defaultValue = "0.0") val servicePercent: Double = 0.0,
    @ColumnInfo(defaultValue = "0.0") val taxPercent: Double = 0.0,
    @ColumnInfo(defaultValue = "0.0") val tipPercent: Double = 0.0,
    @ColumnInfo(defaultValue = "'SERVICE_THEN_TAX_THEN_TIP'") val calculationOrder: String = BillCalculationOrder.SERVICE_THEN_TAX_THEN_TIP,
    @ColumnInfo(defaultValue = "''") val notes: String = ""
)

/** Nouri Edge: Assigns a DishSave to one or more Companions for live bill splitting. */
@Entity(
    tableName = "dish_split_assignments",
    primaryKeys = ["dishSaveId", "companionId"],
    foreignKeys = [
        ForeignKey(
            entity = DishSaveEntity::class,
            parentColumns = ["id"],
            childColumns = ["dishSaveId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CompanionEntity::class,
            parentColumns = ["id"],
            childColumns = ["companionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("companionId")]
)
data class DishSplitAssignmentEntity(
    val dishSaveId: Long,
    val companionId: Long,
    @ColumnInfo(defaultValue = "1.0") val weight: Double = 1.0
)

// --- Relation projections ---

data class DishSaveFull(
    @Embedded val dish: DishSaveEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = DishTagCrossRef::class,
            parentColumn = "dishSaveId",
            entityColumn = "tagId"
        )
    )
    val tags: List<TagEntity> = emptyList(),
    @Relation(
        parentColumn = "id",
        entityColumn = "dishSaveId"
    )
    val splitAssignments: List<DishSplitAssignmentEntity> = emptyList()
)

data class MomentFull(
    @Embedded val moment: MomentEntity,
    @Relation(parentColumn = "placeId", entityColumn = "id")
    val place: PlaceEntity? = null,
    @Relation(parentColumn = "stampId", entityColumn = "id")
    val stamp: StampEntity? = null,
    @Relation(
        entity = DishSaveEntity::class,
        parentColumn = "id",
        entityColumn = "momentId"
    )
    val dishes: List<DishSaveFull> = emptyList(),
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = MomentCompanionCrossRef::class,
            parentColumn = "momentId",
            entityColumn = "companionId"
        )
    )
    val companions: List<CompanionEntity> = emptyList(),
    @Relation(parentColumn = "id", entityColumn = "momentId")
    val bill: MomentBillEntity? = null
)

data class CollectionWithDishes(
    @Embedded val collection: CollectionEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(
            value = CollectionItemCrossRef::class,
            parentColumn = "collectionId",
            entityColumn = "dishSaveId"
        )
    )
    val dishes: List<DishSaveEntity> = emptyList()
)
