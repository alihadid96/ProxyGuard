package com.proxyguard.auditor.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.proxyguard.core.Baseline
import com.proxyguard.core.Endpoints
import com.proxyguard.core.Lang
import com.proxyguard.core.Scorer
import com.proxyguard.core.ScoringRules
import com.proxyguard.core.ServerInfo
import com.proxyguard.core.ServerType
import com.proxyguard.core.TestMode
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Results only. Addresses inside [json] are masked before they are stored. */
@Entity(tableName = "history")
data class HistoryRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val time: Long,
    val kind: String,
    val score: Int?,
    val confidence: Int,
    val json: String,
)

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY time DESC LIMIT 200") fun all(): Flow<List<HistoryRow>>
    @Insert suspend fun add(row: HistoryRow)
    @Query("DELETE FROM history WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM history") suspend fun clear()
}

@Database(entities = [HistoryRow::class], version = 1, exportSchema = false)
abstract class HistoryDb : RoomDatabase() { abstract fun dao(): HistoryDao }

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides @Singleton fun db(@ApplicationContext c: Context): HistoryDb = Room.databaseBuilder(c, HistoryDb::class.java, "history.db").build()
    @Provides fun dao(db: HistoryDb): HistoryDao = db.dao()
    @Provides @Singleton fun scorer(): Scorer = Scorer(ScoringRules.load())
}

enum class ThemeChoice { SYSTEM, DARK, LIGHT }

data class Prefs(val lang: Lang?, val theme: ThemeChoice, val external: Boolean, val ownIpCheck: String,
    /** Type and address only. There is no field for a login anywhere in the app. */
    val server: ServerInfo?,
    /** What the customer said they use. Null until they pick, because Android cannot tell. */
    val mode: TestMode? = null) {
    val language: Lang get() = lang ?: if (Locale.getDefault().language == "ar") Lang.AR else Lang.EN
    val endpoints: Endpoints get() = if (ownIpCheck.isEmpty()) Endpoints() else Endpoints().withOwnIpCheck(ownIpCheck)
}

@Singleton
class PrefStore @Inject constructor(@ApplicationContext c: Context) {
    private val sp = c.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    val prefs: StateFlow<Prefs> = state

    private fun load() = Prefs(
        sp.getString("lang", null)?.let { v -> Lang.entries.firstOrNull { it.name == v } },
        ThemeChoice.entries.firstOrNull { it.name == sp.getString("theme", null) } ?: ThemeChoice.SYSTEM,
        sp.getBoolean("external", true), sp.getString("own_ip", "").orEmpty(),
        ServerType.entries.firstOrNull { it.name == sp.getString("server_type", null) }?.let { ServerInfo(it, sp.getString("server_host", "").orEmpty(), sp.getInt("server_port", 0)) },
        TestMode.entries.firstOrNull { it.name == sp.getString("mode", null) },
    )

    fun update(f: (Prefs) -> Prefs) {
        val p = f(state.value)
        sp.edit().putString("lang", p.lang?.name).putString("theme", p.theme.name).putBoolean("external", p.external).putString("own_ip", p.ownIpCheck)
            .putString("server_type", p.server?.type?.name).putString("server_host", p.server?.host).putInt("server_port", p.server?.port ?: 0).putString("mode", p.mode?.name).apply()
        state.value = p
    }
}

/** The phone's normal address. Memory only: closing the app forgets it. */
@Singleton
class BaselineStore @Inject constructor() {
    private val state = MutableStateFlow<Pair<Long, Baseline>?>(null)
    val current: StateFlow<Pair<Long, Baseline>?> = state
    fun set(network: Long, b: Baseline) { state.value = network to b }
    /** Only valid on the same Wi-Fi or mobile connection it was recorded on. */
    fun forNetwork(network: Long?): Baseline? = state.value?.takeIf { it.first == network }?.second
}
