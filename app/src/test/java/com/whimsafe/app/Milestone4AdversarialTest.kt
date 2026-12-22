// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app

import com.whimsafe.app.data.backup.VaultSnapshot
import com.whimsafe.app.data.backup.VaultSnapshotCodec
import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.AccountType
import com.whimsafe.app.security.ChecksumVerificationStatus
import com.whimsafe.app.security.VaultBackupCrypto
import com.whimsafe.app.security.VaultChecksumService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Milestone 4 — Round 3 (Adversarial Checks) JUnit 4 suite verifying:
 * - Short or blank passphrases rejected before encryption
 * - Wrong passphrase fails AES-GCM authentication with `SecurityException`
 * - 1-byte ciphertext flip AND 1-byte header tamper (AAD binding) fail with `SecurityException`
 * - Unsupported future schema version in JSON rejected cleanly
 * - 1-cent unauthorized balance tamper flips `VaultChecksumService` SHA-256 and triggers `DRIFT_DETECTED`
 */
class Milestone4AdversarialTest {

    private fun smallSnapshot(): VaultSnapshot = VaultSnapshot(
        accounts = listOf(AccountEntity(1L, "Checking", "Bank", AccountType.CHECKING, 125_000L))
    )

    @Test
    fun shortAndBlankPassphrases_areRejected() {
        assertNotNull(VaultBackupCrypto.validatePassphrase("short123".toCharArray()))
        assertNotNull(VaultBackupCrypto.validatePassphrase("            ".toCharArray()))
        try {
            VaultBackupCrypto.encryptSnapshot(smallSnapshot(), "too-short".toCharArray())
            fail("Expected IllegalArgumentException for short passphrase")
        } catch (_: IllegalArgumentException) {
            // Expected
        }
    }

    @Test
    fun wrongPassphrase_failsWithSecurityException() {
        val container = VaultBackupCrypto.encryptSnapshot(smallSnapshot(), "Correct-Passphrase-999!".toCharArray())
        try {
            VaultBackupCrypto.decryptSnapshot(container, "Wrong-Passphrase-999!!".toCharArray())
            fail("Expected SecurityException on wrong passphrase")
        } catch (_: SecurityException) {
            // Expected
        }
    }

    @Test
    fun oneByteCiphertextTamperAndHeaderTamper_failGcmVerification() {
        val pass = "Integrity-Guard-Passphrase-2026!".toCharArray()
        val container = VaultBackupCrypto.encryptSnapshot(smallSnapshot(), pass)

        // 1. Flip last byte of GCM ciphertext/tag
        val tamperedCipher = container.copyOf()
        tamperedCipher[tamperedCipher.lastIndex] = (tamperedCipher[tamperedCipher.lastIndex].toInt() xor 0x01).toByte()
        try {
            VaultBackupCrypto.decryptSnapshot(tamperedCipher, pass)
            fail("Expected SecurityException on 1-byte ciphertext tamper")
        } catch (_: SecurityException) {
            // Expected
        }

        // 2. Flip 1 byte in PBKDF2 salt header (bound as AAD)
        val tamperedSalt = container.copyOf()
        tamperedSalt[10] = (tamperedSalt[10].toInt() xor 0xFF).toByte()
        try {
            VaultBackupCrypto.decryptSnapshot(tamperedSalt, pass)
            fail("Expected SecurityException on header/salt tamper")
        } catch (_: SecurityException) {
            // Expected
        }

        // 3. Corrupt magic header
        val badMagic = container.copyOf()
        badMagic[0] = 'X'.code.toByte()
        try {
            VaultBackupCrypto.decryptSnapshot(badMagic, pass)
            fail("Expected SecurityException on invalid magic header")
        } catch (_: SecurityException) {
            // Expected
        }
    }

    @Test
    fun futureUnsupportedSchemaVersion_isRejectedByCodec() {
        val futureJson = """{"schemaVersion":99,"exportedAtEpochMs":1,"settingsEncoded":"v2|0|14|20000|1|0|MANUAL||1|0","accounts":[],"transactions":[],"budgets":[],"bills":[],"debts":[],"savingsGoals":[],"coolOffItems":[],"merchantRules":[],"impulseDecisions":[]}"""
        try {
            VaultSnapshotCodec.decode(futureJson)
            fail("Expected IllegalArgumentException for unsupported future schemaVersion")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message.orEmpty().contains("Unsupported"))
        }
    }

    @Test
    fun oneCentTamper_flipsVaultChecksumAndTriggersDriftDetected() {
        val original = smallSnapshot()
        val tampered = original.copy(
            accounts = listOf(original.accounts.first().copy(balanceCents = 125_001L))
        )
        val proofOriginal = VaultChecksumService.computeCanonicalProof(original)
        val proofTampered = VaultChecksumService.computeCanonicalProof(tampered)

        assertNotEquals(proofOriginal.vaultSha256Hex, proofTampered.vaultSha256Hex)
        assertEquals(
            ChecksumVerificationStatus.DRIFT_DETECTED,
            VaultChecksumService.compareProofs(proofTampered, proofOriginal)
        )
    }
}
