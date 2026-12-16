package com.zeusvault.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.zeusvault.core.data.AttachmentEntity
import com.zeusvault.core.domain.VaultRecord
import com.zeusvault.core.schema.Category
import com.zeusvault.core.schema.Education
import com.zeusvault.ui.LocalNav
import com.zeusvault.ui.components.ChipRow
import com.zeusvault.ui.components.ClayButton
import com.zeusvault.ui.components.ClayCard
import com.zeusvault.ui.components.Divider
import com.zeusvault.ui.components.EmptyState
import com.zeusvault.ui.components.IconAction
import com.zeusvault.ui.components.Pill
import com.zeusvault.ui.components.RecordRow
import com.zeusvault.ui.components.Screen
import com.zeusvault.ui.components.SectionHeader
import com.zeusvault.ui.components.SkeletonRows
import com.zeusvault.ui.components.Tone
import com.zeusvault.ui.components.ZIcons
import com.zeusvault.ui.components.plural
import com.zeusvault.ui.theme.Clay

/** Certificates in year order, newest first; certificates without a year come last. */
object EducationTimeline {
    fun byYear(list: List<VaultRecord>): List<Pair<Int?, List<VaultRecord>>> =
        list.groupBy { Education.yearOf(it.fields) }
            .toList()
            .sortedWith(compareByDescending<Pair<Int?, List<VaultRecord>>> { it.first ?: Int.MIN_VALUE })
            .map { (y, rs) -> y to rs.sortedWith(compareByDescending<VaultRecord> { Education.levels.indexOf(it["level"]) }.thenBy { it.title.lowercase() }) }

    /** The stages a person has certificates for, in school-to-degree order. */
    fun stages(list: List<VaultRecord>): List<String> = list.mapNotNull { it["level"] }.distinct().sortedBy { Education.levels.indexOf(it) }
}

/**
 * Education: every certificate and achievement, from school to the last degree, as a timeline by
 * year, for one person or the whole family. Scan or upload one and the app reads its year, stage and
 * whose it is; everything can also be typed or changed by hand.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun EducationScreen(list: List<VaultRecord>?, people: Map<String, String>, files: List<AttachmentEntity>, only: String? = null) {
    val nav = LocalNav.current
    val c = Clay.colors
    var person by remember(only) { mutableStateOf(only) }
    val withFiles = remember(files) { files.mapNotNull { it.recordId }.toSet() }
    Screen(
        "Education", list?.let { "${plural(it.size, "certificate")} · ${Category.EDUCATION.blurb}" },
        onBack = { nav.popBackStack() },
        actions = { IconAction(ZIcons.Plus, "Add a certificate") { nav.navigate("edit/certificate/0") } },
    ) {
        if (list == null) { item { SkeletonRows() }; return@Screen }
        item {
            ClayCard(Modifier.fillMaxWidth().testTag("add_certificate"), tone = Tone.VIOLET_TINT) {
                Text("Add a certificate or achievement", style = MaterialTheme.typography.titleMedium, color = c.text)
                Text("Scan it or pick a photo or PDF. The app reads the year, the stage and whose it is, on this phone.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ClayButton("Scan", Modifier.weight(1f)) { nav.navigate("scan/0/newcert") }
                    ClayButton("Photo or PDF", Modifier.weight(1f), secondary = true) { nav.navigate("scan/0/newcert_import") }
                }
                Spacer(Modifier.height(4.dp))
                Pill("Or type it in", onClick = { nav.navigate("edit/certificate/0") })
            }
        }
        val owners = list.mapNotNull { it["person"] }.distinct()
        if (owners.size > 1 || (person != null && only == null)) item {
            ChipRow(listOf("Everyone") + owners.map { people[it] ?: it }, person?.let { people[it] ?: it } ?: "Everyone") { sel ->
                person = owners.firstOrNull { (people[it] ?: it) == sel }
            }
        }
        val shown = list.filter { person == null || it["person"] == person }
        if (shown.isEmpty()) {
            item { EmptyState(ZIcons.Book, "No certificates yet", "From the first school report to the last degree, sports and prizes: keep them all here.") }
            return@Screen
        }
        val stages = EducationTimeline.stages(shown)
        if (stages.isNotEmpty()) item {
            ClayCard(Modifier.fillMaxWidth()) {
                Text(person?.let { "${people[it] ?: "Their"} journey" } ?: "The family's journey", style = MaterialTheme.typography.titleSmall, color = c.muted)
                Spacer(Modifier.height(8.dp))
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    stages.forEach { st -> Pill("$st · ${shown.count { it["level"] == st }}") }
                }
            }
        }
        EducationTimeline.byYear(shown).forEach { (year, rs) ->
            item { SectionHeader(year?.toString() ?: "Year not set", rs.size) }
            item {
                ClayCard(Modifier.fillMaxWidth()) {
                    rs.forEachIndexed { i, r ->
                        if (i > 0) Divider()
                        RecordRow(
                            r.title,
                            listOfNotNull(if (person == null) r["person"]?.let { people[it] } else null, r["level"], r["institution"], r["result"]).joinToString(" · "),
                            icon = if (r["level"] in setOf("Sports", "Arts and culture", "Competition or olympiad", "Award")) ZIcons.Star else ZIcons.Book,
                            peachIcon = r["level"] in setOf("Sports", "Award", "Competition or olympiad"),
                            chip = if (r.id !in withFiles) "No scan" else null,
                            onClick = { nav.navigate("record/${r.id}") },
                        )
                    }
                }
            }
        }
    }
}
