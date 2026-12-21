package com.balgram.stt

import java.io.File

/**
 * Result of a speech-to-text transcription request.
 */
sealed class BalgramSttResult {
    data class Success(val text: String) : BalgramSttResult()
    data class Error(val errorType: ErrorType, val detail: String? = null) : BalgramSttResult()
}

enum class ErrorType {
    MISSING_API_KEY,
    INVALID_API_KEY,
    RATE_LIMITED,
    FILE_TOO_LARGE,
    FILE_NOT_FOUND,
    NETWORK_ERROR,
    SERVER_ERROR,
    EMPTY_RESULT,
}

/**
 * Clean abstraction for voice/video message transcription providers.
 * Future offline NDK/Whisper models implement this interface and register in BalgramSttManager.
 */
interface BalgramSttProvider {
    val id: String
    val requiresApiKey: Boolean

    fun displayName(): String

    /**
     * Performs synchronous transcription of [audioFile] using optional ISO-639-1 [languageCode]
     * (null or "auto" for automatic detection). Always called on a background thread.
     */
    fun transcribe(audioFile: File, languageCode: String?): BalgramSttResult
}
