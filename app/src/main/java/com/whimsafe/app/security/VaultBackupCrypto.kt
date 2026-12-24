// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.security

import com.whimsafe.app.data.backup.VaultSnapshot
import com.whimsafe.app.data.backup.VaultSnapshotCodec.toEntity
import com.whimsafe.app.data.backup.VaultSnapshotCodec.toShared
import com.whimsafe.shared.security.VaultBackupCrypto as SharedVaultBackupCrypto
import com.whimsafe.shared.security.VaultSecurityException

/**
 * Android adapter delegating `.whimsafe` (`WHMSF01`) container encryption/decryption to `:shared`,
 * preserving `java.lang.SecurityException` semantics for existing callers and tests.
 */
object VaultBackupCrypto {

    const val PBKDF2_ITERATIONS = SharedVaultBackupCrypto.PBKDF2_ITERATIONS
    const val MIN_PASSPHRASE_LENGTH = SharedVaultBackupCrypto.MIN_PASSPHRASE_LENGTH
    const val MAX_BACKUP_BYTES = SharedVaultBackupCrypto.MAX_BACKUP_BYTES

    fun validatePassphrase(passphrase: CharArray): String? =
        SharedVaultBackupCrypto.validatePassphrase(passphrase)

    fun encryptSnapshot(snapshot: VaultSnapshot, passphrase: CharArray): ByteArray =
        SharedVaultBackupCrypto.encryptSnapshot(snapshot.toShared(), passphrase)

    fun decryptSnapshot(containerBytes: ByteArray, passphrase: CharArray): VaultSnapshot = try {
        SharedVaultBackupCrypto.decryptSnapshot(containerBytes, passphrase).toEntity()
    } catch (e: VaultSecurityException) {
        throw SecurityException(e.message, e)
    }
}
