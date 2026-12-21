package com.balgram.stt

import com.balgram.utils.BalgramStrings
import org.json.JSONObject
import org.telegram.messenger.FileLog
import org.telegram.messenger.R
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Groq Whisper API implementation of [BalgramSttProvider].
 * Sends multipart/form-data requests to https://api.groq.com/openai/v1/audio/transcriptions.
 */
class GroqWhisperSttProvider : BalgramSttProvider {

    companion object {
        const val ENDPOINT = "https://api.groq.com/openai/v1/audio/transcriptions"
        const val DEFAULT_MODEL = "whisper-large-v3-turbo"
        private const val MAX_FILE_BYTES = 25L * 1024L * 1024L // Groq free tier limit: 25 MB
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 45_000
    }

    override val id: String = BalgramSttConfig.PROVIDER_GROQ_WHISPER
    override val requiresApiKey: Boolean = true

    override fun displayName(): String = BalgramStrings.get(R.string.BalgramSttProviderGroq)

    override fun transcribe(audioFile: File, languageCode: String?): BalgramSttResult {
        val apiKey = BalgramSttConfig.groqApiKey.trim()
        if (apiKey.isEmpty()) {
            return BalgramSttResult.Error(ErrorType.MISSING_API_KEY)
        }
        if (!audioFile.exists() || audioFile.length() <= 0L) {
            return BalgramSttResult.Error(ErrorType.FILE_NOT_FOUND)
        }
        if (audioFile.length() > MAX_FILE_BYTES) {
            return BalgramSttResult.Error(ErrorType.FILE_TOO_LARGE)
        }

        val boundary = "----balGramStt${System.currentTimeMillis()}"
        val lineEnd = "\r\n"
        val twoHyphens = "--"

        val lowerName = audioFile.name.lowercase(Locale.ROOT)
        val (uploadName, mimeType) = when {
            lowerName.endsWith(".ogg") || lowerName.endsWith(".oga") -> audioFile.name to "audio/ogg"
            lowerName.endsWith(".opus") -> audioFile.name to "audio/ogg"
            lowerName.endsWith(".mp4") -> audioFile.name to "video/mp4"
            lowerName.endsWith(".m4a") -> audioFile.name to "audio/mp4"
            lowerName.endsWith(".mp3") -> audioFile.name to "audio/mpeg"
            lowerName.endsWith(".wav") -> audioFile.name to "audio/wav"
            lowerName.endsWith(".webm") -> audioFile.name to "audio/webm"
            else -> "voice.ogg" to "audio/ogg"
        }

        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doInput = true
                doOutput = true
                useCaches = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Authorization", "Bearer $apiKey")
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                setChunkedStreamingMode(8192)
            }

            DataOutputStream(BufferedOutputStream(conn.outputStream)).use { out ->
                // model field
                writeFormField(out, boundary, "model", DEFAULT_MODEL, twoHyphens, lineEnd)
                // response_format field
                writeFormField(out, boundary, "response_format", "json", twoHyphens, lineEnd)
                // optional language field
                if (!languageCode.isNullOrBlank() && languageCode != BalgramSttConfig.LANG_AUTO) {
                    writeFormField(out, boundary, "language", languageCode, twoHyphens, lineEnd)
                }

                // file part
                out.writeBytes("$twoHyphens$boundary$lineEnd")
                out.writeBytes(
                    "Content-Disposition: form-data; name=\"file\"; filename=\"$uploadName\"$lineEnd"
                )
                out.writeBytes("Content-Type: $mimeType$lineEnd")
                out.writeBytes(lineEnd)

                BufferedInputStream(FileInputStream(audioFile)).use { input ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                    }
                }
                out.writeBytes(lineEnd)
                out.writeBytes("$twoHyphens$boundary$twoHyphens$lineEnd")
                out.flush()
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""

            if (code in 200..299) {
                val text = parseTranscript(body)
                if (text.isEmpty()) {
                    BalgramSttResult.Error(ErrorType.EMPTY_RESULT)
                } else {
                    BalgramSttResult.Success(text)
                }
            } else {
                val detail = parseApiError(body) ?: "HTTP $code"
                val type = when (code) {
                    401, 403 -> ErrorType.INVALID_API_KEY
                    413 -> ErrorType.FILE_TOO_LARGE
                    429 -> ErrorType.RATE_LIMITED
                    else -> ErrorType.SERVER_ERROR
                }
                BalgramSttResult.Error(type, detail)
            }
        } catch (e: Throwable) {
            FileLog.e("GroqWhisperSttProvider request failed", e)
            BalgramSttResult.Error(ErrorType.NETWORK_ERROR, e.localizedMessage ?: e.javaClass.simpleName)
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }

    private fun writeFormField(
        out: DataOutputStream,
        boundary: String,
        name: String,
        value: String,
        twoHyphens: String,
        lineEnd: String,
    ) {
        out.writeBytes("$twoHyphens$boundary$lineEnd")
        out.writeBytes("Content-Disposition: form-data; name=\"$name\"$lineEnd")
        out.writeBytes("Content-Type: text/plain; charset=UTF-8$lineEnd")
        out.writeBytes(lineEnd)
        out.write(value.toByteArray(Charsets.UTF_8))
        out.writeBytes(lineEnd)
    }

    private fun parseTranscript(body: String): String {
        if (body.isBlank()) return ""
        return try {
            val json = JSONObject(body)
            json.optString("text", "").trim()
        } catch (_: Throwable) {
            body.trim()
        }
    }

    private fun parseApiError(body: String): String? {
        if (body.isBlank()) return null
        return try {
            val json = JSONObject(body)
            val err = json.optJSONObject("error")
            err?.optString("message")?.takeIf { it.isNotBlank() }
                ?: json.optString("message").takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
    }
}
