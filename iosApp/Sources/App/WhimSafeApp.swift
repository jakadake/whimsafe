// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

import SwiftUI
import WhimSafeCore

@main
struct WhimSafeApp: App {
    @StateObject private var appState = WhimSafeAppState()
    @StateObject private var lockManager = BiometricLockManager()
    @Environment(\.scenePhase) private var scenePhase

    init() {
        // Bind KMP PlatformCrypto seam to Apple CryptoKit / CommonCrypto / zlib once at launch.
        PlatformCrypto.shared.registerDelegate(provider: ApplePlatformCryptoBridge())
    }

    var body: some Scene {
        WindowGroup {
            ZStack {
                if !appState.hasCompletedOnboarding {
                    WelcomeSplashView()
                        .environmentObject(appState)
                } else if lockManager.isLocked {
                    VaultLockScreenView()
                        .environmentObject(lockManager)
                } else {
                    MainTabView()
                        .environmentObject(appState)
                        .environmentObject(lockManager)
                }
            }
            .whimSafePrivacyOverlay()
            .onChange(of: scenePhase) { _, newPhase in
                switch newPhase {
                case .background:
                    lockManager.handleEnteredBackground()
                case .active:
                    lockManager.handleEnteredForeground()
                default:
                    break
                }
            }
        }
    }
}

private struct VaultLockScreenView: View {
    @EnvironmentObject private var lockManager: BiometricLockManager

    var body: some View {
        ZStack {
            WhimSafeTheme.deepBlueHero.ignoresSafeArea()
            VStack(spacing: 20) {
                Image(systemName: "lock.fill")
                    .font(.system(size: 52))
                    .foregroundStyle(WhimSafeTheme.electricCyan)
                Text("WhimSafe Vault Locked")
                    .font(.title2.bold())
                    .foregroundStyle(.white)
                if let msg = lockManager.statusMessage {
                    Text(msg)
                        .font(.footnote)
                        .foregroundStyle(WhimSafeTheme.silverBorder)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 28)
                }
                Button {
                    Task { await lockManager.unlockWithBiometricsOrPasscode() }
                } label: {
                    Label("Unlock Vault", systemImage: "faceid")
                        .font(.headline)
                        .frame(maxWidth: 240)
                        .padding(.vertical, 12)
                }
                .buttonStyle(.borderedProminent)
                .tint(WhimSafeTheme.electricCyan)
                .foregroundStyle(WhimSafeTheme.midnightInk)
            }
        }
    }
}
