package cz.antiscrol.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cz.antiscrol.app.R
import cz.antiscrol.core.FeedBudget

@Composable
fun SettingsScreen(
    feed: FeedBudget,
    feedOpen: Boolean,
    onFeedLimitChanged: (Int) -> Unit,
    profilesEnabled: Boolean,
    onProfilesChanged: (Boolean) -> Unit,
    loggedIn: Boolean,
    rulesInfo: String,
    appVersion: String,
    onRefreshRules: () -> Unit,
    onSignOut: () -> Unit,
) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Nastavení",
                modifier = Modifier.padding(start = 8.dp, top = 20.dp, bottom = 4.dp),
                style = MaterialTheme.typography.headlineMedium,
            )

            FeedCard(feed, feedOpen, onFeedLimitChanged)

            SectionCard(R.drawable.ic_person, "Profily kamarádů") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onProfilesChanged(!profilesEnabled) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Půjde otevřít profil a jednu fotku nebo reel z jeho mřížky, bez posouvání na další. " +
                            "Záložky Reels a Označení na profilu zůstanou skryté.",
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(16.dp))
                    Switch(checked = profilesEnabled, onCheckedChange = onProfilesChanged)
                }
            }

            SectionCard(R.drawable.ic_shield, "Účet") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (loggedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (loggedIn) "Přihlášeno" else "Nepřihlášeno",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Přihlášení drží jen prohlížeč uvnitř aplikace. Heslo aplikace nevidí a nic neposílá na vlastní server.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                OutlinedButton(
                    onClick = onSignOut,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                ) {
                    Text("Odhlásit a smazat data", color = MaterialTheme.colorScheme.error)
                }
            }

            SectionCard(R.drawable.ic_refresh, "Pravidla skrývání") {
                Text(
                    rulesInfo,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                OutlinedButton(onClick = onRefreshRules, shape = CircleShape) {
                    Text("Zkusit stáhnout novější")
                }
            }

            Text(
                "AntiScrol $appVersion  ·  bez reklam, bez sledování",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 24.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FeedCard(feed: FeedBudget, feedOpen: Boolean, onLimitChanged: (Int) -> Unit) {
    SectionCard(R.drawable.ic_timer, "Denní čas na feed") {
        Text(
            "Feed je normálně úplně skrytý. Když chceš, povol si pár minut denně – otevřeš ho tlačítkem na stránce Stories.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (minutes in FeedBudget.CHOICES) {
                val selected = feed.limitMinutes == minutes
                FilterChip(
                    selected = selected,
                    onClick = { onLimitChanged(minutes) },
                    label = { Text(if (minutes == 0) "Úplně skrytý" else "$minutes min") },
                    shape = CircleShape,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                )
            }
        }
        if (feed.enabled) {
            Spacer(Modifier.height(16.dp))
            val usedMinutes = (feed.usedSeconds.coerceAtMost(feed.limitSeconds)) / 60
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (feedOpen) "Feed je teď otevřený" else "Dnes využito",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    "$usedMinutes z ${feed.limitMinutes} min",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { if (feed.limitSeconds == 0) 0f else feed.usedSeconds.toFloat() / feed.limitSeconds },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape),
                color = MaterialTheme.colorScheme.tertiary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                drawStopIndicator = {},
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Čas běží jen s otevřeným feedem. Když aplikaci zavřeš nebo přepneš jinam, feed se zase skryje. Počítadlo se nuluje o půlnoci.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SectionCard(@DrawableRes icon: Int, title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(icon),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(19.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}
