package cz.antiscrol.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import cz.antiscrol.core.FeedBudget
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Everything the user can change. Stored only on the phone. */
data class Settings(
    val profilesEnabled: Boolean = false,
    val feed: FeedBudget = FeedBudget(limitMinutes = 0, usedSeconds = 0, day = 0),
)

class SettingsStore(context: Context) {
    private val store = context.applicationContext.settingsDataStore

    val settings: Flow<Settings> = store.data
        .catch { emit(emptyPreferences()) }
        .map { prefs ->
            Settings(
                profilesEnabled = prefs[PROFILES_ENABLED] ?: false,
                feed = FeedBudget(
                    limitMinutes = prefs[FEED_LIMIT_MINUTES] ?: 0,
                    usedSeconds = prefs[FEED_USED_SECONDS] ?: 0,
                    day = prefs[FEED_DAY] ?: 0L,
                ),
            )
        }

    suspend fun setProfilesEnabled(enabled: Boolean) {
        store.edit { it[PROFILES_ENABLED] = enabled }
    }

    suspend fun saveFeed(feed: FeedBudget) {
        store.edit {
            it[FEED_LIMIT_MINUTES] = feed.limitMinutes
            it[FEED_USED_SECONDS] = feed.usedSeconds
            it[FEED_DAY] = feed.day
        }
    }

    private companion object {
        val PROFILES_ENABLED = booleanPreferencesKey("profiles_enabled")
        val FEED_LIMIT_MINUTES = intPreferencesKey("feed_limit_minutes")
        val FEED_USED_SECONDS = intPreferencesKey("feed_used_seconds")
        val FEED_DAY = longPreferencesKey("feed_day")
    }
}
