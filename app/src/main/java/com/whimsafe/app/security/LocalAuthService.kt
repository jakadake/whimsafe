// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.security

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.whimsafe.app.data.remote.AuthProvider
import com.whimsafe.app.data.remote.AuthResult
import com.whimsafe.app.data.remote.AuthSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Arrays
import java.util.Base64
import java.util.UUID
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

private val Context.authStore by preferencesDataStore(name = "whimsafe_auth_vault")

/** Strength tier emitted by [PasswordHasher.evaluateLive] for real-time password sweeps. */
enum class PasswordStrengthTier(val label: String, val fraction: Float) {
    EMPTY("Enter a vault password", 0f),
    WEAK("Weak — does not meet vault security policy", 0.25f),
    FAIR("Fair — add missing requirements", 0.55f),
    STRONG("Strong — meets all vault requirements", 0.85f),
    VAULT_GRADE("Vault-Grade — high entropy", 1.0f)
}

/** Live keystroke verification snapshot so invalid passwords are caught before submission. */
data class PasswordAuditReport(
    val minLength: Int,
    val meetsMinLength: Boolean,
    val hasUppercase: Boolean,
    val hasLowercase: Boolean,
    val hasDigit: Boolean,
    val hasSymbol: Boolean,
    val noWeakPattern: Boolean,
    val noUsernameOverlap: Boolean,
    val matchesConfirm: Boolean,
    val strengthTier: PasswordStrengthTier,
    val blockingReason: String?,
    val advisoryWarning: String? = null
) {
    /** Hard policy gate: weak patterns emit a non-blocking advisory warning rather than blocking user choice. */
    val isPolicyValid: Boolean
        get() = meetsMinLength && hasUppercase && hasLowercase && hasDigit && hasSymbol && noUsernameOverlap

    val isReadyToSubmit: Boolean
        get() = isPolicyValid && matchesConfirm
}

/** Pure JVM credential hashing & policy helper (unit-testable without Android Context). */
object PasswordHasher {
    const val PBKDF2_ITERATIONS = 210_000
    const val SALT_BYTES = 16
    const val HASH_BITS = 256
    const val MIN_PASSWORD_LENGTH = 12
    const val MAX_FAILED_ATTEMPTS = 5
    const val LOCKOUT_DURATION_MS = 60_000L

    private val weakExactOrPrefix = listOf(
        "password", "123456", "qwerty", "whimsafe", "admin", "letmein", "welcome", "abcdef"
    )
    private val repeatedCharRegex = Regex("(.)\\1{3,}")

