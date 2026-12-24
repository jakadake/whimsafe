// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

import SwiftUI

/// Full-screen Deep Blue privacy shield displayed whenever the app leaves `.active` scenePhase,
/// providing iOS App Switcher parity with Android `WindowManager.LayoutParams.FLAG_SECURE`.
public struct AppPrivacyOverlayModifier: ViewModifier {
    @Environment(\.scenePhase) private var scenePhase

    public func body(content: Content) -> some View {
        ZStack {
            content
            if scenePhase != .active {
                ZStack {
                    WhimSafeTheme.deepBlueHero
                        .ignoresSafeArea()
                    VStack(spacing: 12) {
                        Image(systemName: "lock.shield.fill")
                            .font(.system(size: 56))
                            .foregroundStyle(WhimSafeTheme.electricCyan)
                        Text("WhimSafe")
                            .font(.title2.bold())
                            .foregroundStyle(.white)
                        Text("Local Vault Protected")
                            .font(.footnote)
                            .foregroundStyle(WhimSafeTheme.silverBorder)
                    }
                }
                .transition(.opacity)
            }
        }
        .animation(.easeInOut(duration: 0.15), value: scenePhase)
    }
}

public extension View {
    func whimSafePrivacyOverlay() -> some View {
        modifier(AppPrivacyOverlayModifier())
    }
}
