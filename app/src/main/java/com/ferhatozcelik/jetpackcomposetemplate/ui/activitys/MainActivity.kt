package com.ferhatozcelik.jetpackcomposetemplate.ui.activitys

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.DrawableRes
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.ferhatozcelik.jetpackcomposetemplate.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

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
            ThresholdApp()
        }
    }
}

@Composable
private fun rememberSampledSceneryBitmap(
    @DrawableRes resId: Int,
    maxDimension: Int = 1080
): ImageBitmap? {
    val ctx = LocalContext.current
    return remember(resId, maxDimension) {
        try {
            val boundsOpts = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            BitmapFactory.decodeResource(ctx.resources, resId, boundsOpts)

            var sampleSize = 1
            val srcW = boundsOpts.outWidth
            val srcH = boundsOpts.outHeight
            if (srcW > maxDimension || srcH > maxDimension) {
                val halfW = srcW / 2
                val halfH = srcH / 2
                while ((halfW / sampleSize) >= maxDimension && (halfH / sampleSize) >= maxDimension) {
                    sampleSize *= 2
                }
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inScaled = false
            }
            BitmapFactory.decodeResource(ctx.resources, resId, decodeOpts)?.asImageBitmap()
        } catch (_: Throwable) {
            null
        }
    }
}

private fun Modifier.iosBounceClick(
    enabled: Boolean = true,
    scaleDown: Float = 0.96f,
    onClick: () -> Unit
): Modifier = composed {
    var isPressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) scaleDown else 1f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 480f),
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

private fun Modifier.darkGlassCard(
    shape: Shape,
    tint: Color = Color(0xFF111418),
    borderColor: Color = Color(0x1FFFFFFF)
): Modifier = this
    .clip(shape)
    .background(tint)
    .border(width = 1.dp, color = borderColor, shape = shape)

enum class SceneryTheme(
    val id: String,
    val title: String,
    val tagline: String,
    val drawableRes: Int,
    val accent: Color
) {
    MOUNTAIN(
        id = "mountain",
        title = "Mountain",
        tagline = "High-altitude clarity & steady discipline",
        drawableRes = R.drawable.scenery_mountain,
        accent = Color(0xFF60A5FA)
    ),
    BEACH(
        id = "beach",
        title = "Beach",
        tagline = "Calm horizons & unhurried focus",
        drawableRes = R.drawable.scenery_beach,
        accent = Color(0xFF38BDF8)
    ),
    FOREST(
        id = "forest",
        title = "Forest",
        tagline = "Deep stillness & grounded momentum",
        drawableRes = R.drawable.scenery_forest,
        accent = Color(0xFF4ADE80)
    );

    companion object {
        fun fromId(id: String?): SceneryTheme? = entries.find { it.id == id }
    }
}

object ScreenTimeVaultStore {
    private const val PREFS = "threshold_prefs"
    private const val KEY_SCENERY_ID = "selected_scenery_theme_id"
    private const val KEY_GOAL_HOURS = "daily_goal_hours"
    private const val KEY_TIME_SAVED_MIN = "time_saved_minutes"
    private const val KEY_TIMES_STOPPED = "times_stopped_count"

    fun getSelectedTheme(ctx: Context): SceneryTheme? {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SCENERY_ID, null)
        return SceneryTheme.fromId(raw)
    }

    fun setSelectedTheme(ctx: Context, theme: SceneryTheme) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_SCENERY_ID, theme.id)
            .apply()
    }

    fun getDailyGoalHours(ctx: Context): Int =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_GOAL_HOURS, 3)

    fun setDailyGoalHours(ctx: Context, hours: Int) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_GOAL_HOURS, hours.coerceIn(1, 12))
            .apply()
    }

    fun getTimeSavedMinutes(ctx: Context): Int =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_TIME_SAVED_MIN, 0)

    fun addTimeSavedMinutes(ctx: Context, minutes: Int): Int {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val updated = (prefs.getInt(KEY_TIME_SAVED_MIN, 0) + minutes).coerceAtLeast(0)
        prefs.edit().putInt(KEY_TIME_SAVED_MIN, updated).apply()
        return updated
    }

    fun getTimesStopped(ctx: Context): Int =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_TIMES_STOPPED, 0)

    fun incrementTimesStopped(ctx: Context): Int {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val updated = prefs.getInt(KEY_TIMES_STOPPED, 0) + 1
        prefs.edit().putInt(KEY_TIMES_STOPPED, updated).apply()
        return updated
    }

    fun resetProgress(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_TIME_SAVED_MIN, 0)
            .putInt(KEY_TIMES_STOPPED, 0)
            .apply()
    }
}

