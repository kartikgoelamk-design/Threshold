package com.ferhatozcelik.jetpackcomposetemplate.ui.activitys

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.ferhatozcelik.jetpackcomposetemplate.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.util.Locale
import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(
                OVERRIDE_TRANSITION_OPEN,
                android.R.anim.fade_in,
                android.R.anim.fade_out
            )
            overrideActivityTransition(
                OVERRIDE_TRANSITION_CLOSE,
                android.R.anim.fade_in,
                android.R.anim.fade_out
            )
        }
        setContent {
            ThresholdDashboardApp()
        }
    }
}

private val IosSpringSpec = spring<Float>(
    dampingRatio = 0.82f,
    stiffness = 380f
)

private fun Modifier.iosBounceClick(
    enabled: Boolean = true,
    scaleDown: Float = 0.95f,
    onClick: () -> Unit
): Modifier = composed {
    var isPressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) scaleDown else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 500f),
        label = "iosPressScale"
    )

    this
        .scale(scale)
        .pointerInput(enabled) {
            if (!enabled) return@pointerInput
            detectTapGestures(
                onPress = {
                    isPressed = true
                    val released = tryAwaitRelease()
                    isPressed = false
                    if (released) onClick()
                }
            )
        }
}

private fun Modifier.iosDashGlass(
    shape: Shape,
    tint: Color = Color(0x80101626),
    borderColors: List<Color> = listOf(
        Color(0x59FFFFFF),
        Color(0x26A78BFA),
        Color(0x3338BDF8)
    )
): Modifier = this
    .clip(shape)
    .background(tint)
    .background(
        Brush.verticalGradient(
            colors = listOf(
                Color(0x26FFFFFF),
                Color(0x05FFFFFF),
                Color(0x1293C5FD)
            )
        )
    )
    .border(
        width = 1.dp,
        brush = Brush.linearGradient(colors = borderColors),
        shape = shape
    )

private object FocusJourneyStore {
    private const val PREFS = "threshold_prefs"
    private const val KEY_TOTAL_FOCUS_SEC = "total_focus_seconds"
    private const val KEY_SELECTED_WORLD = "selected_world_index"
    private const val KEY_SESSION_PRESET_MIN = "session_preset_minutes"
    private const val KEY_TIMER_RUNNING = "timer_is_running"
    private const val KEY_LAST_TICK_ELAPSED = "timer_last_tick_elapsed"
    private const val KEY_SESSION_REMAINING = "timer_session_remaining_sec"

    const val SECONDS_PER_WORLD = 12 * 3600L

    fun getTotalFocusSeconds(ctx: Context): Long =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_TOTAL_FOCUS_SEC, 0L)

    fun addFocusSeconds(ctx: Context, deltaSec: Long): Long {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val updated = (prefs.getLong(KEY_TOTAL_FOCUS_SEC, 0L) + deltaSec).coerceAtLeast(0L)
        prefs.edit().putLong(KEY_TOTAL_FOCUS_SEC, updated).apply()
        return updated
    }

    fun getSelectedWorld(ctx: Context): Int =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_SELECTED_WORLD, 0)

    fun setSelectedWorld(ctx: Context, index: Int) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_SELECTED_WORLD, index).apply()
    }

    fun getPresetMinutes(ctx: Context): Int =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_SESSION_PRESET_MIN, 50)

    fun setPresetMinutes(ctx: Context, mins: Int) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_SESSION_PRESET_MIN, mins).apply()
    }

    fun saveTimerState(ctx: Context, running: Boolean, remainingSec: Int) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_TIMER_RUNNING, running)
            .putInt(KEY_SESSION_REMAINING, remainingSec)
            .putLong(KEY_LAST_TICK_ELAPSED, SystemClock.elapsedRealtime())
            .apply()
    }

    fun syncBackgroundElapsed(ctx: Context): Triple<Boolean, Int, Long> {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val running = prefs.getBoolean(KEY_TIMER_RUNNING, false)
        val defaultRem = getPresetMinutes(ctx) * 60
        var remaining = prefs.getInt(KEY_SESSION_REMAINING, defaultRem)
        var totalFocus = getTotalFocusSeconds(ctx)

        if (running) {
            val lastElapsed = prefs.getLong(KEY_LAST_TICK_ELAPSED, SystemClock.elapsedRealtime())
            val nowElapsed = SystemClock.elapsedRealtime()
            val deltaSec = ((nowElapsed - lastElapsed) / 1000L).coerceAtLeast(0L)

            if (deltaSec > 0L) {
                val creditedSec = deltaSec.coerceAtMost(remaining.toLong())
                totalFocus = addFocusSeconds(ctx, creditedSec)
                remaining = (remaining - creditedSec.toInt()).coerceAtLeast(0)

                val stillRunning = remaining > 0
                if (!stillRunning) {
                    remaining = defaultRem
                }
                saveTimerState(ctx, stillRunning, remaining)
                return Triple(stillRunning, remaining, totalFocus)
            }
        }
        return Triple(running, remaining, totalFocus)
    }
}

private data class WorldMilestone(
    val altitudeMeters: Int,
    val title: String,
    val fraction: Float
)

private data class SceneryWorld(
    val index: Int,
    val name: String,
    val drawableRes: Int,
    val accent: Color,
    val trailColor: Color,
    val milestones: List<WorldMilestone>,
    val normalizedPath: List<Pair<Float, Float>>
)

// Converts 16:10 full-screen tablet screenshot coordinates (sx, sy) directly into 16:9 image space
private fun screenToImage16x9(sx: Float, sy: Float): Pair<Float, Float> {
    val cropRatio = (16f / 9f) / (16f / 10f) // 1.11111f
    val offsetX = (1f - cropRatio) / 2f      // -0.05555f
    val nx = ((sx - offsetX) / cropRatio).coerceIn(0f, 1f)
    return nx to sy
}

