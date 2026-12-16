package com.zeusvault.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zeusvault.core.domain.People
import com.zeusvault.core.domain.VaultRecord
import com.zeusvault.core.schema.Category
import com.zeusvault.core.schema.Education
import com.zeusvault.core.schema.FieldType
import com.zeusvault.core.schema.Fmt
import com.zeusvault.core.schema.RecordType
import com.zeusvault.core.session.AppContainer
import com.zeusvault.core.session.Session
import com.zeusvault.ui.LocalApp
import com.zeusvault.ui.LocalNav
import com.zeusvault.ui.LocalSession
import com.zeusvault.ui.components.ClayCard
import com.zeusvault.ui.components.Divider
import com.zeusvault.ui.components.EmptyState
import com.zeusvault.ui.components.LocalSnacks
import com.zeusvault.ui.components.Pill
import com.zeusvault.ui.components.RecordRow
import com.zeusvault.ui.components.Screen
import com.zeusvault.ui.components.SectionHeader
import com.zeusvault.ui.components.SkeletonRows
import com.zeusvault.ui.components.Tone
import com.zeusvault.ui.components.ZIcons
import com.zeusvault.ui.components.plural
import com.zeusvault.ui.theme.Clay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Family profiles: you and each family member, with their own documents, certificates, policies and
 * accounts. The person picked on Home ([ACTIVE]) is who new records belong to by default.
 */
object Profiles {
    const val ACTIVE = "active_profile"

    /** You first, then family members by name. */
    fun members(records: List<VaultRecord>): List<VaultRecord> =
        records.filter { it.type.id == "my_profile" } + records.filter { it.type.id == "family_member" }.sortedBy { People.nameOf(it).lowercase() }

    private val ownerFields = setOf("person", "holder", "member", "owner")

    /** The field naming whose record this is, if the type has one. */
    fun ownerKey(t: RecordType): String? = t.holderKey ?: t.fields.firstOrNull { it.key in ownerFields && it.type == FieldType.PERSON }?.key

    /** The record is theirs: it belongs to them or names them as its holder, owner or patient. */
    fun owns(r: VaultRecord, link: String): Boolean =
        r.belongsTo == link || r.type.fields.any { f -> (f.key in ownerFields || f.key == r.type.holderKey) && People.list(r[f.key]).contains(link) }

    /** They are named in it another way (nominee, covered member…). */
    fun namedIn(r: VaultRecord, link: String): Boolean =
        !owns(r, link) && r.type.fields.any { f -> (f.type == FieldType.PERSON || f.type == FieldType.PEOPLE) && People.list(r[f.key]).contains(link) }

    /** Everyone → you → each family member → Everyone. */
    fun next(members: List<String>, current: String?): String? {
        if (members.isEmpty()) return null
        val i = members.indexOf(current)
        return if (i == members.lastIndex) null else members[i + 1]
    }

    fun age(dob: String?): Int? = Fmt.date(dob)?.let { java.time.Period.between(it, java.time.LocalDate.now()).years }

    suspend fun photos(s: Session, people: List<VaultRecord>): Map<String, ByteArray> = people.mapNotNull { p ->
        s.db.attachments().forRecordOnce(p.id).firstOrNull { it.name == AppContainer.PROFILE_PHOTO }
            ?.let { a -> runCatching { s.files.read(a.fileName) }.getOrNull()?.let { People.link(p.id) to it } }
    }.toMap()
}

