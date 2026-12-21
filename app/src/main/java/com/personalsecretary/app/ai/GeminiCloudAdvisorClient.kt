package com.personalsecretary.app.ai

import com.personalsecretary.app.data.CashFlowForecast
import com.personalsecretary.app.data.CashFlowForecastEngine
import com.personalsecretary.app.data.ChatRole
import com.personalsecretary.app.data.ExecutiveSnapshot
import com.personalsecretary.app.data.ForecastRecommendation
import com.personalsecretary.app.data.GeminiForecastReport
import com.personalsecretary.app.data.SecretaryProfile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.LocalDate
import java.util.concurrent.TimeUnit

data class GeminiHttpResult(
    val statusCode: Int,
    val body: String
)

internal fun sanitizeGeminiModelId(raw: String): String {
    val clean = raw.trim().removePrefix("models/")
    return if (clean.matches(Regex("^[A-Za-z0-9._-]{3,80}$"))) clean else GeminiCloudAdvisorClient.DEFAULT_MODEL
}

internal fun formatGeminiModelDisplayName(modelId: String): String = when (sanitizeGeminiModelId(modelId)) {
    "gemini-2.5-flash" -> "Gemini 2.5 Flash"
    "gemini-2.5-pro" -> "Gemini 2.5 Pro"
    "gemini-2.5-flash-lite" -> "Gemini 2.5 Flash-Lite"
    else -> sanitizeGeminiModelId(modelId)
}

/**
 * Optional BYOK (Bring Your Own Key) Cloud Advisor powered by the Gemini REST API.
 *
 * Executes all data tools locally on-device through [AdvisorToolBox] so the raw full SQLite
 * database never leaves the device — only the specific structured tool results needed to answer
 * the user's question are exchanged during the function-calling loop.
 */