private val SCENERY_WORLDS = listOf(
    SceneryWorld(
        index = 0,
        name = "Sea to Summit",
        drawableRes = R.drawable.world_1_sea_to_summit,
        accent = Color(0xFF38BDF8),
        trailColor = Color(0xFFFDE047),
        milestones = listOf(
            WorldMilestone(0, "RIVER MOUTH", 0.0f),
            WorldMilestone(340, "LOWER LAKE", 0.30f),
            WorldMilestone(1850, "WEST RIDGE", 0.66f),
            WorldMilestone(2960, "PEAK 1", 1.0f)
        ),
        // Measured directly in screen-space from 18598.jpg and converted via screenToImage16x9
        normalizedPath = listOf(
            screenToImage16x9(0.138f, 0.448f), // River Mouth 0 M dot
            screenToImage16x9(0.168f, 0.452f),
            screenToImage16x9(0.198f, 0.465f),
            screenToImage16x9(0.214f, 0.486f),
            screenToImage16x9(0.212f, 0.510f),
            screenToImage16x9(0.192f, 0.532f),
            screenToImage16x9(0.162f, 0.554f),
            screenToImage16x9(0.130f, 0.578f),
            screenToImage16x9(0.104f, 0.606f),
            screenToImage16x9(0.095f, 0.638f),
            screenToImage16x9(0.104f, 0.672f),
            screenToImage16x9(0.128f, 0.704f),
            screenToImage16x9(0.162f, 0.732f),
            screenToImage16x9(0.205f, 0.754f),
            screenToImage16x9(0.256f, 0.768f), // Lower Lake 340 M dot
            screenToImage16x9(0.302f, 0.764f),
            screenToImage16x9(0.344f, 0.752f),
            screenToImage16x9(0.368f, 0.734f),
            screenToImage16x9(0.354f, 0.712f),
            screenToImage16x9(0.345f, 0.688f),
            screenToImage16x9(0.362f, 0.672f),
            screenToImage16x9(0.394f, 0.680f),
            screenToImage16x9(0.426f, 0.702f),
            screenToImage16x9(0.464f, 0.706f),
            screenToImage16x9(0.502f, 0.692f),
            screenToImage16x9(0.532f, 0.666f),
            screenToImage16x9(0.544f, 0.634f),
            screenToImage16x9(0.532f, 0.602f),
            screenToImage16x9(0.525f, 0.568f), // West Ridge 1,850 M dot
            screenToImage16x9(0.542f, 0.540f),
            screenToImage16x9(0.574f, 0.520f),
            screenToImage16x9(0.614f, 0.506f),
            screenToImage16x9(0.648f, 0.484f),
            screenToImage16x9(0.662f, 0.452f),
            screenToImage16x9(0.666f, 0.418f),
            screenToImage16x9(0.684f, 0.400f),
            screenToImage16x9(0.718f, 0.396f),
            screenToImage16x9(0.748f, 0.380f),
            screenToImage16x9(0.766f, 0.352f),
            screenToImage16x9(0.770f, 0.318f),
            screenToImage16x9(0.756f, 0.286f),
            screenToImage16x9(0.748f, 0.256f),
            screenToImage16x9(0.762f, 0.222f),
            screenToImage16x9(0.780f, 0.186f),
            screenToImage16x9(0.793f, 0.152f),
            screenToImage16x9(0.799f, 0.126f)  // Peak 1 2,960 M dot
        )
    ),
    SceneryWorld(
        index = 1,
        name = "Night Climb",
        drawableRes = R.drawable.world_2_night_climb,
        accent = Color(0xFFC084FC),
        trailColor = Color(0xFFE879F9),
        milestones = listOf(
            WorldMilestone(2960, "CLOUDLINE CAMP", 0.0f),
            WorldMilestone(3720, "STARLIGHT LEDGE", 0.34f),
            WorldMilestone(4480, "FROST PASS", 0.68f),
            WorldMilestone(5230, "PEAK 2", 1.0f)
        ),
        // Measured directly in screen-space from 18596.jpg and converted via screenToImage16x9
        normalizedPath = listOf(
            screenToImage16x9(0.248f, 0.865f), // Cloudline Camp 2,960 M
            screenToImage16x9(0.305f, 0.858f),
            screenToImage16x9(0.365f, 0.844f),
            screenToImage16x9(0.422f, 0.822f),
            screenToImage16x9(0.474f, 0.792f),
            screenToImage16x9(0.512f, 0.758f),
            screenToImage16x9(0.514f, 0.728f),
            screenToImage16x9(0.486f, 0.696f),
            screenToImage16x9(0.456f, 0.664f),
            screenToImage16x9(0.448f, 0.630f), // Starlight Ledge 3,720 M
            screenToImage16x9(0.482f, 0.602f),
            screenToImage16x9(0.530f, 0.576f),
            screenToImage16x9(0.580f, 0.548f),
            screenToImage16x9(0.624f, 0.516f),
            screenToImage16x9(0.654f, 0.480f),
            screenToImage16x9(0.658f, 0.446f), // Frost Pass 4,480 M
            screenToImage16x9(0.628f, 0.418f),
            screenToImage16x9(0.610f, 0.396f),
            screenToImage16x9(0.642f, 0.370f),
            screenToImage16x9(0.664f, 0.344f),
            screenToImage16x9(0.638f, 0.316f),
            screenToImage16x9(0.622f, 0.292f),
            screenToImage16x9(0.646f, 0.264f),
            screenToImage16x9(0.636f, 0.232f),
            screenToImage16x9(0.628f, 0.198f),
            screenToImage16x9(0.639f, 0.165f)  // Peak 2 5,230 M
        )
    ),
    SceneryWorld(
        index = 2,
        name = "Golden Ridge",
        drawableRes = R.drawable.world_3_golden_ridge,
        accent = Color(0xFFFBBF24),
        trailColor = Color(0xFFFDE047),
        milestones = listOf(
            WorldMilestone(5230, "SUNSET COL", 0.0f),
            WorldMilestone(6180, "AMBER CREST", 0.34f),
            WorldMilestone(7140, "SKYWARD SPINE", 0.68f),
            WorldMilestone(8163, "SUMMIT", 1.0f)
        ),
        // Measured directly in screen-space from 18594.jpg and converted via screenToImage16x9
        normalizedPath = listOf(
            screenToImage16x9(0.296f, 0.845f), // Sunset Col 5,230 M
            screenToImage16x9(0.336f, 0.822f),
            screenToImage16x9(0.378f, 0.802f),
            screenToImage16x9(0.418f, 0.778f),
            screenToImage16x9(0.452f, 0.748f),
            screenToImage16x9(0.478f, 0.712f),
            screenToImage16x9(0.496f, 0.674f),
            screenToImage16x9(0.508f, 0.636f),
            screenToImage16x9(0.516f, 0.602f), // Amber Crest 6,180 M
            screenToImage16x9(0.526f, 0.566f),
            screenToImage16x9(0.544f, 0.540f),
            screenToImage16x9(0.582f, 0.528f),
            screenToImage16x9(0.620f, 0.512f),
            screenToImage16x9(0.652f, 0.484f),
            screenToImage16x9(0.674f, 0.448f),
            screenToImage16x9(0.682f, 0.412f), // Skyward Spine 7,140 M
            screenToImage16x9(0.694f, 0.372f),
            screenToImage16x9(0.708f, 0.328f),
            screenToImage16x9(0.720f, 0.282f),
            screenToImage16x9(0.729f, 0.236f),
            screenToImage16x9(0.734f, 0.194f),
            screenToImage16x9(0.735f, 0.160f)  // Summit 8,163 M
        )
    )
)

private data class InstalledAppItem(
    val packageName: String,
    val label: String
)

private fun computeContinuousAltitude(world: SceneryWorld, progressInWorld: Float): Float {
    val p = progressInWorld.coerceIn(0f, 1f)
    val ms = world.milestones
    if (p <= 0f) return ms.first().altitudeMeters.toFloat()
    if (p >= 1f) return ms.last().altitudeMeters.toFloat()

    for (i in 0 until ms.lastIndex) {
        val start = ms[i]
        val end = ms[i + 1]
        if (p in start.fraction..end.fraction) {
            val span = (end.fraction - start.fraction).coerceAtLeast(0.0001f)
            val localT = ((p - start.fraction) / span).coerceIn(0f, 1f)
            return start.altitudeMeters + (end.altitudeMeters - start.altitudeMeters) * localT
        }
    }
    return ms.last().altitudeMeters.toFloat()
}

private fun formatMeters(meters: Int): String =
    NumberFormat.getIntegerInstance(Locale.US).format(meters) + " M"