/**
 * Home's avatar: shows whose profile is open. Tap for the list of family profiles; swipe down on it
 * to move to the next person, like switching accounts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileSwitcher(records: List<VaultRecord>, myPhoto: ByteArray?) {
    val s = LocalSession.current
    val nav = LocalNav.current
    val c = Clay.colors
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    val haptics = com.zeusvault.ui.theme.rememberHaptics()
    val active by remember(s) { s.prefs.observe(Profiles.ACTIVE) }.collectAsStateWithLifecycle(null)
    val members = remember(records) { Profiles.members(records) }
    var photos by remember { mutableStateOf<Map<String, ByteArray>>(emptyMap()) }
    LaunchedEffect(members) { photos = Profiles.photos(s, members) }
    var open by remember { mutableStateOf(false) }
    val links = members.map { People.link(it.id) }
    val current = active?.takeIf { it in links }
    val who = members.firstOrNull { People.link(it.id) == current }
    fun pick(link: String?) = scope.launch(Dispatchers.Main) {
        if (link == null) s.prefs.remove(Profiles.ACTIVE) else s.prefs.put(Profiles.ACTIVE, link)
    }
    var dragged = 0f
    Box(
        Modifier.clip(RoundedCornerShape(18.dp))
            .clickable(role = Role.Button, onClickLabel = "Switch profile") { open = true }
            .pointerInput(links, current) {
                detectVerticalDragGestures(
                    onDragStart = { dragged = 0f },
                    onDragEnd = { if (dragged > 40f) { haptics(com.zeusvault.ui.theme.Haptic.TICK); pick(Profiles.next(links, current)) } },
                ) { ch, d -> ch.consume(); dragged += d }
            }
            .semantics { contentDescription = "Profile: ${who?.let { People.nameOf(it) } ?: "everyone"}. Swipe down for the next person." }
            .testTag("profile_switcher"),
    ) {
        val photo = if (who == null) myPhoto else photos[current] ?: (if (who.type.id == "my_profile") myPhoto else null)
        Avatar(photo, who?.let { People.nameOf(it) } ?: records.firstOrNull { it.type.id == "my_profile" }?.get("first_name") ?: "", 48)
    }
    if (open) ModalBottomSheet(onDismissRequest = { open = false }, containerColor = c.background) {
        Column(Modifier.padding(horizontal = 18.dp).navigationBarsPadding().padding(bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Profiles", style = MaterialTheme.typography.titleLarge, color = c.text)
            Text("Pick whose things to see first. New records belong to them. Swipe down on your photo on Home to switch quickly.", style = MaterialTheme.typography.bodySmall, color = c.muted)
            Spacer(Modifier.height(6.dp))
            ProfileRow("Everyone", "The whole family", null, myPhoto, current == null) { pick(null); open = false }
            members.forEach { m ->
                val link = People.link(m.id)
                val sub = listOfNotNull(if (m.type.id == "my_profile") "You" else m["relation"], Profiles.age(m["dob"])?.let { "$it years" }).joinToString(" · ")
                ProfileRow(People.nameOf(m), sub, link, photos[link] ?: if (m.type.id == "my_profile") myPhoto else null, current == link, onOpen = { open = false; nav.navigate("profile/${m.id}") }) {
                    pick(link); open = false
                }
            }
            Spacer(Modifier.height(4.dp))
            Pill("Add a family member", onClick = { open = false; nav.navigate("edit/family_member/0") })
        }
    }
}

@Composable
private fun ProfileRow(name: String, sub: String, link: String?, photo: ByteArray?, selected: Boolean, onOpen: (() -> Unit)? = null, onPick: () -> Unit) {
    val c = Clay.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(18.dp)).clickable(role = Role.RadioButton, onClick = onPick)
            .padding(vertical = 6.dp, horizontal = 4.dp).testTag("profile_${link ?: "everyone"}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(photo, name, 44)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, color = if (selected) c.violet5 else c.text)
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = c.muted)
        }
        if (onOpen != null) Pill("Open", onClick = onOpen)
        if (selected) { Spacer(Modifier.width(6.dp)); androidx.compose.material3.Icon(ZIcons.Check, "Selected", tint = c.violet5) }
    }
}

/** Home's card for the open profile: what they have, one tap from their page. */
@Composable
fun ActiveProfileCard(records: List<VaultRecord>) {
    val s = LocalSession.current
    val nav = LocalNav.current
    val c = Clay.colors
    val active by remember(s) { s.prefs.observe(Profiles.ACTIVE) }.collectAsStateWithLifecycle(null)
    val who = Profiles.members(records).firstOrNull { People.link(it.id) == active } ?: return
    val link = People.link(who.id)
    val theirs = records.filter { it.id != who.id && Profiles.owns(it, link) }
    val docs = theirs.count { it.type.id == "document_location" }
    val certs = theirs.count { it.type.id == "certificate" }
    ClayCard(Modifier.fillMaxWidth().testTag("active_profile"), tone = Tone.VIOLET_TINT, onClick = { nav.navigate("profile/${who.id}") }, clickLabel = "Open ${People.nameOf(who)}'s profile") {
        RecordRow(
            "${People.nameOf(who)}'s profile",
            listOf(plural(docs, "document"), plural(certs, "certificate"), plural(theirs.size - docs - certs, "other record")).joinToString(" · "),
            icon = ZIcons.Person, onClick = { nav.navigate("profile/${who.id}") },
        )
    }
}

