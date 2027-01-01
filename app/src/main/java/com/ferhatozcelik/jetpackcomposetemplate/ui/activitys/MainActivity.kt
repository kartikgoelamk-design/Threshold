package com.ferhatozcelik.jetpackcomposetemplate.ui.activitys

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.Random
import kotlin.math.cos
import kotlin.math.sin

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
}

private data class WorldMilestone(
    val altitudeLabel: String,
    val title: String,
    val fraction: Float
)

private data class SceneryWorld(
    val index: Int,
    val name: String,
    val subtitle: String,
    val accent: Color,
    val milestones: List<WorldMilestone>
)

private val SCENERY_WORLDS = listOf(
    SceneryWorld(
        index = 0,
        name = "Sea to Summit",
        subtitle = "0 – 12 HRS • ALPINE COAST",
        accent = Color(0xFF38BDF8),
        milestones = listOf(
            WorldMilestone("0 M", "RIVER MOUTH", 0.0f),
            WorldMilestone("340 M", "LOWER LAKE", 0.28f),
            WorldMilestone("1,850 M", "WEST RIDGE", 0.65f),
            WorldMilestone("2,960 M", "SUMMIT PEAK", 1.0f)
        )
    ),
    SceneryWorld(
        index = 1,
        name = "Night Climb",
        subtitle = "12 – 24 HRS • STARLIGHT ASCENT",
        accent = Color(0xFFC084FC),
        milestones = listOf(
            WorldMilestone("2,960 M", "BASE CAMP", 0.0f),
            WorldMilestone("3,670 M", "CAMP 1", 0.32f),
            WorldMilestone("4,380 M", "CAMP 2", 0.68f),
            WorldMilestone("5,230 M", "STARLIGHT SUMMIT", 1.0f)
        )
    ),
    SceneryWorld(
        index = 2,
        name = "Golden Ridge",
        subtitle = "24 – 36 HRS • CONTOUR BEACON",
        accent = Color(0xFFFBBF24),
        milestones = listOf(
            WorldMilestone("5,230 M", "DUSK TRAILHEAD", 0.0f),
            WorldMilestone("6,100 M", "LANTERN PASS", 0.35f),
            WorldMilestone("7,050 M", "HIGH CREST", 0.72f),
            WorldMilestone("8,163 M", "GOLDEN BEACON", 1.0f)
        )
    )
)

private data class InstalledAppItem(
    val packageName: String,
    val label: String
)