private val MOTIVATIONAL_QUOTES = listOf(
    "You're doing great. Keep protecting your focus.",
    "One step closer to victory.",
    "One step closer to greatness.",
    "Every distraction you refuse builds the life you actually want.",
    "Quiet discipline beats loud motivation every single day.",
    "Your future self is already thanking you for walking away.",
    "Small moments of self-control compound into massive results.",
    "Stay locked in. Nothing on that feed matters more than your goal.",
    "You didn't give in—that's real momentum.",
    "Deep focus is your unfair advantage."
)

private data class InstalledAppItem(
    val packageName: String,
    val label: String
)

private fun formatSavedTime(totalMinutes: Int): String {
    val hrs = totalMinutes / 60
    val mins = totalMinutes % 60
    return when {
        hrs > 0 && mins > 0 -> "${hrs}h ${mins}m"
        hrs > 0 -> "${hrs}h 00m"
        else -> "${mins}m"
    }
}

@Composable
private fun ThresholdApp() {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var chosenTheme by remember { mutableStateOf(ScreenTimeVaultStore.getSelectedTheme(ctx)) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var serviceEnabled by remember { mutableStateOf(isAccessibilityServiceEnabled(ctx)) }

    var dailyGoalHours by remember { mutableIntStateOf(ScreenTimeVaultStore.getDailyGoalHours(ctx)) }
    var timeSavedMinutes by remember { mutableIntStateOf(ScreenTimeVaultStore.getTimeSavedMinutes(ctx)) }
    var timesStopped by remember { mutableIntStateOf(ScreenTimeVaultStore.getTimesStopped(ctx)) }

    var currentQuote by remember { mutableStateOf(MOTIVATIONAL_QUOTES.random()) }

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
                timeSavedMinutes = ScreenTimeVaultStore.getTimeSavedMinutes(ctx)
                timesStopped = ScreenTimeVaultStore.getTimesStopped(ctx)
                dailyGoalHours = ScreenTimeVaultStore.getDailyGoalHours(ctx)
                currentQuote = MOTIVATIONAL_QUOTES.random()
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

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF07090B)
    ) {
        AnimatedContent(
            targetState = chosenTheme,
            transitionSpec = {
                fadeIn(tween(340)) togetherWith fadeOut(tween(240))
            },
            label = "onboardingOrMain"
        ) { activeTheme ->
            if (activeTheme == null) {
                PersonalityOnboardingScreen(
                    onSelectTheme = { picked ->
                        ScreenTimeVaultStore.setSelectedTheme(ctx, picked)
                        chosenTheme = picked
                    }
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                ) {
                    AnimatedVisibility(
                        visible = !serviceEnabled,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 6.dp)
                                .iosBounceClick {
                                    ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                }
                                .darkGlassCard(
                                    shape = RoundedCornerShape(14.dp),
                                    tint = Color(0x33F43F5E),
                                    borderColor = Color(0x66FB7185)
                                )
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Gatekeeper paused • Tap to enable",
                                    color = Color(0xFFFDA4AF),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Enable →",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        when (selectedTab) {
                            0 -> DottedSceneryHomeScreen(
                                theme = activeTheme,
                                timeSavedMinutes = timeSavedMinutes,
                                timesStopped = timesStopped,
                                dailyGoalHours = dailyGoalHours,
                                quote = currentQuote,
                                onToggleGoalHours = {
                                    val nextGoal = if (dailyGoalHours == 3) 6 else 3
                                    dailyGoalHours = nextGoal
                                    ScreenTimeVaultStore.setDailyGoalHours(ctx, nextGoal)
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

                            2 -> SettingsAndSceneryTab(
                                currentTheme = activeTheme,
                                onSelectTheme = { updated ->
                                    ScreenTimeVaultStore.setSelectedTheme(ctx, updated)
                                    chosenTheme = updated
                                },
                                dailyGoalHours = dailyGoalHours,
                                onSelectGoalHours = { hrs ->
                                    dailyGoalHours = hrs
                                    ScreenTimeVaultStore.setDailyGoalHours(ctx, hrs)
                                },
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
                                },
                                onResetStats = {
                                    ScreenTimeVaultStore.resetProgress(ctx)
                                    timeSavedMinutes = 0
                                    timesStopped = 0
                                }
                            )
                        }
                    }

                    MinimalBottomNavBar(
                        selectedIndex = selectedTab,
                        onSelect = { selectedTab = it }
                    )
                }
            }
        }
    }
}

