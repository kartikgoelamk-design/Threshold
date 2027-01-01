package com.ferhatozcelik.jetpackcomposetemplate.ui.activitys

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class GatekeeperReply(
    val message: String,
    val unlocked: Boolean,
    val grantMinutes: Int = 5
)

object GatekeeperEngine {
    private const val PREFS = "threshold_prefs"
    private const val KEY_API = "gemini_api_key"
    private const val KEY_GOAL = "user_goal"
    private const val KEY_STRICTNESS = "strictness"
    private const val KEY_BLOCKED = "blocked_packages"

    private val temporaryUnlocks = mutableMapOf<String, Long>()

    fun getApiKey(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_API, "") ?: ""

    fun setApiKey(ctx: Context, key: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_API, key.trim()).apply()
    }

    fun getGoal(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_GOAL, "Stay focused and avoid mindless scrolling.") ?: ""

    fun setGoal(ctx: Context, goal: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_GOAL, goal).apply()
    }

    fun getStrictness(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_STRICTNESS, "Strict") ?: "Strict"

    fun setStrictness(ctx: Context, level: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_STRICTNESS, level).apply()
    }

    fun getBlockedPackages(ctx: Context): Set<String> =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_BLOCKED, emptySet()) ?: emptySet()

    fun togglePackage(ctx: Context, pkg: String) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val current = prefs.getStringSet(KEY_BLOCKED, emptySet())?.toMutableSet() ?: mutableSetOf()
        if (current.contains(pkg)) current.remove(pkg) else current.add(pkg)
        prefs.edit().putStringSet(KEY_BLOCKED, current).apply()
    }

    fun shouldBlock(ctx: Context, pkg: String): Boolean {
        if (!getBlockedPackages(ctx).contains(pkg)) return false
        return !isTemporarilyUnlocked(pkg)
    }

    fun isTemporarilyUnlocked(pkg: String): Boolean {
        val expiry = temporaryUnlocks[pkg] ?: return false
        if (System.currentTimeMillis() < expiry) return true
        temporaryUnlocks.remove(pkg)
        return false
    }

    fun grantUnlock(pkg: String, minutes: Int) {
        temporaryUnlocks[pkg] = System.currentTimeMillis() + minutes * 60_000L
    }

    suspend fun evaluateIntent(
        ctx: Context,
        appName: String,
        conversationHistory: String
    ): GatekeeperReply = withContext(Dispatchers.IO) {
        val apiKey = getApiKey(ctx)
        if (apiKey.isBlank()) {
            return@withContext GatekeeperReply(
                message = "No Gemini API key set yet. Open Threshold and paste your key first.",
                unlocked = false
            )
        }

        val goal = getGoal(ctx)
        val strictness = getStrictness(ctx)

        val systemPrompt = """
            You are Threshold, an AI screen-time gatekeeper intercepting the user before they open "$appName".
            User's stated goal: "$goal"
            Strictness level: $strictness (Balanced = allow clear intentional tasks; Strict = challenge vague excuses like 'bored' or 'just checking'; Ruthless = require an urgent, specific, time-bound need).

            Rules:
            1. Keep your reply concise (1-3 short sentences), direct, and conversational.
            2. If the user's excuse is vague or boredom-driven, push back and keep the app locked.
            3. If they state a specific, legitimate, time-bounded purpose, approve access for 5 to 15 minutes.
            4. End your response on a new line with EXACTLY one tag:
               [DECISION: DENY]
               or
               [DECISION: ALLOW_5]
               or
               [DECISION: ALLOW_10]
               or
               [DECISION: ALLOW_15]
        """.trimIndent()

        try {
            val endpoint = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey")
            val conn = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 20_000
            }

            val payload = JSONObject().apply {
                put("systemInstruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
                })
                put("contents", JSONArray().put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().put(JSONObject().put("text", conversationHistory)))
                }))
            }

            conn.outputStream.use { os ->
                os.write(payload.toString().toByteArray(Charsets.UTF_8))
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""

            if (code !in 200..299) {
                val errMsg = try {
                    JSONObject(body).getJSONObject("error").getString("message")
                } catch (_: Exception) {
                    "HTTP $code: $body"
                }
                return@withContext GatekeeperReply("API error: $errMsg", unlocked = false)
            }

            val raw = JSONObject(body)
                .getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")
                .trim()

            val minutes = when {
                raw.contains("[DECISION: ALLOW_15]") -> 15
                raw.contains("[DECISION: ALLOW_10]") -> 10
                raw.contains("[DECISION: ALLOW_5]") -> 5
                else -> 0
            }

            val cleanReply = raw
                .replace(Regex("\\[DECISION:.*?\\]"), "")
                .trim()

            GatekeeperReply(
                message = cleanReply.ifBlank { if (minutes > 0) "Access granted for $minutes minutes." else "Stay focused." },
                unlocked = minutes > 0,
                grantMinutes = if (minutes > 0) minutes else 5
            )
        } catch (e: Exception) {
            GatekeeperReply(
                message = "Network/API error: ${e.localizedMessage ?: "Check your internet connection."}",
                unlocked = false
            )
        }
    }
}
