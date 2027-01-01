package com.ferhatozcelik.jetpackcomposetemplate.ui.activitys

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
    var onPassGranted: ((pkg: String, appName: String, durationMillis: Long) -> Unit)? = null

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

    fun getRemainingMillis(pkg: String): Long {
        val expiry = temporaryUnlocks[pkg] ?: return 0L
        return (expiry - System.currentTimeMillis()).coerceAtLeast(0L)
    }

    fun grantUnlock(pkg: String, appName: String, minutes: Int) {
        val durationMillis = minutes * 60_000L
        temporaryUnlocks[pkg] = System.currentTimeMillis() + durationMillis
        onPassGranted?.invoke(pkg, appName, durationMillis)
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
            1. Keep your reply concise (1-2 short sentences), direct, and conversational.
            2. If the user's excuse is vague or boredom-driven, push back and keep the app locked.
            3. If they state a specific, legitimate, time-bounded purpose, approve access for 5, 10, or 15 minutes (or 1 minute for quick lookups).
            4. End your response on a new line with EXACTLY one tag:
               [DECISION: DENY]
               or
               [DECISION: ALLOW_1]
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
                raw.contains("[DECISION: ALLOW_1]") -> 1
                else -> 0
            }

            val cleanReply = raw
                .replace(Regex("\\[DECISION:.*?\\]"), "")
                .trim()

            GatekeeperReply(
                message = cleanReply.ifBlank { if (minutes > 0) "Pass granted for $minutes min." else "Stay focused." },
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
    private var currentForegroundPkg: String? = null
    private val timerHandler = Handler(Looper.getMainLooper())
    private val expiryRunnables = mutableMapOf<String, Runnable>()

    override fun onServiceConnected() {
        super.onServiceConnected()
        GatekeeperEngine.onPassGranted = { pkg, appName, durationMillis ->
            scheduleImmediateLock(pkg, appName, durationMillis)
        }
    }

    private fun scheduleImmediateLock(pkg: String, appName: String, durationMillis: Long) {
        expiryRunnables[pkg]?.let { timerHandler.removeCallbacks(it) }

        val lockTask = Runnable {
            expiryRunnables.remove(pkg)
            if (currentForegroundPkg == pkg) {
                performGlobalAction(GLOBAL_ACTION_HOME)
                timerHandler.postDelayed({
                    val intent = Intent(this, GatekeeperActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        putExtra("TARGET_PKG", pkg)
                        putExtra("TARGET_APP_NAME", appName)
                        putExtra("EXPIRED_PASS", true)
                    }
                    startActivity(intent)
                }, 250L)
            }
        }
        expiryRunnables[pkg] = lockTask
        timerHandler.postDelayed(lockTask, durationMillis)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return

        if (pkg == "com.android.systemui") return
        currentForegroundPkg = pkg

        if (pkg == packageName || pkg.contains("launcher")) return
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

    override fun onDestroy() {
        expiryRunnables.values.forEach { timerHandler.removeCallbacks(it) }
        expiryRunnables.clear()
        GatekeeperEngine.onPassGranted = null
        super.onDestroy()
    }
}

class GatekeeperActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val targetPkg = intent.getStringExtra("TARGET_PKG") ?: ""
        val appName = intent.getStringExtra("TARGET_APP_NAME") ?: "This App"
        val isExpiredPass = intent.getBooleanExtra("EXPIRED_PASS", false)

        setContent {
            val scope = rememberCoroutineScope()
            val listState = rememberLazyListState()
            var input by remember { mutableStateOf("") }
            var loading by remember { mutableStateOf(false) }
            var grantedMinutes by remember { mutableStateOf<Int?>(null) }
            var countdownSeconds by remember { mutableStateOf(0) }

            val openingPrompt = if (isExpiredPass) {
                "Your $appName pass just expired. Time's up — back to your goal, or state why you need more time."
            } else {
                "$appName is paused. What do you actually need to do?"
            }

            var messages by remember {
                mutableStateOf(listOf(false to openingPrompt))
            }

            LaunchedEffect(messages.size, loading, grantedMinutes) {
                if (messages.isNotEmpty()) {
                    listState.animateScrollToItem(messages.lastIndex)
                }
            }

            LaunchedEffect(grantedMinutes) {
                val mins = grantedMinutes ?: return@LaunchedEffect
                countdownSeconds = mins * 60
                delay(1400L)
                val launch = packageManager.getLaunchIntentForPackage(targetPkg)
                if (launch != null) startActivity(launch)
                finish()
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

            Surface(
                modifier = Modifier.fillMaxSize(),
                color = Color(0xFF0A0C10)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color(0xFF111622), Color(0xFF0A0C10))
                            )
                        )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .imePadding()
                            .padding(horizontal = 20.dp, vertical = 16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (isExpiredPass) Color(0xFFF7768E) else Color(0xFF7AA2F7))
                            )
                            Text(
                                text = if (isExpiredPass) "PASS EXPIRED • THRESHOLD" else "THRESHOLD GATEKEEPER",
                                color = if (isExpiredPass) Color(0xFFF7768E) else Color(0xFF7AA2F7),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp
                            )
                        }

                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (isExpiredPass) "Time's Up: $appName" else "Paused: $appName",
                            color = Color.White,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(16.dp))

                        LazyColumn(
                            state = listState,
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            itemsIndexed(messages) { _, (isUser, text) ->
                                AnimatedVisibility(
                                    visible = true,
                                    enter = fadeIn(tween(260)) + slideInVertically(
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioLowBouncy,
                                            stiffness = Spring.StiffnessMediumLow
                                        ),
                                        initialOffsetY = { it / 2 }
                                    )
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth(),
                                        contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .widthIn(max = 320.dp)
                                                .clip(
                                                    RoundedCornerShape(
                                                        topStart = 18.dp,
                                                        topEnd = 18.dp,
                                                        bottomStart = if (isUser) 18.dp else 4.dp,
                                                        bottomEnd = if (isUser) 4.dp else 18.dp
                                                    )
                                                )
                                                .background(
                                                    if (isUser) Color(0xFF1E3A6E) else Color(0xFF161A22)
                                                )
                                                .border(
                                                    width = 1.dp,
                                                    color = if (isUser) Color(0xFF345BA3) else Color(0xFF262C3A),
                                                    shape = RoundedCornerShape(
                                                        topStart = 18.dp,
                                                        topEnd = 18.dp,
                                                        bottomStart = if (isUser) 18.dp else 4.dp,
                                                        bottomEnd = if (isUser) 4.dp else 18.dp
                                                    )
                                                )
                                                .padding(horizontal = 14.dp, vertical = 12.dp)
                                        ) {
                                            Text(
                                                text = text,
                                                color = Color(0xFFF1F5F9),
                                                fontSize = 15.sp,
                                                lineHeight = 21.sp
                                            )
                                        }
                                    }
                                }
                            }

                            if (loading) {
                                item {
                                    TypingDotsBubble()
                                }
                            }

                            grantedMinutes?.let { mins ->
                                item {
                                    PassGrantedCard(appName = appName, minutes = mins)
                                }
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = input,
                                onValueChange = { input = it },
                                placeholder = { Text("State your specific reason...", color = Color(0xFF64748B)) },
                                modifier = Modifier.weight(1f),
                                enabled = !loading && grantedMinutes == null,
                                shape = RoundedCornerShape(16.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedTextColor = Color.White,
                                    unfocusedTextColor = Color.White,
                                    focusedBorderColor = Color(0xFF7AA2F7),
                                    unfocusedBorderColor = Color(0xFF262C3A),
                                    focusedContainerColor = Color(0xFF141820),
                                    unfocusedContainerColor = Color(0xFF141820)
                                )
                            )
                            Spacer(Modifier.width(10.dp))
                            Button(
                                enabled = !loading && grantedMinutes == null && input.isNotBlank(),
                                shape = RoundedCornerShape(16.dp),
                                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF3B82F6)
                                ),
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
                                            GatekeeperEngine.grantUnlock(targetPkg, appName, reply.grantMinutes)
                                            grantedMinutes = reply.grantMinutes
                                        }
                                    }
                                }
                            ) {
                                Text("Ask", fontWeight = FontWeight.SemiBold)
                            }
                        }

                        TextButton(
                            onClick = { goHome() },
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .padding(top = 4.dp)
                        ) {
                            Text("Never mind, go back to work", color = Color(0xFF94A3B8))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TypingDotsBubble() {
    val transition = rememberInfiniteTransition(label = "typing")
    val dot1 by transition.animateFloat(
        initialValue = 0.25f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(450), RepeatMode.Reverse), label = "d1"
    )
    val dot2 by transition.animateFloat(
        initialValue = 0.25f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(450, delayMillis = 150), RepeatMode.Reverse), label = "d2"
    )
    val dot3 by transition.animateFloat(
        initialValue = 0.25f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(450, delayMillis = 300), RepeatMode.Reverse), label = "d3"
    )

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF161A22))
            .border(1.dp, Color(0xFF262C3A), RoundedCornerShape(18.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf(dot1, dot2, dot3).forEach { alpha ->
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .alpha(alpha)
                    .clip(CircleShape)
                    .background(Color(0xFF7AA2F7))
            )
        }
    }
}

@Composable
private fun PassGrantedCard(appName: String, minutes: Int) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF0E2920),
        border = BorderStroke(1.dp, Color(0xFF10B981))
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "PASS GRANTED • $minutes MIN",
                    color = Color(0xFF34D399),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Opening $appName — auto-locks when time runs out",
                    color = Color.White,
                    fontSize = 14.sp
                )
            }
        }
    }
}
