// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.security

import com.whimsafe.shared.security.DataAnonymizer as SharedDataAnonymizer

/**
 * Local PII Redaction & Pseudonymization Engine.
 *
 * Delegates directly to `:shared` [SharedDataAnonymizer] so Android and iOS share a single
 * source of truth for PII redaction and whole-word institution pseudonymization.
 */
object DataAnonymizer {

    fun redactPii(input: String): String = SharedDataAnonymizer.redactPii(input)

    fun anonymizeForAiPrompt(
        prompt: String,
        sensitiveEntityNames: List<String> = emptyList()
    ): String = SharedDataAnonymizer.anonymizeForAiPrompt(prompt, sensitiveEntityNames)
}
