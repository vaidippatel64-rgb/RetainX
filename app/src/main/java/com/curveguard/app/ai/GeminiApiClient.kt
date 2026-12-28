package com.curveguard.app.ai

import android.util.Base64
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class PdfBlob(
    val fileName: String,
    val bytes: ByteArray
)

data class GeminiTextResult(
    val text: String,
    val modelUsed: String
)

/**
 * Direct REST client for Google AI Studio / Gemini API supporting Gemini 4 Hydrogen,
 * Gemini 3.8 Flash, structured JSON responses, inline PDFs, and Files API upload for large PDFs.
 */
class GeminiApiClient {

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val fastChatClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(14, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    companion object {
        private const val BASE_URL = "https://generativelanguage.googleapis.com"
        private const val INLINE_MAX_BYTES = 15 * 1024 * 1024 // 15 MB

        val RECOMMENDED_MODELS = listOf(
            "gemini-4-hydrogen",
            "gemini-4-neon",
            "gemini-3.8-flash",
            "gemini-3.5-flash-lite"
        )

        internal val FREE_TIER_FALLBACK_MODELS = listOf(
            "gemini-4-hydrogen",
            "gemini-3.8-flash",
            "gemini-3.5-flash-lite"
        )
    }

    internal fun buildModelChain(preferredModel: String): List<String> {
        val cleanPreferred = preferredModel.trim()
        return (listOf(cleanPreferred).filter { it.isNotBlank() } + FREE_TIER_FALLBACK_MODELS).distinct()
    }

    suspend fun generateJson(
        apiKey: String,
        preferredModel: String,
        prompt: String,
        pdfs: List<PdfBlob> = emptyList(),
        temperature: Double = 0.2
    ): Result<GeminiTextResult> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Gemini API key is not configured"))
        }

        val activeClient = if (pdfs.isEmpty()) fastChatClient else client
        val modelChain = buildModelChain(preferredModel)

        // Upload large PDFs once if any exceed inline size limit
        val uploadedFileParts = mutableListOf<JsonObject>()
        val inlinePdfParts = mutableListOf<JsonObject>()
        for (blob in pdfs) {
            if (blob.bytes.size <= INLINE_MAX_BYTES) {
                val b64 = Base64.encodeToString(blob.bytes, Base64.NO_WRAP)
                inlinePdfParts.add(
                    buildJsonObject {
                        put(
                            "inline_data",
                            buildJsonObject {
                                put("mime_type", "application/pdf")
                                put("data", b64)
                            }
                        )
                    }
                )
            } else {
                val fileUri = uploadPdfFile(cleanKey, blob).getOrElse { err ->
                    return@withContext Result.failure(err)
                }
                uploadedFileParts.add(
                    buildJsonObject {
                        put(
                            "file_data",
                            buildJsonObject {
                                put("mime_type", "application/pdf")
                                put("file_uri", fileUri)
                            }
                        )
                    }
                )
            }
        }

