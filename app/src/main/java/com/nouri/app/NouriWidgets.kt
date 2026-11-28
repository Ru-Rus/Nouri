package com.nouri.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.unit.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class WidgetDishItem(
    val id: Long,
    val name: String,
    val placeName: String,
    val date: String,
    val rating: Int,
    val category: String,
    val thumbnailPath: String?
)

data class WidgetSnapshot(
    val latestMomentTitle: String = "",
    val latestMomentDate: String = "",
    val latestMomentSaveCount: Int = 0,
    val latestDishes: List<WidgetDishItem> = emptyList(),
    val selectedJarId: Long? = null,
    val selectedJarName: String? = null,
    val selectedJarDishes: List<WidgetDishItem> = emptyList(),
    val memoryLaneDish: WidgetDishItem? = null,
    val memoryLaneLabel: String = "Memory Lane",
    val cravingPool: List<WidgetDishItem> = emptyList(),
    val saveWallDishes: List<WidgetDishItem> = emptyList()
)

/**
 * Pure, testable snapshot builder and serializer for all 5 PlateDiary-parity Android Home Screen Widgets:
 * 1. Quick Snap, 2. Table Window, 3. Memory Lane, 4. Craving Shuffle, 5. Save Wall.
 */
object WidgetSnapshotEngine {

    fun buildSnapshot(
        moments: List<MomentFull>,
        collections: List<CollectionWithDishes>,
        selectedJarId: Long?,
        today: LocalDate = LocalDate.now()
    ): WidgetSnapshot {
        val sortedMoments = moments.sortedByDescending { it.moment.capturedAt }
        val latest = sortedMoments.firstOrNull()
        val latestItems = latest?.dishes.orEmpty().take(4).map { df ->
            toWidgetItem(df.dish, latest?.place?.name ?: latest?.moment?.mealType.orEmpty(), latest?.moment?.date.orEmpty())
        }

        // Table Window optional Pantry Jar selection
        val selectedJar = selectedJarId?.let { id -> collections.firstOrNull { it.collection.id == id } }
        val jarItems = if (selectedJar != null) {
            val resolved: List<DishListItem> = if (selectedJar.collection.type == CollectionType.SMART) {
                val knownCompanions = sortedMoments.flatMap { m -> m.companions.map { it.name } }.distinct()
                val knownPlaces = sortedMoments.mapNotNull { it.place }.flatMap { listOf(it.name, it.city) }.filter { it.isNotBlank() }.distinct()
                val rule = SmartCollectionEngine.parsePrompt(
                    prompt = selectedJar.collection.smartPrompt,
                    knownCompanions = knownCompanions,
                    knownPlacesAndCities = knownPlaces
                )
                SmartCollectionEngine.evaluate(rule, sortedMoments)
            } else {
                val byId = BoardAnalytics.buildDishList(sortedMoments).associateBy { it.dishFull.dish.id }
                selectedJar.dishes.mapNotNull { byId[it.id] }
            }
            resolved.take(4).map { item ->
                toWidgetItem(
                    item.dishFull.dish,
                    item.moment.place?.name ?: item.moment.moment.mealType,
                    item.moment.moment.date
                )
            }
        } else emptyList()

        // Memory Lane: prioritize anniversaries (same month/day from past years, then >=30d ago, then oldest)
        val allPairs = sortedMoments.flatMap { m ->
            val mDate = runCatching { LocalDate.parse(m.moment.date) }.getOrNull()
            m.dishes.map { df -> Triple(df.dish, m, mDate) }
        }
        val anniversary = allPairs.firstOrNull { (_, _, d) ->
            d != null && d.year < today.year && d.month == today.month && d.dayOfMonth == today.dayOfMonth
        }
        val halfYear = allPairs.firstOrNull { (_, _, d) ->
            d != null && ChronoUnit.DAYS.between(d, today) in 175L..190L
        }
        val older = allPairs.lastOrNull { (_, _, d) -> d != null && ChronoUnit.DAYS.between(d, today) >= 14L }
            ?: allPairs.lastOrNull()
        val chosenMemory = anniversary ?: halfYear ?: older
        val memoryLabel = when {
            anniversary != null -> {
                val yrs = (today.year - anniversary.third!!.year).coerceAtLeast(1)
                if (yrs == 1) "1 year ago today" else "$yrs years ago today"
            }
            halfYear != null -> "6 months ago"
            chosenMemory != null -> "From your table"
            else -> "Memory Lane"
        }
        val memoryItem = chosenMemory?.let { (dish, m, _) ->
            toWidgetItem(dish, m.place?.name ?: m.moment.mealType, m.moment.date)
        }

        // Craving Shuffle: strictly excludes DishCategory.OTHER, favors favorites then highest rating
        val cravingPool = sortedMoments.flatMap { m ->
            m.dishes.filter { it.dish.category != DishCategory.OTHER }.map { df ->
                Triple(
                    toWidgetItem(df.dish, m.place?.name ?: m.moment.mealType, m.moment.date),
                    if (df.dish.favorite) 1 else 0,
                    df.dish.rating
                )
            }
        }.sortedWith(compareByDescending<Triple<WidgetDishItem, Int, Int>> { it.second }.thenByDescending { it.third })
            .map { it.first }
            .take(20)

        // Save Wall: up to 6 recent cutout dishes
        val wallItems = sortedMoments.flatMap { m ->
            m.dishes.map { df -> toWidgetItem(df.dish, m.place?.name ?: m.moment.mealType, m.moment.date) }
        }.take(6)

        return WidgetSnapshot(
            latestMomentTitle = latest?.place?.name ?: latest?.moment?.mealType.orEmpty(),
            latestMomentDate = latest?.moment?.date.orEmpty(),
            latestMomentSaveCount = latest?.dishes?.size ?: 0,
            latestDishes = latestItems,
            selectedJarId = selectedJar?.collection?.id,
            selectedJarName = selectedJar?.collection?.name,
            selectedJarDishes = jarItems,
            memoryLaneDish = memoryItem,
            memoryLaneLabel = memoryLabel,
            cravingPool = cravingPool,
            saveWallDishes = wallItems
        )
    }

