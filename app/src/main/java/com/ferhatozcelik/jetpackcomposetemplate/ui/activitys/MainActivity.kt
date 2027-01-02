package com.ferhatozcelik.jetpackcomposetemplate.ui.activitys

import android.accessibilityservice.AccessibilityServiceInfo
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.RemoteViews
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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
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
            ThresholdApp()
        }
    }
}

class ThresholdWidgetProvider : android.appwidget.AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { appWidgetId ->
            updateSingleWidget(context, appWidgetManager, appWidgetId)
        }
    }

    companion object {
        fun refreshAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, ThresholdWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                ids.forEach { id -> updateSingleWidget(context, mgr, id) }
            }
        }

        private fun updateSingleWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val theme = ScreenTimeVaultStore.getSelectedTheme(context) ?: SceneryTheme.MOUNTAIN
            val savedMin = ScreenTimeVaultStore.getTimeSavedMinutes(context)
            val stopped = ScreenTimeVaultStore.getTimesStopped(context)
            val goalHours = ScreenTimeVaultStore.getDailyGoalHours(context)
            val pct = ((savedMin / (goalHours * 60f)) * 100f).toInt().coerceIn(0, 100)

            val views = RemoteViews(context.packageName, R.layout.widget_threshold_sanctuary).apply {
                setImageViewResource(R.id.widget_scenery_thumb, theme.drawableRes)
                setTextViewText(
                    R.id.widget_theme_label,
                    "${theme.title.uppercase(Locale.US)} • ${goalHours}H GOAL • $pct%"
                )
                setTextViewText(R.id.widget_saved_text, "${formatSavedTime(savedMin)} saved")
                setTextViewText(R.id.widget_stopped_text, "$stopped times stopped")
                setProgressBar(R.id.widget_progress_bar, 100, pct, false)
            }

            val launchIntent = Intent(context, MainActivity::class.java)
            val pending = android.app.PendingIntent.getActivity(
                context,
                0,
                launchIntent,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}

@Composable
private fun rememberSampledSceneryBitmap(
    @DrawableRes resId: Int,
    maxDimension: Int = 1024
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
            if (srcW > 0 && srcH > 0) {
                while ((srcW / sampleSize) > maxDimension || (srcH / sampleSize) > maxDimension) {
                    sampleSize *= 2
                }
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inScaled = false
                inPreferredConfig = Bitmap.Config.ARGB_8888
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
    ),
    AURORA(
        id = "aurora",
        title = "Aurora Fjord",
        tagline = "Midnight reflections & emerald skies",
        drawableRes = R.drawable.scenery_aurora,
        accent = Color(0xFF34D399)
    ),
    DUNES(
        id = "dunes",
        title = "Desert Dunes",
        tagline = "Amber ridges beneath starlit twilight",
        drawableRes = R.drawable.scenery_dunes,
        accent = Color(0xFFF59E0B)
    ),
    SAKURA(
        id = "sakura",
        title = "Cherry Temple",
        tagline = "Lantern stillness & blossom drift",
        drawableRes = R.drawable.scenery_sakura,
        accent = Color(0xFFF472B6)
    ),
    CANYON(
        id = "canyon",
        title = "Bio Canyon",
        tagline = "Glowing currents through red rock",
        drawableRes = R.drawable.scenery_canyon,
        accent = Color(0xFF22D3EE)
    ),
    BAMBOO(
        id = "bamboo",
        title = "Bamboo Grove",
        tagline = "Tall jade stalks in morning mist",
        drawableRes = R.drawable.scenery_bamboo,
        accent = Color(0xFFA3E635)
    ),
    VOLCANIC(
        id = "volcanic",
        title = "Volcanic Coast",
        tagline = "Basalt stacks & fierce restraint",
        drawableRes = R.drawable.scenery_volcanic,
        accent = Color(0xFFFB923C)
    );

    companion object {
        fun fromId(id: String?): SceneryTheme? = entries.find { it.id == id }
    }
}

data class DailyScenerySnapshot(
    val dateKey: String,
    val themeId: String,
    val percent: Int,
    val savedMinutes: Int
)

object ScreenTimeVaultStore {
    private const val PREFS = "threshold_prefs"
    private const val KEY_SCENERY_ID = "selected_scenery_theme_id"
    private const val KEY_GOAL_HOURS = "daily_goal_hours"

    private const val KEY_TODAY_DATE = "vault_today_date"
    private const val KEY_TODAY_SAVED_MIN = "time_saved_minutes"
    private const val KEY_TODAY_STOPPED = "times_stopped_count"
    private const val KEY_LAST_ANIMATED_MIN = "last_animated_saved_minutes"

