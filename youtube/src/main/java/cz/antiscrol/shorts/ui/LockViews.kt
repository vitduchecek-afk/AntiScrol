package cz.antiscrol.shorts.ui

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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cz.antiscrol.shorts.core.LockTime
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** "neděle 27. prosince, 14:20" */
fun endOf(left: Long): String =
    LocalDateTime.now().plus(left, ChronoUnit.MILLIS).format(DateTimeFormatter.ofPattern("EEEE d. MMMM, H:mm", Locale.forLanguageTag("cs")))

/** Choosing how long to lock the settings for. Asks once more: there is no way back. */
@Composable
fun LockChoice(enabled: Boolean, onLock: (LockTime) -> Unit) {
    val colors = LocalPalette.current
    var chosen by rememberSaveable { mutableStateOf<LockTime?>(null) }
    var asking by rememberSaveable { mutableStateOf(false) }

    Quiet("Až bude palec chtít výjimku, nedostane ji. Dokud zámek běží, nastavení tu nezměníš a hlídání tu nevypneš.")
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
    val time = chosen?.takeIf { enabled } ?: return
    Spacer(Modifier.height(12.dp))
    Button("Zamknout na ${time.title}", colors.ink, colors.page) { asking = true }

    if (asking) AlertDialog(
        onDismissRequest = { asking = false },
        containerColor = colors.page,
        titleContentColor = colors.ink,
        textContentColor = colors.quiet,
        shape = SHAPE,
        title = { Text("Zamknout na ${time.title.replace(' ', '\u00A0')}?", style = Type.app) },
        text = { Text("Odemkne se: ${endOf(time.ms)}. Dřív to tady zrušit nepůjde.", style = Type.text) },
        confirmButton = {
            TextButton(onClick = { asking = false; chosen = null; onLock(time) }) { Text("Zamknout", style = Type.chosen, color = colors.ink) }
        },
        dismissButton = {
            TextButton(onClick = { asking = false }) { Text("Ještě ne", style = Type.chosen, color = colors.quiet) }
        },
    )
}
