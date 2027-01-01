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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
            1. Be perceptive, adaptive, and natural—like an intelligent friend who remembers everything you've talked about today. Keep replies concise (1-3 short sentences).
            2. React directly to Kartik's specific excuse and his recent check-in history. If he used a similar excuse earlier, bounced between apps, or just had a timed pass expire, bring up that exact detail naturally.
            3. Do NOT repeat the same catchphrases or mention "AIIMS Rishikesh" in every reply—only bring it up occasionally when it fits naturally or when he really needs a reality check. Vary your tone, humor, and pushback every time.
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

            val finalMsg = cleanReply.ifBlank {
                if (minutes > 0) "Pass granted for $minutes min." else "Stay locked in."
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

            Write ONE punchy, natural closing check-in line (1-2 short sentences) acknowledging that his $grantedMinutes $unit for that specific excuse is up, asking if he wrapped it up or nudging him back to work. Vary your phrasing—do not use clichés or repeat the same phrase every time. Output ONLY the message text, no tags.
        """.trimIndent()

        try {
            val endpoint = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=$apiKey")
            val conn = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                doOutput = true
                connectTimeout = 8_000
                readTimeout = 10_000
            }

            val payload = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                }))
            }

            conn.outputStream.use { os ->
                os.write(payload.toString().toByteArray(Charsets.UTF_8))
            }

            if (conn.responseCode !in 200..299) return@withContext fallback
            val body = conn.inputStream?.bufferedReader()?.use { it.readText() } ?: return@withContext fallback
            val text = JSONObject(body)
                .getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")
                .trim()

            text.ifBlank { fallback }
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
    var grantedMinutes by remember(sessionNonce) { mutableStateOf<Int?>(null) }
    var liveCountdownSec by remember(sessionNonce) { mutableStateOf(0) }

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

    LaunchedEffect(messages.size, loading, grantedMinutes) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    LaunchedEffect(grantedMinutes) {
        val mins = grantedMinutes ?: return@LaunchedEffect
        liveCountdownSec = mins * 60
        for (tick in 1..3) {
            delay(1000L)
            liveCountdownSec = (liveCountdownSec - 1).coerceAtLeast(0)
        }
        onLaunchApp(targetPkg)
    }

    BackHandler { onDismissHome() }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF07090F)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            GeminiAuraBackground(isExpiredPass = isExpiredPass, isGranted = grantedMinutes != null)

            // Outer column uses ONLY statusBarsPadding() — never imePadding() — so the header stays locked at top
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp)
            ) {
                Spacer(Modifier.height(14.dp))

                // Pinned Top Header Card
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xB3121624))
                        .border(
                            1.dp,
                            Brush.horizontalGradient(
                                listOf(
                                    Color(0x6660A5FA),
                                    Color(0x66C084FC),
                                    Color(0x66F472B6)
                                )
                            ),
                            RoundedCornerShape(22.dp)
                        )
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (appIconBitmap != null) {
                        Image(
                            bitmap = appIconBitmap,
                            contentDescription = appName,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF1E293B)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = appName.take(1).uppercase(),
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isExpiredPass) Color(0xFFFB7185) else Color(0xFF60A5FA)
                                    )
                            )
                            Text(
                                text = if (isExpiredPass) "TIME'S UP • PASS EXPIRED" else "THRESHOLD AI GATEKEEPER",
                                color = if (isExpiredPass) Color(0xFFFDA4AF) else Color(0xFF93C5FD),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.1.sp
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = appName,
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (isExpiredPass) Color(0x33F43F5E) else Color(0x333B82F6),
                        border = BorderStroke(
                            1.dp,
                            if (isExpiredPass) Color(0x66FB7185) else Color(0x6660A5FA)
                        )
                    ) {
                        Text(
                            text = if (isExpiredPass) "Locked" else GatekeeperEngine.getStrictness(ctx),
                            color = if (isExpiredPass) Color(0xFFFDA4AF) else Color(0xFFBFDBFE),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                // Flexible Chat Area shrinks smoothly above keyboard while keeping top header fixed
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    itemsIndexed(messages) { _, (isUser, text) ->
                        AnimatedChatBubble(isUser = isUser, text = text)
                    }

                    if (loading) {
                        item {
                            TypingDotsBubble()
                        }
                    }

                    grantedMinutes?.let { mins ->
                        item {
                            PassGrantedCard(
                                appName = appName,
                                totalMinutes = mins,
                                remainingSeconds = liveCountdownSec
                            )
                        }
                    }
                }

                // Only the bottom composer dock rides above the IME keyboard
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(top = 8.dp, bottom = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it },
                            placeholder = {
                                Text(
                                    if (isExpiredPass) "Done, or need another minute?" else "State your specific reason...",
                                    color = Color(0xFF94A3B8)
                                )
                            },
                            modifier = Modifier.weight(1f),
                            enabled = !loading && grantedMinutes == null,
                            shape = RoundedCornerShape(18.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = Color(0xFFA78BFA),
                                unfocusedBorderColor = Color(0x4D64748B),
                                focusedContainerColor = Color(0xCC111625),
                                unfocusedContainerColor = Color(0xB3111625)
                            )
                        )
                        Spacer(Modifier.width(10.dp))
                        Button(
                            enabled = !loading && grantedMinutes == null && input.isNotBlank(),
                            shape = RoundedCornerShape(18.dp),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF6366F1)
                            ),
                            onClick = {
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
                                        GatekeeperEngine.grantUnlock(
                                            targetPkg,
                                            appName,
                                            reply.grantMinutes,
                                            userMsg
                                        )
                                        grantedMinutes = reply.grantMinutes
                                    }
                                }
                            }
                        ) {
                            Text("Ask", fontWeight = FontWeight.Bold)
                        }
                    }

                    TextButton(
                        onClick = { onDismissHome() },
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(top = 2.dp)
                    ) {
                        Text(
                            text = "Never mind, go back to studying",
                            color = Color(0xFFCBD5E1),
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GeminiAuraBackground(isExpiredPass: Boolean, isGranted: Boolean) {
    val infinite = rememberInfiniteTransition(label = "aura")
    val angle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "auraAngle"
    )
    val pulse by infinite.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "auraPulse"
    )

    val c1 = when {
        isGranted -> Color(0x5510B981)
        isExpiredPass -> Color(0x55F43F5E)
        else -> Color(0x553B82F6)
    }
    val c2 = when {
        isGranted -> Color(0x4406B6D4)
        isExpiredPass -> Color(0x44FB923C)
        else -> Color(0x558B5CF6)
    }
    val c3 = when {
        isGranted -> Color(0x3334D399)
        isExpiredPass -> Color(0x33E11D48)
        else -> Color(0x44EC4899)
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c1, Color.Transparent),
                center = Offset(
                    x = w * (0.28f + 0.14f * cos(angle)),
                    y = h * (0.22f + 0.08f * sin(angle))
                ),
                radius = w * 0.75f * pulse
            ),
            radius = w * 0.75f * pulse,
            center = Offset(
                x = w * (0.28f + 0.14f * cos(angle)),
                y = h * (0.22f + 0.08f * sin(angle))
            )
        )

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c2, Color.Transparent),
                center = Offset(
                    x = w * (0.76f - 0.14f * cos(angle)),
                    y = h * (0.48f + 0.10f * sin(angle))
                ),
                radius = w * 0.80f * pulse
            ),
            radius = w * 0.80f * pulse,
            center = Offset(
                x = w * (0.76f - 0.14f * cos(angle)),
                y = h * (0.48f + 0.10f * sin(angle))
            )
        )

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c3, Color.Transparent),
                center = Offset(
                    x = w * (0.45f + 0.15f * sin(angle)),
                    y = h * (0.82f - 0.06f * cos(angle))
                ),
                radius = w * 0.70f
            ),
            radius = w * 0.70f,
            center = Offset(
                x = w * (0.45f + 0.15f * sin(angle)),
                y = h * (0.82f - 0.06f * cos(angle))
            )
        )
    }
}

@Composable
private fun AnimatedChatBubble(isUser: Boolean, text: String) {
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }

    AnimatedVisibility(
        visible = appeared,
        enter = fadeIn(tween(300)) + slideInVertically(
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMediumLow
            ),
            initialOffsetY = { 48 }
        ) + scaleIn(
            initialScale = 0.94f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy)
        )
    ) {
        val bubbleShape = RoundedCornerShape(
            topStart = 20.dp,
            topEnd = 20.dp,
            bottomStart = if (isUser) 20.dp else 6.dp,
            bottomEnd = if (isUser) 6.dp else 20.dp
        )

        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = 330.dp)
                    .clip(bubbleShape)
                    .background(
                        if (isUser) {
                            Brush.horizontalGradient(
                                listOf(Color(0xFF2563EB), Color(0xFF6366F1))
                            )
                        } else {
                            Brush.horizontalGradient(
                                listOf(Color(0xCC161B2E), Color(0xCC1E1B36))
                            )
                        }
                    )
                    .border(
                        width = 1.dp,
                        color = if (isUser) Color(0x8093C5FD) else Color(0x4D8B5CF6),
                        shape = bubbleShape
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(
                    text = text,
                    color = Color.White,
                    fontSize = 15.sp,
                    lineHeight = 21.sp
                )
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
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xCC161B2E))
            .border(1.dp, Color(0x4D8B5CF6), RoundedCornerShape(20.dp))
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
                    .background(Color(0xFFA78BFA))
            )
        }
    }
}

@Composable
private fun PassGrantedCard(appName: String, totalMinutes: Int, remainingSeconds: Int) {
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }

    val mins = remainingSeconds / 60
    val secs = remainingSeconds % 60
    val timerText = String.format(Locale.getDefault(), "%02d:%02d", mins, secs)

    AnimatedVisibility(
        visible = appeared,
        enter = fadeIn(tween(300)) + scaleIn(
            initialScale = 0.90f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy)
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = Color(0xD90A2922),
            border = BorderStroke(
                1.5.dp,
                Brush.horizontalGradient(listOf(Color(0xFF10B981), Color(0xFF38BDF8)))
            )
        ) {
            Row(
                modifier = Modifier.padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "PASS GRANTED • $totalMinutes MIN",
                        color = Color(0xFF34D399),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.1.sp
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Opening $appName with live countdown pill",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(Modifier.width(12.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF064E3B),
                    border = BorderStroke(1.dp, Color(0xFF34D399))
                ) {
                    Text(
                        text = timerText,
                        color = Color(0xFF6EE7B7),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}