    fun pickCravingShuffle(pool: List<WidgetDishItem>, shuffleIndex: Int): WidgetDishItem? {
        if (pool.isEmpty()) return null
        val safeIdx = ((shuffleIndex % pool.size) + pool.size) % pool.size
        return pool[safeIdx]
    }

    private fun toWidgetItem(d: DishSaveEntity, place: String, date: String) = WidgetDishItem(
        id = d.id,
        name = d.name.ifBlank { d.aiSuggestedName ?: d.category.lowercase().replaceFirstChar { it.uppercase() } },
        placeName = place,
        date = date,
        rating = d.rating,
        category = d.category,
        thumbnailPath = d.thumbnailPath ?: d.cutoutPath
    )

    fun encode(snapshot: WidgetSnapshot): String {
        fun encodeItem(i: WidgetDishItem) = JSONObject()
            .put("id", i.id).put("name", i.name).put("placeName", i.placeName)
            .put("date", i.date).put("rating", i.rating).put("category", i.category)
            .put("thumbnailPath", i.thumbnailPath ?: JSONObject.NULL)
        fun encodeList(list: List<WidgetDishItem>) = JSONArray().apply { list.forEach { put(encodeItem(it)) } }

        return JSONObject()
            .put("latestMomentTitle", snapshot.latestMomentTitle)
            .put("latestMomentDate", snapshot.latestMomentDate)
            .put("latestMomentSaveCount", snapshot.latestMomentSaveCount)
            .put("latestDishes", encodeList(snapshot.latestDishes))
            .put("selectedJarId", snapshot.selectedJarId ?: JSONObject.NULL)
            .put("selectedJarName", snapshot.selectedJarName ?: JSONObject.NULL)
            .put("selectedJarDishes", encodeList(snapshot.selectedJarDishes))
            .put("memoryLaneDish", snapshot.memoryLaneDish?.let(::encodeItem) ?: JSONObject.NULL)
            .put("memoryLaneLabel", snapshot.memoryLaneLabel)
            .put("cravingPool", encodeList(snapshot.cravingPool))
            .put("saveWallDishes", encodeList(snapshot.saveWallDishes))
            .toString()
    }

