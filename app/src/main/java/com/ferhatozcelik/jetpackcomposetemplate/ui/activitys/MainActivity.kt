package com.ferhatozcelik.jetpackcomposetemplate.ui.activitys

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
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
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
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
import kotlinx.coroutines.withContext
import java.util.Locale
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
            WorldMilestone("340 M", "THE LOWER LAKE", 0.28f),
            WorldMilestone("1,850 M", "WEST RIDGE", 0.65f),
            WorldMilestone("2,960 M", "SUMMIT PEAK", 1.0f)
        )
    ),
    SceneryWorld(
        index = 1,
        name = "Night Climb",
        subtitle = "12 – 24 HRS • STARLIGHT ASCENT",
        accent = Color(0xFFA78BFA),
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

    // Gatekeeper config state
    var apiKey by remember { mutableStateOf(GatekeeperEngine.getApiKey(ctx)) }
    var goalText by remember { mutableStateOf(GatekeeperEngine.getGoal(ctx)) }
    var strictness by remember { mutableStateOf(GatekeeperEngine.getStrictness(ctx)) }
    var blockedPackages by remember { mutableStateOf(GatekeeperEngine.getBlockedPackages(ctx)) }
    var installedApps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var savedBanner by remember { mutableStateOf(false) }

    // Refresh accessibility state when returning from Settings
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

    // Live countdown ticker that saves progress every second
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

    val unlockedWorldMax = (totalFocusSeconds / FocusJourneyStore.SECONDS_PER_WORLD).toInt().coerceIn(0, 2)

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF07090F)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top Luxury Header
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
                        letterSpacing = 2.sp
                    )
                    Text(
                        text = "Focus & Gatekeeper",
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Total cumulative focus pill
                val totalHrs = totalFocusSeconds / 3600.0
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0xFF111726),
                    border = BorderStroke(1.dp, Color(0xFF26324A))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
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

            // Accessibility warning banner if turned off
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

            // Clean Segmented Navigation Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF0F1420))
                    .border(1.dp, Color(0xFF1E2638), RoundedCornerShape(16.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf("Focus Ascent", "Blocked Apps", "AI Memory").forEachIndexed { idx, label ->
                    val active = selectedTab == idx
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) Color(0xFF1E293B) else Color.Transparent)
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
    onToggleTimer: () -> Unit,
    onResetTimer: () -> Unit
) {
    val world = SCENERY_WORLDS[selectedWorldIndex.coerceIn(0, 2)]
    val worldStartSec = selectedWorldIndex * FocusJourneyStore.SECONDS_PER_WORLD
    val progressInWorld = ((totalFocusSeconds - worldStartSec).coerceIn(0L, FocusJourneyStore.SECONDS_PER_WORLD)
        .toFloat() / FocusJourneyStore.SECONDS_PER_WORLD.toFloat()).coerceIn(0f, 1f)

    // Calculate current altitude & next landmark along the 12-hour climb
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
        // World Selector Strip (3 Progressive 12-Hour Sceneries)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SCENERY_WORLDS.forEach { w ->
                    val unlocked = w.index <= unlockedWorldMax
                    val selected = w.index == selectedWorldIndex
                    val borderColor by animateColorAsState(
                        if (selected) w.accent else if (unlocked) Color(0xFF263147) else Color(0xFF151B28),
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

        // Hero Progressive Scenery Card (Inspired by Sea-to-Summit / Night Climb / Golden Ridge)
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(360.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .border(1.dp, Color(0xFF26324A), RoundedCornerShape(28.dp))
            ) {
                ProgressiveSceneryCanvas(
                    worldIndex = selectedWorldIndex,
                    progress = progressInWorld,
                    isRunning = isTimerRunning,
                    modifier = Modifier.fillMaxSize()
                )

                // Top-left Faye-style clean HUD overlay
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(24.dp)
                ) {
                    Text(
                        text = if (isTimerRunning) "FOCUSING • ${world.name.uppercase()}" else "FOCUS SESSION",
                        color = Color(0xFFFDE68A),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.sp
                    )
                    Text(
                        text = formattedClock,
                        color = Color.White,
                        fontSize = 54.sp,
                        fontWeight = FontWeight.Light,
                        letterSpacing = (-1).sp
                    )

                    Spacer(Modifier.height(6.dp))

                    // 4-segment milestone progress bar
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.width(190.dp)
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
                        color = Color(0xFFE2E8F0),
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
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 1.1.sp
                    )
                }

                // Bottom Timer Controls inside the Scenic Card
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xD906080E))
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
                                color = if (active) Color(0x40FFFFFF) else Color(0x260F172A),
                                border = BorderStroke(
                                    1.dp,
                                    if (active) Color.White else Color(0x33FFFFFF)
                                )
                            ) {
                                Text(
                                    text = "${minsOption}m",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (sessionRemainingSec != presetMinutes * 60 || isTimerRunning) {
                            OutlinedButton(
                                onClick = onResetTimer,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, Color(0x66FFFFFF)),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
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
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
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
    val infinite = rememberInfiniteTransition(label = "sceneryPulse")
    val beaconPulse by infinite.animateFloat(
        initialValue = 0.7f,
        targetValue = 1.3f,
        animationSpec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "beacon"
    )

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        when (worldIndex) {
            0 -> drawSeaToSummitScenery(w, h, progress, beaconPulse, isRunning)
            1 -> drawNightClimbScenery(w, h, progress, beaconPulse, isRunning)
            else -> drawGoldenRidgeScenery(w, h, progress, beaconPulse, isRunning)
        }
    }
}

private fun DrawScope.drawSeaToSummitScenery(
    w: Float,
    h: Float,
    progress: Float,
    pulse: Float,
    isRunning: Boolean
) {
    // 1. Coastal Sea & Alpine Sky Gradient
    drawRect(
        brush = Brush.verticalGradient(
            listOf(Color(0xFF1D3557), Color(0xFF2A6F97), Color(0xFF1B4332))
        )
    )

    // 2. Ocean Bay on top-left
    val seaPath = Path().apply {
        moveTo(0f, 0f)
        lineTo(w * 0.56f, 0f)
        cubicTo(w * 0.50f, h * 0.25f, w * 0.36f, h * 0.42f, w * 0.16f, h * 0.56f)
        lineTo(0f, h * 0.62f)
        close()
    }
    drawPath(
        path = seaPath,
        brush = Brush.linearGradient(
            listOf(Color(0xFF1E6091), Color(0xFF34A0A4)),
            start = Offset(0f, 0f),
            end = Offset(w * 0.5f, h * 0.5f)
        )
    )

    // 3. Lush Green Foothills & Valley
    val valleyPath = Path().apply {
        moveTo(0f, h * 0.52f)
        cubicTo(w * 0.28f, h * 0.36f, w * 0.55f, h * 0.20f, w, h * 0.14f)
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    drawPath(
        path = valleyPath,
        brush = Brush.verticalGradient(
            listOf(Color(0xFF2D6A4F), Color(0xFF1B4332), Color(0xFF081C15))
        )
    )

    // 4. Lower Lake reflection
    drawOval(
        color = Color(0xFF4EA8DE),
        topLeft = Offset(w * 0.14f, h * 0.66f),
        size = androidx.compose.ui.geometry.Size(w * 0.18f, h * 0.06f)
    )

    // 5. Towering Alpenglow Mountain Peak on the right
    val summitPt = Offset(w * 0.78f, h * 0.18f)
    val mountainPath = Path().apply {
        moveTo(w * 0.34f, h * 0.85f)
        lineTo(w * 0.56f, h * 0.46f)
        lineTo(summitPt.x, summitPt.y)
        lineTo(w * 1.04f, h * 0.52f)
        lineTo(w * 1.04f, h)
        lineTo(w * 0.30f, h)
        close()
    }
    drawPath(
        path = mountainPath,
        brush = Brush.linearGradient(
            listOf(Color(0xFF6D597A), Color(0xFF355070), Color(0xFF1D2D44)),
            start = summitPt,
            end = Offset(w * 0.4f, h * 0.9f)
        )
    )

    // Sunlit Snow Ridge on Peak
    val snowPath = Path().apply {
        moveTo(summitPt.x, summitPt.y)
        lineTo(w * 0.67f, h * 0.36f)
        lineTo(w * 0.74f, h * 0.33f)
        lineTo(w * 0.79f, h * 0.40f)
        lineTo(w * 0.87f, h * 0.32f)
        close()
    }
    drawPath(
        path = snowPath,
        brush = Brush.verticalGradient(listOf(Color(0xFFFFDDD2), Color(0xFFE29578)))
    )

    // 6. Winding Trail from River Mouth (0h) -> Lower Lake -> Ridge -> Summit (12h)
    val trailPoints = listOf(
        Offset(w * 0.18f, h * 0.55f),
        Offset(w * 0.24f, h * 0.68f),
        Offset(w * 0.45f, h * 0.62f),
        Offset(w * 0.60f, h * 0.46f),
        Offset(w * 0.71f, h * 0.33f),
        summitPt
    )
    drawTrailAndMarker(trailPoints, progress, Color(0xFFFDE047), Color(0xFF38BDF8), pulse, isRunning)
}

private fun DrawScope.drawNightClimbScenery(
    w: Float,
    h: Float,
    progress: Float,
    pulse: Float,
    isRunning: Boolean
) {
    // Deep Midnight Starry Sky
    drawRect(
        brush = Brush.verticalGradient(
            listOf(Color(0xFF060918), Color(0xFF0F172A), Color(0xFF1E293B))
        )
    )

    // Stars
    val starCoords = listOf(
        0.12f to 0.10f, 0.28f to 0.18f, 0.45f to 0.08f, 0.62f to 0.14f,
        0.84f to 0.09f, 0.91f to 0.22f, 0.18f to 0.30f, 0.52f to 0.24f
    )
    starCoords.forEach { (sx, sy) ->
        drawCircle(Color(0xCCFFFFFF), radius = 2.2f, center = Offset(w * sx, h * sy))
    }

    // Crescent Moon
    val moonCenter = Offset(w * 0.84f, h * 0.16f)
    drawCircle(Color(0xFFFEF08A), radius = 22f, center = moonCenter)
    drawCircle(Color(0xFF090D1F), radius = 18f, center = Offset(moonCenter.x - 8f, moonCenter.y - 4f))

    // Dark Indigo High-Altitude Peak
    val summitPt = Offset(w * 0.76f, h * 0.22f)
    val peakPath = Path().apply {
        moveTo(0f, h * 0.78f)
        lineTo(w * 0.38f, h * 0.52f)
        lineTo(summitPt.x, summitPt.y)
        lineTo(w, h * 0.44f)
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    drawPath(
        path = peakPath,
        brush = Brush.verticalGradient(listOf(Color(0xFF1E293B), Color(0xFF0F172A), Color(0xFF050811)))
    )

    val trailPoints = listOf(
        Offset(w * 0.15f, h * 0.76f),
        Offset(w * 0.36f, h * 0.66f),
        Offset(w * 0.48f, h * 0.54f),
        Offset(w * 0.62f, h * 0.42f),
        Offset(w * 0.70f, h * 0.31f),
        summitPt
    )
    drawTrailAndMarker(trailPoints, progress, Color(0xFFC084FC), Color(0xFFFDE047), pulse, isRunning)
}

private fun DrawScope.drawGoldenRidgeScenery(
    w: Float,
    h: Float,
    progress: Float,
    pulse: Float,
    isRunning: Boolean
) {
    // Deep Emerald-Teal Topographic Background
    drawRect(
        brush = Brush.verticalGradient(
            listOf(Color(0xFF081C24), Color(0xFF0F2E38), Color(0xFF133C42))
        )
    )

    // Topographic Contour Rings
    val peakCenter = Offset(w * 0.78f, h * 0.24f)
    for (ring in 1..7) {
        drawCircle(
            color = Color(0x3334D399),
            radius = ring * (w * 0.11f),
            center = peakCenter,
            style = Stroke(width = 2f)
        )
    }

    val trailPoints = listOf(
        Offset(w * 0.14f, h * 0.80f),
        Offset(w * 0.32f, h * 0.72f),
        Offset(w * 0.44f, h * 0.58f),
        Offset(w * 0.58f, h * 0.46f),
        Offset(w * 0.68f, h * 0.34f),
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

    // Full background dotted path
    for (i in 0 until points.lastIndex) {
        drawLine(
            color = Color(0x4DFFFFFF),
            start = points[i],
            end = points[i + 1],
            strokeWidth = 4f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
        )
    }

    // Completed glowing trail up to current progress
    val totalSegments = points.lastIndex
    val exactPos = (progress.coerceIn(0f, 1f)) * totalSegments
    val fullSegs = exactPos.toInt().coerceAtMost(totalSegments - 1)
    val segFraction = exactPos - fullSegs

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

    drawLine(
        color = trailColor,
        start = startPt,
        end = currentMarker,
        strokeWidth = 6f,
        cap = StrokeCap.Round
    )

    // Summit Beacon Glow
    val summit = points.last()
    drawCircle(
        color = beaconColor.copy(alpha = 0.25f),
        radius = 24f * pulse,
        center = summit
    )
    drawCircle(color = beaconColor, radius = 6f, center = summit)

    // Active Hiker Position Glow
    drawCircle(
        color = Color.White.copy(alpha = if (isRunning) 0.32f else 0.18f),
        radius = 18f * (if (isRunning) pulse else 1f),
        center = currentMarker
    )
    drawCircle(color = Color.White, radius = 7f, center = currentMarker)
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

        // Live Excuse & Check-In Memory Log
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