    private const val KEY_ALL_TIME_SAVED_MIN = "all_time_saved_minutes"
    private const val KEY_ALL_TIME_STOPPED = "all_time_stopped_count"
    private const val KEY_STREAK_DAYS = "focus_streak_days"
    private const val KEY_LAST_ACTIVE_DAY = "focus_last_active_day"
    private const val KEY_GALLERY_JSON = "seven_day_scenery_gallery"

    private fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun yesterdayKey(): String {
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
    }

    private fun ensureCurrentDay(ctx: Context) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = todayKey()
        val storedDay = prefs.getString(KEY_TODAY_DATE, null)
        if (storedDay != null && storedDay != today) {
            val prevSaved = prefs.getInt(KEY_TODAY_SAVED_MIN, 0)
            val prevTheme = prefs.getString(KEY_SCENERY_ID, SceneryTheme.MOUNTAIN.id) ?: SceneryTheme.MOUNTAIN.id
            val goalHours = prefs.getInt(KEY_GOAL_HOURS, 3)
            val pct = ((prevSaved / (goalHours * 60f)) * 100f).toInt().coerceIn(0, 100)
            saveSnapshotInternal(ctx, storedDay, prevTheme, pct, prevSaved)

            val prevAllSaved = prefs.getInt(KEY_ALL_TIME_SAVED_MIN, 0)
            val prevStopped = prefs.getInt(KEY_TODAY_STOPPED, 0)
            val prevAllStopped = prefs.getInt(KEY_ALL_TIME_STOPPED, 0)

            prefs.edit()
                .putString(KEY_TODAY_DATE, today)
                .putInt(KEY_TODAY_SAVED_MIN, 0)
                .putInt(KEY_TODAY_STOPPED, 0)
                .putInt(KEY_LAST_ANIMATED_MIN, 0)
                .putInt(KEY_ALL_TIME_SAVED_MIN, maxOf(prevAllSaved, prevSaved))
                .putInt(KEY_ALL_TIME_STOPPED, maxOf(prevAllStopped, prevStopped))
                .apply()
        } else if (storedDay == null) {
            prefs.edit().putString(KEY_TODAY_DATE, today).apply()
        }
    }

    private fun saveSnapshotInternal(
        ctx: Context,
        dateKey: String,
        themeId: String,
        percent: Int,
        savedMinutes: Int
    ) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val existing = getSevenDayGallery(ctx).filterNot { it.dateKey == dateKey }.toMutableList()
        existing.add(0, DailyScenerySnapshot(dateKey, themeId, percent, savedMinutes))
        val arr = JSONArray()
        existing.take(7).forEach { item ->
            arr.put(JSONObject().apply {
                put("date", item.dateKey)
                put("theme", item.themeId)
                put("pct", item.percent)
                put("saved", item.savedMinutes)
            })
        }
        prefs.edit().putString(KEY_GALLERY_JSON, arr.toString()).apply()
    }

    fun recordTodaySnapshot(ctx: Context) {
        ensureCurrentDay(ctx)
        val themeId = (getSelectedTheme(ctx) ?: SceneryTheme.MOUNTAIN).id
        val savedMin = getTimeSavedMinutes(ctx)
        val goalHours = getDailyGoalHours(ctx)
        val pct = ((savedMin / (goalHours * 60f)) * 100f).toInt().coerceIn(0, 100)
        saveSnapshotInternal(ctx, todayKey(), themeId, pct, savedMin)
    }

    fun getSevenDayGallery(ctx: Context): List<DailyScenerySnapshot> {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_GALLERY_JSON, null)
            ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                DailyScenerySnapshot(
                    dateKey = obj.optString("date"),
                    themeId = obj.optString("theme", SceneryTheme.MOUNTAIN.id),
                    percent = obj.optInt("pct", 0),
                    savedMinutes = obj.optInt("saved", 0)
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun recordStreakActivity(ctx: Context) {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val today = todayKey()
        val lastActive = prefs.getString(KEY_LAST_ACTIVE_DAY, null)
        val currentStreak = prefs.getInt(KEY_STREAK_DAYS, 0)

        val updatedStreak = when (lastActive) {
            today -> maxOf(1, currentStreak)
            yesterdayKey() -> currentStreak + 1
            else -> 1
        }
        prefs.edit()
            .putString(KEY_LAST_ACTIVE_DAY, today)
            .putInt(KEY_STREAK_DAYS, updatedStreak)
            .apply()
    }

    fun getSelectedTheme(ctx: Context): SceneryTheme? {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SCENERY_ID, null)
        return SceneryTheme.fromId(raw)
    }

    fun setSelectedTheme(ctx: Context, theme: SceneryTheme) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_SCENERY_ID, theme.id)
            .apply()
        recordTodaySnapshot(ctx)
        ThresholdWidgetProvider.refreshAll(ctx)
    }

    fun getDailyGoalHours(ctx: Context): Int =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_GOAL_HOURS, 3)

    fun setDailyGoalHours(ctx: Context, hours: Int) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_GOAL_HOURS, hours.coerceIn(1, 12))
            .apply()
        recordTodaySnapshot(ctx)
        ThresholdWidgetProvider.refreshAll(ctx)
    }

    fun getTimeSavedMinutes(ctx: Context): Int {
        ensureCurrentDay(ctx)
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_TODAY_SAVED_MIN, 0)
    }

    fun getLastAnimatedMinutes(ctx: Context): Int {
        ensureCurrentDay(ctx)
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_LAST_ANIMATED_MIN, 0)
    }

    fun setLastAnimatedMinutes(ctx: Context, minutes: Int) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_LAST_ANIMATED_MIN, minutes.coerceAtLeast(0))
            .apply()
    }

    fun addTimeSavedMinutes(ctx: Context, minutes: Int): Int {
        ensureCurrentDay(ctx)
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val updatedToday = (prefs.getInt(KEY_TODAY_SAVED_MIN, 0) + minutes).coerceAtLeast(0)
        val updatedAll = (prefs.getInt(KEY_ALL_TIME_SAVED_MIN, 0) + minutes).coerceAtLeast(0)
        prefs.edit()
            .putInt(KEY_TODAY_SAVED_MIN, updatedToday)
            .putInt(KEY_ALL_TIME_SAVED_MIN, updatedAll)
            .apply()
        if (minutes > 0) recordStreakActivity(ctx)
        recordTodaySnapshot(ctx)
        ThresholdWidgetProvider.refreshAll(ctx)
        return updatedToday
    }

    fun getTimesStopped(ctx: Context): Int {
        ensureCurrentDay(ctx)
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_TODAY_STOPPED, 0)
    }

    fun incrementTimesStopped(ctx: Context): Int {
        ensureCurrentDay(ctx)
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val updatedToday = prefs.getInt(KEY_TODAY_STOPPED, 0) + 1
        val updatedAll = prefs.getInt(KEY_ALL_TIME_STOPPED, 0) + 1
        prefs.edit()
            .putInt(KEY_TODAY_STOPPED, updatedToday)
            .putInt(KEY_ALL_TIME_STOPPED, updatedAll)
            .apply()
        recordStreakActivity(ctx)
        ThresholdWidgetProvider.refreshAll(ctx)
        return updatedToday
    }

    fun getAllTimeSavedMinutes(ctx: Context): Int {
        ensureCurrentDay(ctx)
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return maxOf(
            prefs.getInt(KEY_ALL_TIME_SAVED_MIN, 0),
            prefs.getInt(KEY_TODAY_SAVED_MIN, 0)
        )
    }

    fun getAllTimeStopped(ctx: Context): Int {
        ensureCurrentDay(ctx)
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return maxOf(
            prefs.getInt(KEY_ALL_TIME_STOPPED, 0),
            prefs.getInt(KEY_TODAY_STOPPED, 0)
        )
    }

    fun getStreakDays(ctx: Context): Int {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lastActive = prefs.getString(KEY_LAST_ACTIVE_DAY, null)
        val streak = prefs.getInt(KEY_STREAK_DAYS, 0)
        return if (lastActive == todayKey() || lastActive == yesterdayKey()) streak else 0
    }

    fun resetProgress(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_TODAY_SAVED_MIN, 0)
            .putInt(KEY_TODAY_STOPPED, 0)
            .putInt(KEY_LAST_ANIMATED_MIN, 0)
            .putInt(KEY_ALL_TIME_SAVED_MIN, 0)
            .putInt(KEY_ALL_TIME_STOPPED, 0)
            .putInt(KEY_STREAK_DAYS, 0)
            .remove(KEY_LAST_ACTIVE_DAY)
            .apply()
        ThresholdWidgetProvider.refreshAll(ctx)
    }
}

