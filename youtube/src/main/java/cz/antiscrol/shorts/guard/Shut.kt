package cz.antiscrol.shorts.guard

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import cz.antiscrol.shorts.core.Rules

/**
 * The apps that are closed as a whole while the lock holds, because the guards cannot tell what is in them
 * or there is nothing but endless videos: TikTok and browsers missing in [Guarded.BROWSERS].
 */
class Shut(context: Context) {
    private val packages = context.packageManager

    fun has(name: String, rules: Rules): Boolean =
        rules.enabled && (name in TIKTOK || rules.web && name !in Guarded.BROWSERS && browsers(name).isNotEmpty())

    /** Those that are installed now, as the user knows them. */
    fun titles(rules: Rules): List<String> =
        (TIKTOK + browsers(null)).filter { has(it, rules) }.mapNotNull(::title).distinct()

    /** Null when it is not installed. */
    fun title(name: String): String? =
        runCatching { packages.getApplicationLabel(packages.getApplicationInfo(name, 0)).toString() }.getOrNull()

    /** An address without a site is opened only by apps for all of them, which is how Android itself tells a browser. */
    private fun browsers(name: String?): Set<String> {
        val anySite = Intent(Intent.ACTION_VIEW, Uri.fromParts("https", "", null)).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(name)
        return packages.queryIntentActivities(anySite, PackageManager.MATCH_ALL).map { it.activityInfo.packageName }.toSet()
    }

    private companion object {
        /** By regions, the light versions and the Chinese one. All are listed in the manifest, too. */
        val TIKTOK = setOf(
            "com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.ss.android.ugc.aweme",
            "com.zhiliaoapp.musically.go", "com.tiktok.lite.go",
        )
    }
}