class GeminiCloudAdvisorClient(
    private val httpExecutor: suspend (url: String, apiKey: String, bodyJson: String) -> GeminiHttpResult = ::defaultHttpPost
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun generateConsultation(
        profile: SecretaryProfile,
        compactContextHeader: String,
        recentTurns: List<AdvisorTurnHistoryItem>,
        userQuestion: String,
        toolBox: AdvisorToolBox,
        today: LocalDate = LocalDate.now(),
        onStatusUpdate: (String) -> Unit = {}
    ): Result<GenerationOutcome> = withContext(Dispatchers.IO) {
        try {
            val apiKey = profile.geminiApiKey.trim()
            require(apiKey.isNotEmpty()) { "Gemini API key is not configured." }
            val modelId = sanitizeGeminiModelId(profile.geminiModelName)
            val endpoint = "$API_BASE_URL/$modelId:generateContent"

            val systemPrompt = buildSharedAdvisorSystemPrompt(profile, hasTools = true, today = today)
            val conversationContents = mutableListOf<JsonObject>()

            recentTurns.takeLast(8).forEach { turn ->
                val clean = turn.text.trim().take(700)
                if (clean.isNotEmpty()) {
                    conversationContents += buildJsonObject {
                        put("role", if (turn.role == ChatRole.USER) "user" else "model")
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", clean) })
                        })
                    }
                }
            }

            val currentUserMessage = buildString {
                if (compactContextHeader.isNotBlank()) {
                    appendLine("[Compact Live Context]")
                    appendLine(compactContextHeader.trim().take(1600))
                    appendLine()
                }
                append("Client question: ")
                append(userQuestion.trim().take(2400))
            }
            conversationContents += buildJsonObject {
                put("role", "user")
                put("parts", buildJsonArray {
                    add(buildJsonObject { put("text", currentUserMessage) })
                })
            }

            val toolDeclarations = toolBox.toGeminiFunctionDeclarations()
            var finalText = ""

            for (round in 1..MAX_TOOL_ROUNDS) {
                onStatusUpdate(if (round == 1) "Consulting ${formatGeminiModelDisplayName(modelId)}..." else "Synthesizing exact answer...")
                val payload = buildJsonObject {
                    put("system_instruction", buildJsonObject {
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", systemPrompt) })
                        })
                    })
                    put("contents", JsonArray(conversationContents))
                    put("tools", buildJsonArray {
                        add(buildJsonObject {
                            put("functionDeclarations", toolDeclarations)
                        })
                    })
                    put("toolConfig", buildJsonObject {
                        put("functionCallingConfig", buildJsonObject {
                            put("mode", "AUTO")
                        })
                    })
                    put("generationConfig", buildJsonObject {
                        put("temperature", 0.15)
                        put("maxOutputTokens", 1400)
                    })
                }

                val resp = httpExecutor(endpoint, apiKey, payload.toString())
                if (resp.statusCode !in 200..299) {
                    throw IllegalStateException(formatHttpError(resp.statusCode, resp.body, apiKey))
                }

                val root = json.parseToJsonElement(resp.body).jsonObject
                val candidate = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?: throw IllegalStateException("Gemini returned no candidate response.")
                val modelContent = candidate["content"]?.jsonObject
                    ?: throw IllegalStateException("Gemini returned an empty content block.")
                val parts = modelContent["parts"]?.jsonArray ?: JsonArray(emptyList())

                val functionCalls = parts.mapNotNull { part ->
                    part.jsonObject["functionCall"]?.jsonObject
                }

                if (functionCalls.isNotEmpty() && round < MAX_TOOL_ROUNDS) {
                    // Preserve original model parts verbatim (including any thoughtSignature metadata).
                    conversationContents += buildJsonObject {
                        put("role", "model")
                        put("parts", parts)
                    }

                    val responseParts = buildJsonArray {
                        functionCalls.forEach { call ->
                            val fnName = call["name"]?.jsonPrimitive?.content.orEmpty()
                            val fnArgs = call["args"]?.toString() ?: "{}"
                            val rawToolResult = toolBox.executeTool(fnName, fnArgs)
                            val parsedResult: JsonElement = runCatching {
                                json.parseToJsonElement(rawToolResult)
                            }.getOrElse {
                                buildJsonObject { put("result", rawToolResult) }
                            }
                            val responseObject = if (parsedResult is JsonObject) {
                                parsedResult
                            } else {
                                buildJsonObject { put("result", parsedResult) }
                            }
                            add(buildJsonObject {
                                put("functionResponse", buildJsonObject {
                                    put("name", fnName)
                                    put("response", responseObject)
                                })
                            })
                        }
                    }

                    conversationContents += buildJsonObject {
                        put("role", "user")
                        put("parts", responseParts)
                    }
                    continue
                }

                finalText = parts.mapNotNull { partEl ->
                    val obj = partEl.jsonObject
                    val isThought = obj["thought"]?.jsonPrimitive?.booleanOrNull == true
                    if (isThought) null else obj["text"]?.jsonPrimitive?.content
                }.joinToString("").trim()
                break
            }

            if (finalText.isBlank()) {
                throw IllegalStateException("Gemini finished without returning text.")
            }

            val toolsUsed = toolBox.executedCalls().map { it.toolName }.distinct()
            val suffix = if (toolsUsed.isNotEmpty()) "Cloud · ${toolsUsed.size} Tool${if (toolsUsed.size == 1) "" else "s"}" else "Cloud"
            Result.success(
                GenerationOutcome(
                    text = finalText,
                    tokensPerSec = null,
                    engineTag = "${formatGeminiModelDisplayName(modelId)} ($suffix)",
                    toolsUsed = toolsUsed
                )
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val safeMsg = (t.localizedMessage ?: "Gemini API request failed")
                .replace(profile.geminiApiKey.trim().ifEmpty { "\u0000" }, "[redacted]")
            Result.failure(IllegalStateException(safeMsg, t))
        }
    }

    /**
     * Generates a structured JSON spending/earnings diagnosis, 3–6 month outlook, and concrete
     * personalized recommendations grounded strictly in the locally computed [CashFlowForecast].
     */
    suspend fun generateFinancialForecast(
        profile: SecretaryProfile,
        snapshot: ExecutiveSnapshot,
        forecast: CashFlowForecast,
        today: LocalDate = LocalDate.now()
    ): Result<GeminiForecastReport> = withContext(Dispatchers.IO) {
        try {
            val apiKey = profile.geminiApiKey.trim()
            require(apiKey.isNotEmpty()) { "Add your Gemini API key in Studio to activate Gemini Forecast." }
            val modelId = sanitizeGeminiModelId(profile.geminiModelName)
            val endpoint = "$API_BASE_URL/$modelId:generateContent"
            val contextDossier = CashFlowForecastEngine.buildGeminiForecastContext(snapshot, forecast, profile)
            val fallback = CashFlowForecastEngine.buildDeterministicFallbackReport(forecast, profile)

            val systemText = """
                You are ${profile.secretaryName}, ${profile.userName}'s private financial intelligence advisor (today: $today).
                Analyze the VERIFIED LOCAL FORECAST DOSSIER computed from ${profile.userName}'s Day Book spreadsheet and return a crisp, honest, actionable JSON forecast report.
                Strict rules:
                - Use ONLY numbers present in the dossier or simple exact differences/percentages from them. NEVER invent transactions, amounts, or dates.
                - Keep every field concise, executive, and specific (no generic filler like "track your expenses").
                - When Cash Wallet (ATM cash), Unpaid Shop Credit (Khata/Udharo), Cash (Wife), or Other Banks appear in the dossier, factor them accurately into safe cash, habit/spending advice, and repayment reminders.
                - Recommendations MUST cite real amounts/categories/deadlines from the dossier and give concrete next steps.
                - Keep impact_label ultra-short (2-4 words, max 22 chars, e.g. "Saves Rs. 4,500", "Hold Rs. 1,400/d", "+Rs. 8k/mo") and category 1-2 words.
                - Return valid JSON matching the requested schema.
            """.trimIndent()

            val payload = buildJsonObject {
                put("system_instruction", buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", systemText) })
                    })
                })
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray {
                            add(buildJsonObject {
                                put(
                                    "text",
                                    "$contextDossier\n\nSynthesize spending patterns, Debit Card earnings/salary trends, month-end prediction, 3-to-6 month trajectory, top risk flag, and 3 to 4 prioritized recommendations."
                                )
                            })
                        })
                    })
                })
                put("generationConfig", buildJsonObject {
                    put("temperature", 0.2)
                    put("maxOutputTokens", 1400)
                    put("responseMimeType", "application/json")
                    put("responseSchema", buildForecastResponseSchema())
                })
            }

            val resp = httpExecutor(endpoint, apiKey, payload.toString())
            if (resp.statusCode !in 200..299) {
                throw IllegalStateException(formatHttpError(resp.statusCode, resp.body, apiKey))
            }

            val root = json.parseToJsonElement(resp.body).jsonObject
            val candidate = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                ?: throw IllegalStateException("Gemini returned no forecast candidate.")
            val parts = candidate["content"]?.jsonObject?.get("parts")?.jsonArray ?: JsonArray(emptyList())
            val rawJsonText = parts.mapNotNull { partEl ->
                val obj = partEl.jsonObject
                val isThought = obj["thought"]?.jsonPrimitive?.booleanOrNull == true
                if (isThought) null else obj["text"]?.jsonPrimitive?.content
            }.joinToString("").trim()

            if (rawJsonText.isBlank()) {
                throw IllegalStateException("Gemini returned an empty forecast response.")
            }

            val parsed = parseForecastReportJson(
                rawText = rawJsonText,
                fallback = fallback,
                modelDisplayName = formatGeminiModelDisplayName(modelId),
                dataSignature = forecast.dataSignature
            )
            Result.success(parsed)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val safeMsg = (t.localizedMessage ?: "Gemini forecast failed")
                .replace(profile.geminiApiKey.trim().ifEmpty { "\u0000" }, "[redacted]")
            Result.failure(IllegalStateException(safeMsg, t))
        }
    }

    internal fun parseForecastReportJson(
        rawText: String,
        fallback: GeminiForecastReport,
        modelDisplayName: String,
        dataSignature: String
    ): GeminiForecastReport {
        val cleaned = rawText
            .trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val obj = json.parseToJsonElement(cleaned).jsonObject

        fun field(name: String, defaultValue: String): String =
            obj[name]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() } ?: defaultValue

        val parsedRecs = (obj["recommendations"] as? JsonArray)?.mapNotNull { el ->
            val recObj = el as? JsonObject ?: return@mapNotNull null
            val title = recObj["title"]?.jsonPrimitive?.content?.trim().orEmpty()
            val detail = recObj["detail"]?.jsonPrimitive?.content?.trim().orEmpty()
            if (title.isEmpty() || detail.isEmpty()) return@mapNotNull null
            val priorityRaw = recObj["priority"]?.jsonPrimitive?.content?.trim()?.uppercase().orEmpty()
            val priority = when (priorityRaw) {
                "HIGH", "MEDIUM", "POSITIVE" -> priorityRaw
                else -> "MEDIUM"
            }
            ForecastRecommendation(
                title = title.take(110),
                detail = detail.take(280),
                impactLabel = recObj["impact_label"]?.jsonPrimitive?.content?.trim()?.take(42).orEmpty(),
                priority = priority,
                category = recObj["category"]?.jsonPrimitive?.content?.trim()?.take(32).orEmpty().ifBlank { "Finance" }
            )
        }.orEmpty().take(4)

        return GeminiForecastReport(
            headline = field("headline", fallback.headline).take(200),
            spendingDiagnosis = field("spending_diagnosis", fallback.spendingDiagnosis).take(420),
            earningsDiagnosis = field("earnings_diagnosis", fallback.earningsDiagnosis).take(420),
            outlook3To6Months = field("outlook_3_to_6_months", fallback.outlook3To6Months).take(420),
            riskFlag = field("risk_flag", fallback.riskFlag).take(260),
            recommendations = parsedRecs.ifEmpty { fallback.recommendations },
            generatedAtMillis = System.currentTimeMillis(),
            modelDisplayName = modelDisplayName,
            dataSignature = dataSignature,
            isAiGenerated = true
        )
    }

    private fun buildForecastResponseSchema(): JsonObject = buildJsonObject {
        put("type", "OBJECT")
        put("properties", buildJsonObject {
            put("headline", buildJsonObject {
                put("type", "STRING")
                put("description", "One concise headline verdict summarizing month-end spend vs budget and closing balance.")
            })
            put("spending_diagnosis", buildJsonObject {
                put("type", "STRING")
                put("description", "1-2 sentences diagnosing spending pace, weekday vs weekend pattern, and rising categories.")
            })
            put("earnings_diagnosis", buildJsonObject {
                put("type", "STRING")
                put("description", "1-2 sentences analyzing Debit Card salary vs side earnings stability and trend.")
            })
            put("outlook_3_to_6_months", buildJsonObject {
                put("type", "STRING")
                put("description", "1-2 sentences summarizing projected 3-month and 6-month savings, balance, and cash runway.")
            })
            put("risk_flag", buildJsonObject {
                put("type", "STRING")
                put("description", "The single most important concrete financial risk or watchout right now.")
            })
            put("recommendations", buildJsonObject {
                put("type", "ARRAY")
                put("items", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("title", buildJsonObject { put("type", "STRING") })
                        put("detail", buildJsonObject { put("type", "STRING") })
                        put("impact_label", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Ultra-short 2-4 word impact badge, max 22 chars (e.g. 'Saves Rs. 4,500').")
                        })
                        put("priority", buildJsonObject {
                            put("type", "STRING")
                            put("enum", buildJsonArray {
                                add(JsonPrimitive("HIGH"))
                                add(JsonPrimitive("MEDIUM"))
                                add(JsonPrimitive("POSITIVE"))
                            })
                        })
                        put("category", buildJsonObject {
                            put("type", "STRING")
                            put("description", "Short 1-2 word tag (e.g. 'Budget', 'Dining', 'Habits', 'Income').")
                        })
                    })
                    put("required", buildJsonArray {
                        add(JsonPrimitive("title"))
                        add(JsonPrimitive("detail"))
                        add(JsonPrimitive("impact_label"))
                        add(JsonPrimitive("priority"))
                        add(JsonPrimitive("category"))
                    })
                })
            })
        })
        put("required", buildJsonArray {
            add(JsonPrimitive("headline"))
            add(JsonPrimitive("spending_diagnosis"))
            add(JsonPrimitive("earnings_diagnosis"))
            add(JsonPrimitive("outlook_3_to_6_months"))
            add(JsonPrimitive("risk_flag"))
            add(JsonPrimitive("recommendations"))
        })
    }

    suspend fun testConnection(apiKey: String, modelName: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cleanKey = apiKey.trim()
            require(cleanKey.isNotEmpty()) { "Enter your Gemini API key first." }
            val modelId = sanitizeGeminiModelId(modelName)
            val endpoint = "$API_BASE_URL/$modelId:generateContent"
            val payload = buildJsonObject {
                put("contents", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("parts", buildJsonArray {
                            add(buildJsonObject { put("text", "Reply with OK.") })
                        })
                    })
                })
                put("generationConfig", buildJsonObject {
                    put("maxOutputTokens", 12)
                    put("temperature", 0.0)
                })
            }
            val resp = httpExecutor(endpoint, cleanKey, payload.toString())
            if (resp.statusCode !in 200..299) {
                throw IllegalStateException(formatHttpError(resp.statusCode, resp.body, cleanKey))
            }
            Result.success("Connected to ${formatGeminiModelDisplayName(modelId)} cleanly.")
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val safeMsg = (t.localizedMessage ?: "Connection test failed")
                .replace(apiKey.trim().ifEmpty { "\u0000" }, "[redacted]")
            Result.failure(IllegalStateException(safeMsg, t))
        }
    }

    private fun formatHttpError(code: Int, rawBody: String, apiKey: String): String {
        val apiMessage = runCatching {
            json.parseToJsonElement(rawBody).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content
        }.getOrNull()?.take(180)
        val cleanDetail = apiMessage?.replace(apiKey.ifEmpty { "\u0000" }, "[redacted]")
        return when (code) {
            400 -> "Gemini request error (400)${cleanDetail?.let { ": $it" }.orEmpty()}"
            401, 403 -> "Invalid or unauthorized Gemini API key ($code). Check your key in Studio."
            404 -> "Selected Gemini model was not found (404). Try gemini-2.5-flash."
            429 -> "Gemini API rate limit reached (429). Wait a moment or switch to Offline LiteRT-LM."
            else -> "Gemini API error ($code)${cleanDetail?.let { ": $it" }.orEmpty()}"
        }
    }

    companion object {
        const val API_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
        const val DEFAULT_MODEL = "gemini-2.5-flash"
        val PRESET_MODELS = listOf(
            "gemini-2.5-flash" to "Gemini 2.5 Flash (Fast · Free Tier)",
            "gemini-2.5-pro" to "Gemini 2.5 Pro (Deep Reasoning)",
            "gemini-2.5-flash-lite" to "Gemini 2.5 Flash-Lite (Ultra-Fast)"
        )
        private const val MAX_TOOL_ROUNDS = 6

        private val sharedClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(45, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .build()
        }

        internal suspend fun defaultHttpPost(url: String, apiKey: String, bodyJson: String): GeminiHttpResult =
            withContext(Dispatchers.IO) {
                val request = Request.Builder()
                    .url(url)
                    .header("x-goog-api-key", apiKey)
                    .header("Content-Type", "application/json")
                    .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                sharedClient.newCall(request).execute().use { resp ->
                    GeminiHttpResult(
                        statusCode = resp.code,
                        body = resp.body?.string().orEmpty()
                    )
                }
            }
    }
}
