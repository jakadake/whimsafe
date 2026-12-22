// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.whimsafe.app.ui.screens.AccountsScreen
import com.whimsafe.app.ui.screens.AiCoachScreen
import com.whimsafe.app.ui.screens.BudgetsScreen
import com.whimsafe.app.ui.screens.DebtsScreen
import com.whimsafe.app.ui.screens.HomeScreen
import com.whimsafe.app.ui.screens.ProfileScreen
import com.whimsafe.app.ui.viewmodel.WhimSafeViewModel

private enum class WhimTab(val route: String, val label: String, val icon: ImageVector) {
    HOME("home", "Whim", Icons.Default.Home),
    ACCOUNTS("accounts", "Accounts", Icons.Default.AccountBalance),
    BUDGETS("budgets", "Budgets", Icons.Default.PieChart),
    DEBTS("debts", "Debts", Icons.Default.CreditCard),
    AI_COACH("ai", "Local AI", Icons.Default.AutoAwesome)
}

private const val ROUTE_PROFILE = "profile"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhimSafeAppShell(
    viewModel: WhimSafeViewModel,
    onLockVault: () -> Unit = {}
) {
    val navController = rememberNavController()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearStatusMessage()
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: WhimTab.HOME.route

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (currentRoute == ROUTE_PROFILE) "Profile" else "WhimSafe") },
                actions = {
                    IconButton(onClick = {
                        if (currentRoute == ROUTE_PROFILE) {
                            navController.popBackStack()
                        } else {
                            navController.navigate(ROUTE_PROFILE) { launchSingleTop = true }
                        }
                    }) {
                        Icon(Icons.Default.AccountCircle, contentDescription = "User Profile")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            NavigationBar {
                WhimTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = currentRoute == tab.route,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(WhimTab.HOME.route) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = WhimTab.HOME.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(WhimTab.HOME.route) {
                HomeScreen(
                    state = state,
                    onEvaluateImpulse = viewModel::evaluateImpulse,
                    onConfirmBuy = viewModel::confirmImpulseBuy,
                    onSkipAndSave = viewModel::resistImpulseBuy
                )
            }
            composable(WhimTab.ACCOUNTS.route) {
                AccountsScreen(
                    state = state,
                    onAddAccount = viewModel::addAccount,
                    onUpdateBalance = viewModel::updateAccountBalance,
                    onImportCsvText = { csv -> viewModel.analyzeBankStatement(csv, importIntoLedger = true) },
                    onClearDemoData = viewModel::resetToEmptyState
                )
            }
            composable(WhimTab.BUDGETS.route) {
                BudgetsScreen(
                    state = state,
                    onToggleBillPaid = viewModel::toggleBillPaid,
                    onAddBill = viewModel::addBill,
                    onAddSavingsGoal = viewModel::addSavingsGoal,
                    onToggleGoalPause = viewModel::toggleSavingsGoalPause,
                    onContributeGoal = viewModel::contributeToSavingsGoal,
                    onOpenAiBudgetGenerator = { navController.navigate(WhimTab.AI_COACH.route) }
                )
            }
            composable(WhimTab.DEBTS.route) {
                DebtsScreen(
                    state = state,
                    onExtraPaymentChange = viewModel::setExtraDebtPayment,
                    onLogPayment = viewModel::logDebtPayment,
                    onAddDebt = viewModel::addDebt
                )
            }
            composable(WhimTab.AI_COACH.route) {
                AiCoachScreen(
                    state = state,
                    onGenerateBudget = viewModel::generateAiBudget,
                    onApplyBudget = viewModel::applyGeneratedBudget,
                    onAnalyzeStatement = viewModel::analyzeBankStatement,
                    onAskQuestion = viewModel::askLocalAi
                )
            }
            composable(ROUTE_PROFILE) {
                ProfileScreen(
                    profile = state.userProfile,
                    onSaveProfile = viewModel::saveUserProfile,
                    onLockVault = onLockVault
                )
            }
        }
    }
}