    fun decode(raw: String?): WidgetSnapshot {
        if (raw.isNullOrBlank()) return WidgetSnapshot()
        return runCatching {
            val o = JSONObject(raw)
            fun decItem(j: JSONObject) = WidgetDishItem(
                id = j.optLong("id", 0L),
                name = j.optString("name", "Dish"),
                placeName = j.optString("placeName", ""),
                date = j.optString("date", ""),
                rating = j.optInt("rating", 0),
                category = j.optString("category", DishCategory.FOOD),
                thumbnailPath = if (!j.has("thumbnailPath") || j.isNull("thumbnailPath")) null else j.optString("thumbnailPath")
            )
            fun decList(key: String): List<WidgetDishItem> {
                val arr = o.optJSONArray(key) ?: return emptyList()
                return (0 until arr.length()).mapNotNull { idx -> arr.optJSONObject(idx)?.let(::decItem) }
            }
            WidgetSnapshot(
                latestMomentTitle = o.optString("latestMomentTitle", ""),
                latestMomentDate = o.optString("latestMomentDate", ""),
                latestMomentSaveCount = o.optInt("latestMomentSaveCount", 0),
                latestDishes = decList("latestDishes"),
                selectedJarId = if (!o.has("selectedJarId") || o.isNull("selectedJarId")) null else o.optLong("selectedJarId"),
                selectedJarName = if (!o.has("selectedJarName") || o.isNull("selectedJarName")) null else o.optString("selectedJarName"),
                selectedJarDishes = decList("selectedJarDishes"),
                memoryLaneDish = if (!o.has("memoryLaneDish") || o.isNull("memoryLaneDish")) null else o.optJSONObject("memoryLaneDish")?.let(::decItem),
                memoryLaneLabel = o.optString("memoryLaneLabel", "Memory Lane"),
                cravingPool = decList("cravingPool"),
                saveWallDishes = decList("saveWallDishes")
            )
        }.getOrDefault(WidgetSnapshot())
    }
}

object WidgetStore {
    private const val PREFS = "nouri_widgets"
    private const val KEY_SNAPSHOT = "snapshot_json"
    private const val KEY_TABLE_WINDOW_JAR = "table_window_jar_id"
    private const val KEY_CRAVING_INDEX = "craving_shuffle_idx"

    fun loadSnapshot(context: Context): WidgetSnapshot {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SNAPSHOT, null)
        return WidgetSnapshotEngine.decode(raw)
    }

    fun selectedTableWindowJarId(context: Context): Long? {
        val v = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_TABLE_WINDOW_JAR, -1L)
        return v.takeIf { it > 0L }
    }

    fun setTableWindowJarId(context: Context, jarId: Long?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            if (jarId == null) remove(KEY_TABLE_WINDOW_JAR) else putLong(KEY_TABLE_WINDOW_JAR, jarId)
        }
    }

    fun cravingShuffleIndex(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_CRAVING_INDEX, 0)

    fun bumpCravingShuffleIndex(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val next = prefs.getInt(KEY_CRAVING_INDEX, 0) + 1
        prefs.edit { putInt(KEY_CRAVING_INDEX, next) }
        return next
    }

    suspend fun syncAndRefreshAll(
        context: Context,
        moments: List<MomentFull>,
        collections: List<CollectionWithDishes>
    ) {
        val jarId = selectedTableWindowJarId(context)
        val snapshot = WidgetSnapshotEngine.buildSnapshot(moments, collections, jarId)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
            putString(KEY_SNAPSHOT, WidgetSnapshotEngine.encode(snapshot))
        }
        runCatching { QuickSnapWidget().updateAll(context) }
        runCatching { TableWindowWidget().updateAll(context) }
        runCatching { MemoryLaneWidget().updateAll(context) }
        runCatching { CravingShuffleWidget().updateAll(context) }
        runCatching { SaveWallWidget().updateAll(context) }
    }

    internal fun decodeWidgetBitmap(context: Context, relativePath: String?, maxDim: Int = 144): Bitmap? {
        if (relativePath.isNullOrBlank()) return null
        val file = File(File(context.filesDir, "media"), relativePath)
        if (!file.exists()) return null
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            var sample = 1
            while ((opts.outWidth / sample) > maxDim * 2 || (opts.outHeight / sample) > maxDim * 2) sample *= 2
            BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull()
    }
}

private val WidgetCobalt = Color(0xFF1F4ED8)
private val WidgetPaper = Color(0xFFFAF8F3)
private val WidgetInk = Color(0xFF0F172A)
private val WidgetMuted = Color(0xFF475569)
private val WidgetChip = Color(0xFFEFF3FF)

private fun launchNouriIntent(context: Context, target: String): Intent =
    Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra("widget_target", target)
    }

// -----------------------------------------------------------------------------
// 1. Quick Snap Widget (Small & Medium) — 1 tap straight into Table Camera
// -----------------------------------------------------------------------------
class QuickSnapWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(WidgetCobalt)
                    .cornerRadius(22.dp)
                    .clickable(actionStartActivity(launchNouriIntent(context, "camera")))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "NOURI",
                    style = TextStyle(color = ColorProvider(Color(0xCCFFFFFF)), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                )
                Spacer(GlanceModifier.height(6.dp))
                Text(
                    text = "Snap Table",
                    style = TextStyle(color = ColorProvider(Color.White), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                )
                Spacer(GlanceModifier.height(4.dp))
                Text(
                    text = "1-tap camera",
                    style = TextStyle(color = ColorProvider(Color(0xDDFFFFFF)), fontSize = 12.sp)
                )
            }
        }
    }
}

class QuickSnapWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickSnapWidget()
}

// -----------------------------------------------------------------------------
// 2. Table Window Widget — Latest Moment or selected Pantry Jar Collection
// -----------------------------------------------------------------------------
class TableWindowWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snap = WidgetStore.loadSnapshot(context)
        val usingJar = !snap.selectedJarName.isNullOrBlank()
        val title = if (usingJar) "Jar · ${snap.selectedJarName}" else snap.latestMomentTitle.ifBlank { "Table Window" }
        val subtitle = if (usingJar) "${snap.selectedJarDishes.size} saved dishes"
        else if (snap.latestMomentSaveCount > 0) "${snap.latestMomentDate} · ${snap.latestMomentSaveCount} saves"
        else "Snap your first table"
        val items = (if (usingJar) snap.selectedJarDishes else snap.latestDishes).take(3)
        val bitmaps = items.map { WidgetStore.decodeWidgetBitmap(context, it.thumbnailPath) }

        provideContent {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(WidgetPaper)
                    .cornerRadius(22.dp)
                    .clickable(actionStartActivity(launchNouriIntent(context, if (usingJar) "collections" else "board")))
                    .padding(14.dp),
                verticalAlignment = Alignment.Top
            ) {
                Text(title, style = TextStyle(color = ColorProvider(WidgetCobalt), fontSize = 14.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                Text(subtitle, style = TextStyle(color = ColorProvider(WidgetMuted), fontSize = 11.sp), maxLines = 1)
                Spacer(GlanceModifier.height(8.dp))
                if (items.isEmpty()) {
                    Text("Your latest spread appears here.", style = TextStyle(color = ColorProvider(WidgetInk), fontSize = 12.sp))
                } else {
                    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        items.forEachIndexed { idx, item ->
                            WidgetDishThumb(item = item, bmp = bitmaps.getOrNull(idx))
                            if (idx < items.lastIndex) Spacer(GlanceModifier.width(6.dp))
                        }
                    }
                }
            }
        }
    }
}

class TableWindowWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TableWindowWidget()
}

// -----------------------------------------------------------------------------
// 3. Memory Lane Widget — Surfaces past saves, prioritizing anniversaries
// -----------------------------------------------------------------------------
class MemoryLaneWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snap = WidgetStore.loadSnapshot(context)
        val item = snap.memoryLaneDish
        val bmp = WidgetStore.decodeWidgetBitmap(context, item?.thumbnailPath, maxDim = 160)

        provideContent {
            Row(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(WidgetPaper)
                    .cornerRadius(22.dp)
                    .clickable(actionStartActivity(launchNouriIntent(context, "you")))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (bmp != null) {
                    Image(
                        provider = ImageProvider(bmp),
                        contentDescription = item?.name ?: "Memory",
                        contentScale = ContentScale.Crop,
                        modifier = GlanceModifier.size(64.dp).cornerRadius(14.dp)
                    )
                    Spacer(GlanceModifier.width(12.dp))
                }
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        snap.memoryLaneLabel.uppercase(),
                        style = TextStyle(color = ColorProvider(WidgetCobalt), fontSize = 10.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                    Spacer(GlanceModifier.height(3.dp))
                    Text(
                        item?.name ?: "No memories yet",
                        style = TextStyle(color = ColorProvider(WidgetInk), fontSize = 15.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                    Text(
                        if (item != null) "${item.placeName} · ${item.date}" else "Snap tables to build anniversaries",
                        style = TextStyle(color = ColorProvider(WidgetMuted), fontSize = 11.sp),
                        maxLines = 2
                    )
                }
            }
        }
    }
}

class MemoryLaneWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MemoryLaneWidget()
}

// -----------------------------------------------------------------------------
// 4. Craving Shuffle Widget — Deals a favorite dish with live Shuffle action
// -----------------------------------------------------------------------------
class CravingShuffleAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        WidgetStore.bumpCravingShuffleIndex(context)
        CravingShuffleWidget().updateAll(context)
    }
}

class CravingShuffleWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snap = WidgetStore.loadSnapshot(context)
        val idx = WidgetStore.cravingShuffleIndex(context)
        val dealt = WidgetSnapshotEngine.pickCravingShuffle(snap.cravingPool, idx)
        val bmp = WidgetStore.decodeWidgetBitmap(context, dealt?.thumbnailPath, maxDim = 144)

        provideContent {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(WidgetPaper)
                    .cornerRadius(22.dp)
                    .clickable(actionStartActivity(launchNouriIntent(context, "wheel")))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (bmp != null) {
                        Image(
                            provider = ImageProvider(bmp),
                            contentDescription = dealt?.name ?: "Craving",
                            contentScale = ContentScale.Crop,
                            modifier = GlanceModifier.size(54.dp).cornerRadius(12.dp)
                        )
                        Spacer(GlanceModifier.width(10.dp))
                    }
                    Column(modifier = GlanceModifier.defaultWeight()) {
                        Text("CRAVING SHUFFLE", style = TextStyle(color = ColorProvider(WidgetCobalt), fontSize = 10.sp, fontWeight = FontWeight.Bold))
                        Text(
                            dealt?.name ?: "Save 2+ dishes",
                            style = TextStyle(color = ColorProvider(WidgetInk), fontSize = 15.sp, fontWeight = FontWeight.Bold),
                            maxLines = 1
                        )
                        if (dealt != null) {
                            Text(
                                "${dealt.placeName}${if (dealt.rating > 0) " · ${dealt.rating}★" else ""}",
                                style = TextStyle(color = ColorProvider(WidgetMuted), fontSize = 11.sp),
                                maxLines = 1
                            )
                        }
                    }
                }
                Spacer(GlanceModifier.height(8.dp))
                Box(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .background(WidgetCobalt)
                        .cornerRadius(12.dp)
                        .clickable(actionRunCallback<CravingShuffleAction>())
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Shuffle again",
                        style = TextStyle(color = ColorProvider(Color.White), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}

class CravingShuffleWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CravingShuffleWidget()
}

// -----------------------------------------------------------------------------
// 5. Save Wall Widget — Decorative cutout pile of your recent saves
// -----------------------------------------------------------------------------
class SaveWallWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snap = WidgetStore.loadSnapshot(context)
        val wall = snap.saveWallDishes.take(6)
        val bitmaps = wall.map { WidgetStore.decodeWidgetBitmap(context, it.thumbnailPath, maxDim = 112) }

        provideContent {
            Column(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .background(WidgetPaper)
                    .cornerRadius(22.dp)
                    .clickable(actionStartActivity(launchNouriIntent(context, "board")))
                    .padding(12.dp)
            ) {
                Text("SAVE WALL", style = TextStyle(color = ColorProvider(WidgetCobalt), fontSize = 10.sp, fontWeight = FontWeight.Bold))
                Spacer(GlanceModifier.height(6.dp))
                if (wall.isEmpty()) {
                    Text("Your cutout wall fills as you snap tables.", style = TextStyle(color = ColorProvider(WidgetMuted), fontSize = 12.sp))
                } else {
                    val row1 = wall.take(3)
                    val row2 = wall.drop(3).take(3)
                    Row(modifier = GlanceModifier.fillMaxWidth()) {
                        row1.forEachIndexed { i, item ->
                            WidgetDishThumb(item = item, bmp = bitmaps.getOrNull(i))
                            if (i < row1.lastIndex) Spacer(GlanceModifier.width(6.dp))
                        }
                    }
                    if (row2.isNotEmpty()) {
                        Spacer(GlanceModifier.height(6.dp))
                        Row(modifier = GlanceModifier.fillMaxWidth()) {
                            row2.forEachIndexed { i, item ->
                                WidgetDishThumb(item = item, bmp = bitmaps.getOrNull(i + 3))
                                if (i < row2.lastIndex) Spacer(GlanceModifier.width(6.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

class SaveWallWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SaveWallWidget()
}

@Composable
private fun WidgetDishThumb(item: WidgetDishItem, bmp: Bitmap?) {
    Column(
        modifier = GlanceModifier
            .width(56.dp)
            .background(WidgetChip)
            .cornerRadius(12.dp)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (bmp != null) {
            Image(
                provider = ImageProvider(bmp),
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = GlanceModifier.size(40.dp).cornerRadius(8.dp)
            )
        } else {
            Box(
                modifier = GlanceModifier.size(40.dp).background(WidgetCobalt).cornerRadius(8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    item.name.take(2).uppercase(),
                    style = TextStyle(color = ColorProvider(Color.White), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                )
            }
        }
        Spacer(GlanceModifier.height(2.dp))
        Text(
            item.name,
            style = TextStyle(color = ColorProvider(WidgetInk), fontSize = 9.sp),
            maxLines = 1
        )
    }
}
