package cz.antiscrol.shorts

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cz.antiscrol.shorts.guard.ShortsService
import cz.antiscrol.shorts.guard.YOUTUBE
import cz.antiscrol.shorts.ui.MainScreen
import cz.antiscrol.shorts.ui.ShortsTheme
import cz.antiscrol.shorts.ui.Status
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private lateinit var prefs: Prefs

    // Checked again on every return from the system settings.
    private var allowed by mutableStateOf(false)
    private var youTubeInstalled by mutableStateOf(true)
    private var enabled by mutableStateOf(true)
    private var coverTheme by mutableStateOf(CoverTheme.SYSTEM)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        prefs = Prefs(this)
        enabled = prefs.enabled
        coverTheme = prefs.coverTheme
        setContent {
            val running by ShortsService.running.collectAsStateWithLifecycle()
            // After a cold start the system needs a moment to connect the service again.
            var waited by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                delay(2_000)
                waited = true
            }
            ShortsTheme {
                MainScreen(
                    status = when {
                        (running || allowed && !waited) -> if (enabled) Status.ON else Status.PAUSED
                        allowed -> Status.STUCK
                        else -> Status.SETUP
                    },
                    youTubeInstalled = youTubeInstalled,
                    coverTheme = coverTheme,
                    onEnabledChanged = { enabled = it; prefs.enabled = it },
                    onCoverThemeChanged = { coverTheme = it; prefs.coverTheme = it },
                    onOpenAccessibility = ::openAccessibilitySettings,
                    onOpenAppInfo = ::openAppInfo,
                    onOpenYouTube = ::openYouTube,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        allowed = isServiceAllowed(this)
        ShortsService.refreshRunning()
        youTubeInstalled = packageManager.getLaunchIntentForPackage(YOUTUBE) != null
    }

    private fun openAccessibilitySettings() {
        val service = ComponentName(this, ShortsService::class.java).flattenToString()
        val highlight = Bundle().apply { putString(":settings:fragment_args_key", service) }
        open(
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                // Scrolls to this app and highlights it where the settings support it.
                .putExtra(":settings:fragment_args_key", service)
                .putExtra(":settings:show_fragment_args", highlight),
        )
    }

    private fun openAppInfo() =
        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))

    private fun openYouTube() {
        packageManager.getLaunchIntentForPackage(YOUTUBE)?.let(::open)
    }

    private fun open(intent: Intent) {
        runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) } }
    }

    private fun isServiceAllowed(context: Context): Boolean {
        val ours = ComponentName(context, ShortsService::class.java)
        return Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == ours }
    }
}
