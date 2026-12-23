package cz.antiscrol.shorts

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings as SystemSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cz.antiscrol.shorts.guard.Diary
import cz.antiscrol.shorts.guard.INSTAGRAM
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
    private var installed by mutableStateOf(emptySet<String>())
    private var settings by mutableStateOf(Settings())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        prefs = Prefs(this)
        settings = prefs.settings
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
                        (running || allowed && !waited) -> if (settings.enabled) Status.ON else Status.PAUSED
                        allowed -> Status.STUCK
                        else -> Status.SETUP
                    },
                    settings = settings,
                    installed = installed,
                    onSettingsChanged = { settings = it; prefs.settings = it },
                    onOpenAccessibility = ::openAccessibilitySettings,
                    onOpenAppInfo = ::openAppInfo,
                    onOpenApp = { app -> packageManager.getLaunchIntentForPackage(app)?.let(::open) },
                    onSendDiary = ::sendDiary,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        allowed = isServiceAllowed(this)
        ShortsService.refreshRunning()
        installed = listOf(INSTAGRAM, YOUTUBE).filter { packageManager.getLaunchIntentForPackage(it) != null }.toSet()
    }

    private fun openAccessibilitySettings() {
        val service = ComponentName(this, ShortsService::class.java).flattenToString()
        val highlight = Bundle().apply { putString(":settings:fragment_args_key", service) }
        open(
            Intent(SystemSettings.ACTION_ACCESSIBILITY_SETTINGS)
                // Scrolls to this app and highlights it where the settings support it.
                .putExtra(":settings:fragment_args_key", service)
                .putExtra(":settings:show_fragment_args", highlight),
        )
    }

    private fun openAppInfo() =
        open(Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))

    /** Hands the troubleshooting log over to an app the user picks. Nothing is sent by itself. */
    private fun sendDiary() {
        fun version(app: String) = runCatching { packageManager.getPackageInfo(app, 0).versionName }.getOrNull() ?: "není"
        val text = buildString {
            appendLine("AntiScrol Plus ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Instagram ${version(INSTAGRAM)}, YouTube ${version(YOUTUBE)}")
            appendLine("$settings, running=${ShortsService.running.value}")
            appendLine()
            append(Diary.text())
        }
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        startActivity(Intent.createChooser(send, "Poslat záznam"))
    }

    private fun open(intent: Intent) {
        runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { runCatching { startActivity(Intent(SystemSettings.ACTION_SETTINGS)) } }
    }

    private fun isServiceAllowed(context: Context): Boolean {
        val ours = ComponentName(context, ShortsService::class.java)
        return SystemSettings.Secure.getString(contentResolver, SystemSettings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == ours }
    }
}
