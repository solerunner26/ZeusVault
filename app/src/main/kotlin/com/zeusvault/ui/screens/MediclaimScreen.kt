package com.zeusvault.ui.screens

import androidx.core.net.toUri
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeusvault.core.domain.People
import com.zeusvault.core.domain.VaultRecord
import com.zeusvault.core.schema.Fmt
import com.zeusvault.core.schema.Mediclaim
import com.zeusvault.ui.LocalApp
import com.zeusvault.ui.LocalNav
import com.zeusvault.ui.LocalSession
import com.zeusvault.ui.NavArgs
import com.zeusvault.ui.components.BigNumber
import com.zeusvault.ui.components.BrandTile
import com.zeusvault.ui.components.ClayButton
import com.zeusvault.ui.components.ClayCard
import com.zeusvault.ui.components.Divider
import com.zeusvault.ui.components.EmptyState
import com.zeusvault.ui.components.IconAction
import com.zeusvault.ui.components.IconBlob
import com.zeusvault.ui.components.Pill
import com.zeusvault.ui.components.RecordRow
import com.zeusvault.ui.components.Ring
import com.zeusvault.ui.components.Screen
import com.zeusvault.ui.components.SectionHeader
import com.zeusvault.ui.components.SkeletonRows
import com.zeusvault.ui.components.Tone
import com.zeusvault.ui.components.ZIcons
import com.zeusvault.ui.components.plural
import com.zeusvault.ui.theme.Clay
import java.math.BigDecimal
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Mediclaim in one place: the family's total health cover, every policy with its renewal countdown
 * and claims helpline, who is and isn't covered, and claims with their status. Policies can be added
 * by hand or read from the policy PDF or a photo of it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MediclaimScreen() {
    val s = LocalSession.current
    val app = LocalApp.current
    val nav = LocalNav.current
    val context = LocalContext.current
    val c = Clay.colors
    val all by remember(s) { s.records.all() }.collectAsStateWithLifecycle(null)
    val people by remember(s) { s.records.people() }.collectAsStateWithLifecycle(emptyMap())
    val today = LocalDate.now()
    fun dial(number: String) {
        app.autoLock.suspended = true
        runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, "tel:$number".toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { app.autoLock.suspended = false }
    }
    Screen("Mediclaim", "Health policies, cards and claims", onBack = { nav.popBackStack() }, actions = {
        IconAction(ZIcons.Plus, "Add a Mediclaim policy") { nav.navigate("edit/health_insurance/0") }
    }) {
        val list = all
        if (list == null) { item { SkeletonRows() }; return@Screen }
        val policies = list.filter { it.type.id == "health_insurance" }.sortedBy { Fmt.date(it["next_due"]) ?: LocalDate.MAX }
        val claims = list.filter { it.type.id == "health_claim" }.sortedByDescending { Fmt.date(it["admitted"]) ?: Fmt.date(it["docs_due"]) ?: LocalDate.MIN }
        if (policies.isEmpty()) {
            item {
                EmptyState(ZIcons.Shield, "No Mediclaim policy yet", "Add your health policy by hand, or share its PDF or a photo and the details are read on this phone.", "Add a policy") {
                    nav.navigate("edit/health_insurance/0")
                }
            }
            item { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { Pill("Read it from a PDF or photo", onClick = { nav.navigate("import") }) } }
            return@Screen
        }

        // Family cover: every policy that hasn't lapsed.
        val live = policies.filter { Mediclaim.renewal(it["next_due"], today) != Mediclaim.Renewal.LAPSED }
        val cover = live.mapNotNull { Mediclaim.cover(it.fields) }.fold(BigDecimal.ZERO, BigDecimal::add)
        val covered = policies.flatMap { People.list(it["members"]) }.map { People.display(it, people) }.distinct()
        val next = live.firstOrNull { Fmt.date(it["next_due"]) != null }
        item {
            ClayCard(Modifier.fillMaxWidth().testTag("mediclaim_hero"), tone = Tone.HERO) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Family health cover", style = MaterialTheme.typography.titleSmall, color = c.onHero.copy(alpha = 0.9f))
                        BigNumber(if (cover.signum() > 0) Fmt.compact(cover) else "Add the sum insured", c.onHero, if (cover.signum() > 0) 34 else 20)
                        Text("${plural(policies.size, "policy", "policies")} · ${plural(covered.size, "person", "people")} covered", style = MaterialTheme.typography.bodyMedium, color = c.onHero.copy(alpha = 0.85f))
                    }
                    next?.let { p ->
                        val days = ChronoUnit.DAYS.between(today, Fmt.date(p["next_due"])!!).coerceAtLeast(0)
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Ring((days / 365f).coerceIn(0.02f, 1f), 64.dp, 8.dp, c.onHero, "Days to the next renewal")
                            Spacer(Modifier.height(4.dp))
                            Text(if (days == 0L) "today" else "$days days", style = MaterialTheme.typography.labelMedium, color = c.onHero)
                        }
                    }
                }
            }
        }

        // Renewals that need attention now.
        policies.filter { Mediclaim.renewal(it["next_due"], today) in setOf(Mediclaim.Renewal.SOON, Mediclaim.Renewal.URGENT, Mediclaim.Renewal.LAPSED) }.forEach { p ->
            item {
                val state = Mediclaim.renewal(p["next_due"], today)
                ClayCard(Modifier.fillMaxWidth().testTag("renewal_alert"), tone = Tone.PEACH, onClick = { nav.navigate("record/${p.id}") }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBlob(ZIcons.Warning, peach = true, size = 40.dp, iconSize = 20.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if (state == Mediclaim.Renewal.LAPSED) "${p.title} has ended" else "Renew ${p.title}", style = MaterialTheme.typography.titleMedium, color = c.text)
                            Text(Mediclaim.renewalText(p["next_due"], today) ?: "", style = MaterialTheme.typography.bodyMedium, color = c.peachInk)
                            Text(if (state == Mediclaim.Renewal.LAPSED) "Most insurers allow a short grace period. Renew now so waiting periods aren't lost."
                                else "Renewing before the end date keeps your no-claim bonus and waiting periods.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                        }
                    }
                }
            }
        }

        // Family members who aren't on any health policy.
        val family = list.filter { it.type.id in setOf("my_profile", "family_member") }
        val coveredKeys = policies.flatMap { People.list(it["members"]) }.toSet()
        val uncovered = family.filter { r ->
            val link = People.link(r.id); val name = People.nameOf(r)
            val me = r.type.id == "my_profile" && coveredKeys.any { it.equals("You", true) || it.equals("Self", true) }
            !me && link !in coveredKeys && coveredKeys.none { it.equals(name, true) || it.substringBefore(' ').equals(name.substringBefore(' '), true) }
        }
        if (uncovered.isNotEmpty()) item {
            ClayCard(Modifier.fillMaxWidth().testTag("uncovered"), tone = Tone.VIOLET_TINT) {
                Text("Not on any health policy", style = MaterialTheme.typography.titleSmall, color = c.text)
                Text(uncovered.joinToString(", ") { r -> People.nameOf(r) + (r["relation"]?.let { " ($it)" } ?: "") }, style = MaterialTheme.typography.bodyMedium, color = c.muted)
                Text("Add them to a policy's members if they're covered, or think about a cover for them.", style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
        }

        item { SectionHeader("Policies", policies.size, "Add") { nav.navigate("edit/health_insurance/0") } }
        policies.forEach { p -> item { PolicyCard(p, people, today, onOpen = { nav.navigate("record/${p.id}") }, onCall = ::dial) } }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Read a policy from a PDF or photo", onClick = { nav.navigate("import") })
            }
        }

        // Claims.
        val year = today.year
        val thisYear = claims.filter { (Fmt.date(it["admitted"]) ?: Fmt.date(it["settled_on"]))?.year == year }
        val claimed = thisYear.mapNotNull { Fmt.parseMoney(it["claimed"] ?: "") }.fold(BigDecimal.ZERO, BigDecimal::add)
        val approved = thisYear.mapNotNull { Fmt.parseMoney(it["approved"] ?: "") }.fold(BigDecimal.ZERO, BigDecimal::add)
        val addClaim = { nav.navigate("edit/health_claim/0" + (if (policies.size == 1) "?prefill=" + NavArgs.prefill(mapOf("policy" to People.link(policies[0].id))) else "")) }
        item { SectionHeader("Claims", claims.size, "Add") { addClaim() } }
        if (claims.isEmpty()) item {
            ClayCard(Modifier.fillMaxWidth()) {
                Text("No claims recorded", style = MaterialTheme.typography.titleSmall, color = c.text)
                Text("Track a hospital stay from admission to settlement: amounts, documents due and status.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                Spacer(Modifier.height(8.dp))
                Pill("Add a claim", onClick = addClaim)
            }
        } else {
            if (claimed.signum() > 0) item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ClayCard(Modifier.weight(1f)) {
                        Text("Claimed in $year", style = MaterialTheme.typography.titleSmall, color = c.muted)
                        Text(Fmt.money(claimed).substringBefore(".00"), style = MaterialTheme.typography.headlineSmall, color = c.text)
                    }
                    ClayCard(Modifier.weight(1f)) {
                        Text("Approved", style = MaterialTheme.typography.titleSmall, color = c.muted)
                        Text(Fmt.money(approved).substringBefore(".00"), style = MaterialTheme.typography.headlineSmall, color = c.text)
                    }
                }
            }
            item {
                ClayCard(Modifier.fillMaxWidth()) {
                    claims.forEachIndexed { i, cl ->
                        if (i > 0) Divider()
                        val open = cl["status"] in Mediclaim.openStatuses
                        RecordRow(
                            cl.title, cl.subtitle, icon = ZIcons.Document, peachIcon = open,
                            chip = cl["status"]?.takeIf { open },
                            onClick = { nav.navigate("record/${cl.id}") },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PolicyCard(p: VaultRecord, people: Map<String, String>, today: LocalDate, onOpen: () -> Unit, onCall: (String) -> Unit) {
    val c = Clay.colors
    val state = Mediclaim.renewal(p["next_due"], today)
    ClayCard(Modifier.fillMaxWidth().testTag("policy_${p.id}"), onClick = onOpen, clickLabel = "Open ${p.title}") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrandTile(p["company"], 48.dp, p.title)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(p.title, style = MaterialTheme.typography.titleMedium, color = c.text, maxLines = 2)
                Text(listOfNotNull(p["company"], p["policy_type"]).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Mediclaim.cover(p.fields)?.let { Column { Text("Cover", style = MaterialTheme.typography.labelMedium, color = c.muted); Text(Fmt.compact(it), style = MaterialTheme.typography.titleMedium, color = c.text) } }
            Fmt.parseMoney(p["premium"] ?: "")?.let { Column { Text("Premium", style = MaterialTheme.typography.labelMedium, color = c.muted); Text(Fmt.money(it).substringBefore(".00"), style = MaterialTheme.typography.titleMedium, color = c.text) } }
            Fmt.date(p["next_due"])?.let { Column { Text("Ends", style = MaterialTheme.typography.labelMedium, color = c.muted); Text(Fmt.full(it), style = MaterialTheme.typography.titleMedium, color = if (state == Mediclaim.Renewal.OK) c.text else c.peachInk) } }
        }
        Mediclaim.renewalText(p["next_due"], today)?.let { Spacer(Modifier.height(8.dp)); Pill(it, peach = state != Mediclaim.Renewal.OK) }
        val members = People.list(p["members"]).map { People.display(it, people) }
        if (members.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text("Covers", style = MaterialTheme.typography.labelMedium, color = c.muted)
            FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { members.forEach { Pill(it) } }
        }
        val phone = p["tpa_phone"]?.takeIf { it.isNotBlank() } ?: p["insurer_phone"]?.takeIf { it.isNotBlank() }
        if (phone != null) {
            Spacer(Modifier.height(10.dp))
            ClayButton("Call claims helpline", Modifier.fillMaxWidth(), secondary = true, icon = ZIcons.Phone) { onCall(phone) }
            p["tpa"]?.takeIf { it.isNotBlank() }?.let { Text("Claims handled by $it", style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(top = 4.dp)) }
        }
    }
}