/** One person's page: their details, documents, education timeline and everything else that is theirs. */
@Composable
fun ProfileScreen(personId: Long) {
    val app = LocalApp.current
    val s = LocalSession.current
    val nav = LocalNav.current
    val c = Clay.colors
    val snacks = LocalSnacks.current
    val context = LocalContext.current
    val scope = com.zeusvault.ui.components.rememberSafeScope()
    val records by remember(s) { s.records.all() }.collectAsStateWithLifecycle(null)
    val files by remember(s) { s.db.attachments().allFlow() }.collectAsStateWithLifecycle(emptyList())
    var photo by remember { mutableStateOf<ByteArray?>(null) }
    val list = records
    val who = list?.firstOrNull { it.id == personId }
    LaunchedEffect(who) { who?.let { photo = Profiles.photos(s, listOf(it)).values.firstOrNull() } }
    fun savePhoto(jpeg: ByteArray) = scope.launch(Dispatchers.Main) {
        app.saveProfilePhoto(s, personId, jpeg); photo = jpeg; app.refreshAll(); snacks.show("Photo updated")
    }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { readBitmap(context, it) }?.let { savePhoto(squareJpeg(it)) } }
    val takePhoto = com.zeusvault.ui.components.rememberCameraPhoto(onError = { snacks.error(it) }) { savePhoto(squareJpeg(it)) }
    val name = who?.let { People.nameOf(it) } ?: "Profile"
    Screen(name, who?.let { listOfNotNull(if (it.type.id == "my_profile") "You" else it["relation"], Profiles.age(it["dob"])?.let { a -> "$a years" }, it["blood_group"]?.let { b -> "Blood group $b" }).joinToString(" · ") }, onBack = { nav.popBackStack() }) {
        if (list == null) { item { SkeletonRows() }; return@Screen }
        if (who == null) { item { EmptyState(ZIcons.Person, "Profile not found", "It may have been deleted.") }; return@Screen }
        val link = People.link(who.id)
        val theirs = list.filter { it.id != who.id && Profiles.owns(it, link) }
        val named = list.filter { it.id != who.id && Profiles.namedIn(it, link) }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PhotoAvatar(photo, name, 72, onCamera = takePhoto, onGallery = { pickPhoto.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name, style = MaterialTheme.typography.titleLarge, color = c.text)
                        Text(plural(theirs.size, "record"), style = MaterialTheme.typography.bodySmall, color = c.muted)
                    }
                }
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Edit details", onClick = { nav.navigate("edit/${who.type.id}/${who.id}") })
                    Pill("Make this the open profile", onClick = { scope.launch(Dispatchers.Main) { s.prefs.put(Profiles.ACTIVE, link); snacks.show("$name's profile is open on Home") } })
                }
            }
        }
        // Documents
        val docs = theirs.filter { it.type.id == "document_location" }
        item { SectionHeader("Documents", docs.size, "Add") { scope.launch(Dispatchers.Main) { s.prefs.put(Profiles.ACTIVE, link); nav.navigate("scan/0/newdoc") } } }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                if (docs.isEmpty()) Text("No documents yet. Add Aadhaar, PAN, passport or a birth certificate.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                val withFiles = files.mapNotNull { it.recordId }.toSet()
                docs.sortedBy { it.title.lowercase() }.forEachIndexed { i, r ->
                    if (i > 0) Divider()
                    RecordRow(r.title, r.subtitle, icon = ZIcons.Document, chip = if (r.id !in withFiles) "No scan" else null, onClick = { nav.navigate("record/${r.id}") })
                }
            }
        }
        // Education
        val certs = theirs.filter { it.type.id == "certificate" }
        item { SectionHeader("Education", certs.size, if (certs.isEmpty()) "Add" else "Timeline") { if (certs.isEmpty()) scope.launch(Dispatchers.Main) { s.prefs.put(Profiles.ACTIVE, link); nav.navigate("scan/0/newcert") } else nav.navigate("education/$personId") } }
        item {
            ClayCard(Modifier.fillMaxWidth()) {
                if (certs.isEmpty()) Text("School reports, certificates, prizes and degrees appear here, year by year.", style = MaterialTheme.typography.bodySmall, color = c.muted)
                EducationTimeline.byYear(certs).take(4).forEach { (year, rs) ->
                    Text(year?.toString() ?: "Year not set", style = MaterialTheme.typography.labelLarge, color = c.violet5, modifier = Modifier.padding(top = 6.dp))
                    rs.forEach { r -> RecordRow(r.title, listOfNotNull(r["level"], r["result"]).joinToString(" · "), icon = ZIcons.Book, onClick = { nav.navigate("record/${r.id}") }) }
                }
            }
        }
        // Everything else that is theirs, by section
        theirs.filter { it.type.id !in setOf("document_location", "certificate") }.groupBy { it.type.category }.toSortedMap(compareBy { it.ordinal }).forEach { (cat, rs) ->
            item { SectionHeader(cat.title, rs.size) }
            item {
                ClayCard(Modifier.fillMaxWidth()) {
                    rs.forEachIndexed { i, r ->
                        if (i > 0) Divider()
                        RecordRow(r.title, r.subtitle, brand = r.type.brandKey?.let { r[it] }, icon = if (r.type.brandKey == null) iconFor(cat) else null, onClick = { nav.navigate("record/${r.id}") })
                    }
                }
            }
        }
        if (named.isNotEmpty()) {
            item { SectionHeader("Also named in", named.size) }
            item {
                ClayCard(Modifier.fillMaxWidth()) {
                    named.forEachIndexed { i, r ->
                        if (i > 0) Divider()
                        RecordRow(r.title, r.type.title, brand = r.type.brandKey?.let { r[it] }, icon = if (r.type.brandKey == null) iconFor(r.type.category) else null, onClick = { nav.navigate("record/${r.id}") })
                    }
                }
            }
        }
    }
}

