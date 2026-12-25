package cz.antiscrol.shorts

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import android.provider.Settings
import cz.antiscrol.shorts.core.Lock
import cz.antiscrol.shorts.core.Moment

/** The lock of the settings. In a file of its own, so that keeping it does not restart the guards. */
class Locks(private val context: Context) {
    val store: SharedPreferences = context.getSharedPreferences("lock", Context.MODE_PRIVATE)

    private var lock: Lock
        get() = Lock(store.getLong("left", 0), Moment(store.getLong("wall", 0), store.getLong("sinceBoot", 0), store.getInt("boot", 0)))
        set(value) = store.edit()
            .putLong("left", value.left)
            .putLong("wall", value.from.wall)
            .putLong("sinceBoot", value.from.sinceBoot)
            .putInt("boot", value.from.boot)
            .apply()

    /** How long it still holds, 0 when the settings are open. */
    fun left(): Long = lock.left(now())

    /** One that already holds cannot be replaced, not even by a shorter one. */
    fun start(ms: Long) {
        if (left() == 0L) lock = Lock(ms, now())
    }

    /** After a start of the phone and after a change of its clock, see [Lock.at]. */
    fun keep() {
        if (store.getLong("left", 0) > 0) lock = lock.at(now())
    }

    private fun now() = Moment(
        wall = System.currentTimeMillis(),
        sinceBoot = SystemClock.elapsedRealtime(),
        boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0),
    )
}
