// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

import SwiftUI

struct WelcomeSplashView: View {
    @EnvironmentObject private var appState: WhimSafeAppState

    var body: some View {
        ZStack {
            LinearGradient(
                colors: [WhimSafeTheme.deepBlueHero, WhimSafeTheme.darkSurface],
                startPoint: .top,
                endPoint: .bottom
            )
            .ignoresSafeArea()

            VStack(spacing: 24) {
                Spacer()

                ZStack {
                    Circle()
                        .fill(WhimSafeTheme.electricCyan.opacity(0.16))
                        .frame(width: 112, height: 112)
                    Image(systemName: "lock.shield.fill")
                        .font(.system(size: 58))
                        .foregroundStyle(WhimSafeTheme.electricCyan)
                }

                VStack(spacing: 8) {
                    Text("WhimSafe")
                        .font(.largeTitle.bold())
                        .foregroundStyle(.white)
                    Text("Know what you can spend guilt-free — while bills, debt minimums, and reserves stay untouchable.")
                        .font(.subheadline)
                        .foregroundStyle(WhimSafeTheme.silverBorder)
                        .multilineTextAlignment(.center)
                        .padding(.horizontal, 24)
                }

                VStack(spacing: 12) {
                    TrustRow(
                        icon: "key.fill",
                        title: "100% On-Device Encrypted Vault",
                        detail: "Keychain device-only keys & zero iCloud key sync."
                    )
                    TrustRow(
                        icon: "wifi.slash",
                        title: "Zero Network Access",
                        detail: "No cloud accounts, no trackers, no outbound requests."
                    )
                    TrustRow(
                        icon: "sparkles",
                        title: "Local AI Second Opinion",
                        detail: "Risk-Averse, Medium Risk & High Risk lenses powered on-device."
                    )
                }
                .padding(.horizontal, 20)

                Spacer()

                VStack(spacing: 12) {
                    Button {
                        appState.startEmptyVault()
                    } label: {
                        Text("Get Started")
                            .font(.headline)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 14)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(WhimSafeTheme.electricCyan)
                    .foregroundStyle(WhimSafeTheme.midnightInk)

                    Button {
                        appState.loadAlphaSampleProfile()
                    } label: {
                        Text("Load Alpha Sample Profile")
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 10)
                    }
                    .buttonStyle(.bordered)
                    .tint(WhimSafeTheme.silverBorder)
                    .foregroundStyle(.white)
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 28)
            }
        }
    }
}

private struct TrustRow: View {
    let icon: String
    let title: String
    let detail: String

    var body: some View {
        HStack(spacing: 14) {
            Image(systemName: icon)
                .font(.title3)
                .foregroundStyle(WhimSafeTheme.electricCyan)
                .frame(width: 28)
            VStack(alignment: .leading, spacing: 2) {
                Text(title)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(.white)
                Text(detail)
                    .font(.caption)
                    .foregroundStyle(WhimSafeTheme.silverBorder)
            }
            Spacer()
        }
        .padding(14)
        .background(WhimSafeTheme.darkCard.opacity(0.9))
        .clipShape(RoundedRectangle(cornerRadius: 14))
        .overlay(
            RoundedRectangle(cornerRadius: 14)
                .stroke(WhimSafeTheme.silverBorder.opacity(0.18), lineWidth: 1)
        )
    }
}
