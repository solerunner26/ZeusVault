package com.zeusvault.ui

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.zeusvault.core.schema.Category
import com.zeusvault.ui.components.BottomNav
import com.zeusvault.ui.theme.glassBackdropSource
import com.zeusvault.ui.components.Tabs
import com.zeusvault.ui.screens.*

/**
 * Switch tabs. Home always goes back to Home itself: navigating to the start screen with restoreState
 * could bring back the screens saved when leaving it (Home → Expenses → Vault → Home showed Expenses).
 */
fun androidx.navigation.NavController.selectTab(r: String) {
    if (r == "home") {
        if (!popBackStack("home", inclusive = false)) navigate("home") { launchSingleTop = true }
        return
    }
    navigate(r) { popUpTo("home") { saveState = true }; launchSingleTop = true; restoreState = true }
}

@Composable
fun MainNav() {
    val nav = rememberNavController()
    val app = LocalApp.current
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val pending by app.pendingRoute.collectAsStateWithLifecycle()
    // Tab badges: overdue dues on Home, SMS expenses the parser wasn't sure about on Expenses.
    val session = LocalSession.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val todayState = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(java.time.LocalDate.now()) }
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                val now = java.time.LocalDate.now()
                if (todayState.value != now) todayState.value = now
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    val overdue by androidx.compose.runtime.remember(session, todayState.value) { session.reminders.dues(todayState.value) }
        .collectAsStateWithLifecycle(emptyList())
    val toReview by androidx.compose.runtime.remember(session) { session.expenses.needsReview() }.collectAsStateWithLifecycle(emptyList())
    val badges = mapOf("home" to overdue.count { it.status == com.zeusvault.core.domain.DueStatus.OVERDUE }, "expenses" to toReview.size)

    // A widget, a notice or the share sheet asked for a screen: go there once unlocked.
    LaunchedEffect(pending) {
        val p = pending ?: return@LaunchedEffect
        app.pendingRoute.value = null
        val target = when {
            p.startsWith("record/record/") -> "record/" + p.removePrefix("record/record/")
            p.startsWith("record/attachment/") -> "viewer/" + p.removePrefix("record/attachment/")
            p.startsWith("record/wish/") -> "wish/" + p.removePrefix("record/wish/")
            Regex("^record/[a-z]+/\\d+$").matches(p) -> "reminders"
            else -> p
        }
        runCatching { nav.navigate(target) }
    }

    val glassBackdrop = com.zeusvault.ui.theme.rememberGlassBackdrop()
    CompositionLocalProvider(LocalNav provides nav, com.zeusvault.ui.theme.LocalGlassBackdrop provides glassBackdrop) {
        Box(Modifier.fillMaxSize()) {
            // Tabs cross-fade; going deeper slides in from the right, going back slides the other way.
            // Lite mode and Android's "Remove animations" switch every transition off.
            val animate = com.zeusvault.ui.theme.LocalMotion.current.animate
            val tabs = androidx.compose.runtime.remember { setOf("home", "vault", "expenses", "search", "me") }
            val ease = androidx.compose.animation.core.FastOutSlowInEasing
            fun betweenTabs(a: androidx.navigation.NavBackStackEntry, b: androidx.navigation.NavBackStackEntry) = a.destination.route in tabs && b.destination.route in tabs
            Box(Modifier.fillMaxSize().then(if (com.zeusvault.ui.theme.Clay.colors.glass) Modifier.glassBackdropSource(glassBackdrop) else Modifier)) {
            NavHost(
                nav, startDestination = "home",
                enterTransition = {
                    when {
                        !animate -> androidx.compose.animation.EnterTransition.None
                        betweenTabs(initialState, targetState) -> fadeIn(androidx.compose.animation.core.tween(180))
                        else -> fadeIn(androidx.compose.animation.core.tween(220)) + androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(280, easing = ease)) { it / 6 }
                    }
                },
                exitTransition = {
                    when {
                        !animate -> androidx.compose.animation.ExitTransition.None
                        betweenTabs(initialState, targetState) -> fadeOut(androidx.compose.animation.core.tween(120))
                        else -> fadeOut(androidx.compose.animation.core.tween(180)) + androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(280, easing = ease)) { -it / 12 }
                    }
                },
                popEnterTransition = {
                    when {
                        !animate -> androidx.compose.animation.EnterTransition.None
                        betweenTabs(initialState, targetState) -> fadeIn(androidx.compose.animation.core.tween(180))
                        else -> fadeIn(androidx.compose.animation.core.tween(220)) + androidx.compose.animation.slideInHorizontally(androidx.compose.animation.core.tween(280, easing = ease)) { -it / 12 }
                    }
                },
                popExitTransition = {
                    when {
                        !animate -> androidx.compose.animation.ExitTransition.None
                        betweenTabs(initialState, targetState) -> fadeOut(androidx.compose.animation.core.tween(120))
                        else -> fadeOut(androidx.compose.animation.core.tween(180)) + androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(280, easing = ease)) { it / 6 }
                    }
                },
            ) {
                composable("home") { HomeScreen() }
                composable("vault") { VaultScreen() }
                composable("expenses") { ExpensesScreen() }
                composable("search") { SearchScreen() }
                composable("me") { MeScreen() }
                composable("update") { com.zeusvault.ui.screens.UpdateScreen() }
                composable("permissions") { com.zeusvault.ui.screens.PermissionsScreen(com.zeusvault.ui.LocalApp.current) { nav.popBackStack() } }
                composable("mediclaim") { com.zeusvault.ui.screens.MediclaimScreen() }
                composable("profile/{id}", listOf(navArgument("id") { type = NavType.LongType })) { ProfileScreen(it.arguments!!.getLong("id")) }
                composable("education/{id}", listOf(navArgument("id") { type = NavType.LongType })) { PersonEducationScreen(it.arguments!!.getLong("id")) }
                composable("intro") { com.zeusvault.ui.screens.SplashShowcase(firstRun = true) { nav.popBackStack() } }

                composable("category/{cat}") { CategoryScreen(Category.valueOf(it.arguments?.getString("cat") ?: "BANKING")) }
                composable("add/{cat}") { AddPicker(Category.valueOf(it.arguments?.getString("cat") ?: "BANKING")) }
                composable("add") { AddPicker(null) }
                composable("import") { com.zeusvault.ui.screens.ImportScreen() }
                composable("record/{id}", listOf(navArgument("id") { type = NavType.LongType })) { RecordDetail(it.arguments!!.getLong("id")) }
                composable(
                    "edit/{type}/{id}?prefill={prefill}",
                    listOf(navArgument("id") { type = NavType.LongType }, navArgument("prefill") { type = NavType.StringType; nullable = true; defaultValue = null }),
                ) { RecordEdit(it.arguments!!.getString("type")!!, it.arguments!!.getLong("id"), it.arguments?.getString("prefill")) }

                composable("reminders") { RemindersScreen() }
                composable("calendar") { CalendarScreen() }
                composable("reminder_new") { CustomReminderScreen() }
                composable("budgets") { BudgetsScreen() }
                composable(
                    "expense/{id}?mode={mode}",
                    listOf(navArgument("id") { type = NavType.LongType }, navArgument("mode") { nullable = true; defaultValue = null }),
                ) { ExpenseEdit(it.arguments!!.getLong("id"), it.arguments?.getString("mode")) }
                composable("expense_rules") { PayeeRulesScreen() }
                composable("sms") { SmsSetupScreen() }

                composable("planning/emergency") { EmergencyScreen() }
                composable("planning/nominations") { NominationsScreen() }
                composable("planning/assets") { AssetsScreen() }
                composable("planning/review") { AnnualReviewScreen() }
                composable("planning/changelog") { ChangeLogScreen() }
                composable("planning/cashflow") { CashFlowScreen() }

                composable("passwords") { PasswordsScreen() }
                composable("password_check") { PasswordCheckScreen() }
                composable("generator") { GeneratorScreen(null) }
                composable("password_import") { PasswordImportScreen() }

                composable("lists") { ListsScreen() }
                composable(
                    "wish_new?name={name}&link={link}",
                    listOf(navArgument("name") { nullable = true; defaultValue = null }, navArgument("link") { nullable = true; defaultValue = null }),
                ) { WishEdit(0, it.arguments?.getString("name"), it.arguments?.getString("link")) }
                composable("wish/{id}", listOf(navArgument("id") { type = NavType.LongType })) { WishEdit(it.arguments!!.getLong("id"), null, null) }

                composable("subscriptions") { SubscriptionsScreen() }
                composable("lent") { MoneyLentScreen() }

                composable("reports") { ReportsScreen() }
                composable("settings/appearance") { AppearanceScreen() }
                composable("settings/security") { SecurityScreen() }
                composable("settings/backup") { BackupScreen() }
                composable("settings/notifications") { NotificationsScreen() }
                composable("settings/decoy") { DecoyScreen() }

                composable("scan/{recordId}/{kind}", listOf(navArgument("recordId") { type = NavType.LongType })) {
                    ScannerScreen(it.arguments!!.getLong("recordId"), it.arguments!!.getString("kind") ?: "document")
                }
                composable("viewer/{id}", listOf(navArgument("id") { type = NavType.LongType })) { ViewerScreen(it.arguments!!.getLong("id")) }
            }
            }
            if (route in Tabs.map { it.route }) {
                BottomNav(route, badges = badges, onSelect = { r -> nav.selectTab(r) }, modifier = Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}
