// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared

/**
 * Shared contract metadata exported to both Android (`:app`) and iOS (`WhimSafeCore.xcframework`).
 *
 * Invariant: Wire format constants must remain bit-for-bit identical across Android and iOS so
 * encrypted `.whimsafe` vault backups round-trip and merge seamlessly between platforms.
 */
object WhimSafeSharedInfo {
    const val CORE_VERSION: String = "3.0.0-ios0"
    const val VAULT_CONTAINER_MAGIC: String = "WHMSF01"
    const val VAULT_CONTAINER_FORMAT_VERSION: Byte = 1
    const val VAULT_PBKDF2_ITERATIONS: Int = 210_000
    const val VAULT_MIN_PASSPHRASE_LENGTH: Int = 12
    const val VAULT_MAX_BACKUP_BYTES: Int = 25_000_000
    const val VAULT_MAX_DECOMPRESSED_BYTES: Int = 50_000_000
    const val DB_SCHEMA_PARITY_VERSION: Int = 5
}
