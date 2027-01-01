package cz.antiscrol.shorts.ui

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import cz.antiscrol.shorts.BuildConfig
import cz.antiscrol.shorts.ReportKind
import cz.antiscrol.shorts.Reports
import cz.antiscrol.shorts.core.Feed
import cz.antiscrol.shorts.core.LockTime
import cz.antiscrol.shorts.core.Rules
import cz.antiscrol.shorts.core.Shorts
import cz.antiscrol.shorts.core.inWords
import cz.antiscrol.shorts.guard.Guarded
import cz.antiscrol.shorts.guard.Shut
import java.time.LocalDate

enum class Status {
    /** The accessibility permission is missing. */
    SETUP,

    /** The permission is there, but the system does not run the service. */
    STUCK,
    ON,
    PAUSED,
}

/**
 * The app puts a full stop after scrolling, and so does its screen: "Dost." while it guards,
 * "Ještě…" while it does not. The same dots mark every single choice below.
 */
@Composable
fun MainScreen(
    status: Status,
    rules: Rules,
    installed: Set<Guarded>,
    onRulesChanged: (Rules) -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit,
    /** How long the settings stay locked, 0 when they are open. */
    locked: Long,
    onLock: (LockTime) -> Unit,
    onReport: (ReportKind) -> Unit,
) {
    val colors = LocalPalette.current
    val top by animateColorAsState(if (status == Status.PAUSED) colors.off else colors.on, tween(350), label = "top")
    Column(Modifier.fillMaxSize().background(colors.page).verticalScroll(rememberScrollState())) {
        when (status) {
            Status.SETUP, Status.STUCK -> Setup(status == Status.STUCK, onOpenAccessibility, onOpenAppInfo)
            Status.ON, Status.PAUSED -> if (locked > 0) Locked(locked, rules, onReport) else Home(top, rules, installed, onRulesChanged, onLock, onReport)
        }
        Text(
            "AntiScrol ${BuildConfig.VERSION_NAME}. Bez reklam, bez účtu a bez internetu.",
            style = Type.small,
            color = colors.quiet,
            modifier = Modifier.padding(horizontal = EDGE).padding(top = 36.dp, bottom = 28.dp).navigationBarsPadding(),
        )
    }
    // Keeps the clock readable when the page is scrolled.
    Spacer(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(top))
}

internal val EDGE = 24.dp

// ---------------------------------------------------------------------- first run

@Composable
private fun Setup(stuck: Boolean, onOpenAccessibility: () -> Unit, onOpenAppInfo: () -> Unit) {
    val colors = LocalPalette.current
    Column(Modifier.fillMaxWidth().background(colors.on).statusBarsPadding().padding(horizontal = EDGE).padding(top = 20.dp, bottom = 28.dp)) {
        Text("AntiScrol", style = Type.name, color = colors.inkOn)
        Spacer(Modifier.height(44.dp))
        Text(if (stuck) "Hlídač usnul." else "Feed nemá konec. Udělej za ním tečku.", style = Type.headline, color = colors.inkOn)
        Spacer(Modifier.height(16.dp))
        Text(
            if (stuck) "Povolení máš zapnuté, ale telefon AntiScrol zastavil. V Usnadnění přístupu ho vypni a zase zapni."
            else "Instagram, YouTube i ostatní aplikace ti zůstanou. AntiScrol tě jen vrátí, když tě začnou vtahovat.",
            style = Type.text,
            color = colors.inkOn,
        )
        Spacer(Modifier.height(26.dp))
        Button("Otevřít Usnadnění přístupu", colors.inkOn, if (colors.inkOn == colors.sun) colors.onSun else Color.White, onClick = onOpenAccessibility)
    }

    Column(Modifier.padding(horizontal = EDGE)) {
        Title("Jak ho zapnout")
        Step(1, "V Usnadnění přístupu najdi AntiScrol. Bývá v části Stažené nebo Nainstalované aplikace.")
        Step(2, "Zapni ho a potvrď.")
        Step(3, "Vrať se sem.")

        if (Build.VERSION.SDK_INT >= 33 && !stuck) {
            Title("Když nejde zapnout")
            Quiet(
                "Android brzdí aplikace stažené mimo Obchod Play. Klepni na AntiScrol v Usnadnění přístupu, potom otevři " +
                    "informace o aplikaci, vpravo nahoře ⋮ a Povolit omezená nastavení. Pak to zkus znovu.",
            )
            Link("Otevřít informace o aplikaci", onOpenAppInfo)
        }

        Title("Co při tom vidí")
        Quiet(
            "Názvy a popisky tlačítek v hlídaných aplikacích, aby poznal, kde jsi. V prohlížeči adresu stránky. " +
                "Příspěvky ani zprávy nečte, nic neukládá a k internetu nemá přístup.",
        )
    }
}

