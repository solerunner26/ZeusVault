package com.zeusvault.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zeusvault.ui.theme.Clay
import com.zeusvault.ui.theme.Haptic
import com.zeusvault.ui.theme.clay
import com.zeusvault.ui.theme.clayInset
import com.zeusvault.ui.theme.clayPress
import com.zeusvault.ui.theme.rememberHaptics

/**
 * Text field with inline validation: the field gets a peach ring and a one-line fix. The keyboard is
 * asked not to learn what is typed (no suggestions, incognito where the keyboard supports it).
 */
@Composable
fun ClayField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    hint: String? = null,
    keyboard: KeyboardType = KeyboardType.Text,
    secret: Boolean = false,
    singleLine: Boolean = true,
    prefix: String? = null,
    imeAction: ImeAction = ImeAction.Next,
    testTag: String? = null,
    showLabel: Boolean = true,
    visual: VisualTransformation = VisualTransformation.None,
) {
    val c = Clay.colors
    Column(modifier.fillMaxWidth()) {
        if (showLabel) Text(label, style = MaterialTheme.typography.labelMedium, color = c.muted, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp)
                .clayInset(c, 16.dp, if (c.isDark) c.violet1 else c.surface)
                .then(if (error != null) Modifier.border(2.dp, c.peach5, RoundedCornerShape(16.dp)) else Modifier)
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            prefix?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = c.muted); Spacer(Modifier.width(6.dp)) }
            Box(Modifier.weight(1f)) {
                if (value.isEmpty() && hint != null) Text(hint, style = MaterialTheme.typography.bodyLarge, color = c.faint)
                // Keep our own cursor: when the screen reshapes what was typed (MM/YY adds a slash), the
                // cursor goes to the end, so the next digit lands after the slash, not before it.
                var tfv by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(value, androidx.compose.ui.text.TextRange(value.length))) }
                if (tfv.text != value) tfv = androidx.compose.ui.text.input.TextFieldValue(value, androidx.compose.ui.text.TextRange(value.length))
                BasicTextField(
                    value = tfv,
                    onValueChange = { n -> tfv = n; if (n.text != value) onChange(n.text) },
                    singleLine = singleLine,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.text),
                    cursorBrush = SolidColor(c.violet5),
                    visualTransformation = if (secret) PasswordVisualTransformation() else visual,
                    keyboardOptions = KeyboardOptions(keyboardType = keyboard, autoCorrectEnabled = false, imeAction = imeAction),
                    modifier = Modifier.fillMaxWidth().semantics {
                        contentDescription = label
                        if (error != null) error(error)
                    }.then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
                )
            }
        }
        if (error != null) Text(error, style = MaterialTheme.typography.bodySmall, color = c.peachInk, modifier = Modifier.padding(start = 4.dp, top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite })
    }
}


@Composable
fun SwitchRow(title: String, subtitle: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = Clay.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Switch) { onChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = c.text)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.muted) }
        }
        Switch(checked = checked, onCheckedChange = null, colors = SwitchDefaults.colors(checkedTrackColor = c.violet5, uncheckedTrackColor = c.violet1, uncheckedBorderColor = c.violet2))
    }
}

@Composable
fun RadioRow(title: String, subtitle: String? = null, selected: Boolean, onClick: () -> Unit) {
    val c = Clay.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(16.dp)).clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { stateDescription = if (selected) "Selected" else "Not selected" }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = c.text)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.muted) }
        }
        Box(Modifier.size(24.dp).clip(CircleShape).background(if (selected) c.violet5 else c.violet1), contentAlignment = Alignment.Center) {
            if (selected) Icon(ZIcons.Check, null, Modifier.size(16.dp), tint = Color.White)
        }
    }
}

/** PIN dots: filled for each digit typed. */
@Composable
fun PinDots(count: Int, length: Int, error: Boolean = false) {
    val c = Clay.colors
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.semantics { contentDescription = "$count of $length digits entered" }) {
        repeat(length) { i ->
            Box(Modifier.size(18.dp).clip(CircleShape).background(if (i < count) (if (error) c.peach5 else c.violet5) else c.violet1))
        }
    }
}

