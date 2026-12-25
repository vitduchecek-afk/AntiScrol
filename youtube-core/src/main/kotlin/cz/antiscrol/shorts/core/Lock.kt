package cz.antiscrol.shorts.core

/**
 * A moment as the phone knows it. [wall] can be changed in the system settings, [sinceBoot] cannot,
 * but it starts again with every [boot].
 */
data class Moment(val wall: Long, val sinceBoot: Long, val boot: Int)

/**
 * The settings cannot be changed for another [left] ms, counted from [from].
 * Moving the phone's clock forward does not make it shorter.
 */
data class Lock(val left: Long, val from: Moment) {
    fun left(now: Moment): Long {
        val passed = if (now.boot == from.boot && now.sinceBoot >= from.sinceBoot) {
            now.sinceBoot - from.sinceBoot
        } else {
            // The phone was off in between, for how long only the clock can tell.
            maxOf(now.sinceBoot, now.wall - from.wall)
        }
        return (left - passed).coerceIn(0, left)
    }

    /** The same lock counted from [now]. To be kept from time to time, and whenever the clock is changed. */
    fun at(now: Moment) = Lock(left(now), now)
}

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE
private const val DAY = 24 * HOUR

/** How long the settings may be locked for. [title] fits after "Zamknout na". */
enum class LockTime(val title: String, val ms: Long) {
    MINUTES_5("5 minut", 5 * MINUTE),
    MINUTES_30("30 minut", 30 * MINUTE),
    HOURS_2("2 hodiny", 2 * HOUR),
    DAY_1("1 den", DAY),
    DAYS_3("3 dny", 3 * DAY),
    WEEK_1("1 týden", 7 * DAY),
    WEEKS_2("2 týdny", 14 * DAY),
    MONTH_1("měsíc", 30 * DAY),
}

/** "3 dny a 4 hodiny", to fit after "za". Rounded up, so that it never promises too much. */
fun inWords(ms: Long): String {
    val minutes = (ms + MINUTE - 1) / MINUTE
    val hours = if (minutes >= 24 * 60) (minutes + 59) / 60 else minutes / 60
    val parts = if (hours >= 24) {
        listOf(count(hours / 24, "den", "dny", "dní"), count(hours % 24, "hodinu", "hodiny", "hodin"))
    } else {
        listOf(count(hours, "hodinu", "hodiny", "hodin"), count(minutes % 60, "minutu", "minuty", "minut"))
    }
    return parts.filterNotNull().joinToString(" a ")
}

private fun count(n: Long, one: String, few: String, many: String) = when (n) {
    0L -> null
    1L -> "1 $one"
    in 2..4 -> "$n $few"
    else -> "$n $many"
}
