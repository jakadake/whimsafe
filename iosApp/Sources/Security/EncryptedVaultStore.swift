// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

import CryptoKit
import Foundation
import WhimSafeCore

/// Local AES-256-GCM encrypted snapshot persistence backed by Apple Keychain device-only keys.
/// Excluded from iCloud and Finder/iTunes backups (`isExcludedFromBackup = true`).
public final class EncryptedVaultStore {
    public static let shared = EncryptedVaultStore()

    private let directoryName = "WhimSafe"
    private let fileName = "whimsafe_vault.enc"

    private init() {}

    private func vaultFileURL() throws -> URL {
        let appSupport = try FileManager.default.url(
            for: .applicationSupportDirectory,
            in: .userDomainMask,
            appropriateFor: nil,
            create: true
        )
        let dir = appSupport.appendingPathComponent(directoryName, isDirectory: true)
        if !FileManager.default.fileExists(atPath: dir.path) {
            try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            try KeychainVault.shared.excludeFromBackup(url: dir)
        }
        return dir.appendingPathComponent(fileName)
    }

    public func save(snapshot: SharedVaultSnapshot) throws {
        let keyData = try KeychainVault.shared.loadOrCreateMasterKey()
        let symKey = SymmetricKey(data: keyData)
        let json = VaultSnapshotCodec.shared.encode(snapshot: snapshot)
        var plaintext = Data(json.utf8)
        let sealed = try AES.GCM.seal(plaintext, using: symKey)
        plaintext.resetBytes(in: 0..<plaintext.count)

        guard let combined = sealed.combined else {
            throw NSError(
                domain: "com.whimsafe.app.vault",
                code: -1,
                userInfo: [NSLocalizedDescriptionKey: "Failed to serialize encrypted vault payload."]
            )
        }
        let url = try vaultFileURL()
        try combined.write(to: url, options: [.atomic, .completeFileProtection])
        try KeychainVault.shared.excludeFromBackup(url: url)
    }

    public func load() throws -> SharedVaultSnapshot? {
        let url = try vaultFileURL()
        guard FileManager.default.fileExists(atPath: url.path) else {
            return nil
        }
        let combined = try Data(contentsOf: url)
        let keyData = try KeychainVault.shared.loadOrCreateMasterKey()
        let symKey = SymmetricKey(data: keyData)
        let box = try AES.GCM.SealedBox(combined: combined)
        var opened = try AES.GCM.open(box, using: symKey)
        guard let json = String(data: opened, encoding: .utf8) else {
            opened.resetBytes(in: 0..<opened.count)
            throw NSError(
                domain: "com.whimsafe.app.vault",
                code: -2,
                userInfo: [NSLocalizedDescriptionKey: "Decrypted vault payload is not valid UTF-8."]
            )
        }
        opened.resetBytes(in: 0..<opened.count)
        return VaultSnapshotCodec.shared.decode(json: json)
    }

    public func wipe() throws {
        let url = try vaultFileURL()
        if FileManager.default.fileExists(atPath: url.path) {
            try FileManager.default.removeItem(at: url)
        }
    }
}
