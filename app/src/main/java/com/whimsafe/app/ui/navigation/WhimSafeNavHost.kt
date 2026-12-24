// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.whimsafe.app.data.repository.UndoTicket
import com.whimsafe.app.ui.components.ImportReconciliationDialog
import com.whimsafe.app.ui.components.LocalPrivacyMasked
import com.whimsafe.app.ui.components.WhimSafeIcons
import com.whimsafe.app.ui.components.WhimSafeVisualTokens
import com.whimsafe.app.ui.components.dismissKeyboardOnTapOutside
import com.whimsafe.app.ui.theme.AmberCaution
import com.whimsafe.app.ui.screens.AccountsScreen
import com.whimsafe.app.ui.screens.AiCoachScreen
import com.whimsafe.app.ui.screens.BudgetsScreen
import com.whimsafe.app.ui.screens.DebtsScreen
import com.whimsafe.app.ui.screens.HomeScreen
import com.whimsafe.app.ui.screens.ProfileScreen
import com.whimsafe.app.ui.viewmodel.WhimSafeViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class WhimTab(val route: String, val label: String, val icon: ImageVector) {
    HOME("home", "Whim", WhimSafeIcons.TabWhim),
    ACCOUNTS("accounts", "Accounts", WhimSafeIcons.TabAccounts),
    BUDGETS("budgets", "Budgets", WhimSafeIcons.TabBudgets),
    DEBTS("debts", "Debts", WhimSafeIcons.TabDebts),
    AI_COACH("ai", "Local AI", WhimSafeIcons.TabLocalAi)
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
    val lifecycleOwner = LocalLifecycleOwner.current

    // Refresh auto-payday countdown whenever the app resumes (handles overnight midnight rollovers #5).
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPaydayDate()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 4-second Undo Snackbar (#6): cancels automatically when expired or superseded by a newer mutation.
    LaunchedEffect(state.activeUndoTicket?.tokenId) {
        val ticket = state.activeUndoTicket ?: return@LaunchedEffect
        val autoDismissJob = launch {
            delay(UndoTicket.DEFAULT_UNDO_WINDOW_MS)
            snackbarHostState.currentSnackbarData?.dismiss()
        }
        val result = snackbarHostState.showSnackbar(
            message = ticket.summaryMessage,
            actionLabel = "Undo",
            duration = SnackbarDuration.Indefinite
        )
        autoDismissJob.cancel()
        if (result == SnackbarResult.ActionPerformed) {
            viewModel.undoLastAction()
        } else {
            viewModel.dismissUndoTicket()
        }
    }

    // Standard non-undo status messages (skip if an Undo snackbar is currently active).
    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let {
            if (state.activeUndoTicket == null) {
                snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Short)
            }
            viewModel.clearStatusMessage()
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: WhimTab.HOME.route

    CompositionLocalProvider(LocalPrivacyMasked provides state.isPrivacyMasked) {
        Scaffold(
            modifier = Modifier.dismissKeyboardOnTapOutside(),
            topBar = {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(if (currentRoute == ROUTE_PROFILE) "Profile" else "WhimSafe")
                            if (state.isPrivacyMasked) {
                                Text(
                                    text = "Masked",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = WhimSafeVisualTokens.CyanBadgeContent,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(WhimSafeVisualTokens.CyanBadgeContainer)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                            if (state.activeSandboxPersona != null) {
                                Text(
                                    text = "SANDBOX",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = WhimSafeVisualTokens.DeepBlueHero,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(AmberCaution)
                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    },
                    actions = {
                        if (state.activeSandboxPersona != null) {
                            TextButton(onClick = viewModel::exitSandboxPersona) {
                                Text("Exit", color = AmberCaution, fontWeight = FontWeight.Bold)
                            }
                        }
                        // Top-Bar Privacy Mask toggle (#4)
                        IconButton(onClick = viewModel::togglePrivacyMask) {
                            Icon(
                                imageVector = if (state.isPrivacyMasked) WhimSafeIcons.PrivacyMasked else WhimSafeIcons.PrivacyVisible,
                                contentDescription = if (state.isPrivacyMasked) {
                                    "Show balances — privacy mask active"
                                } else {
                                    "Hide balances"
                                },
                                tint = if (state.isPrivacyMasked) {
                                    WhimSafeVisualTokens.CyanAccent
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        }
                        IconButton(onClick = {
                            if (currentRoute == ROUTE_PROFILE) {
                                navController.popBackStack()
                            } else {
                                navController.navigate(ROUTE_PROFILE) { launchSingleTop = true }
                            }
                        }) {
                            Icon(WhimSafeIcons.Profile, contentDescription = "User Profile")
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
                        onEvaluateImpulseCents = viewModel::evaluateImpulseCents,
                        onConfirmBuy = viewModel::confirmImpulseBuy,
                        onSkipAndSave = viewModel::resistImpulseBuy,
                        onParkCoolOff = viewModel::parkImpulseForCoolOff,
                        onBuyCoolOffItem = viewModel::buyCoolOffItem,
                        onSkipCoolOffItem = viewModel::skipCoolOffItem,
                        onToggleWaterfall = viewModel::toggleWaterfallExpanded,
                        onSavePaydaySchedule = viewModel::savePaydaySchedule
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
                        onSaveBillAutoMatch = viewModel::saveBillAutoMatch,
                        onAddSavingsGoal = viewModel::addSavingsGoal,
                        onToggleGoalPause = viewModel::toggleSavingsGoalPause,
                        onContributeGoal = viewModel::contributeToSavingsGoal,
                        onConfirmCycleReset = viewModel::confirmCycleReset,
                        onRecategorizeMerchant = viewModel::recategorizeMerchant,
                        onDeleteMerchantRule = viewModel::deleteMerchantRule,
                        onClearAllMerchantRules = viewModel::clearAllMerchantRules,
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
                        onAskQuestion = viewModel::askLocalAi,
                        onRequestSecondOpinion = viewModel::requestSecondOpinion,
                        onSelectRiskProfile = viewModel::setDefaultAiRiskProfile
                    )
                }
                composable(ROUTE_PROFILE) {
                    ProfileScreen(
                        profile = state.userProfile,
                        paydayCountdown = state.paydayCountdown,
                        cycleResetPreview = state.cycleResetPreview,
                        selfTestReport = state.selfTestReport,
                        isSelfTestRunning = state.isSelfTestRunning,
                        installedModels = state.installedModels,
                        freeStorageMb = state.freeStorageMb,
                        blackBoxEntryCount = state.blackBoxEntryCount,
                        blackBoxPreview = state.blackBoxPreview,
                        activeSandboxPersona = state.activeSandboxPersona,
                        pendingRestorePreview = state.pendingRestorePreview,
                        vaultChecksumProof = state.vaultChecksumProof,
                        onSaveProfile = viewModel::saveUserProfile,
                        onConfirmCycleReset = viewModel::confirmCycleReset,
                        onRunSelfTest = viewModel::runHardwareSelfTest,
                        onBuildShareableReport = viewModel::buildShareableDiagnosticReport,
                        onImportModelUri = viewModel::importLocalModelUri,
                        onDeleteModel = viewModel::deleteLocalModel,
                        onClearBlackBoxLog = viewModel::clearBlackBoxLog,
                        onEnterSandboxPersona = viewModel::enterSandboxPersona,
                        onExitSandboxPersona = viewModel::exitSandboxPersona,
                        onExportEncryptedBackup = viewModel::exportEncryptedBackup,
                        onStageEncryptedRestore = viewModel::stageEncryptedRestore,
                        onSelectRestoreMode = viewModel::setPendingRestoreMode,
                        onSelectRestoreConflictPolicy = viewModel::setPendingRestoreConflictPolicy,
                        onConfirmPendingRestore = viewModel::confirmPendingRestore,
                        onDismissPendingRestore = viewModel::dismissPendingRestore,
                        onComputeVaultChecksum = viewModel::computeVaultIntegrityChecksum,
                        onLockVault = {
                            viewModel.resetTransientSecurityState()
                            onLockVault()
                        }
                    )
                }
            }
        }

        // Intermediate Preview Dialog for Statement Import Reconciliation & Bill Auto-Matching (#9 + #10)
        state.pendingImportPreview?.let { preview ->
            ImportReconciliationDialog(
                reconciliationPlan = preview.reconciliationPlan,
                billMatches = preview.billMatches,
                onConfirm = viewModel::confirmPendingImport,
                onDismiss = viewModel::dismissPendingImport
            )
        }
    }
}
