package cz.antiscrol.shorts.guard

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import cz.antiscrol.shorts.core.Rules

/**
 * The apps that are closed as a whole: those the user chose and, while the lock holds, also those the guards
 * cannot tell anything about or with nothing but endless videos: TikTok and browsers missing in [Guarded.BROWSERS].
 */
class Shut(context: Context) {
    private val packages = context.packageManager

    fun has(name: String, rules: Rules, locked: Boolean): Boolean {
        if (!rules.enabled) return false
        if (Guarded.entries.any { it.site in rules.closed && name in it.packages }) return true
        return locked && (name in Guarded.TIKTOK.packages || rules.web && name !in Guarded.BROWSERS && browsers(name).isNotEmpty())
    }

    /** Those that are installed now, as the user knows them. */
    fun titles(rules: Rules, locked: Boolean): List<String> =
        (Guarded.entries.flatMap { it.packages.asList() } + browsers(null)).filter { has(it, rules, locked) }.mapNotNull(::title).distinct()

    /** Null when it is not installed. */
    fun title(name: String): String? =
        runCatching { packages.getApplicationLabel(packages.getApplicationInfo(name, 0)).toString() }.getOrNull()

    /** An address without a site is opened only by apps for all of them, which is how Android itself tells a browser. */
    private fun browsers(name: String?): Set<String> {
        val anySite = Intent(Intent.ACTION_VIEW, Uri.fromParts("https", "", null)).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(name)
        return packages.queryIntentActivities(anySite, PackageManager.MATCH_ALL).map { it.activityInfo.packageName }.toSet()
    }
}
