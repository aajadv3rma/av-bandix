package com.avtech.avbandix.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class Profile(val id: Long, val name: String, val forcing: Forcing, val savedFromSim: Int)

@Serializable
data class LogEntry(val time: Long, val sim: Int, val action: String, val ok: Boolean, val detail: String)

data class Settings(
    /** null follows the system. */
    val dark: Boolean? = null,
    val safetyGuard: Boolean = true,
    val autoConnect: Boolean = false,
)

private val Context.dataStore by preferencesDataStore("avbandix")

class Store(private val context: Context) {
    private val darkKey = stringPreferencesKey("theme")
    private val guardKey = booleanPreferencesKey("guard")
    private val autoKey = booleanPreferencesKey("auto_connect")
    private val profilesKey = stringPreferencesKey("profiles")
    private val logKey = stringPreferencesKey("log")

    suspend fun load(): Triple<Settings, List<Profile>, List<LogEntry>> {
        val p = context.dataStore.data.first()
        val settings = Settings(
            dark = p[darkKey]?.toBooleanStrictOrNull(),
            safetyGuard = p[guardKey] ?: true,
            autoConnect = p[autoKey] ?: false,
        )
        val profiles = p[profilesKey]?.let { runCatching { Json.decodeFromString<List<Profile>>(it) }.getOrNull() }
        val log = p[logKey]?.let { runCatching { Json.decodeFromString<List<LogEntry>>(it) }.getOrNull() }
        return Triple(settings, profiles.orEmpty(), log.orEmpty())
    }

    suspend fun save(s: Settings) {
        context.dataStore.edit {
            if (s.dark == null) it.remove(darkKey) else it[darkKey] = s.dark.toString()
            it[guardKey] = s.safetyGuard
            it[autoKey] = s.autoConnect
        }
    }

    suspend fun saveProfiles(list: List<Profile>) {
        context.dataStore.edit { it[profilesKey] = Json.encodeToString(list) }
    }

    suspend fun saveLog(list: List<LogEntry>) {
        context.dataStore.edit { it[logKey] = Json.encodeToString(list) }
    }
}