private val BASE_QUOTES = listOf(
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

private fun buildQuotePool(activeGoal: String): List<String> {
    val cleanGoal = activeGoal.trim().trimEnd('.')
    if (cleanGoal.isBlank()) return BASE_QUOTES
    val goalQuotes = listOf(
        "Every minute saved here goes straight toward: $cleanGoal.",
        "Stay locked in—$cleanGoal is built in moments like this.",
        "You chose progress over noise. Keep moving toward $cleanGoal."
    )
    return (goalQuotes + BASE_QUOTES).distinct()
}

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
    val haptics = LocalHapticFeedback.current

    var chosenTheme by remember { mutableStateOf(ScreenTimeVaultStore.getSelectedTheme(ctx)) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var serviceEnabled by remember { mutableStateOf(isAccessibilityServiceEnabled(ctx)) }

    var dailyGoalHours by remember { mutableIntStateOf(ScreenTimeVaultStore.getDailyGoalHours(ctx)) }
    var timeSavedMinutes by remember { mutableIntStateOf(ScreenTimeVaultStore.getTimeSavedMinutes(ctx)) }
    var timesStopped by remember { mutableIntStateOf(ScreenTimeVaultStore.getTimesStopped(ctx)) }
    var allTimeSavedMinutes by remember { mutableIntStateOf(ScreenTimeVaultStore.getAllTimeSavedMinutes(ctx)) }
    var allTimeStopped by remember { mutableIntStateOf(ScreenTimeVaultStore.getAllTimeStopped(ctx)) }
    var streakDays by remember { mutableIntStateOf(ScreenTimeVaultStore.getStreakDays(ctx)) }
    var gallery by remember { mutableStateOf(ScreenTimeVaultStore.getSevenDayGallery(ctx)) }

    var cascadeFromMinutes by remember {
        mutableIntStateOf(ScreenTimeVaultStore.getLastAnimatedMinutes(ctx))
    }

    var apiKey by remember { mutableStateOf(GatekeeperEngine.getApiKey(ctx)) }
    var goalText by remember { mutableStateOf(GatekeeperEngine.getGoal(ctx)) }
    var strictness by remember { mutableStateOf(GatekeeperEngine.getStrictness(ctx)) }
    var blockedPackages by remember { mutableStateOf(GatekeeperEngine.getBlockedPackages(ctx)) }
    var installedApps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var savedBanner by remember { mutableStateOf(false) }

    val quotePool = remember(goalText) { buildQuotePool(goalText) }
    var quoteIndex by remember { mutableIntStateOf((quotePool.indices).random()) }
    var isFullBleedHeld by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                serviceEnabled = isAccessibilityServiceEnabled(ctx)
                blockedPackages = GatekeeperEngine.getBlockedPackages(ctx)

                val prevSeen = ScreenTimeVaultStore.getLastAnimatedMinutes(ctx)
                val latestSaved = ScreenTimeVaultStore.getTimeSavedMinutes(ctx)

                cascadeFromMinutes = prevSeen
                timeSavedMinutes = latestSaved
                timesStopped = ScreenTimeVaultStore.getTimesStopped(ctx)
                allTimeSavedMinutes = ScreenTimeVaultStore.getAllTimeSavedMinutes(ctx)
                allTimeStopped = ScreenTimeVaultStore.getAllTimeStopped(ctx)
                streakDays = ScreenTimeVaultStore.getStreakDays(ctx)
                dailyGoalHours = ScreenTimeVaultStore.getDailyGoalHours(ctx)
                ScreenTimeVaultStore.recordTodaySnapshot(ctx)
                gallery = ScreenTimeVaultStore.getSevenDayGallery(ctx)
                quoteIndex = (quotePool.indices).random()

                if (latestSaved > prevSeen) {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    ScreenTimeVaultStore.setLastAnimatedMinutes(ctx, latestSaved)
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

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color(0xFF07090B)
    ) {
        AnimatedContent(
            targetState = chosenTheme,
            transitionSpec = { fadeIn(tween(340)) togetherWith fadeOut(tween(240)) },
            label = "onboardingOrMain"
        ) { activeTheme ->
            if (activeTheme == null) {
                PersonalityOnboardingScreen(
                    onSelectTheme = { picked ->
                        ScreenTimeVaultStore.setSelectedTheme(ctx, picked)
                        chosenTheme = picked
                        gallery = ScreenTimeVaultStore.getSevenDayGallery(ctx)
                    }
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                ) {
                    AnimatedVisibility(
                        visible = !serviceEnabled && !isFullBleedHeld,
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
                                cascadeFromMinutes = cascadeFromMinutes,
                                timeSavedMinutes = timeSavedMinutes,
                                timesStopped = timesStopped,
                                allTimeSavedMinutes = allTimeSavedMinutes,
                                allTimeStopped = allTimeStopped,
                                streakDays = streakDays,
                                dailyGoalHours = dailyGoalHours,
                                quote = quotePool[quoteIndex % quotePool.size],
                                isFullBleedHeld = isFullBleedHeld,
                                onFullBleedHoldChange = { held ->
                                    if (held != isFullBleedHeld) {
                                        isFullBleedHeld = held
                                        if (held) {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    }
                                },
                                onCycleQuote = {
                                    quoteIndex = (quoteIndex + 1) % quotePool.size
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                },
                                onToggleGoalHours = {
                                    val nextGoal = if (dailyGoalHours == 3) 6 else 3
                                    dailyGoalHours = nextGoal
                                    ScreenTimeVaultStore.setDailyGoalHours(ctx, nextGoal)
                                    gallery = ScreenTimeVaultStore.getSevenDayGallery(ctx)
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
                                gallery = gallery,
                                onSelectTheme = { updated ->
                                    ScreenTimeVaultStore.setSelectedTheme(ctx, updated)
                                    chosenTheme = updated
                                    gallery = ScreenTimeVaultStore.getSevenDayGallery(ctx)
                                },
                                dailyGoalHours = dailyGoalHours,
                                onSelectGoalHours = { hrs ->
                                    dailyGoalHours = hrs
                                    ScreenTimeVaultStore.setDailyGoalHours(ctx, hrs)
                                    gallery = ScreenTimeVaultStore.getSevenDayGallery(ctx)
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
                                    cascadeFromMinutes = 0
                                    timeSavedMinutes = 0
                                    timesStopped = 0
                                    allTimeSavedMinutes = 0
                                    allTimeStopped = 0
                                    streakDays = 0
                                }
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = !isFullBleedHeld,
                        enter = fadeIn(tween(240)) + expandVertically(),
                        exit = fadeOut(tween(180)) + shrinkVertically()
                    ) {
                        MinimalBottomNavBar(
                            selectedIndex = selectedTab,
                            onSelect = { selectedTab = it }
                        )
                    }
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
            .padding(horizontal = 22.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.padding(top = 6.dp)) {
            Text(
                text = "WELCOME TO THRESHOLD",
                color = Color(0xFF7D858E),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "What type of\nperson are you?",
                color = Color.White,
                fontSize = 32.sp,
                fontFamily = FontFamily.Serif,
                lineHeight = 38.sp
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Pick any of the 9 dotted worlds. You can switch anytime in Settings.",
                color = Color(0xFF8C949E),
                fontSize = 13.sp
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 12.dp)
        ) {
            items(SceneryTheme.entries, key = { it.id }) { theme ->
                val sampledBitmap = rememberSampledSceneryBitmap(theme.drawableRes, maxDimension = 640)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(112.dp)
                        .iosBounceClick { onSelectTheme(theme) }
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFF0E1115))
                        .border(1.dp, Color(0x2BFFFFFF), RoundedCornerShape(20.dp))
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
                                        Color(0x8807090B),
                                        Color.Transparent
                                    )
                                )
                            )
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = theme.title,
                                color = Color.White,
                                fontSize = 20.sp,
                                fontFamily = FontFamily.Serif
                            )
                            Text(
                                text = theme.tagline,
                                color = Color(0xFFCBD5E1),
                                fontSize = 12.sp
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(0xCC15181C))
                                .border(1.dp, theme.accent.copy(alpha = 0.65f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("→", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

private fun buildOrganicWavePath(
    width: Float,
    height: Float,
    fraction: Float,
    wavePhase: Float,
    amplitudePx: Float
): Path {
    val baseY = height * (1f - fraction.coerceIn(0f, 1f))
    return Path().apply {
        if (fraction <= 0f) {
            moveTo(0f, height)
            lineTo(width, height)
            close()
            return@apply
        }
        if (fraction >= 1f) {
            moveTo(0f, 0f)
            lineTo(width, 0f)
            lineTo(width, height)
            lineTo(0f, height)
            close()
            return@apply
        }

        val steps = 48
        moveTo(0f, height)
        for (i in 0..steps) {
            val t = i.toFloat() / steps.toFloat()
            val x = t * width
            val primaryWave = sin((t * 2.4f * PI + wavePhase).toDouble()).toFloat() * amplitudePx
            val secondaryWave = sin((t * 5.2f * PI - wavePhase * 1.4f).toDouble()).toFloat() * (amplitudePx * 0.35f)
            val y = (baseY + primaryWave + secondaryWave).coerceIn(0f, height)
            lineTo(x, y)
        }
        lineTo(width, height)
        close()
    }
}

@Composable
private fun DottedSceneryHomeScreen(
    theme: SceneryTheme,
    cascadeFromMinutes: Int,
    timeSavedMinutes: Int,
    timesStopped: Int,
    allTimeSavedMinutes: Int,
    allTimeStopped: Int,
    streakDays: Int,
    dailyGoalHours: Int,
    quote: String,
    isFullBleedHeld: Boolean,
    onFullBleedHoldChange: (Boolean) -> Unit,
    onCycleQuote: () -> Unit,
    onToggleGoalHours: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val goalMinutes = (dailyGoalHours * 60f).coerceAtLeast(1f)

    var activeDisplayMinutes by remember(cascadeFromMinutes, timeSavedMinutes) {
        mutableIntStateOf(
            if (timeSavedMinutes > cascadeFromMinutes) cascadeFromMinutes else timeSavedMinutes
        )
    }

    LaunchedEffect(cascadeFromMinutes, timeSavedMinutes) {
        if (timeSavedMinutes > cascadeFromMinutes) {
            delay(140L)
            activeDisplayMinutes = timeSavedMinutes
        } else {
            activeDisplayMinutes = timeSavedMinutes
        }
    }

    val rawFraction = (activeDisplayMinutes / goalMinutes).coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = rawFraction,
        animationSpec = tween(
            durationMillis = if (timeSavedMinutes > cascadeFromMinutes) 1150 else 650,
            easing = FastOutSlowInEasing
        ),
        label = "dotRevealFraction"
    )

    val infinite = rememberInfiniteTransition(label = "sceneryAmbient")
    val wavePhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wavePhase"
    )
    val shimmerPulse by infinite.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shimmerPulse"
    )

    var showAllTimeStats by remember { mutableStateOf(false) }

    val grayMatrix = remember { ColorMatrix().apply { setToSaturation(0f) } }
    val sampledBitmap = rememberSampledSceneryBitmap(theme.drawableRes, maxDimension = 1024)

    val exactAspectRatio = remember(sampledBitmap) {
        if (sampledBitmap != null && sampledBitmap.height > 0) {
            sampledBitmap.width.toFloat() / sampledBitmap.height.toFloat()
        } else {
            3f / 4f
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(if (isFullBleedHeld) 1f else 0.60f),
            contentAlignment = Alignment.Center
        ) {
            val containerRatio = if (maxHeight.value > 0f) maxWidth.value / maxHeight.value else 1f
            val frameModifier = if (containerRatio > exactAspectRatio) {
                Modifier.fillMaxHeight().aspectRatio(exactAspectRatio)
            } else {
                Modifier.fillMaxWidth().aspectRatio(exactAspectRatio)
            }

            Box(
                modifier = frameModifier
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color(0xFF07090B))
                    .border(
                        width = 1.dp,
                        color = if (isFullBleedHeld) theme.accent.copy(alpha = 0.45f) else Color(0x1FFFFFFF),
                        shape = RoundedCornerShape(28.dp)
                    )
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            val up = withTimeoutOrNull(260L) { waitForUpOrCancellation() }
                            if (up == null) {
                                onFullBleedHoldChange(true)
                                waitForUpOrCancellation()
                                onFullBleedHoldChange(false)
                            }
                        }
                    }
            ) {
                if (sampledBitmap != null) {
                    Image(
                        bitmap = sampledBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        colorFilter = ColorFilter.colorMatrix(grayMatrix),
                        alpha = 0.14f + (1f - shimmerPulse) * 0.18f,
                        modifier = Modifier.fillMaxSize()
                    )

                    Image(
                        bitmap = sampledBitmap,
                        contentDescription = theme.title,
                        contentScale = ContentScale.Fit,
                        alpha = 0.90f + (shimmerPulse - 0.85f) * 0.66f,
                        modifier = Modifier
                            .fillMaxSize()
                            .drawWithContent {
                                val wavePath = buildOrganicWavePath(
                                    width = size.width,
                                    height = size.height,
                                    fraction = animatedFraction,
                                    wavePhase = wavePhase,
                                    amplitudePx = 7.dp.toPx()
                                )
                                clipPath(wavePath) {
                                    this@drawWithContent.drawContent()
                                }
                            }
                    )
                }

                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height

                    val maxUnlitY = h * (1f - animatedFraction) - 18.dp.toPx()
                    if (maxUnlitY > 24.dp.toPx()) {
                        val stars = listOf(
                            0.18f to 0.14f, 0.42f to 0.10f, 0.76f to 0.16f,
                            0.28f to 0.28f, 0.64f to 0.24f, 0.84f to 0.34f,
                            0.14f to 0.42f, 0.52f to 0.38f, 0.71f to 0.46f
                        )
                        stars.forEachIndexed { idx, (sx, sy) ->
                            val py = h * sy
                            if (py < maxUnlitY) {
                                val twinkle = (0.12f + 0.22f * sin(wavePhase + idx * 1.1f)).coerceIn(0.05f, 0.35f)
                                drawCircle(
                                    color = Color.White.copy(alpha = twinkle),
                                    radius = 1.8.dp.toPx(),
                                    center = Offset(w * sx, py)
                                )
                            }
                        }
                    }

                    if (animatedFraction in 0.01f..0.99f) {
                        val baseY = h * (1f - animatedFraction)
                        val amp = 7.dp.toPx()
                        val crestPath = Path()
                        val steps = 48
                        for (i in 0..steps) {
                            val t = i.toFloat() / steps.toFloat()
                            val x = t * w
                            val primary = sin((t * 2.4f * PI + wavePhase).toDouble()).toFloat() * amp
                            val secondary = sin((t * 5.2f * PI - wavePhase * 1.4f).toDouble()).toFloat() * (amp * 0.35f)
                            val y = (baseY + primary + secondary).coerceIn(0f, h)
                            if (i == 0) crestPath.moveTo(x, y) else crestPath.lineTo(x, y)
                        }

                        drawPath(
                            path = crestPath,
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    theme.accent.copy(alpha = 0.45f),
                                    Color.White.copy(alpha = 0.75f),
                                    theme.accent.copy(alpha = 0.45f),
                                    Color.Transparent
                                )
                            ),
                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = !isFullBleedHeld,
            enter = fadeIn(tween(240)) + expandVertically(),
            exit = fadeOut(tween(180)) + shrinkVertically()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 190.dp)
                    .padding(top = 14.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onCycleQuote() }
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = quote,
                        transitionSpec = {
                            (fadeIn(tween(280)) + slideInVertically { 14 })
                                .togetherWith(fadeOut(tween(200)) + slideOutVertically { -14 })
                        },
                        label = "quoteCycle"
                    ) { activeQuote ->
                        Text(
                            text = "“$activeQuote”",
                            color = Color(0xFFD6DCE2),
                            fontSize = 17.sp,
                            fontFamily = FontFamily.Serif,
                            lineHeight = 25.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .iosBounceClick(scaleDown = 0.98f) {
                            showAllTimeStats = !showAllTimeStats
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        .darkGlassCard(
                            shape = RoundedCornerShape(22.dp),
                            tint = Color(0xFF0E1115),
                            borderColor = Color(0x1FFFFFFF)
                        )
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                ) {
                    AnimatedContent(
                        targetState = showAllTimeStats,
                        transitionSpec = {
                            (fadeIn(tween(260)) + slideInVertically { if (targetState) 18 else -18 })
                                .togetherWith(fadeOut(tween(180)) + slideOutVertically { if (targetState) -18 else 18 })
                        },
                        label = "statsFlip"
                    ) { isAllTime ->
                        if (!isAllTime) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("TIMES STOPPED", color = Color(0xFF7D858E), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                                    Spacer(Modifier.height(4.dp))
                                    Text("$timesStopped", color = Color.White, fontSize = 26.sp, fontFamily = FontFamily.Serif)
                                }
                                Box(Modifier.width(1.dp).height(38.dp).background(Color(0x1FFFFFFF)))
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("TIME SAVED", color = Color(0xFF7D858E), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                                    Spacer(Modifier.height(4.dp))
                                    Text(formatSavedTime(timeSavedMinutes), color = theme.accent, fontSize = 26.sp, fontFamily = FontFamily.Serif)
                                }
                                Box(
                                    modifier = Modifier
                                        .iosBounceClick { onToggleGoalHours() }
                                        .darkGlassCard(RoundedCornerShape(12.dp), Color(0xFF171B20), Color(0x2BFFFFFF))
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("GOAL", color = Color(0xFF7D858E), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                                        Text("${dailyGoalHours}h", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("ALL-TIME SAVED", color = Color(0xFF7D858E), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                                    Spacer(Modifier.height(4.dp))
                                    Text(formatSavedTime(allTimeSavedMinutes), color = theme.accent, fontSize = 26.sp, fontFamily = FontFamily.Serif)
                                }
                                Box(Modifier.width(1.dp).height(38.dp).background(Color(0x1FFFFFFF)))
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("TOTAL STOPPED", color = Color(0xFF7D858E), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                                    Spacer(Modifier.height(4.dp))
                                    Text("$allTimeStopped", color = Color.White, fontSize = 26.sp, fontFamily = FontFamily.Serif)
                                }
                                Box(
                                    modifier = Modifier
                                        .darkGlassCard(RoundedCornerShape(12.dp), Color(0xFF171B20), theme.accent.copy(alpha = 0.45f))
                                        .padding(horizontal = 12.dp, vertical = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("STREAK", color = Color(0xFF7D858E), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                                        Text("${streakDays}d", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MinimalBottomNavBar(selectedIndex: Int, onSelect: (Int) -> Unit) {
    val tabs = listOf("Sanctuary", "Blocked Apps", "Settings")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp)
            .darkGlassCard(RoundedCornerShape(999.dp), Color(0xFF0E1115), Color(0x1FFFFFFF))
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
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(idx) }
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

    Column(modifier = Modifier.fillMaxSize().imePadding().padding(horizontal = 18.dp)) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("Search apps to guard...", color = Color(0xFF6B727B)) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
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
                        ctx.packageManager.getApplicationIcon(app.packageName).toBitmap(72, 72).asImageBitmap()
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
                            Image(bitmap = iconBitmap, contentDescription = app.label, modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (isBlocked) "Guarded by Threshold" else "Unrestricted",
                                color = if (isBlocked) Color(0xFF86EFAC) else Color(0xFF6B727B),
                                fontSize = 12.sp
                            )
                        }
                        Switch(checked = isBlocked, onCheckedChange = { onTogglePackage(app.packageName) })
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsAndSceneryTab(
    currentTheme: SceneryTheme,
    gallery: List<DailyScenerySnapshot>,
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
        modifier = Modifier.fillMaxSize().imePadding().padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)
    ) {
        item {
            Box(modifier = Modifier.fillMaxWidth().darkGlassCard(RoundedCornerShape(22.dp)).padding(18.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("SCENERY WORLD (9 WORLDS)", color = Color(0xFF8C949E), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)

                    SceneryTheme.entries.chunked(3).forEach { rowThemes ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowThemes.forEach { theme ->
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
                                        .padding(vertical = 10.dp, horizontal = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = theme.title,
                                        color = if (selected) Color.White else Color(0xFF7D858E),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    Text("DAILY TIME-SAVED GOAL", color = Color(0xFF8C949E), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                Text("$hrs Hours / Day", color = if (active) Color.White else Color(0xFF7D858E), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }

        // 7-Day Scenery Gallery
        item {
            Box(modifier = Modifier.fillMaxWidth().darkGlassCard(RoundedCornerShape(22.dp)).padding(18.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("7-DAY SCENERY GALLERY", color = Color(0xFF8C949E), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                    if (gallery.isEmpty()) {
                        Text("Snapshots save automatically each day as you build focus.", color = Color(0xFF6B727B), fontSize = 12.sp)
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(gallery, key = { it.dateKey }) { snap ->
                                val snapTheme = SceneryTheme.fromId(snap.themeId) ?: SceneryTheme.MOUNTAIN
                                val thumb = rememberSampledSceneryBitmap(snapTheme.drawableRes, maxDimension = 320)
                                Column(
                                    modifier = Modifier.width(88.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(width = 88.dp, height = 114.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .border(1.dp, Color(0x26FFFFFF), RoundedCornerShape(14.dp))
                                    ) {
                                        if (thumb != null) {
                                            Image(bitmap = thumb, contentDescription = snap.dateKey, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                        }
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .fillMaxWidth()
                                                .background(Color(0xCC07090B))
                                                .padding(vertical = 3.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text("${snap.percent}%", color = snapTheme.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    Text(snap.dateKey.takeLast(5), color = Color(0xFF94A3B8), fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Box(modifier = Modifier.fillMaxWidth().darkGlassCard(RoundedCornerShape(22.dp)).padding(18.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("GATEKEEPER SETTINGS", color = Color(0xFF8C949E), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)

                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = onApiKeyChange,
                        label = { Text("Gemini API Key") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF4ADE80), unfocusedBorderColor = Color(0xFF232830)
                        )
                    )

                    OutlinedTextField(
                        value = goal,
                        onValueChange = onGoalChange,
                        label = { Text("Active Focus Goal") },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFF4ADE80), unfocusedBorderColor = Color(0xFF232830)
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
                                Text(level, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .iosBounceClick { onSave() }
                            .darkGlassCard(RoundedCornerShape(14.dp), Color(0xFF21402F), Color(0x664ADE80))
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(if (savedBanner) "Saved ✓" else "Save Configuration", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
            }
        }

        item {
            Box(modifier = Modifier.fillMaxWidth().darkGlassCard(RoundedCornerShape(22.dp)).padding(18.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("RECENT EXCUSE MEMORY", color = Color(0xFF8C949E), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                        Text("Reset Stats", color = Color(0xFFFDA4AF), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { onResetStats() })
                    }
                    Text(recentMemory, color = Color(0xFFCBD5E1), fontSize = 12.sp, lineHeight = 18.sp)
                }
            }
        }
    }
}

private fun isAccessibilityServiceEnabled(ctx: Context): Boolean {
    val am = ctx.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
    val enabledServices = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_GENERIC)
    return enabledServices.any { it.resolveInfo.serviceInfo.packageName == ctx.packageName }
}
