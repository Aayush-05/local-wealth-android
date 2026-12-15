package app.localwealth.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.localwealth.ui.common.LocalBottomInset
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.localwealth.ui.accounts.AccountDetailScreen
import app.localwealth.ui.accounts.AccountsScreen
import app.localwealth.ui.activity.ActivityScreen
import app.localwealth.ui.assistant.AssistantScreen
import app.localwealth.ui.bills.BillsScreen
import app.localwealth.ui.budgets.BudgetsScreen
import app.localwealth.ui.goals.DebtScreen
import app.localwealth.ui.goals.GoalDetailScreen
import app.localwealth.ui.goals.GoalEditScreen
import app.localwealth.ui.goals.GoalsScreen
import app.localwealth.ui.goals.WhatIfScreen
import app.localwealth.ui.home.HomeScreen
import app.localwealth.ui.imports.ImportScreen
import app.localwealth.ui.insights.InsightsScreen
import app.localwealth.ui.onboarding.OnboardingScreen
import app.localwealth.ui.settings.SettingsScreen
import app.localwealth.ui.splits.SplitScreen
import app.localwealth.ui.splits.SplitsOverviewScreen
import app.localwealth.ui.tax.TaxScreen
import app.localwealth.ui.transaction.AddTransactionScreen
import app.localwealth.ui.transaction.TransactionDetailScreen

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    HOME("home", "Home", Icons.Outlined.Home),
    ACTIVITY("activity", "Activity", Icons.AutoMirrored.Outlined.ReceiptLong),
    INSIGHTS("insights", "Insights", Icons.Outlined.BarChart),
    GOALS("goals", "Goals", Icons.Outlined.Flag),
    SETTINGS("settings", "Settings", Icons.Outlined.Settings),
}

@Composable
fun LwApp(onboardingDone: Boolean, hideAmounts: Boolean, onToggleHide: () -> Unit, startRoute: String? = null) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val showBar = Tab.entries.any { it.route == route }
    // Content runs edge to edge behind a floating, rounded tab bar (iOS-style). Screens pad by LocalBottomInset.
    Scaffold(containerColor = MaterialTheme.colorScheme.background, contentWindowInsets = WindowInsets.statusBars) { padding ->
        val navBar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val m = Modifier.padding(top = padding.calculateTopPadding())
        Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalBottomInset provides if (showBar) navBar + FloatingBarHeight + 24.dp else navBar) {
        // Widgets and the quick settings tile open a screen on top of Home, so Back returns there.
        androidx.compose.runtime.LaunchedEffect(startRoute) { if (onboardingDone && startRoute != null) nav.navigate(startRoute) }
        NavHost(nav, startDestination = if (onboardingDone) "home" else "onboarding") {
            composable("onboarding") { OnboardingScreen(onDone = { nav.navigate("home") { popUpTo("onboarding") { inclusive = true } } }) }
            composable("home") {
                HomeScreen(
                    onOpenTransaction = { nav.navigate("txn/$it") }, onSeeAll = { nav.switchTab("activity") },
                    onAccounts = { nav.navigate("accounts") }, onBills = { nav.navigate("bills") }, onGoal = { nav.navigate("goal/$it") },
                    onAssistant = { nav.navigate("assistant") }, hideAmounts = hideAmounts, onToggleHide = onToggleHide, modifier = m,
                )
            }
            composable("activity") { ActivityScreen(onOpen = { nav.navigate("txn/$it") }, onAdd = { nav.navigate("add") }, modifier = m) }
            composable("insights") { InsightsScreen(onBudgets = { nav.navigate("budgets") }, onBills = { nav.navigate("bills") }, onTax = { nav.navigate("tax") }, modifier = m) }
            composable("goals") { GoalsScreen(onOpen = { nav.navigate("goal/$it") }, onNew = { nav.navigate("goal/edit/0") }, onWhatIf = { nav.navigate("whatif") }, onDebt = { nav.navigate("debt") }, modifier = m) }
            composable("settings") { SettingsScreen(onImport = { nav.navigate("import") }, onSplits = { nav.navigate("splits") }, onAccounts = { nav.navigate("accounts") }, modifier = m) }

            composable("txn/{id}", listOf(navArgument("id") { type = NavType.LongType })) {
                TransactionDetailScreen(onBack = nav::popBackStack, onSplit = { nav.navigate("split/$it") })
            }
            composable("add") { AddTransactionScreen(onBack = nav::popBackStack) }
            composable("accounts") { AccountsScreen(onBack = nav::popBackStack, onOpen = { nav.navigate("account/$it") }) }
            composable("account/{id}", listOf(navArgument("id") { type = NavType.LongType })) {
                AccountDetailScreen(onBack = nav::popBackStack, onOpenTransaction = { nav.navigate("txn/$it") })
            }
            composable("bills") { BillsScreen(onBack = nav::popBackStack) }
            composable("budgets") { BudgetsScreen(onBack = nav::popBackStack) }
            composable("goal/{id}", listOf(navArgument("id") { type = NavType.LongType })) {
                GoalDetailScreen(onBack = nav::popBackStack, onEdit = { nav.navigate("goal/edit/$it") })
            }
            composable("goal/edit/{id}", listOf(navArgument("id") { type = NavType.LongType })) { GoalEditScreen(onBack = nav::popBackStack) }
            composable("whatif") { WhatIfScreen(onBack = nav::popBackStack) }
            composable("debt") { DebtScreen(onBack = nav::popBackStack) }
            composable("tax") { TaxScreen(onBack = nav::popBackStack) }
            composable("import") { ImportScreen(onBack = nav::popBackStack) }
            composable("assistant") { AssistantScreen(onBack = nav::popBackStack, onOpenTransaction = { nav.navigate("txn/$it") }) }
            composable("splits") { SplitsOverviewScreen(onBack = nav::popBackStack, onOpen = { nav.navigate("txn/$it") }) }
            composable("split/{id}", listOf(navArgument("id") { type = NavType.LongType })) { SplitScreen(onBack = nav::popBackStack) }
        }
        }
        AnimatedVisibility(
            visible = showBar, enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            FloatingTabBar(route) { nav.switchTab(it) }
        }
        }
    }
}

private val FloatingBarHeight = 64.dp

@Composable
private fun FloatingTabBar(route: String?, onSelect: (String) -> Unit) {
    val dark = isSystemInDarkTheme()
    val shape = RoundedCornerShape(32.dp)
    Row(
        Modifier
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .shadow(18.dp, shape, ambientColor = Color.Black.copy(alpha = 0.18f), spotColor = Color.Black.copy(alpha = 0.22f))
            .clip(shape)
            .background(if (dark) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface)
            .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f), shape)
            .height(FloatingBarHeight)
            .fillMaxWidth()
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tab.entries.forEach { t ->
            val selected = route == t.route
            val bg by animateColorAsState(if (selected) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f) else Color.Transparent, label = "tab-bg")
            val fg by animateColorAsState(if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f), label = "tab-fg")
            Column(
                Modifier
                    .weight(1f)
                    .padding(vertical = 6.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(bg)
                    .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(t.route) })
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(t.icon, contentDescription = null, tint = fg, modifier = Modifier.size(22.dp))
                Text(t.label, style = MaterialTheme.typography.labelSmall, color = fg, maxLines = 1)
            }
        }
    }
}

private fun NavHostController.switchTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}
