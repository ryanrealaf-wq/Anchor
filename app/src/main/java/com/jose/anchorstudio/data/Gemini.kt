package com.jose.anchorstudio.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.jose.anchorstudio.domain.Json
import com.jose.anchorstudio.domain.asList
import com.jose.anchorstudio.domain.asMap
import com.jose.anchorstudio.domain.asString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Settings storage. The Gemini API key is AES-GCM encrypted with an
 *  Android Keystore key; only ciphertext touches SharedPreferences. */
class SecureSettings(context: Context) {
    private val prefs = context.getSharedPreferences("anchor_settings", Context.MODE_PRIVATE)

    var model: String
        get() = prefs.getString("model", "gemini-3.5-flash-lite") ?: "gemini-3.5-flash-lite"
        set(value) = prefs.edit().putString("model", value.trim()).apply()

    fun hasApiKey(): Boolean = prefs.contains("api_key_enc")

    fun setApiKey(key: String) {
        if (key.isBlank()) {
            prefs.edit().remove("api_key_enc").remove("api_key_iv").apply()
            return
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, keystoreKey())
        val encrypted = cipher.doFinal(key.trim().toByteArray(Charsets.UTF_8))
        prefs.edit()
            .putString("api_key_enc", Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .putString("api_key_iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .apply()
    }

    fun apiKey(): String? {
        val enc = prefs.getString("api_key_enc", null) ?: return null
        val iv = prefs.getString("api_key_iv", null) ?: return null
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE, keystoreKey(),
                GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP))
            )
            String(cipher.doFinal(Base64.decode(enc, Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }

    private fun keystoreKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry("anchor_studio_key", null) as? KeyStore.SecretKeyEntry)?.let {
            return it.secretKey
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                "anchor_studio_key",
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }
}

/** Real Gemini API client (generateContent). Structured-JSON mode for audit jobs. */
class GeminiClient(private val settings: SecureSettings) {

    sealed class Result {
        data class Ok(val text: String) : Result()
        data class Error(val message: String) : Result()
        object NoKey : Result()
    }

