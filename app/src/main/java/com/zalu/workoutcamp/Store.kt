package com.zalu.workoutcamp

import android.app.Application
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Entity(tableName = "app_state")
data class StateRow(@PrimaryKey val id: Int = 1, val json: String)

@Dao
interface StateDao {
    @Query("SELECT * FROM app_state WHERE id = 1")
    suspend fun get(): StateRow?
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(row: StateRow)
}

@Database(entities = [StateRow::class], version = 1, exportSchema = false)
abstract class WorkoutDatabase : RoomDatabase() {
    abstract fun state(): StateDao
}

class WorkoutApplication : Application() {
    val database by lazy { Room.databaseBuilder(this, WorkoutDatabase::class.java, "workoutcamp.db").build() }
    val store by lazy { Store(this) }
}

class Store(private val app: WorkoutApplication) {
    private val dao = app.database.state()
    private val gson = Gson()
    private val mutex = Mutex()
    private val mutable = MutableStateFlow<AppState?>(null)
    val state = mutable.asStateFlow()

    suspend fun load() = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (mutable.value == null) {
                val saved = dao.get()
                val state = if (saved == null) AppState() else decode(saved.json)
                mutable.value = state
                if (state.timer.running) RestAlarm.schedule(app, state.timer)
            }
        }
    }

    fun decode(json: String): AppState {
        require(json.length <= 10_000_000) { "File is too large." }
        val result = gson.fromJson(json, AppState::class.java) ?: error("Empty file.")
        validateState(result)
        return result
    }

    fun encode(state: AppState): String = gson.toJson(state)

    suspend fun update(transform: (AppState) -> AppState) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val current = mutable.value ?: error("Data is not loaded.")
            val next = transform(current)
            validateState(next)
            dao.put(StateRow(json = encode(next)))
            mutable.value = next
        }
    }
}

class WorkoutViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as WorkoutApplication
    val store = app.store
    val state = store.state
    val error = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch {
            try {
                store.load()
                if (store.state.value?.active?.startedAt == null && store.state.value?.active != null) {
                    store.update { startUntimedSession(it, System.currentTimeMillis()) }
                }
            } catch (e: Exception) { error.value = "Could not load data: ${e.message}" }
        }
    }

    fun act(block: suspend () -> Unit) {
        viewModelScope.launch {
            try { block() } catch (e: Exception) { error.value = e.message ?: "An unexpected error occurred." }
        }
    }

    fun update(block: (AppState) -> AppState) = act { store.update(block) }

    suspend fun importHtml(bytes: ByteArray) {
        require(bytes.size <= 5_000_000) { "File is too large." }
        val plan = withContext(Dispatchers.Default) { importSavedPlan(bytes.toString(Charsets.UTF_8)) }
        store.update { current ->
            current.copy(plans = current.plans.filterNot { it.id == plan.id } + plan)
        }
    }
}