@Composable
private fun Step(number: Int, text: String) {
    val colors = LocalPalette.current
    Row(Modifier.padding(vertical = 5.dp)) {
        Text("$number", style = Type.line, color = colors.ink, modifier = Modifier.width(30.dp).alignByBaseline())
        Text(text, style = Type.text, color = colors.ink, modifier = Modifier.weight(1f).alignByBaseline())
    }
}

// ---------------------------------------------------------------------- running

@Composable
private fun Home(
    top: Color, rules: Rules, installed: Set<Guarded>, onChange: (Rules) -> Unit, onLock: (LockTime) -> Unit, onReport: (ReportKind) -> Unit,
) {
    val on = rules.enabled
    Hero(on, top) { onChange(rules.copy(enabled = it)) }

    Column(Modifier.padding(horizontal = EDGE).alpha(if (on) 1f else 0.45f)) {
        Spacer(Modifier.height(26.dp))
        Quiet(
            "Kousek jsou asi dvě obrazovky, pak se stránka vrátí nahoru. Vůbec znamená, že se nepohne. " +
                "Video z odkazu se přehraje vždycky, ale jen to jedno.",
        )

        val section: @Composable (Guarded, @Composable (Boolean) -> Unit) -> Unit = { app, choices ->
            if (app in installed) Section(app, rules, onChange, choices)
        }
        section(Guarded.INSTAGRAM) { open ->
            Videos("Reels", rules.reels, open) { onChange(rules.copy(reels = it)) }
            Posts("Příspěvky pod stories", rules.instagramFeed, open) { onChange(rules.copy(instagramFeed = it)) }
            Posts("Objevovat", rules.explore, open) { onChange(rules.copy(explore = it)) }
        }
        section(Guarded.YOUTUBE) { open ->
            Choice(
                "Shorts",
                listOf(Option(3, "Volně", Shorts.FREE), Option(2, "Jedno", Shorts.ONE), Option(1, "Vůbec", Shorts.NONE)),
                rules.shorts, open,
            ) { onChange(rules.copy(shorts = it)) }
            if (rules.shorts == Shorts.ONE) Quiet("Pustíš si ten, na který narazíš. Na další už nepřejedeš.")
            Posts("Domovská stránka", rules.youtubeFeed, open) { onChange(rules.copy(youtubeFeed = it)) }
        }
        section(Guarded.FACEBOOK) { open ->
            Videos("Reels", rules.facebookReels, open) { onChange(rules.copy(facebookReels = it)) }
            Posts("Příspěvky", rules.facebookFeed, open) { onChange(rules.copy(facebookFeed = it)) }
        }
        section(Guarded.X) { open -> Posts("Příspěvky", rules.xFeed, open) { onChange(rules.copy(xFeed = it)) } }
        section(Guarded.THREADS) { open -> Posts("Příspěvky", rules.threadsFeed, open) { onChange(rules.copy(threadsFeed = it)) } }
        section(Guarded.SNAPCHAT) { open -> Videos("Spotlight", rules.spotlight, open) { onChange(rules.copy(spotlight = it)) } }
        section(Guarded.LINKEDIN) { open ->
            Videos("Záložka Video", rules.linkedinVideos, open) { onChange(rules.copy(linkedinVideos = it)) }
            Posts("Příspěvky", rules.linkedinFeed, open) { onChange(rules.copy(linkedinFeed = it)) }
        }
        section(Guarded.PINTEREST) { open -> Posts("Domovská stránka", rules.pinterestFeed, open) { onChange(rules.copy(pinterestFeed = it)) } }
        section(Guarded.BLUESKY) { open -> Posts("Příspěvky", rules.blueskyFeed, open) { onChange(rules.copy(blueskyFeed = it)) } }
        section(Guarded.TUMBLR) { open -> Posts("Příspěvky", rules.tumblrFeed, open) { onChange(rules.copy(tumblrFeed = it)) } }
        section(Guarded.NINEGAG) { open -> Posts("Příspěvky", rules.ninegagFeed, open) { onChange(rules.copy(ninegagFeed = it)) } }
        section(Guarded.TIKTOK) {}

        Title("Prohlížeč")
        Choice(
            "Tytéž weby a k nim TikTok", listOf(Option(3, "Nehlídat", false), Option(1, "Hlídat stejně", true)), rules.web, on,
        ) { onChange(rules.copy(web = it)) }

        Title("Zámek")
        LockChoice(on, rules, onLock)
    }

    Column(Modifier.padding(horizontal = EDGE)) {
        val missing = (Guarded.entries - installed).map { it.title }
        if (missing.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            val names = listOf(missing.dropLast(1).joinToString(), missing.last()).filter { it.isNotEmpty() }.joinToString(" nebo ")
            Quiet("Až si nainstaluješ $names, objeví se tu taky.")
        }
        Contact(onReport)
    }
}

