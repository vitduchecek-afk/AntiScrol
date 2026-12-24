package cz.antiscrol.shorts

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import cz.antiscrol.shorts.guard.Diary
import cz.antiscrol.shorts.guard.Guarded
import cz.antiscrol.shorts.guard.ShortsService

enum class ReportKind(val title: String, val hint: String) {
    BUG("Něco nefunguje", "Co se stalo a ve které aplikaci?"),
    IDEA("Mám nápad", "Co by měl AntiScrol umět, nebo co by šlo udělat líp?"),
}

/** Messages to the author. The app has no internet: it only prepares them for the user's own e-mail app. */
class Reports(private val context: Context) {
    /** What the guard saw, for a report of a problem. The user can read it first and leave it out. */
    fun log() = buildString {
        for (app in Guarded.entries) for (name in app.packages) version(name)?.let { appendLine("${app.title} $it") }
        appendLine("${Prefs(context).rules}, running=${ShortsService.running.value}, lock=${Locks(context).left() / 1000} s")
        appendLine()
        append(Diary.text())
    }

    /** False when there is no app for e-mails. */
    fun mail(kind: ReportKind, words: String, log: String?): Boolean {
        // The documented way; "mailto:" leaves only apps for e-mails.
        val mail = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(ADDRESS))
            .putExtra(Intent.EXTRA_SUBJECT, "AntiScrol: ${kind.title}")
            .putExtra(Intent.EXTRA_TEXT, text(kind, words, log))
        return runCatching { context.startActivity(mail) }.isSuccess
    }

    fun share(kind: ReportKind, words: String, log: String?) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "AntiScrol: ${kind.title}")
            .putExtra(Intent.EXTRA_TEXT, text(kind, words, log))
        context.startActivity(Intent.createChooser(send, if (words.isBlank()) "Poslat záznam" else "Poslat zprávu"))
    }

    private fun text(kind: ReportKind, words: String, log: String?) = buildString {
        if (words.isNotBlank()) {
            appendLine(words.trim())
            appendLine()
        }
        append("AntiScrol ${BuildConfig.VERSION_NAME}")
        if (kind == ReportKind.BUG) append(", Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine()
        if (log != null) append(log)
    }

    private fun version(name: String) = runCatching { context.packageManager.getPackageInfo(name, 0).versionName }.getOrNull()

    companion object {
        /**
         * Until [ADDRESS] exists, released versions only hand over the log to an app the user picks.
         * Debug ones have the whole form, so that it stays tested. Then set it to true.
         */
        val OPEN = BuildConfig.DEBUG

        const val ADDRESS = "antiscrol@dukvit.cz"
    }
}