    /**
     * Runs an immediate auto-verification sweep as the user types, checking complexity,
     * common weak patterns (non-blocking NIST advisory), username overlap, and confirmation match.
     */
    fun evaluateLive(
        password: CharArray,
        confirmPassword: CharArray? = null,
        usernameOrEmail: String = "",
        minLength: Int = MIN_PASSWORD_LENGTH
    ): PasswordAuditReport {
        val str = String(password)
        if (str.isEmpty()) {
            return PasswordAuditReport(
                minLength = minLength,
                meetsMinLength = false,
                hasUppercase = false,
                hasLowercase = false,
                hasDigit = false,
                hasSymbol = false,
                noWeakPattern = true,
                noUsernameOverlap = true,
                matchesConfirm = confirmPassword == null,
                strengthTier = PasswordStrengthTier.EMPTY,
                blockingReason = "Password must be at least $minLength characters."
            )
        }

        val notBlank = str.isNotBlank()
        val meetsLen = notBlank && password.size >= minLength
        val hasUpper = str.any { it.isUpperCase() }
        val hasLower = str.any { it.isLowerCase() }
        val hasDigit = str.any { it.isDigit() }
        val hasSymbol = str.any { !it.isLetterOrDigit() && !it.isWhitespace() }

        val lower = str.lowercase()
        val alphaOnly = lower.filter { it.isLetter() }
        val isWeakBase = weakExactOrPrefix.any { w ->
            lower.startsWith(w) || alphaOnly == w || lower.contains("123456") || lower.contains("qwerty")
        }
        val noWeak = notBlank && !isWeakBase && !repeatedCharRegex.containsMatchIn(lower)

        val userHandle = usernameOrEmail.trim().substringBefore('@').lowercase()
        val noUserOverlap = userHandle.length < 3 || !lower.contains(userHandle)

        val matchesConfirm = confirmPassword == null ||
            (password.isNotEmpty() && password.contentEquals(confirmPassword))

        val blocking = when {
            !notBlank -> "Password cannot be only whitespace."
            !meetsLen -> "Password must be at least $minLength characters."
            !hasUpper -> "Add at least one uppercase letter (A–Z)."
            !hasLower -> "Add at least one lowercase letter (a–z)."
            !hasDigit -> "Add at least one number (0–9)."
            !hasSymbol -> "Add at least one special symbol (e.g. ! @ # $ %)."
            !noUserOverlap -> "Password must not contain your username or email."
            !matchesConfirm -> "Passwords do not match."
            else -> null
        }

        val advisory = if (notBlank && !noWeak) {
            "Common word or repeated characters detected. NIST SP 800-63B recommends avoiding predictable patterns, but you may continue."
        } else null

        val passedHardCore = listOf(meetsLen, hasUpper, hasLower, hasDigit, hasSymbol, noUserOverlap).count { it }
        val tier = when {
            passedHardCore == 6 && !noWeak -> PasswordStrengthTier.FAIR
            passedHardCore == 6 && password.size >= minLength + 4 -> PasswordStrengthTier.VAULT_GRADE
            passedHardCore == 6 -> PasswordStrengthTier.STRONG
            passedHardCore >= 4 -> PasswordStrengthTier.FAIR
            else -> PasswordStrengthTier.WEAK
        }

        return PasswordAuditReport(
            minLength = minLength,
            meetsMinLength = meetsLen,
            hasUppercase = hasUpper,
            hasLowercase = hasLower,
            hasDigit = hasDigit,
            hasSymbol = hasSymbol,
            noWeakPattern = noWeak,
            noUsernameOverlap = noUserOverlap,
            matchesConfirm = matchesConfirm,
            strengthTier = tier,
            blockingReason = blocking,
            advisoryWarning = advisory
        )
    }

    fun validatePasswordPolicy(password: CharArray): String? = evaluateLive(password).blockingReason

