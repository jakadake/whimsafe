// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

import SwiftUI

struct MainTabView: View {
    @EnvironmentObject private var appState: WhimSafeAppState
    @EnvironmentObject private var lockManager: BiometricLockManager
    @State private var showVaultSheet: Bool = false

    var body: some View {
        TabView {
            NavigationStack {
                HomeWhimView()
                    .navigationTitle("WhimSafe")
                    .toolbar { sharedToolbar }
            }
            .tabItem { Label("Whim", systemImage: "dollarsign.circle.fill") }

            NavigationStack {
                AccountsView()
                    .navigationTitle("Accounts")
                    .toolbar { sharedToolbar }
            }
            .tabItem { Label("Accounts", systemImage: "building.columns.fill") }

            NavigationStack {
                BudgetsAndLeaksView()
                    .navigationTitle("Budgets")
                    .toolbar { sharedToolbar }
            }
            .tabItem { Label("Budgets", systemImage: "chart.pie.fill") }

            NavigationStack {
                DebtsView()
                    .navigationTitle("Debts")
                    .toolbar { sharedToolbar }
            }
            .tabItem { Label("Debts", systemImage: "flame.fill") }

            NavigationStack {
                LocalAiCoachView()
                    .navigationTitle("Local AI")
                    .toolbar { sharedToolbar }
            }
            .tabItem { Label("Local AI", systemImage: "sparkles") }
        }
        .tint(WhimSafeTheme.electricCyan)
        .sheet(isPresented: $showVaultSheet) {
            VaultProfileSheet()
                .environmentObject(appState)
        }
    }

    @ToolbarContentBuilder
    private var sharedToolbar: some ToolbarContent {
        ToolbarItemGroup(placement: .topBarTrailing) {
            Button {
                showVaultSheet = true
            } label: {
                Image(systemName: "person.crop.circle")
            }
            .accessibilityLabel("Vault and Profile")

            Button {
                appState.privacyMasked.toggle()
            } label: {
                Image(systemName: appState.privacyMasked ? "eye.slash.fill" : "eye.fill")
            }
            .accessibilityLabel(appState.privacyMasked ? "Show amounts" : "Hide amounts")

            Button {
                appState.privacyMasked = false
                lockManager.lockNow()
            } label: {
                Image(systemName: "lock.fill")
            }
            .accessibilityLabel("Lock Vault")
        }
    }
}
