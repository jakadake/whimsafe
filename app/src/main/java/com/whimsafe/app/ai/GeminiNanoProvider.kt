// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ai

import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel

/**
 * Tier-1 Local AI Provider: On-device Gemini Nano via Android AICore & ML Kit GenAI Prompt API.
 * Runs hardware-accelerated on supported devices (e.g., Pixel 9/10/11, Galaxy S25/S26) with
 * zero API keys and zero cloud data transfer.
 */
class GeminiNanoProvider {

    private val model: GenerativeModel by lazy { Generation.getClient() }

    suspend fun isAvailable(): Boolean {
        return try {
            val status = model.checkStatus()
            status == FeatureStatus.AVAILABLE
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun generate(prompt: String): Result<String> {
        return try {
            val status = model.checkStatus()
            if (status != FeatureStatus.AVAILABLE) {
                return Result.failure(IllegalStateException("Gemini Nano not available on this device (status=$status)."))
            }
            val response = model.generateContent(prompt)
            val text = response.candidates.firstOrNull()?.text?.trim()
            if (text.isNullOrBlank()) {
                Result.failure(IllegalStateException("Empty response from Gemini Nano."))
            } else {
                Result.success(text)
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