    fun generateSalt(): ByteArray = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }

    fun hashPassword(password: CharArray, salt: ByteArray, iterations: Int = PBKDF2_ITERATIONS): ByteArray {
        val spec = PBEKeySpec(password, salt, iterations, HASH_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun verifyPassword(password: CharArray, salt: ByteArray, expectedHash: ByteArray, iterations: Int = PBKDF2_ITERATIONS): Boolean {
        val actual = hashPassword(password, salt, iterations)
        return try {
            MessageDigest.isEqual(actual, expectedHash)
        } finally {
            Arrays.fill(actual, 0.toByte())
        }
    }
}

/**
 * Local encrypted authentication provider running all 210k PBKDF2 hashing and Tink AEAD I/O
 * strictly off `Dispatchers.Main` to guarantee zero UI freezes or ANRs.
 */
class LocalAuthService(context: Context) : AuthProvider {

    private val appContext = context.applicationContext
    private val cipher = EncryptedPrefsCipher(appContext)
    override val isRemoteBacked: Boolean = false

    private object Keys {
        val USER_ID = stringPreferencesKey("auth_user_id")
        val USERNAME_ENC = stringPreferencesKey("auth_username_enc")
        val SALT_B64 = stringPreferencesKey("auth_salt_b64")
        val HASH_ENC = stringPreferencesKey("auth_hash_enc")
        val FAILED_ATTEMPTS = intPreferencesKey("auth_failed_attempts")
        val LOCKOUT_UNTIL_MS = longPreferencesKey("auth_lockout_until_ms")
    }

    override suspend fun hasRegisteredAccount(): Boolean = withContext(Dispatchers.IO) {
        val prefs = appContext.authStore.data.first()
        !prefs[Keys.HASH_ENC].isNullOrBlank() && !prefs[Keys.USERNAME_ENC].isNullOrBlank()
    }

    override suspend fun register(username: String, passwordChars: CharArray): AuthResult = withContext(Dispatchers.Default) {
        try {
            val normalizedUser = username.trim().lowercase()
            if (normalizedUser.length < 3) {
                return@withContext AuthResult.Error("Username or email must be at least 3 characters.")
            }
            PasswordHasher.validatePasswordPolicy(passwordChars)?.let { return@withContext AuthResult.Error(it) }

            val salt = PasswordHasher.generateSalt()
            val hash = PasswordHasher.hashPassword(passwordChars, salt)
            val userId = "local_${UUID.randomUUID()}"

            val saltB64 = Base64.getEncoder().encodeToString(salt)
            val hashB64 = Base64.getEncoder().encodeToString(hash)
            Arrays.fill(hash, 0.toByte())

            withContext(Dispatchers.IO) {
                appContext.authStore.edit { prefs ->
                    prefs[Keys.USER_ID] = userId
                    prefs[Keys.USERNAME_ENC] = cipher.encryptString(normalizedUser)
                    prefs[Keys.SALT_B64] = saltB64
                    prefs[Keys.HASH_ENC] = cipher.encryptString(hashB64)
                    prefs[Keys.FAILED_ATTEMPTS] = 0
                    prefs[Keys.LOCKOUT_UNTIL_MS] = 0L
                }
            }

            AuthResult.Success(AuthSession(userId = userId, username = normalizedUser, isOfflineLocal = true))
        } finally {
            Arrays.fill(passwordChars, '\u0000')
        }
    }

    override suspend fun login(username: String, passwordChars: CharArray): AuthResult = withContext(Dispatchers.Default) {
        try {
            val prefs = withContext(Dispatchers.IO) { appContext.authStore.data.first() }
            val now = System.currentTimeMillis()
            val lockoutUntil = prefs[Keys.LOCKOUT_UNTIL_MS] ?: 0L
            if (lockoutUntil > now) {
                return@withContext AuthResult.LockedOut(((lockoutUntil - now) / 1000L).coerceAtLeast(1L))
            }

            val storedUser = prefs[Keys.USERNAME_ENC]?.let { cipher.decryptString(it) }
            val saltB64 = prefs[Keys.SALT_B64]
            val storedHashB64 = prefs[Keys.HASH_ENC]?.let { cipher.decryptString(it) }
            val userId = prefs[Keys.USER_ID] ?: "local_user"

            if (storedUser == null || saltB64 == null || storedHashB64 == null) {
                return@withContext AuthResult.Error("No local account found. Complete initial setup first.")
            }

            val salt = Base64.getDecoder().decode(saltB64)
            val expectedHash = Base64.getDecoder().decode(storedHashB64)
            val userMatches = storedUser.equals(username.trim(), ignoreCase = true)
            val passMatches = PasswordHasher.verifyPassword(passwordChars, salt, expectedHash)
            Arrays.fill(expectedHash, 0.toByte())

            if (userMatches && passMatches) {
                withContext(Dispatchers.IO) {
                    appContext.authStore.edit {
                        it[Keys.FAILED_ATTEMPTS] = 0
                        it[Keys.LOCKOUT_UNTIL_MS] = 0L
                    }
                }
                AuthResult.Success(AuthSession(userId = userId, username = storedUser, isOfflineLocal = true))
            } else {
                val attempts = (prefs[Keys.FAILED_ATTEMPTS] ?: 0) + 1
                val locked = attempts >= PasswordHasher.MAX_FAILED_ATTEMPTS
                withContext(Dispatchers.IO) {
                    appContext.authStore.edit {
                        it[Keys.FAILED_ATTEMPTS] = if (locked) 0 else attempts
                        if (locked) it[Keys.LOCKOUT_UNTIL_MS] = now + PasswordHasher.LOCKOUT_DURATION_MS
                    }
                }
                if (locked) {
                    AuthResult.LockedOut(PasswordHasher.LOCKOUT_DURATION_MS / 1000L)
                } else {
                    AuthResult.InvalidCredentials(PasswordHasher.MAX_FAILED_ATTEMPTS - attempts)
                }
            }
        } finally {
            Arrays.fill(passwordChars, '\u0000')
        }
    }

    override suspend fun logout() = Unit
}
