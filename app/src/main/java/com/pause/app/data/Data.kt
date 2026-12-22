package com.pause.app.data

import android.app.Application
import androidx.room.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow

@Entity data class MonitoredApp(
    @PrimaryKey val pkg: String,
    val allowedUntil: Long = 0 // persisted loop guard, survives service restarts
)
@Entity data class Question(@PrimaryKey val number: Int, val text: String)
@Entity data class ReflectionLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val appName: String, val timestamp: Long, val intent: String,
    val feeling: String, val minutes: Int, val proceeded: Boolean
)
data class Stats(val resisted: Int, val opened: Int)

@Dao interface PauseDao {
    @Query("SELECT * FROM MonitoredApp") fun monitored(): Flow<List<MonitoredApp>>
    @Query("SELECT * FROM MonitoredApp WHERE pkg = :pkg") suspend fun find(pkg: String): MonitoredApp?
    @Query("SELECT * FROM MonitoredApp WHERE allowedUntil > :now") suspend fun active(now: Long): List<MonitoredApp>
    @Upsert suspend fun save(app: MonitoredApp)
    @Delete suspend fun remove(app: MonitoredApp)
    @Query("UPDATE MonitoredApp SET allowedUntil = :until WHERE pkg = :pkg") suspend fun allow(pkg: String, until: Long)
    @Query("SELECT * FROM Question") fun questions(): Flow<List<Question>>
    @Upsert suspend fun saveQuestion(q: Question)
    @Insert suspend fun log(entry: ReflectionLog)
    @Query("SELECT COALESCE(SUM(proceeded = 0),0) AS resisted, COALESCE(SUM(proceeded),0) AS opened FROM ReflectionLog WHERE timestamp >= :since")
    fun stats(since: Long): Flow<Stats>
    @Query("SELECT feeling FROM ReflectionLog WHERE timestamp >= :since AND feeling != '' GROUP BY feeling ORDER BY COUNT(*) DESC LIMIT 1")
    fun topFeeling(since: Long): Flow<String?>
}

@Database(entities = [MonitoredApp::class, Question::class, ReflectionLog::class], version = 1, exportSchema = false)
abstract class PauseDb : RoomDatabase() { abstract fun dao(): PauseDao }

class PauseApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val dao by lazy { Room.databaseBuilder(this, PauseDb::class.java, "pause.db").build().dao() }
}
