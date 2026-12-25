package cz.antiscrol.shorts.guard

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The last things the guard did, for reports of problems. Kept in memory only, and only what the guard
 * saw of the two apps: names of their elements, never texts, people or other apps.
 */
object Diary {
    private const val MAX_LINES = 250
    private val lines = ArrayDeque<String>()
    private val time = SimpleDateFormat("HH:mm:ss", Locale.ROOT)

    @Synchronized
    fun add(line: String) {
        if (lines.size == MAX_LINES) lines.removeFirst()
        lines += "${time.format(Date())} $line"
    }

    @Synchronized
    fun text(): String = lines.joinToString("\n").ifEmpty { "(zatím nic)" }
}
