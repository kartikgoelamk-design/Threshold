package com.ferhatozcelik.jetpackcomposetemplate.ui.activitys

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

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
    private const val KEY_PROFILE = "user_profile_memory"
    private const val KEY_HISTORY = "checkin_memory_log"

    private val temporaryUnlocks = mutableMapOf<String, Long>()
    private val lastGrantedMinutes = mutableMapOf<String, Int>()
    private val lastGrantedReasons = mutableMapOf<String, String>()

    var onPassGranted: ((pkg: String, appName: String, durationMillis: Long) -> Unit)? = null

    fun getApiKey(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_API, "") ?: ""

    fun setApiKey(ctx: Context, key: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_API, key.trim()).apply()
    }

    fun getGoal(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_GOAL, "Stay locked in on NEET prep and protect deep focus.") ?: ""

    fun setGoal(ctx: Context, goal: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_GOAL, goal).apply()
    }

    fun getStrictness(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_STRICTNESS, "Strict") ?: "Strict"

    fun setStrictness(ctx: Context, level: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_STRICTNESS, level).apply()
    }

    fun getProfileMemory(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(
            KEY_PROFILE,
            """
            - User: Kartik, a second-year NEET dropper at Aakash Institute (classes ~8:30 AM to 5:00 PM; wakes 6:00 AM, sleeps 11:00 PM).
            - Long-term target: MBBS at AIIMS Rishikesh (use this subtly and sparingly—only when it genuinely lands, never repeatedly).
            - Routine & life: Evening badminton around 8:00 PM, disciplined nutrition, mock tests and NCERT revision.
            - Style: Smart, perceptive, conversational, and witty—understands nuance, plays along when an excuse is reasonable or funny, and calls out repeated patterns without sounding like a broken record.
            """.trimIndent()
        ) ?: ""

    fun setProfileMemory(ctx: Context, profile: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_PROFILE, profile).apply()
    }

    fun getRecentMemory(ctx: Context): String =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_HISTORY, "No prior check-ins yet today.") ?: "No prior check-ins yet today."

    fun logCheckinMemory(
        ctx: Context,
        appName: String,
        excuse: String,
        aiReply: String,
        granted: Boolean,
        mins: Int
    ) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val existing = prefs.getString(KEY_HISTORY, "") ?: ""
        val stamp = SimpleDateFormat("EEE HH:mm", Locale.getDefault()).format(Date())
        val outcome = if (granted) "GRANTED (${mins}m)" else "DENIED"
        val cleanExcuse = excuse.replace("\n", " ").take(110)
        val cleanReply = aiReply.replace("\n", " ").take(130)
        val entry = "[$stamp] $appName | Kartik: \"$cleanExcuse\" -> $outcome | Threshold: \"$cleanReply\""
        val updated = (listOf(entry) + existing.lines().filter { it.isNotBlank() })
            .take(15)
            .joinToString("\n")
        prefs.edit().putString(KEY_HISTORY, updated).apply()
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

    fun getLastGrantedMinutes(pkg: String): Int = lastGrantedMinutes[pkg] ?: 1

    fun getLastGrantedReason(pkg: String): String = lastGrantedReasons[pkg] ?: ""

    fun grantUnlock(pkg: String, appName: String, minutes: Int, reason: String) {
        val durationMillis = minutes * 60_000L
        temporaryUnlocks[pkg] = System.currentTimeMillis() + durationMillis
        lastGrantedMinutes[pkg] = minutes
        lastGrantedReasons[pkg] = reason
        onPassGranted?.invoke(pkg, appName, durationMillis)
    }

    suspend fun evaluateIntent(
        ctx: Context,
        appName: String,
        latestUserExcuse: String,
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
        val profile = getProfileMemory(ctx)
        val pastLog = getRecentMemory(ctx)
        val nowStr = SimpleDateFormat("EEEE, h:mm a", Locale.getDefault()).format(Date())

        val systemPrompt = """
            You are Threshold, Kartik's personal AI gatekeeper intercepting him before he opens "$appName".
            Current local time: $nowStr
            Active goal: "$goal"
            Strictness mode: $strictness (Balanced = allow genuine breaks or specific tasks; Strict = push back on vague excuses; Ruthless = allow only urgent, specific needs).

            Background context on Kartik:
            $profile

            Recent check-in log (newest first — read carefully):
            $pastLog

            How to respond:
            1. Write 1 to 2 complete, punchy sentences. Never cut off mid-sentence.
            2. React directly to Kartik's specific excuse and his recent check-in history. If he used a similar excuse earlier, bounced between apps, or just had a timed pass expire, bring up that exact detail naturally.
            3. Do NOT repeat the same catchphrases or mention "AIIMS Rishikesh" in every reply—only bring it up occasionally when it fits naturally. Vary your tone, humor, and pushback every time.
            4. Play along when he has a legitimate task, study lookup, or earned breather, and match the granted time (1, 5, 10, or 15 minutes) to what he asked for.
            5. End your response on a new line with EXACTLY one tag:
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
            val endpoint = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey")
            val conn = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 25_000
            }

            val payload = JSONObject().apply {
                put("systemInstruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", systemPrompt)))
                })
                put("contents", JSONArray().put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().put(JSONObject().put("text", conversationHistory)))
                }))
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.85)
                    put("maxOutputTokens", 1024)
                    put("thinkingConfig", JSONObject().apply {
                        put("thinkingBudget", 0)
                    })
                })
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

            val candidate = JSONObject(body)
                .getJSONArray("candidates")
                .getJSONObject(0)

            val partsArray = candidate
                .getJSONObject("content")
                .getJSONArray("parts")

            val fullTextBuilder = StringBuilder()
            for (i in 0 until partsArray.length()) {
                val partObj = partsArray.getJSONObject(i)
                if (partObj.has("text")) {
                    fullTextBuilder.append(partObj.getString("text"))
                }
            }
            val raw = fullTextBuilder.toString().trim()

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

            val finalMsg = cleanReply.ifBlank {
                if (minutes > 0) "I can do $minutes." else "Stay locked in."
            }
            val unlocked = minutes > 0
            logCheckinMemory(ctx, appName, latestUserExcuse, finalMsg, unlocked, minutes)

            GatekeeperReply(
                message = finalMsg,
                unlocked = unlocked,
                grantMinutes = if (unlocked) minutes else 5
            )
        } catch (e: Exception) {
            GatekeeperReply(
                message = "Network/API error: ${e.localizedMessage ?: "Check your internet connection."}",
                unlocked = false
            )
        }
    }

    suspend fun generateExpiredMessage(
        ctx: Context,
        appName: String,
        grantedMinutes: Int,
        originalReason: String
    ): String = withContext(Dispatchers.IO) {
        val unit = if (grantedMinutes == 1) "minute" else "minutes"
        val fallback = if (originalReason.isNotBlank()) {
            "Your $grantedMinutes $unit on $appName for \"$originalReason\" is over. Time to get back to studying."
        } else {
            "Your $grantedMinutes $unit on $appName is over. Time to get back to studying."
        }

        val apiKey = getApiKey(ctx)
        if (apiKey.isBlank()) return@withContext fallback

        val profile = getProfileMemory(ctx)
        val prompt = """
            You are Threshold, Kartik's personal AI gatekeeper.
            His $grantedMinutes-$unit timed pass on "$appName" just expired and the app was automatically closed.
            His excuse when he asked for the pass was: "${originalReason.ifBlank { "a quick check" }}".
            Context: $profile

            Write ONE punchy, complete closing check-in line (1-2 short sentences) acknowledging that his $grantedMinutes $unit for that specific excuse is up, asking if he wrapped it up or nudging him back to work. Vary your phrasing—do not use clichés or repeat the same phrase every time. Output ONLY the message text, no tags.
        """.trimIndent()

        try {
            val endpoint = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey")
            val conn = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                doOutput = true
                connectTimeout = 8_000
                readTimeout = 12_000
            }

            val payload = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                }))
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.85)
                    put("maxOutputTokens", 1024)
                    put("thinkingConfig", JSONObject().apply {
                        put("thinkingBudget", 0)
                    })
                })
            }

            conn.outputStream.use { os ->
                os.write(payload.toString().toByteArray(Charsets.UTF_8))
            }

            if (conn.responseCode !in 200..299) return@withContext fallback
            val body = conn.inputStream?.bufferedReader()?.use { it.readText() } ?: return@withContext fallback
            val partsArray = JSONObject(body)
                .getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")

            val sb = StringBuilder()
            for (i in 0 until partsArray.length()) {
                val p = partsArray.getJSONObject(i)
                if (p.has("text")) sb.append(p.getString("text"))
            }
            sb.toString().trim().ifBlank { fallback }
        } catch (_: Exception) {
            fallback
        }
    }
}

class AppBlockerService : AccessibilityService() {

    private var lastPromptedPkg: String? = null
    private var lastPromptTime: Long = 0L
    private var currentForegroundPkg: String? = null
    private val timerHandler = Handler(Looper.getMainLooper())
    private val expiryRunnables = mutableMapOf<String, Runnable>()

    private var windowManager: WindowManager? = null
    private var floatingPillContainer: LinearLayout? = null
    private var pillTickRunnable: Runnable? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        GatekeeperEngine.onPassGranted = { pkg, appName, durationMillis ->
            scheduleImmediateLock(pkg, appName, durationMillis)
            showFloatingCountdownPill(pkg, appName)
        }
    }

    private fun showFloatingCountdownPill(pkg: String, appName: String) {
        removeFloatingPill()
        try {
            val container = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(36, 18, 36, 18)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 999f
                    setColor(AndroidColor.parseColor("#E60D111A"))
                    setStroke(3, AndroidColor.parseColor("#34D399"))
                }
                elevation = 16f
            }

            val dot = TextView(this).apply {
                text = "● "
                textSize = 11f
                setTextColor(AndroidColor.parseColor("#34D399"))
            }

            val label = TextView(this).apply {
                text = "$appName • 01:00"
                textSize = 13f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(AndroidColor.WHITE)
            }

            container.addView(dot)
            container.addView(label)

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = 48
            }

            windowManager?.addView(container, params)
            floatingPillContainer = container

            val ticker = object : Runnable {
                override fun run() {
                    val remMs = GatekeeperEngine.getRemainingMillis(pkg)
                    if (remMs <= 0L) {
                        removeFloatingPill()
                        return
                    }
                    val totalSec = (remMs / 1000L).toInt()
                    val mins = totalSec / 60
                    val secs = totalSec % 60
                    val formatted = String.format(Locale.getDefault(), "%02d:%02d", mins, secs)

                    if (totalSec <= 10) {
                        dot.setTextColor(AndroidColor.parseColor("#F87171"))
                        (container.background as? GradientDrawable)?.setStroke(
                            3,
                            AndroidColor.parseColor("#F87171")
                        )
                    }
                    label.text = "$appName Pass • $formatted"
                    timerHandler.postDelayed(this, 500L)
                }
            }
            pillTickRunnable = ticker
            timerHandler.post(ticker)
        } catch (_: Exception) {
        }
    }

    private fun removeFloatingPill() {
        pillTickRunnable?.let { timerHandler.removeCallbacks(it) }
        pillTickRunnable = null
        floatingPillContainer?.let { view ->
            try {
                windowManager?.removeView(view)
            } catch (_: Exception) {
            }
        }
        floatingPillContainer = null
    }

    private fun scheduleImmediateLock(pkg: String, appName: String, durationMillis: Long) {
        expiryRunnables[pkg]?.let { timerHandler.removeCallbacks(it) }

        val lockTask = Runnable {
            expiryRunnables.remove(pkg)
            removeFloatingPill()
            if (currentForegroundPkg == pkg) {
                performGlobalAction(GLOBAL_ACTION_HOME)
                timerHandler.postDelayed({
                    val intent = Intent(this, GatekeeperActivity::class.java).apply {
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP
                        )
                        putExtra("TARGET_PKG", pkg)
                        putExtra("TARGET_APP_NAME", appName)
                        putExtra("EXPIRED_PASS", true)
                    }
                    startActivity(intent)
                }, 260L)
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
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra("TARGET_PKG", pkg)
            putExtra("TARGET_APP_NAME", appName)
            putExtra("EXPIRED_PASS", false)
        }
        startActivity(intent)
    }

    override fun onInterrupt() {
        removeFloatingPill()
    }

    override fun onDestroy() {
        removeFloatingPill()
        expiryRunnables.values.forEach { timerHandler.removeCallbacks(it) }
        expiryRunnables.clear()
        GatekeeperEngine.onPassGranted = null
        super.onDestroy()
    }
}

class GatekeeperActivity : ComponentActivity() {

    private var activePkgState = mutableStateOf("")
    private var activeAppNameState = mutableStateOf("This App")
    private var isExpiredState = mutableStateOf(false)
    private var sessionNonce = mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        applyIntentExtras(intent)

        setContent {
            val targetPkg by activePkgState
            val appName by activeAppNameState
            val isExpiredPass by isExpiredState
            val nonce by sessionNonce

            GatekeeperScreen(
                targetPkg = targetPkg,
                appName = appName,
                isExpiredPass = isExpiredPass,
                sessionNonce = nonce,
                onDismissHome = {
                    val home = Intent(Intent.ACTION_MAIN).apply {
                        addCategory(Intent.CATEGORY_HOME)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK
                    }
                    startActivity(home)
                    finish()
                },
                onLaunchApp = { pkg ->
                    val launch = packageManager.getLaunchIntentForPackage(pkg)
                    if (launch != null) startActivity(launch)
                    finish()
                }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        applyIntentExtras(intent)
    }

    private fun applyIntentExtras(intent: Intent?) {
        activePkgState.value = intent?.getStringExtra("TARGET_PKG") ?: ""
        activeAppNameState.value = intent?.getStringExtra("TARGET_APP_NAME") ?: "This App"
        isExpiredState.value = intent?.getBooleanExtra("EXPIRED_PASS", false) ?: false
        sessionNonce.value += 1
    }
}

private data class GrantedPassState(
    val minutes: Int,
    val reason: String
)

@Composable
private fun GatekeeperScreen(
    targetPkg: String,
    appName: String,
    isExpiredPass: Boolean,
    sessionNonce: Int,
    onDismissHome: () -> Unit,
    onLaunchApp: (String) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var input by remember(sessionNonce) { mutableStateOf("") }
    var loading by remember(sessionNonce) { mutableStateOf(false) }
    var grantedPass by remember(sessionNonce) { mutableStateOf<GrantedPassState?>(null) }

    val initialPrompt = remember(sessionNonce, appName, isExpiredPass) {
        if (isExpiredPass) {
            val mins = GatekeeperEngine.getLastGrantedMinutes(targetPkg)
            val reason = GatekeeperEngine.getLastGrantedReason(targetPkg)
            val unit = if (mins == 1) "minute" else "minutes"
            if (reason.isNotBlank()) {
                "Your $mins $unit on $appName for \"$reason\" is over. Time to get back to studying."
            } else {
                "Your $mins $unit on $appName is over. Time to get back to studying."
            }
        } else {
            val recent = GatekeeperEngine.getRecentMemory(ctx)
            if (recent.contains(appName, ignoreCase = true) && !recent.startsWith("No prior")) {
                "Back on $appName again? Tell me what you actually need right now."
            } else {
                "$appName is paused. What's the plan right now?"
            }
        }
    }

    var messages by remember(sessionNonce) {
        mutableStateOf(listOf(false to initialPrompt))
    }

    LaunchedEffect(sessionNonce, isExpiredPass) {
        if (isExpiredPass) {
            val mins = GatekeeperEngine.getLastGrantedMinutes(targetPkg)
            val reason = GatekeeperEngine.getLastGrantedReason(targetPkg)
            val aiLine = GatekeeperEngine.generateExpiredMessage(ctx, appName, mins, reason)
            if (messages.size == 1 && !messages[0].first) {
                messages = listOf(false to aiLine)
            }
        }
    }

    val appIconBitmap = remember(targetPkg) {
        try {
            ctx.packageManager.getApplicationIcon(targetPkg).toBitmap(96, 96).asImageBitmap()
        } catch (_: Exception) {
            null
        }
    }

    LaunchedEffect(messages.size, loading, grantedPass) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    BackHandler { onDismissHome() }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF07090B)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Subtle, dark, continuously moving top aurora (deep blue, emerald green, violet)
            DarkMovingTopAurora(
                isExpiredPass = isExpiredPass,
                isGranted = grantedPass != null
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(horizontal = 18.dp)
            ) {
                Spacer(Modifier.height(10.dp))

                // Minimalistic Dark Top Bar matching reference design
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                ) {
                    // Top-left circular '✕' dismiss button
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1A1E22))
                            .border(1.dp, Color(0x1FFFFFFF), CircleShape)
                            .clickable { onDismissHome() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "✕",
                            color = Color(0xFFA1A8B0),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // Center pill: "Gatekeeper • Check In"
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xCC181D20))
                            .border(1.dp, Color(0x1FFFFFFF), RoundedCornerShape(999.dp))
                            .padding(horizontal = 18.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = if (isExpiredPass) "Gatekeeper • Time's Up" else "Gatekeeper • Check In",
                            color = Color(0xFFD0D6DC),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                Spacer(Modifier.height(4.dp))

                Text(
                    text = "$appName • ${if (isExpiredPass) "Locked" else GatekeeperEngine.getStrictness(ctx)}",
                    color = Color(0xFF7D858E),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )

                Spacer(Modifier.height(14.dp))

                // Chat stream + Interactive Pull Ticket Pass (never auto-opens until you pull/tap it!)
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(messages) { _, (isUser, text) ->
                        MinimalDarkChatBubble(isUser = isUser, text = text)
                    }

                    if (loading) {
                        item {
                            MinimalTypingDotsBubble()
                        }
                    }

                    grantedPass?.let { pass ->
                        item {
                            InteractivePullTicketPass(
                                appName = appName,
                                appIcon = appIconBitmap,
                                minutes = pass.minutes,
                                onUnlocked = {
                                    GatekeeperEngine.grantUnlock(
                                        targetPkg,
                                        appName,
                                        pass.minutes,
                                        pass.reason
                                    )
                                    onLaunchApp(targetPkg)
                                }
                            )
                        }
                    }
                }

                // Bottom Minimalist Pill Input Bar ("Reply to Gatekeeper" + circular ↑ button)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(top = 8.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF131619))
                            .border(1.dp, Color(0x22FFFFFF), RoundedCornerShape(999.dp))
                    ) {
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it },
                            placeholder = {
                                Text(
                                    text = "Reply to Gatekeeper",
                                    color = Color(0xFF6B727B),
                                    fontSize = 14.sp
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !loading,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color(0xFFE5E9ED),
                                unfocusedTextColor = Color(0xFFE5E9ED),
                                focusedBorderColor = Color.Transparent,
                                unfocusedBorderColor = Color.Transparent,
                                disabledBorderColor = Color.Transparent,
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                disabledContainerColor = Color.Transparent
                            )
                        )
                    }

                    val canSend = !loading && input.isNotBlank()
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(CircleShape)
                            .background(if (canSend) Color(0xFF284836) else Color(0xFF1A1E22))
                            .border(
                                1.dp,
                                if (canSend) Color(0xFF4ADE80) else Color(0x1FFFFFFF),
                                CircleShape
                            )
                            .clickable(enabled = canSend) {
                                val userMsg = input.trim()
                                input = ""
                                val updated = messages + (true to userMsg)
                                messages = updated
                                loading = true

                                val transcript = updated.joinToString("\n") { (u, m) ->
                                    if (u) "Kartik: $m" else "Threshold: $m"
                                }

                                scope.launch {
                                    val reply = GatekeeperEngine.evaluateIntent(
                                        ctx,
                                        appName,
                                        userMsg,
                                        transcript
                                    )
                                    loading = false
                                    messages = messages + (false to reply.message)
                                    if (reply.unlocked) {
                                        grantedPass = GrantedPassState(
                                            minutes = reply.grantMinutes,
                                            reason = userMsg
                                        )
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "↑",
                            color = if (canSend) Color.White else Color(0xFF6B727B),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

/**
 * Interactive Perforated Cream Ticket Pass matching the exact ticket layout:
 * Left stub ("PASS", large serif "10 min", app icon + name) + perforated tear line +
 * right pull stub ("PULL ->") that slides/tears open when pulled or tapped.
 */
@Composable
private fun InteractivePullTicketPass(
    appName: String,
    appIcon: androidx.compose.ui.graphics.ImageBitmap?,
    minutes: Int,
    onUnlocked: () -> Unit
) {
    val density = LocalDensity.current
    val maxPullPx = with(density) { 88.dp.toPx() }
    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    var unlockedTriggered by remember { mutableStateOf(false) }

    val animatedOffsetPx by animateFloatAsState(
        targetValue = dragOffsetPx,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "ticketPullOffset"
    )

    val creamPaper = Color(0xFFF3EFE2)
    val warmInk = Color(0xFF1A1916)
    val mutedInk = Color(0xFF7A7365)
    val cutoutBg = Color(0xFF07090B)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(136.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left Main Ticket Body
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp, topEnd = 10.dp, bottomEnd = 10.dp))
                    .background(creamPaper)
            ) {
                // Left edge circular ticket punch notch
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset(x = (-8).dp)
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(cutoutBg)
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 22.dp, end = 16.dp, top = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "PASS",
                            color = mutedInk,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.6.sp
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (appIcon != null) {
                                Image(
                                    bitmap = appIcon,
                                    contentDescription = appName,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                )
                            }
                            Text(
                                text = appName,
                                color = mutedInk,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    Text(
                        text = "$minutes min",
                        color = warmInk,
                        fontSize = 42.sp,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = (-1).sp
                    )
                }
            }

            // Vertical Perforated Tear Line
            Canvas(
                modifier = Modifier
                    .width(2.dp)
                    .fillMaxHeight()
                    .padding(vertical = 10.dp)
            ) {
                drawLine(
                    color = Color(0xFF9C9484),
                    start = Offset(size.width / 2f, 0f),
                    end = Offset(size.width / 2f, size.height),
                    strokeWidth = 3f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                )
            }

            // Right Draggable / Tappable "PULL ->" Stub
            Box(
                modifier = Modifier
                    .offset { IntOffset(animatedOffsetPx.roundToInt(), 0) }
                    .width(96.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp, topEnd = 20.dp, bottomEnd = 20.dp))
                    .background(creamPaper)
                    .draggable(
                        orientation = Orientation.Horizontal,
                        state = rememberDraggableState { delta ->
                            if (!unlockedTriggered) {
                                dragOffsetPx = (dragOffsetPx + delta).coerceIn(0f, maxPullPx)
                                if (dragOffsetPx >= maxPullPx * 0.72f) {
                                    unlockedTriggered = true
                                    onUnlocked()
                                }
                            }
                        },
                        onDragStopped = {
                            if (!unlockedTriggered) {
                                dragOffsetPx = 0f
                            }
                        }
                    )
                    .clickable {
                        if (!unlockedTriggered) {
                            unlockedTriggered = true
                            dragOffsetPx = maxPullPx
                            onUnlocked()
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "PULL",
                        color = mutedInk,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp
                    )
                    Text(
                        text = "→",
                        color = warmInk,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Subtle dark instruction bar underneath ticket
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp)
                .clip(RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp))
                .background(Color(0xFF131619))
                .border(
                    1.dp,
                    Color(0x1AFFFFFF),
                    RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp)
                )
                .padding(vertical = 9.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Slide or pull tab to unlock $appName",
                color = Color(0xFF8C949E),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

/**
 * Dark, moody, continuously moving top-half aurora blending deep emerald green,
 * midnight blue, and subtle violet—leaving the lower screen pitch dark.
 */
@Composable
private fun DarkMovingTopAurora(isExpiredPass: Boolean, isGranted: Boolean) {
    val infinite = rememberInfiniteTransition(label = "darkTopAurora")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "auroraPhase"
    )
    val breathe by infinite.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.16f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "auroraBreathe"
    )

    val emeraldGlow = when {
        isExpiredPass -> Color(0x3D991B1B)
        isGranted -> Color(0x47065F46)
        else -> Color(0x42065F46) // Deep dark forest emerald
    }
    val midnightBlueGlow = when {
        isExpiredPass -> Color(0x387F1D1D)
        isGranted -> Color(0x3D1E3A8A)
        else -> Color(0x471E3A8A) // Dark midnight sapphire blue
    }
    val darkPurpleGlow = when {
        isExpiredPass -> Color(0x2E881337)
        isGranted -> Color(0x333B0764)
        else -> Color(0x3D4C1D95) // Deep nocturnal violet-purple
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        drawRect(color = Color(0xFF07090B))

        // Sweeping Dark Blue Lobe (Top-Left to Center)
        val blueCenter = Offset(
            x = w * (0.26f + 0.22f * cos(phase)),
            y = h * (0.08f + 0.05f * sin(phase))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(midnightBlueGlow, midnightBlueGlow.copy(alpha = 0.14f), Color.Transparent),
                center = blueCenter,
                radius = w * 0.78f * breathe
            ),
            radius = w * 0.78f * breathe,
            center = blueCenter
        )

        // Sweeping Dark Emerald-Green Lobe (Top-Right to Center)
        val greenCenter = Offset(
            x = w * (0.74f - 0.22f * cos(phase)),
            y = h * (0.11f + 0.06f * sin(phase * 1.2f))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(emeraldGlow, emeraldGlow.copy(alpha = 0.14f), Color.Transparent),
                center = greenCenter,
                radius = w * 0.80f * breathe
            ),
            radius = w * 0.80f * breathe,
            center = greenCenter
        )

        // Sweeping Dark Violet-Purple Lobe (Upper-Mid Ribbon)
        val purpleCenter = Offset(
            x = w * (0.50f + 0.26f * sin(phase)),
            y = h * (0.18f - 0.05f * cos(phase))
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(darkPurpleGlow, Color.Transparent),
                center = purpleCenter,
                radius = w * 0.74f
            ),
            radius = w * 0.74f,
            center = purpleCenter
        )

        // Smooth fade to pure dark obsidian below 45% height
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Transparent,
                    Color(0xCC07090B),
                    Color(0xFF07090B)
                ),
                startY = h * 0.18f,
                endY = h * 0.52f
            )
        )
    }
}

@Composable
private fun MinimalDarkChatBubble(isUser: Boolean, text: String) {
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }

    AnimatedVisibility(
        visible = appeared,
        enter = fadeIn(tween(260)) + slideInVertically(
            animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f),
            initialOffsetY = { 32 }
        )
    ) {
        val shape = RoundedCornerShape(22.dp)
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = 315.dp)
                    .clip(shape)
                    .background(
                        if (isUser) Color(0xFF21402F) else Color(0xFF15181C)
                    )
                    .border(
                        width = 1.dp,
                        color = if (isUser) Color(0x2686EFAC) else Color(0x14FFFFFF),
                        shape = shape
                    )
                    .padding(horizontal = 18.dp, vertical = 13.dp)
            ) {
                Text(
                    text = text,
                    color = Color(0xFFECEFF2),
                    fontSize = 15.sp,
                    lineHeight = 21.sp
                )
            }
        }
    }
}

@Composable
private fun MinimalTypingDotsBubble() {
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
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF15181C))
            .border(1.dp, Color(0x14FFFFFF), RoundedCornerShape(20.dp))
            .padding(horizontal = 16.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf(dot1, dot2, dot3).forEach { alpha ->
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .alpha(alpha)
                    .clip(CircleShape)
                    .background(Color(0xFF8C949E))
            )
        }
    }
}