@Composable
private fun ThresholdDashboardApp() {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var selectedTab by remember { mutableIntStateOf(0) }
    var serviceEnabled by remember { mutableStateOf(isAccessibilityServiceEnabled(ctx)) }

    // Persistent focus journey state
    var totalFocusSeconds by remember { mutableLongStateOf(FocusJourneyStore.getTotalFocusSeconds(ctx)) }
    var selectedWorldIndex by remember { mutableIntStateOf(FocusJourneyStore.getSelectedWorld(ctx)) }
    var presetMinutes by remember { mutableIntStateOf(FocusJourneyStore.getPresetMinutes(ctx)) }
    var sessionRemainingSec by remember { mutableIntStateOf(presetMinutes * 60) }
    var isTimerRunning by remember { mutableStateOf(false) }
    var brownNoiseEnabled by remember { mutableStateOf(false) }

    // Gatekeeper config state
    var apiKey by remember { mutableStateOf(GatekeeperEngine.getApiKey(ctx)) }
    var goalText by remember { mutableStateOf(GatekeeperEngine.getGoal(ctx)) }
    var strictness by remember { mutableStateOf(GatekeeperEngine.getStrictness(ctx)) }
    var blockedPackages by remember { mutableStateOf(GatekeeperEngine.getBlockedPackages(ctx)) }
    var installedApps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var savedBanner by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                serviceEnabled = isAccessibilityServiceEnabled(ctx)
                blockedPackages = GatekeeperEngine.getBlockedPackages(ctx)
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

    // Live countdown ticker that persists progress every second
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
            // Editorial Luxury Header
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

            // Clean Glassmorphic Navigation Bar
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
                        }
                    },
                    sessionRemainingSec = sessionRemainingSec,
                    isTimerRunning = isTimerRunning,
                    brownNoiseEnabled = brownNoiseEnabled,
                    onToggleBrownNoise = { brownNoiseEnabled = !brownNoiseEnabled },
                    onToggleTimer = { isTimerRunning = !isTimerRunning },
                    onResetTimer = {
                        isTimerRunning = false
                        sessionRemainingSec = presetMinutes * 60
                    }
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
    onResetTimer: () -> Unit
) {
    val world = SCENERY_WORLDS[selectedWorldIndex.coerceIn(0, 2)]
    val worldStartSec = selectedWorldIndex * FocusJourneyStore.SECONDS_PER_WORLD
    val progressInWorld = ((totalFocusSeconds - worldStartSec).coerceIn(0L, FocusJourneyStore.SECONDS_PER_WORLD)
        .toFloat() / FocusJourneyStore.SECONDS_PER_WORLD.toFloat()).coerceIn(0f, 1f)

    val currentMilestoneIndex = world.milestones.indexOfLast { progressInWorld >= it.fraction }.coerceAtLeast(0)
    val currentMilestone = world.milestones[currentMilestoneIndex]
    val nextMilestone = world.milestones.getOrNull(currentMilestoneIndex + 1)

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
                                text = if (unlocked) "WORLD ${w.index + 1}" else "LOCKED • ${w.index * 12}H",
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

        // Full Painterly Illustrated Scenery Canvas Card
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .border(1.dp, Color(0xFF28354F), RoundedCornerShape(28.dp))
            ) {
                ProgressiveSceneryCanvas(
                    worldIndex = selectedWorldIndex,
                    progress = progressInWorld,
                    isRunning = isTimerRunning,
                    modifier = Modifier.fillMaxSize()
                )

                // Soft readability vignette behind top-left HUD
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0x99050811), Color.Transparent)
                            )
                        )
                )

                // Top-left Editorial Timer & Altitude HUD
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(24.dp)
                ) {
                    Text(
                        text = if (isTimerRunning) "FOCUSING • ${world.name.uppercase()}" else "FOCUS",
                        color = Color(0xFFFDE68A),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.4.sp
                    )
                    Text(
                        text = formattedClock,
                        color = Color.White,
                        fontSize = 56.sp,
                        fontWeight = FontWeight.Light,
                        letterSpacing = (-1.5).sp
                    )

                    Spacer(Modifier.height(6.dp))

                    // 4-segment milestone progress bar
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
                        text = "ALTITUDE   ${currentMilestone.altitudeLabel} (${(progressInWorld * 12f).format1()} / 12.0 HRS)",
                        color = Color(0xFFF1F5F9),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.2.sp
                    )
                    Text(
                        text = if (nextMilestone != null) {
                            "NEXT   ${nextMilestone.title} (${nextMilestone.altitudeLabel})"
                        } else {
                            "SUMMIT REACHED • NEXT WORLD UNLOCKED"
                        },
                        color = Color(0xFFCBD5E1),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 1.1.sp
                    )
                }

                // Top-Right Ambient Brown Noise Pill
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(20.dp)
                        .clickable { onToggleBrownNoise() },
                    shape = RoundedCornerShape(999.dp),
                    color = if (brownNoiseEnabled) Color(0x6610B981) else Color(0x660B101D),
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

                // Bottom Timer Controls Dock
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xE605080E))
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
                                color = if (active) Color(0x4DFFFFFF) else Color(0x4D0F172A),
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
                                text = "${m.altitudeLabel} • ${(m.fraction * 12).toInt()}h",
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
private fun ProgressiveSceneryCanvas(
    worldIndex: Int,
    progress: Float,
    isRunning: Boolean,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "sceneryMotion")
    val beaconPulse by infinite.animateFloat(
        initialValue = 0.75f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "beacon"
    )
    val drift by infinite.animateFloat(
        initialValue = -10f,
        targetValue = 10f,
        animationSpec = infiniteRepeatable(tween(5500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "mistDrift"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        when (worldIndex) {
            0 -> drawSeaToSummitPainted(w, h, progress, beaconPulse, drift, isRunning)
            1 -> drawNightClimbPainted(w, h, progress, beaconPulse, drift, isRunning)
            else -> drawGoldenRidgePainted(w, h, progress, beaconPulse, drift, isRunning)
        }
    }
}

private fun DrawScope.drawMapLabel(
    title: String,
    subtitle: String,
    x: Float,
    y: Float,
    titleColor: Int = android.graphics.Color.argb(220, 226, 232, 240),
    subColor: Int = android.graphics.Color.argb(175, 148, 163, 184)
) {
    drawIntoCanvas { canvas ->
        val p1 = Paint().apply {
            color = titleColor
            textSize = 23f
            isAntiAlias = true
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.12f
            setShadowLayer(6f, 0f, 2f, android.graphics.Color.BLACK)
        }
        val p2 = Paint().apply {
            color = subColor
            textSize = 20f
            isAntiAlias = true
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            letterSpacing = 0.1f
            setShadowLayer(6f, 0f, 2f, android.graphics.Color.BLACK)
        }
        canvas.nativeCanvas.drawText(title, x, y, p1)
        canvas.nativeCanvas.drawText(subtitle, x, y + 25f, p2)
    }
}

private fun DrawScope.drawPineTree(cx: Float, baseY: Float, scale: Float, foliage: Color, shadow: Color) {
    val h = 28f * scale
    val w = 15f * scale
    // Shadow side
    val leftTri = Path().apply {
        moveTo(cx, baseY - h)
        lineTo(cx - w, baseY)
        lineTo(cx, baseY)
        close()
    }
    // Sunlit side
    val rightTri = Path().apply {
        moveTo(cx, baseY - h)
        lineTo(cx, baseY)
        lineTo(cx + w, baseY)
        close()
    }
    drawPath(leftTri, shadow)
    drawPath(rightTri, foliage)
}

private fun DrawScope.drawSeaToSummitPainted(
    w: Float,
    h: Float,
    progress: Float,
    pulse: Float,
    drift: Float,
    isRunning: Boolean
) {
    // 1. Deep Alpine Sky & Horizon Atmospheric Gradient
    drawRect(
        brush = Brush.verticalGradient(
            listOf(Color(0xFF14284B), Color(0xFF234E70), Color(0xFF3A7CA5))
        )
    )

    // 2. Distant Mist-Shrouded Background Mountain Range
    val backRange = Path().apply {
        moveTo(w * 0.25f, h * 0.42f)
        lineTo(w * 0.46f, h * 0.16f)
        lineTo(w * 0.62f, h * 0.28f)
        lineTo(w * 0.85f, h * 0.10f)
        lineTo(w, h * 0.24f)
        lineTo(w, h * 0.55f)
        lineTo(w * 0.25f, h * 0.55f)
        close()
    }
    drawPath(
        backRange,
        Brush.verticalGradient(listOf(Color(0xFF4A6FA5), Color(0xFF2C4975)))
    )

    // 3. Coastal Ocean Bay on Top-Left with Turquoise Shallows & Shoreline Foam
    val seaPath = Path().apply {
        moveTo(0f, 0f)
        lineTo(w * 0.54f, 0f)
        cubicTo(w * 0.48f, h * 0.22f, w * 0.34f, h * 0.38f, w * 0.15f, h * 0.52f)
        lineTo(0f, h * 0.58f)
        close()
    }
    drawPath(
        seaPath,
        Brush.linearGradient(
            listOf(Color(0xFF184E77), Color(0xFF1E6091), Color(0xFF34A0A4), Color(0xFF76C893)),
            start = Offset(0f, 0f),
            end = Offset(w * 0.48f, h * 0.46f)
        )
    )

    // Subtle sea ripples
    for (r in 0..4) {
        val ry = h * (0.14f + r * 0.07f)
        val rx = w * (0.08f + r * 0.04f)
        drawLine(
            color = Color(0x40CAF0F8),
            start = Offset(rx, ry),
            end = Offset(rx + 46f, ry),
            strokeWidth = 2.5f,
            cap = StrokeCap.Round
        )
    }

    // 4. Rolling Emerald Foothills & Sunlit Meadow Slopes
    val valleyBack = Path().apply {
        moveTo(0f, h * 0.50f)
        cubicTo(w * 0.24f, h * 0.34f, w * 0.52f, h * 0.22f, w, h * 0.16f)
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    drawPath(
        valleyBack,
        Brush.verticalGradient(listOf(Color(0xFF386641), Color(0xFF2B5334), Color(0xFF1B3A26)))
    )

    val valleyFront = Path().apply {
        moveTo(0f, h * 0.62f)
        cubicTo(w * 0.22f, h * 0.54f, w * 0.44f, h * 0.66f, w * 0.68f, h * 0.78f)
        lineTo(w, h * 0.85f)
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    drawPath(
        valleyFront,
        Brush.verticalGradient(listOf(Color(0xFF2D6A4F), Color(0xFF1B4332), Color(0xFF0B2218)))
    )

    // 5. Winding River from Coast into the Lower Lake
    val riverPath = Path().apply {
        moveTo(w * 0.17f, h * 0.50f)
        cubicTo(w * 0.14f, h * 0.58f, w * 0.21f, h * 0.64f, w * 0.23f, h * 0.71f)
    }
    drawPath(
        riverPath,
        color = Color(0xFF52B69A),
        style = Stroke(width = 7f, cap = StrokeCap.Round)
    )

    // Lower Lake with shoreline glow
    drawOval(
        color = Color(0x5590E0EF),
        topLeft = Offset(w * 0.14f, h * 0.69f),
        size = Size(w * 0.19f, h * 0.065f)
    )
    drawOval(
        brush = Brush.horizontalGradient(listOf(Color(0xFF1E6091), Color(0xFF4EA8DE))),
        topLeft = Offset(w * 0.15f, h * 0.695f),
        size = Size(w * 0.17f, h * 0.055f)
    )

    // 6. Towering Faceted Alpenglow Peak (Right Side)
    val summitPt = Offset(w * 0.78f, h * 0.17f)

    // Shadowed West Face of Mountain
    val westFace = Path().apply {
        moveTo(w * 0.34f, h * 0.82f)
        lineTo(w * 0.53f, h * 0.45f)
        lineTo(w * 0.64f, h * 0.35f)
        lineTo(summitPt.x, summitPt.y)
        lineTo(w * 0.72f, h * 0.58f)
        lineTo(w * 0.56f, h * 0.88f)
        close()
    }
    drawPath(
        westFace,
        Brush.verticalGradient(listOf(Color(0xFF4A5568), Color(0xFF2D3748), Color(0xFF1A202C)))
    )

    // Sunlit Alpenglow East Face of Mountain
    val eastFace = Path().apply {
        moveTo(summitPt.x, summitPt.y)
        lineTo(w * 0.90f, h * 0.34f)
        lineTo(w * 1.03f, h * 0.54f)
        lineTo(w * 1.03f, h * 0.92f)
        lineTo(w * 0.56f, h * 0.88f)
        lineTo(w * 0.72f, h * 0.58f)
        close()
    }
    drawPath(
        eastFace,
        Brush.linearGradient(
            listOf(Color(0xFFE5989B), Color(0xFFB5838D), Color(0xFF4A4E69)),
            start = summitPt,
            end = Offset(w * 0.95f, h * 0.85f)
        )
    )

    // Warm Golden-Pink Snowpack on Upper Ridges
    val snowCap = Path().apply {
        moveTo(summitPt.x, summitPt.y)
        lineTo(w * 0.68f, h * 0.32f)
        lineTo(w * 0.73f, h * 0.29f)
        lineTo(w * 0.77f, h * 0.36f)
        lineTo(w * 0.82f, h * 0.28f)
        lineTo(w * 0.89f, h * 0.35f)
        lineTo(w * 0.84f, h * 0.24f)
        close()
    }
    drawPath(
        snowCap,
        Brush.verticalGradient(listOf(Color(0xFFFFF1E6), Color(0xFFFCD5CE)))
    )

    // Drifting Valley Mist Layer
    drawOval(
        color = Color(0x1FFFFFFF),
        topLeft = Offset(w * 0.36f + drift, h * 0.54f),
        size = Size(w * 0.34f, h * 0.08f)
    )

    // 7. Clustered Alpine Pine Trees along Foothills & Ridge
    val trees = listOf(
        Triple(0.10f, 0.76f, 0.9f), Triple(0.13f, 0.80f, 1.1f), Triple(0.35f, 0.73f, 0.85f),
        Triple(0.39f, 0.76f, 1.05f), Triple(0.43f, 0.72f, 0.8f), Triple(0.50f, 0.68f, 0.9f),
        Triple(0.55f, 0.74f, 1.1f), Triple(0.62f, 0.79f, 1.0f), Triple(0.88f, 0.76f, 1.15f),
        Triple(0.93f, 0.81f, 0.95f)
    )
    trees.forEach { (tx, ty, sc) ->
        drawPineTree(w * tx, h * ty, sc, Color(0xFF2D6A4F), Color(0xFF132A13))
    }

    // 8. On-Map Editorial Landmark Callouts
    drawMapLabel("RIVER MOUTH", "0 M", w * 0.14f, h * 0.46f)
    drawMapLabel("LOWER LAKE", "340 M", w * 0.15f, h * 0.80f)
    drawMapLabel("WEST RIDGE", "1,850 M", w * 0.47f, h * 0.43f)
    drawMapLabel("SUMMIT", "2,960 M", w * 0.81f, h * 0.16f)

    // 9. Winding Climbing Trail & Live Hiker Beacon
    val trailPoints = listOf(
        Offset(w * 0.17f, h * 0.51f),
        Offset(w * 0.23f, h * 0.71f),
        Offset(w * 0.41f, h * 0.66f),
        Offset(w * 0.56f, h * 0.47f),
        Offset(w * 0.69f, h * 0.33f),
        summitPt
    )
    drawTrailAndMarker(trailPoints, progress, Color(0xFFFDE047), Color(0xFF7DD3FC), pulse, isRunning)
}

private fun DrawScope.drawNightClimbPainted(
    w: Float,
    h: Float,
    progress: Float,
    pulse: Float,
    drift: Float,
    isRunning: Boolean
) {
    // 1. Deep Starlight Indigo Sky
    drawRect(
        brush = Brush.verticalGradient(
            listOf(Color(0xFF040711), Color(0xFF0B132B), Color(0xFF1C2541))
        )
    )

    // Subtle Purple-Blue Nebula Glow
    drawCircle(
        brush = Brush.radialGradient(
            listOf(Color(0x337C3AED), Color.Transparent),
            center = Offset(w * 0.68f, h * 0.22f),
            radius = w * 0.45f
        ),
        radius = w * 0.45f,
        center = Offset(w * 0.68f, h * 0.22f)
    )

    // Starfield
    val stars = listOf(
        Triple(0.10f, 0.10f, 2.2f), Triple(0.24f, 0.18f, 1.8f), Triple(0.38f, 0.08f, 2.5f),
        Triple(0.54f, 0.15f, 1.6f), Triple(0.66f, 0.09f, 2.3f), Triple(0.89f, 0.11f, 2.0f),
        Triple(0.93f, 0.26f, 1.7f), Triple(0.18f, 0.31f, 2.1f), Triple(0.46f, 0.26f, 1.9f),
        Triple(0.61f, 0.29f, 2.4f)
    )
    stars.forEach { (sx, sy, rad) ->
        drawCircle(Color(0xE6FFFFFF), radius = rad, center = Offset(w * sx, h * sy))
    }

    // Glowing Crescent Moon
    val moonPt = Offset(w * 0.85f, h * 0.16f)
    drawCircle(Color(0x26FEF08A), radius = 42f * pulse, center = moonPt)
    drawCircle(Color(0xFFFEF08A), radius = 20f, center = moonPt)
    drawCircle(Color(0xFF0A1124), radius = 17f, center = Offset(moonPt.x - 8f, moonPt.y - 4f))

    // Distant Ridge Silhouette
    val backPeak = Path().apply {
        moveTo(0f, h * 0.66f)
        lineTo(w * 0.32f, h * 0.42f)
        lineTo(w * 0.56f, h * 0.52f)
        lineTo(w * 0.88f, h * 0.28f)
        lineTo(w, h * 0.40f)
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    drawPath(backPeak, Color(0xFF111827))

    // Main High-Altitude Night Peak
    val summitPt = Offset(w * 0.76f, h * 0.21f)
    val mainPeak = Path().apply {
        moveTo(0f, h * 0.80f)
        lineTo(w * 0.36f, h * 0.55f)
        lineTo(w * 0.58f, h * 0.38f)
        lineTo(summitPt.x, summitPt.y)
        lineTo(w, h * 0.46f)
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    drawPath(
        mainPeak,
        Brush.verticalGradient(listOf(Color(0xFF1E293B), Color(0xFF0F172A), Color(0xFF060913)))
    )

    // Moonlight Rim Highlight along Summit Slope
    val moonRim = Path().apply {
        moveTo(summitPt.x, summitPt.y)
        lineTo(w * 0.87f, h * 0.34f)
        lineTo(w * 0.81f, h * 0.36f)
        lineTo(w * 0.75f, h * 0.29f)
        close()
    }
    drawPath(moonRim, Color(0x66CBD5E1))

    // Drifting Cloud Band
    drawOval(
        color = Color(0x1493C5FD),
        topLeft = Offset(w * 0.25f - drift, h * 0.56f),
        size = Size(w * 0.44f, h * 0.07f)
    )

    // Warm Glowing Base Camps
    val camps = listOf(
        Offset(w * 0.16f, h * 0.76f),
        Offset(w * 0.43f, h * 0.58f),
        Offset(w * 0.63f, h * 0.40f)
    )
    camps.forEach { camp ->
        drawCircle(Color(0x4DFBBF24), radius = 14f * pulse, center = camp)
        drawCircle(Color(0xFFFDE047), radius = 4.5f, center = camp)
    }

    drawMapLabel("BASE CAMP", "2,960 M", w * 0.13f, h * 0.83f)
    drawMapLabel("CAMP 1", "3,670 M", w * 0.36f, h * 0.65f)
    drawMapLabel("CAMP 2", "4,380 M", w * 0.54f, h * 0.34f)
    drawMapLabel("SUMMIT", "5,230 M", w * 0.79f, h * 0.20f)

    val trailPoints = listOf(
        Offset(w * 0.16f, h * 0.76f),
        Offset(w * 0.32f, h * 0.68f),
        Offset(w * 0.43f, h * 0.58f),
        Offset(w * 0.56f, h * 0.48f),
        Offset(w * 0.63f, h * 0.40f),
        summitPt
    )
    drawTrailAndMarker(trailPoints, progress, Color(0xFFC084FC), Color(0xFFFDE047), pulse, isRunning)
}

private fun DrawScope.drawGoldenRidgePainted(
    w: Float,
    h: Float,
    progress: Float,
    pulse: Float,
    drift: Float,
    isRunning: Boolean
) {
    // 1. Deep Emerald-Teal Topographic Sanctuary
    drawRect(
        brush = Brush.verticalGradient(
            listOf(Color(0xFF06161E), Color(0xFF0B252E), Color(0xFF10343B))
        )
    )

    val peakCenter = Offset(w * 0.78f, h * 0.24f)

    // 2. Layered Topographic Elevation Terraces
    for (ring in 8 downTo 1) {
        val radius = ring * (w * 0.105f)
        drawCircle(
            color = if (ring % 2 == 0) Color(0x2210B981) else Color(0x1406B6D4),
            radius = radius,
            center = peakCenter
        )
        drawCircle(
            color = Color(0x4034D399),
            radius = radius,
            center = peakCenter,
            style = Stroke(width = 2f)
        )
    }

    // Secondary Ridge Contours on Left
    val leftHill = Offset(w * 0.22f, h * 0.74f)
    for (ring in 4 downTo 1) {
        drawCircle(
            color = Color(0x2B2DD4BF),
            radius = ring * (w * 0.08f),
            center = leftHill,
            style = Stroke(width = 1.8f)
        )
    }

    // Golden Sunrise Rays from Beacon
    drawCircle(
        brush = Brush.radialGradient(
            listOf(Color(0x55FBBF24), Color(0x1AF59E0B), Color.Transparent),
            center = peakCenter,
            radius = w * 0.42f * pulse
        ),
        radius = w * 0.42f * pulse,
        center = peakCenter
    )

    drawMapLabel("TRAILHEAD", "5,230 M", w * 0.12f, h * 0.85f)
    drawMapLabel("LANTERN PASS", "6,100 M", w * 0.36f, h * 0.65f)
    drawMapLabel("HIGH CREST", "7,050 M", w * 0.54f, h * 0.41f)
    drawMapLabel("BEACON", "8,163 M", w * 0.81f, h * 0.22f)

    val trailPoints = listOf(
        Offset(w * 0.15f, h * 0.79f),
        Offset(w * 0.31f, h * 0.71f),
        Offset(w * 0.43f, h * 0.58f),
        Offset(w * 0.57f, h * 0.47f),
        Offset(w * 0.68f, h * 0.35f),
        peakCenter
    )
    drawTrailAndMarker(trailPoints, progress, Color(0xFFFBBF24), Color(0xFFFEF08A), pulse, isRunning)
}

private fun DrawScope.drawTrailAndMarker(
    points: List<Offset>,
    progress: Float,
    trailColor: Color,
    beaconColor: Color,
    pulse: Float,
    isRunning: Boolean
) {
    if (points.size < 2) return

    // Remaining path (crisp dashed trail)
    for (i in 0 until points.lastIndex) {
        drawLine(
            color = Color(0x59FFFFFF),
            start = points[i],
            end = points[i + 1],
            strokeWidth = 4f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
        )
    }

    val totalSegments = points.lastIndex
    val exactPos = (progress.coerceIn(0f, 1f)) * totalSegments
    val fullSegs = exactPos.toInt().coerceAtMost(totalSegments - 1)
    val segFraction = exactPos - fullSegs

    // Completed glowing trail
    for (i in 0 until fullSegs) {
        drawLine(
            color = trailColor,
            start = points[i],
            end = points[i + 1],
            strokeWidth = 6.5f,
            cap = StrokeCap.Round
        )
    }

    val startPt = points[fullSegs]
    val endPt = points[(fullSegs + 1).coerceAtMost(points.lastIndex)]
    val currentMarker = Offset(
        x = startPt.x + (endPt.x - startPt.x) * segFraction,
        y = startPt.y + (endPt.y - startPt.y) * segFraction
    )

    drawLine(
        color = trailColor,
        start = startPt,
        end = currentMarker,
        strokeWidth = 6.5f,
        cap = StrokeCap.Round
    )

    // Summit Beacon
    val summit = points.last()
    drawCircle(
        color = beaconColor.copy(alpha = 0.28f),
        radius = 26f * pulse,
        center = summit
    )
    drawCircle(color = beaconColor, radius = 6.5f, center = summit)

    // Active Hiker Marker
    drawCircle(
        color = Color.White.copy(alpha = if (isRunning) 0.35f else 0.20f),
        radius = 20f * (if (isRunning) pulse else 1f),
        center = currentMarker
    )
    drawCircle(color = Color.White, radius = 7.5f, center = currentMarker)
    drawCircle(color = trailColor, radius = 4f, center = currentMarker)
}

private fun Float.format1(): String = String.format(Locale.getDefault(), "%.1f", this)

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
