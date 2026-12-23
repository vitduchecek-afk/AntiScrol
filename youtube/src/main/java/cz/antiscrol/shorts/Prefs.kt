package cz.antiscrol.shorts

import android.content.Context
import android.content.SharedPreferences

/** Everything the user can change: the main switch and the parts it covers. */
data class Settings(
    val enabled: Boolean = true,
    val shorts: Boolean = true,
    val reels: Boolean = true,
    val feed: Boolean = true,
    val explore: Boolean = true,
)

/** Stored only on the phone, shared by the screen and the service. */
class Prefs(context: Context) {
    val store: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var settings: Settings
        get() = Settings(
            enabled = store.getBoolean("enabled", true),
            shorts = store.getBoolean("shorts", true),
            reels = store.getBoolean("reels", true),
            feed = store.getBoolean("feed", true),
            explore = store.getBoolean("explore", true),
        )
        set(value) = store.edit()
            .putBoolean("enabled", value.enabled)
            .putBoolean("shorts", value.shorts)
            .putBoolean("reels", value.reels)
            .putBoolean("feed", value.feed)
            .putBoolean("explore", value.explore)
            .apply()
}
