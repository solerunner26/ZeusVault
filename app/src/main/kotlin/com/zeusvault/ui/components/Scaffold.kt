package com.zeusvault.ui.components

import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zeusvault.ui.theme.Clay
import com.zeusvault.ui.theme.clay
import com.zeusvault.ui.theme.clayInset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Snackbar with Undo: bottom bar for 4 seconds; delete and mark paid can be undone for 10 seconds. */
class Snacks(private val host: SnackbarHostState, private val scope: CoroutineScope) {
    fun show(message: String) = scope.launch(Dispatchers.Main) {
        host.currentSnackbarData?.dismiss()
        val job = launch { host.showSnackbar(message, duration = SnackbarDuration.Indefinite) }
        delay(4_000); job.cancel()
    }

    fun undo(message: String, onUndo: suspend () -> Unit, onTimeout: suspend () -> Unit = {}) = scope.launch(Dispatchers.Main) {
        host.currentSnackbarData?.dismiss()
        var result: SnackbarResult? = null
        val job = launch { result = host.showSnackbar(message, actionLabel = "Undo", duration = SnackbarDuration.Indefinite) }
        var waited = 0
        while (result == null && waited < 10_000) { delay(100); waited += 100 }
        job.cancel()
        if (result == SnackbarResult.ActionPerformed) onUndo() else onTimeout()
    }
}

val LocalSnacks = compositionLocalOf<Snacks> { error("No snacks") }

@Composable
fun ClaySnackHost(host: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(host, modifier) { data ->
        Snackbar(
            modifier = Modifier.padding(12.dp),
            shape = RoundedCornerShape(18.dp),
            containerColor = Color(0xFF2B2550),
            contentColor = Color.White,
            action = data.visuals.actionLabel?.let { label -> { TextButton(onClick = { data.performAction() }) { Text(label, color = Clay.colors.peach3) } } },
        ) { Text(data.visuals.message) }
    }
}

/** Single-column screen: back arrow, title, subtitle, optional actions, then the content list. */
@Composable
fun Screen(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {},
    bottomPadding: Boolean = true,
    content: LazyListScope.() -> Unit,
) {
    val c = Clay.colors
    Column(Modifier.fillMaxSize().background(c.background).statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconAction(ZIcons.Back, "Back", onClick = onBack)
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.headlineLarge, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.muted, maxLines = 2) }
            }
            actions()
        }
        LazyColumn(
            Modifier.fillMaxSize().testTag("screen_list"),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = if (bottomPadding) 120.dp else 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = content,
        )
    }
}

data class Tab(val route: String, val label: String, val icon: ImageVector)

val Tabs = listOf(
    Tab("home", "Home", ZIcons.Home),
    Tab("vault", "Vault", ZIcons.Vault),
    Tab("expenses", "Expenses", ZIcons.Rupee),
    Tab("search", "Search", ZIcons.Search),
    Tab("me", "Me", ZIcons.Person),
)

@Composable
fun BottomNav(current: String?, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = Clay.colors
    Row(
        modifier.navigationBarsPadding().padding(14.dp).fillMaxWidth().height(70.dp).clay(c, 35.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tabs.forEach { t ->
            val sel = current == t.route
            Column(
                Modifier.size(width = 62.dp, height = 54.dp)
                    .then(if (sel) Modifier.clayInset(c, 20.dp, c.violet1) else Modifier.clip(RoundedCornerShape(20.dp)))
                    .clickable(role = Role.Tab) { onSelect(t.route) }
                    .semantics { selected = sel },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(t.icon, null, Modifier.size(21.dp), tint = if (sel) c.violet5 else c.muted)
                Text(t.label, style = MaterialTheme.typography.labelSmall, color = if (sel) c.violet5 else c.muted)
            }
        }
    }
}

@Composable
fun Fab(description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Clay.colors
    Box(modifier.size(60.dp).clickable(role = Role.Button, onClickLabel = description, onClick = onClick).clay(c, 22.dp, c.violet5, androidx.compose.ui.graphics.Brush.linearGradient(listOf(c.violet3, c.violet5))), contentAlignment = Alignment.Center) {
        Icon(ZIcons.Plus, description, Modifier.size(28.dp), tint = Color.White)
    }
}

@Suppress("unused")
val NoInsets = WindowInsets(0, 0, 0, 0)