@Composable
private fun PersonalityOnboardingScreen(
    onSelectTheme: (SceneryTheme) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 22.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.padding(top = 12.dp)) {
            Text(
                text = "WELCOME TO THRESHOLD",
                color = Color(0xFF7D858E),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "What type of\nperson are you?",
                color = Color.White,
                fontSize = 34.sp,
                fontFamily = FontFamily.Serif,
                lineHeight = 40.sp
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Every minute you resist an urge lights up your world from the ground up. You can change this anytime in Settings.",
                color = Color(0xFF8C949E),
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            SceneryTheme.entries.forEach { theme ->
                val sampledBitmap = rememberSampledSceneryBitmap(theme.drawableRes, maxDimension = 720)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(148.dp)
                        .iosBounceClick { onSelectTheme(theme) }
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xFF0E1115))
                        .border(1.dp, Color(0x2BFFFFFF), RoundedCornerShape(24.dp))
                ) {
                    if (sampledBitmap != null) {
                        Image(
                            bitmap = sampledBitmap,
                            contentDescription = theme.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        Color(0xE607090B),
                                        Color(0x8007090B),
                                        Color.Transparent
                                    )
                                )
                            )
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = theme.title,
                                color = Color.White,
                                fontSize = 24.sp,
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Normal
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = theme.tagline,
                                color = Color(0xFFCBD5E1),
                                fontSize = 13.sp
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(0xCC15181C))
                                .border(1.dp, theme.accent.copy(alpha = 0.6f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "→",
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun DottedSceneryHomeScreen(
    theme: SceneryTheme,
    timeSavedMinutes: Int,
    timesStopped: Int,
    dailyGoalHours: Int,
    quote: String,
    onToggleGoalHours: () -> Unit
) {
    val goalMinutes = (dailyGoalHours * 60f).coerceAtLeast(1f)
    val rawFraction = (timeSavedMinutes / goalMinutes).coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = rawFraction,
        animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing),
        label = "dotRevealFraction"
    )

    val grayMatrix = remember { ColorMatrix().apply { setToSaturation(0f) } }
    val sampledBitmap = rememberSampledSceneryBitmap(theme.drawableRes, maxDimension = 1280)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.60f)
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0xFF07090B))
                .border(1.dp, Color(0x1AFFFFFF), RoundedCornerShape(28.dp))
        ) {
            if (sampledBitmap != null) {
                Image(
                    bitmap = sampledBitmap,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    colorFilter = ColorFilter.colorMatrix(grayMatrix),
                    alpha = 0.16f,
                    modifier = Modifier.fillMaxSize()
                )

                Image(
                    bitmap = sampledBitmap,
                    contentDescription = theme.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithContent {
                            val revealTop = size.height * (1f - animatedFraction)
                            clipRect(
                                left = 0f,
                                top = revealTop,
                                right = size.width,
                                bottom = size.height
                            ) {
                                this@drawWithContent.drawContent()
                            }
                        }
                )
            }

            if (animatedFraction in 0.01f..0.99f) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val lineY = size.height * (1f - animatedFraction)
                    drawLine(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                theme.accent.copy(alpha = 0.55f),
                                Color.White.copy(alpha = 0.65f),
                                theme.accent.copy(alpha = 0.55f),
                                Color.Transparent
                            )
                        ),
                        start = Offset(0f, lineY),
                        end = Offset(size.width, lineY),
                        strokeWidth = 2.dp.toPx()
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.40f)
                .padding(top = 16.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "“$quote”",
                    color = Color(0xFFD6DCE2),
                    fontSize = 17.sp,
                    fontFamily = FontFamily.Serif,
                    lineHeight = 25.sp,
                    textAlign = TextAlign.Center
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .darkGlassCard(
                        shape = RoundedCornerShape(22.dp),
                        tint = Color(0xFF0E1115),
                        borderColor = Color(0x1FFFFFFF)
                    )
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "TIMES STOPPED",
                            color = Color(0xFF7D858E),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.4.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "$timesStopped",
                            color = Color.White,
                            fontSize = 26.sp,
                            fontFamily = FontFamily.Serif
                        )
                    }

                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(38.dp)
                            .background(Color(0x1FFFFFFF))
                    )

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "TIME SAVED",
                            color = Color(0xFF7D858E),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.4.sp
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = formatSavedTime(timeSavedMinutes),
                            color = theme.accent,
                            fontSize = 26.sp,
                            fontFamily = FontFamily.Serif
                        )
                    }

                    Box(
                        modifier = Modifier
                            .iosBounceClick { onToggleGoalHours() }
                            .darkGlassCard(
                                shape = RoundedCornerShape(12.dp),
                                tint = Color(0xFF171B20),
                                borderColor = Color(0x2BFFFFFF)
                            )
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "GOAL",
                                color = Color(0xFF7D858E),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                            Text(
                                text = "${dailyGoalHours}h",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MinimalBottomNavBar(
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    val tabs = listOf("Sanctuary", "Blocked Apps", "Settings")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .darkGlassCard(
                shape = RoundedCornerShape(999.dp),
                tint = Color(0xFF0E1115),
                borderColor = Color(0x1FFFFFFF)
            )
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        tabs.forEachIndexed { idx, label ->
            val active = selectedIndex == idx
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (active) Color(0xFF1C2127) else Color.Transparent)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSelect(idx) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (active) Color.White else Color(0xFF7D858E),
                    fontSize = 12.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                )
            }
        }
    }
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
            .imePadding()
            .padding(horizontal = 18.dp)
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("Search apps to guard...", color = Color(0xFF6B727B)) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = Color(0xFF4ADE80),
                unfocusedBorderColor = Color(0xFF1E2228),
                focusedContainerColor = Color(0xFF0E1115),
                unfocusedContainerColor = Color(0xFF0E1115)
            )
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 16.dp)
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
                        .darkGlassCard(
                            shape = RoundedCornerShape(16.dp),
                            tint = if (isBlocked) Color(0xFF141B18) else Color(0xFF0E1115),
                            borderColor = if (isBlocked) Color(0x4D4ADE80) else Color(0x14FFFFFF)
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
                                text = if (isBlocked) "Guarded by Threshold" else "Unrestricted",
                                color = if (isBlocked) Color(0xFF86EFAC) else Color(0xFF6B727B),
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
private fun SettingsAndSceneryTab(
    currentTheme: SceneryTheme,
    onSelectTheme: (SceneryTheme) -> Unit,
    dailyGoalHours: Int,
    onSelectGoalHours: (Int) -> Unit,
    apiKey: String,
    onApiKeyChange: (String) -> Unit,
    goal: String,
    onGoalChange: (String) -> Unit,
    strictness: String,
    onStrictnessChange: (String) -> Unit,
    recentMemory: String,
    savedBanner: Boolean,
    onSave: () -> Unit,
    onResetStats: () -> Unit
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
    ) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .darkGlassCard(shape = RoundedCornerShape(22.dp))
                    .padding(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "SCENERY WORLD",
                        color = Color(0xFF8C949E),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SceneryTheme.entries.forEach { theme ->
                            val selected = theme == currentTheme
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .iosBounceClick { onSelectTheme(theme) }
                                    .darkGlassCard(
                                        shape = RoundedCornerShape(14.dp),
                                        tint = if (selected) Color(0xFF1B232B) else Color(0xFF0A0D10),
                                        borderColor = if (selected) theme.accent else Color(0x1FFFFFFF)
                                    )
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = theme.title,
                                    color = if (selected) Color.White else Color(0xFF7D858E),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    Text(
                        text = "DAILY TIME-SAVED GOAL",
                        color = Color(0xFF8C949E),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(3, 6).forEach { hrs ->
                            val active = dailyGoalHours == hrs
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .iosBounceClick { onSelectGoalHours(hrs) }
                                    .darkGlassCard(
                                        shape = RoundedCornerShape(14.dp),
                                        tint = if (active) Color(0xFF1B232B) else Color(0xFF0A0D10),
                                        borderColor = if (active) currentTheme.accent else Color(0x1FFFFFFF)
                                    )
                                    .padding(vertical = 11.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "$hrs Hours / Day",
                                    color = if (active) Color.White else Color(0xFF7D858E),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .darkGlassCard(shape = RoundedCornerShape(22.dp))
                    .padding(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "GATEKEEPER SETTINGS",
                        color = Color(0xFF8C949E),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp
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
                            focusedBorderColor = Color(0xFF4ADE80),
                            unfocusedBorderColor = Color(0xFF232830)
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
                            focusedBorderColor = Color(0xFF4ADE80),
                            unfocusedBorderColor = Color(0xFF232830)
                        )
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Balanced", "Strict", "Ruthless").forEach { level ->
                            val active = strictness == level
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .iosBounceClick { onStrictnessChange(level) }
                                    .darkGlassCard(
                                        shape = RoundedCornerShape(12.dp),
                                        tint = if (active) Color(0xFF21402F) else Color(0xFF0A0D10),
                                        borderColor = if (active) Color(0xFF4ADE80) else Color(0x1FFFFFFF)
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
                            .darkGlassCard(
                                shape = RoundedCornerShape(14.dp),
                                tint = Color(0xFF21402F),
                                borderColor = Color(0x664ADE80)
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
                    .darkGlassCard(shape = RoundedCornerShape(22.dp))
                    .padding(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "RECENT EXCUSE MEMORY",
                            color = Color(0xFF8C949E),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.4.sp
                        )

                        Text(
                            text = "Reset Stats",
                            color = Color(0xFFFDA4AF),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable { onResetStats() }
                        )
                    }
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
