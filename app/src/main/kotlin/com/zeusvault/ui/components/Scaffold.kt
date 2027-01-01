package com.zeusvault.ui.components

import com.zeusvault.ui.theme.screenBackground
import com.zeusvault.ui.theme.liveBlurBehind
import com.zeusvault.ui.theme.LocalGlassBackdrop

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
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

    /** A failure: says what went wrong in plain words and offers Retry when it can be tried again. */
    fun error(message: String, onRetry: (() -> Unit)? = null) = scope.launch(Dispatchers.Main) {
        host.currentSnackbarData?.dismiss()
        val result = kotlinx.coroutines.withTimeoutOrNull(onRetry?.let { 10_000L } ?: 5_000L) {
            host.showSnackbar(message, actionLabel = onRetry?.let { "Retry" }, duration = SnackbarDuration.Indefinite)
        }
        if (result == null) host.currentSnackbarData?.dismiss()
        if (result == SnackbarResult.ActionPerformed) onRetry?.invoke()
    }
}

/**
 * Runs one action at a time for a button: a second tap while it runs is ignored (no double saves),
 * [active] drives the button's spinner, and a failure shows an error with Retry instead of crashing.
 */
class Busy(private val scope: CoroutineScope, private val snacks: Snacks, private val haptics: (com.zeusvault.ui.theme.Haptic) -> Unit) {
    var active by androidx.compose.runtime.mutableStateOf(false)
        private set

    fun run(failure: String = "Couldn't save. Your phone may be low on space.", block: suspend () -> Unit) {
        if (active) return
        active = true
        scope.launch(Dispatchers.Main) {
            try {
                block()
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (t: Throwable) {
                android.util.Log.w("ZeusVault", "Action failed: ${t.javaClass.simpleName}")
                haptics(com.zeusvault.ui.theme.Haptic.ERROR)
                snacks.error(failure) { run(failure, block) }
            } finally {
                active = false
            }
        }
    }
}

/**
 * The screens' coroutine scope, with a safety net: if an action fails unexpectedly (a full disk, a
 * file that vanished) the person gets a plain message and a buzz, not a crash. One failure doesn't
 * cancel the screen's other work.
 */
@Composable
fun rememberSafeScope(): CoroutineScope {
    val base = androidx.compose.runtime.rememberCoroutineScope()
    val snacks = LocalSnacks.current
    val haptics = com.zeusvault.ui.theme.rememberHaptics()
    return androidx.compose.runtime.remember(base, snacks) {
        val handler = kotlinx.coroutines.CoroutineExceptionHandler { _, t ->
            android.util.Log.w("ZeusVault", "Action failed: ${t.javaClass.simpleName}")
            haptics(com.zeusvault.ui.theme.Haptic.ERROR)
            snacks.error("Something went wrong. Please try again.")
        }
        CoroutineScope(base.coroutineContext + kotlinx.coroutines.SupervisorJob(base.coroutineContext[kotlinx.coroutines.Job]) + handler)
    }
}

@Composable
fun rememberBusy(): Busy {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val snacks = LocalSnacks.current
    val haptics = com.zeusvault.ui.theme.rememberHaptics()
    return androidx.compose.runtime.remember(scope, snacks) { Busy(scope, snacks, haptics) }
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
    dirty: Boolean = false,
    onRefresh: (suspend () -> Unit)? = null,
    content: LazyListScope.() -> Unit,
) {
    val c = Clay.colors
    // Unsaved work: the header arrow and the system back gesture both ask before throwing it away.
    var askDiscard by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val back: (() -> Unit)? = onBack?.let { b -> { if (dirty) askDiscard = true else b() } }
    // Registered when the form becomes dirty, so it sits above Navigation's own back handler.
    val dispatcher = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    androidx.compose.runtime.DisposableEffect(dispatcher, dirty && onBack != null) {
        val cb = object : androidx.activity.OnBackPressedCallback(true) { override fun handleOnBackPressed() { askDiscard = true } }
        if (dirty && onBack != null) dispatcher?.addCallback(cb)
        onDispose { cb.remove() }
    }
    if (askDiscard) ConfirmDialog("Discard changes?", "What you typed on this screen will be lost.", "Discard",
        onConfirm = { askDiscard = false; onBack?.invoke() }, onDismiss = { askDiscard = false }, keep = "Keep editing")
    Column(Modifier.fillMaxSize().screenBackground(c).statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (back != null) {
                IconAction(ZIcons.Back, "Back", onClick = back)
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.headlineLarge, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
                subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.muted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
            Spacer(Modifier.width(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { actions() }
        }
        val list = @Composable {
            LazyColumn(
                Modifier.fillMaxSize().testTag("screen_list"),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 10.dp, bottom = if (bottomPadding) 120.dp else 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                content = content,
            )
        }
        if (onRefresh == null) list() else {
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            var refreshing by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
            androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = { if (!refreshing) { refreshing = true; scope.launch(Dispatchers.Main) { try { onRefresh() } finally { refreshing = false } } } },
                modifier = Modifier.fillMaxSize(),
            ) { list() }
        }
    }
}

private object Unset

/**
 * True once the value [state] reads differs from what it was when [ready] first became true
 * (after an edit screen has loaded its record). [state] must return a value copy, like toMap().
 */
@Composable
fun rememberDirty(ready: Boolean = true, state: () -> Any?): Boolean {
    var baseline by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Any?>(Unset) }
    val current = state()
    androidx.compose.runtime.LaunchedEffect(ready) { if (ready && baseline === Unset) baseline = state() }
    return ready && baseline !== Unset && current != baseline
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
fun BottomNav(current: String?, onSelect: (String) -> Unit, modifier: Modifier = Modifier, badges: Map<String, Int> = emptyMap()) {
    val c = Clay.colors
    Row(
        modifier.navigationBarsPadding().padding(14.dp).fillMaxWidth().heightIn(min = 70.dp)
            .then(if (c.glass) Modifier.liveBlurBehind(35.dp) else Modifier).clay(c, 35.dp, sceneBackdrop = LocalGlassBackdrop.current == null || android.os.Build.VERSION.SDK_INT < 31).padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tabs.forEach { t ->
            val sel = current == t.route
            Column(
                Modifier.weight(1f).padding(horizontal = 2.dp, vertical = 8.dp).heightIn(min = 54.dp)
                    .then(if (sel) Modifier.clayInset(c, 20.dp, c.violet1) else Modifier.clip(RoundedCornerShape(20.dp)))
                    .clickable(role = Role.Tab) { onSelect(t.route) }
                    .semantics {
                        selected = sel
                        (badges[t.route] ?: 0).takeIf { it > 0 }?.let { stateDescription = "$it waiting" }
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box {
                    Icon(t.icon, null, Modifier.size(21.dp), tint = if (sel) c.violet5 else c.muted)
                    val n = badges[t.route] ?: 0
                    if (n > 0) Box(
                        Modifier.align(Alignment.TopEnd).offset(x = 9.dp, y = (-5).dp).heightIn(min = 16.dp).widthIn(min = 16.dp)
                            .clip(RoundedCornerShape(8.dp)).background(c.peach5).padding(horizontal = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(if (n > 9) "9+" else "$n", style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1) }
                }
                // Tab labels grow with the system font size up to 130%, then stop, so all five always fit.
                val fs = androidx.compose.ui.platform.LocalDensity.current.fontScale
                val label = MaterialTheme.typography.labelSmall.let { st -> if (fs > 1.3f) st.copy(fontSize = st.fontSize * (1.3f / fs)) else st }
                Text(t.label, style = label, color = if (sel) c.violet5 else c.muted, maxLines = 1, softWrap = false)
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