@Composable
private fun ThresholdDashboardApp() {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current

    var selectedTab by remember { mutableIntStateOf(0) }
    var isFullScreen by remember { mutableStateOf(false) }
    var serviceEnabled by remember { mutableStateOf(isAccessibilityServiceEnabled(ctx)) }

    val initialSync = remember { FocusJourneyStore.syncBackgroundElapsed(ctx) }
    var isTimerRunning by remember { mutableStateOf(initialSync.first) }
    var sessionRemainingSec by remember { mutableIntStateOf(initialSync.second) }
    var totalFocusSeconds by remember { mutableLongStateOf(initialSync.third) }

    var subSecondFraction by remember { mutableFloatStateOf(0f) }
    var previewProgressOverride by remember { mutableStateOf<Float?>(null) }

    var selectedWorldIndex by remember { mutableIntStateOf(FocusJourneyStore.getSelectedWorld(ctx)) }
    var presetMinutes by remember { mutableIntStateOf(FocusJourneyStore.getPresetMinutes(ctx)) }
    var brownNoiseEnabled by remember { mutableStateOf(false) }

    var apiKey by remember { mutableStateOf(GatekeeperEngine.getApiKey(ctx)) }
    var goalText by remember { mutableStateOf(GatekeeperEngine.getGoal(ctx)) }
    var strictness by remember { mutableStateOf(GatekeeperEngine.getStrictness(ctx)) }
    var blockedPackages by remember { mutableStateOf(GatekeeperEngine.getBlockedPackages(ctx)) }
    var installedApps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var savedBanner by remember { mutableStateOf(false) }

    LaunchedEffect(isFullScreen) {
        val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        if (isFullScreen) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                serviceEnabled = isAccessibilityServiceEnabled(ctx)
                blockedPackages = GatekeeperEngine.getBlockedPackages(ctx)

                val prevWorld = (totalFocusSeconds / FocusJourneyStore.SECONDS_PER_WORLD).toInt()
                val synced = FocusJourneyStore.syncBackgroundElapsed(ctx)
                isTimerRunning = synced.first
                sessionRemainingSec = synced.second
                totalFocusSeconds = synced.third

                val newWorld = (totalFocusSeconds / FocusJourneyStore.SECONDS_PER_WORLD).toInt()
                if (newWorld > prevWorld && newWorld in 0..2) {
                    selectedWorldIndex = newWorld
                    FocusJourneyStore.setSelectedWorld(ctx, newWorld)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        installedApps = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            pm.queryIntentActivities(mainIntent, 0)
                .mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == ctx.packageName) return@mapNotNull null
                    val label = info.loadLabel(pm)?.toString() ?: pkg
                    InstalledAppItem(pkg, label)
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase(Locale.getDefault()) }
        }
    }

    LaunchedEffect(isTimerRunning) {
        if (!isTimerRunning) {
            subSecondFraction = 0f
            return@LaunchedEffect
        }
        var lastSecondElapsed = SystemClock.elapsedRealtime()
        while (isActive && isTimerRunning && sessionRemainingSec > 0) {
            val now = SystemClock.elapsedRealtime()
            val dtMs = (now - lastSecondElapsed).coerceAtLeast(0L)
            if (dtMs >= 1000L) {
                val wholeSecs = (dtMs / 1000L).toInt().coerceAtMost(sessionRemainingSec)
                lastSecondElapsed += wholeSecs * 1000L
                subSecondFraction = ((now - lastSecondElapsed) / 1000f).coerceIn(0f, 0.99f)

                sessionRemainingSec = (sessionRemainingSec - wholeSecs).coerceAtLeast(0)
                val prevWorldUnlocked = (totalFocusSeconds / FocusJourneyStore.SECONDS_PER_WORLD).toInt()
                totalFocusSeconds = FocusJourneyStore.addFocusSeconds(ctx, wholeSecs.toLong())

                val newWorldUnlocked = (totalFocusSeconds / FocusJourneyStore.SECONDS_PER_WORLD).toInt()
                if (newWorldUnlocked > prevWorldUnlocked && newWorldUnlocked in 0..2) {
                    selectedWorldIndex = newWorldUnlocked
                    FocusJourneyStore.setSelectedWorld(ctx, newWorldUnlocked)
                }

                if (sessionRemainingSec <= 0) {
                    isTimerRunning = false
                    subSecondFraction = 0f
                    sessionRemainingSec = presetMinutes * 60
                }
                FocusJourneyStore.saveTimerState(ctx, isTimerRunning, sessionRemainingSec)
            } else {
                subSecondFraction = (dtMs / 1000f).coerceIn(0f, 0.99f)
            }
            delay(32L)
        }
    }

    LaunchedEffect(isTimerRunning, brownNoiseEnabled) {
        if (!isTimerRunning || !brownNoiseEnabled) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            val sampleRate = 22050
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            val buffer = ShortArray(minBuf / 2)
            val rng = Random()
            var lastOut = 0.0

            try {
                track.play()
                while (isActive) {
                    for (i in buffer.indices) {
                        val white = rng.nextDouble() * 2.0 - 1.0
                        lastOut = (lastOut + (0.02 * white)) / 1.02
                        val sample = (lastOut * 11000.0).toInt().coerceIn(-32767, 32767)
                        buffer[i] = sample.toShort()
                    }
                    track.write(buffer, 0, buffer.size)
                }
            } catch (_: Exception) {
            } finally {
                try {
                    track.stop()
                    track.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    val unlockedWorldMax = 2
    val exactTotalFocusFloat = totalFocusSeconds.toFloat() + subSecondFraction

    if (isFullScreen) {
        BackHandler { isFullScreen = false }
    }

    AnimatedContent(
        targetState = isFullScreen,
        transitionSpec = {
            if (targetState) {
                (fadeIn(tween(340, easing = FastOutSlowInEasing)) +
                    scaleIn(initialScale = 0.92f, animationSpec = IosSpringSpec))
                    .togetherWith(fadeOut(tween(240)))
            } else {
                (fadeIn(tween(300)) +
                    scaleIn(initialScale = 1.04f, animationSpec = IosSpringSpec))
                    .togetherWith(
                        fadeOut(tween(260)) +
                            scaleOut(targetScale = 0.94f, animationSpec = IosSpringSpec)
                    )
            }
        },
        label = "fullScreenMorph"
    ) { fullScreenActive ->
        if (fullScreenActive) {
            FullScreenFocusView(
                world = SCENERY_WORLDS[selectedWorldIndex.coerceIn(0, 2)],
                exactTotalFocusSec = exactTotalFocusFloat,
                previewProgressOverride = previewProgressOverride,
                onPreviewProgressChange = { previewProgressOverride = it },
                sessionRemainingSec = sessionRemainingSec,
                presetMinutes = presetMinutes,
                isTimerRunning = isTimerRunning,
                brownNoiseEnabled = brownNoiseEnabled,
                onToggleBrownNoise = { brownNoiseEnabled = !brownNoiseEnabled },
                onToggleTimer = {
                    previewProgressOverride = null
                    isTimerRunning = !isTimerRunning
                    FocusJourneyStore.saveTimerState(ctx, isTimerRunning, sessionRemainingSec)
                },
                onResetTimer = {
                    isTimerRunning = false
                    subSecondFraction = 0f
                    sessionRemainingSec = presetMinutes * 60
                    FocusJourneyStore.saveTimerState(ctx, false, sessionRemainingSec)
                },
                onExitFullScreen = { isFullScreen = false }
            )
        } else {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = Color(0xFF06080E)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "THRESHOLD",
                                color = Color(0xFF93C5FD),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 2.2.sp
                            )
                            Text(
                                text = "Focus & Gatekeeper",
                                color = Color.White,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        val totalHrs = exactTotalFocusFloat / 3600.0
                        Box(
                            modifier = Modifier
                                .iosDashGlass(
                                    shape = RoundedCornerShape(999.dp),
                                    tint = Color(0x80101624),
                                    borderColors = listOf(Color(0x80FFFFFF), Color(0x6638BDF8), Color(0x66C084FC))
                                )
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (isTimerRunning) Color(0xFF34D399) else Color(0xFF38BDF8))
                                )
                                Text(
                                    text = String.format(Locale.getDefault(), "%.1f / 36 hrs", totalHrs),
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = !serviceEnabled,
                        enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 400f)) + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 4.dp)
                                .iosBounceClick {
                                    ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                }
                                .iosDashGlass(
                                    shape = RoundedCornerShape(16.dp),
                                    tint = Color(0x40F43F5E),
                                    borderColors = listOf(Color(0x80FFFFFF), Color(0x99FB7185))
                                )
                                .padding(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Gatekeeper Service Paused",
                                        color = Color(0xFFFDA4AF),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Tap here to enable Threshold in Accessibility Settings",
                                        color = Color(0xFFE2E8F0),
                                        fontSize = 12.sp
                                    )
                                }
                                Text(
                                    text = "Enable →",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }

                    IosSlidingSegmentedBar(
                        items = listOf("Focus Ascent", "Blocked Apps", "AI Memory"),
                        selectedIndex = selectedTab,
                        onSelect = { selectedTab = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 8.dp)
                    )

                    AnimatedContent(
                        targetState = selectedTab,
                        modifier = Modifier.weight(1f),
                        transitionSpec = {
                            val dir = if (targetState > initialState) 1 else -1
                            (slideInHorizontally(
                                animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
                                initialOffsetX = { fullWidth -> dir * (fullWidth / 5) }
                            ) + fadeIn(tween(220)))
                                .togetherWith(
                                    slideOutHorizontally(
                                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
                                        targetOffsetX = { fullWidth -> -dir * (fullWidth / 5) }
                                    ) + fadeOut(tween(180))
                                )
                        },
                        label = "tabTransition"
                    ) { tab ->
                        when (tab) {
                            0 -> FocusAscentTab(
                                exactTotalFocusSec = exactTotalFocusFloat,
                                unlockedWorldMax = unlockedWorldMax,
                                selectedWorldIndex = selectedWorldIndex,
                                onSelectWorld = { idx ->
                                    selectedWorldIndex = idx
                                    FocusJourneyStore.setSelectedWorld(ctx, idx)
                                },
                                previewProgressOverride = previewProgressOverride,
                                onPreviewProgressChange = { previewProgressOverride = it },
                                onBoostHour = {
                                    previewProgressOverride = null
                                    totalFocusSeconds = FocusJourneyStore.addFocusSeconds(ctx, 3600L)
                                },
                                presetMinutes = presetMinutes,
                                onSelectPreset = { mins ->
                                    if (!isTimerRunning) {
                                        presetMinutes = mins
                                        sessionRemainingSec = mins * 60
                                        FocusJourneyStore.setPresetMinutes(ctx, mins)
                                        FocusJourneyStore.saveTimerState(ctx, false, sessionRemainingSec)
                                    }
                                },
                                sessionRemainingSec = sessionRemainingSec,
                                isTimerRunning = isTimerRunning,
                                brownNoiseEnabled = brownNoiseEnabled,
                                onToggleBrownNoise = { brownNoiseEnabled = !brownNoiseEnabled },
                                onToggleTimer = {
                                    previewProgressOverride = null
                                    isTimerRunning = !isTimerRunning
                                    FocusJourneyStore.saveTimerState(ctx, isTimerRunning, sessionRemainingSec)
                                },
                                onResetTimer = {
                                    isTimerRunning = false
                                    subSecondFraction = 0f
                                    sessionRemainingSec = presetMinutes * 60
                                    FocusJourneyStore.saveTimerState(ctx, false, sessionRemainingSec)
                                },
                                onEnterFullScreen = { isFullScreen = true }
                            )

                            1 -> BlockedAppsTab(
                                apps = installedApps,
                                blockedPackages = blockedPackages,
                                searchQuery = searchQuery,
                                onSearchChange = { searchQuery = it },
                                onTogglePackage = { pkg ->
                                    GatekeeperEngine.togglePackage(ctx, pkg)
                                    blockedPackages = GatekeeperEngine.getBlockedPackages(ctx)
                                }
                            )

                            2 -> AiMemoryTab(
                                apiKey = apiKey,
                                onApiKeyChange = { apiKey = it; savedBanner = false },
                                goal = goalText,
                                onGoalChange = { goalText = it; savedBanner = false },
                                strictness = strictness,
                                onStrictnessChange = { level ->
                                    strictness = level
                                    GatekeeperEngine.setStrictness(ctx, level)
                                },
                                recentMemory = GatekeeperEngine.getRecentMemory(ctx),
                                savedBanner = savedBanner,
                                onSave = {
                                    GatekeeperEngine.setApiKey(ctx, apiKey)
                                    GatekeeperEngine.setGoal(ctx, goalText)
                                    savedBanner = true
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IosSlidingSegmentedBar(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(
        modifier = modifier
            .iosDashGlass(
                shape = RoundedCornerShape(16.dp),
                tint = Color(0x800E1320)
            )
            .padding(4.dp)
    ) {
        val tabWidth = maxWidth / items.size
        val indicatorOffset by animateDpAsState(
            targetValue = tabWidth * selectedIndex,
            animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
            label = "pillOffset"
        )

        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(tabWidth)
                .height(38.dp)
                .iosDashGlass(
                    shape = RoundedCornerShape(12.dp),
                    tint = Color(0x9924324D),
                    borderColors = listOf(Color(0x80FFFFFF), Color(0x4D93C5FD))
                )
        )

        Row(modifier = Modifier.fillMaxWidth()) {
            items.forEachIndexed { idx, label ->
                val active = selectedIndex == idx
                val textColor by animateColorAsState(
                    targetValue = if (active) Color.White else Color(0xFF64748B),
                    animationSpec = tween(220),
                    label = "tabTextColor"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelect(idx) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = textColor,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun FullScreenFocusView(
    world: SceneryWorld,
    exactTotalFocusSec: Float,
    previewProgressOverride: Float?,
    onPreviewProgressChange: (Float?) -> Unit,
    sessionRemainingSec: Int,
    presetMinutes: Int,
    isTimerRunning: Boolean,
    brownNoiseEnabled: Boolean,
    onToggleBrownNoise: () -> Unit,
    onToggleTimer: () -> Unit,
    onResetTimer: () -> Unit,
    onExitFullScreen: () -> Unit
) {
    val worldStartSec = world.index * FocusJourneyStore.SECONDS_PER_WORLD.toFloat()
    val liveProgress = ((exactTotalFocusSec - worldStartSec).coerceIn(0f, FocusJourneyStore.SECONDS_PER_WORLD.toFloat()) /
        FocusJourneyStore.SECONDS_PER_WORLD.toFloat()).coerceIn(0f, 1f)

    val effectiveTarget = (previewProgressOverride ?: liveProgress).coerceIn(0f, 1f)
    val smoothProgress by animateFloatAsState(
        targetValue = effectiveTarget,
        animationSpec = tween(durationMillis = 120, easing = LinearEasing),
        label = "fullSmoothProgress"
    )

    val liveAltitude = computeContinuousAltitude(world, smoothProgress).toInt()
    val nextMilestone = world.milestones.firstOrNull { smoothProgress < it.fraction }

    val mins = sessionRemainingSec / 60
    val secs = sessionRemainingSec % 60
    val formattedClock = String.format(Locale.getDefault(), "%02d:%02d", mins, secs)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        SceneryArtworkWithTrail(
            world = world,
            progress = smoothProgress,
            isRunning = isTimerRunning || previewProgressOverride != null,
            modifier = Modifier.fillMaxSize()
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(Color(0x99050811), Color.Transparent),
                        center = Offset(240f, 220f),
                        radius = 650f
                    )
                )
        )

        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 36.dp, top = 32.dp)
        ) {
            Text(
                text = when {
                    previewProgressOverride != null -> "TRAIL PREVIEW • ${world.name.uppercase()}"
                    isTimerRunning -> "FOCUS"
                    else -> "READY"
                },
                color = Color(0xFFFDE68A),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 3.sp
            )
            Text(
                text = formattedClock,
                color = Color.White,
                fontSize = 72.sp,
                fontWeight = FontWeight.ExtraLight,
                letterSpacing = (-2).sp
            )

            Spacer(Modifier.height(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.width(240.dp)
            ) {
                for (seg in 0..3) {
                    val segStart = seg * 0.25f
                    val segFill = ((smoothProgress - segStart) / 0.25f).coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(3.5.dp)
                            .clip(CircleShape)
                            .background(Color(0x4DFFFFFF))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(segFill)
                                .fillMaxHeight()
                                .background(Color.White)
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Text(
                text = "ALTITUDE   ${formatMeters(liveAltitude)}",
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.8.sp
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (nextMilestone != null) {
                    "NEXT   ${nextMilestone.title} (${formatMeters(nextMilestone.altitudeMeters)})"
                } else {
                    "SUMMIT REACHED • ${formatMeters(world.milestones.last().altitudeMeters)}"
                },
                color = Color(0xFFE2E8F0),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 1.5.sp
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(22.dp)
                .size(34.dp)
                .iosDashGlass(
                    shape = CircleShape,
                    tint = Color(0x66090D16),
                    borderColors = listOf(Color(0x80FFFFFF), Color(0x33FFFFFF))
                )
                .iosBounceClick(scaleDown = 0.88f) { onExitFullScreen() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "✕",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 32.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            val noiseBg by animateColorAsState(
                if (brownNoiseEnabled) Color(0x6610B981) else Color(0x66090D16),
                label = "fsNoiseBg"
            )
            Box(
                modifier = Modifier
                    .iosBounceClick { onToggleBrownNoise() }
                    .iosDashGlass(
                        shape = RoundedCornerShape(999.dp),
                        tint = noiseBg,
                        borderColors = if (brownNoiseEnabled) {
                            listOf(Color(0x99FFFFFF), Color(0xFF34D399))
                        } else {
                            listOf(Color(0x66FFFFFF), Color(0x26FFFFFF))
                        }
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = if (brownNoiseEnabled) "Brown Noise • ON" else "Brown Noise",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .iosDashGlass(
                        shape = RoundedCornerShape(999.dp),
                        tint = Color(0x66090D16)
                    )
                    .padding(horizontal = 14.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${(smoothProgress * 100).toInt()}%",
                    color = world.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Slider(
                    value = smoothProgress,
                    onValueChange = { onPreviewProgressChange(it) },
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = world.accent,
                        inactiveTrackColor = Color(0x33FFFFFF)
                    )
                )
                if (previewProgressOverride != null) {
                    Text(
                        text = "Live",
                        color = Color(0xFF6EE7B7),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { onPreviewProgressChange(null) }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AnimatedVisibility(
                    visible = sessionRemainingSec != presetMinutes * 60 || isTimerRunning,
                    enter = fadeIn(tween(200)) + scaleIn(initialScale = 0.85f, animationSpec = IosSpringSpec),
                    exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.85f)
                ) {
                    Box(
                        modifier = Modifier
                            .iosBounceClick { onResetTimer() }
                            .iosDashGlass(
                                shape = RoundedCornerShape(14.dp),
                                tint = Color(0x59090D16)
                            )
                            .padding(horizontal = 16.dp, vertical = 11.dp)
                    ) {
                        Text(
                            text = "Reset",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                val actionBg by animateColorAsState(
                    if (isTimerRunning) Color(0xFFF43F5E) else Color.White,
                    animationSpec = tween(250),
                    label = "fsActionBg"
                )
                val actionTextColor by animateColorAsState(
                    if (isTimerRunning) Color.White else Color(0xFF07090F),
                    animationSpec = tween(250),
                    label = "fsActionText"
                )

                Surface(
                    modifier = Modifier.iosBounceClick { onToggleTimer() },
                    shape = RoundedCornerShape(14.dp),
                    color = actionBg
                ) {
                    Text(
                        text = if (isTimerRunning) "Pause" else "Start Climb",
                        color = actionTextColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 11.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun FocusAscentTab(
    exactTotalFocusSec: Float,
    unlockedWorldMax: Int,
    selectedWorldIndex: Int,
    onSelectWorld: (Int) -> Unit,
    previewProgressOverride: Float?,
    onPreviewProgressChange: (Float?) -> Unit,
    onBoostHour: () -> Unit,
    presetMinutes: Int,
    onSelectPreset: (Int) -> Unit,
    sessionRemainingSec: Int,
    isTimerRunning: Boolean,
    brownNoiseEnabled: Boolean,
    onToggleBrownNoise: () -> Unit,
    onToggleTimer: () -> Unit,
    onResetTimer: () -> Unit,
    onEnterFullScreen: () -> Unit
) {
    val world = SCENERY_WORLDS[selectedWorldIndex.coerceIn(0, 2)]
    val worldStartSec = selectedWorldIndex * FocusJourneyStore.SECONDS_PER_WORLD.toFloat()
    val liveProgress = ((exactTotalFocusSec - worldStartSec).coerceIn(0f, FocusJourneyStore.SECONDS_PER_WORLD.toFloat()) /
        FocusJourneyStore.SECONDS_PER_WORLD.toFloat()).coerceIn(0f, 1f)

    val effectiveTarget = (previewProgressOverride ?: liveProgress).coerceIn(0f, 1f)
    val smoothProgress by animateFloatAsState(
        targetValue = effectiveTarget,
        animationSpec = tween(durationMillis = 120, easing = LinearEasing),
        label = "cardSmoothProgress"
    )

    val liveAltitude = computeContinuousAltitude(world, smoothProgress).toInt()
    val nextMilestone = world.milestones.firstOrNull { smoothProgress < it.fraction }

    val mins = sessionRemainingSec / 60
    val secs = sessionRemainingSec % 60
    val formattedClock = String.format(Locale.getDefault(), "%02d:%02d", mins, secs)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SCENERY_WORLDS.forEach { w ->
                    val unlocked = w.index <= unlockedWorldMax
                    val selected = w.index == selectedWorldIndex
                    val cardBg by animateColorAsState(
                        if (selected) Color(0x99162038) else Color(0x660C101A),
                        animationSpec = tween(250),
                        label = "worldBg"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .iosBounceClick { onSelectWorld(w.index) }
                            .iosDashGlass(
                                shape = RoundedCornerShape(16.dp),
                                tint = cardBg,
                                borderColors = if (selected) {
                                    listOf(Color(0x99FFFFFF), w.accent, w.accent.copy(alpha = 0.4f))
                                } else {
                                    listOf(Color(0x33FFFFFF), Color(0x1AFFFFFF))
                                }
                            )
                            .padding(12.dp)
                    ) {
                        Column {
                            Text(
                                text = if (unlocked) "STAGE ${w.index + 1}" else "LOCKED • ${w.index * 12}H",
                                color = if (unlocked) w.accent else Color(0xFF64748B),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = w.name,
                                color = if (unlocked || selected) Color.White else Color(0xFF94A3B8),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .border(
                        1.dp,
                        Brush.linearGradient(listOf(Color(0x66FFFFFF), Color(0x26A78BFA), Color(0x3338BDF8))),
                        RoundedCornerShape(28.dp)
                    )
            ) {
                Crossfade(
                    targetState = world,
                    animationSpec = tween(durationMillis = 480, easing = FastOutSlowInEasing),
                    label = "worldCrossfade"
                ) { activeWorld ->
                    SceneryArtworkWithTrail(
                        world = activeWorld,
                        progress = smoothProgress,
                        isRunning = isTimerRunning || previewProgressOverride != null,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(Color(0x99050811), Color.Transparent),
                                center = Offset(200f, 180f),
                                radius = 540f
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(24.dp)
                ) {
                    Text(
                        text = when {
                            previewProgressOverride != null -> "TRAIL PREVIEW • ${world.name.uppercase()}"
                            isTimerRunning -> "FOCUS"
                            else -> "READY"
                        },
                        color = Color(0xFFFDE68A),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.6.sp
                    )
                    Text(
                        text = formattedClock,
                        color = Color.White,
                        fontSize = 58.sp,
                        fontWeight = FontWeight.ExtraLight,
                        letterSpacing = (-1.5).sp
                    )

                    Spacer(Modifier.height(6.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.width(196.dp)
                    ) {
                        for (seg in 0..3) {
                            val segStart = seg * 0.25f
                            val segFill = ((smoothProgress - segStart) / 0.25f).coerceIn(0f, 1f)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(3.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x4DFFFFFF))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(segFill)
                                        .fillMaxHeight()
                                        .background(Color.White)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    Text(
                        text = "ALTITUDE   ${formatMeters(liveAltitude)}",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.4.sp
                    )
                    Text(
                        text = if (nextMilestone != null) {
                            "NEXT   ${nextMilestone.title} (${formatMeters(nextMilestone.altitudeMeters)})"
                        } else {
                            "SUMMIT REACHED • NEXT STAGE UNLOCKED"
                        },
                        color = Color(0xFFE2E8F0),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 1.2.sp
                    )
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val noiseBg by animateColorAsState(
                        if (brownNoiseEnabled) Color(0x6610B981) else Color(0x73090D16),
                        label = "cardNoiseBg"
                    )
                    Box(
                        modifier = Modifier
                            .iosBounceClick { onToggleBrownNoise() }
                            .iosDashGlass(
                                shape = RoundedCornerShape(999.dp),
                                tint = noiseBg,
                                borderColors = if (brownNoiseEnabled) {
                                    listOf(Color(0x99FFFFFF), Color(0xFF34D399))
                                } else {
                                    listOf(Color(0x66FFFFFF), Color(0x26FFFFFF))
                                }
                            )
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = if (brownNoiseEnabled) "Brown Noise • ON" else "Brown Noise",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .iosDashGlass(
                                shape = CircleShape,
                                tint = Color(0x73090D16),
                                borderColors = listOf(Color(0x80FFFFFF), Color(0x33FFFFFF))
                            )
                            .iosBounceClick(scaleDown = 0.88f) { onEnterFullScreen() },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "⛶",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xD905080E))
                            )
                        )
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(25, 50, 90).forEach { minsOption ->
                            val active = presetMinutes == minsOption
                            val chipBg by animateColorAsState(
                                if (active) Color(0x66FFFFFF) else Color(0x660F172A),
                                label = "presetBg"
                            )
                            Box(
                                modifier = Modifier
                                    .iosBounceClick { onSelectPreset(minsOption) }
                                    .iosDashGlass(
                                        shape = RoundedCornerShape(10.dp),
                                        tint = chipBg,
                                        borderColors = if (active) {
                                            listOf(Color.White, Color(0x80FFFFFF))
                                        } else {
                                            listOf(Color(0x4DFFFFFF), Color(0x1AFFFFFF))
                                        }
                                    )
                                    .padding(horizontal = 11.dp, vertical = 7.dp)
                            ) {
                                Text(
                                    text = "${minsOption}m",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AnimatedVisibility(
                            visible = sessionRemainingSec != presetMinutes * 60 || isTimerRunning,
                            enter = fadeIn(tween(200)) + scaleIn(initialScale = 0.85f, animationSpec = IosSpringSpec),
                            exit = fadeOut(tween(150)) + scaleOut(targetScale = 0.85f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .iosBounceClick { onResetTimer() }
                                    .iosDashGlass(
                                        shape = RoundedCornerShape(14.dp),
                                        tint = Color(0x59090D16)
                                    )
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = "Reset",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        val actionBg by animateColorAsState(
                            if (isTimerRunning) Color(0xFFF43F5E) else Color.White,
                            animationSpec = tween(250),
                            label = "cardActionBg"
                        )
                        val actionTextColor by animateColorAsState(
                            if (isTimerRunning) Color.White else Color(0xFF07090F),
                            animationSpec = tween(250),
                            label = "cardActionText"
                        )

                        Surface(
                            modifier = Modifier.iosBounceClick { onToggleTimer() },
                            shape = RoundedCornerShape(14.dp),
                            color = actionBg
                        ) {
                            Text(
                                text = if (isTimerRunning) "Pause" else "Start Climb",
                                color = actionTextColor,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }

        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .iosDashGlass(
                        shape = RoundedCornerShape(22.dp),
                        tint = Color(0x800D121D)
                    )
                    .padding(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${world.name.uppercase()} CHECKPOINTS",
                            color = world.accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (previewProgressOverride != null) {
                                Box(
                                    modifier = Modifier
                                        .iosBounceClick { onPreviewProgressChange(null) }
                                        .iosDashGlass(
                                            shape = RoundedCornerShape(8.dp),
                                            tint = Color(0x4D34D399)
                                        )
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "Return Live",
                                        color = Color(0xFF6EE7B7),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .iosBounceClick { onBoostHour() }
                                    .iosDashGlass(
                                        shape = RoundedCornerShape(8.dp),
                                        tint = Color(0x4D3B82F6)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "+1h Climb",
                                    color = Color(0xFF93C5FD),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Scrub ${world.name} Trail Path",
                                color = Color(0xFF94A3B8),
                                fontSize = 11.sp
                            )
                            Text(
                                text = "${(smoothProgress * 100).toInt()}% • ${formatMeters(liveAltitude)}",
                                color = world.accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Slider(
                            value = smoothProgress,
                            onValueChange = { onPreviewProgressChange(it) },
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = world.accent,
                                inactiveTrackColor = Color(0x33FFFFFF)
                            )
                        )
                    }

                    world.milestones.forEach { m ->
                        val reached = smoothProgress >= m.fraction
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(if (reached) world.accent else Color(0xFF1E293B))
                                )
                                Text(
                                    text = m.title,
                                    color = if (reached) Color.White else Color(0xFF64748B),
                                    fontSize = 14.sp,
                                    fontWeight = if (reached) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                            Text(
                                text = "${formatMeters(m.altitudeMeters)} • ${(m.fraction * 12).toInt()}h",
                                color = if (reached) world.accent else Color(0xFF475569),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SceneryArtworkWithTrail(
    world: SceneryWorld,
    progress: Float,
    isRunning: Boolean,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "atmosphericScenery")

    val slowCycle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(24000, easing = LinearEasing), RepeatMode.Restart),
        label = "slowCycle"
    )
    val mediumCycle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(11000, easing = LinearEasing), RepeatMode.Restart),
        label = "mediumCycle"
    )
    val fastCycle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "fastCycle"
    )
    val pulse by infinite.animateFloat(
        initialValue = 0.78f,
        targetValue = 1.42f,
        animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse"
    )

    val painter = painterResource(id = world.drawableRes)

    Box(modifier = modifier) {
        Image(
            painter = painter,
            contentDescription = world.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        Canvas(modifier = Modifier.fillMaxSize()) {
            val viewW = size.width
            val viewH = size.height
            val srcW = painter.intrinsicSize.width.takeIf { it > 0f } ?: 16f
            val srcH = painter.intrinsicSize.height.takeIf { it > 0f } ?: 9f

            val scale = maxOf(viewW / srcW, viewH / srcH)
            val drawnW = srcW * scale
            val drawnH = srcH * scale
            val offsetX = (viewW - drawnW) / 2f
            val offsetY = (viewH - drawnH) / 2f

            when (world.index) {
                0 -> drawSeaToSummitAtmosphere(
                    w = viewW,
                    h = viewH,
                    offsetX = offsetX,
                    offsetY = offsetY,
                    drawnW = drawnW,
                    drawnH = drawnH,
                    slow = slowCycle,
                    medium = mediumCycle,
                    fast = fastCycle,
                    pulse = pulse
                )
                1 -> drawNightClimbAtmosphere(
                    w = viewW,
                    h = viewH,
                    slow = slowCycle,
                    medium = mediumCycle,
                    fast = fastCycle,
                    pulse = pulse
                )
                else -> drawGoldenRidgeAtmosphere(
                    w = viewW,
                    h = viewH,
                    slow = slowCycle,
                    medium = mediumCycle,
                    fast = fastCycle,
                    pulse = pulse
                )
            }

            val controlPoints = world.normalizedPath.map { (nx, ny) ->
                Offset(offsetX + nx * drawnW, offsetY + ny * drawnH)
            }
            val smoothCurvePoints = buildCentripetalCurve(controlPoints, subdivisionsPerSegment = 8)
            drawActiveClimbOverlay(
                points = smoothCurvePoints,
                progress = progress,
                trailColor = world.trailColor,
                pulse = pulse,
                isRunning = isRunning
            )
        }
    }
}

private fun buildCentripetalCurve(
    waypoints: List<Offset>,
    subdivisionsPerSegment: Int = 8
): List<Offset> {
    if (waypoints.size < 2) return waypoints
    val tension = 0.25f
    val result = ArrayList<Offset>((waypoints.size - 1) * subdivisionsPerSegment + 1)
    for (i in 0 until waypoints.lastIndex) {
        val p0 = waypoints[(i - 1).coerceAtLeast(0)]
        val p1 = waypoints[i]
        val p2 = waypoints[i + 1]
        val p3 = waypoints[(i + 2).coerceAtMost(waypoints.lastIndex)]

        val m1x = tension * (p2.x - p0.x)
        val m1y = tension * (p2.y - p0.y)
        val m2x = tension * (p3.x - p1.x)
        val m2y = tension * (p3.y - p1.y)

        for (step in 0 until subdivisionsPerSegment) {
            val t = step.toFloat() / subdivisionsPerSegment.toFloat()
            val t2 = t * t
            val t3 = t2 * t

            val h00 = 2f * t3 - 3f * t2 + 1f
            val h10 = t3 - 2f * t2 + t
            val h01 = -2f * t3 + 3f * t2
            val h11 = t3 - t2

            val x = h00 * p1.x + h10 * m1x + h01 * p2.x + h11 * m2x
            val y = h00 * p1.y + h10 * m1y + h01 * p2.y + h11 * m2y
            result.add(Offset(x, y))
        }
    }
    result.add(waypoints.last())
    return result
}

private fun DrawScope.drawSeaToSummitAtmosphere(
    w: Float,
    h: Float,
    offsetX: Float,
    offsetY: Float,
    drawnW: Float,
    drawnH: Float,
    slow: Float,
    medium: Float,
    fast: Float,
    pulse: Float
) {
    val sunOrigin = Offset(w * 0.08f, -h * 0.08f)
    for (ray in 0..3) {
        val spread = ray * 0.14f + sin(slow * 2f * PI.toFloat()) * 0.02f
        val beamPath = Path().apply {
            moveTo(sunOrigin.x, sunOrigin.y)
            lineTo(w * (0.28f + spread), h * 0.72f)
            lineTo(w * (0.42f + spread), h * 0.72f)
            close()
        }
        drawPath(
            path = beamPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0x28FEF08A),
                    Color(0x10FDE68A),
                    Color.Transparent
                )
            )
        )
    }

    val bayAnchors = listOf(
        0.04f to 0.16f,
        0.10f to 0.21f,
        0.16f to 0.15f,
        0.19f to 0.25f,
        0.08f to 0.29f
    )
    bayAnchors.forEachIndexed { idx, (ax, ay) ->
        val wavePhase = (medium + idx * 0.20f) % 1f
        val alpha = sin(wavePhase * PI.toFloat()).coerceIn(0f, 1f) * 0.34f
        val wx = offsetX + (ax + wavePhase * 0.022f) * drawnW
        val wy = offsetY + (ay + wavePhase * 0.014f) * drawnH
        drawArc(
            color = Color(0xFFE0F2FE).copy(alpha = alpha),
            startAngle = 12f,
            sweepAngle = 62f,
            useCenter = false,
            topLeft = Offset(wx, wy),
            size = Size(drawnW * 0.075f, drawnH * 0.038f),
            style = Stroke(width = 2f, cap = StrokeCap.Round)
        )
    }

    for (c in 0..2) {
        val cx = ((slow * 1.25f + c * 0.36f) % 1.35f - 0.18f) * w
        val cy = h * (0.24f + c * 0.14f)
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x24FFFFFF), Color.Transparent),
                center = Offset(cx, cy),
                radius = w * 0.18f
            ),
            topLeft = Offset(cx - w * 0.18f, cy - h * 0.045f),
            size = Size(w * 0.36f, h * 0.09f)
        )
    }

    for (i in 0..3) {
        val windProgress = (fast + i * 0.25f) % 1f
        val startX = (-0.15f + windProgress * 1.25f) * w
        val baseY = h * (0.34f + i * 0.12f)
        val waveOffset = sin(windProgress * 4f * PI.toFloat()) * 8f
        val windPath = Path().apply {
            moveTo(startX, baseY)
            quadraticTo(
                startX + w * 0.06f,
                baseY - 10f + waveOffset,
                startX + w * 0.13f,
                baseY + waveOffset
            )
        }
        drawPath(
            path = windPath,
            color = Color.White.copy(alpha = 0.20f * sin(windProgress * PI.toFloat()).coerceIn(0f, 1f)),
            style = Stroke(width = 2f, cap = StrokeCap.Round)
        )
    }

    val birds = listOf(
        Triple(0.00f, 0.26f, 1.0f),
        Triple(0.04f, 0.23f, 0.85f),
        Triple(0.07f, 0.28f, 0.75f),
        Triple(0.45f, 0.19f, 0.90f),
        Triple(0.49f, 0.22f, 0.70f)
    )
    birds.forEachIndexed { idx, (offsetRatio, baseYRatio, birdScale) ->
        val flightT = (medium * 1.1f + offsetRatio) % 1.2f
        val bx = (-0.08f + flightT) * w
        val by = h * baseYRatio + sin(flightT * 3f * PI.toFloat() + idx) * 14f
        val flap = sin(fast * 8f * PI.toFloat() + idx * 1.3f) * 6f * birdScale
        val span = 11f * birdScale

        val birdPath = Path().apply {
            moveTo(bx - span, by - flap)
            quadraticTo(bx - span * 0.4f, by - 5f * birdScale, bx, by)
            quadraticTo(bx + span * 0.4f, by - 5f * birdScale, bx + span, by - flap)
        }
        drawPath(
            path = birdPath,
            color = Color(0xCC1E293B),
            style = Stroke(width = 2.2f * birdScale, cap = StrokeCap.Round)
        )
    }

    val peakPt = screenToImage16x9(0.799f, 0.126f)
    drawCircle(
        color = Color(0x33FEF08A),
        radius = 18f * pulse,
        center = Offset(offsetX + peakPt.first * drawnW, offsetY + peakPt.second * drawnH)
    )
}

private fun DrawScope.drawNightClimbAtmosphere(
    w: Float,
    h: Float,
    slow: Float,
    medium: Float,
    fast: Float,
    pulse: Float
) {
    val starPoints = listOf(
        0.12f to 0.12f, 0.22f to 0.08f, 0.35f to 0.15f, 0.48f to 0.09f,
        0.72f to 0.11f, 0.88f to 0.18f, 0.16f to 0.24f, 0.54f to 0.22f
    )
    starPoints.forEachIndexed { idx, (sx, sy) ->
        val twinkle = (0.35f + 0.65f * sin((fast + idx * 0.17f) * 2f * PI.toFloat())).coerceIn(0.15f, 1f)
        drawCircle(
            color = Color.White.copy(alpha = twinkle * 0.85f),
            radius = if (idx % 2 == 0) 2.3f else 1.6f,
            center = Offset(w * sx, h * sy)
        )
    }

    for (c in 0..2) {
        val cx = ((slow * 1.4f + c * 0.35f) % 1.4f - 0.2f) * w
        val cy = h * (0.48f + c * 0.14f)
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x22CBD5E1), Color.Transparent),
                center = Offset(cx, cy),
                radius = w * 0.22f
            ),
            topLeft = Offset(cx - w * 0.22f, cy - h * 0.05f),
            size = Size(w * 0.44f, h * 0.10f)
        )
    }

    for (g in 0..4) {
        val gustT = (fast * 1.35f + g * 0.21f) % 1f
        val gx = (1.15f - gustT * 1.35f) * w
        val gy = h * (0.18f + g * 0.15f) + gustT * h * 0.18f
        val alpha = sin(gustT * PI.toFloat()).coerceIn(0f, 1f) * 0.28f
        drawLine(
            color = Color(0xFFBAE6FD).copy(alpha = alpha),
            start = Offset(gx, gy),
            end = Offset(gx - w * 0.11f, gy + h * 0.045f),
            strokeWidth = 2f,
            cap = StrokeCap.Round
        )
    }

    val snowRng = Random(42L)
    for (i in 0 until 55) {
        val baseX = snowRng.nextFloat()
        val baseY = snowRng.nextFloat()
        val speedMult = if (i % 3 == 0) 1.6f else 1.0f
        val sizePx = if (i % 3 == 0) 3.4f else 2.1f

        val progressT = (fast * speedMult + baseY) % 1f
        val sy = progressT * h
        val sx = ((baseX - progressT * 0.38f + sin(progressT * 4f * PI.toFloat() + i) * 0.025f) % 1f + 1f) % 1f * w

        drawCircle(
            color = Color.White.copy(alpha = if (i % 3 == 0) 0.78f else 0.48f),
            radius = sizePx,
            center = Offset(sx, sy)
        )
    }

    drawCircle(
        color = Color(0x1AE0E7FF),
        radius = 34f * pulse,
        center = Offset(w * 0.82f, h * 0.17f)
    )
}

private fun DrawScope.drawGoldenRidgeAtmosphere(
    w: Float,
    h: Float,
    slow: Float,
    medium: Float,
    fast: Float,
    pulse: Float
) {
    val sunCenter = Offset(w * 0.16f, h * 0.36f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0x38FBBF24), Color(0x12F59E0B), Color.Transparent),
            center = sunCenter,
            radius = w * 0.38f * pulse
        ),
        radius = w * 0.38f * pulse,
        center = sunCenter
    )

    for (ray in 0..3) {
        val angleShift = ray * 0.12f + cos(slow * 2f * PI.toFloat()) * 0.02f
        val beam = Path().apply {
            moveTo(sunCenter.x, sunCenter.y)
            lineTo(w * (0.45f + angleShift), h * (0.05f + ray * 0.14f))
            lineTo(w * (0.55f + angleShift), h * (0.18f + ray * 0.14f))
            close()
        }
        drawPath(
            path = beam,
            brush = Brush.horizontalGradient(
                colors = listOf(Color(0x26FDE68A), Color.Transparent)
            )
        )
    }

    for (c in 0..2) {
        val cx = ((slow * 1.3f + c * 0.34f) % 1.35f - 0.18f) * w
        val cy = h * (0.38f + c * 0.16f)
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x2AFED7AA), Color.Transparent),
                center = Offset(cx, cy),
                radius = w * 0.20f
            ),
            topLeft = Offset(cx - w * 0.20f, cy - h * 0.045f),
            size = Size(w * 0.40f, h * 0.09f)
        )
    }

    for (i in 0..3) {
        val windT = (fast + i * 0.26f) % 1f
        val startX = (-0.10f + windT * 1.2f) * w
        val baseY = h * (0.62f - windT * 0.22f + i * 0.08f)
        val wave = sin(windT * 3f * PI.toFloat()) * 10f
        val path = Path().apply {
            moveTo(startX, baseY)
            quadraticTo(
                startX + w * 0.07f,
                baseY - 12f + wave,
                startX + w * 0.15f,
                baseY - 6f + wave
            )
        }
        drawPath(
            path = path,
            color = Color(0xFFFDE68A).copy(alpha = 0.26f * sin(windT * PI.toFloat()).coerceIn(0f, 1f)),
            style = Stroke(width = 2.2f, cap = StrokeCap.Round)
        )
    }

    val birds = listOf(
        Triple(0.10f, 0.24f, 0.95f),
        Triple(0.15f, 0.21f, 0.80f),
        Triple(0.55f, 0.29f, 0.85f)
    )
    birds.forEachIndexed { idx, (offsetRatio, baseYRatio, birdScale) ->
        val flightT = (medium + offsetRatio) % 1.2f
        val bx = (-0.06f + flightT) * w
        val by = h * baseYRatio + sin(flightT * 2.5f * PI.toFloat() + idx) * 12f
        val flap = sin(fast * 7f * PI.toFloat() + idx) * 5.5f * birdScale
        val span = 11f * birdScale

        val birdPath = Path().apply {
            moveTo(bx - span, by - flap)
            quadraticTo(bx - span * 0.4f, by - 4.5f * birdScale, bx, by)
            quadraticTo(bx + span * 0.4f, by - 4.5f * birdScale, bx + span, by - flap)
        }
        drawPath(
            path = birdPath,
            color = Color(0xCC451A03),
            style = Stroke(width = 2.2f * birdScale, cap = StrokeCap.Round)
        )
    }
}

private fun DrawScope.drawActiveClimbOverlay(
    points: List<Offset>,
    progress: Float,
    trailColor: Color,
    pulse: Float,
    isRunning: Boolean
) {
    if (points.size < 2) return

    val cumDist = FloatArray(points.size)
    var totalLen = 0f
    for (i in 1 until points.size) {
        totalLen += hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
        cumDist[i] = totalLen
    }

    val clampedProgress = progress.coerceIn(0f, 1f)
    val targetDist = clampedProgress * totalLen

    var segIdx = 0
    while (segIdx < points.lastIndex - 1 && cumDist[segIdx + 1] < targetDist) {
        segIdx++
    }

    val segStartDist = cumDist[segIdx]
    val segLen = (cumDist[segIdx + 1] - segStartDist).coerceAtLeast(0.0001f)
    val segFraction = ((targetDist - segStartDist) / segLen).coerceIn(0f, 1f)

    val startPt = points[segIdx]
    val endPt = points[segIdx + 1]
    val currentMarker = Offset(
        x = startPt.x + (endPt.x - startPt.x) * segFraction,
        y = startPt.y + (endPt.y - startPt.y) * segFraction
    )

    if (clampedProgress > 0f) {
        val completedPath = Path().apply {
            moveTo(points[0].x, points[0].y)
            for (i in 1..segIdx) {
                lineTo(points[i].x, points[i].y)
            }
            lineTo(currentMarker.x, currentMarker.y)
        }
        drawPath(
            path = completedPath,
            color = trailColor.copy(alpha = 0.32f),
            style = Stroke(width = 14f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawPath(
            path = completedPath,
            color = trailColor,
            style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }

    drawCircle(
        color = trailColor.copy(alpha = if (isRunning) 0.44f else 0.28f),
        radius = 22f * (if (isRunning) pulse else 1f),
        center = currentMarker
    )
    drawCircle(color = Color.White, radius = 7.5f, center = currentMarker)
    drawCircle(color = trailColor, radius = 4.2f, center = currentMarker)
}

@Composable
private fun BlockedAppsTab(
    apps: List<InstalledAppItem>,
    blockedPackages: Set<String>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onTogglePackage: (String) -> Unit
) {
    val ctx = LocalContext.current
    val filtered = remember(apps, searchQuery) {
        if (searchQuery.isBlank()) apps
        else apps.filter { it.label.contains(searchQuery, ignoreCase = true) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 20.dp)
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("Search apps to guard...", color = Color(0xFF64748B)) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = Color(0xFF60A5FA),
                unfocusedBorderColor = Color(0xFF1E2638),
                focusedContainerColor = Color(0xFF0D121D),
                unfocusedContainerColor = Color(0xFF0D121D)
            )
        )

        Spacer(Modifier.height(6.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            items(filtered, key = { it.packageName }) { app ->
                val isBlocked = blockedPackages.contains(app.packageName)
                val iconBitmap = remember(app.packageName) {
                    try {
                        ctx.packageManager.getApplicationIcon(app.packageName)
                            .toBitmap(72, 72)
                            .asImageBitmap()
                    } catch (_: Exception) {
                        null
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .iosBounceClick(scaleDown = 0.98f) { onTogglePackage(app.packageName) }
                        .iosDashGlass(
                            shape = RoundedCornerShape(16.dp),
                            tint = if (isBlocked) Color(0x99131B2E) else Color(0x660C101A),
                            borderColors = if (isBlocked) {
                                listOf(Color(0x80FFFFFF), Color(0xFF3B82F6))
                            } else {
                                listOf(Color(0x26FFFFFF), Color(0x14FFFFFF))
                            }
                        )
                        .padding(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (iconBitmap != null) {
                            Image(
                                bitmap = iconBitmap,
                                contentDescription = app.label,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = app.label,
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (isBlocked) "Guarded by Threshold AI" else "Unrestricted",
                                color = if (isBlocked) Color(0xFF93C5FD) else Color(0xFF64748B),
                                fontSize = 12.sp
                            )
                        }
                        Switch(
                            checked = isBlocked,
                            onCheckedChange = { onTogglePackage(app.packageName) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AiMemoryTab(
    apiKey: String,
    onApiKeyChange: (String) -> Unit,
    goal: String,
    onGoalChange: (String) -> Unit,
    strictness: String,
    onStrictnessChange: (String) -> Unit,
    recentMemory: String,
    savedBanner: Boolean,
    onSave: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .iosDashGlass(
                        shape = RoundedCornerShape(22.dp),
                        tint = Color(0x800D121D)
                    )
                    .padding(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "GATEKEEPER SETTINGS",
                        color = Color(0xFF93C5FD),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )

                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = onApiKeyChange,
                        label = { Text("Gemini API Key") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF60A5FA),
                            unfocusedBorderColor = Color(0xFF263147)
                        )
                    )

                    OutlinedTextField(
                        value = goal,
                        onValueChange = onGoalChange,
                        label = { Text("Active Focus Goal") },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF60A5FA),
                            unfocusedBorderColor = Color(0xFF263147)
                        )
                    )

                    Text(
                        text = "Strictness Level",
                        color = Color(0xFF94A3B8),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Balanced", "Strict", "Ruthless").forEach { level ->
                            val active = strictness == level
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .iosBounceClick { onStrictnessChange(level) }
                                    .iosDashGlass(
                                        shape = RoundedCornerShape(12.dp),
                                        tint = if (active) Color(0xCC2563EB) else Color(0x80131A29),
                                        borderColors = if (active) {
                                            listOf(Color(0x99FFFFFF), Color(0xFF93C5FD))
                                        } else {
                                            listOf(Color(0x33FFFFFF), Color(0x1AFFFFFF))
                                        }
                                    )
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = level,
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .iosBounceClick { onSave() }
                            .iosDashGlass(
                                shape = RoundedCornerShape(14.dp),
                                tint = Color(0xCC3B82F6),
                                borderColors = listOf(Color(0xB3FFFFFF), Color(0x8093C5FD))
                            )
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (savedBanner) "Saved ✓" else "Save Configuration",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }

        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .iosDashGlass(
                        shape = RoundedCornerShape(22.dp),
                        tint = Color(0x800D121D)
                    )
                    .padding(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "RECENT EXCUSE MEMORY",
                        color = Color(0xFFA78BFA),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                    Text(
                        text = recentMemory,
                        color = Color(0xFFCBD5E1),
                        fontSize = 12.sp,
                        lineHeight = 18.sp
                    )
                }
            }
        }
    }
}

private fun isAccessibilityServiceEnabled(ctx: Context): Boolean {
    val am = ctx.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
    val enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_GENERIC)
    return enabledServices.any {
        it.resolveInfo.serviceInfo.packageName == ctx.packageName
    }
}
