package cz.antiscrol.shorts.ui

import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cz.antiscrol.shorts.BuildConfig
import cz.antiscrol.shorts.R
import cz.antiscrol.shorts.Settings
import cz.antiscrol.shorts.guard.INSTAGRAM
import cz.antiscrol.shorts.guard.YOUTUBE

enum class Status {
    /** The permission has not been given yet. */
    SETUP,

    /** Allowed in the settings, but the system is not running the service. */
    STUCK,
    PAUSED,
    ON,
}

@Composable
fun MainScreen(
    status: Status,
    settings: Settings,
    installed: Set<String>,
    onSettingsChanged: (Settings) -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onOpenApp: (String) -> Unit,
    onSendDiary: () -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().systemBarsPadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (status == Status.SETUP || status == Status.STUCK) {
                    Setup(status == Status.STUCK, onOpenAccessibility, onOpenAppInfo)
                } else {
                    Home(settings, installed, onSettingsChanged, onOpenApp, onSendDiary)
                }
                Text(
                    "AntiScrol Plus ${BuildConfig.VERSION_NAME}  ·  bez reklam, bez internetu",
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------- first run

@Composable
private fun Setup(stuck: Boolean, onOpenAccessibility: () -> Unit, onOpenAppInfo: () -> Unit) {
    Column(Modifier.padding(horizontal = 6.dp)) {
        Spacer(Modifier.height(12.dp))
        LogoMark(64.dp)
        Spacer(Modifier.height(28.dp))
        Text(
            if (stuck) "Ochrana se zastavila." else "Instagram i YouTube.\nJen bez nekonečna.",
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            if (stuck) {
                "Povolení máš zapnuté, ale telefon službu zastavil. Vypni AntiScrol Plus v Usnadnění přístupu a zase ho zapni."
            } else {
                "Obě aplikace používáš dál jako dosud. AntiScrol tě jen vrátí zpět, když otevřeš Reels nebo Shorts."
            },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
    }

    Section {
        Step(1, "Otevři Usnadnění přístupu", "Tlačítkem níže.")
        Step(2, "Najdi AntiScrol Plus", "Bývá v části Stažené nebo Nainstalované aplikace.")
        Step(3, "Zapni ho a potvrď", "Pak se vrať sem.")
    }

    PrimaryButton("Otevřít Usnadnění přístupu", onOpenAccessibility)

    if (Build.VERSION.SDK_INT >= 33 && !stuck) {
        Section(R.drawable.ic_help, "Je volba šedá nebo píše „Omezené nastavení“?") {
            Body(
                "Android tak chrání aplikace stažené mimo Obchod Play. Nejdřív na AntiScrol Plus v Usnadnění přístupu " +
                    "klepni, pak otevři Informace o aplikaci, vpravo nahoře ⋮ a Povolit omezená nastavení. Potom to zkus znovu.",
            )
            Spacer(Modifier.height(14.dp))
            OutlinedButton(onClick = onOpenAppInfo, shape = CircleShape) { Text("Informace o aplikaci") }
        }
    }

    Section(R.drawable.ic_shield, "K čemu to povolení je") {
        Body(
            "Aplikace díky němu pozná, která obrazovka Instagramu nebo YouTube je otevřená, a může za tebe stisknout Zpět. " +
                "Texty ani zprávy nečte. U ostatních aplikací zjišťuje jen to, že jsi do nich přešel. Nemá přístup k internetu.",
        )
    }
}

@Composable
private fun Step(number: Int, title: String, text: String) {
    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Badge {
            Text("$number", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Body(text)
        }
    }
}

// ---------------------------------------------------------------------- running

@Composable
private fun Home(
    settings: Settings,
    installed: Set<String>,
    onChange: (Settings) -> Unit,
    onOpenApp: (String) -> Unit,
    onSendDiary: () -> Unit,
) {
    Row(Modifier.padding(start = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        LogoMark(44.dp)
        Spacer(Modifier.width(14.dp))
        Text("AntiScrol Plus", style = MaterialTheme.typography.titleLarge)
    }

    StatusCard(settings.enabled) { onChange(settings.copy(enabled = it)) }

    AppCard(R.drawable.ic_photo, "Instagram", INSTAGRAM in installed, { onOpenApp(INSTAGRAM) }) {
        Toggle("Bez Reels", "Vrátí tě zpět. Reel ze zprávy nebo z odkazu se přehraje, ale jen ten jeden.", settings.reels, settings.enabled) {
            onChange(settings.copy(reels = it))
        }
        Toggle("Krátký feed", "Po pár příspěvcích tě vrátí nahoru ke stories.", settings.feed, settings.enabled) {
            onChange(settings.copy(feed = it))
        }
        Toggle("Krátké Objevovat", "Po chvíli scrollování tě vrátí nahoru. Hledat můžeš dál.", settings.explore, settings.enabled) {
            onChange(settings.copy(explore = it))
        }
    }

    AppCard(R.drawable.ic_play, "YouTube", YOUTUBE in installed, { onOpenApp(YOUTUBE) }) {
        Toggle("Bez Shorts", "Vrátí tě zpět. Short z odkazu se přehraje, ale jen ten jeden.", settings.shorts, settings.enabled) {
            onChange(settings.copy(shorts = it))
        }
    }

    Section(R.drawable.ic_help, "Něco nesedí?") {
        Body(
            "Udělej v Instagramu nebo YouTube to, co nefunguje, vrať se sem a pošli záznam. Jsou v něm jen názvy prvků " +
                "na obrazovce, žádné texty, jména ani zprávy.",
        )
        Spacer(Modifier.height(14.dp))
        OutlinedButton(onClick = onSendDiary, shape = CircleShape) { Text("Poslat záznam") }
    }
}

@Composable
private fun AppCard(
    @DrawableRes icon: Int,
    name: String,
    installed: Boolean,
    onOpen: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Section {
        Row(Modifier.padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon)
            Spacer(Modifier.width(14.dp))
            Text(name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (installed) TextButton(onClick = onOpen) { Text("Otevřít") }
        }
        if (installed) content() else Body("V telefonu není. Až aplikaci nainstaluješ, ochrana v ní začne fungovat sama.")
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun Toggle(title: String, text: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .alpha(if (enabled) 1f else 0.5f)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(2.dp))
            Body(text)
        }
        Spacer(Modifier.width(16.dp))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun StatusCard(on: Boolean, onEnabledChanged: (Boolean) -> Unit) {
    val background = if (on) Color(0xFF15302A) else MaterialTheme.colorScheme.surfaceContainerHigh
    val title = if (on) Color.White else MaterialTheme.colorScheme.onSurface
    val text = if (on) Color(0xFFB7CFC6) else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(background)
            .toggleable(value = on, role = Role.Switch, onValueChange = onEnabledChanged)
            .animateContentSize()
            .padding(horizontal = 24.dp, vertical = 26.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(if (on) "Ochrana běží" else "Ochrana je vypnutá", style = MaterialTheme.typography.headlineSmall, color = title)
            Spacer(Modifier.height(4.dp))
            Text(
                if (on) "Reels a Shorts tě vrátí zpět." else "Instagram i YouTube teď fungují bez omezení.",
                style = MaterialTheme.typography.bodyMedium,
                color = text,
            )
        }
        Spacer(Modifier.width(16.dp))
        Switch(
            checked = on,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedTrackColor = Color(0xFF8ED8BF),
                checkedThumbColor = Color(0xFF0B3328),
            ),
        )
    }
}

// ---------------------------------------------------------------------- shared pieces

@Composable
private fun Section(@DrawableRes icon: Int? = null, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = if (title == null) 12.dp else 20.dp)) {
            if (icon != null && title != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(icon)
                    Spacer(Modifier.width(14.dp))
                    Text(title, style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(12.dp))
            }
            content()
        }
    }
}

@Composable
private fun PrimaryButton(text: String, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = CircleShape) {
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun Body(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun IconBadge(@DrawableRes icon: Int) = Badge {
    Icon(
        painterResource(icon),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.size(20.dp),
    )
}

@Composable
private fun Badge(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun LogoMark(size: Dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(Color(0xFF15302A)),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.requiredSize(size * 1.5f),
        )
    }
}