private enum class Whole { OPEN, SEARCH, CLOSED }

/** One app: what to limit in it and, last, the app as a whole. That one is stronger, so then the others rest. */
@Composable
private fun Section(app: Guarded, rules: Rules, onChange: (Rules) -> Unit, choices: @Composable (Boolean) -> Unit) = Column {
    val whole = when {
        app.site in rules.closed -> Whole.CLOSED
        app == Guarded.YOUTUBE && rules.onlySearch -> Whole.SEARCH
        else -> Whole.OPEN
    }
    Title(app.title)
    Column(Modifier.alpha(if (whole == Whole.OPEN || !rules.enabled) 1f else 0.45f)) { choices(rules.enabled && whole == Whole.OPEN) }
    Choice(
        "Celá aplikace",
        listOfNotNull(
            Option(3, "Pouštět", Whole.OPEN),
            Option(2, "Jen hledat", Whole.SEARCH).takeIf { app == Guarded.YOUTUBE },
            Option(1, "Zavírat", Whole.CLOSED),
        ),
        whole, rules.enabled,
    ) {
        val closed = if (it == Whole.CLOSED) rules.closed + app.site else rules.closed - app.site
        onChange(rules.copy(closed = closed, onlySearch = if (app == Guarded.YOUTUBE) it == Whole.SEARCH else rules.onlySearch))
    }
    when (whole) {
        Whole.OPEN -> Unit
        Whole.SEARCH -> Quiet(
            "Pustíš si jen video, které si vyhledáš, nebo to z odkazu. Výsledky končí asi u desátého videa, všechno ostatní stojí. " +
                "Automatické přehrávání dalších videí si vypni v YouTube.",
        )
        Whole.CLOSED -> Quiet("Zavře se hned po otevření, i z odkazu." + if (rules.web) " Její web v prohlížeči taky." else "")
    }
}

