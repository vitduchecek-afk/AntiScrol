package cz.antiscrol.shorts.ui

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cz.antiscrol.shorts.LockAdmin
import cz.antiscrol.shorts.core.LockTime
import cz.antiscrol.shorts.core.Rules
import cz.antiscrol.shorts.guard.Shut
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** "neděle 27. prosince, 14:20" */
fun endOf(left: Long): String =
    LocalDateTime.now().plus(left, ChronoUnit.MILLIS).format(DateTimeFormatter.ofPattern("EEEE d. MMMM, H:mm", Locale.forLanguageTag("cs")))

/** Choosing how long to lock the settings for. Asks once more: there is no way back. */
@Composable
fun LockChoice(enabled: Boolean, rules: Rules, onLock: (LockTime) -> Unit) {
    val colors = LocalPalette.current
    var chosen by rememberSaveable { mutableStateOf<LockTime?>(null) }
    var asking by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    // Waiting for the system to ask whether AntiScrol may administer the device.
    var waiting by rememberSaveable { mutableStateOf<LockTime?>(null) }
    var refused by rememberSaveable { mutableStateOf<LockTime?>(null) }
    var shortcut by rememberSaveable { mutableStateOf(false) }
    val lock = { time: LockTime ->
        chosen = null
        refused = null
        onLock(time)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val time = waiting
        waiting = null
        if (time != null) if (LockAdmin.isOn(context)) lock(time) else refused = time
    }
    val ask = { time: LockTime ->
        refused = null
        waiting = time
        // Some phones have no such screen.
        if (runCatching { permission.launch(LockAdmin.request(context)) }.isFailure) refused = time
    }

    Quiet("Až bude palec chtít výjimku, nedostane ji. Dokud zámek běží, AntiScrol nezměníš, nevypneš ani neodinstaluješ.")
    Spacer(Modifier.height(14.dp))
    Column(Modifier.fillMaxWidth().clip(SHAPE).background(colors.well).selectableGroup().semantics { contentDescription = "Zámek" }) {
        for (row in LockTime.entries.chunked(4)) Row {
            for (time in row) {
                val on = time == chosen
                Box(
                    Modifier
                        .weight(1f)
                        .clip(SHAPE)
                        .background(if (on) colors.sun else Color.Transparent)
                        .selectable(selected = on, enabled = enabled, role = Role.RadioButton) { chosen = if (on) null else time }
                        .heightIn(min = 50.dp)
                        .padding(horizontal = 4.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        time.title,
                        style = if (on) Type.chosen else Type.small.copy(lineHeight = Type.chosen.lineHeight),
                        color = if (on) colors.onSun else colors.quiet,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
    refused?.let { time ->
        Question(
            "Půjde odinstalovat",
            "Bez toho povolení se AntiScrol nedá uchránit před odinstalováním. Všechno ostatní zámek pohlídá.",
            "Zkusit znovu" to { ask(time) }, "Zamknout i tak" to { lock(time) }, onDismiss = { refused = null },
        )
    }
    if (shortcut) Question(
        "Nejdřív zruš zkratku",
        "AntiScrol má v Usnadnění přístupu zkratku, třeba podržení tlačítek hlasitosti. Tou by šel vypnout i zamčený. Zruš ji tam a zamkni znovu.",
        "Otevřít nastavení" to { shortcut = false; runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } },
        "Zavřít" to { shortcut = false }, onDismiss = { shortcut = false },
    )
    val time = chosen?.takeIf { enabled } ?: return
    Spacer(Modifier.height(12.dp))
    Button("Zamknout na ${time.title}", colors.ink, colors.page) { asking = true }

    val shut = remember(asking, rules) { if (asking) Shut(context).run { titles(rules, locked = true) - titles(rules, locked = false).toSet() } else emptyList() }
    if (asking) Question(
        "Zamknout na ${time.title.replace(' ', '\u00A0')}?",
        "Odemkne se: ${endOf(time.ms)}. Do té doby AntiScrol nezměníš, nevypneš ani neodinstaluješ, a to ani v nastavení telefonu. " +
            "Zrušit to předem nejde." +
            (if (shut.isEmpty()) "" else "\n\nCelé se zavřou aplikace, které hlídat neumí: ${shut.joinToString()}.") +
            if (LockAdmin.isOn(context)) "" else "\n\nTelefon se teď zeptá, jestli smí AntiScrol spravovat zařízení. " +
                "Hlídá se tím odinstalování, po odemčení se toho sám vzdá.",
        "Zamknout" to { asking = false; if (LockAdmin.hasShortcut(context)) shortcut = true else ask(time) },
        "Ještě ne" to { asking = false },
        onDismiss = { asking = false },
    )
}

@Composable
private fun Question(title: String, text: String, yes: Pair<String, () -> Unit>, no: Pair<String, () -> Unit>, onDismiss: () -> Unit) {
    val colors = LocalPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.page,
        titleContentColor = colors.ink,
        textContentColor = colors.quiet,
        shape = SHAPE,
        title = { Text(title, style = Type.app) },
        text = { Text(text, style = Type.text) },
        confirmButton = { TextButton(onClick = yes.second) { Text(yes.first, style = Type.chosen, color = colors.ink) } },
        dismissButton = { TextButton(onClick = no.second) { Text(no.first, style = Type.chosen, color = colors.quiet) } },
    )
}
