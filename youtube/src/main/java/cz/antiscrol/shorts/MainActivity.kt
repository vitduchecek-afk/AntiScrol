package cz.antiscrol.shorts

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings as SystemSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import cz.antiscrol.shorts.guard.Guarded
import cz.antiscrol.shorts.guard.ShortsService
import cz.antiscrol.shorts.core.Rules
import cz.antiscrol.shorts.ui.MainScreen
import cz.antiscrol.shorts.ui.ReportScreen
import cz.antiscrol.shorts.ui.AntiScrolTheme
import cz.antiscrol.shorts.ui.Status
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var prefs: Prefs
    private lateinit var locks: Locks

    // Checked again on every return from the system settings.
    private var allowed by mutableStateOf(false)
    private var installed by mutableStateOf(emptySet<Guarded>())
    private var rules by mutableStateOf(Rules())
    private var locked by mutableLongStateOf(0L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        prefs = Prefs(this)
        rules = prefs.rules
        locks = Locks(this)
        locked = locks.left()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                locks.keep()
                while (true) {
                    locked = locks.left()
                    delay(1_000)
                }
            }
        }
        val reports = Reports(this)
        setContent {
            val running by ShortsService.running.collectAsStateWithLifecycle()
            // After a cold start the system needs a moment to connect the service again.
            var waited by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                delay(2_000)
                waited = true
            }
            var report by rememberSaveable { mutableStateOf<ReportKind?>(null) }
            AntiScrolTheme {
                val writing = report
                if (writing != null) ReportScreen(writing, reports) { report = null }
                else MainScreen(
                    status = when {
                        (running || allowed && !waited) -> if (rules.enabled) Status.ON else Status.PAUSED
                        allowed -> Status.STUCK
                        else -> Status.SETUP
                    },
                    rules = rules,
                    installed = installed,
                    onRulesChanged = { if (locks.left() == 0L) { rules = it; prefs.rules = it } },
                    onOpenAccessibility = ::openAccessibilitySettings,
                    onOpenAppInfo = ::openAppInfo,
                    locked = locked,
                    onLock = { locks.start(it.ms); locked = locks.left() },
                    onReport = { if (Reports.OPEN) report = it else reports.share(it, "", reports.log()) },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        allowed = isServiceAllowed(this)
        ShortsService.refreshRunning()
        // Not sooner: the answer of the system, for which a lock may be waiting, comes just before this.
        if (locks.left() == 0L) LockAdmin.release(this)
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
