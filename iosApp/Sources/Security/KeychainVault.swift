// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

import Foundation
import Security

public enum KeychainVaultError: LocalizedError {
    case unexpectedStatus(OSStatus)
    case invalidKeyData

    public var errorDescription: String? {
        switch self {
        case .unexpectedStatus(let status):
            return "Keychain operation failed with status \(status)."
        case .invalidKeyData:
            return "Stored master vault key has an invalid length."
        }
    }
}

/// Hardware-backed, non-iCloud-synced Keychain manager for WhimSafe's 32-byte master vault key.
/// Enforces `kSecAttrAccessibleWhenUnlockedThisDeviceOnly` to match Android StrongBox/TEE semantics.
public final class KeychainVault {
    public static let shared = KeychainVault()

    private let service = "com.whimsafe.app.vault"
    private let account = "whimsafe_master_key_v1"
    private let keyLengthBytes = 32

    private init() {}

    public func loadOrCreateMasterKey() throws -> Data {
        if let existing = try loadMasterKey() {
            return existing
        }
        var keyBytes = [UInt8](repeating: 0, count: keyLengthBytes)
        let rngStatus = SecRandomCopyBytes(kSecRandomDefault, keyLengthBytes, &keyBytes)
        guard rngStatus == errSecSuccess else {
            throw KeychainVaultError.unexpectedStatus(rngStatus)
        }
        let keyData = Data(keyBytes)
        // Zero temporary heap buffer after wrapping into Data
        for i in keyBytes.indices { keyBytes[i] = 0 }

        let addQuery: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecAttrAccessible as String: kSecAttrAccessibleWhenUnlockedThisDeviceOnly,
            kSecAttrSynchronizable as String: false,
            kSecValueData as String: keyData
        ]
        let status = SecItemAdd(addQuery as CFDictionary, nil)
        guard status == errSecSuccess else {
            throw KeychainVaultError.unexpectedStatus(status)
        }
        return keyData
    }

    private func loadMasterKey() throws -> Data? {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecAttrSynchronizable as String: false,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne
        ]
        var result: AnyObject?
        let status = SecItemCopyMatching(query as CFDictionary, &result)
        if status == errSecItemNotFound { return nil }
        guard status == errSecSuccess else {
            throw KeychainVaultError.unexpectedStatus(status)
        }
        guard let data = result as? Data, data.count == keyLengthBytes else {
            throw KeychainVaultError.invalidKeyData
        }
        return data
    }

    public func deleteMasterKey() throws {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
            kSecAttrSynchronizable as String: false
        ]
        let status = SecItemDelete(query as CFDictionary)
        guard status == errSecSuccess || status == errSecItemNotFound else {
            throw KeychainVaultError.unexpectedStatus(status)
        }
    }

    /// Marks local SQLCipher / vault files as excluded from iCloud and Finder/iTunes device backups.
    public func excludeFromBackup(url: URL) throws {
        var mutableUrl = url
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try mutableUrl.setResourceValues(values)
    }
}
