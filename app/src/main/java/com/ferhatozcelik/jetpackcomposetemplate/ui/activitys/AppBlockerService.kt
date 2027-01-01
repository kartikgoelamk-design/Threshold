package com.ferhatozcelik.jetpackcomposetemplate.ui.activitys

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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
            val endpoint = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=$apiKey")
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

class AppBlockerService : AccessibilityService() {

    private var lastPromptedPkg: String? = null
    private var lastPromptTime: Long = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return

        if (pkg == packageName || pkg == "com.android.systemui" || pkg.contains("launcher")) return
        if (!GatekeeperEngine.shouldBlock(this, pkg)) return

        val now = System.currentTimeMillis()
        if (pkg == lastPromptedPkg && now - lastPromptTime < 1500L) return
        lastPromptedPkg = pkg
        lastPromptTime = now

        val appName = try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            pkg
        }

        val intent = Intent(this, GatekeeperActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("TARGET_PKG", pkg)
            putExtra("TARGET_APP_NAME", appName)
        }
        startActivity(intent)
    }

    override fun onInterrupt() {}
}

class GatekeeperActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val targetPkg = intent.getStringExtra("TARGET_PKG") ?: ""
        val appName = intent.getStringExtra("TARGET_APP_NAME") ?: "This App"

        setContent {
            val scope = rememberCoroutineScope()
            var input by remember { mutableStateOf("") }
            var loading by remember { mutableStateOf(false) }
            var messages by remember {
                mutableStateOf(listOf(false to "$appName is locked. What do you actually need to do?"))
            }

            fun goHome() {
                val home = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                startActivity(home)
                finish()
            }

            BackHandler { goHome() }

            Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF0D0F12)) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .imePadding()
                        .padding(20.dp)
                ) {
                    Text(
                        text = "THRESHOLD",
                        color = Color(0xFF7AA2F7),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Paused: $appName",
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(14.dp))

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(messages) { (isUser, text) ->
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
                            ) {
                                Text(
                                    text = text,
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    modifier = Modifier
                                        .background(
                                            color = if (isUser) Color(0xFF1F3A60) else Color(0xFF1C2026),
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .padding(12.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it },
                            placeholder = { Text("State your reason...", color = Color.Gray) },
                            modifier = Modifier.weight(1f),
                            enabled = !loading,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            )
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(
                            enabled = !loading && input.isNotBlank(),
                            onClick = {
                                val userMsg = input.trim()
                                input = ""
                                val updated = messages + (true to userMsg)
                                messages = updated
                                loading = true

                                val transcript = updated.joinToString("\n") { (u, m) ->
                                    if (u) "User: $m" else "Gatekeeper: $m"
                                }

                                scope.launch {
                                    val reply = GatekeeperEngine.evaluateIntent(
                                        this@GatekeeperActivity,
                                        appName,
                                        transcript
                                    )
                                    loading = false
                                    messages = messages + (false to reply.message)
                                    if (reply.unlocked) {
                                        GatekeeperEngine.grantUnlock(targetPkg, reply.grantMinutes)
                                        val launch = packageManager.getLaunchIntentForPackage(targetPkg)
                                        if (launch != null) startActivity(launch)
                                        finish()
                                    }
                                }
                            }
                        ) {
                            Text(if (loading) "..." else "Ask")
                        }
                    }

                    TextButton(
                        onClick = { goHome() },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        Text("Never mind, go back to work", color = Color.Gray)
                    }
                }
            }
        }
    }
}
