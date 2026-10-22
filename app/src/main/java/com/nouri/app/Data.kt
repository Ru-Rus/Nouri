package com.nouri.app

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
    val source: String = "User supplied"
)

@Entity(tableName = "entries", indices = [Index("date")])
data class Entry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String, val name: String, val serving: String,
    val calories: Int, val protein: Double, val carbs: Double, val fat: Double,
    val servings: Double = 1.0, val meal: String = "Snack",
    @ColumnInfo(defaultValue = "'User supplied'") val source: String = "User supplied"
)

@Dao
interface NouriDao {
    @Query("SELECT * FROM profile WHERE id = 1") fun profile(): Flow<Profile?>
    @Query("SELECT * FROM foods ORDER BY name COLLATE NOCASE") fun foods(): Flow<List<Food>>
    @Query("SELECT * FROM foods") suspend fun libraryFoods(): List<Food>
    @Query("SELECT * FROM entries ORDER BY date DESC, id DESC") fun entries(): Flow<List<Entry>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveProfile(profile: Profile)
    @Insert suspend fun addFood(food: Food): Long
    @Transaction suspend fun saveLibraryFood(food: Food): Boolean {
        if (libraryFoods().any { it.copy(id = 0) == food.copy(id = 0) }) return false
        addFood(food.copy(id = 0))
        return true
    }
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveEntry(entry: Entry)
    @Insert suspend fun saveEntries(entries: List<Entry>)
    @Delete suspend fun deleteEntry(entry: Entry)
    @Query("DELETE FROM entries") suspend fun clearEntries()
    @Query("DELETE FROM foods") suspend fun clearFoods()
    @Query("DELETE FROM profile") suspend fun clearProfile()
    @Transaction suspend fun erase() { clearEntries(); clearFoods(); clearProfile() }
}

val migration1To2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE entries ADD COLUMN source TEXT NOT NULL DEFAULT 'User supplied'")
    }
}

@Database(entities = [Profile::class, Food::class, Entry::class], version = 2, exportSchema = true)
abstract class NouriDatabase : RoomDatabase() { abstract fun dao(): NouriDao }

data class AppState(val loading: Boolean = true, val profile: Profile? = null,
    val foods: List<Food> = emptyList(), val entries: List<Entry> = emptyList(), val failure: String? = null)

@OptIn(ExperimentalCoroutinesApi::class)
class NouriViewModel(application: Application) : AndroidViewModel(application) {
    private val database = Room.databaseBuilder(application, NouriDatabase::class.java, "nouri.db")
        .addMigrations(migration1To2).build()
    private val dao = database.dao()
    private val reload = MutableStateFlow(0)
    val state = reload.flatMapLatest {
        combine(dao.profile(), dao.foods(), dao.entries()) { p, f, e -> AppState(false, p, f, e) }
            .catch { emit(AppState(loading = false, failure = "Unable to open your journal. Please retry.")) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppState())
    fun retry() { reload.value += 1 }
    var error = MutableStateFlow<String?>(null)
        private set
    private fun write(action: suspend () -> Unit) = viewModelScope.launch {
        try { action() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { error.value = "Could not save your change. Please try again." }
    }
    fun saveProfile(profile: Profile) = write { dao.saveProfile(profile) }
    fun saveEntry(entry: Entry) = write { dao.saveEntry(entry) }
    fun saveReviewedEntries(entries: List<Entry>, onSaved: () -> Unit) = write {
        dao.saveEntries(entries)
        onSaved()
    }
    fun deleteEntry(entry: Entry) = write { dao.deleteEntry(entry) }
    fun addFood(food: Food) = write { dao.addFood(food) }
    fun saveToLibrary(entry: Entry, onSaved: (Boolean) -> Unit) = write {
        val food = entry.libraryFood()
        val added = dao.saveLibraryFood(food)
        onSaved(added)
    }
    fun repeatEntry(entry: Entry, date: LocalDate, onSaved: () -> Unit) = write {
        dao.saveEntry(entry.repeatedOn(date))
        onSaved()
    }
    fun erase() = write {
        dao.erase()
        getApplication<Application>().getSharedPreferences("capture_settings", 0).edit().clear().apply()
        getApplication<Application>().getSharedPreferences("energy_settings", 0).edit().clear().apply()
        getApplication<Application>().cacheDir.resolve("meal_photos").listFiles()?.forEach { it.delete() }
    }
    override fun onCleared() { database.close() }
}

fun validNumber(value: String, min: Double, max: Double): Boolean =
    value.toDoubleOrNull()?.let { it.isFinite() && it in min..max } == true

fun Food.entry(date: LocalDate, servings: Double, meal: String) = Entry(
    date = date.toString(), name = name, serving = serving, calories = calories,
    protein = protein, carbs = carbs, fat = fat, servings = servings, meal = meal, source = source
)
fun List<Entry>.calories() = sumOf { it.calories * it.servings }.roundToInt()

// Keep the original per-serving values: the library's serving count is chosen at logging time.
fun Entry.libraryFood() = Food(name = name, serving = serving, calories = calories,
    protein = protein, carbs = carbs, fat = fat, source = source)

fun Entry.repeatedOn(date: LocalDate) = copy(id = 0, date = date.toString())