/** Nothing to change here until the time is up. */
@Composable
private fun Locked(left: Long, rules: Rules, onReport: (ReportKind) -> Unit) {
    val colors = LocalPalette.current
    Hero(on = true, colors.on, left, onChange = {})
    Column(Modifier.padding(horizontal = EDGE)) {
        Spacer(Modifier.height(26.dp))
        Quiet("Nastavení je zamčené. AntiScrol hlídá dál tak, jak ho máš nastavený. Dokud zámek běží, nejde změnit, vypnout ani odinstalovat.")
        val context = LocalContext.current
        val shut = remember(rules) { Shut(context).titles(rules, locked = true) }
        if (shut.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Quiet("Do té doby jsou zavřené celé aplikace: ${shut.joinToString()}.")
        }
        Contact(onReport)
    }
}

@Composable
private fun ColumnScope.Contact(onReport: (ReportKind) -> Unit) {
    if (!Reports.OPEN) {
        Title("Proklouzlo něco?")
        Quiet("Zopakuj to a pošli záznam. Jsou v něm názvy a pohyby prvků na obrazovce, žádné příspěvky, zprávy ani adresy.")
        Link("Poslat záznam", { onReport(ReportKind.BUG) })
        return
    }
    Title("Ozvi se")
    Quiet("Proklouzlo něco, nebo ti tu něco chybí? Napiš to.")
    for (kind in ReportKind.entries) Link(kind.title, { onReport(kind) })
}

/** The whole top is the main switch, unless it is [locked] for some time. */
@Composable
private fun Hero(on: Boolean, background: Color, locked: Long = 0, onChange: (Boolean) -> Unit) {
    val colors = LocalPalette.current
    val ink by animateColorAsState(if (on) colors.inkOn else colors.inkOff, tween(350), label = "ink")
    val spread by animateFloatAsState(if (on) 0f else 1f, tween(450), label = "dots")
    val line = remember { LINES[LocalDate.now().dayOfYear % LINES.size] }
    Column(
        Modifier
            .fillMaxWidth()
            .background(background)
            .then(
                if (locked > 0) Modifier
                else Modifier.toggleable(value = on, role = Role.Switch, onValueChange = onChange)
                    .semantics { stateDescription = if (on) "Zapnuto" else "Vypnuto" },
            )
            .statusBarsPadding()
            .padding(horizontal = EDGE)
            .padding(top = 20.dp, bottom = 26.dp),
    ) {
        Text("AntiScrol", style = Type.name, color = ink)
        BigWord(if (on) "Dost" else "Ještě", spread, ink)
        Text(if (locked > 0) "Odemkne se za ${inWords(locked)}." else if (on) line else "Jen jedno. A pak ještě jedno.", style = Type.line, color = ink)
        Spacer(Modifier.height(4.dp))
        Text(if (locked > 0) "Hlídám. Zámek končí: ${endOf(locked)}." else if (on) "Hlídám. Klepnutím mě vypneš." else "Nehlídám. Klepnutím to utneš.", style = Type.small, color = ink)
    }
}

@Composable
private fun BigWord(word: String, spread: Float, ink: Color) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 34.dp, bottom = 6.dp).clearAndSetSemantics { contentDescription = word }) {
        // It has to fit the width whatever the font size in the system settings is.
        val size: Dp = (maxWidth * 0.405f).coerceAtMost(200.dp)
        val fontSize = with(LocalDensity.current) { size.toSp() }
        Row {
            Text(
                word,
                style = TextStyle(fontFamily = Yrsa, fontWeight = FontWeight.Light, fontSize = fontSize, lineHeight = fontSize * 0.95f, letterSpacing = fontSize * -0.034f),
                color = ink,
                softWrap = false,
                modifier = Modifier.offset(x = -size * 0.035f).alignByBaseline(),
            )
            val dot = size * 0.16f
            val gap = size * 0.075f
            Canvas(Modifier.size(width = dot * 3 + gap * 2, height = dot).alignBy { it.measuredHeight }) {
                val step = (dot + gap).toPx() * spread
                for (i in 0..2) drawCircle(ink, dot.toPx() / 2, Offset(dot.toPx() / 2 + step * i, dot.toPx() / 2))
            }
        }
    }
}

