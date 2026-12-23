package cz.antiscrol.shorts

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration

/** Colour of the covers. YouTube has its own dark mode switch that no other app can read. */
enum class CoverTheme { SYSTEM, LIGHT, DARK }

/** Everything the user can change. Stored only on the phone, shared by the screen and the service. */
class Prefs(context: Context) {
    val store: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = store.getBoolean("enabled", true)
        set(value) = store.edit().putBoolean("enabled", value).apply()

    var coverTheme: CoverTheme
        get() = CoverTheme.entries.firstOrNull { it.name == store.getString("cover_theme", null) } ?: CoverTheme.SYSTEM
        set(value) = store.edit().putString("cover_theme", value.name).apply()

    fun darkCovers(config: Configuration): Boolean = when (coverTheme) {
        CoverTheme.LIGHT -> false
        CoverTheme.DARK -> true
        CoverTheme.SYSTEM -> config.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    }
}
