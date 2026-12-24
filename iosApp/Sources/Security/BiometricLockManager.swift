// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

import Foundation
import LocalAuthentication

/// Fail-closed Face ID / Touch ID / Device Passcode lock manager matching Android `BiometricLockManager`.
@MainActor
public final class BiometricLockManager: ObservableObject {
    public static let autoLockTimeoutSeconds: TimeInterval = 60

    @Published public private(set) var isLocked: Bool = false
    @Published public private(set) var isDeviceSecure: Bool = true
    @Published public private(set) var statusMessage: String?

    private var backgroundedAt: Date?

    public init() {
        refreshSecurityCapability()
    }

    public func refreshSecurityCapability() {
        let context = LAContext()
        var authError: NSError?
        let available = context.canEvaluatePolicy(.deviceOwnerAuthentication, error: &authError)
        isDeviceSecure = available
        if !available {
            statusMessage = "Set a device passcode in iOS Settings -> Face ID & Passcode to unlock your vault."
        }
    }

    public func lockNow() {
        isLocked = true
        backgroundedAt = nil
    }

    public func handleEnteredBackground() {
        if backgroundedAt == nil {
            backgroundedAt = Date()
        }
    }

    public func handleEnteredForeground() {
        if let backgroundedAt, Date().timeIntervalSince(backgroundedAt) >= Self.autoLockTimeoutSeconds {
            isLocked = true
        }
        self.backgroundedAt = nil
        refreshSecurityCapability()
    }

    public func unlockWithBiometricsOrPasscode() async {
        let context = LAContext()
        context.localizedCancelTitle = "Cancel"
        var authError: NSError?
        guard context.canEvaluatePolicy(.deviceOwnerAuthentication, error: &authError) else {
            // Fail-closed invariant: never unlock if device has no passcode/biometrics enrolled.
            isDeviceSecure = false
            isLocked = true
            statusMessage = "Vault unlock blocked: enroll a passcode or Face ID in iOS Settings."
            return
        }
        isDeviceSecure = true
        do {
            let success = try await context.evaluatePolicy(
                .deviceOwnerAuthentication,
                localizedReason: "Unlock your encrypted WhimSafe vault."
            )
            if success {
                isLocked = false
                statusMessage = nil
            }
        } catch {
            isLocked = true
            statusMessage = "Authentication canceled or failed. Tap Unlock to try again."
        }
    }
}
