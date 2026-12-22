// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ai

import android.content.Context
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class MediaPipeLlmProvider(private val context: Context) {

    @Volatile private var cachedInference: LlmInference? = null
    @Volatile private var cachedModelPath: String? = null

    private val trustedModelsDir: File
        get() = File(context.filesDir, "models").apply { mkdirs() }

    /**
     * Restricts model loading strictly to app-private filesDir/models/ (.task weights only)
     * to prevent local tampering via world-writable directories or path traversal.
     */
    fun resolveTrustedModelFile(relativeOrFileName: String): File? {
        if (relativeOrFileName.isBlank()) return null
        val fileName = File(relativeOrFileName).name
        if (!fileName.endsWith(".task", ignoreCase = true) || fileName.contains("..")) return null
        val candidate = File(trustedModelsDir, fileName)
        val trustedPrefix = trustedModelsDir.canonicalPath + File.separator
        if (!candidate.canonicalPath.startsWith(trustedPrefix)) return null
        return candidate
    }

    fun isModelFilePresent(modelName: String): Boolean {
        val file = resolveTrustedModelFile(modelName) ?: return false
        val spec = LocalModelCatalog.findByFileName(file.name)
        val check = ModelIntegrityVerifier.verifyFile(
            file = file,
            expectedSha256Hex = spec?.expectedSha256Hex,
            minSizeBytes = spec?.minSizeBytes ?: 1_000_000L
        )
        return check.isLoadable
    }

    suspend fun generate(modelName: String, prompt: String): Result<String> = withContext(Dispatchers.Default) {
        val file = resolveTrustedModelFile(modelName)
            ?: return@withContext Result.failure(SecurityException("Rejected untrusted model path: $modelName"))
        val spec = LocalModelCatalog.findByFileName(file.name)
        val verification = ModelIntegrityVerifier.verifyFile(
            file = file,
            expectedSha256Hex = spec?.expectedSha256Hex,
            minSizeBytes = spec?.minSizeBytes ?: 1_000_000L
        )
        if (!verification.isLoadable) {
            return@withContext Result.failure(SecurityException("Model integrity check failed: ${verification.detail}"))
        }
        try {
            val llm = getOrCreateInference(file.canonicalPath)
            val text = llm.generateResponse(prompt)?.trim()
            if (text.isNullOrBlank()) {
                Result.failure(IllegalStateException("Empty response from MediaPipe LLM."))
            } else {
                Result.success(text)
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    @Synchronized
    private fun getOrCreateInference(canonicalPath: String): LlmInference {
        if (cachedInference != null && cachedModelPath == canonicalPath) {
            return cachedInference!!
        }
        cachedInference?.close()
        val options = LlmInference.LlmInferenceOptions.builder()
            .setModelPath(canonicalPath)
            .setMaxTokens(512)
            .build()
        return LlmInference.createFromOptions(context, options).also {
            cachedInference = it
            cachedModelPath = canonicalPath
        }
    }

    fun close() {
        cachedInference?.close()
        cachedInference = null
        cachedModelPath = null
    }
}
