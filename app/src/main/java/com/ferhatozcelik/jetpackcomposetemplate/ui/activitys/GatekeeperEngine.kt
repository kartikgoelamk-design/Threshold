package com.ferhatozcelik.jetpackcomposetemplate.ui.activitys

import android.content.Context
import com.google.genai.kotlin.Client
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class GatekeeperVerdict(
    val approved: Boolean,
    val minutes: Int,
    val reply: String
)

object GatekeeperEngine {
    private const val PREFS = "threshold_prefs"
    private const val KEY_API = "gemini_api_key"
    private const val KEY_GOAL = "user_goal"
    private const val KEY_STRICTNESS = "strictness"
    private const val KEY_BLOCKED = "blocked_packages"

    fun getApiKey(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_API, "") ?: ""

    fun setApiKey(ctx: Context, key: String) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_API, key.trim()).apply()

    fun getGoal(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_GOAL, "Stay focused on exam prep and avoid mindless scrolling.") ?: ""

    fun setGoal(ctx: Context, goal: String) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_GOAL, goal).apply()

    fun getStrictness(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_STRICTNESS, "Strict") ?: "Strict"

    fun setStrictness(ctx: Context, level: String) =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_STRICTNESS, level).apply()

    fun getBlockedPackages(ctx: Context): Set<String> =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY_BLOCKED, setOf("com.google.android.youtube", "com.instagram.android")) ?: emptySet()

    fun togglePackage(ctx: Context, pkg: String) {
        val current = getBlockedPackages(ctx).toMutableSet()
        if (!current.add(pkg)) current.remove(pkg)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(KEY_BLOCKED, current).apply()
    }

    fun grantPass(ctx: Context, pkg: String, minutes: Int) {
        val expiry = System.currentTimeMillis() + (minutes.coerceIn(1, 30) * 60_000L)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong("pass_$pkg", expiry).apply()
    }

    fun shouldBlock(ctx: Context, pkg: String): Boolean {
        if (pkg == ctx.packageName) return false
        if (!getBlockedPackages(ctx).contains(pkg)) return false
        val expiry = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("pass_$pkg", 0L)
        return System.currentTimeMillis() > expiry
    }

    suspend fun evaluateRequest(
        ctx: Context,
        appName: String,
        chatHistory: List<Pair<String, String>>
    ): GatekeeperVerdict = withContext(Dispatchers.IO) {
        val apiKey = getApiKey(ctx)
        if (apiKey.isBlank()) {
            return@withContext GatekeeperVerdict(false, 0, "Add your Gemini API key in the Threshold app first.")
        }

        val goal = getGoal(ctx)
        val strictness = getStrictness(ctx)
        val transcript = chatHistory.joinToString("\n") { "${it.first}:${it.second}" }

        val prompt = """
            You are Threshold, an AI screen-time gatekeeper.
            User's core goal: "$goal"
            Strictness level: $strictness (Balanced = allow genuine tasks for 5-10 min; Strict = reject vague excuses, boredom, or entertainment; Ruthless = allow only urgent/essential tasks for 3-5 min).
            The user is trying to open: $appName.

            Conversation so far:
            $transcript

            Decide whether to unlock $appName temporarily. Keep your reply concise (1-2 punchy sentences).
            Respond ONLY with valid JSON in this exact format:
            {"approved": true, "minutes": 5, "reply": "Your response here"}
        """.trimIndent()

        try {
            val client = Client(apiKey = apiKey)
            val response = client.models.generateContent(
                model = "gemini-flash-latest",
                text = prompt
            )
            val raw = (response.text ?: "").trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()

            val json = JSONObject(raw)
            GatekeeperVerdict(
                approved = json.optBoolean("approved", false),
                minutes = json.optInt("minutes", 5),
                reply = json.optString("reply", "Convince me why you need this right now.")
            )
        } catch (e: Exception) {
            GatekeeperVerdict(false, 0, "Network/API error: ${e.localizedMessage ?: "Check connection"}")
        }
    }
}
