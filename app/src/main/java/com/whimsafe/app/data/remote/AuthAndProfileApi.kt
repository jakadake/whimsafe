// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.data.remote

/**
 * Client/server-ready contracts for authentication and profile sync.
 * Alpha uses LocalAuthService + SQLCipher Room; swap in a Retrofit/gRPC implementation
 * of RemoteAuthProvider and RemoteProfileSyncApi when moving to a hosted backend.
 */
data class AuthSession(
    val userId: String,
    val username: String,
    val isOfflineLocal: Boolean = true,
    val accessToken: String? = null
)

sealed class AuthResult {
    data class Success(val session: AuthSession) : AuthResult()
    data class InvalidCredentials(val remainingAttempts: Int) : AuthResult()
    data class LockedOut(val retryAfterSeconds: Long) : AuthResult()
    data class Error(val message: String) : AuthResult()
}

interface AuthProvider {
    val isRemoteBacked: Boolean
    suspend fun hasRegisteredAccount(): Boolean
    suspend fun register(username: String, passwordChars: CharArray): AuthResult
    suspend fun login(username: String, passwordChars: CharArray): AuthResult
    suspend fun logout()
}

interface RemoteProfileSyncApi {
    suspend fun pushEncryptedProfileSnapshot(userId: String, ciphertextBase64: String): Result<Unit>
    suspend fun pullEncryptedProfileSnapshot(userId: String): Result<String?>
}

/**
 * Placeholder server client for future client/server deployment.
 */
class RemoteAuthProviderStub(private val baseUrl: String? = null) : AuthProvider {
    override val isRemoteBacked: Boolean = true
    override suspend fun hasRegisteredAccount(): Boolean = !baseUrl.isNullOrBlank()
    override suspend fun register(username: String, passwordChars: CharArray): AuthResult =
        AuthResult.Error("Server authentication is a planned feature; using local encrypted vault.")
    override suspend fun login(username: String, passwordChars: CharArray): AuthResult =
        AuthResult.Error("Server authentication is not configured yet.")
    override suspend fun logout() = Unit
}

/**
 * Zero-Data Auth & Vault-Checksum Server Contract (Phase 2 #21).
 *
 * Architectural invariant:
 * The future server stores ONLY user authentication credentials and the cryptographic
 * [com.whimsafe.app.security.VaultChecksumProof] digest — NEVER financial balances, transactions,
 * or user PII. Compromising the server exposes zero financial records.
 */
interface ZeroDataAuthChecksumApi {
    suspend fun registerVaultChecksum(
        session: AuthSession,
        proof: com.whimsafe.app.security.VaultChecksumProof
    ): Result<Unit>

    suspend fun verifyVaultChecksum(
        session: AuthSession,
        localProof: com.whimsafe.app.security.VaultChecksumProof
    ): Result<com.whimsafe.app.security.ChecksumVerificationStatus>
}

/**
 * Offline-first alpha stub preserving WhimSafe's zero-`INTERNET` permission guarantee.
 */
class ZeroDataAuthChecksumStub : ZeroDataAuthChecksumApi {
    override suspend fun registerVaultChecksum(
        session: AuthSession,
        proof: com.whimsafe.app.security.VaultChecksumProof
    ): Result<Unit> = Result.success(Unit)

    override suspend fun verifyVaultChecksum(
        session: AuthSession,
        localProof: com.whimsafe.app.security.VaultChecksumProof
    ): Result<com.whimsafe.app.security.ChecksumVerificationStatus> =
        Result.success(com.whimsafe.app.security.ChecksumVerificationStatus.OFFLINE_LOCAL_ONLY)
}
