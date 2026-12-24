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
import cz.antiscrol.shorts.guard.Guarded
import cz.antiscrol.shorts.guard.ShortsService
import cz.antiscrol.shorts.core.Rules
import cz.antiscrol.shorts.ui.MainScreen
import cz.antiscrol.shorts.ui.AntiScrolTheme
import cz.antiscrol.shorts.ui.Status
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private lateinit var prefs: Prefs

    // Checked again on every return from the system settings.
    private var allowed by mutableStateOf(false)
    private var installed by mutableStateOf(emptySet<Guarded>())
    private var rules by mutableStateOf(Rules())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        prefs = Prefs(this)
        rules = prefs.rules
        setContent {
            val running by ShortsService.running.collectAsStateWithLifecycle()
            // After a cold start the system needs a moment to connect the service again.
            var waited by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                delay(2_000)
                waited = true
            }
            AntiScrolTheme {
                MainScreen(
                    status = when {
                        (running || allowed && !waited) -> if (rules.enabled) Status.ON else Status.PAUSED
                        allowed -> Status.STUCK
                        else -> Status.SETUP
                    },
                    rules = rules,
                    installed = installed,
                    onRulesChanged = { rules = it; prefs.rules = it },
                    onOpenAccessibility = ::openAccessibilitySettings,
                    onOpenAppInfo = ::openAppInfo,
                    onSendDiary = ::sendDiary,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        allowed = isServiceAllowed(this)
        ShortsService.refreshRunning()
        installed = Guarded.entries.filter { app -> app.packages.any { packageManager.getLaunchIntentForPackage(it) != null } }.toSet()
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
        fun version(name: String) = runCatching { packageManager.getPackageInfo(name, 0).versionName }.getOrNull()
        val text = buildString {
            appendLine("AntiScrol ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}")
            for (app in Guarded.entries) for (name in app.packages) version(name)?.let { appendLine("${app.title} $it") }
            appendLine("$rules, running=${ShortsService.running.value}")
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
