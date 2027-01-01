package com.ferhatozcelik.jetpackcomposetemplate.ui.activitys

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ThresholdDashboardApp()
        }
    }
}

private object FocusJourneyStore {
    private const val PREFS = "threshold_prefs"
    private const val KEY_TOTAL_FOCUS_SEC = "total_focus_seconds"
    private const val KEY_SELECTED_WORLD = "selected_world_index"
    private const val KEY_SESSION_PRESET_MIN = "session_preset_minutes"
    private const val KEY_TIMER_RUNNING = "timer_is_running"
    private const val KEY_LAST_TICK_ELAPSED = "timer_last_tick_elapsed"
    private const val KEY_SESSION_REMAINING = "timer_session_remaining_sec"

    const val SECONDS_PER_WORLD = 12 * 3600L // 12 hours per world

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

    /**
     * Reconciles background elapsed time so the timer & altitude keep climbing accurately
     * even when the screen is off or the app is in the background.
     */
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

private val SCENERY_WORLDS = listOf(
    SceneryWorld(
        index = 0,
        name = "Sea to Summit",
        drawableRes = R.drawable.world_1_sea_to_summit,
        accent = Color(0xFF38BDF8),
        trailColor = Color(0xFFFDE047),
        milestones = listOf(
            WorldMilestone(0, "RIVER MOUTH", 0.0f),
            WorldMilestone(340, "EMERALD BASIN", 0.30f),
            WorldMilestone(1850, "TIMBER RIDGE", 0.66f),
            WorldMilestone(2960, "PEAK 1", 1.0f)
        ),
        // Aligned directly along River Mouth -> Emerald Basin -> Timber Ridge -> Peak 1
        normalizedPath = listOf(
            0.220f to 0.505f,
            0.245f to 0.650f,
            0.325f to 0.885f,
            0.460f to 0.780f,
            0.555f to 0.545f,
            0.680f to 0.340f,
            0.808f to 0.145f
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
        // Aligned along Cloudline Camp -> Starlight Ledge -> Frost Pass -> Peak 2
        normalizedPath = listOf(
            0.275f to 0.865f,
            0.435f to 0.840f,
            0.515f to 0.745f,
            0.455f to 0.630f,
            0.570f to 0.560f,
            0.645f to 0.465f,
            0.625f to 0.165f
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
        // Aligned along Sunset Col -> Amber Crest -> Skyward Spine -> Summit
        normalizedPath = listOf(
            0.315f to 0.845f,
            0.455f to 0.805f,
            0.525f to 0.695f,
            0.515f to 0.625f,
            0.605f to 0.535f,
            0.655f to 0.415f,
            0.712f to 0.160f
        )
    )
)

private data class InstalledAppItem(
    val packageName: String,
    val label: String
)

/**
 * Computes continuous, meter-by-meter altitude interpolated smoothly between waypoints.
 */
private fun computeContinuousAltitude(world: SceneryWorld, progressInWorld: Float): Int {
    val p = progressInWorld.coerceIn(0f, 1f)
    val ms = world.milestones
    if (p <= 0f) return ms.first().altitudeMeters
    if (p >= 1f) return ms.last().altitudeMeters

    for (i in 0 until ms.lastIndex) {
        val start = ms[i]
        val end = ms[i + 1]
        if (p in start.fraction..end.fraction) {
            val span = (end.fraction - start.fraction).coerceAtLeast(0.0001f)
            val localT = ((p - start.fraction) / span).coerceIn(0f, 1f)
            return (start.altitudeMeters + (end.altitudeMeters - start.altitudeMeters) * localT).toInt()
        }
    }
    return ms.last().altitudeMeters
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

    // Sync initial state (including any elapsed time while app was closed/backgrounded)
    val initialSync = remember { FocusJourneyStore.syncBackgroundElapsed(ctx) }
    var isTimerRunning by remember { mutableStateOf(initialSync.first) }
    var sessionRemainingSec by remember { mutableIntStateOf(initialSync.second) }
    var totalFocusSeconds by remember { mutableLongStateOf(initialSync.third) }

    var selectedWorldIndex by remember { mutableIntStateOf(FocusJourneyStore.getSelectedWorld(ctx)) }
    var presetMinutes by remember { mutableIntStateOf(FocusJourneyStore.getPresetMinutes(ctx)) }
    var brownNoiseEnabled by remember { mutableStateOf(false) }

    // Gatekeeper config state
    var apiKey by remember { mutableStateOf(GatekeeperEngine.getApiKey(ctx)) }
    var goalText by remember { mutableStateOf(GatekeeperEngine.getGoal(ctx)) }
    var strictness by remember { mutableStateOf(GatekeeperEngine.getStrictness(ctx)) }
    var blockedPackages by remember { mutableStateOf(GatekeeperEngine.getBlockedPackages(ctx)) }
    var installedApps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var savedBanner by remember { mutableStateOf(false) }

    // Immersive system bars toggle when entering/exiting full screen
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

    // Reconcile background timer & accessibility status on every resume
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

    // Load installed launchable apps asynchronously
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

    // Foreground 1-second ticker that also checkpoints state for background resilience
    LaunchedEffect(isTimerRunning) {
        while (isTimerRunning && sessionRemainingSec > 0) {
            delay(1000L)
            sessionRemainingSec -= 1
            val prevWorldUnlocked = (totalFocusSeconds / FocusJourneyStore.SECONDS_PER_WORLD).toInt()
            totalFocusSeconds = FocusJourneyStore.addFocusSeconds(ctx, 1L)

            val newWorldUnlocked = (totalFocusSeconds / FocusJourneyStore.SECONDS_PER_WORLD).toInt()
            if (newWorldUnlocked > prevWorldUnlocked && newWorldUnlocked in 0..2) {
                selectedWorldIndex = newWorldUnlocked
                FocusJourneyStore.setSelectedWorld(ctx, newWorldUnlocked)
            }

            if (sessionRemainingSec <= 0) {
                isTimerRunning = false
                sessionRemainingSec = presetMinutes * 60
            }
            FocusJourneyStore.saveTimerState(ctx, isTimerRunning, sessionRemainingSec)
        }
    }

    // Procedural warm brown-noise soundscape while focusing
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

    val unlockedWorldMax = (totalFocusSeconds / FocusJourneyStore.SECONDS_PER_WORLD).toInt().coerceIn(0, 2)

    // FULL-SCREEN IMMERSIVE VIEW
    if (isFullScreen) {
        BackHandler { isFullScreen = false }
        FullScreenFocusView(
            world = SCENERY_WORLDS[selectedWorldIndex.coerceIn(0, 2)],
            totalFocusSeconds = totalFocusSeconds,
            sessionRemainingSec = sessionRemainingSec,
            presetMinutes = presetMinutes,
            isTimerRunning = isTimerRunning,
            brownNoiseEnabled = brownNoiseEnabled,
            onToggleBrownNoise = { brownNoiseEnabled = !brownNoiseEnabled },
            onToggleTimer = {
                isTimerRunning = !isTimerRunning
                FocusJourneyStore.saveTimerState(ctx, isTimerRunning, sessionRemainingSec)
            },
            onResetTimer = {
                isTimerRunning = false
                sessionRemainingSec = presetMinutes * 60
                FocusJourneyStore.saveTimerState(ctx, false, sessionRemainingSec)
            },
            onExitFullScreen = { isFullScreen = false }
        )
        return
    }

    // STANDARD DASHBOARD VIEW
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF06080E)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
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

                val totalHrs = totalFocusSeconds / 3600.0
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0xFF101624),
                    border = BorderStroke(
                        1.dp,
                        Brush.horizontalGradient(listOf(Color(0x6638BDF8), Color(0x66C084FC)))
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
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

            if (!serviceEnabled) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                        .clickable {
                            ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        },
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0x33F43F5E),
                    border = BorderStroke(1.dp, Color(0x80FB7185))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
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

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF0E1320))
                    .border(1.dp, Color(0xFF1E273B), RoundedCornerShape(16.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf("Focus Ascent", "Blocked Apps", "AI Memory").forEachIndexed { idx, label ->
                    val active = selectedTab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) Color(0xFF1D283E) else Color.Transparent)
                            .clickable { selectedTab = idx }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (active) Color.White else Color(0xFF64748B),
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            when (selectedTab) {
                0 -> FocusAscentTab(
                    totalFocusSeconds = totalFocusSeconds,
                    unlockedWorldMax = unlockedWorldMax,
                    selectedWorldIndex = selectedWorldIndex,
                    onSelectWorld = { idx ->
                        if (idx <= unlockedWorldMax) {
                            selectedWorldIndex = idx
                            FocusJourneyStore.setSelectedWorld(ctx, idx)
                        }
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
                        isTimerRunning = !isTimerRunning
                        FocusJourneyStore.saveTimerState(ctx, isTimerRunning, sessionRemainingSec)
                    },
                    onResetTimer = {
                        isTimerRunning = false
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

@Composable
private fun FullScreenFocusView(
    world: SceneryWorld,
    totalFocusSeconds: Long,
    sessionRemainingSec: Int,
    presetMinutes: Int,
    isTimerRunning: Boolean,
    brownNoiseEnabled: Boolean,
    onToggleBrownNoise: () -> Unit,
    onToggleTimer: () -> Unit,
    onResetTimer: () -> Unit,
    onExitFullScreen: () -> Unit
) {
    val worldStartSec = world.index * FocusJourneyStore.SECONDS_PER_WORLD
    val progressInWorld = ((totalFocusSeconds - worldStartSec).coerceIn(0L, FocusJourneyStore.SECONDS_PER_WORLD)
        .toFloat() / FocusJourneyStore.SECONDS_PER_WORLD.toFloat()).coerceIn(0f, 1f)

    val liveAltitude = computeContinuousAltitude(world, progressInWorld)
    val nextMilestone = world.milestones.firstOrNull { progressInWorld < it.fraction }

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
            progress = progressInWorld,
            isRunning = isTimerRunning,
            modifier = Modifier.fillMaxSize()
        )

        // Subtle readability gradient behind top-left HUD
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

        // Top-Left Faye-Style Editorial Timer & Live Continuous Altitude HUD
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 36.dp, top = 32.dp)
        ) {
            Text(
                text = if (isTimerRunning) "FOCUS" else "READY",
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

            // 4-segment milestone progress bar
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.width(240.dp)
            ) {
                for (seg in 0..3) {
                    val segStart = seg * 0.25f
                    val segFill = ((progressInWorld - segStart) / 0.25f).coerceIn(0f, 1f)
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

        // Tiny Cross ('✕') in the Upper-Right Corner to Exit Full Screen
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(22.dp)
                .size(34.dp)
                .clip(CircleShape)
                .background(Color(0x66090D16))
                .border(1.dp, Color(0x4DFFFFFF), CircleShape)
                .clickable { onExitFullScreen() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "✕",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold
            )
        }

        // Minimal Bottom Controls in Full-Screen
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 32.dp, vertical = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                modifier = Modifier.clickable { onToggleBrownNoise() },
                shape = RoundedCornerShape(999.dp),
                color = if (brownNoiseEnabled) Color(0x6610B981) else Color(0x66090D16),
                border = BorderStroke(
                    1.dp,
                    if (brownNoiseEnabled) Color(0xFF34D399) else Color(0x4DFFFFFF)
                )
            ) {
                Text(
                    text = if (brownNoiseEnabled) "Brown Noise • ON" else "Brown Noise",
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (sessionRemainingSec != presetMinutes * 60 || isTimerRunning) {
                    OutlinedButton(
                        onClick = onResetTimer,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color(0x80FFFFFF))
                    ) {
                        Text("Reset", color = Color.White, fontSize = 13.sp)
                    }
                }

                Button(
                    onClick = onToggleTimer,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isTimerRunning) Color(0xFFF43F5E) else Color.White
                    )
                ) {
                    Text(
                        text = if (isTimerRunning) "Pause" else "Start Climb",
                        color = if (isTimerRunning) Color.White else Color(0xFF07090F),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun FocusAscentTab(
    totalFocusSeconds: Long,
    unlockedWorldMax: Int,
    selectedWorldIndex: Int,
    onSelectWorld: (Int) -> Unit,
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
    val worldStartSec = selectedWorldIndex * FocusJourneyStore.SECONDS_PER_WORLD
    val progressInWorld = ((totalFocusSeconds - worldStartSec).coerceIn(0L, FocusJourneyStore.SECONDS_PER_WORLD)
        .toFloat() / FocusJourneyStore.SECONDS_PER_WORLD.toFloat()).coerceIn(0f, 1f)

    val liveAltitude = computeContinuousAltitude(world, progressInWorld)
    val nextMilestone = world.milestones.firstOrNull { progressInWorld < it.fraction }

    val mins = sessionRemainingSec / 60
    val secs = sessionRemainingSec % 60
    val formattedClock = String.format(Locale.getDefault(), "%02d:%02d", mins, secs)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 3 Progressive World Selector Strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SCENERY_WORLDS.forEach { w ->
                    val unlocked = w.index <= unlockedWorldMax
                    val selected = w.index == selectedWorldIndex
                    val borderColor by animateColorAsState(
                        if (selected) w.accent else if (unlocked) Color(0xFF28344E) else Color(0xFF151B28),
                        label = "worldBorder"
                    )
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(enabled = unlocked) { onSelectWorld(w.index) },
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) Color(0xFF131B2E) else Color(0xFF0C101A),
                        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = if (unlocked) "STAGE ${w.index + 1}" else "LOCKED • ${w.index * 12}H",
                                color = if (unlocked) w.accent else Color(0xFF475569),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = w.name,
                                color = if (unlocked) Color.White else Color(0xFF64748B),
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

        // Main Illustrated Scenery Card with Live Altitude Meter & Full-Screen Trigger
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .border(1.dp, Color(0xFF28354F), RoundedCornerShape(28.dp))
            ) {
                SceneryArtworkWithTrail(
                    world = world,
                    progress = progressInWorld,
                    isRunning = isTimerRunning,
                    modifier = Modifier.fillMaxSize()
                )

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

                // Top-left Editorial Timer & Continuous Live Altitude HUD
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(24.dp)
                ) {
                    Text(
                        text = if (isTimerRunning) "FOCUS" else "READY",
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
                            val segFill = ((progressInWorld - segStart) / 0.25f).coerceIn(0f, 1f)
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

                // Top-Right Controls: Brown Noise + Full-Screen Button
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier.clickable { onToggleBrownNoise() },
                        shape = RoundedCornerShape(999.dp),
                        color = if (brownNoiseEnabled) Color(0x6610B981) else Color(0x73090D16),
                        border = BorderStroke(
                            1.dp,
                            if (brownNoiseEnabled) Color(0xFF34D399) else Color(0x4DFFFFFF)
                        )
                    ) {
                        Text(
                            text = if (brownNoiseEnabled) "Brown Noise • ON" else "Brown Noise",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0x73090D16))
                            .border(1.dp, Color(0x4DFFFFFF), CircleShape)
                            .clickable { onEnterFullScreen() },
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

                // Bottom Timer Controls Dock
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
                            Surface(
                                modifier = Modifier.clickable { onSelectPreset(minsOption) },
                                shape = RoundedCornerShape(10.dp),
                                color = if (active) Color(0x4DFFFFFF) else Color(0x590F172A),
                                border = BorderStroke(
                                    1.dp,
                                    if (active) Color.White else Color(0x40FFFFFF)
                                )
                            ) {
                                Text(
                                    text = "${minsOption}m",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (sessionRemainingSec != presetMinutes * 60 || isTimerRunning) {
                            OutlinedButton(
                                onClick = onResetTimer,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, Color(0x80FFFFFF)),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text("Reset", color = Color.White, fontSize = 13.sp)
                            }
                        }

                        Button(
                            onClick = onToggleTimer,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isTimerRunning) Color(0xFFF43F5E) else Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = if (isTimerRunning) "Pause" else "Start Climb",
                                color = if (isTimerRunning) Color.White else Color(0xFF07090F),
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }

        // Landmark Checkpoints Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = Color(0xFF0D121D),
                border = BorderStroke(1.dp, Color(0xFF1E2638))
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "${world.name.uppercase()} CHECKPOINTS",
                        color = world.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                    world.milestones.forEach { m ->
                        val reached = progressInWorld >= m.fraction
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
    val infinite = rememberInfiniteTransition(label = "climberBeacon")
    val pulse by infinite.animateFloat(
        initialValue = 0.75f,
        targetValue = 1.38f,
        animationSpec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse"
    )

    Box(modifier = modifier) {
        Image(
            painter = painterResource(id = world.drawableRes),
            contentDescription = world.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val points = world.normalizedPath.map { (nx, ny) -> Offset(w * nx, h * ny) }
            drawActiveClimbOverlay(
                points = points,
                progress = progress,
                trailColor = world.trailColor,
                pulse = pulse,
                isRunning = isRunning
            )
        }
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

    val totalSegments = points.lastIndex
    val exactPos = (progress.coerceIn(0f, 1f)) * totalSegments
    val fullSegs = exactPos.toInt().coerceAtMost(totalSegments - 1)
    val segFraction = exactPos - fullSegs

    // Glowing completed portion of the trail
    for (i in 0 until fullSegs) {
        drawLine(
            color = trailColor,
            start = points[i],
            end = points[i + 1],
            strokeWidth = 6f,
            cap = StrokeCap.Round
        )
    }

    val startPt = points[fullSegs]
    val endPt = points[(fullSegs + 1).coerceAtMost(points.lastIndex)]
    val currentMarker = Offset(
        x = startPt.x + (endPt.x - startPt.x) * segFraction,
        y = startPt.y + (endPt.y - startPt.y) * segFraction
    )

    if (progress > 0f) {
        drawLine(
            color = trailColor,
            start = startPt,
            end = currentMarker,
            strokeWidth = 6f,
            cap = StrokeCap.Round
        )
    }

    // Glowing live climber position marker
    drawCircle(
        color = trailColor.copy(alpha = if (isRunning) 0.42f else 0.25f),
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

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onTogglePackage(app.packageName) },
                    shape = RoundedCornerShape(16.dp),
                    color = if (isBlocked) Color(0xFF131B2E) else Color(0xFF0C101A),
                    border = BorderStroke(
                        1.dp,
                        if (isBlocked) Color(0xFF3B82F6) else Color(0xFF1A2233)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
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
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 28.dp)
    ) {
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = Color(0xFF0D121D),
                border = BorderStroke(1.dp, Color(0xFF1E2638))
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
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
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onStrictnessChange(level) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (active) Color(0xFF2563EB) else Color(0xFF131A29),
                                border = BorderStroke(
                                    1.dp,
                                    if (active) Color(0xFF93C5FD) else Color(0xFF263147)
                                )
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 10.dp),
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
                    }

                    Button(
                        onClick = onSave,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF3B82F6))
                    ) {
                        Text(
                            text = if (savedBanner) "Saved ✓" else "Save Configuration",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = Color(0xFF0D121D),
                border = BorderStroke(1.dp, Color(0xFF1E2638))
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