        var lastError: Throwable = IOException("No Gemini model succeeded")
        val attemptSummaries = mutableListOf<String>()
        for (model in modelChain) {
            currentCoroutineContext().ensureActive()
            val startedAt = System.currentTimeMillis()
            val requestPayload = buildGeneratePayload(
                model = model,
                prompt = prompt,
                inlinePdfParts = inlinePdfParts,
                uploadedFileParts = uploadedFileParts,
                isPdfMode = pdfs.isNotEmpty(),
                temperature = temperature
            )
            val url = "$BASE_URL/v1beta/models/$model:generateContent"
            val request = Request.Builder()
                .url(url)
                .header("x-goog-api-key", cleanKey)
                .post(requestPayload.toRequestBody(jsonMediaType))
                .build()

            try {
                activeClient.executeCancellable(request).use { response ->
                    val elapsedMs = System.currentTimeMillis() - startedAt
                    val bodyStr = response.body?.string().orEmpty()
                    if (response.isSuccessful) {
                        val extracted = extractCandidateText(bodyStr)
                        if (extracted.isNotBlank()) {
                            runCatching { Log.i("GeminiApiClient", "Model $model succeeded in ${elapsedMs}ms") }
                            return@withContext Result.success(GeminiTextResult(extracted, model))
                        }
                        runCatching { Log.w("GeminiApiClient", "Model $model returned empty response in ${elapsedMs}ms") }
                        attemptSummaries.add("$model:empty")
                        lastError = IllegalStateException("Empty Gemini response from $model")
                    } else {
                        val msg = extractErrorMessage(bodyStr, response.code)
                        runCatching { Log.w("GeminiApiClient", "Model $model failed HTTP ${response.code} in ${elapsedMs}ms: $msg") }
                        attemptSummaries.add("$model:${response.code}")
                        if (response.code == 401) {
                            return@withContext Result.failure(IllegalStateException("Invalid Gemini API key (${response.code}): $msg"))
                        }
                        lastError = IOException("Model $model failed (${response.code}): $msg")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val elapsedMs = System.currentTimeMillis() - startedAt
                runCatching { Log.w("GeminiApiClient", "Model $model error in ${elapsedMs}ms: ${e.javaClass.simpleName}: ${e.message}") }
                attemptSummaries.add("$model:${e.javaClass.simpleName}")
                lastError = e
            }
        }
        Result.failure(IOException("Gemini failed [${attemptSummaries.joinToString(", ")}]: ${lastError.message}", lastError))
    }

    private suspend fun OkHttpClient.executeCancellable(request: Request): Response =
        suspendCancellableCoroutine { cont ->
            val call = newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    if (cont.isActive) {
                        cont.resume(response)
                    } else {
                        response.close()
                    }
                }
            })
        }

    suspend fun testConnection(apiKey: String, preferredModel: String): Result<String> {
        val result = generateJson(
            apiKey = apiKey,
            preferredModel = preferredModel,
            prompt = """Return JSON strictly matching {"ok": true, "greeting": "CurveGuard AI ready"}"""
        )
        return result.map { it.modelUsed }
    }

    suspend fun listAvailableModels(apiKey: String): Result<List<String>> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Enter an API key first"))
        }
        runCatching {
            val request = Request.Builder()
                .url("$BASE_URL/v1beta/models?key=$cleanKey")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    error("HTTP ${response.code}: ${extractErrorMessage(body, response.code)}")
                }
                val root = json.parseToJsonElement(body).jsonObject
                val modelsArr = root["models"]?.jsonArray ?: JsonArray(emptyList())
                modelsArr.mapNotNull { elem ->
                    val obj = elem.jsonObject
                    val methods = obj["supportedGenerationMethods"]?.jsonArray
                        ?.mapNotNull { (it as? JsonPrimitive)?.content } ?: emptyList()
                    if (!methods.contains("generateContent")) return@mapNotNull null
                    val rawName = obj["name"]?.jsonPrimitive?.content.orEmpty()
                    rawName.removePrefix("models/")
                }.filter { it.startsWith("gemini-") }
                    .sortedWith(
                        compareByDescending<String> { it == "gemini-4-hydrogen" }
                            .thenByDescending { it == "gemini-4-neon" }
                            .thenByDescending { it == "gemini-3.8-flash" }
                            .thenByDescending { it.contains("4-") }
                            .thenByDescending { it.contains("3.8") }
                            .thenByDescending { it.contains("3.") }
                            .thenBy { it }
                    )
            }
        }
    }

    private fun uploadPdfFile(apiKey: String, blob: PdfBlob): Result<String> = runCatching {
        val request = Request.Builder()
            .url("$BASE_URL/upload/v1beta/files?key=$apiKey")
            .header("X-Goog-Upload-Protocol", "raw")
            .header("X-Goog-Upload-Command", "start, upload, finalize")
            .header("X-Goog-Upload-Header-Content-Type", "application/pdf")
            .post(blob.bytes.toRequestBody("application/pdf".toMediaType()))
            .build()
        client.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                error("File upload failed (${response.code}): ${extractErrorMessage(body, response.code)}")
            }
            val root = json.parseToJsonElement(body).jsonObject
            root["file"]?.jsonObject?.get("uri")?.jsonPrimitive?.content
                ?: error("Missing file URI in Gemini Files response")
        }
    }

    internal fun buildGeneratePayload(
        model: String,
        prompt: String,
        inlinePdfParts: List<JsonObject> = emptyList(),
        uploadedFileParts: List<JsonObject> = emptyList(),
        isPdfMode: Boolean = false,
        temperature: Double = 0.2
    ): String {
        val cleanModel = model.trim()
        return buildJsonObject {
            put(
                "contents",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put(
                                "parts",
                                buildJsonArray {
                                    add(buildJsonObject { put("text", prompt) })
                                    inlinePdfParts.forEach { add(it) }
                                    uploadedFileParts.forEach { add(it) }
                                }
                            )
                        }
                    )
                }
            )
            put(
                "generationConfig",
                buildJsonObject {
                    put("responseMimeType", "application/json")
                    if (cleanModel.startsWith("gemini-4") || cleanModel.startsWith("gemini-3.")) {
                        val thinkingLevel = when {
                            cleanModel.startsWith("gemini-3.") && cleanModel.contains("flash-lite") ->
                                if (isPdfMode) "low" else "minimal"
                            else -> if (isPdfMode) "medium" else "low"
                        }
                        put(
                            "thinkingConfig",
                            buildJsonObject {
                                put("thinkingLevel", thinkingLevel)
                            }
                        )
                    }
                    if (!cleanModel.startsWith("gemini-4")) {
                        put("temperature", temperature)
                    }
                }
            )
        }.toString()
    }

    internal fun extractCandidateText(rawResponse: String): String {
        val root = json.parseToJsonElement(rawResponse).jsonObject
        val candidates = root["candidates"]?.jsonArray ?: return ""
        val first = candidates.firstOrNull()?.jsonObject ?: return ""
        val parts = first["content"]?.jsonObject?.get("parts")?.jsonArray ?: return ""
        val rawText = parts
            .filterNot { it.jsonObject["thought"]?.jsonPrimitive?.content == "true" }
            .joinToString("\n") {
                it.jsonObject["text"]?.jsonPrimitive?.content.orEmpty()
            }
            .trim()
        return stripMarkdownFences(rawText)
    }

    private fun extractErrorMessage(rawBody: String, code: Int): String {
        return runCatching {
            val root = json.parseToJsonElement(rawBody).jsonObject
            root["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
        }.getOrNull() ?: "HTTP $code"
    }

    internal fun stripMarkdownFences(text: String): String {
        var cleaned = text.trim()
        if (cleaned.startsWith("```")) {
            cleaned = cleaned.removePrefix("```json").removePrefix("```JSON").removePrefix("```")
            if (cleaned.endsWith("```")) {
                cleaned = cleaned.removeSuffix("```")
            }
        }
        return cleaned.trim()
    }
}
