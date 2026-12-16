package cz.antiscrol.core

/**
 * The daily time allowance for the home feed. Pure value class so the rules are testable.
 *
 * @param limitMinutes minutes per day; 0 means the feed stays hidden all the time
 * @param usedSeconds seconds the feed has been open on [day]
 * @param day the local date as epoch day ([java.time.LocalDate.toEpochDay])
 */
data class FeedBudget(val limitMinutes: Int, val usedSeconds: Int, val day: Long) {

    val enabled: Boolean get() = limitMinutes > 0

    val limitSeconds: Int get() = limitMinutes.coerceAtLeast(0) * 60

    val remainingSeconds: Int get() = (limitSeconds - usedSeconds).coerceAtLeast(0)

    val canOpen: Boolean get() = enabled && remainingSeconds > 0

    /** The usage starts from zero every new day. */
    fun on(today: Long): FeedBudget = if (today == day) this else copy(usedSeconds = 0, day = today)

    fun consume(seconds: Int): FeedBudget = copy(usedSeconds = (usedSeconds + seconds.coerceAtLeast(0)))

    fun withLimit(minutes: Int): FeedBudget = copy(limitMinutes = minutes.coerceIn(0, MAX_MINUTES))

    companion object {
        const val MAX_MINUTES = 240

        /** The choices offered in the settings. 0 = no feed at all. */
        val CHOICES = listOf(0, 5, 10, 15, 30, 60)

        /** "12:05" for the countdown. */
        fun clock(seconds: Int): String {
            val s = seconds.coerceAtLeast(0)
            return "%d:%02d".format(s / 60, s % 60)
        }
    }
}
