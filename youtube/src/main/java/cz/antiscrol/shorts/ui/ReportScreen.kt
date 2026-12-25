package cz.antiscrol.shorts.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import cz.antiscrol.shorts.ReportKind
import cz.antiscrol.shorts.Reports

/** Writing to the author. Leaves only through an app the user sends it from. */
@Composable
fun ReportScreen(kind: ReportKind, reports: Reports, onBack: () -> Unit) {
    val colors = LocalPalette.current
    var words by rememberSaveable { mutableStateOf("") }
    var withLog by rememberSaveable { mutableStateOf(kind == ReportKind.BUG) }
    var reading by rememberSaveable { mutableStateOf(false) }
    var noMail by rememberSaveable { mutableStateOf(false) }
    // What is shown is what is sent.
    val log = remember { if (kind == ReportKind.BUG) reports.log() else null }
    BackHandler(onBack = onBack)

    Column(
        Modifier.fillMaxSize().background(colors.page).verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
    ) {
        Column(Modifier.fillMaxWidth().background(colors.on).statusBarsPadding().padding(horizontal = EDGE).padding(top = 8.dp, bottom = 24.dp)) {
            Link("Zpět", onBack, colors.inkOn)
            Spacer(Modifier.height(20.dp))
            Text(kind.title, style = Type.headline, color = colors.inkOn)
        }
        Column(Modifier.padding(horizontal = EDGE).padding(top = 24.dp, bottom = 28.dp)) {
            Text(kind.hint, style = Type.text, color = colors.ink)
            Spacer(Modifier.height(8.dp))
            BasicTextField(
                value = words,
                onValueChange = { words = it },
                textStyle = Type.text.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.ink),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().clip(SHAPE).background(colors.well).heightIn(min = 140.dp).padding(16.dp)
                    .semantics { contentDescription = kind.hint },
            )

            if (log != null) {
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth().clip(SHAPE).toggleable(value = withLog, role = Role.Checkbox) { withLog = it }.padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(withLog, null, colors = CheckboxDefaults.colors(checkedColor = colors.ink, checkmarkColor = colors.page, uncheckedColor = colors.quiet))
                    Spacer(Modifier.width(12.dp))
                    Text("Přiložit záznam", style = Type.text, color = colors.ink)
                }
                Quiet(
                    "Pomůže najít příčinu. Jsou v něm názvy a pohyby prvků na obrazovce a verze hlídaných aplikací, " +
                        "žádné příspěvky, zprávy ani adresy. Nejvíc pomůže, když chybu těsně předtím zopakuješ.",
                )
                Link(if (reading) "Skrýt záznam" else "Přečíst si záznam", { reading = !reading })
                if (reading) Text(log, style = Type.small, color = colors.quiet, modifier = Modifier.alpha(if (withLog) 1f else 0.45f))
            }

            val ready = words.isNotBlank()
            val attached = log.takeIf { withLog }
            Spacer(Modifier.height(16.dp))
            Button("Otevřít v e-mailu", colors.ink, colors.page, enabled = ready) { noMail = !reports.mail(kind, words, attached) }
            Spacer(Modifier.height(10.dp))
            Quiet(
                if (noMail) "V telefonu není žádná aplikace na e-maily. Pošli to jinak, nebo napiš na ${Reports.ADDRESS}."
                else "Odejde, až to v e-mailu odešleš. AntiScrol sám nic neposílá.",
            )
            if (ready) Link("Poslat jinak", { reports.share(kind, words, attached) })
        }
    }
}