/** A large custom keypad: digits, backspace and an optional fingerprint key. */
@Composable
fun Keypad(onDigit: (Char) -> Unit, onBack: () -> Unit, onBio: (() -> Unit)? = null) {
    val c = Clay.colors
    val haptics = rememberHaptics()
    val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("bio", "0", "del"))
    Column(verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        rows.forEach { r ->
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                r.forEach { k ->
                    val label = when (k) { "bio" -> "Unlock with fingerprint"; "del" -> "Delete"; else -> k }
                    if (k == "bio" && onBio == null) { Spacer(Modifier.size(72.dp)); return@forEach }
                    Box(
                        Modifier.size(72.dp).clayPress(label = label) {
                            haptics(Haptic.TICK)
                            when (k) { "bio" -> onBio?.invoke(); "del" -> onBack(); else -> onDigit(k[0]) }
                        }.clay(c, 26.dp, c.surface, elevation = 0.6f).semantics { contentDescription = label },
                        contentAlignment = Alignment.Center,
                    ) {
                        when (k) {
                            "bio" -> Icon(ZIcons.Fingerprint, null, Modifier.size(28.dp), tint = c.violet5)
                            "del" -> Icon(ZIcons.Back, null, Modifier.size(26.dp), tint = c.muted)
                            else -> Text(k, fontSize = 26.sp, style = MaterialTheme.typography.headlineMedium, color = c.text, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

/** A clay card with what will be lost, Keep as the safe default, the risky button in peach. */
@Composable
fun ConfirmDialog(title: String, body: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, keep: String = "Keep") {
    val c = Clay.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        shape = RoundedCornerShape(26.dp),
        title = { Text(title, style = MaterialTheme.typography.titleLarge, color = c.text) },
        text = { Text(body, style = MaterialTheme.typography.bodyMedium, color = c.muted) },
        confirmButton = { ClayButton(confirm, peach = true, onClick = onConfirm) },
        dismissButton = { ClayButton(keep, secondary = true, onClick = onDismiss) },
    )
}

/** A pressed-in track with a raised violet fill, a count and what is happening; cancellable. */
@Composable
fun ProgressCard(title: String, done: Int, total: Int, note: String? = null, onCancel: (() -> Unit)? = null) {
    val c = Clay.colors
    ClayCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = c.text, modifier = Modifier.weight(1f))
            val pct = if (total > 0) (done.toLong() * 100L / total.toLong()).coerceIn(0L, 100L) else null
            Text(if (pct != null) "$pct% · $done of $total" else "Working…", style = MaterialTheme.typography.labelMedium, color = c.violet5)
        }
        Spacer(Modifier.padding(4.dp))
        ProgressTrack(if (total > 0) done / total.toFloat() else 0f)
        note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(top = 6.dp)) }
        if (onCancel != null) Text("Cancel", color = c.peachInk, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp).clickable(onClick = onCancel))
    }
}

/** Shows typed digits DDMMYYYY as DD-MM-YYYY, with the cursor kept in the right place. */
private object DateDashes : VisualTransformation {
    override fun filter(text: androidx.compose.ui.text.AnnotatedString): androidx.compose.ui.text.input.TransformedText {
        val raw = text.text
        val shown = com.zeusvault.core.schema.Fmt.dateShown(raw)
        val map = object : androidx.compose.ui.text.input.OffsetMapping {
            override fun originalToTransformed(offset: Int): Int =
                offset + (if (offset >= 2 && raw.length >= 2) 1 else 0) + (if (offset >= 4 && raw.length >= 4) 1 else 0)
            override fun transformedToOriginal(offset: Int): Int =
                (offset - (if (offset > 2) 1 else 0) - (if (offset > 5) 1 else 0)).coerceIn(0, raw.length)
        }
        return androidx.compose.ui.text.input.TransformedText(androidx.compose.ui.text.AnnotatedString(shown), map)
    }
}