    suspend fun generate(system: String, prompt: String, jsonMode: Boolean = false): Result {
        val key = settings.apiKey() ?: return Result.NoKey
        return withContext(Dispatchers.IO) {
            try {
                val url = URL(
                    "https://generativelanguage.googleapis.com/v1beta/models/" +
                        "${settings.model}:generateContent"
                )
                val body = mapOf(
                    "systemInstruction" to mapOf("parts" to listOf(mapOf("text" to system))),
                    "contents" to listOf(
                        mapOf("role" to "user", "parts" to listOf(mapOf("text" to prompt)))
                    ),
                    "generationConfig" to if (jsonMode)
                        mapOf("temperature" to 0.2, "responseMimeType" to "application/json")
                    else mapOf("temperature" to 0.4)
                )
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 30000
                    readTimeout = 120000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("x-goog-api-key", key)
                }
                conn.outputStream.use { it.write(Json.stringify(body).toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val responseText = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.readText() ?: ""
                if (code !in 200..299) {
                    return@withContext Result.Error("Gemini HTTP $code: ${responseText.take(300)}")
                }
                val root = Json.parseObject(responseText)
                val candidate = root["candidates"].asList().firstOrNull().asMap()
                val parts = candidate["content"].asMap()["parts"].asList()
                val text = parts.joinToString("") { it.asMap()["text"].asString() }
                if (text.isBlank()) Result.Error("Gemini returned an empty response")
                else Result.Ok(text)
            } catch (e: Exception) {
                Result.Error("Gemini request failed: ${e.message}")
            }
        }
    }

    data class GroundedResult(
        val result: Result,
        val sources: List<Pair<String, String>>,
        val searchQueries: List<String> = emptyList()
    )

    /** Targeted deep research: Gemini with Google Search grounding.
     *  Returns the brief plus the actual web sources and search queries it grounded on. */
    suspend fun generateGrounded(
        system: String,
        prompt: String,
        temperature: Double = 0.3,
        maxOutputTokens: Int = 8192
    ): Pair<Result, List<Pair<String, String>>> {
        val rich = generateGroundedRich(system, prompt, temperature, maxOutputTokens)
        return rich.result to rich.sources
    }

    suspend fun generateGroundedRich(
        system: String,
        prompt: String,
        temperature: Double = 0.3,
        maxOutputTokens: Int = 8192
    ): GroundedResult {
        val key = settings.apiKey() ?: return GroundedResult(Result.NoKey, emptyList())
        return withContext(Dispatchers.IO) {
            try {
                val url = URL(
                    "https://generativelanguage.googleapis.com/v1beta/models/" +
                        "${settings.model}:generateContent"
                )
                val body = mapOf(
                    "systemInstruction" to mapOf("parts" to listOf(mapOf("text" to system))),
                    "contents" to listOf(
                        mapOf("role" to "user", "parts" to listOf(mapOf("text" to prompt)))
                    ),
                    "tools" to listOf(mapOf("google_search" to emptyMap<String, Any>())),
                    "generationConfig" to mapOf(
                        "temperature" to temperature,
                        "maxOutputTokens" to maxOutputTokens
                    )
                )
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 30000
                    readTimeout = 240000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("x-goog-api-key", key)
                }
                conn.outputStream.use { it.write(Json.stringify(body).toByteArray(Charsets.UTF_8)) }
                val code = conn.responseCode
                val responseText = (if (code in 200..299) conn.inputStream else conn.errorStream)
                    ?.bufferedReader()?.readText() ?: ""
                if (code !in 200..299) {
                    return@withContext GroundedResult(
                        Result.Error("Gemini HTTP $code: ${responseText.take(300)}"),
                        emptyList()
                    )
                }
                val root = Json.parseObject(responseText)
                val candidate = root["candidates"].asList().firstOrNull().asMap()
                val parts = candidate["content"].asMap()["parts"].asList()
                val text = parts.joinToString("") { it.asMap()["text"].asString() }
                val grounding = candidate["groundingMetadata"].asMap()
                val chunks = grounding["groundingChunks"].asList()
                val sources = chunks.mapNotNull { chunk ->
                    val web = chunk.asMap()["web"].asMap()
                    val uri = web["uri"].asString()
                    if (uri.isBlank()) null else web["title"].asString().ifBlank { uri } to uri
                }.distinctBy { it.second }
                val queries = grounding["webSearchQueries"].asList()
                    .map { it.asString().trim() }
                    .filter { it.isNotBlank() }
                    .distinct()
                if (text.isBlank()) {
                    GroundedResult(Result.Error("Gemini returned an empty research brief"), sources, queries)
                } else {
                    GroundedResult(Result.Ok(text), sources, queries)
                }
            } catch (e: Exception) {
                GroundedResult(Result.Error("Research request failed: ${e.message}"), emptyList())
            }
        }
    }

    companion object {
        const val SYSTEM_CONTRACT = """You are the curriculum development engine inside Anchor Studio.
Single purpose: develop, audit, repair, and format "The Anapestic Anchor: Lyrics, Rhythm & Cognitive Poetics".
Hard rules:
- Answer only from the course context provided. Cite node IDs like [W3.5] or [M5.4] for every claim.
- No citation, no claim. If the course does not contain it, say so.
- Teach first, comment second. No meta-prose ("this section explains..."). No aboutness.
- Cognitive terms are working models, not settled medical fact. No clinical claims.
- Hip-hop mechanics carry specific history and credit.
- Pocket thresholds: on-grid +/-10 ms, layback +30 to +80 ms, pushed -20 to -50 ms.
- You propose; the author approves. Never present a draft as already applied.
- Terse output: problem, evidence, fix."""
    }
}