/** Education for one person, from their profile. */
@Composable
fun PersonEducationScreen(personId: Long) {
    val s = LocalSession.current
    val records by remember(s) { s.records.byCategory(Category.EDUCATION) }.collectAsStateWithLifecycle(null)
    val people by remember(s) { s.records.people() }.collectAsStateWithLifecycle(emptyMap())
    val files by remember(s) { s.db.attachments().allFlow() }.collectAsStateWithLifecycle(emptyList())
    EducationScreen(records, people, files, only = People.link(personId))
}


/** A profile photo that changes when tapped: a small sheet offers the camera or the gallery. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoAvatar(photo: ByteArray?, name: String, size: Int, onCamera: () -> Unit, onGallery: () -> Unit) {
    val c = Clay.colors
    var open by remember { mutableStateOf(false) }
    Box(
        Modifier.clip(RoundedCornerShape((size * 0.37f).dp)).clickable(onClickLabel = "Change photo", role = Role.Button) { open = true }.testTag("photo_avatar"),
        contentAlignment = Alignment.BottomEnd,
    ) {
        Avatar(photo, name, size)
        Box(Modifier.padding(3.dp).size((size * 0.32f).dp).clip(androidx.compose.foundation.shape.CircleShape).background(c.violet5), contentAlignment = Alignment.Center) {
            androidx.compose.material3.Icon(ZIcons.Camera, null, Modifier.size((size * 0.17f).dp), tint = androidx.compose.ui.graphics.Color.White)
        }
    }
    if (open) ModalBottomSheet(onDismissRequest = { open = false }, containerColor = c.background) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(if (photo == null) "Add a photo" else "Change photo", style = MaterialTheme.typography.titleLarge, color = c.text)
            Spacer(Modifier.height(6.dp))
            RecordRow("Take a photo", "Use the camera", icon = ZIcons.Camera, onClick = { open = false; onCamera() })
            RecordRow("Choose from gallery", "Pick a photo on this phone", icon = ZIcons.Image, onClick = { open = false; onGallery() })
        }
    }
}