/**
 * The one date field used everywhere a date is typed. The person types digits only, day first
 * (07091985), and sees 07-09-1985; the dashes appear by themselves. The calendar button opens a
 * picker. [iso] is the stored value: an ISO date, "" for empty, or, while typing is unfinished, the
 * partial text shown (which no date parser accepts, so forms can't save it).
 * Problems are explained under the field ("Month must be 01 to 12").
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun DateField(
    label: String,
    iso: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    testTag: String? = null,
    pickerTitle: String = label,
) {
    val fmt = com.zeusvault.core.schema.Fmt
    var digits by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(fmt.dateDigits(iso)) }
    var picking by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    // A new value from outside (picker, prefill, "fill from…") replaces what's in the box.
    androidx.compose.runtime.LaunchedEffect(iso) {
        val fromOutside = fmt.date(iso)
        if (fromOutside != null && fmt.dateFromDigits(digits) != fromOutside) digits = fmt.dateDigits(iso)
        if (iso.isEmpty() && digits.length == 8) digits = ""
    }
    fun emit(d: String) {
        digits = d
        onChange(fmt.dateFromDigits(d)?.toString() ?: if (d.isEmpty()) "" else fmt.dateShown(d))
    }
    // Mistakes show as soon as they're certain; an unfinished date is only flagged by the form on Save.
    val problem = fmt.dateProblem(digits).takeIf { it != fmt.DATE_INCOMPLETE }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        ClayField(
            label, digits, { emit(fmt.dateInput(it)) }, Modifier.weight(1f),
            error = problem ?: error, hint = "DD-MM-YYYY", keyboard = KeyboardType.Number, testTag = testTag, visual = DateDashes,
        )
        Spacer(Modifier.width(8.dp))
        Column {
            Spacer(Modifier.padding(top = 21.dp))
            IconAction(ZIcons.Calendar, "Pick $pickerTitle from a calendar") { picking = true }
        }
    }
    if (picking) {
        val start = fmt.dateFromDigits(digits)?.atStartOfDay(java.time.ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
        val state = androidx.compose.material3.rememberDatePickerState(initialSelectedDateMillis = start)
        androidx.compose.material3.DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    state.selectedDateMillis?.let { emit(fmt.dateDigits(java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate().toString())) }
                    picking = false
                }) { Text("OK") }
            },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { picking = false }) { Text("Cancel") } },
        ) { androidx.compose.material3.DatePicker(state) }
    }
}

/**
 * A day of the month (card statement day, bill due day, SIP date): tap, then tap a day from 1 to 31.
 * Nothing to type, so nothing can be rejected. [value] is the day as digits ("5"), or "".
 */
@Composable
fun DayField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, error: String? = null, testTag: String? = null) {
    val c = Clay.colors
    var picking by remember { mutableStateOf(false) }
    val day = value.filter { it.isDigit() }.toIntOrNull()?.takeIf { it in 1..31 }
    Column(modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = c.muted, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp)
                .clayInset(c, 16.dp, if (c.isDark) c.violet1 else c.surface)
                .clip(RoundedCornerShape(16.dp))
                .clickable(role = Role.Button, onClickLabel = "Pick $label") { picking = true }
                .padding(horizontal = 14.dp, vertical = 14.dp)
                .semantics { contentDescription = label }
                .then(if (testTag != null) Modifier.testTag(testTag) else Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                day?.let { "${com.zeusvault.core.schema.Fmt.ordinal(it)} of every month" } ?: "Tap to pick a day",
                style = MaterialTheme.typography.bodyLarge, color = if (day != null) c.text else c.faint, modifier = Modifier.weight(1f),
            )
            if (day != null) Text("Clear", style = MaterialTheme.typography.labelLarge, color = c.peachInk, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onChange("") }.padding(4.dp))
        }
        if (error != null && day == null && value.isNotBlank()) Text(error, style = MaterialTheme.typography.bodySmall, color = c.peachInk, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
    }
    if (picking) AlertDialog(
        onDismissRequest = { picking = false },
        containerColor = c.surface,
        title = { Text(label, style = MaterialTheme.typography.titleLarge, color = c.text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..31).chunked(7).forEach { week ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        week.forEach { d ->
                            val on = d == day
                            Box(
                                Modifier.size(34.dp).clip(CircleShape).background(if (on) c.violet5 else c.violet1)
                                    .clickable(onClickLabel = "Day $d") { onChange(d.toString()); picking = false }
                                    .testTag("day_$d"),
                                contentAlignment = Alignment.Center,
                            ) { Text("$d", style = MaterialTheme.typography.labelLarge, color = if (on) Color.White else c.text) }
                        }
                    }
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { picking = false }) { Text("Close", color = c.violet5) } },
    )
}