private val LINES = listOf(
    "Palec má volno.",
    "Nic ti neuteče.",
    "Zbytek internetu počká.",
    "Algoritmus si dá pauzu.",
    "Dneska dojdeš až na konec.",
)

// ---------------------------------------------------------------------- choices

private class Option<T>(val dots: Int, val word: String, val value: T)

@Composable
private fun Videos(title: String, closed: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) =
    Choice(title, listOf(Option(3, "Pouštět", false), Option(1, "Zavírat", true)), closed, enabled, onChange)

@Composable
private fun Posts(title: String, feed: Feed, enabled: Boolean, onChange: (Feed) -> Unit) = Choice(
    title,
    listOf(Option(3, "Volně", Feed.FREE), Option(2, "Kousek", Feed.SHORT), Option(1, "Vůbec", Feed.LOCKED)),
    feed, enabled, onChange,
)

/** Three dots go on, one is a full stop. Only what is limited lights up. */
@Composable
private fun <T> Choice(title: String, options: List<Option<T>>, chosen: T, enabled: Boolean, onChange: (T) -> Unit) {
    val colors = LocalPalette.current
    Column(Modifier.padding(top = 10.dp, bottom = 12.dp)) {
        Text(title, style = Type.text, color = colors.ink)
        Spacer(Modifier.height(7.dp))
        Row(
            Modifier.fillMaxWidth().clip(SHAPE).background(colors.well).selectableGroup()
                .semantics { contentDescription = title },
        ) {
            for (option in options) {
                val on = option.value == chosen
                val ink = if (on && option.dots < 3) colors.onSun else if (on) colors.ink else colors.quiet
                Column(
                    Modifier
                        .weight(1f)
                        .clip(SHAPE)
                        .background(if (!on) Color.Transparent else if (option.dots == 3) colors.plain else colors.sun)
                        .selectable(selected = on, enabled = enabled, role = Role.RadioButton) { onChange(option.value) }
                        .heightIn(min = 50.dp)
                        .padding(horizontal = 13.dp, vertical = 9.dp),
                ) {
                    Row(Modifier.height(10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        repeat(option.dots) { Canvas(Modifier.size(5.dp)) { drawCircle(ink) } }
                    }
                    Text(option.word, style = if (on) Type.chosen else Type.small.copy(lineHeight = Type.chosen.lineHeight), color = ink)
                }
            }
        }
    }
}

internal val SHAPE = RoundedCornerShape(10.dp)

// ---------------------------------------------------------------------- text

@Composable
internal fun ColumnScope.Title(text: String) {
    Spacer(Modifier.height(30.dp))
    Text(text, style = Type.app, color = LocalPalette.current.ink)
    Spacer(Modifier.height(3.dp))
}

@Composable
internal fun Quiet(text: String) = Text(text, style = Type.text, color = LocalPalette.current.quiet)

@Composable
internal fun Link(text: String, onClick: () -> Unit, ink: Color = LocalPalette.current.ink) = Text(
    text,
    style = Type.text.copy(fontWeight = FontWeight.Medium, textDecoration = TextDecoration.Underline),
    color = ink,
    modifier = Modifier.clickable(role = Role.Button, onClick = onClick).padding(vertical = 13.dp),
)

@Composable
internal fun Button(text: String, background: Color, ink: Color, enabled: Boolean = true, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.45f).clip(SHAPE).background(background).clickable(enabled = enabled, role = Role.Button, onClick = onClick).heightIn(min = 56.dp)
        .padding(horizontal = 18.dp),
    verticalAlignment = Alignment.CenterVertically,
) { Text(text, style = Type.text.copy(fontWeight = FontWeight.Medium), color = ink) }
