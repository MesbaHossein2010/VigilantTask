package com.example.ai

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Local JSON persistence for Vigil AI chat history so conversations and context survive
 * closing the sheet, backgrounding, or restarting the app. Never stores API keys or
 * ephemeral content:// image URIs whose temporary read grants expire across restarts.
 */
object AiChatHistoryStore {
    private const val FILE_NAME = "ai_chat_history.json"
    private const val MAX_MESSAGES = 40

    suspend fun load(context: Context): List<AssistantMessage> = withContext(Dispatchers.IO) {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) return@withContext emptyList()
        runCatching {
            val raw = file.readText(Charsets.UTF_8)
            val arr = JSONArray(raw)
            val out = mutableListOf<AssistantMessage>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val text = obj.optString("text")
                val role = runCatching {
                    MessageRole.valueOf(obj.optString("role"))
                }.getOrNull() ?: continue
                if (id.isBlank() || text.isBlank()) continue

                val badges = mutableListOf<AppliedActionBadge>()
                obj.optJSONArray("appliedActions")?.let { bArr ->
                    for (j in 0 until bArr.length()) {
                        val b = bArr.optJSONObject(j) ?: continue
                        val label = b.optString("label").trim()
                        if (label.isNotEmpty()) {
                            badges.add(
                                AppliedActionBadge(
                                    label = label,
                                    succeeded = b.optBoolean("succeeded", true),
                                )
                            )
                        }
                    }
                }

                val sources = mutableListOf<WebSource>()
                obj.optJSONArray("webSources")?.let { sArr ->
                    for (j in 0 until sArr.length()) {
                        val s = sArr.optJSONObject(j) ?: continue
                        val title = s.optString("title").trim()
                        val uri = s.optString("uri").trim()
                        if (title.isNotEmpty() && (uri.startsWith("https://", true) || uri.startsWith("http://", true))) {
                            sources.add(WebSource(title = title, uri = uri))
                        }
                    }
                }

                val clarification = obj.optJSONObject("clarification")?.let { cObj ->
                    val cid = cObj.optString("id").trim()
                    val q = cObj.optString("question").trim()
                    val opts = mutableListOf<ClarificationOption>()
                    cObj.optJSONArray("options")?.let { oArr ->
                        for (k in 0 until oArr.length()) {
                            val o = oArr.optJSONObject(k) ?: continue
                            val oLabel = o.optString("label").trim()
                            val oVal = o.optString("value").trim()
                            if (oLabel.isNotEmpty()) {
                                opts.add(ClarificationOption(label = oLabel, value = oVal.ifBlank { oLabel }))
                            }
                        }
                    }
                    if (cid.isNotEmpty() && q.isNotEmpty() && opts.size >= 2) {
                        ClarificationRequest(
                            id = cid,
                            question = q,
                            fieldHint = cObj.optString("fieldHint"),
                            options = opts,
                            selectedValue = cObj.optString("selectedValue").takeIf { it.isNotBlank() && !cObj.isNull("selectedValue") },
                        )
                    } else null
                }

                out.add(
                    AssistantMessage(
                        id = id,
                        role = role,
                        text = text,
                        attachedImageUri = null,
                        appliedActions = badges,
                        clarification = clarification,
                        webSources = sources,
                        searchError = obj.optString("searchError").takeIf { it.isNotBlank() && !obj.isNull("searchError") },
                        pendingCount = obj.optInt("pendingCount", 0),
                        timestampMillis = obj.optLong("timestampMillis", System.currentTimeMillis()),
                    )
                )
            }
            out.takeLast(MAX_MESSAGES)
        }.getOrDefault(emptyList())
    }

    suspend fun save(context: Context, messages: List<AssistantMessage>) = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(context.filesDir, FILE_NAME)
            val trimmed = messages.takeLast(MAX_MESSAGES)
            if (trimmed.isEmpty()) {
                if (file.exists()) file.delete()
                return@withContext
            }
            val arr = JSONArray()
            for (msg in trimmed) {
                val obj = JSONObject().apply {
                    put("id", msg.id)
                    put("role", msg.role.name)
                    put("text", msg.text)
                    put("pendingCount", msg.pendingCount)
                    put("timestampMillis", msg.timestampMillis)
                    if (!msg.searchError.isNullOrBlank()) {
                        put("searchError", msg.searchError)
                    }
                    if (msg.appliedActions.isNotEmpty()) {
                        val bArr = JSONArray()
                        msg.appliedActions.forEach { badge ->
                            bArr.put(JSONObject().apply {
                                put("label", badge.label)
                                put("succeeded", badge.succeeded)
                            })
                        }
                        put("appliedActions", bArr)
                    }
                    if (msg.webSources.isNotEmpty()) {
                        val sArr = JSONArray()
                        msg.webSources.forEach { src ->
                            sArr.put(JSONObject().apply {
                                put("title", src.title)
                                put("uri", src.uri)
                            })
                        }
                        put("webSources", sArr)
                    }
                    msg.clarification?.let { c ->
                        val cObj = JSONObject().apply {
                            put("id", c.id)
                            put("question", c.question)
                            put("fieldHint", c.fieldHint)
                            if (c.selectedValue != null) put("selectedValue", c.selectedValue)
                            val oArr = JSONArray()
                            c.options.forEach { opt ->
                                oArr.put(JSONObject().apply {
                                    put("label", opt.label)
                                    put("value", opt.value)
                                })
                            }
                            put("options", oArr)
                        }
                        put("clarification", cObj)
                    }
                }
                arr.put(obj)
            }
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(arr.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    suspend fun clear(context: Context) = withContext(Dispatchers.IO) {
        runCatching {
            val file = File(context.filesDir, FILE_NAME)
            if (file.exists()) file.delete()
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            if (tmp.exists()) tmp.delete()
        }
    }
}
